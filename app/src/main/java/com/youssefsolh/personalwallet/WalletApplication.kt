package com.youssefsolh.personalwallet

import android.app.Application
import android.content.Context
import android.util.Log
import com.youssefsolh.personalwallet.data.crash.CrashHandler
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import dagger.hilt.android.HiltAndroidApp
import kotlin.concurrent.thread

@HiltAndroidApp
class WalletApplication : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Before anything else, so that a crash while the app starts leaves a note as well
        CrashHandler.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        thread {
            runCatching { CrashNotes.of(this).deleteOld() }
                .onFailure { Log.w("WalletApplication", "Deleting old crash notes failed", it) }
        }
    }
}
