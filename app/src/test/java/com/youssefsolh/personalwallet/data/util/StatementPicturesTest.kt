package com.youssefsolh.personalwallet.data.util

import android.app.Application
import android.content.pm.ProviderInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** What becomes of a picture that was shared. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatementPicturesTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val folder = File(context.cacheDir, "exports")
    private val exports = ExportFolder(context)
    private val pictures = StatementPictures(exports)
    private val picture = Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }

    /** The provider remembers the app's folders, and they are others in every test. */
    @Before
    fun registerProvider() {
        val info = ProviderInfo().apply { authority = "${context.packageName}.fileprovider"; grantUriPermissions = true }
        Robolectric.buildContentProvider(FileProvider::class.java).create(info)
    }

    private fun files() = folder.walk().filter { it.isFile }.toList()

    @Test
    fun `the other app reads the picture under an address that tells nothing`() = runBlocking<Unit> {
        val address = pictures.save(picture).getOrThrow()
        val read = context.contentResolver.openInputStream(address)!!.use { BitmapFactory.decodeStream(it) }
        assertThat(read.width to read.height).isEqualTo(30 to 20)
        assertThat(read.getPixel(3, 3)).isEqualTo(Color.GREEN)
        assertThat(address.scheme).isEqualTo("content")
        assertThat(address.lastPathSegment).isEqualTo("summary.png")
        assertThat(context.contentResolver.getType(address)).isEqualTo(StatementPictures.MIME_TYPE)
    }

    @Test
    fun `a second picture does not take the place of the first`() = runBlocking<Unit> {
        val addresses = List(2) { pictures.save(picture).getOrThrow() }
        assertThat(addresses.toSet()).hasSize(2)
        assertThat(files()).hasSize(2)
    }

    @Test
    fun `after a day a picture is gone, and with all data every one`() = runBlocking<Unit> {
        pictures.save(picture).getOrThrow()
        folder.listFiles()!!.single().setLastModified(System.currentTimeMillis() - 25L * 60 * 60 * 1000)
        pictures.save(picture).getOrThrow()
        exports.deleteOld()
        assertThat(files()).hasSize(1)

        exports.deleteAll()
        assertThat(folder.exists()).isFalse()
    }

    @Test
    fun `when there is no room nothing is left behind`() = runBlocking<Unit> {
        // A file where the folder should be
        folder.writeText("in the way")
        assertThat(pictures.save(picture).isFailure).isTrue()
        assertThat(folder.isFile).isTrue()
    }
}
