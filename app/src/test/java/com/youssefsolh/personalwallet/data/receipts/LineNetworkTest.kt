package com.youssefsolh.personalwallet.data.receipts

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException
import kotlin.random.Random

/** The files are checked before they are used, and what is made of them does not trust them either. */
@RunWith(RobolectricTestRunner::class)
class LineNetworkTest {
    private val folder = File("src/receipts/assets/receipts")
    private fun file(name: String) = File(folder, name).readBytes()

    @Test
    fun `the files in the project are the ones that the app expects`() {
        assertThat(ReceiptNetworks.open { File(folder, it).inputStream() }).isNotNull()
        assertThat(LineNetwork.of(file("latin.net")).height).isEqualTo(36)
        assertThat(LineNetwork.of(file("arabic.net")).height).isEqualTo(48)
    }

    @Test
    fun `without a file, or with a damaged one, there is no reader`() {
        assertThat(ReceiptNetworks.open { throw FileNotFoundException(it) }).isNull()
        assertThat(ReceiptNetworks.open { ByteArray(0).inputStream() }).isNull()
        assertThat(ReceiptNetworks.open { name -> file(name).also { it[200_000] = (it[200_000] + 1).toByte() }.inputStream() }).isNull()
        assertThat(ReceiptNetworks.open { ByteArray(5_000_000).inputStream() }).isNull()
    }

    @Test
    fun `a file that is cut or changed is refused in an orderly way, or read`() {
        val whole = file("latin.net")
        for (length in listOf(0, 3, 4, 100, 2_000, whole.size / 2)) {
            assertThrows(IllegalArgumentException::class.java) { LineNetwork.of(whole.copyOf(length)) }
        }
        val random = Random(1)
        repeat(300) {
            // Most changes are in the numbers of the layers and do no harm. Those near the start change its structure
            val changed = whole.copyOf().also { file -> repeat(3) { file[random.nextInt(if (it == 0) file.size else 3_000)] = random.nextInt(256).toByte() } }
            try {
                LineNetwork.of(changed)
            } catch (_: IllegalArgumentException) {
            }
        }
        assertThrows(IllegalArgumentException::class.java) { LineNetwork.of(random.nextBytes(100_000)) }
    }

    @Test
    fun `Arabic words are turned around, and the numbers between them are not`() {
        assertThat(PrintedText.forward("5 " + "عدد الأصناف".reversed())).isEqualTo("عدد الأصناف 5")
        assertThat(PrintedText.forward("12/11/2026 :" + "التاريخ".reversed())).isEqualTo("التاريخ: 12/11/2026")
    }

    @Test
    fun `any picture is read without failing`() {
        val reader = ReceiptNetworks.open { File(folder, it).inputStream() }!!
        val random = Random(2)
        val pictures = listOf(1 to 1, 1 to 500, 500 to 1, 40 to 40, 300 to 200).map { (width, height) -> GreyPicture(width, height, random.nextBytes(width * height)) } +
            GreyPicture(300, 200, ByteArray(60_000)) +
            // Stripes, which look like lines of print
            GreyPicture(300, 200, ByteArray(60_000) { if (it / 300 % 20 < 9 && it % 300 % 12 < 6) 20 else -20 })
        pictures.forEach { reader.read(it) }
    }
}
