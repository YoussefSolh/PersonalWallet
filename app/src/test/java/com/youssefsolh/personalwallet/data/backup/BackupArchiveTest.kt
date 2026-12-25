package com.youssefsolh.personalwallet.data.backup

import android.util.Base64
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.data.photos.PhotoCipher
import com.youssefsolh.personalwallet.data.photos.PhotoFilesImpl
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.PhotoFile
import com.youssefsolh.personalwallet.domain.repository.PhotoFiles
import com.youssefsolh.personalwallet.domain.repository.PhotoIntake
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.photoStoreIn
import com.youssefsolh.personalwallet.testutil.put
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/** Archives as the app makes them, as people treat them, and as somebody would make them to do harm. */
@RunWith(RobolectricTestRunner::class)
class BackupArchiveTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val oldPhone by lazy { photoStoreIn(File(temporary.root, "old phone")) }
    private val newPhone by lazy { photoStoreIn(File(temporary.root, "new phone")) }

    private val pictures = List(4) { Random(it).nextBytes(40_000 + it) }
    private val photos by lazy { pictures.map { oldPhone.put(it) } }
    private val backup by lazy {
        BackupData(
            wallets = listOf(Wallet(id = "w", name = "Pocket", balance = BigDecimal("10.00"), createdAt = 1, updatedAt = 1)),
            transactions = listOf(
                Transaction(
                    id = "t", amount = BigDecimal("2.50"), type = TransactionType.EXPENSE, description = "Кофе", categoryId = "c",
                    fromWalletId = "w", toWalletId = null, timestamp = 1, createdAt = 1, updatedAt = 1
                )
            ),
            categories = emptyList(),
            attachments = photos,
            timestamp = 1_766_000_000_000
        )
    }

    private fun pack(backup: BackupData = this.backup, from: PhotoStore = oldPhone): ByteArray =
        ByteArrayOutputStream().also { runBlocking { BackupArchive(PhotoFilesImpl(from)).write(backup, it) } }.toByteArray()

    private fun readBackup(file: ByteArray, maxBytes: Int = 1_000_000): BackupData =
        runBlocking { BackupArchive(PhotoFilesImpl(newPhone)).readBackup(ByteArrayInputStream(file), maxBytes) }

    private fun errorOf(file: ByteArray, maxBytes: Int = 1_000_000): DomainError =
        assertThrows(DomainException::class.java) { readBackup(file, maxBytes) }.error

    /** Returns the photos as they would be stored in the database. */
    private fun takeIn(file: InputStream, into: PhotoStore = newPhone, photos: List<Attachment> = this.photos): List<Attachment> = runBlocking {
        val photoFiles = PhotoFilesImpl(into)
        photoFiles.takeIn(photos) { intake ->
            BackupArchive(photoFiles).readPhotos(file, intake)
            intake.photos
        }
    }

    private fun takeIn(file: ByteArray, into: PhotoStore = newPhone, photos: List<Attachment> = this.photos) =
        takeIn(ByteArrayInputStream(file), into, photos)

    /** For each photo, whether it can be looked at. */
    private fun PhotoStore.canRead(photos: List<Attachment>) = photos.map { readPicture(it) != null }

    private fun filesOf(archive: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) put((zip.nextEntry ?: break).name, zip.readBytes())
        }
    }

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray = zip { files.forEach { (name, content) -> add(name, content) } }

    private fun zip(fill: ZipOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { ZipOutputStream(it).use(fill) }.toByteArray()

    private fun ZipOutputStream.add(name: String, content: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(content)
        closeEntry()
    }

    private val json get() = BackupFormat.encode(backup).toByteArray()

    // ---- As the app makes them

    @Test
    fun `a backup with photos comes back whole on another phone`() {
        val file = pack()

        assertThat(readBackup(file)).isEqualTo(backup)
        assertThat(takeIn(file)).isEqualTo(photos)
        assertThat(photos.map { newPhone.readPicture(it)?.toList() }).isEqualTo(pictures.map { it.toList() })
    }

    @Test
    fun `the archive is a ZIP file with the usual JSON first, and nothing of the photos can be seen in it`() {
        val file = pack()

        val files = filesOf(file)
        assertThat(files.keys.toList()).containsExactlyElementsIn(listOf("backup.json") + photos.map { "photos/${it.fileName}" }).inOrder()
        assertThat(files.getValue("backup.json")).isEqualTo(json)
        val content = String(file, Charsets.ISO_8859_1)
        for (picture in pictures) assertThat(content).doesNotContain(String(picture.copyOf(24), Charsets.ISO_8859_1))
    }

    @Test
    fun `photos that share a file are in the archive once`() {
        val twins = photos + photos.first().copy(id = "twin", recordId = "u")
        val file = pack(backup.copy(attachments = twins))

        assertThat(filesOf(file)).hasSize(1 + photos.size)
        assertThat(newPhone.canRead(takeIn(file, photos = twins))).doesNotContain(false)
    }

    /** Hundreds of them must not be in memory together. */
    @Test
    fun `photos are read and written one after the other`() {
        val content = ByteArray(200_000)
        val many = List(600) { PhotoFile("%032x.photo".format(it), content.size.toLong()) }
        var open = 0
        var mostOpen = 0
        val files = object : PhotoFiles {
            override suspend fun list(photos: List<Attachment>) = many
            override fun open(file: PhotoFile): InputStream {
                mostOpen = maxOf(mostOpen, ++open)
                return object : ByteArrayInputStream(content) {
                    override fun close() { open-- }
                }
            }
            override suspend fun <T> takeIn(photos: List<Attachment>, block: suspend (PhotoIntake) -> T): T = error("Not asked for")
        }
        var written = 0L
        val out = object : OutputStream() {
            override fun write(byte: Int) { written++ }
            override fun write(bytes: ByteArray, offset: Int, length: Int) { written += length }
        }

        runBlocking { BackupArchive(files).write(backup, out) }

        assertThat(written).isAtLeast(600L * 200_000)
        assertThat(mostOpen).isEqualTo(1)
    }

    // ---- As people treat them

    @Test
    fun `an archive that was unpacked and packed again is read, whatever the order`() {
        val files = filesOf(pack())
        val again = zip {
            putNextEntry(ZipEntry("My backup/"))
            closeEntry()
            files.entries.reversed().forEach { (name, content) ->
                add("My backup/$name", content)
                add("__MACOSX/My backup/._${name.substringAfterLast('/')}", ByteArray(300))
            }
        }

        assertThat(readBackup(again)).isEqualTo(backup)
        assertThat(newPhone.canRead(takeIn(again))).doesNotContain(false)
    }

    @Test
    fun `other files that happen to be archives are no backup`() {
        assertThat(errorOf(zip("word/document.xml" to ByteArray(50_000), "[Content_Types].xml" to ByteArray(500)))).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        assertThat(errorOf(zip("backup.json" to "Hello".toByteArray()))).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        assertThat(errorOf("PK and then something else".toByteArray())).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        assertThat(errorOf(zip())).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
    }

    @Test
    fun `a photo that is not on the phone any more does not stop the backup`() {
        oldPhone.delete(photos[1].fileName)
        val file = pack()

        assertThat(readBackup(file).attachments).isEqualTo(photos)
        assertThat(newPhone.canRead(takeIn(file))).containsExactly(true, false, true, true).inOrder()
    }

    @Test
    fun `one damaged photo is missing, the others are not`() {
        val file = pack()
        val inside = oldPhone.open(photos[1].fileName).use { it.readBytes() }
        val place = String(file, Charsets.ISO_8859_1).indexOf(String(inside.copyOfRange(100, 140), Charsets.ISO_8859_1))
        assertThat(place).isGreaterThan(0)
        file[place] = (file[place] + 1).toByte()

        assertThat(newPhone.canRead(takeIn(file))).containsExactly(true, false, true, true).inOrder()
    }

    @Test
    fun `an archive that was cut short gives what is left of it`() {
        val file = pack()
        val cut = file.copyOf(file.size * 6 / 10)

        assertThat(readBackup(cut)).isEqualTo(backup)
        assertThat(newPhone.canRead(takeIn(cut))).containsExactly(true, true, false, false).inOrder()
        assertThat(errorOf(file.copyOf(200))).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
    }

    @Test
    fun `an archive damaged anywhere never does more than lose photos`() {
        val file = pack()
        val random = Random(3)
        repeat(150) { round ->
            val damaged = file.copyOf()
            repeat(1 + round % 4) { damaged[random.nextInt(damaged.size)] = random.nextInt().toByte() }
            val phone = photoStoreIn(File(temporary.root, "phone $round"))
            try {
                readBackup(damaged)
            } catch (e: DomainException) {
                assertThat(e.error).isAnyOf(DomainError.NOT_A_BACKUP_FILE, DomainError.BACKUP_FROM_NEWER_VERSION)
            }
            val result = takeIn(damaged, phone)
            for ((photo, picture) in result.zip(pictures)) {
                phone.readPicture(photo)?.let { assertThat(it).isEqualTo(picture) }
            }
        }
    }

    @Test
    fun `when the file itself can not be read, that is reported and not taken for damage`() {
        val file = pack()
        val failing = object : FilterInputStream(ByteArrayInputStream(file)) {
            var left = file.size / 2
            override fun read(target: ByteArray, offset: Int, length: Int): Int {
                if (left <= 0) throw IOException("The stick was pulled out")
                return super.read(target, offset, minOf(length, left)).also { left -= it }
            }
        }
        val error = assertThrows(IOException::class.java) { takeIn(failing) }
        assertThat(error).hasMessageThat().isEqualTo("The stick was pulled out")
    }

    // ---- On a phone that has some of it already

    @Test
    fun `what the phone has already is not copied again`() {
        val file = pack()
        var written = 0
        val samePhone = photoStoreIn(File(temporary.root, "old phone")) { written++; FileOutputStream(it) }

        assertThat(takeIn(file, samePhone)).isEqualTo(photos)
        assertThat(written).isEqualTo(0)

        samePhone.delete(photos[2].fileName)
        assertThat(samePhone.canRead(takeIn(file, samePhone))).doesNotContain(false)
        assertThat(written).isEqualTo(1)
    }

    @Test
    fun `a photo never takes the place of another one`() {
        val file = pack()
        val own = Random(99).nextBytes(20_000)
        val key = PhotoCipher.newKey()
        newPhone.write(photos[0].fileName, PhotoCipher.encrypt(own, key))

        val restored = takeIn(file)

        assertThat(restored[0].fileName).isNotEqualTo(photos[0].fileName)
        assertThat(restored.drop(1)).isEqualTo(photos.drop(1))
        assertThat(newPhone.canRead(restored)).doesNotContain(false)
        val ownPhoto = photos[0].copy(fileKey = key, checksum = PhotoStore.checksum(own), size = own.size.toLong())
        assertThat(newPhone.readPicture(ownPhoto)).isEqualTo(own)
    }

    // ---- Made to do harm

    @Test
    fun `names that lead elsewhere lead nowhere`() {
        val target = photos[0]
        val inside = oldPhone.open(target.fileName).use { it.readBytes() }
        val hostileNames = listOf("../../shared_prefs/settings.xml", "/data/evil", "photos/../../evil", "..\\..\\evil", "photos/", "")
        val hostilePhotos = listOf("../../databases/wallet_database", "/etc/hosts", "..", "").map { target.copy(id = it, fileName = it) }
        val hostile = backup.copy(attachments = hostilePhotos + target)
        val file = zip {
            add("backup.json", BackupFormat.encode(hostile).toByteArray())
            (hostileNames + hostilePhotos.map { it.fileName }).filter { it.isNotEmpty() }.distinct().forEach { add(it, inside) }
            add("photos/${target.fileName}", inside)
        }
        val before = temporary.root.walk().toSet()

        val restored = takeIn(file, photos = readBackup(file).attachments)

        val added = temporary.root.walk().toSet() - before
        assertThat(added.filter { it.isFile }.map { it.name }).containsExactly(target.fileName)
        assertThat(newPhone.canRead(restored)).containsExactly(false, false, false, false, true).inOrder()
    }

    @Test(timeout = 30_000)
    fun `a JSON that unpacks to gigabytes is stopped at the limit`() {
        val zeros = ByteArray(1024 * 1024)
        val file = zip {
            putNextEntry(ZipEntry("backup.json"))
            repeat(300) { write(zeros) }
            closeEntry()
        }
        assertThat(file.size).isLessThan(1024 * 1024)
        assertThat(errorOf(file, maxBytes = 2_000_000)).isEqualTo(DomainError.BACKUP_TOO_LARGE)
    }

    @Test(timeout = 30_000)
    fun `a photo that unpacks to gigabytes ends the reading`() {
        val zeros = ByteArray(1024 * 1024)
        val inside = photos.associate { it.fileName to oldPhone.open(it.fileName).use { file -> file.readBytes() } }
        val file = zip {
            add("backup.json", json)
            add(photos[0].fileName, inside.getValue(photos[0].fileName))
            putNextEntry(ZipEntry(photos[1].fileName))
            repeat(300) { write(zeros) }
            closeEntry()
            add(photos[2].fileName, inside.getValue(photos[2].fileName))
        }
        var read = 0
        val counting = object : FilterInputStream(ByteArrayInputStream(file)) {
            override fun read(target: ByteArray, offset: Int, length: Int) = super.read(target, offset, length).also { read += maxOf(it, 0) }
        }

        assertThat(newPhone.canRead(takeIn(counting))).containsExactly(true, false, false, false).inOrder()
        assertWithMessage("bytes looked at").that(read).isLessThan(file.size * 2 / 3)
    }

    @Test(timeout = 30_000)
    fun `many small bombs are no better than a large one`() {
        val zeros = ByteArray(PhotoStore.MAX_FILE_BYTES)
        val file = zip {
            repeat(100) { add("photos/%032x.photo".format(it), zeros) }
            add("backup.json", json)
        }
        assertThat(errorOf(file)).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
        val strangers = zip {
            repeat(30) { add("$it.txt", zeros) }
            add("backup.json", json)
        }
        assertThat(errorOf(strangers)).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
    }

    /** A photo that fits its key, in a file of nothing but zeros. */
    private fun photoOfZeros(number: Int): Pair<Attachment, ByteArray> {
        val key = Random(number).nextBytes(32)
        val nonce = ByteArray(12)
        fun encrypt(picture: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(byteArrayOf(1))
            doFinal(picture)
        }
        val picture = encrypt(ByteArray(1_000_000)).copyOf(1_000_000)
        val photo = Attachment(
            id = "z$number", recordId = "t", fileName = "%032x.photo".format(number), fileKey = Base64.encodeToString(key, Base64.NO_WRAP),
            checksum = PhotoStore.checksum(picture), size = picture.size.toLong(), createdAt = 1L
        )
        return photo to byteArrayOf(1) + nonce + encrypt(picture)
    }

    @Test
    fun `photos do not take much more room on the phone than in the archive`() {
        val zeros = List(20, ::photoOfZeros)
        val file = zip { zeros.forEach { (photo, content) -> add("photos/${photo.fileName}", content) } }
        assertThat(file.size).isLessThan(100_000)

        val restored = takeIn(file, photos = zeros.map { it.first })

        // The first one is a photo as it should be, and shows what kind of archive this is
        assertThat(newPhone.canRead(restored).count { it }).isEqualTo(1)
        assertThat(File(temporary.root, "new phone").walk().filter { it.isFile }.sumOf { it.length() }).isLessThan(1_100_000)
    }

    @Test(timeout = 60_000)
    fun `an archive with an endless list of files is given up`() {
        val file = zip {
            repeat(200_001) { add("$it", ByteArray(0)) }
            add("backup.json", json)
        }
        assertThat(errorOf(file)).isEqualTo(DomainError.NOT_A_BACKUP_FILE)
    }

    @Test
    fun `a photo that does not belong to the key in the JSON is refused`() {
        val file = pack()
        val wrong = photos.mapIndexed { index, photo ->
            when (index) {
                0 -> photo.copy(fileKey = photos[1].fileKey)
                1 -> photo.copy(checksum = photos[2].checksum)
                2 -> photo.copy(size = photo.size + 1)
                else -> photo
            }
        }
        assertThat(newPhone.canRead(takeIn(file, photos = wrong))).containsExactly(false, false, false, true).inOrder()
        assertThat(File(temporary.root, "new phone").list()).asList().containsExactly(photos.last().fileName)
    }

    @Test
    fun `sizes that can not be true are not believed`() {
        val file = pack()
        for (size in listOf(-1L, -1_000_000L, Long.MIN_VALUE, Long.MAX_VALUE, Int.MAX_VALUE.toLong(), 1L)) {
            val restored = takeIn(file, photos = listOf(photos[0].copy(size = size), photos[1]))
            assertThat(newPhone.has(restored[0])).isFalse()
            assertThat(newPhone.canRead(restored)[1]).isTrue()
        }
    }
}
