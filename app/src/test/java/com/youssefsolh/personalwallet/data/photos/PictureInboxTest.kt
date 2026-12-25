package com.youssefsolh.personalwallet.data.photos

import android.app.Application
import android.content.pm.ProviderInfo
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class PictureInboxTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val folder = File(context.cacheDir, "camera")
    private val inbox = PictureInbox(context)
    private val picture = ByteArray(10_000) { it.toByte() }

    /** The provider remembers the app's folders, and they are others in every test. */
    @Before
    fun registerProvider() {
        val info = ProviderInfo().apply { authority = "${context.packageName}.fileprovider"; grantUriPermissions = true }
        Robolectric.buildContentProvider(FileProvider::class.java).create(info)
    }

    private fun names() = folder.list().orEmpty().toList()

    /** As the camera app does it: with the address, not with the file. */
    private fun photograph(shot: String, content: ByteArray = picture) =
        context.contentResolver.openOutputStream(inbox.addressOf(shot), "w")!!.use { it.write(content) }

    @Test
    fun `the camera gets an address, and what it wrote is gone before it is looked at`() {
        val shot = inbox.prepareShot()
        assertThat(inbox.addressOf(shot).scheme).isEqualTo("content")
        photograph(shot)
        assertThat(names()).containsExactly(shot)

        inbox.take(shot).use { source ->
            assertThat(names()).isEmpty()
            // More than once, and from the beginning each time
            assertThat(source.open().use { it.readBytes() }).isEqualTo(picture)
            source.open().use { it.read() }
            assertThat(source.open().use { it.readBytes() }).isEqualTo(picture)
        }
        assertThat(names()).isEmpty()
    }

    @Test
    fun `a cancelled shot leaves nothing`() {
        val shot = inbox.prepareShot()
        inbox.discard(shot)
        assertThat(names()).isEmpty()
        // Also when the picture was taken and then not wanted
        val second = inbox.prepareShot()
        photograph(second)
        inbox.discard(second)
        assertThat(names()).isEmpty()
        assertThrows(IOException::class.java) { inbox.take(second) }
    }

    @Test
    fun `what a crash left behind is deleted at the next start`() {
        photograph(inbox.prepareShot())
        photograph(inbox.prepareShot())
        PictureInbox(context).clear()
        assertThat(names()).isEmpty()
    }

    @Test
    fun `while the camera may still be open, only old files go`() {
        val (old, new) = inbox.prepareShot() to inbox.prepareShot()
        photograph(old)
        File(folder, old).setLastModified(1_000_000)
        inbox.clear(writtenBefore = System.currentTimeMillis() - 60_000)
        assertThat(names()).containsExactly(new)
    }

    @Test
    fun `a chosen picture is read from where it is`() {
        val address = Uri.parse("content://media/picked/7")
        shadowOf(context.contentResolver).registerInputStreamSupplier(address) { ByteArrayInputStream(picture) }
        val source = inbox.picked(address)
        repeat(2) { assertThat(source.open().use { it.readBytes() }).isEqualTo(picture) }
        assertThat(names()).isEmpty()
    }
}
