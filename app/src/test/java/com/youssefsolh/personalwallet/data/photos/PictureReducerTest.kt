package com.youssefsolh.personalwallet.data.photos

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.media.ExifInterface
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.testutil.TestPictures
import com.youssefsolh.personalwallet.testutil.TestPictures.corners
import com.youssefsolh.personalwallet.testutil.TestPictures.jpeg
import com.youssefsolh.personalwallet.testutil.TestPictures.plain
import com.youssefsolh.personalwallet.testutil.TestPictures.withCameraNotes
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import kotlin.math.abs
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressLint("ExifInterface")
class PictureReducerTest {

    private fun reduce(file: ByteArray): Bitmap = TestPictures.read(PictureReducer.reduce(TestPictures.source(file)))

    private fun assertUpright(picture: Bitmap, message: String) {
        val (right, bottom) = picture.width * 3 / 4 to picture.height * 3 / 4
        val (left, top) = picture.width / 4 to picture.height / 4
        val seen = listOf(left to top, right to top, left to bottom, right to bottom).map { (x, y) -> picture.getPixel(x, y) }
        val expected = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        seen.zip(expected).forEach { (color, wanted) ->
            val difference = listOf(Color.red(color) - Color.red(wanted), Color.green(color) - Color.green(wanted), Color.blue(color) - Color.blue(wanted))
            assertWithMessage("$message: ${seen.map { Integer.toHexString(it) }}").that(difference.maxOf(::abs)).isLessThan(24)
        }
    }

    /**
     * The numbers say which edge of the scene the first row and the first column of the file show.
     * The file is put together from that, so the test does not rely on how the app turns a picture.
     */
    @Test
    fun `however the phone was held, the picture stands upright`() {
        val scene = corners(120, 80)
        val (right, bottom) = scene.width - 1 to scene.height - 1
        val files: Map<Int, (row: Int, column: Int) -> Pair<Int, Int>> = mapOf(
            1 to { row, column -> column to row },
            2 to { row, column -> right - column to row },
            3 to { row, column -> right - column to bottom - row },
            4 to { row, column -> column to bottom - row },
            5 to { row, column -> row to column },
            6 to { row, column -> right - row to column },
            7 to { row, column -> right - row to bottom - column },
            8 to { row, column -> row to bottom - column }
        )
        for ((orientation, sceneAt) in files) {
            val (width, height) = if (orientation < 5) 120 to 80 else 80 to 120
            val asStored = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            for (row in 0 until height) for (column in 0 until width) {
                val (x, y) = sceneAt(row, column)
                asStored.setPixel(column, row, scene.getPixel(x, y))
            }

            val picture = reduce(withCameraNotes(jpeg(asStored), orientation))

            assertWithMessage("orientation $orientation").that(picture.width to picture.height).isEqualTo(120 to 80)
            assertUpright(picture, "orientation $orientation")
        }
    }

    @Test
    fun `a large photo gets smaller, a small one keeps its size`() {
        val large = reduce(withCameraNotes(jpeg(corners(4032, 3024)), orientation = 1))
        assertThat(large.width * large.height).isAtMost(PictureReducer.MAX_PIXELS + 4000)
        assertThat(large.width * large.height).isAtLeast(PictureReducer.MAX_PIXELS - 4000)
        assertThat(large.width / large.height.toDouble()).isWithin(0.001).of(4 / 3.0)
        assertUpright(large, "large")

        val small = reduce(jpeg(corners(900, 700)))
        assertThat(small.width to small.height).isEqualTo(900 to 700)
    }

    /** A backup only takes files up to a limit, so no picture may come out larger. Nothing is harder to compress than noise. */
    @Test
    fun `not even the wildest picture gets too large for a backup`() {
        val random = Random(1)
        val noise = Bitmap.createBitmap(IntArray(3000 * 2250) { random.nextInt() or Color.BLACK }, 3000, 2250, Bitmap.Config.ARGB_8888)
        assertThat(PictureReducer.reduce(TestPictures.source(jpeg(noise))).size).isLessThan(PhotoStore.MAX_FILE_BYTES - PhotoCipher.EXTRA_BYTES)
    }

    @Test
    fun `a long screenshot stays wide enough to read`() {
        val picture = reduce(jpeg(plain(1080, 12_000)))
        assertThat(picture.width).isAtLeast(600)
        assertThat(picture.height / picture.width.toDouble()).isWithin(0.05).of(12_000 / 1080.0)
    }

    @Test
    fun `the place and the camera do not get through`() {
        val file = withCameraNotes(jpeg(corners(400, 300)), orientation = 6)
        val before = ExifInterface(ByteArrayInputStream(file))
        assertThat(before.getAttribute(ExifInterface.TAG_MAKE)).isEqualTo(TestPictures.MAKE)
        assertThat(FloatArray(2).also(before::getLatLong)[0]).isWithin(0.01f).of(48.85f)

        val reduced = PictureReducer.reduce(TestPictures.source(file))

        val after = ExifInterface(ByteArrayInputStream(reduced))
        assertThat(after.getAttribute(ExifInterface.TAG_GPS_LATITUDE)).isNull()
        assertThat(after.getAttribute(ExifInterface.TAG_MAKE)).isNull()
        val text = String(reduced, Charsets.ISO_8859_1)
        for (trace in listOf("Exif", TestPictures.MAKE, "http", "XMP")) assertThat(text).doesNotContain(trace)
    }

    @Test
    fun `what is see-through becomes white`() {
        val drawing = plain(200, 100, Color.TRANSPARENT)
        val picture = reduce(TestPictures.file(drawing, Bitmap.CompressFormat.PNG))
        assertThat(picture.getPixel(100, 50)).isEqualTo(Color.WHITE)
    }

    @Test
    fun `something that is no picture is refused`() {
        val photo = jpeg(corners(400, 300))
        for (file in listOf(ByteArray(0), "Hello".toByteArray(), ByteArray(50_000) { it.toByte() }, photo.copyOf(100))) {
            val error = assertThrows(DomainException::class.java) { reduce(file) }
            assertThat(error.error).isEqualTo(DomainError.PHOTO_UNREADABLE)
        }
    }

    @Test
    fun `a preview is small, and what is shown large is not`() {
        val file = jpeg(corners(2400, 1800))
        val preview = PictureReducer.decode(file, shortSide = 200)!!
        assertThat(preview.width to preview.height).isEqualTo(300 to 225)
        assertThat(PictureReducer.decode(file, shortSide = Int.MAX_VALUE)!!.width).isEqualTo(2400)
        assertThat(PictureReducer.decode("Hello".toByteArray(), shortSide = 200)).isNull()
    }
}
