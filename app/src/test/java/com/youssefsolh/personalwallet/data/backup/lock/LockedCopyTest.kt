package com.youssefsolh.personalwallet.data.backup.lock

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class LockedCopyTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val password = "correct horse battery staple"
    private val key = ByteArray(32) { it.toByte() }

    /** So few rounds that hundreds of files can be opened here. */
    private val header = LockedCopy.Header.create(password.toCharArray(), key, rounds = 3)

    private fun lock(content: ByteArray, header: LockedCopy.Header = this.header, key: ByteArray = this.key): ByteArray {
        val file = ByteArrayOutputStream()
        LockedCopy.seal(file, header, key).use { it.write(content) }
        return file.toByteArray()
    }

    private fun open(file: InputStream, password: String = this.password): InputStream {
        val header = LockedCopy.Header.read(file)
        val key = header.keyFor(password.toCharArray()) ?: throw DomainException(DomainError.WRONG_PASSWORD)
        return LockedCopy.open(file, header, key)
    }

    private fun read(file: ByteArray, password: String = this.password): ByteArray =
        open(ByteArrayInputStream(file), password).use { it.readBytes() }

    /** What the app would tell the user, or null when it opens the file as if nothing were wrong. */
    private fun problemOf(file: ByteArray): DomainError? = try {
        read(file)
        null
    } catch (e: DomainException) {
        e.error
    } catch (e: DamagedCopyException) {
        (e.cause as DomainException).error
    }

    private fun text(length: Int) = ByteArray(length) { ('a' + it % 26).code.toByte() }

    @Test
    fun `what was locked is read again, however long it is`() {
        // The first piece is shorter than the others, and one that is just full must not look like the last
        for (length in listOf(0, 1, 500, 65_479, 65_480, 65_481, 65_480 + 65_520, 65_480 + 65_520 + 1, 400_000)) {
            assertWithMessage("$length bytes").that(read(lock(text(length)))).isEqualTo(text(length))
        }
    }

    @Test
    fun `it is read again in single bytes, and when it comes in single bytes`() {
        val file = lock(text(70_000))
        assertThat(open(ByteArrayInputStream(file)).use { stream -> generateSequence { stream.read().takeIf { it >= 0 } }.count() })
            .isEqualTo(70_000)
        val slow = object : InputStream() {
            val whole = ByteArrayInputStream(file)
            override fun read() = whole.read()
            override fun read(target: ByteArray, offset: Int, length: Int) = whole.read(target, offset, minOf(length, 1))
        }
        assertThat(open(slow).use { it.readBytes() }).isEqualTo(text(70_000))
    }

    @Test
    fun `nobody sees what is in it, nor that two files hold the same`() {
        val file = lock(text(1_000))
        assertThat(String(file, Charsets.ISO_8859_1)).doesNotContain("abcdef")
        assertThat(file.drop(LockedCopy.Header.SIZE)).isNotEqualTo(lock(text(1_000)).drop(LockedCopy.Header.SIZE))
    }

    /**
     * Opens a file with nothing but what docs/BACKUP_FORMAT.md says and Java's own encryption. If this test has to be
     * changed, the files that people have can't be opened any more.
     */
    @Test
    fun `a file is laid out as the description says`() {
        val content = text(200_000)
        val file = lock(content)

        assertThat(String(file, 0, 20, Charsets.US_ASCII)).isEqualTo("locked wallet backup")
        assertThat(file[20]).isEqualTo(1)
        val rounds = ByteBuffer.wrap(file).getInt(21)
        assertThat(rounds).isEqualTo(3)
        val fromPassword = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA512")
            .generateSecret(PBEKeySpec(password.toCharArray(), file.copyOfRange(25, 41), rounds, 256)).encoded
        val contentKey = decrypt(fromPassword, iv = file.copyOfRange(41, 53), file.copyOfRange(53, 101), extra = file.copyOf(41))
        assertThat(contentKey).isEqualTo(key)

        assertThat(file[101]).isEqualTo(40)
        // HKDF with SHA-256 (RFC 5869). One round of it gives the 32 bytes
        val salted = hmac(file.copyOfRange(102, 134), contentKey)
        val fileKey = hmac(salted, file.copyOf(101) + byteArrayOf(1))
        val pieces = file.drop(141).let { listOf(it.take(65_536 - 40)) + it.drop(65_536 - 40).chunked(65_536) }
        assertThat(pieces).hasSize(4)
        val decrypted = pieces.flatMapIndexed { number, piece ->
            val iv = ByteBuffer.allocate(12).put(file, 134, 7).putInt(number).put(if (number == pieces.lastIndex) 1 else 0)
            decrypt(fileKey, iv.array(), piece.toByteArray()).asList()
        }
        assertThat(decrypted.toByteArray()).isEqualTo(content)
    }

    private fun decrypt(key: ByteArray, iv: ByteArray, content: ByteArray, extra: ByteArray = ByteArray(0)): ByteArray =
        Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            updateAAD(extra)
            doFinal(content)
        }

    private fun hmac(key: ByteArray, content: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(content)

    /**
     * These files were written when version 1 was new. People keep files like them for years, so what this test wants
     * may never change. A later version gets files and a test of its own. scripts/open_backup.py opens them as well.
     */
    @Test
    fun `files of version 1 open for ever`() {
        val password = "correct horse battery staple"
        assertThat(read(fixedFile("version-1.backup"), password)).isEqualTo(fixedFile("backup.json"))
        assertThat(BackupFormat.decode(String(read(fixedFile("version-1.backup"), password))).wallets.single().name)
            .isEqualTo("Cash – نقد")

        // Two pieces, another number of rounds, and a password with letters that can be composed in two ways
        val otherPassword = "Ünï côdé – كلمة سر 🐢"
        for (form in listOf(Normalizer.Form.NFC, Normalizer.Form.NFD)) {
            assertThat(read(fixedFile("version-1-long.backup"), Normalizer.normalize(otherPassword, form)))
                .isEqualTo("0123456789".repeat(7_000).toByteArray())
        }
    }

    private fun fixedFile(name: String): ByteArray = javaClass.getResourceAsStream("/locked/$name")!!.use { it.readBytes() }

    @Test
    fun `any single byte that changes is noticed`() {
        val file = lock(text(100))
        for (position in file.indices) {
            for (change in listOf(0x01, 0x80, 0xFF)) {
                val changed = file.copyOf().also { it[position] = (it[position].toInt() xor change).toByte() }
                assertWithMessage("byte $position").that(problemOf(changed)).isNotNull()
            }
        }
        assertThat(problemOf(file)).isNull()
    }

    @Test
    fun `a file that was cut is noticed, wherever that happened`() {
        val file = lock(text(100))
        for (length in file.indices) {
            assertWithMessage("$length bytes").that(problemOf(file.copyOf(length))).isNotNull()
        }
        // Exactly between two pieces: nothing is missing in any of them
        val long = lock(text(300_000))
        for (pieces in 1..4) {
            assertWithMessage("$pieces pieces").that(problemOf(long.copyOf(101 + pieces * 65_536))).isEqualTo(DomainError.BACKUP_DAMAGED)
        }
    }

    @Test
    fun `something added at the end is noticed`() {
        val file = lock(text(100))
        for (more in listOf(byteArrayOf(0), ByteArray(70_000), file)) {
            assertThat(problemOf(file + more)).isEqualTo(DomainError.BACKUP_DAMAGED)
        }
    }

    @Test
    fun `pieces that were moved, left out, doubled or taken from another file are noticed`() {
        val file = lock(text(300_000)).asList()
        val beginning = file.take(101)
        val pieces = file.drop(101).chunked(65_536)
        val others = lock(text(300_000)).drop(101).chunked(65_536)
        assertThat(pieces).hasSize(5)
        val wrong = mapOf(
            "moved" to listOf(pieces[0], pieces[2], pieces[1], pieces[3], pieces[4]),
            "first moved" to listOf(pieces[1], pieces[0], pieces[2], pieces[3], pieces[4]),
            "left out" to listOf(pieces[0], pieces[1], pieces[3], pieces[4]),
            "doubled" to listOf(pieces[0], pieces[1], pieces[1], pieces[2], pieces[3], pieces[4]),
            "from another file" to listOf(pieces[0], others[1], pieces[2], pieces[3], pieces[4]),
            "the end of another file" to listOf(pieces[0], pieces[1], pieces[2], pieces[3], others[4])
        )
        for ((what, order) in wrong) {
            assertWithMessage(what).that(problemOf((beginning + order.flatten()).toByteArray())).isEqualTo(DomainError.BACKUP_DAMAGED)
        }
    }

    @Test
    fun `everything before the damage is right, and nothing comes after it`() {
        val file = lock(text(200_000)).also { it[150_000] = (it[150_000] + 1).toByte() }
        val stream = open(ByteArrayInputStream(file))
        val piece = ByteArray(1_000)
        val read = ByteArrayOutputStream()
        assertThrows(DamagedCopyException::class.java) {
            while (true) read.write(piece, 0, stream.read(piece))
        }
        assertThat(read.size()).isAtLeast(130_000)
        assertThat(read.toByteArray()).isEqualTo(text(200_000).copyOf(read.size()))
        assertThrows(DamagedCopyException::class.java) { stream.read() }
        assertThrows(DamagedCopyException::class.java) { stream.read(piece) }
    }

    @Test
    fun `the header of another password does not fit the content`() {
        // As if somebody had put a password of their own in front of a file whose key they know
        val other = LockedCopy.Header.create("another password".toCharArray(), key, rounds = 3)
        val file = lock(text(100), header).also { other.bytes.copyInto(it) }
        assertThrows(DamagedCopyException::class.java) { read(file, "another password") }
    }

    @Test
    fun `only the right password opens it`() {
        val file = lock(text(100))
        for (wrong in listOf("Correct horse battery staple", "correct horse battery stapl", "", " ", "x".repeat(5_000))) {
            assertThat(LockedCopy.Header.read(ByteArrayInputStream(file)).keyFor(wrong.toCharArray())).isNull()
        }
        assertThat(read(file, "  correct horse battery staple ")).isEqualTo(text(100))
    }

    @Test
    fun `a wrong password and a damaged header look the same`() {
        val file = lock(text(100))
        for (position in 25 until LockedCopy.Header.SIZE) {
            val changed = file.copyOf().also { it[position] = (it[position] + 1).toByte() }
            assertThat(problemOf(changed)).isEqualTo(DomainError.WRONG_PASSWORD)
        }
    }

    @Test
    fun `errors hold nothing of what went on inside`() {
        val file = lock(text(100)).also { it[it.lastIndex] = (it.last() + 1).toByte() }
        val error = assertThrows(DamagedCopyException::class.java) { read(file) }
        val told = generateSequence<Throwable>(error) { it.cause }.toList()
        assertThat(told.map { it.message }).containsExactly("The backup is damaged", "BACKUP_DAMAGED").inOrder()
        assertThat(told.flatMap { it.suppressed.asList() }).isEmpty()
    }

    @Test
    fun `a file of a newer version says so, before anybody types a password`() {
        for (length in listOf(21, 30, 101, 500)) {
            val newer = lock(text(1_000)).also { it[20] = 2 }.copyOf(length)
            assertThat(problemOf(newer)).isEqualTo(DomainError.BACKUP_FROM_NEWER_VERSION)
        }
    }

    @Test
    fun `absurd headers are refused at once`() {
        val file = lock(text(100))
        for (rounds in listOf(0, -1, Int.MIN_VALUE, Int.MAX_VALUE, 10_000_001)) {
            val hostile = file.copyOf().also { ByteBuffer.wrap(it).putInt(21, rounds) }
            val before = System.nanoTime()
            assertThat(problemOf(hostile)).isEqualTo(DomainError.BACKUP_DAMAGED)
            assertThat((System.nanoTime() - before) / 1_000_000).isLessThan(500)
        }
        assertThat(problemOf(ByteArray(0))).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        assertThat(problemOf(ByteArray(1_000))).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        assertThat(problemOf("locked wallet backup".toByteArray())).isEqualTo(DomainError.BACKUP_DAMAGED)
        assertThat(problemOf("locked wallet backup of mine\n".toByteArray() + ByteArray(1_000))).isNotNull()
    }

    @Test
    fun `a header is all that is read of an endless file`() {
        val endless = object : InputStream() {
            var taken = 0
            override fun read(): Int = header.bytes.getOrElse(taken++) { 1 }.toInt() and 0xFF
        }
        assertThat(LockedCopy.Header.read(endless)).isEqualTo(header)
        assertThat(endless.taken).isEqualTo(LockedCopy.Header.SIZE)
    }

    @Test
    fun `a locked file is recognised at its beginning, and is still there from its first byte`() {
        val file = lock(text(100))
        val stream = file.inputStream().buffered()
        assertThat(LockedCopy.isLocked(stream)).isTrue()
        assertThat(stream.readBytes()).isEqualTo(file)

        val others = listOf("", "l", "locked wallet backu", "{\"version\":\"1\"}", "\uFEFF{", "PK\u0003\u0004", "locked wallet backuP and more")
        for (other in others) {
            val bytes = other.toByteArray().inputStream().buffered()
            assertWithMessage(other).that(LockedCopy.isLocked(bytes)).isFalse()
            assertThat(String(bytes.readBytes())).isEqualTo(other)
        }
    }

    @Test
    fun `trouble with reading the file is not taken for damage`() {
        val file = lock(text(100_000))
        for (length in listOf(110, 141, 50_000, 90_000)) {
            val gone = IOException("The card was taken out")
            val broken = object : InputStream() {
                override fun read(): Int = throw gone
            }
            val stream = open(SequenceInputStream(ByteArrayInputStream(file, 0, length), broken))
            assertThat(assertThrows(IOException::class.java) { stream.readBytes() }).isSameInstanceAs(gone)
        }
    }

    @Test
    fun `closing closes the file`() {
        var closed = 0
        val out = object : ByteArrayOutputStream() {
            override fun close() { closed++ }
        }
        LockedCopy.seal(out, header, key).use { it.write(text(10)) }
        assertThat(closed).isEqualTo(1)

        val source = object : ByteArrayInputStream(out.toByteArray()) {
            override fun close() { closed++ }
        }
        open(source).close()
        assertThat(closed).isEqualTo(2)
    }

    @Test
    fun `a large backup needs little memory, both ways`() {
        val file = File(folder.root, "large")
        val piece = text(8_192)
        val pieces = 30 * 1024 * 1024 / piece.size
        val before = memoryInUse()
        var most = 0L

        LockedCopy.seal(file.outputStream(), header, key).use { out ->
            repeat(pieces) { number ->
                out.write(piece)
                if (number % 500 == 0) most = maxOf(most, memoryInUse())
            }
        }
        assertThat(file.length()).isGreaterThan(30L * 1024 * 1024)
        var read = 0L
        open(file.inputStream()).use { stream ->
            val target = ByteArray(piece.size)
            for (number in generateSequence(0) { it + 1 }) {
                val length = stream.read(target)
                if (length < 0) break
                read += length
                if (number % 500 == 0) most = maxOf(most, memoryInUse())
            }
        }

        assertThat(read).isEqualTo(30L * 1024 * 1024)
        assertThat(most - before).isLessThan(2L * 1024 * 1024)
    }

    private fun memoryInUse(): Long = Runtime.getRuntime().run {
        gc()
        totalMemory() - freeMemory()
    }
}
