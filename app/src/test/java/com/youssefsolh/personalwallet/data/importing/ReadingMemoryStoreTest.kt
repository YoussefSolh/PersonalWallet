package com.youssefsolh.personalwallet.data.importing

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.importing.FileReading
import com.youssefsolh.personalwallet.domain.importing.ImportField
import com.youssefsolh.personalwallet.domain.importing.RowKind
import com.youssefsolh.personalwallet.domain.matching.RememberedReading
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import com.youssefsolh.personalwallet.testutil.MemorySettings
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ReadingMemoryStoreTest {

    private val settings = MemorySettings()
    private val vault = FakeKeyVault()
    private val store = ReadingMemoryStore(settings, vault)

    private val names = listOf("Day", "How much", "Which way")
    private val reading = FileReading(
        columns = mapOf(ImportField.DATE to 0, ImportField.AMOUNT to 1, ImportField.TYPE to 2), typeWords = mapOf("OUTBOUND" to RowKind.EXPENSE),
        unclearAmount = "1,500"
    )
    private val remembered = RememberedReading.of(reading, names, account = "DE00 1234")!!

    private fun written() = settings.data.value.asMap().entries.joinToString { "${it.key.name} ${it.value}" }

    @Test
    fun `it comes back as it was, and nothing of it can be read in the settings`() = runBlocking<Unit> {
        store.set("bank", remembered)
        assertThat(store.get("bank")).isEqualTo(remembered)
        assertThat(store.get("cash")).isNull()
        for (word in listOf("OUTBOUND", "bank", "AMOUNT", "1,500", "DE00 1234", "${"DE00 1234".hashCode()}")) assertThat(written()).doesNotContain(word)
        // Not even in what is sealed: the next file has other amounts
        assertThat(remembered.reading.unclearAmount).isNull()
    }

    @Test
    fun `each wallet has its own, and only the latest are kept`() = runBlocking<Unit> {
        store.set("first", remembered)
        for (number in 1..20) store.set("wallet $number", remembered.copy(columnNames = number))
        assertThat(store.get("first")).isNull()
        assertThat(store.get("wallet 1")!!.columnNames).isEqualTo(1)
        assertThat(store.get("wallet 20")!!.columnNames).isEqualTo(20)
    }

    @Test
    fun `without the Keystore nothing is remembered, and nothing fails`() = runBlocking<Unit> {
        store.set("bank", remembered)
        vault.error = IOException("The Keystore does not answer")
        assertThat(store.get("bank")).isNull()
        store.set("bank", remembered)
        vault.error = null
        assertThat(store.get("bank")).isNull()
        assertThat(settings.data.value.asMap()).isEmpty()
    }

    @Test
    fun `an open note of a test build is never read, and goes at the next start`() = runBlocking<Unit> {
        val old = stringPreferencesKey("statement_readings")
        settings.edit { it[old] = "{}" }
        assertThat(store.get("bank")).isNull()

        UserPreferences(RuntimeEnvironment.getApplication(), settings).forgetOldNotes()
        assertThat(settings.data.value.asMap()).isEmpty()
    }
}
