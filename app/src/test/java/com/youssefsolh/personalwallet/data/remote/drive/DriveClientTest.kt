package com.youssefsolh.personalwallet.data.remote.drive

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.data.backup.StoredPhoto
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.util.BackupNames
import com.youssefsolh.personalwallet.testutil.LocalServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Test
import java.net.ServerSocket

/** Against a server on this machine that answers as Google does. */
class DriveClientTest {

    private val server = LocalServer()
    private val client = DriveClient(server.address, maxBytes = 1_000, pauseMillis = 0)
    private val content = ByteArray(300) { (it % 100).toByte() }

    /** The address for the content, with the secret that lets anyone write to it. */
    private val uploadAddress = "${server.address}/upload/session?upload_id=secret-session"

    @After
    fun close() = server.close()

    private fun failureOf(request: suspend () -> Any?): Throwable =
        checkNotNull(runBlocking { runCatching { request() } }.exceptionOrNull()) { "The request succeeded" }

    private fun errorOf(request: suspend () -> Any?): DomainError = (failureOf(request) as DomainException).error

    private fun refusal(reason: String) = """{"error": {"code": 403, "message": "No", "errors": [{"domain": "global", "reason": "$reason"}]}}"""

    @Test
    fun `it lists the backups of this and of earlier versions, page after page`() = runBlocking {
        val marked = BackupNames.create(1_767_225_600_000, "guest_1")
        server.answer(
            200,
            """{"nextPageToken": "more", "files": [
                {"id": "new", "name": "$marked", "createdTime": "2026-01-01T00:00:01.500Z", "size": "2048", "kind": "drive#file"}]}"""
        )
        server.answer(200, """{"files": [{"id": "old", "name": "wallet_backup_1767225600000.json", "createdTime": "2025-12-31T23:59:59.000Z"}]}""")

        assertThat(client.list("token-1")).containsExactly(
            DriveBackupInfo("new", marked, timestamp = 1_767_225_601_500, size = 2048),
            DriveBackupInfo("old", "wallet_backup_1767225600000.json", timestamp = 1_767_225_599_000, size = 0)
        ).inOrder()

        val (first, second) = server.requests
        assertThat("${first.method} ${first.path}").isEqualTo("GET /drive/v3/files")
        assertThat(first.header("Authorization")).isEqualTo("Bearer token-1")
        assertThat(first.header("User-Agent")).isEqualTo(BuildConfig.PLAIN_NAME)
        assertThat(first.query).containsExactly(
            "spaces", "appDataFolder", "q", "name contains 'wallet_backup'", "orderBy", "createdTime desc",
            "fields", "nextPageToken,files(id,name,createdTime,size)"
        )
        assertThat(second.query["pageToken"]).isEqualTo("more")
        Unit
    }

    @Test
    fun `an upload announces the file and then sends its content`() = runBlocking {
        server.answer(200, headers = mapOf("Location" to uploadAddress))
        server.answer(200, """{"id": "file-1"}""")

        assertThat(client.upload("token-1", "backup.json", content)).isEqualTo("file-1")

        val (announced, sent) = server.requests
        assertThat("${announced.method} ${announced.path}").isEqualTo("POST /upload/drive/v3/files")
        assertThat(announced.query["uploadType"]).isEqualTo("resumable")
        assertThat(announced.header("X-Upload-Content-Length")).isEqualTo("300")
        val file = Json.parseToJsonElement(announced.body.decodeToString()).jsonObject
        assertThat(file.getValue("name").jsonPrimitive.content).isEqualTo("backup.json")
        assertThat(file.getValue("parents").jsonArray.map { it.jsonPrimitive.content }).containsExactly("appDataFolder")
        assertThat("${sent.method} ${sent.path}").isEqualTo("PUT /upload/session")
        assertThat(sent.header("Content-Range")).isEqualTo("bytes 0-299/300")
        assertThat(sent.body).isEqualTo(content)
        // The address is enough. The token need not go along
        assertThat(sent.header("Authorization")).isNull()
    }

