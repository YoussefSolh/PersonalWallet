package com.youssefsolh.personalwallet.data.local

import android.app.Instrumentation
import android.content.Context
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Test
import org.junit.runner.RunWith

/** Only for measuring. */
@RunWith(AndroidJUnit4::class)
class KeyTimesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun open(secret: ByteArray) {
        val database = WalletDatabase.buildDatabase(context, SupportOpenHelperFactory(secret), "key-times")
        database.openHelper.writableDatabase
        database.close()
    }

    private fun times(work: () -> Unit) = List(7) {
        val start = System.nanoTime()
        work()
        (System.nanoTime() - start) / 1_000_000
    }

    @Test
    fun measure() {
        System.loadLibrary("sqlcipher")
        val password = ByteArray(32) { it.toByte() }
        open(password)
        val file = context.getDatabasePath("key-times")
        val key = PasswordKey.derive(password, file)!!
        val text = "with the password ${times { open(password) }} ms, with the key ${times { open(key) }} ms, " +
            "working it out ${times { PasswordKey.derive(password, file) }} ms"
        context.deleteDatabase("key-times")
        InstrumentationRegistry.getInstrumentation()
            .sendStatus(0, Bundle().apply { putString(Instrumentation.REPORT_KEY_STREAMRESULT, "\nTimes: $text\n") })
    }
}
