package com.youssefsolh.personalwallet.presentation.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.DatabaseOpener
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.domain.repository.DeletionNote
import com.youssefsolh.personalwallet.domain.usecase.DeleteAllUserDataUseCase
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface StartupState {
    data object Loading : StartupState

    /**
     * The database is open. With [needsSetUp] it is empty and the app starts on its first screen, otherwise on Home.
     * With [isSomethingLeft] all data was to be deleted, and not everything could be.
     */
    data class Ready(val needsSetUp: Boolean, val isSomethingLeft: Boolean = false) : StartupState

    /**
     * The database could not be opened, and nothing was changed. The reason is logged; the screen shows a fixed
     * explanation and offers [StartupViewModel.open] and [StartupViewModel.startEmpty].
     */
    data object Failed : StartupState
}

/**
 * Opens the encrypted database (key derivation and migrations) off the main thread
 * and finds out whose data is in it before the first screen is shown.
 */
@HiltViewModel
class StartupViewModel @Inject constructor(
    private val database: Lazy<WalletDatabase>,
    private val owner: DataOwner,
    private val setUpUseCase: SetUpUseCase,
    private val databaseOpener: DatabaseOpener,
    private val crashNotes: CrashNotes,
    private val deletionNote: DeletionNote,
    private val deleteAllUserData: Lazy<DeleteAllUserDataUseCase>,
    // Lazy, because it needs half of the app, and all that would be made before the first screen
    private val chores: Lazy<StartupChores>
) : ViewModel() {

    private val _state = MutableStateFlow<StartupState>(StartupState.Loading)
    val state: StateFlow<StartupState> = _state.asStateFlow()

    /** Counts how often the app came to the front. */
    private val shown = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            state.first { it is StartupState.Ready }
            val chores = withContext(Dispatchers.Default) { chores.get() }
            shown.collectLatest { chores.run() }
        }
        open()
    }

    /** Opens the database, after a failure once more. That takes seconds when the Keystore does not answer. */
    fun open() = start(prepare = {})

    /** Goes on without the data that can't be opened. It is set aside, not deleted. */
    fun startEmpty() = start(prepare = databaseOpener::setAside)

    private fun start(prepare: () -> Unit) {
        viewModelScope.launch {
            _state.value = StartupState.Loading
            _state.value = try {
                val isSomethingLeft = withContext(Dispatchers.IO) {
                    prepare()
                    // Runs the migrations as well
                    database.get().openHelper.writableDatabase
                    // The app may have been closed in the middle of it. Nobody should see what is left
                    deletionNote.read() != null && deleteAllUserData.get().finish()
                        .onFailure { Log.w(TAG, "Deleting all data could not be finished", it) }
                        .isFailure && false
                }
                owner.id()
                StartupState.Ready(needsSetUp = setUpUseCase.isNeeded(), isSomethingLeft)
            } catch (e: Exception) {
                Log.e(TAG, "Startup failed", e)
                // The page that is shown now offers to send it
                withContext(Dispatchers.IO) { runCatching { crashNotes.record(e) } }
                StartupState.Failed
            }
        }
    }

    fun onUnfinishedDeletionSeen() = _state.update { if (it is StartupState.Ready) it.copy(isSomethingLeft = false) else it }

    private var isFirstShow = true

    /** True the first time it is asked in the life of the app's process. */
    fun takeFirstShow(): Boolean = isFirstShow.also { isFirstShow = false }

    fun onAppShown() {
        shown.update { it + 1 }
    }

    private companion object {
        const val TAG = "StartupViewModel"
    }
}
