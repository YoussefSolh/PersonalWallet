package com.youssefsolh.personalwallet.data.remote.drive

import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.backup.StoredPhoto
import com.youssefsolh.personalwallet.data.util.readBeginning
import com.youssefsolh.personalwallet.data.util.readTextUpTo
import com.youssefsolh.personalwallet.data.util.readUpTo
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.util.BackupNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

/**
 * The few requests to Google Drive that backups need, as Google describes them at
 * https://developers.google.com/workspace/drive/api/reference/rest/v3.
 *
 * No error message, and so nothing in the log, holds the address of a request or any part of an
 * answer. Those are the user's data, and the address of an upload is all it takes to write to it.
 */
@Singleton
class DriveClient(
    private val server: String,
    /** For both ways, so that no file is sent that would not be read. */
    private val maxBytes: Int = BackupFiles.MAX_BYTES,
    /** For connecting, and each time nothing arrives at all. */
    private val timeoutMillis: Int = TIMEOUT_MILLIS,
    /** Before an upload that broke off goes on. */
    private val pauseMillis: Long = PAUSE_MILLIS
) : DriveFiles {

    @Inject constructor() : this(SERVER)

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun list(token: String): List<DriveBackupInfo> = request {
        find(
            token,
            "name contains '${BackupNames.PREFIX}'",
            "orderBy" to "createdTime desc",
            "fields" to "nextPageToken,files(id,name,createdTime,size)"
        ).map { file ->
            DriveBackupInfo(file.id, file.name, timestamp = millis(file.createdTime), size = file.size?.toLongOrNull() ?: 0L)
        }
    }

    override suspend fun photoFolders(token: String): List<String> = request {
        find(token, "mimeType = '$FOLDER_TYPE' and name = '$PHOTO_FOLDER'", "fields" to "nextPageToken,files(id)").map { it.id }
    }

    override suspend fun addPhotoFolder(token: String): String = request {
        val folder = json.encodeToString(NewFile(PHOTO_FOLDER, parents = listOf(APP_FOLDER), mimeType = FOLDER_TYPE)).toByteArray()
        val connection = open("POST", "$server$FILES?fields=id", token)
        connection.setRequestProperty("Content-Type", JSON_TYPE)
        connection.answer(body = folder) { json.decodeFromString<DriveFile>(text()).id }
    }

    override suspend fun listPhotos(token: String, folders: List<String>): List<StoredPhoto> = request {
        find(
            token,
            folders.joinToString(" or ") { "'$it' in parents" },
            "pageSize" to PHOTOS_PER_PAGE.toString(),
            "fields" to "nextPageToken,files(id,name,size)"
        ).map { StoredPhoto(it.id, it.name, it.size?.toLongOrNull()) }
    }

    /** All files in the app's folder that [query] describes, page after page. */
    private fun find(token: String, query: String, vararg parameters: Pair<String, String>): List<DriveFile> {
        val files = mutableListOf<DriveFile>()
        var nextPage: String? = null
        repeat(MAX_PAGES) {
            val page = json.decodeFromString<FileList>(
                get(token, FILES, "spaces" to APP_FOLDER, "q" to query, *parameters, "pageToken" to nextPage)
            )
            files += page.files
            nextPage = page.nextPageToken ?: return files
        }
        return files
    }

    override suspend fun download(token: String, fileId: String): ByteArray = request {
        val connection = open("GET", "$server$FILES/${encoded(fileId)}?alt=media", token)
        connection.answer {
            inputStream.use { it.readUpTo(maxBytes) }?.toByteArray() ?: throw tooLarge()
        }
    }

    override suspend fun downloadBeginning(token: String, fileId: String, count: Int): ByteArray = request {
        val connection = open("GET", "$server$FILES/${encoded(fileId)}?alt=media", token)
        connection.setRequestProperty("Range", "bytes=0-${count - 1}")
        // Should all of the file come, the rest is not read: the connection is closed right after
        connection.answer { inputStream.readBeginning(count) }
    }

    override suspend fun delete(token: String, fileId: String) = request {
        try {
            open("DELETE", "$server$FILES/${encoded(fileId)}", token).answer { }
        } catch (e: DomainException) {
            if (e.error != DomainError.BACKUP_GONE) throw e
        }
    }

    override suspend fun accountAddress(token: String): String = request {
        // Only the address is asked for. Google would also give the name and the picture
        val about = json.decodeFromString<About>(get(token, ABOUT, "fields" to "user(emailAddress)"))
        about.user?.emailAddress?.takeIf { it.isNotBlank() } ?: throw noAnswer("Google did not say whose Drive it is")
    }

    /**
     * Uses what Google calls a resumable upload. The simpler ways end at 5 MB, and a history of
     * many years is larger. The first request announces the file and is answered with an address
     * for the content. When the connection breaks off on the way, as it does on phones, that
     * address tells how much has arrived and takes the rest.
     */
    override suspend fun upload(token: String, name: String, content: ByteArray, photoFolder: String?): String = request {
        if (content.size > maxBytes) throw tooLarge()
        val address = announce(token, name, content.size, photoFolder)
        var problem: IOException? = null
        repeat(UPLOAD_ATTEMPTS) { attempt ->
            try {
                val arrived = if (attempt == 0) 0 else {
                    delay(attempt * pauseMillis)
                    val state = put(address, content, from = null)
                    state.fileId?.let { return@request it }
                    state.arrived
                }
                put(address, content, from = arrived).fileId?.let { return@request it }
            } catch (e: IOException) {
                problem = e
            }
        }
        throw problem ?: IOException("The content did not arrive")
    }

    private fun announce(token: String, name: String, size: Int, photoFolder: String?): String {
        val description = json.encodeToString(NewFile(name, parents = listOf(photoFolder ?: APP_FOLDER))).toByteArray()
        val connection = open("POST", "$server/upload$FILES?uploadType=resumable&fields=id", token)
        connection.setRequestProperty("Content-Type", JSON_TYPE)
        connection.setRequestProperty("X-Upload-Content-Type", if (photoFolder == null) "application/json" else "application/octet-stream")
        connection.setRequestProperty("X-Upload-Content-Length", size.toString())
        return connection.answer(body = description) {
            val address = getHeaderField("Location") ?: throw noAnswer("Google gave no address for the content")
            // The whole backup goes there
            address.takeIf { it.startsWith("$server/") || isGoogleAddress(it) } ?: throw noAnswer("The address for the content is not Google's")
        }
    }

    /** Where an upload stands: finished when there is a [fileId], otherwise with the first [arrived] bytes in place. */
    private class UploadState(val fileId: String?, val arrived: Int)

    /** Sends the content from the byte [from] on. With null it sends nothing and only asks what has arrived. */
    private fun put(address: String, content: ByteArray, from: Int?): UploadState {
        val connection = open("PUT", address, token = null)
        val range = if (from == null) "*" else "$from-${content.size - 1}"
        connection.setRequestProperty("Content-Range", "bytes $range/${content.size}")
        try {
            connection.send(content, from ?: content.size)
            return when (val status = connection.responseCode) {
                HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_CREATED ->
                    UploadState(json.decodeFromString<DriveFile>(connection.text()).id, content.size)
                RESUME_INCOMPLETE -> {
                    val lastByte = connection.getHeaderField("Range")?.substringAfterLast('-')?.toIntOrNull()
                    // Always leaves a byte to send, because a request without one would only be another question
                    UploadState(null, arrived = if (lastByte == null) 0 else (lastByte + 1).coerceIn(0, content.size - 1))
                }
                else -> throw if (status >= SERVER_ERRORS) IOException("Google answered $status") else connection.problem()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun get(token: String, path: String, vararg parameters: Pair<String, String?>): String {
        val query = parameters.filter { it.second != null }.joinToString("&") { (name, value) -> "$name=${encoded(value.orEmpty())}" }
        return open("GET", "$server$path?$query", token).answer { text() }
    }

    private fun open(method: String, address: String, token: String?): HttpURLConnection =
        (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = timeoutMillis
            readTimeout = timeoutMillis
            useCaches = false
            // The token is for Google. Nothing that answers may send it, or a backup, somewhere else
            instanceFollowRedirects = false
            // Instead of the phone's model and Android version, which are sent by default
            setRequestProperty("User-Agent", BuildConfig.PLAIN_NAME)
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }

    /** Sends the request and hands over the answer, unless it is that something is wrong. */
    private inline fun <T> HttpURLConnection.answer(body: ByteArray? = null, read: HttpURLConnection.() -> T): T = try {
        if (body != null) send(body, from = 0)
        if (responseCode !in SUCCESS) throw problem()
        read()
    } finally {
        disconnect()
    }

    private fun HttpURLConnection.send(content: ByteArray, from: Int) {
        doOutput = true
        // Without the length it would all be copied into memory a second time first
        setFixedLengthStreamingMode(content.size - from)
        outputStream.use { it.write(content, from, content.size - from) }
    }

    private fun HttpURLConnection.text(): String =
        inputStream.use { it.readTextUpTo(MAX_ANSWER_BYTES) } ?: throw noAnswer("Google's answer is too long")

    /** What is wrong, from the status and the reasons Google gives with it. */
    private fun HttpURLConnection.problem(): Exception {
        val status = responseCode
        val answer = runCatching { errorStream?.use { it.readTextUpTo(MAX_ANSWER_BYTES) } }.getOrNull()
        val reasons = runCatching { json.decodeFromString<Failure>(answer.orEmpty()).error?.errors.orEmpty().map { it.reason } }
            .getOrDefault(emptyList())
        val error = when {
            status == HttpURLConnection.HTTP_UNAUTHORIZED -> return TokenRejectedException()
            status == HttpURLConnection.HTTP_NOT_FOUND -> DomainError.BACKUP_GONE
            "storageQuotaExceeded" in reasons -> DomainError.DRIVE_FULL
            "insufficientPermissions" in reasons -> DomainError.DRIVE_PERMISSION_NEEDED
            // Drive has not been turned on in the Google Cloud project this app belongs to
            "accessNotConfigured" in reasons -> DomainError.DRIVE_NOT_SET_UP
            else -> DomainError.DRIVE_NO_ANSWER
        }
        return DomainException(error, "Google answered $status $reasons")
    }

    /** Away from the main thread, and with everything that can happen to a connection turned into a reason the app can give. */
    private suspend fun <T> request(work: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            work()
        } catch (e: IOException) {
            throw when (e) {
                is SocketTimeoutException -> DomainException(DomainError.DRIVE_NO_ANSWER, "Google took too long", e)
                is UnknownHostException, is SocketException, is SSLException ->
                    DomainException(DomainError.NO_INTERNET, "Google can't be reached", e)
                else -> DomainException(DomainError.DRIVE_NO_ANSWER, "The connection broke off", e)
            }
        } catch (e: IllegalArgumentException) {
            // Without the original, which quotes the answer
            throw noAnswer("Google's answer can't be read: ${e.javaClass.simpleName}")
        }
    }

    private fun noAnswer(message: String) = DomainException(DomainError.DRIVE_NO_ANSWER, message)

    private fun tooLarge() = DomainException(DomainError.BACKUP_TOO_LARGE, "More than $maxBytes bytes")

    /** Google writes a time as 2026-12-24T09:30:00.000Z. */
    private fun millis(time: String?): Long =
        runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSX", Locale.ROOT).parse(time.orEmpty())?.time }.getOrNull() ?: 0L

    private fun encoded(value: String): String = URLEncoder.encode(value, "UTF-8")

    @Serializable
    private class FileList(val files: List<DriveFile> = emptyList(), val nextPageToken: String? = null)

    @Serializable
    private class DriveFile(val id: String, val name: String = "", val createdTime: String? = null, val size: String? = null)

    @Serializable
    private class NewFile(val name: String, val parents: List<String>, val mimeType: String? = null)

    @Serializable
    private class About(val user: Person? = null) {
        @Serializable
        class Person(val emailAddress: String? = null)
    }

    @Serializable
    private class Failure(val error: Details? = null) {
        @Serializable
        class Details(val errors: List<Reason> = emptyList())

        @Serializable
        class Reason(val reason: String = "")
    }

    private companion object {
        const val SERVER = "https://www.googleapis.com"
        const val FILES = "/drive/v3/files"
        const val ABOUT = "/drive/v3/about"
        const val APP_FOLDER = "appDataFolder"
        const val PHOTO_FOLDER = "photos"
        const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        const val JSON_TYPE = "application/json; charset=UTF-8"

        const val TIMEOUT_MILLIS = 20_000
        const val PAUSE_MILLIS = 1_000L

        const val MAX_ANSWER_BYTES = 1024 * 1024

        /** Far more than there can be: each phone keeps five backups, and photos come in large pages. */
        const val MAX_PAGES = 50

        /** The most that Google gives at once. */
        const val PHOTOS_PER_PAGE = 1000
        const val UPLOAD_ATTEMPTS = 3

        val SUCCESS = 200..299
        const val SERVER_ERRORS = 500

        /** Google's own meaning of this status: the upload is not complete yet. */
        const val RESUME_INCOMPLETE = 308
    }
}

private val GOOGLE_HOST = Regex("([a-z0-9-]+\\.)+googleapis\\.com", RegexOption.IGNORE_CASE)

/** Whether [address] leads to one of Google's servers for apps, over an encrypted connection. */
internal fun isGoogleAddress(address: String): Boolean {
    val url = runCatching { URL(address) }.getOrNull() ?: return false
    return url.protocol == "https" && url.port in listOf(-1, url.defaultPort) && url.userInfo == null && GOOGLE_HOST.matches(url.host)
}
