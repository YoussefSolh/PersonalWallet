package com.youssefsolh.personalwallet.data.local

import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides the current user's id for data isolation. The user comes from
 * [AuthRepository]; with no signed-in user, the device's guest id is used.
 */
@Singleton
class CurrentUserProvider @Inject constructor(
    private val authRepository: AuthRepository
) {
    suspend fun getCurrentUserId(): String {
        val user = authRepository.getCurrentUser().first() ?: authRepository.restoreSession()
        return if (user == null || user.isGuest) authRepository.getDeviceGuestId() else user.id
    }
}