    @Test
    fun `photos have a folder of their own, which is made once`() = runBlocking {
        server.answer(200, """{"files": []}""")
        assertThat(client.photoFolders("token-1")).isEmpty()
        server.answer(200, """{"id": "folder-1"}""")
        assertThat(client.addPhotoFolder("token-1")).isEqualTo("folder-1")
        server.answer(200, headers = mapOf("Location" to uploadAddress))
        server.answer(200, """{"id": "photo-1"}""")
        assertThat(client.upload("token-1", "a.photo", content, photoFolder = "folder-1")).isEqualTo("photo-1")

        val (looked, made, announced) = server.requests
        assertThat(looked.query["q"]).isEqualTo("mimeType = 'application/vnd.google-apps.folder' and name = 'photos'")
        assertThat(looked.query["spaces"]).isEqualTo("appDataFolder")
        assertThat("${made.method} ${made.path}").isEqualTo("POST /drive/v3/files")
        val folder = Json.parseToJsonElement(made.body.decodeToString()).jsonObject
        assertThat(folder.getValue("mimeType").jsonPrimitive.content).isEqualTo("application/vnd.google-apps.folder")
        assertThat(folder.getValue("parents").jsonArray.map { it.jsonPrimitive.content }).containsExactly("appDataFolder")
        val photo = Json.parseToJsonElement(announced.body.decodeToString()).jsonObject
        assertThat(photo.getValue("parents").jsonArray.map { it.jsonPrimitive.content }).containsExactly("folder-1")
        // Encrypted, so it is no picture to anybody
        assertThat(announced.header("X-Upload-Content-Type")).isEqualTo("application/octet-stream")
    }

    @Test
    fun `photos are listed from all their folders, page after page`() = runBlocking {
        server.answer(200, """{"nextPageToken": "more", "files": [{"id": "1", "name": "a.photo", "size": "300"}]}""")
        server.answer(200, """{"files": [{"id": "2", "name": "b.photo"}]}""")
        assertThat(client.listPhotos("t", listOf("folder-1", "folder-2"))).containsExactly(
            StoredPhoto("1", "a.photo", 300), StoredPhoto("2", "b.photo", null)
        ).inOrder()
        with(server.requests.first()) {
            assertThat(query["q"]).isEqualTo("'folder-1' in parents or 'folder-2' in parents")
            assertThat(query["pageSize"]).isEqualTo("1000")
        }
        assertThat(server.requests.last().query["pageToken"]).isEqualTo("more")
    }

    @Test
    fun `an upload that breaks off goes on where it stopped`() = runBlocking {
        server.answer(200, headers = mapOf("Location" to uploadAddress))
        server.hangUp(afterBytes = 120)
        server.answer(308, headers = mapOf("Range" to "bytes=0-99"))
        server.answer(201, """{"id": "file-1"}""")

        assertThat(client.upload("t", "b", content)).isEqualTo("file-1")

        val (question, rest) = server.requests.takeLast(2)
        assertThat(question.header("Content-Range")).isEqualTo("bytes */300")
        assertThat(question.body).isEmpty()
        assertThat(rest.header("Content-Range")).isEqualTo("bytes 100-299/300")
        assertThat(rest.body).isEqualTo(content.copyOfRange(100, 300))
    }

    @Test
    fun `when only the last answer got lost nothing is sent twice`() = runBlocking {
        server.answer(200, headers = mapOf("Location" to uploadAddress))
        server.hangUp()
        server.answer(200, """{"id": "file-1"}""")

        assertThat(client.upload("t", "b", content)).isEqualTo("file-1")
        assertThat(server.requests.map { it.body.size }.takeLast(2)).containsExactly(300, 0).inOrder()
    }

    @Test
    fun `an upload survives a server that is busy, but does not try for ever`() {
        server.answer(200, headers = mapOf("Location" to uploadAddress))
        server.answer(503)
        server.answer(308)
        server.answer(200, """{"id": "file-1"}""")
        assertThat(runBlocking { client.upload("t", "b", content) }).isEqualTo("file-1")
        assertThat(server.requests.last().body).isEqualTo(content)

        server.answer(200, headers = mapOf("Location" to uploadAddress))
        repeat(5) { server.answer(503) }
        assertThat(errorOf { client.upload("t", "b", content) }).isEqualTo(DomainError.DRIVE_NO_ANSWER)
    }

