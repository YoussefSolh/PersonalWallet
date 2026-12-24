package com.youssefsolh.personalwallet.data.importing

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.domain.importing.LastImport
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class LastImportStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val vault = FakeKeyVault()
    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    private val file by lazy { File(folder.root, "settings.preferences_pb") }
    private val store by lazy { LastImportStoreImpl(PreferenceDataStoreFactory.create(scope = scope) { file }, owner, vault) }

    private val import = LastImport(
        id = "import-1", time = 1_800_000_000_000, count = 12, startChanges = mapOf("cash" to "-1234.56"), newWalletIds = listOf("bank")
    )

    @After
    fun close() = scope.cancel()

    @Test
    fun `the note comes back as it was, and can't be read in the file`() = runBlocking {
        store.set(import)
        assertThat(store.get()).isEqualTo(import)
        val content = String(file.readBytes(), Charsets.ISO_8859_1)
        for (word in listOf("1234.56", "cash", "bank", "import-1")) assertThat(content).doesNotContain(word)
    }

    @Test
    fun `the next import takes its place, and nothing is left when it is undone`() = runBlocking {
        store.set(import)
        store.set(import.copy(id = "import-2"))
        assertThat(store.get()?.id).isEqualTo("import-2")
        store.set(null)
        assertThat(store.get()).isNull()
        assertThat(vault.keys).isEmpty()
    }

    @Test
    fun `without the Keystore an import can't be undone, but nothing fails`() = runBlocking {
        store.set(import)
        vault.error = IOException("The Keystore does not answer")
        assertThat(store.get()).isNull()
        store.set(import.copy(id = "import-2"))
        vault.error = null
        assertThat(store.get()).isNull()
        store.set(import)
        assertThat(store.get()).isEqualTo(import)
    }

    @Test
    fun `a note whose key was lost is as good as none`() = runBlocking {
        store.set(import)
        vault.keys.clear()
        assertThat(store.get()).isNull()
        store.set(import)
        assertThat(store.get()).isEqualTo(import)
    }
}
