package com.youssefsolh.personalwallet.data.local

import android.content.Context
import android.database.MatrixCursor
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.fakeSqlCipher
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.RandomAccessFile
import java.math.BigDecimal

/** What a sound file gets is tested in RoomDataTest. Here a part of the file is damaged. */
@RunWith(RobolectricTestRunner::class)
class RoomDataMaintenanceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file: File = context.getDatabasePath("damaged.db")

    private fun <T> withDatabase(block: suspend (WalletDatabase) -> T): T {
        val database = WalletDatabase.buildDatabase(context, fakeSqlCipher(ByteArray(32)), file.name)
        return try {
            runBlocking { block(database) }
        } finally {
            database.close()
        }
    }

    @Test
    fun `a damaged file is reported and left as it is`() {
        withDatabase { database ->
            // Long ago deleted, so that they would be cleared away from a sound file
            repeat(400) { number ->
                val transaction = Transaction(
                    id = "t$number", amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "x".repeat(200),
                    categoryId = "food", fromWalletId = "w", toWalletId = null, timestamp = 1L, updatedAt = 1L, isDeleted = true
                )
                database.transactionDao().insertTransaction(transaction.toEntity("alex"))
            }
        }
        overwriteLastPage()
        val damaged = file.readBytes()

        val isSound = withDatabase { RoomDataMaintenance(it).tidyUp(now = System.currentTimeMillis()) }

        assertThat(isSound).isFalse()
        assertThat(file.readBytes().contentEquals(damaged)).isTrue()
    }

    @Test
    fun `once everything is deleted, the file does not tell any more how much there was`() = withDatabase { database ->
        val sqlite = database.openHelper.writableDatabase
        val sizeOfNew = file.length()
        database.withTransaction {
            repeat(2_000) { number ->
                val transaction = Transaction(
                    id = "t$number", amount = BigDecimal.ONE, type = TransactionType.EXPENSE, description = "x".repeat(200),
                    categoryId = "food", fromWalletId = "w", toWalletId = null, timestamp = number.toLong()
                )
                database.transactionDao().insertTransaction(transaction.toEntity("alex"))
            }
        }
        sqlite.execSQL("ANALYZE")
        assertThat(file.length()).isGreaterThan(3 * sizeOfNew)

        database.transactionDao().deleteAllTransactionsForUser("alex")
        RoomDataMaintenance(database).forgetSizes()

        assertThat(file.length()).isLessThan(2 * sizeOfNew)
        val known = sqlite.query("SELECT tbl FROM sqlite_stat1").use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }
        assertThat(known).doesNotContain("transactions")
    }

    @Test
    fun `a page that can't be decrypted is known before anything tries to read it`() = runBlocking {
        val sqlite: SupportSQLiteDatabase = mockk()
        every { sqlite.query("PRAGMA cipher_integrity_check") } returns MatrixCursor(arrayOf("cipher_integrity_check")).apply {
            addRow(arrayOf("HMAC verification failed for page 7"))
        }
        val database: WalletDatabase = mockk { every { openHelper.writableDatabase } returns sqlite }

        assertThat(RoomDataMaintenance(database).tidyUp(now = 0L)).isFalse()

        // With SQLCipher, any other query could be the last one
        verify(exactly = 1) { sqlite.query(any<String>()) }
        confirmVerified(sqlite)
    }

    private fun overwriteLastPage() = RandomAccessFile(file, "rw").use {
        it.seek(it.length() - PAGE_BYTES)
        it.write(ByteArray(64))
    }

    private companion object {
        const val PAGE_BYTES = 4096
    }
}
