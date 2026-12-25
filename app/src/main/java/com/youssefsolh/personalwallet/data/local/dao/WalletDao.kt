package com.youssefsolh.personalwallet.data.local.dao

import androidx.room.*
import com.youssefsolh.personalwallet.data.local.entity.WalletEntity
import com.youssefsolh.personalwallet.data.local.entity.WalletWithCurrencySymbol
import kotlinx.coroutines.flow.Flow

@Dao
interface WalletDao {
    @Query("""
        SELECT w.*, c.symbol as currencySymbol, c.decimals as currencyDecimals
        FROM wallets w
        LEFT JOIN currencies c ON w.currency = c.code
        WHERE w.userId = :userId AND w.isDeleted = 0
        ORDER BY w.createdAt ASC
    """)
    fun getAllWallets(userId: String): Flow<List<WalletWithCurrencySymbol>>

    @Query("""
        SELECT w.*, c.symbol as currencySymbol, c.decimals as currencyDecimals
        FROM wallets w
        LEFT JOIN currencies c ON w.currency = c.code
        WHERE w.userId = :userId AND w.isDeleted = 0
        ORDER BY w.createdAt ASC
    """)
    suspend fun getAllWalletsSync(userId: String): List<WalletWithCurrencySymbol>

    @Query("""
        SELECT w.*, c.symbol as currencySymbol, c.decimals as currencyDecimals
        FROM wallets w
        LEFT JOIN currencies c ON w.currency = c.code
        WHERE w.id = :id AND w.userId = :userId AND w.isDeleted = 0
    """)
    suspend fun getWalletById(id: String, userId: String): WalletWithCurrencySymbol?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertWallet(wallet: WalletEntity)

    @Update
    suspend fun updateWallet(wallet: WalletEntity)

    @Query("UPDATE wallets SET isDeleted = 1, updatedAt = :timestamp WHERE id = :id AND userId = :userId")
    suspend fun deleteWallet(id: String, userId: String, timestamp: Long = System.currentTimeMillis())

    /**
     * Of every owner: empties what is left of wallets that were deleted before [deletedBefore]. Only
     * their ids stay, because an import can be undone as long as the wallets it brought are known.
     */
    @Query("""
        UPDATE wallets SET name = '', balance = '0', openingBalance = '0', goalAmount = NULL, goalDate = NULL,
            interestRate = NULL, lowBalance = NULL, openingOnBill = NULL
        WHERE isDeleted = 1 AND updatedAt < :deletedBefore AND name <> ''
    """)
    suspend fun emptyDeleted(deletedBefore: Long)

    @Query("SELECT COUNT(*) FROM wallets WHERE userId = :userId AND isDeleted = 0")
    suspend fun countWallets(userId: String): Int

    @Query("UPDATE wallets SET userId = :toUserId WHERE userId IN (:fromUserIds)")
    suspend fun reassignUser(fromUserIds: List<String>, toUserId: String): Int

    @Query("DELETE FROM wallets WHERE userId = :userId")
    suspend fun deleteAllWalletsForUser(userId: String)
}