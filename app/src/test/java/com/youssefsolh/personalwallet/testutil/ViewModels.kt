package com.youssefsolh.personalwallet.testutil

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

/**
 * Ends what the view model still does on real threads, and waits until it has stopped. To be called
 * before Dispatchers.resetMain(): without a main dispatcher such work crashes in the background, and
 * the next test of any class is blamed for it (UncaughtExceptionsBeforeTest).
 */
fun ViewModel.finish() = runBlocking { viewModelScope.coroutineContext.job.cancelAndJoin() }
