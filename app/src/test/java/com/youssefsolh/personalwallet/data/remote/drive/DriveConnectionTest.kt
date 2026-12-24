package com.youssefsolh.personalwallet.data.remote.drive

import android.app.PendingIntent
import android.content.Intent
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.drive.GoogleAuthorization.Answer
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.DriveBackupInfo
import com.youssefsolh.personalwallet.domain.util.resultOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/** Connecting a Google Drive and getting tokens for it, with a Google that is not there. */
class DriveConnectionTest {

    /** Knows whose permission it has, and hands out token-1, token-2 and so on. */
    private class FakeGoogle : GoogleAuthorization {
        val allowed = mutableSetOf<String>()
        val onThisPhone = mutableSetOf("alex@example.com", "sam@example.com")
        val asked = mutableListOf<String?>()
        val cleared = mutableListOf<String>()
        var problem: DomainError? = null
        private var issued = 0
        private var kept: String? = null

        val screen: PendingIntent = mockk()
        val yes: Intent = mockk()

        private fun token() = kept ?: "token-${++issued}".also { kept = it }

        override suspend fun authorize(account: String?): Answer {
            asked += account
            problem?.let { throw DomainException(it) }
            if (account != null && account !in onThisPhone) throw DomainException(DomainError.DRIVE_PERMISSION_NEEDED)
            return if (account in allowed) Answer.Granted(token()) else Answer.AskUser(screen)
        }

        override fun tokenFrom(data: Intent?): String? = if (data === yes) token() else null

        override suspend fun clear(token: String) {
            cleared += token
            if (kept == token) kept = null
        }

        override suspend fun revoke(account: String) {
            problem?.let { throw DomainException(it) }
            allowed -= account
        }
    }

    /** Only says whose Drive it is, and refuses the tokens in [refused]. */
    private class FakeDrive : DriveFiles {
        var account = "alex@example.com"
        val refused = mutableSetOf<String>()

        override suspend fun accountAddress(token: String): String =
            if (token in refused) throw TokenRejectedException() else account

        override suspend fun list(token: String): List<DriveBackupInfo> = error("not used")
        override suspend fun upload(token: String, name: String, content: ByteArray): String = error("not used")
        override suspend fun download(token: String, fileId: String): ByteArray = error("not used")
        override suspend fun delete(token: String, fileId: String) = error("not used")
    }

    private val google = FakeGoogle()
    private val drive = FakeDrive()
    private val address = MutableStateFlow<String?>(null)
    private val owner: DataOwner = mockk()
    private val preferences: UserPreferences = mockk()
    private val connection = DriveConnection(google, drive, owner, preferences)

    @Before
    fun setup() {
        coEvery { owner.id() } returns "guest_1"
        every { preferences.driveAccount } returns address
        coEvery { preferences.setDriveAccount(any()) } answers { address.value = firstArg() }
    }

    private suspend fun errorOf(work: suspend () -> Any?): DomainError? =
        (resultOf { work() }.exceptionOrNull() as? DomainException)?.error

    @Test
    fun `the first time Google asks, and the app remembers whose Drive it was`() = runTest {
        assertThat(connection.connect()).isSameInstanceAs(google.screen)
        // The user chooses the account, also with several on the phone
        assertThat(google.asked).containsExactly(null)
        assertThat(connection.address.first()).isNull()

        assertThat(connection.onAnswered(google.yes)).isTrue()
        assertThat(connection.address.first()).isEqualTo("alex@example.com")
    }

    @Test
    fun `closing Google's screen changes nothing`() = runTest {
        connection.connect()

        assertThat(connection.onAnswered(null)).isFalse()
        assertThat(connection.address.first()).isNull()
    }

    @Test
    fun `a request gets a token for the connected account without anyone being asked`() = runTest {
        address.value = "alex@example.com"
        google.allowed += "alex@example.com"

        assertThat(connection.use { token -> "done with $token" }).isEqualTo("done with token-1")
        assertThat(google.asked).containsExactly("alex@example.com")
    }

