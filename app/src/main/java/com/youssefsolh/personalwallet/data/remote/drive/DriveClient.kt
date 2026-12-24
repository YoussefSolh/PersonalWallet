package com.youssefsolh.personalwallet.data.remote.drive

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
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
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
    private val maxDownloadBytes: Int = MAX_DOWNLOAD_BYTES,
    /** For connecting, and each time nothing arrives at all. */
    private val timeoutMillis: Int = TIMEOUT_MILLIS,
    /** Before an upload that broke off goes on. */
    private val pauseMillis: Long = PAUSE_MILLIS
) : DriveFiles {

    @Inject constructor() : this(SERVER)

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun list(token: String): List<DriveBackupInfo> = request {
        val backups = mutableListOf<DriveBackupInfo>()
        var nextPage: String? = null
        repeat(MAX_PAGES) {
            val page = json.decodeFromString<FileList>(
                get(
                    token,
                    FILES,
                    "spaces" to APP_FOLDER,
                    "q" to "name contains '${BackupNames.PREFIX}'",
                    "orderBy" to "createdTime desc",
                    "fields" to "nextPageToken,files(id,name,createdTime,size)",
                    "pageToken" to nextPage
                )
            )
            page.files.mapTo(backups) { file ->
                DriveBackupInfo(file.id, file.name, timestamp = millis(file.createdTime), size = file.size?.toLongOrNull() ?: 0L)
            }
            nextPage = page.nextPageToken ?: return@request backups
        }
        backups
    }

    override suspend fun download(token: String, fileId: String): ByteArray = request {
        val connection = open("GET", "$server$FILES/${encoded(fileId)}?alt=media", token)
        connection.answer {
            inputStream.readUpTo(maxDownloadBytes)
                ?: throw DomainException(DomainError.NOT_A_BACKUP_FILE, "File is too large to be a backup")
        }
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
    override suspend fun upload(token: String, name: String, content: ByteArray): String = request {
        val address = announce(token, name, content.size)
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

    private fun announce(token: String, name: String, size: Int): String {
        val description = json.encodeToString(NewFile(name, parents = listOf(APP_FOLDER))).toByteArray()
        val connection = open("POST", "$server/upload$FILES?uploadType=resumable&fields=id", token)
        connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        connection.setRequestProperty("X-Upload-Content-Type", "application/json")
        connection.setRequestProperty("X-Upload-Content-Length", size.toString())
        return connection.answer(body = description) {
            getHeaderField("Location") ?: throw noAnswer("Google gave no address for the content")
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
            setRequestProperty("User-Agent", "PersonalWallet")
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
        inputStream.readUpTo(MAX_ANSWER_BYTES)?.toString(Charsets.UTF_8) ?: throw noAnswer("Google's answer is too long")

    /** What is wrong, from the status and the reasons Google gives with it. */
    private fun HttpURLConnection.problem(): Exception {
        val status = responseCode
        val answer = runCatching { errorStream?.readUpTo(MAX_ANSWER_BYTES)?.toString(Charsets.UTF_8) }.getOrNull()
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

    /** Google writes a time as 2026-12-24T09:30:00.000Z. */
    private fun millis(time: String?): Long =
        runCatching { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSX", Locale.ROOT).parse(time.orEmpty())?.time }.getOrNull() ?: 0L

    private fun encoded(value: String): String = URLEncoder.encode(value, "UTF-8")

    /** The whole stream, or null as soon as there turns out to be more than [maxBytes]. */
    private fun InputStream.readUpTo(maxBytes: Int): ByteArray? = use { stream ->
        val content = ByteArrayOutputStream()
        val piece = ByteArray(PIECE_BYTES)
        while (true) {
            val length = stream.read(piece)
            if (length < 0) break
            if (content.size() + length > maxBytes) return null
            content.write(piece, 0, length)
        }
        content.toByteArray()
    }

    @Serializable
    private class FileList(val files: List<DriveFile> = emptyList(), val nextPageToken: String? = null)

    @Serializable
    private class DriveFile(val id: String, val name: String = "", val createdTime: String? = null, val size: String? = null)

    @Serializable
    private class NewFile(val name: String, val parents: List<String>)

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

        const val TIMEOUT_MILLIS = 20_000
        const val PAUSE_MILLIS = 1_000L

        const val MAX_DOWNLOAD_BYTES = 50 * 1024 * 1024
        const val MAX_ANSWER_BYTES = 1024 * 1024
        const val PIECE_BYTES = 64 * 1024

        /** Far more than there can be: each phone keeps five. */
        const val MAX_PAGES = 10
        const val UPLOAD_ATTEMPTS = 3

        val SUCCESS = 200..299
        const val SERVER_ERRORS = 500

        /** Google's own meaning of this status: the upload is not complete yet. */
        const val RESUME_INCOMPLETE = 308
    }
}
