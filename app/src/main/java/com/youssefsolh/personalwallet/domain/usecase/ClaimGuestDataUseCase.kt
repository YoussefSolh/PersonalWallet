package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.UserDataRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Moves data created on this device without a Google account (the guest id, and rows
 * left as ORPHANED_DATA by database migration 1 to 2) to the signed-in Google account.
 * Nothing moves unless the user agrees; [countClaimableWallets] is used to ask first.
 */
class ClaimGuestDataUseCase @Inject constructor(
    private val authRepository: AuthRepository,
    private val userDataRepository: UserDataRepository,
    private val transactionRunner: TransactionRunner
) {
    companion object {
        const val ORPHANED_DATA_USER_ID = "ORPHANED_DATA"
    }

    private suspend fun sourceIds() = listOf(authRepository.getDeviceGuestId(), ORPHANED_DATA_USER_ID)

    /** Wallets that would move to the current Google account; 0 when signed in as guest. */
    suspend fun countClaimableWallets(): Int {
        val user = authRepository.getCurrentUser().first() ?: return 0
        if (user.isGuest) return 0
        return userDataRepository.countWallets(sourceIds())
    }

    /** Wallets the current user already has on this device, whether Google account or guest. */
    suspend fun countAccountWallets(): Int {
        val user = authRepository.getCurrentUser().first() ?: return 0
        return userDataRepository.countWallets(listOf(user.id))
    }

    suspend operator fun invoke(): Result<Unit> = resultOf {
        val user = authRepository.getCurrentUser().first()
            ?: throw DomainException(DomainError.NOT_SIGNED_IN, "Not signed in")
        if (user.isGuest) {
            throw DomainException(
                DomainError.GOOGLE_ACCOUNT_REQUIRED,
                "Guest data can only be moved to a Google account"
            )
        }
        transactionRunner.runInTransaction {
            userDataRepository.moveData(sourceIds(), user.id)
        }
    }
}
