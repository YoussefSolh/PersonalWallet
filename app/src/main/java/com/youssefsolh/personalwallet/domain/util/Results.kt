package com.youssefsolh.personalwallet.domain.util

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
