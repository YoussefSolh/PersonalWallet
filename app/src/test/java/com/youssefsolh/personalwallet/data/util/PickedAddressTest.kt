package com.youssefsolh.personalwallet.data.util

import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.backup.BackupFiles
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.data.importing.ImportFiles
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.backupLockIn
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.IOException

/** What the user picks on a screen of another app comes from a content provider, wherever the app asks for it. */
@RunWith(RobolectricTestRunner::class)
class PickedAddressTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val backup = BackupData(wallets = emptyList(), transactions = emptyList(), categories = emptyList(), timestamp = 1)
    private val file = File(context.noBackupFilesDir, "something").apply {
        parentFile!!.mkdirs()
        writeText(BackupFormat.encode(backup))
    }

    private val backupFiles by lazy { BackupFiles(context, mockk(), backupLockIn(File(context.noBackupFilesDir, "lock"))) }
    private val export = File(context.cacheDir, "export.zip").apply { writeText("tables") }

    /** With an address of this kind the files below can be read and written. */
    private fun provide(address: String): Uri = Uri.parse(address).also {
        shadowOf(context.contentResolver).registerInputStreamSupplier(it) { file.inputStream() }
        shadowOf(context.contentResolver).registerOutputStreamSupplier(it) { file.outputStream() }
    }

    @Test
    fun `a file from a content provider is taken`() = runBlocking {
        val picked = provide("content://documents/7")

        assertThat(backupFiles.read(picked).getOrThrow()).isEqualTo(backup)
        assertThat(ImportFiles(context).read(picked).getOrThrow().bytes).isEqualTo(file.readBytes())
        assertThat(PictureInbox(context).picked(picked).open().use { it.readBytes() }).isEqualTo(file.readBytes())
        assertThat(backupFiles.write(picked, backup.copy(timestamp = 2)).isSuccess).isTrue()
        assertThat(file.readText()).isEqualTo(BackupFormat.encode(backup.copy(timestamp = 2)))
        assertThat(ExportFolder(context).copyTo(picked, export).isSuccess).isTrue()
        assertThat(file.readText()).isEqualTo("tables")
    }

    @Test
    fun `a path is not, because it could lead to a file of the app itself`() = areRefused("file://${file.path}", file.path)

    @Test
    fun `an address of the app itself is not either`() {
        val own = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PROVIDERS).providers!!.map { it.authority }
        assertThat(own).containsAtLeast("${context.packageName}.fileprovider", "${context.packageName}.photos")
        areRefused(*own.flatMap { listOf("content://$it/something", "content://0@$it/something") }.toTypedArray())
    }

    private fun areRefused(vararg addresses: String) = runBlocking {
        val before = file.readText()
        for (path in addresses.map(::provide)) {
            assertThat(backupFiles.read(path).isFailure).isTrue()
            assertThat(backupFiles.write(path, backup.copy(timestamp = 2)).isFailure).isTrue()
            assertThat(ExportFolder(context).copyTo(path, export).isFailure).isTrue()
            assertThat(ImportFiles(context).read(path).isFailure).isTrue()
            assertThrows(IOException::class.java) { PictureInbox(context).picked(path).open() }
        }
        assertThat(file.readText()).isEqualTo(before)
    }
}
