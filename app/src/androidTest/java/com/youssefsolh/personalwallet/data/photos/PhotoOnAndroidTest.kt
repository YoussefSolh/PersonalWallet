package com.youssefsolh.personalwallet.data.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.PictureSource
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.InputStream
import javax.inject.Inject
import kotlin.random.Random

/**
 * A photo with the parts of Android that the other tests only imitate: how it reads the notes a camera leaves in a
 * picture, its encryption, and the pipe through which another app reads a shared photo.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class PhotoOnAndroidTest {

    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var attachments: AttachmentRepository

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val fromCamera = File(context.cacheDir, "photo_test.jpg")
    private var added: Attachment? = null

    @Before
    fun setUp() = hiltRule.inject()

    @After
    fun cleanUp(): Unit = runBlocking {
        fromCamera.delete()
        added?.let {
            attachments.delete(it)
            attachments.finishDeleting(listOf(it))
        }
    }

    /** With the phone held upright, a camera saves the picture on its side and notes that. Its left part is red, the rest is noise. */
    private fun takePhoto(): PictureSource {
        val random = Random(1)
        val pixels = IntArray(WIDTH * HEIGHT) { if (it % WIDTH < WIDTH / 4) Color.RED else random.nextInt() or Color.BLACK }
        fromCamera.outputStream().use {
            Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
        ExifInterface(fromCamera.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_MAKE, "Test camera")
            saveAttributes()
        }
        return object : PictureSource {
            override fun open(): InputStream = fromCamera.inputStream()
        }
    }

    @Test
    fun aPhotoIsTurnedUprightEncryptedAndReachesAnotherAppWhole() = runBlocking<Unit> {
        val photo = attachments.add("photo_test", takePhoto()).getOrThrow().also { added = it }
        val jpeg = attachments.read(photo).getOrThrow()

        val upright = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertThat(upright.width).isEqualTo(HEIGHT)
        assertThat(upright.height).isEqualTo(WIDTH)
        // What was on the left is at the top now
        val top = upright.getPixel(HEIGHT / 2, WIDTH / 8)
        assertThat(Color.red(top)).isGreaterThan(200)
        assertThat(Color.green(top)).isLessThan(60)
        assertThat(String(jpeg, Charsets.ISO_8859_1)).doesNotContain("Test camera")

        val file = File(context.noBackupFilesDir, "photos/${photo.fileName}").readBytes()
        assertThat(file.size).isEqualTo(jpeg.size + PhotoCipher.EXTRA_BYTES)
        assertThat(file.copyOf(3)).isNotEqualTo(jpeg.copyOf(3))

        // A pipe holds 64 KB, so writing has to go on while the other app reads
        assertThat(jpeg.size).isGreaterThan(200_000)
        val received = context.contentResolver.openInputStream(SharedPhotoProvider.addressOf(context, photo))!!.use { it.readBytes() }
        assertThat(received).isEqualTo(jpeg)
    }

    private companion object {
        const val WIDTH = 1200
        const val HEIGHT = 900
    }
}
