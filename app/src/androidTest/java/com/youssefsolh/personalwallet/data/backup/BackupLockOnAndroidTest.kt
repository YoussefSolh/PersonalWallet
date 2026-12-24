package com.youssefsolh.personalwallet.data.backup

import android.app.Instrumentation
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.backup.lock.LockedCopy
import com.youssefsolh.personalwallet.data.backup.lock.PasswordKey
import com.youssefsolh.personalwallet.data.local.toHex
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.BackupLock
import com.youssefsolh.personalwallet.domain.repository.BackupLockControl
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.security.KeyStore
import javax.inject.Inject
import kotlin.system.measureTimeMillis

/**
 * Locked backups with the encryption that this version of Android brings, and with its Keystore. A backup has to open
 * on every phone, whichever version made it.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class BackupLockOnAndroidTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var lock: BackupLock

    @Inject
    lateinit var control: BackupLockControl

    private val password get() = "my dog eats blue socks".toCharArray()

    @Before
    fun setUp() = hiltRule.inject()

    @After
    fun turnOff() = runBlocking { control.turnOff() }

    private suspend fun seal(text: String): ByteArray {
        val file = ByteArrayOutputStream()
        lock.seal(file).use { it.write(text.toByteArray()) }
        return file.toByteArray()
    }

    private suspend fun read(file: ByteArray, password: CharArray) = lock.open(file.inputStream(), password).use { String(it.readBytes()) }

    @Test
    fun aBackupIsLockedWithoutAskingAndOpensWithThePassword() = runBlocking<Unit> {
        control.turnOn(password)
        assertThat(control.state.first()).isEqualTo(BackupLockState.ON)
        // Longer than one piece
        val text = "0123456789".repeat(20_000)
        val file = seal(text)
        assertThat(lock.isLocked(file.inputStream().buffered())).isTrue()
        assertThat(read(file, password)).isEqualTo(text)
        assertThat(errorOf { read(file, "another password".toCharArray()) }).isEqualTo(DomainError.WRONG_PASSWORD)
    }

    @Test
    fun whenTheKeystoreHasLostTheKeyThePasswordBringsItBack() = runBlocking<Unit> {
        control.turnOn(password)
        val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val aliases = keystore.aliases().toList().filter { it.startsWith("backup_lock_") }
        assertThat(aliases).hasSize(1)
        keystore.deleteEntry(aliases.single())

        assertThat(errorOf { seal("records") }).isEqualTo(DomainError.BACKUP_LOCK_NEEDS_PASSWORD)
        assertThat(lock.isOn.first()).isTrue()
        assertThat(control.state.first()).isEqualTo(BackupLockState.NEEDS_PASSWORD)

        assertThat(control.confirm(password)).isTrue()
        assertThat(control.state.first()).isEqualTo(BackupLockState.ON)
        assertThat(read(seal("records"), password)).isEqualTo("records")
    }

    /** The same files that the unit tests and scripts/open_backup.py open. */
    @Test
    fun filesOfVersion1OpenOnThisAndroid() = runBlocking<Unit> {
        assertThat(read(fixedFile("version-1.backup"), "correct horse battery staple".toCharArray()))
            .isEqualTo(String(fixedFile("backup.json")))
        assertThat(read(fixedFile("version-1-long.backup"), "Ünï côdé – كلمة سر 🐢".toCharArray())).isEqualTo("0123456789".repeat(7_000))
    }

    private fun fixedFile(name: String): ByteArray =
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { it.readBytes() }

    /** The keys come from Python's hashlib and unicodedata. The app and every tool have to arrive at the same ones. */
    @Test
    fun passwordsMakeTheSameKeysAsOnEveryOtherSystem() {
        val salt = ByteArray(16) { it.toByte() }
        val known = mapOf(
            "my dog eats blue socks" to "a0480d323d0efc1f30c71e48febdef897ca324d03ace3741e0a2261f7876db60",
            "  Cafe\u0301 \u00fcn\u00ef " to "7d5f7138214b438fe56256b05cefd2adf76d311488bc641481a2685af4be3fed",
            "\u0643\u0644\u0645\u0629 \u0645\u0631\u0648\u0631" to "ca74ed82900857476a4731f9601780aa3e385303ed838c804eb829dfffa9bee0",
            "🐢🎈 👩\u200D👩\u200D👧" to "86603225876732056ecbbfa2d871f452a26ca09069e001a5d7f98babaefb2e06",
            "\uff41\uff42\uff43\uff11\uff12\uff13" to "7ff3e07f811712f0fcdb18eb50a361bdcc3602a03ca01c7b1b11f9e9ff288f22",
            "\u09aa\u09be\u09b8\u0993\u09df\u09be\u09b0\u09cd\u09a1" to "2ab43b4407250314982054c52a30d46fc0b3392be72b283a612620adbef7c041"
        )
        for ((password, key) in known) {
            assertWithMessage(password).that(PasswordKey.derive(password.toCharArray(), salt, 1_000).toHex()).isEqualTo(key)
            val bytes = PasswordKey.bytesOf(password.toCharArray())
            assertWithMessage(password).that(PasswordKey.deriveStepByStep(bytes, salt, 1_000).toHex()).isEqualTo(key)
        }
    }

    /** Not a test that could fail for a slow machine: it writes the time into the report. */
    @Test
    fun aPasswordTakesItsTime() {
        val time = measureTimeMillis { PasswordKey.derive(password, ByteArray(16), LockedCopy.ROUNDS) }
        report("One try of a password: $time ms for ${LockedCopy.ROUNDS} rounds")
        assertThat(time).isLessThan(60_000L)
    }

    private fun report(text: String) = InstrumentationRegistry.getInstrumentation()
        .sendStatus(0, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\n$text\n") })

    private suspend fun errorOf(action: suspend () -> Unit): DomainError? = try {
        action()
        null
    } catch (e: DomainException) {
        e.error
    }
}
