package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import kotlinx.coroutines.CancellationException

/**
 * Runs [block] and returns its outcome. Like runCatching, except that cancellation is
 * passed on: when the caller has gone away that is not a failure to report.
 */
inline fun <T> resultOf(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

/**
 * Like [resultOf], for work that needs as much memory as a backup or the whole history does.
 * When the phone has less than that, it is a failure to report and not the end of the app:
 * what [block] had in memory is let go when it fails.
 */
inline fun <T> resultWithinMemory(block: () -> T): Result<T> = try {
    resultOf(block)
} catch (e: OutOfMemoryError) {
    Result.failure(DomainException(DomainError.BACKUP_TOO_LARGE, "Not enough memory"))
} catch (e: StackOverflowError) {
    Result.failure(DomainException(DomainError.BACKUP_TOO_LARGE, "Not enough room on the stack"))
}
