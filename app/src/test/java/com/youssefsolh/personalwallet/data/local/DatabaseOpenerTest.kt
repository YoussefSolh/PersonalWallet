package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.local.entity.PersonDebtEntity
import com.youssefsolh.personalwallet.data.local.entity.TransactionEntity
import com.youssefsolh.personalwallet.data.local.entity.WalletEntity
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import com.youssefsolh.personalwallet.testutil.fakeSqlCipher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.security.ProviderException

/**
 * Every way the start of the app can go, with real files and the real Room. The Keystore, SQLCipher and the library
 * for the old key file are stand-ins; DatabaseKeyTest runs the same on a device with the real ones.
 */
@RunWith(RobolectricTestRunner::class)
class DatabaseOpenerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = DatabaseFiles(context)
    private val vault = FakeKeyVault()
    private val openers = mutableListOf<DatabaseOpener>()

    /** How long it paused before it asked the Keystore again, and what happens meanwhile. */
    private val pauses = mutableListOf<Long>()
    private var duringPause: () -> Unit = {}

    /** The old key file of these tests holds the secret as it is, but needs a key in the Keystore like the real one. */
    private fun readOldKey(file: File): ByteArray = try {
        checkNotNull(vault.find(MASTER_KEY)) { "The Keystore shows no key" }
        file.readBytes()
    } catch (e: Exception) {
        throw DatabaseKeyException("Could not read ${file.name}", e)
    }

    /** What happens when the app is started: nothing is in memory yet. */
    private fun startApp(files: DatabaseFiles = this.files): DatabaseOpener {
        openers.forEach { it.close() }
        val pause = { milliseconds: Long ->
            pauses += milliseconds
            duringPause()
        }
        return DatabaseOpener(
            context, files, DatabaseKeyStore(files, vault, ::readOldKey, pause), DatabaseRecovery(context, files), ::fakeSqlCipher
        ).also { openers += it }
    }

    private fun DatabaseOpener.sql() = database.openHelper.writableDatabase

    private fun DatabaseOpener.addWallet(name: String, balance: String = "1") = database.addWallet(name, balance)

    private fun WalletDatabase.addWallet(name: String, balance: String = "1") = runBlocking {
        walletDao().insertWallet(WalletEntity(id = name, userId = USER, name = name, balance = balance))
    }

    private fun DatabaseOpener.addTransaction() = runBlocking {
        database.transactionDao().insertTransaction(
            TransactionEntity(
                id = "tea", userId = USER, amount = "0", type = "EXPENSE", description = "", categoryId = "", fromWalletId = "First",
                toWalletId = null
            )
        )
    }

    private fun DatabaseOpener.addDebt() = runBlocking {
        database.personDebtDao().insertDebt(
            PersonDebtEntity(
                id = "debt", userId = USER, person = "Sam", direction = DebtDirection.entries.first().name, amount = "5",
                currency = "USD", description = "", date = 0, dueDate = null, transactionId = null, createdAt = 0, updatedAt = 0
            )
        )
    }

    private fun DatabaseOpener.wallets(): List<String> = runBlocking {
        database.walletDao().getAllWalletsSync(USER).map { it.name }
    }

    private fun DatabaseOpener.close() = database.close()

    /** Makes a database the way [startApp] does, but without its help. */
    private fun makeDatabase(file: File, secret: ByteArray, wallet: String?) {
        val database = WalletDatabase.buildDatabase(context, fakeSqlCipher(secret), file.name)
        database.openHelper.writableDatabase
        if (wallet != null) database.addWallet(wallet)
        database.close()
    }

    /** What the app left on the phone before there were key files. */
    private fun useOldVersion(secret: ByteArray = OLD_SECRET, wallet: String? = "Cash") {
        if (MASTER_KEY !in vault.keys) vault.create(MASTER_KEY)
        files.oldKey.parentFile!!.mkdirs()
        files.oldKey.writeBytes(secret)
        makeDatabase(files.database, secret, wallet)
    }

    private fun useNewVersion() = startApp().addWallet("Cash")

    /** As if this was another phone. */
    private fun startOver() {
        openers.forEach { it.close() }
        openers.clear()
        folders().forEach { folder -> folder.listFiles().orEmpty().forEach { it.deleteRecursively() } }
        context.getSharedPreferences("db_recovery", Context.MODE_PRIVATE).edit().clear().commit()
        vault.keys.clear()
        vault.error = null
        vault.showsNothing = false
        pauses.clear()
    }

    private fun folders() = listOf(files.database, files.key, files.oldKey).mapNotNull { it.parentFile }.distinct()

    /** Name and content of every file that has to do with the database. */
    private fun allFiles(): Map<String, List<Byte>> = folders().flatMap { it.listFiles().orEmpty().asList() }
        .filterNot { it.name.endsWith("-journal") || it.name == "db_recovery.xml" }
        .associate { it.name to it.readBytes().asList() }

    private fun problemOf(opener: DatabaseOpener) =
        assertThrows(DatabaseKeyException::class.java) { opener.sql() }

    private fun problemWithNothingChanged(): DatabaseKeyException {
        openers.forEach { it.close() }
        val before = allFiles()
        val keys = vault.keys.toMap()
        val problem = problemOf(startApp())
        assertThat(allFiles()).isEqualTo(before)
        assertThat(vault.keys).isEqualTo(keys)
        assertThat(DatabaseRecovery.pendingNotice(context)).isNull()
        assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isFalse()
        return problem
    }

    @After
    fun tearDown() = openers.forEach { it.close() }

    // Finding the key

    @Test
    fun `a phone without anything gets a key that SQLCipher uses as it is`() {
        startApp().addWallet("Cash")
        assertThat(String(DatabaseKeyFile(files.key, vault).read())).matches("x'[0-9a-f]{64}'")
        assertThat(files.oldKey.exists()).isFalse()
        assertThat(pauses).isEmpty()

        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(vault.keys).hasSize(1)
    }

    @Test
    fun `making the database object opens nothing`() {
        vault.error = ProviderException("Keystore operation failed")
        startApp().database.walletDao()
        assertThat(files.database.exists()).isFalse()
        assertThat(pauses).isEmpty()
    }

    @Test
    fun `the key of an older version is copied to a key file and stays where it was`() {
        useOldVersion()
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(DatabaseKeyFile(files.key, vault).read()).isEqualTo(OLD_SECRET)
        assertThat(files.oldKey.readBytes()).isEqualTo(OLD_SECRET)

        // From now on the key file is enough
        files.oldKey.delete()
        vault.delete(MASTER_KEY)
        assertThat(startApp().wallets()).containsExactly("Cash")
    }

    @Test
    fun `the old key goes on being used when it can't be copied`() {
        useOldVersion()
        // In the way of the temporary file
        File("${files.key.path}.new", "folder").mkdirs()
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(files.key.exists()).isFalse()
        assertThat(vault.keys.keys).containsExactly(MASTER_KEY)
    }

    @Test
    fun `a database without a key gets no new one`() {
        useNewVersion()
        openers.forEach { it.close() }
        files.key.delete()
        assertThat(problemWithNothingChanged().mayPass).isFalse()
        assertThat(pauses).isEmpty()
    }

    @Test
    fun `a key without a database is kept and used`() {
        useNewVersion()
        openers.forEach { it.close() }
        val key = files.key.readBytes()
        context.deleteDatabase(files.database.name)
        assertThat(startApp().wallets()).isEmpty()
        assertThat(files.key.readBytes()).isEqualTo(key)
    }

    @Test
    fun `a fault of the Keystore that passes only takes time`() {
        for (prepare in listOf({ useNewVersion() }, { useOldVersion() })) {
            prepare()
            vault.error = ProviderException("Keystore operation failed")
            duringPause = { if (pauses.size == 2) vault.error = null }
            assertThat(startApp().wallets()).containsExactly("Cash")
            assertThat(pauses).containsExactly(500L, 1_000L).inOrder()
            startOver()
        }
    }

    @Test
    fun `a fault that stays changes nothing, and the same app can try again`() {
        useNewVersion()
        val faults = listOf(
            { vault.error = ProviderException("Keystore operation failed") },
            { vault.showsNothing = true }
        )
        for (cause in faults) {
            cause()
            pauses.clear()
            assertThat(problemWithNothingChanged().mayPass).isTrue()
            assertThat(pauses).containsExactly(500L, 1_000L, 2_000L).inOrder()

            val opener = openers.last()
            vault.error = null
            vault.showsNothing = false
            assertThat(opener.wallets()).containsExactly("Cash")
        }
    }

    @Test
    fun `a fault that stays changes nothing on a phone with an old key either`() {
        useOldVersion()
        vault.showsNothing = true
        problemWithNothingChanged()
        vault.showsNothing = false
        vault.error = ProviderException("Keystore operation failed")
        problemWithNothingChanged()
        // Really gone, for example after the data was copied to another phone
        vault.error = null
        vault.keys.clear()
        problemWithNothingChanged()
    }

    @Test
    fun `without the Keystore a new phone does not start with a weak key`() {
        vault.error = ProviderException("Keystore operation failed")
        problemOf(startApp())
        assertThat(allFiles()).isEmpty()
        vault.error = null
        assertThat(openers.last().wallets()).isEmpty()
    }

    @Test
    fun `a key that does not fit changes nothing and is not tried again`() {
        useNewVersion()
        openers.forEach { it.close() }
        files.key.delete()
        DatabaseKeyFile(files.key, vault).write("another".toByteArray())
        val problem = problemWithNothingChanged()
        assertThat(problem.mayPass).isFalse()
        assertThat(problem).hasCauseThat().hasMessageThat().contains("file is not a database")
        assertThat(pauses).isEmpty()
    }

    @Test
    fun `when the key file holds another key, the old one is tried as well`() {
        useOldVersion()
        DatabaseKeyFile(files.key, vault).write("another".toByteArray())
        val key = files.key.readBytes()
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(files.key.readBytes()).isEqualTo(key)
    }

    @Test
    fun `a damaged key file changes nothing`() {
        useNewVersion()
        files.key.writeBytes(files.key.readBytes().copyOf(30))
        assertThat(problemWithNothingChanged().mayPass).isFalse()
    }

    @Test
    fun `a damaged key file is kept, and the old key makes a new one`() {
        useOldVersion()
        startApp().sql()
        val damaged = files.key.readBytes().copyOf(30)
        files.key.writeBytes(damaged)

        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(DatabaseKeyFile(files.key, vault).read()).isEqualTo(OLD_SECRET)
        assertThat(files.keySetAside(files.keyTimes().single()).readBytes()).isEqualTo(damaged)
        assertThat(pauses).isEmpty()
    }

    @Test
    fun `an interrupted attempt to write the key file is made up for`() {
        val unfinished = File("${files.key.path}.new")
        unfinished.writeBytes(ByteArray(20))
        startApp().addWallet("Cash")
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(unfinished.exists()).isFalse()
    }

    @Test
    fun `the same while the key of an older version was copied`() {
        useOldVersion()
        File("${files.key.path}.new").writeBytes(ByteArray(20))
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(DatabaseKeyFile(files.key, vault).read()).isEqualTo(OLD_SECRET)
    }

    // Starting empty

    @Test
    fun `starting empty keeps the database and its key as a pair`() {
        useOldVersion()
        startApp().sql()
        openers.forEach { it.close() }
        val before = allFiles()
        vault.showsNothing = true
        val opener = startApp()
        problemOf(opener)

        opener.setAside()
        val time = files.databaseTimes().single()
        assertThat(files.keyTimes()).containsExactly(time)
        assertThat(allFiles()).containsExactly(
            files.databaseSetAside(time).name, before[files.database.name],
            files.keySetAside(time).name, before[files.key.name],
            files.oldKeySetAside(time).name, before[files.oldKey.name]
        )
        assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isTrue()

        // The Keystore makes and shows new keys, but not the old ones
        vault.showsNothing = false
        val lost = vault.keys.toMap()
        vault.keys.clear()
        assertThat(opener.wallets()).isEmpty()
        opener.addWallet("New")
        assertThat(startApp().wallets()).containsExactly("New")
        assertThat(DatabaseRecovery.pendingNotice(context)).isNull()
        assertThat(vault.keys.keys.intersect(lost.keys)).isEmpty()
    }

    @Test
    fun `a database that was opened after all is not set aside`() {
        useNewVersion()
        vault.showsNothing = true
        val opener = startApp()
        problemOf(opener)
        // The widget was luckier in the meantime
        vault.showsNothing = false
        opener.sql()

        opener.setAside()
        assertThat(opener.wallets()).containsExactly("Cash")
        assertThat(files.databaseTimes()).isEmpty()
        assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isFalse()
    }

    @Test
    fun `when the fault passes just then, starting empty shows the data`() {
        useNewVersion()
        vault.showsNothing = true
        val opener = startApp()
        problemOf(opener)
        opener.setAside()
        vault.showsNothing = false
        assertThat(opener.wallets()).containsExactly("Cash")
    }

    // Bringing back what was set aside

    /** Leaves an app without wallets, and "Cash" set aside. The key of "Cash" is not in the Keystore meanwhile. */
    private fun startEmptyWithout(key: String = vault.keys.keys.single()): () -> Unit {
        val lost = vault.keys.getValue(key)
        vault.keys.remove(key)
        val opener = startApp()
        problemOf(opener)
        opener.setAside()
        assertThat(opener.wallets()).isEmpty()
        return { vault.keys[key] = lost }
    }

    @Test
    fun `an empty app gives way to the old database once that can be opened again`() {
        useNewVersion()
        val findKey = startEmptyWithout()
        assertThat(startApp().wallets()).isEmpty()
        assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isTrue()

        findKey()
        pauses.clear()
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(DatabaseRecovery.pendingNotice(context)).isEqualTo(RecoveryNotice.BROUGHT_BACK)
        assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isFalse()
        assertThat(files.databaseTimes()).isEmpty()
        assertThat(files.keyTimes()).isEmpty()
        // The empty one is not thrown away either
        assertThat(allFiles().keys.filter { DatabaseFiles.EMPTY in it }).hasSize(2)
        assertThat(pauses).isEmpty()

        DatabaseRecovery.acknowledgeNotice(context)
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(DatabaseRecovery.pendingNotice(context)).isNull()
    }

    @Test
    fun `the empty wallet of a first start does not stand in the way`() {
        useNewVersion()
        val findKey = startEmptyWithout()
        startApp().addWallet("First", balance = "0.00")
        findKey()
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(DatabaseRecovery.pendingNotice(context)).isEqualTo(RecoveryNotice.BROUGHT_BACK)
    }

    @Test
    fun `an app that something was entered into stays as it is`() {
        val additions = listOf<DatabaseOpener.() -> Unit>(
            { addWallet("New") },
            { addDebt() },
            { addWallet("First", balance = "0"); addWallet("Second", balance = "0") },
            { addWallet("First", balance = "0"); addTransaction() }
        )
        for (add in additions) {
            useNewVersion()
            val findKey = startEmptyWithout()
            startApp().add()
            findKey()
            openers.forEach { it.close() }
            val before = allFiles()
            assertThat(startApp().wallets()).doesNotContain("Cash")
            openers.forEach { it.close() }
            assertThat(allFiles()).isEqualTo(before)
            assertThat(DatabaseRecovery.pendingNotice(context)).isNull()
            startOver()
        }
    }

    @Test
    fun `an app that can't be opened itself stays as it is`() {
        useNewVersion()
        val findKey = startEmptyWithout()
        vault.keys.clear()
        findKey()
        openers.forEach { it.close() }
        val before = allFiles()
        problemOf(startApp())
        assertThat(allFiles()).isEqualTo(before)
    }

    @Test
    fun `a pair from an older version comes back although its times differ`() {
        useOldVersion()
        assertThat(files.database.renameTo(files.databaseSetAside(1_700_000_003_500))).isTrue()
        assertThat(files.oldKey.renameTo(files.oldKeySetAside(1_700_000_000_000))).isTrue()
        files.oldKeySetAside(1_600_000_000_000).writeBytes("from another time".toByteArray())
        // The database it went on with, and a notice that the user has not read yet
        useOldVersion("the next key".toByteArray(), wallet = null)
        context.getSharedPreferences("db_recovery", Context.MODE_PRIVATE).edit()
            .putString("quarantined_file", "wallet_database.unreadable-1700000003500")
            .putBoolean("auto_backup_held", true).commit()
        assertThat(DatabaseRecovery.pendingNotice(context)).isEqualTo(RecoveryNotice.STARTED_EMPTY)

        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(DatabaseRecovery.pendingNotice(context)).isEqualTo(RecoveryNotice.BROUGHT_BACK)
        assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isFalse()
        assertThat(files.oldKey.readBytes()).isEqualTo(OLD_SECRET)
        assertThat(DatabaseKeyFile(files.key, vault).read()).isEqualTo(OLD_SECRET)
        assertThat(files.oldKeySetAside(1_600_000_000_000).exists()).isTrue()
        assertThat(startApp().wallets()).containsExactly("Cash")
    }

    @Test
    fun `of several databases the latest one with something in it comes back`() {
        for ((time, wallet) in listOf(1_700_000_000_000 to "First", 1_700_000_000_001 to "Second", 1_700_000_000_002 to null)) {
            val secret = "secret $time".toByteArray()
            DatabaseKeyFile(files.keySetAside(time), vault).write(secret)
            makeDatabase(files.databaseSetAside(time), secret, wallet)
        }
        assertThat(startApp().wallets()).containsExactly("Second")
        assertThat(files.databaseTimes()).containsExactly(1_700_000_000_002, 1_700_000_000_000)
    }

    @Test
    fun `a database that this version of the app can't use does not come back`() {
        useNewVersion()
        val findKey = startEmptyWithout()
        findKey()
        val setAside = files.databaseSetAside(files.databaseTimes().single())
        SQLiteDatabase.openDatabase(setAside.path, null, SQLiteDatabase.OPEN_READWRITE).use { it.version = WalletDatabase.VERSION + 1 }
        val opener = startApp()
        assertThat(opener.wallets()).isEmpty()
        opener.addWallet("New")
        assertThat(startApp().wallets()).containsExactly("New")
        assertThat(setAside.exists()).isTrue()
    }

    // Being interrupted

    /** Files that can be renamed [steps] times. Then the phone is switched off. */
    private fun filesThatStopAfter(steps: Int): DatabaseFiles {
        var left = steps
        return DatabaseFiles(context, rename = { from, to -> if (left-- > 0) from.renameTo(to) else throw IOException("Off") })
    }

    /** Runs [action] so often that it is interrupted at each step once, and calls [check] after the next start. */
    private fun interruptAtEachStep(prepare: () -> Unit, action: (DatabaseFiles) -> Unit, check: (steps: Int) -> Unit): Int {
        var steps = 0
        while (true) {
            prepare()
            val finished = try {
                action(filesThatStopAfter(steps))
                true
            } catch (e: IOException) {
                false
            }
            check(steps)
            startOver()
            if (finished) return steps
            steps++
        }
    }

    @Test
    fun `starting empty can be interrupted anywhere`() {
        val steps = interruptAtEachStep(
            prepare = {
                useOldVersion()
                startApp().sql()
                openers.forEach { it.close() }
                vault.showsNothing = true
            },
            action = { files -> DatabaseRecovery(context, files).setAside() },
            check = { steps ->
                // The next start finishes it, although it is still not possible to read a key
                val opener = startApp()
                problemOf(opener)
                val time = files.databaseTimes().single()
                assertWithMessage("after $steps steps").that(files.keyTimes()).containsExactly(time)
                assertThat(files.key.exists() || files.oldKey.exists() || files.database.exists()).isFalse()
                assertThat(files.plannedMoves.exists()).isFalse()
                assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isTrue()
                vault.showsNothing = false
                assertThat(opener.wallets()).containsExactly("Cash")
            }
        )
        assertThat(steps).isAtLeast(3)
    }

    @Test
    fun `bringing back can be interrupted anywhere`() {
        val steps = interruptAtEachStep(
            prepare = {
                useNewVersion()
                val findKey = startEmptyWithout()
                findKey()
                openers.forEach { it.close() }
            },
            action = { files ->
                DatabaseRecovery(context, files).bringBack(files.databaseTimes().single(), files.keyTimes().single())
            },
            check = { steps ->
                assertWithMessage("after $steps steps").that(startApp().wallets()).containsExactly("Cash")
                assertThat(DatabaseRecovery.pendingNotice(context)).isEqualTo(RecoveryNotice.BROUGHT_BACK)
                assertThat(DatabaseRecovery.isAutoBackupHeld(context)).isFalse()
                assertThat(files.plannedMoves.exists()).isFalse()
                assertThat(allFiles().keys.filter { DatabaseFiles.EMPTY in it }).hasSize(2)
                assertThat(startApp().wallets()).containsExactly("Cash")
            }
        )
        assertThat(steps).isAtLeast(4)
    }

    @Test
    fun `finishing twice does no harm`() {
        useNewVersion()
        val findKey = startEmptyWithout()
        findKey()
        val (databaseTime, keyTime) = files.databaseTimes().single() to files.keyTimes().single()
        assertThat(startApp().wallets()).containsExactly("Cash")
        openers.forEach { it.close() }
        // Everything was moved, but the phone was switched off before the plan was deleted
        files.plannedMoves.writeText("0 $databaseTime $keyTime")
        assertThat(startApp().wallets()).containsExactly("Cash")
        assertThat(files.plannedMoves.exists()).isFalse()
    }

    // Deleting everything

    @Test
    fun `when all data is deleted, nothing that was set aside stays`() {
        useNewVersion()
        startEmptyWithout()()
        startApp().sql()
        assertThat(allFiles().keys.any { DatabaseFiles.EMPTY in it }).isTrue()
        DatabaseKeyFile(files.keySetAside(1), vault).write(OLD_SECRET)
        files.oldKeySetAside(2).writeBytes(OLD_SECRET)
        files.databaseSetAside(3).writeBytes(OLD_SECRET)

        DatabaseRecovery.deleteQuarantined(context)
        DatabaseKeyStore.deleteUnreadableCopies(context)
        assertThat(allFiles().keys).containsExactly(files.database.name, files.key.name)
        assertThat(DatabaseRecovery.pendingNotice(context)).isNull()
        assertThat(startApp().wallets()).containsExactly("Cash")
    }

    private companion object {
        const val USER = "u"
        const val MASTER_KEY = "master"
        val OLD_SECRET = ByteArray(32) { (it * 7).toByte() }
    }
}
