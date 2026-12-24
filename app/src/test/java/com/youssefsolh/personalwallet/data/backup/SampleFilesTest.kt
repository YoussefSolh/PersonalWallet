package com.youssefsolh.personalwallet.data.backup

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.youssefsolh.personalwallet.data.backup.lock.BackupLockImpl
import com.youssefsolh.personalwallet.data.photos.PhotoFilesImpl
import com.youssefsolh.personalwallet.testutil.FakeDocuments
import com.youssefsolh.personalwallet.testutil.FakeKeyVault
import com.youssefsolh.personalwallet.testutil.MemorySettings
import com.youssefsolh.personalwallet.testutil.TestPhone
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class SampleFilesTest {
    @get:Rule
    val space = TemporaryFolder()

    @Test
    fun samples() = runBlocking {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
        val card = FakeDocuments.install(File(space.root, "card"))
        val phone = TestPhone("old", File(space.root, "old"), 1_798_101_015_000L)
        phone.begin()
        phone.enter("Lunch", Random(1).nextBytes(90_000), Random(2).nextBytes(40_000))
        phone.lock.turnOn(PASSWORD.toCharArray())
        phone.chooseFolder(card.tree)
        phone.backUp()
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val lock = BackupLockImpl(space.newFolder("real"), FakeKeyVault(), MemorySettings()).apply { turnOn(PASSWORD.toCharArray()) }
        val single = File(space.root, "archive")
        val uri = Uri.parse("content://org.example.files/archive")
        shadowOf(context.contentResolver).registerOutputStream(uri, single.outputStream())
        BackupFiles(context, PhotoFilesImpl(phone.photoStore), lock).write(uri, phone.repository.createBackup().getOrThrow()).getOrThrow()
        val out = File("build/outputs/roborazzi").apply { mkdirs() }
        ZipOutputStream(File(out, "samples_actual.png").outputStream()).use { zip ->
            fun put(name: String, content: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
            put("archive.backup", single.readBytes())
            card.childrenOf().filter { !it.isFolder }.forEach { put(it.name, it.content!!.readBytes()) }
            card.childrenOf(card.find("wallet-backup-photos")!!.id).forEach { put("wallet-backup-photos/${it.name}", it.content!!.readBytes()) }
        }
        phone.database.close()
        unmockkObject(WorkManager.Companion)
    }

    private companion object {
        const val PASSWORD = "my dog eats blue socks"
    }
}
