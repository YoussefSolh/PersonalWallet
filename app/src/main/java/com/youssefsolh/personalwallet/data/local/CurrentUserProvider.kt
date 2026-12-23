package com.youssefsolh.personalwallet.data.local

import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.AbstractCoroutineContextElement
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
    /** Inside a database transaction this is the user the transaction began with, see [PinnedUser]. */
    suspend fun getCurrentUserId(): String {
        currentCoroutineContext()[PinnedUser]?.let { return it.id }
        val user = currentUser()
        return if (user == null || user.isGuest) authRepository.getDeviceGuestId() else user.id
    }

    /** True for a guest and when nobody is signed in. */
    suspend fun isGuest(): Boolean = currentUser()?.isGuest ?: true

    /** An id of this installation. It does not change with the account. */
    suspend fun getDeviceId(): String = authRepository.getDeviceGuestId()

    private suspend fun currentUser() = authRepository.getCurrentUser().first() ?: authRepository.restoreSession()
}

/**
 * The user a database transaction works for. Someone signing out half way through must not
 * leave the first half of a change with one owner and the second half with another.
 */
class PinnedUser(val id: String) : AbstractCoroutineContextElement(PinnedUser) {
    companion object Key : CoroutineContext.Key<PinnedUser>
}
