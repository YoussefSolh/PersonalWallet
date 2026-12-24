package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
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
        val database = Room.databaseBuilder(context, WalletDatabase::class.java, file.name)
            .allowMainThreadQueries()
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .build()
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

    private fun overwriteLastPage() = RandomAccessFile(file, "rw").use {
        it.seek(it.length() - PAGE_BYTES)
        it.write(ByteArray(64))
    }

    private companion object {
        const val PAGE_BYTES = 4096
    }
}