    @Test
    fun `a token that is refused is thrown away, and a fresh one tried once`() = runTest {
        address.value = "alex@example.com"
        google.allowed += "alex@example.com"
        val tried = mutableListOf<String>()

        val result = connection.use { token ->
            tried += token
            if (token == "token-1") throw TokenRejectedException()
            "done"
        }

        assertThat(result).isEqualTo("done")
        assertThat(tried).containsExactly("token-1", "token-2").inOrder()
        assertThat(google.cleared).containsExactly("token-1")

        tried.clear()
        val error = errorOf {
            connection.use { token ->
                tried += token
                throw TokenRejectedException()
            }
        }
        assertThat(error).isEqualTo(DomainError.DRIVE_PERMISSION_NEEDED)
        assertThat(tried).hasSize(2)
    }

    @Test
    fun `when the permission is gone a request says so and shows nothing`() = runTest {
        assertThat(errorOf { connection.use { } }).isEqualTo(DomainError.DRIVE_NOT_CONNECTED)

        address.value = "alex@example.com"
        assertThat(errorOf { connection.use { } }).isEqualTo(DomainError.DRIVE_PERMISSION_NEEDED)
        // It still knows which Drive it was, to ask for the same one
        assertThat(connection.address.first()).isEqualTo("alex@example.com")
    }

    @Test
    fun `connecting again asks about the same account, and only if Google wants to`() = runTest {
        address.value = "sam@example.com"
        assertThat(connection.connect()).isSameInstanceAs(google.screen)
        assertThat(google.asked).containsExactly("sam@example.com")

        drive.account = "sam@example.com"
        google.allowed += "sam@example.com"
        assertThat(connection.connect()).isNull()
        assertThat(connection.address.first()).isEqualTo("sam@example.com")
    }

    @Test
    fun `an account that left the phone does not stand in the way of another`() = runTest {
        address.value = "old@example.com"

        assertThat(connection.connect()).isSameInstanceAs(google.screen)
        assertThat(google.asked).containsExactly("old@example.com", null).inOrder()
    }

    @Test
    fun `a token from before the permission was taken away does not count`() = runTest {
        address.value = "alex@example.com"
        google.allowed += "alex@example.com"
        drive.refused += "token-1"

        assertThat(connection.connect()).isNull()
        assertThat(google.cleared).containsExactly("token-1")

        drive.refused += listOf("token-2", "token-3")
        assertThat(errorOf { connection.connect() }).isEqualTo(DomainError.DRIVE_PERMISSION_NEEDED)
    }

    @Test
    fun `disconnecting forgets the address, and leaves the permission for the sake of the backups`() = runTest {
        address.value = "alex@example.com"
        google.allowed += "alex@example.com"

        connection.disconnect()

        assertThat(connection.address.first()).isNull()
        assertThat(google.allowed).containsExactly("alex@example.com")
        assertThat(errorOf { connection.use { } }).isEqualTo(DomainError.DRIVE_NOT_CONNECTED)
    }

    @Test
    fun `the permission can be given back as well`() = runTest {
        // Nothing connected, nothing to give back
        assertThat(connection.giveBackPermission()).isTrue()

        address.value = "alex@example.com"
        google.allowed += "alex@example.com"
        assertThat(connection.giveBackPermission()).isTrue()
        assertThat(google.allowed).isEmpty()
        assertThat(connection.address.first()).isNull()
    }

    @Test
    fun `when Google can not be told the app forgets the account all the same`() = runTest {
        address.value = "alex@example.com"
        google.problem = DomainError.NO_INTERNET

        assertThat(connection.giveBackPermission()).isFalse()
        assertThat(connection.address.first()).isNull()
    }

    @Test
    fun `what Play services answer becomes a reason the user can do something about`() {
        fun reason(status: Int) = PlayServicesAuthorization.reasonFor(status)

        assertThat(reason(CommonStatusCodes.NETWORK_ERROR)).isEqualTo(DomainError.NO_INTERNET)
        assertThat(reason(CommonStatusCodes.SIGN_IN_REQUIRED)).isEqualTo(DomainError.DRIVE_PERMISSION_NEEDED)
        assertThat(reason(CommonStatusCodes.INVALID_ACCOUNT)).isEqualTo(DomainError.DRIVE_PERMISSION_NEEDED)
        assertThat(reason(CommonStatusCodes.DEVELOPER_ERROR)).isEqualTo(DomainError.DRIVE_NOT_SET_UP)
        assertThat(reason(CommonStatusCodes.API_NOT_CONNECTED)).isEqualTo(DomainError.NO_GOOGLE_SERVICES)
        assertThat(reason(CommonStatusCodes.INTERNAL_ERROR)).isEqualTo(DomainError.DRIVE_NO_ANSWER)
    }
}