    @Test
    fun `a full Drive is recognised, at the announcement and at the content`() {
        server.answer(403, refusal("storageQuotaExceeded"))
        assertThat(errorOf { client.upload("t", "b", content) }).isEqualTo(DomainError.DRIVE_FULL)

        server.answer(200, headers = mapOf("Location" to uploadAddress))
        server.answer(403, refusal("storageQuotaExceeded"))
        assertThat(errorOf { client.upload("t", "b", content) }).isEqualTo(DomainError.DRIVE_FULL)
    }

    @Test
    fun `a download gives the content as it is, up to a limit`() = runBlocking {
        server.answer(200, "{\"name\": \"Café 现金\"}")
        assertThat(client.download("t", "a/b?c").decodeToString()).isEqualTo("{\"name\": \"Café 现金\"}")
        with(server.requests.single()) {
            assertThat(path).isEqualTo("/drive/v3/files/a%2Fb%3Fc")
            assertThat(query).containsExactly("alt", "media")
        }

        server.answer(200, "x".repeat(1_001))
        assertThat(errorOf { client.download("t", "big") }).isEqualTo(DomainError.BACKUP_TOO_LARGE)
        server.answer(404, refusal("notFound"))
        assertThat(errorOf { client.download("t", "gone") }).isEqualTo(DomainError.BACKUP_GONE)
    }

    @Test
    fun `what would be too large to read is not sent either`() {
        assertThat(errorOf { client.upload("t", "b", ByteArray(1_001)) }).isEqualTo(DomainError.BACKUP_TOO_LARGE)
        assertThat(server.requests).isEmpty()
    }

    @Test
    fun `a file that is already gone counts as deleted`() = runBlocking {
        server.answer(204)
        client.delete("t", "a")
        server.answer(404, refusal("notFound"))
        client.delete("t", "b")
        assertThat(server.requests.map { "${it.method} ${it.path}" })
            .containsExactly("DELETE /drive/v3/files/a", "DELETE /drive/v3/files/b").inOrder()

        server.answer(500)
        assertThat(errorOf { client.delete("t", "c") }).isEqualTo(DomainError.DRIVE_NO_ANSWER)
    }

    @Test
    fun `of the person only the address is asked for`() = runBlocking {
        server.answer(200, """{"user": {"emailAddress": "alex@example.com"}}""")
        assertThat(client.accountAddress("t")).isEqualTo("alex@example.com")
        assertThat(server.requests.single().path).isEqualTo("/drive/v3/about")
        assertThat(server.requests.single().query).containsExactly("fields", "user(emailAddress)")

        server.answer(200, """{"user": {}}""")
        assertThat(errorOf { client.accountAddress("t") }).isEqualTo(DomainError.DRIVE_NO_ANSWER)
    }

    @Test
    fun `each refusal has its reason`() {
        val expected = mapOf(
            refusal("insufficientPermissions") to DomainError.DRIVE_PERMISSION_NEEDED,
            refusal("accessNotConfigured") to DomainError.DRIVE_NOT_SET_UP,
            refusal("userRateLimitExceeded") to DomainError.DRIVE_NO_ANSWER,
            "<html>Forbidden</html>" to DomainError.DRIVE_NO_ANSWER,
            "" to DomainError.DRIVE_NO_ANSWER
        )
        for ((answer, error) in expected) {
            server.answer(403, answer)
            assertThat(errorOf { client.list("t") }).isEqualTo(error)
        }
        for (status in listOf(429, 500, 503)) {
            server.answer(status)
            assertThat(errorOf { client.list("t") }).isEqualTo(DomainError.DRIVE_NO_ANSWER)
        }
        server.answer(401, refusal("authError"))
        assertThat(failureOf { client.list("t") }).isInstanceOf(TokenRejectedException::class.java)
    }

