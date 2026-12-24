package com.youssefsolh.personalwallet.presentation.help

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.domain.util.resultOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** For the list and for the page of one entry. Null while the list is being read. */
@HiltViewModel
class OpenSourceViewModel @Inject constructor(reader: OpenSourceReader) : ViewModel() {
    private val _openSource = MutableStateFlow<OpenSource?>(null)
    val openSource: StateFlow<OpenSource?> = _openSource.asStateFlow()

    init {
        viewModelScope.launch {
            resultOf { _openSource.value = reader.read() }
                .onFailure { Log.w("OpenSourceViewModel", "Reading the list of open-source software failed", it) }
        }
    }
}
