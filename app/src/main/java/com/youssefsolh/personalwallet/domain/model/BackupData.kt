package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class BackupData(
    val wallets: List<Wallet>,
    val transactions: List<Transaction>,
    val categories: List<Category>,
    /** Added in format 2. Missing (empty) in older backups. */
    val currencies: List<Currency> = emptyList(),
    /** Missing (empty) in backups made before budgets and recurring transactions existed. */
    val budgets: List<Budget> = emptyList(),
    val recurring: List<RecurringTransaction> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
    val version: String = CURRENT_VERSION
) {
    companion object {
        /** Format 2 adds currencies. Bump when a change needs newer code to read. */
        const val CURRENT_VERSION = "2"

        fun majorVersion(version: String): Int = version.substringBefore('.').toIntOrNull() ?: Int.MAX_VALUE
    }
}