    @Test
    fun `no connection and no answer are different things`() {
        val nobody = ServerSocket(0).use { it.localPort }
        assertThat(errorOf { DriveClient("http://127.0.0.1:$nobody").list("t") }).isEqualTo(DomainError.NO_INTERNET)
        assertThat(errorOf { DriveClient("http://drive.invalid").list("t") }).isEqualTo(DomainError.NO_INTERNET)

        server.answerLate(waitMillis = 2_000)
        assertThat(errorOf { DriveClient(server.address, timeoutMillis = 100).list("t") }).isEqualTo(DomainError.DRIVE_NO_ANSWER)
    }

    @Test
    fun `the token goes nowhere but to Google`() {
        LocalServer().use { elsewhere ->
            elsewhere.answer(200, """{"files": []}""")
            server.answer(302, headers = mapOf("Location" to "${elsewhere.address}/files"))
            assertThat(errorOf { client.list("t") }).isEqualTo(DomainError.DRIVE_NO_ANSWER)
            assertThat(elsewhere.requests).isEmpty()
        }
    }

    @Test
    fun `a backup is sent to Google and nowhere else`() {
        LocalServer().use { elsewhere ->
            for (address in listOf("${elsewhere.address}/upload", "${server.address}0/upload", "/upload", "http://www.googleapis.com/upload")) {
                server.answer(200, headers = mapOf("Location" to address))
                assertThat(errorOf { client.upload("t", "a", content) }).isEqualTo(DomainError.DRIVE_NO_ANSWER)
            }
            assertThat(elsewhere.requests).isEmpty()
        }

        for (address in listOf("https://www.googleapis.com/upload/drive/v3/files?upload_id=1", "https://content.googleapis.com:443/upload")) {
            assertWithMessage(address).that(isGoogleAddress(address)).isTrue()
        }
        val others = listOf(
            "http://www.googleapis.com/upload", "https://googleapis.com.example.org/upload", "https://examplegoogleapis.com/upload",
            "https://www.googleapis.com@example.org/upload", "https://example.org\\.googleapis.com/upload", "https://example.org/www.googleapis.com",
            "https://example.org#.googleapis.com", "https://www.googleapis.com:8443/upload", "ftp://www.googleapis.com/upload", "upload", ""
        )
        for (address in others) assertWithMessage(address).that(isGoogleAddress(address)).isFalse()
    }

    @Test
    fun `an error tells nothing about the user, because it ends up in the log`() {
        val secrets = listOf("secret-token", "secret-file", "secret-session", "Secret savings", server.address)
        server.answer(200, """{"files": "Secret savings"}""")
        val failures = mutableListOf(failureOf { client.list("secret-token") })
        server.answer(500, "Secret savings")
        failures += failureOf { client.download("secret-token", "secret-file") }
        server.answer(200, headers = mapOf("Location" to uploadAddress))
        repeat(5) { server.answer(503, "Secret savings") }
        failures += failureOf { client.upload("secret-token", "secret-file", content) }

        for (failure in failures) {
            val text = failure.stackTraceToString()
            secrets.forEach { assertThat(text).doesNotContain(it) }
        }
    }

    @Test
    fun `of the beginning of a file only that much is asked for and read`() = runBlocking {
        server.answer(206, "locked")
        assertThat(client.downloadBeginning("t", "a", 6).decodeToString()).isEqualTo("locked")
        assertThat(server.requests.single().header("Range")).isEqualTo("bytes=0-5")

        // Also when all of a file comes that is larger than a backup may be
        server.answer(200, "x".repeat(5_000))
        assertThat(client.downloadBeginning("t", "b", 6).decodeToString()).isEqualTo("xxxxxx")
        server.answer(200, "abc")
        assertThat(client.downloadBeginning("t", "c", 6).decodeToString()).isEqualTo("abc")
        server.answer(404, refusal("notFound"))
        assertThat(errorOf { client.downloadBeginning("t", "gone", 6) }).isEqualTo(DomainError.BACKUP_GONE)
    }
}
