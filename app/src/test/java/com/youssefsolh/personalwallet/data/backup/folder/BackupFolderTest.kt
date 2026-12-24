package com.youssefsolh.personalwallet.data.backup.folder

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.BackupRecords
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.testutil.FakeDocuments
import com.youssefsolh.personalwallet.testutil.MemorySettings
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File

/** Which folder backups go to, and the permission for it. */
@RunWith(RobolectricTestRunner::class)
class BackupFolderTest {

    @get:Rule
    val space = TemporaryFolder()

    private val resolver = ApplicationProvider.getApplicationContext<Application>().contentResolver
    private val settings = MemorySettings()
    private val records = BackupRecords(settings)
    private val owner: DataOwner = mockk { coEvery { installationId() } returns "guest_this" }

    /** Also what a new start of the app has. */
    private fun folder() = BackupFolder(resolver, settings, records, owner, Patience(1_000))

    private val card by lazy { FakeDocuments.install(File(space.root, "card")) }
    private val cloud by lazy { FakeDocuments.install(File(space.root, "cloud"), FakeDocuments.CLOUD, name = "Money") }

    private val allowed: List<Uri> get() = resolver.persistedUriPermissions.map { it.uri }
    private fun chosen() = runBlocking { folder().chosen.first() }
    private fun Result<*>.error() = (exceptionOrNull() as DomainException).error

    private fun remember() = runBlocking { records.noteMade(FolderStorage.RECORD_ID, BackupRecords.Newest("a backup", "its content"), time = 5) }
    private fun remembered() = runBlocking { records.newest(FolderStorage.RECORD_ID) }

    @Test
    fun `a folder that was chosen stays, and the permission for it too`() = runBlocking {
        assertThat(chosen()).isNull()
        assertThat(runCatching { folder().storage() }.error()).isEqualTo(DomainError.FOLDER_GONE)

        folder().choose(card.tree)
        assertThat(chosen()).isEqualTo(ChosenFolder(card.tree, "Backups", isOnThisPhone = false))
        assertThat(allowed).containsExactly(card.tree)
        assertThat(folder().storage().backups()).isEmpty()

        // Its name is known when nobody can be asked for it
        card.isGone = true
        assertThat(chosen()?.name).isEqualTo("Backups")
    }

    @Test
    fun `all of a storage is called what Android calls it, and not by its number`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        fun volume(name: String, number: String?): StorageVolume = mockk {
            every { isPrimary } returns (number == null)
            every { uuid } returns number
            every { getDescription(any()) } returns name
        }
        val phone = FakeDocuments.install(File(space.root, "phone"), name = "0", root = "primary:")
        // As long as Android does not know better
        assertThat(BackupFolder(context, settings, records, owner).nameOf(phone.tree)).isEqualTo("0")

        val volumes = shadowOf(context.getSystemService(StorageManager::class.java))
        volumes.addStorageVolume(volume("SD card", number = "1234-5678"))
        volumes.addStorageVolume(volume("Internal storage", number = null))
        assertThat(BackupFolder(context, settings, records, owner).choose(phone.tree).name).isEqualTo("Internal storage")

        val all = FakeDocuments.install(File(space.root, "all"), name = "1234-5678", root = "1234-5678:")
        assertThat(BackupFolder(context, settings, records, owner).choose(all.tree).name).isEqualTo("SD card")
        // A folder in it has a name of its own
        assertThat(BackupFolder(context, settings, records, owner).choose(card.tree).name).isEqualTo("Backups")
    }

    @Test
    fun `with another folder the first is given back, and forgotten`() = runBlocking {
        folder().choose(card.tree)
        remember()
        folder().choose(cloud.tree)
        assertThat(chosen()?.name).isEqualTo("Money")
        assertThat(allowed).containsExactly(cloud.tree)
        assertThat(remembered()).isNull()
    }

    @Test
    fun `choosing the same folder again repairs the permission and forgets nothing`() = runBlocking {
        folder().choose(card.tree)
        remember()
        folder().choose(card.tree)
        assertThat(allowed).containsExactly(card.tree)
        assertThat(remembered()).isNotNull()

        // The same after a pause
        folder().forget()
        assertThat(chosen()).isNull()
        assertThat(allowed).isEmpty()
        folder().choose(card.tree)
        assertThat(remembered()).isNotNull()
    }

    @Test
    fun `a folder that nothing can be saved in is refused, and the one before stays`() = runBlocking {
        folder().choose(card.tree)
        remember()
        cloud.canCreate = false
        assertThat(runCatching { folder().choose(cloud.tree) }.error()).isEqualTo(DomainError.FOLDER_NOT_USABLE)
        cloud.isGone = true
        assertThat(runCatching { folder().choose(cloud.tree) }.error()).isEqualTo(DomainError.FOLDER_GONE)

        assertThat(chosen()?.uri).isEqualTo(card.tree)
        assertThat(allowed).containsExactly(card.tree)
        assertThat(remembered()).isNotNull()
    }

    @Test
    fun `without the permission nothing is even tried`() = runBlocking {
        folder().choose(card.tree)
        allowed.forEach { resolver.releasePersistableUriPermission(it, READ_AND_WRITE) }
        card.before = { throw AssertionError("The folder must not be asked") }
        assertThat(runCatching { folder().storage() }.error()).isEqualTo(DomainError.FOLDER_NOT_ALLOWED)
    }

    @Test
    fun `a folder that photos still come from stays allowed until they are there`() = runBlocking {
        folder().borrow(card.tree)
        assertThat(allowed).containsExactly(card.tree)
        folder().giveBack()
        assertThat(allowed).isEmpty()

        // Backups go there in the meantime, and then to another one
        folder().borrow(card.tree)
        folder().choose(card.tree)
        folder().choose(cloud.tree)
        assertThat(allowed).containsExactly(card.tree, cloud.tree)
        folder().giveBack()
        assertThat(allowed).containsExactly(cloud.tree)

        // The other way round: they are there, but backups still go to the same folder
        folder().borrow(cloud.tree)
        folder().giveBack()
        assertThat(allowed).containsExactly(cloud.tree)
        Unit
    }

    private companion object {
        const val READ_AND_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
