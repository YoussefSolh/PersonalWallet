package com.youssefsolh.personalwallet.presentation.lockedcopy

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.BackupLockState
import com.youssefsolh.personalwallet.domain.util.PasswordProblem
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeBackupLockControl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupLockViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val lock = FakeBackupLockControl()
    private lateinit var viewModel: BackupLockViewModel
    private val state get() = viewModel.uiState.value

    /** As when the screen is opened. */
    private fun TestScope.open() {
        viewModel = BackupLockViewModel(lock)
        advanceUntilIdle()
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val good = "my dog eats blue socks"

    @Test
    fun `it knows nothing until it has looked`() = runTest(dispatcher) {
        viewModel = BackupLockViewModel(lock)
        assertThat(state.lock).isNull()
        advanceUntilIdle()
        assertThat(state.lock).isEqualTo(BackupLockState.OFF)
    }

    @Test
    fun `a password that is typed twice locks new backups`() = runTest(dispatcher) {
        open()
        viewModel.choose(good.toCharArray(), good.toCharArray())
        assertThat(state.isBusy).isTrue()
        assertThat(state.isChecking).isFalse()
        advanceUntilIdle()

        assertThat(lock.password).isEqualTo(good)
        assertThat(state).isEqualTo(
            BackupLockUiState(lock = BackupLockState.ON, saved = 1, message = uiText(R.string.backup_password_turned_on))
        )
        viewModel.clearMessage()
        assertThat(state.message).isNull()
    }

    @Test
    fun `a bad password is not taken, and typing takes the error away`() = runTest(dispatcher) {
        open()
        val expected = mapOf(
            ("short" to "short") to PasswordProblem.TOO_SHORT,
            ("password" to "password") to PasswordProblem.TOO_COMMON,
            (good to "my dog eats red socks") to PasswordProblem.NOT_THE_SAME
        )
        for ((typed, problem) in expected) {
            viewModel.choose(typed.first.toCharArray(), typed.second.toCharArray())
            advanceUntilIdle()
            assertThat(state.problem).isEqualTo(problem)
            assertThat(state.isBusy).isFalse()
            assertThat(lock.password).isNull()

            viewModel.onTyping()
            assertThat(state.problem).isNull()
        }
    }

    @Test
    fun `another password takes the place of the first`() = runTest(dispatcher) {
        lock.turnOn("the first password I had".toCharArray())
        open()

        viewModel.setChoosing(true)
        assertThat(state.isChoosing).isTrue()
        viewModel.choose(good.toCharArray(), good.toCharArray())
        advanceUntilIdle()

        assertThat(lock.password).isEqualTo(good)
        assertThat(state.isChoosing).isFalse()
        assertThat(state.message).isEqualTo(uiText(R.string.backup_password_changed))
    }

    @Test
    fun `when a password can't be saved the form stays open`() = runTest(dispatcher) {
        open()
        lock.problem = IllegalStateException("Keystore operation failed")
        viewModel.choose(good.toCharArray(), good.toCharArray())
        advanceUntilIdle()
        assertThat(state.message).isEqualTo(uiText(R.string.backup_password_save_failed))
        assertThat(state.lock).isEqualTo(BackupLockState.OFF)
        assertThat(state.saved).isEqualTo(0)
        assertThat(state.isBusy).isFalse()
    }

    @Test
    fun `it says whether the password is still the right one`() = runTest(dispatcher) {
        lock.turnOn(good.toCharArray())
        open()
        viewModel.check("my dog eats red socks".toCharArray())
        assertThat(state.isChecking).isTrue()
        advanceUntilIdle()
        assertThat(state.isChecking).isFalse()
        assertThat(state.wasRight).isFalse()

        viewModel.onTyping()
        assertThat(state.wasRight).isNull()
        viewModel.check(good.toCharArray())
        advanceUntilIdle()
        assertThat(state.wasRight).isTrue()
    }

    @Test
    fun `the right password brings a lost key back`() = runTest(dispatcher) {
        lock.turnOn(good.toCharArray())
        lock.loseKey()
        open()
        assertThat(state.lock).isEqualTo(BackupLockState.NEEDS_PASSWORD)
        viewModel.check(good.toCharArray())
        advanceUntilIdle()
        assertThat(state.lock).isEqualTo(BackupLockState.ON)
        assertThat(state.wasRight).isTrue()
    }

    @Test
    fun `the lock can be turned off`() = runTest(dispatcher) {
        lock.turnOn(good.toCharArray())
        open()
        viewModel.turnOff()
        advanceUntilIdle()
        assertThat(state.lock).isEqualTo(BackupLockState.OFF)
        assertThat(state.message).isEqualTo(uiText(R.string.backup_password_turned_off))
    }

    @Test
    fun `passwords are wiped after use, and are not in the state`() = runTest(dispatcher) {
        open()
        val arrays = List(6) { good.toCharArray() }
        viewModel.choose("short".toCharArray().also { it.copyInto(arrays[0]) }, arrays[1])
        viewModel.choose(arrays[2], arrays[3])
        assertThat(state.toString()).doesNotContain(good)
        advanceUntilIdle()
        viewModel.check(arrays[4])
        advanceUntilIdle()
        lock.problem = IllegalStateException("Failed")
        viewModel.check(arrays[5])
        advanceUntilIdle()

        for (array in arrays.drop(1)) assertThat(array.all { it == '\u0000' }).isTrue()
        assertThat(state.toString()).doesNotContain(good)
    }

    @Test
    fun `a second tap while it works does nothing, and its password is wiped as well`() = runTest(dispatcher) {
        open()
        viewModel.choose(good.toCharArray(), good.toCharArray())
        val second = "another good password".toCharArray()
        viewModel.choose(second, second.copyOf())
        advanceUntilIdle()
        assertThat(lock.password).isEqualTo(good)
        assertThat(state.saved).isEqualTo(1)
        assertThat(second.all { it == '\u0000' }).isTrue()
    }
}
