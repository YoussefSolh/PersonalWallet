package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.database.sqlite.SQLiteException
import android.util.Base64
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.entity.WalletEntity
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Opening the database with the phone's own Keystore, the real SQLCipher and the real library for the old key file.
 * DatabaseOpenerTest covers more cases with stand-ins for these. The files have names of their own, because other
 * tests use the app's database.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseKeyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = DatabaseFiles(context, "key_test_database", "key_test_key", "key_test_prefs")
    private val keystore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val aliasesBefore = keystore.aliases().toList()
    private var opener: DatabaseOpener? = null

    @Before
    @After
    fun cleanUp() {
        opener?.database?.close()
        // Android keeps preferences in memory, and would give them to the next test after their file is gone
        context.deleteSharedPreferences(files.oldKeyName)
        folders().flatMap { it.listFiles().orEmpty().asList() }.filter { it.name.startsWith("key_test_") }.forEach { it.delete() }
        (keystore.aliases().toList() - aliasesBefore.toSet()).forEach(keystore::deleteEntry)
        // These two are shared with the app
        DatabaseRecovery.acknowledgeNotice(context)
        DatabaseRecovery.releaseAutoBackup(context)
    }

    private fun folders() = listOf(files.database, files.key, files.oldKey).mapNotNull { it.parentFile }.distinct()

    /** Name and content of the test's files, and the names of the keys in the Keystore. */
    private fun everything(): Pair<Map<String, List<Byte>>, Set<String>> {
        opener?.database?.close()
        val content = folders().flatMap { it.listFiles().orEmpty().asList() }
            .filter { it.name.startsWith("key_test_") && !it.name.endsWith("-journal") }
            .associate { it.name to it.readBytes().asList() }
        return content to keystore.aliases().toList().toSet()
    }

    private fun startApp(): WalletDatabase {
        opener?.database?.close()
        return DatabaseOpener.create(context, files).also { opener = it }.database
    }

    private fun WalletDatabase.addWallet(name: String) = runBlocking {
        walletDao().insertWallet(WalletEntity(id = name, userId = USER, name = name, balance = "1"))
    }

    private fun WalletDatabase.wallets(): List<String> = runBlocking { walletDao().getAllWalletsSync(USER).map { it.name } }

    /** What the app left on the phone before there were key files, with a wallet "Cash". */
    private fun useOldVersion() {
        val secret = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val preferences = EncryptedSharedPreferences.create(
            context,
            files.oldKeyName,
            MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        assertThat(preferences.edit().putString("db_passphrase", Base64.encodeToString(secret, Base64.NO_WRAP)).commit()).isTrue()
        System.loadLibrary("sqlcipher")
        val database = WalletDatabase.buildDatabase(context, SupportOpenHelperFactory(secret), files.database.name)
        database.addWallet("Cash")
        database.close()
    }

    private fun opensWith(password: ByteArray): Boolean = try {
        SQLiteDatabase.openDatabase(files.database.path, password, null, SQLiteDatabase.OPEN_READONLY, null, null).close()
        true
    } catch (e: SQLiteException) {
        false
    }

    /** Opening fails with the app's own exception, and leaves files and Keystore as they were. */
    private fun assertThatNothingIsChangedByFailing() {
        val before = everything()
        val database = startApp()
        assertThrows(DatabaseKeyException::class.java) { database.openHelper.writableDatabase }
        assertThat(everything()).isEqualTo(before)
        assertThat(DatabaseRecovery.pendingNotice(context)).isNull()
        assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isFalse()
    }

    @Test
    fun aNewDatabaseUsesItsKeyAsItIs() {
        startApp().addWallet("Cash")
        assertThat(startApp().wallets()).containsExactly("Cash")
        opener!!.database.close()

        val secret = String(DatabaseKeyFile(files.key, AndroidKeyVault).read())
        assertThat(secret).matches("x'[0-9a-f]{64}'")
        // SQLCipher takes a key and the salt of the file together only as they are, never as a password. That this opens
        // the database shows that the key was not taken for a password when the database was made.
        val salt = files.database.readBytes().copyOf(16).toHex()
        assertThat(opensWith("${secret.dropLast(1)}$salt'".toByteArray())).isTrue()
        assertThat(opensWith(secret.toByteArray().also { it[2] = if (it[2] == 'a'.code.toByte()) 'b'.code.toByte() else 'a'.code.toByte() })).isFalse()
    }

    @Test
    fun withoutItsKeystoreKeyNothingIsChanged() {
        startApp().addWallet("Cash")
        assertThat(files.key.exists()).isTrue()
        val aliases = keystore.aliases().toList() - aliasesBefore.toSet()
        assertThat(aliases).hasSize(1)
        keystore.deleteEntry(aliases.single())
        assertThatNothingIsChangedByFailing()
    }

    @Test
    fun aKeyThatDoesNotFitChangesNothing() {
        startApp().addWallet("Cash")
        opener!!.database.close()
        files.key.delete()
        DatabaseKeyFile(files.key, AndroidKeyVault).write("x'${"0".repeat(64)}'".toByteArray())
        assertThatNothingIsChangedByFailing()
    }

    @Test
    fun aDatabaseWithTheOldKindOfKeyOpens() {
        useOldVersion()
        val oldKey = files.oldKey.readBytes()
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(files.oldKey.readBytes()).isEqualTo(oldKey)

        // The key has been copied, so the old file and its master key are not needed any more
        files.oldKey.delete()
        if (MASTER_KEY !in aliasesBefore) keystore.deleteEntry(MASTER_KEY)
        assertThat(startApp().wallets()).containsExactly("Cash")
    }

    @Test
    fun theOldKindOfKeyIsReplacedByOneThatOpensQuicker() {
        useOldVersion()
        val oldKey = files.oldKey.readBytes()
        assertThat(startApp().wallets()).containsExactly("Cash")
        val database = files.database.readBytes()
        opener!!.replacePassword()
        assertThat(String(DatabaseKeyFile(files.key, AndroidKeyVault).read())).matches("x'[0-9a-f]{64}'")
        assertThat(files.oldKey.readBytes()).isEqualTo(oldKey)
        assertThat(files.database.readBytes()).isEqualTo(database)

        // It opens the database, and so does the old key when the new one is lost
        startApp().addWallet("Bank")
        assertThat(startApp().wallets()).containsExactly("Cash", "Bank")
        opener!!.database.close()
        assertThat(files.key.delete()).isTrue()
        assertThat(startApp().wallets()).containsExactly("Cash", "Bank")
    }

    /** After the first start of this version, and what it leaves for later. Returns the password. */
    private fun useOldVersionAndReplaceItsPassword(): ByteArray {
        useOldVersion()
        assertThat(startApp().wallets()).containsExactly("Cash")
        opener!!.replacePassword()
        assertThat(String(DatabaseKeyFile(files.key, AndroidKeyVault).read())).matches("x'[0-9a-f]{64}'")
        return OldDatabaseKey(context, AndroidKeyVault, files.oldKeyName).read(files.oldKey)
    }

    /** SQLCipher keeps 16 random bytes at the beginning of the file, which are part of every key it makes of a password. */
    private fun salt() = files.database.readBytes().copyOf(16).asList()

    @Test
    fun thePasswordGoesOnOpeningWhatIsWrittenWithTheKey() {
        useOldVersionAndReplaceItsPassword()
        val salt = salt()
        val database = startApp()
        database.addWallet("Bank")
        // Writes every page of the file anew, and then checks all of them
        runBlocking {
            RoomDataMaintenance(database).forgetSizes()
            assertThat(RoomDataMaintenance(database).tidyUp(System.currentTimeMillis())).isTrue()
        }
        database.close()
        assertThat(salt()).isEqualTo(salt)

        assertThat(files.key.delete()).isTrue()
        assertThat(startApp().wallets()).containsExactly("Cash", "Bank")
    }

    @Test
    fun whenTheKeystoreLosesItsNewestKeyThePasswordIsStillThere() {
        useOldVersion()
        assertThat(startApp().wallets()).containsExactly("Cash")
        val aliases = keystore.aliases().toList()
        opener!!.replacePassword()
        val newest = keystore.aliases().toList() - aliases.toSet()
        assertThat(newest).hasSize(1)
        keystore.deleteEntry(newest.single())

        assertThat(startApp().wallets()).containsExactly("Cash")
        // And once more from the beginning
        opener!!.replacePassword()
        assertThat(String(DatabaseKeyFile(files.key, AndroidKeyVault).read())).matches("x'[0-9a-f]{64}'")
        assertThat(startApp().wallets()).containsExactly("Cash")
    }

    /** Another file that was made with the same password has other random bytes, and so another key. */
    @Test
    fun anotherFileWithTheSamePasswordOpensToo() {
        val password = useOldVersionAndReplaceItsPassword()
        opener!!.database.close()
        val salt = salt()
        assertThat(files.database.delete()).isTrue()
        WalletDatabase.buildDatabase(context, SupportOpenHelperFactory(password), files.database.name).run {
            addWallet("Copy")
            close()
        }
        assertThat(salt()).isNotEqualTo(salt)

        assertThat(startApp().wallets()).containsExactly("Copy")
        // The key of the first file stays where it is
        val keyFile = files.key.readBytes()
        opener!!.replacePassword()
        assertThat(files.key.readBytes()).isEqualTo(keyFile)
        assertThat(startApp().wallets()).containsExactly("Copy")
    }

    @Test
    fun thePasswordCanBeReplacedWhileTheDatabaseIsWritten() {
        useOldVersion()
        val database = startApp()
        val names = Collections.synchronizedList(mutableListOf("Cash"))
        val isDone = AtomicBoolean()
        val writer = thread {
            while (!isDone.get()) {
                val name = "Wallet ${names.size}"
                database.addWallet(name)
                names += name
            }
        }
        try {
            assertThat(database.wallets()).contains("Cash")
            // When it meets a page that is only half written, it leaves everything as it is
            runCatching { opener!!.replacePassword() }
        } finally {
            isDone.set(true)
            writer.join()
        }
        assertThat(names.size).isGreaterThan(1)

        assertThat(startApp().wallets()).containsExactlyElementsIn(names)
        opener!!.database.close()
        assertThat(files.key.delete()).isTrue()
        assertThat(startApp().wallets()).containsExactlyElementsIn(names)
    }

    /** Copies the files in the middle of a transaction, as they are when the app or the phone goes off just then. */
    @Test
    fun aTransactionThatWasCutOffIsUndoneAndBothKeysGoOnOpening() {
        useOldVersionAndReplaceItsPassword()
        val salt = salt()
        val journal = File("${files.database.path}-journal")
        val sql = startApp().openHelper.writableDatabase
        // So little is kept in memory that the changes are in the file before they are complete
        sql.execSQL("PRAGMA cache_size = 5")
        val columns = "userId, name, balance, currency, createdAt, updatedAt, isDeleted, openingBalance, kind, isInTotal, isEveryday"
        sql.beginTransaction()
        repeat(3_000) { sql.execSQL("INSERT INTO wallets (id, $columns) SELECT 'cut $it', $columns FROM wallets WHERE id = 'Cash'") }
        val cutOff = listOf(files.database, journal).associateWith { it.readBytes() }
        sql.endTransaction()
        opener!!.database.close()
        assertThat(cutOff.getValue(journal).size).isGreaterThan(4096)

        for (isKeyFileThere in listOf(true, false)) {
            opener!!.database.close()
            cutOff.forEach { (file, content) -> file.writeBytes(content) }
            if (!isKeyFileThere) assertThat(files.key.delete()).isTrue()
            assertThat(startApp().wallets()).containsExactly("Cash")
            assertThat(salt()).isEqualTo(salt)
            runBlocking { assertThat(RoomDataMaintenance(opener!!.database).tidyUp(System.currentTimeMillis())).isTrue() }
        }
    }

    @Test
    fun theLogHoldsNoKey() {
        val start = "This test begins at ${System.nanoTime()}"
        Log.i("DatabaseKeyTest", start)
        val password = useOldVersionAndReplaceItsPassword()
        val key = String(DatabaseKeyFile(files.key, AndroidKeyVault).read()).drop(2).dropLast(1)
        startApp().addWallet("Bank")
        opener!!.database.close()
        // SQLCipher and the app write down what fails
        assertThat(opensWith("x'${"0".repeat(64)}'".toByteArray())).isFalse()
        files.key.writeBytes(ByteArray(10))
        assertThat(startApp().wallets()).containsExactly("Cash", "Bank")
        runCatching { DatabaseKeyFile(files.key, AndroidKeyVault).write(password) }.onFailure { Log.w("DatabaseKeyTest", it) }

        val log = ProcessBuilder("logcat", "-d").redirectErrorStream(true).start().inputStream.bufferedReader().use { it.readText() }
        assertThat(log).contains(start)
        for (secret in listOf(key, password.toHex(), Base64.encodeToString(password, Base64.NO_WRAP))) {
            assertThat(log.contains(secret, ignoreCase = true)).isFalse()
        }
    }

    @Test
    fun withoutTheOldMasterKeyNothingIsChanged() {
        useOldVersion()
        keystore.deleteEntry(MASTER_KEY)
        assertThatNothingIsChangedByFailing()
        assertThat(keystore.containsAlias(MASTER_KEY)).isFalse()
    }

    @Test
    fun startingEmptyKeepsTheOldDataAndBringsItBackWhenItCanBeRead() {
        startApp().addWallet("Cash")
        opener!!.database.close()
        val key = files.key.readBytes()
        files.key.writeBytes(ByteArray(10))
        val database = startApp()
        assertThrows(DatabaseKeyException::class.java) { database.openHelper.writableDatabase }

        opener!!.setAside()
        assertThat(database.wallets()).isEmpty()
        val time = files.databaseTimes().single()
        assertThat(files.keyTimes()).containsExactly(time)
        assertThat(startApp().wallets()).isEmpty()

        files.keySetAside(time).writeBytes(key)
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(DatabaseRecovery.pendingNotice(context)).isEqualTo(RecoveryNotice.BROUGHT_BACK)
    }

    @Test
    fun aPairSetAsideByAnOlderVersionComesBack() {
        useOldVersion()
        assertThat(files.oldKey.renameTo(files.oldKeySetAside(1_700_000_000_000))).isTrue()
        assertThat(files.database.renameTo(files.databaseSetAside(1_700_000_002_000))).isTrue()
        File("${files.database.path}-journal").delete()
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(files.oldKey.exists()).isTrue()
    }

    private companion object {
        const val USER = "u"
        const val MASTER_KEY = MasterKey.DEFAULT_MASTER_KEY_ALIAS
    }
}
