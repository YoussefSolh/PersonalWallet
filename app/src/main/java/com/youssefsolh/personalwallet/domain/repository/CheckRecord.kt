package com.youssefsolh.personalwallet.domain.repository

import kotlinx.coroutines.flow.Flow

/** What the last check of the data found. */
data class CheckResult(
    /** When the check ran. */
    val time: Long,
    /** The balance of a wallet is not what its history adds up to. */
    val hasWrongBalances: Boolean = false,
    /** The database file is damaged. */
    val isFileDamaged: Boolean = false,
    /** The user has closed the notice about it. The next check may find the same and tell it again. */
    val isClosed: Boolean = false
)

/** Remembers the [CheckResult] from one check to the next. */
interface CheckRecord {
    /** Null as long as nothing was ever checked. */
    val result: Flow<CheckResult?>

    suspend fun save(result: CheckResult)

    /** Changes the last result, when there is one. */
    suspend fun update(change: (CheckResult) -> CheckResult)
}
