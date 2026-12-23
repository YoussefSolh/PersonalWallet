package com.youssefsolh.personalwallet.data.repository

import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.remote.auth.AuthService
import com.youssefsolh.personalwallet.domain.model.User
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class AuthRepositoryImplTest {

    private val authService: AuthService = mockk()
    private val userPreferences: UserPreferences = mockk()
    private val account: GoogleSignInAccount = mockk()
    private val alex = User(id = "google-1", email = "alex@example.com", displayName = "Alex", photoUrl = null)

    /** The stored session mode, as DataStore would keep it between runs. */
    private var mode: String? = null

    @Before
    fun setup() {
        coEvery { userPreferences.getSessionMode() } answers { mode }
        coEvery { userPreferences.setSessionMode(any()) } answers { mode = firstArg() }
        coEvery { userPreferences.getOrCreateGuestUserId() } returns "guest_1"
        every { authService.getCurrentGoogleAccount() } returns account
        every { authService.accountToUser(account) } returns alex
        coEvery { authService.signOut() } returns Unit
    }

    /** A repository as it is after the app has been started again. */
    private fun newRepository() = AuthRepositoryImpl(authService, userPreferences)

    @Test
    fun `an install from before sessions were stored stays signed in`() = runTest {
        assertThat(newRepository().restoreSession()).isEqualTo(alex)
    }

    @Test
    fun `signing out works even when Google can not be told, and lasts`() = runTest {
        coEvery { authService.signOut() } throws IllegalStateException("offline")
        val repository = newRepository()
        repository.completeGoogleSignIn()

        assertThat(repository.signOut().isSuccess).isTrue()
        assertThat(repository.getCurrentUser().first()).isNull()

        // The Google account is still cached on the device, but the user signed out
        assertThat(newRepository().restoreSession()).isNull()
    }

    @Test
    fun `a guest session comes back with the same id`() = runTest {
        newRepository().signInAsGuest()

        val restored = newRepository().restoreSession()
        assertThat(restored?.isGuest).isTrue()
        assertThat(restored?.id).isEqualTo("guest_1")
    }

    @Test
    fun `leaving guest mode does not involve Google`() = runTest {
        val repository = newRepository()
        repository.signInAsGuest()
        repository.signOut()

        coVerify(exactly = 0) { authService.signOut() }
        assertThat(newRepository().restoreSession()).isNull()
    }

    @Test
    fun `Google sign-in without an account is a failure`() = runTest {
        every { authService.getCurrentGoogleAccount() } returns null
        val repository = newRepository()

        assertThat(repository.completeGoogleSignIn().isFailure).isTrue()
        assertThat(repository.getCurrentUser().first()).isNull()
    }
}
