package com.youssefsolh.personalwallet.data.photos

import android.app.Application
import android.content.pm.ProviderInfo
import android.net.Uri
import android.provider.OpenableColumns
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.dao.AttachmentDao
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.testutil.photoStoreIn
import com.youssefsolh.personalwallet.testutil.put
import io.mockk.coEvery
import io.mockk.mockk
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException
import java.util.TimeZone
import kotlin.random.Random

/** What another app gets when a photo is shared with it. */
@RunWith(RobolectricTestRunner::class)
class SharedPhotoProviderTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val store by lazy { photoStoreIn(temporary.root) }
    private val dao: AttachmentDao = mockk { coEvery { getById(any()) } returns null }
    private val picture = Random(1).nextBytes(300_000)
    private val photo by lazy { store.put(picture).copy(createdAt = 1_766_577_600_000) }
    private val address: Uri by lazy { SharedPhotoProvider.addressOf(context, photo) }
    private val resolver = context.contentResolver

    class Provider : SharedPhotoProvider() {
        override val dependencies: Dependencies get() = given!!

        /** Robolectric's pipe is a file: it takes everything at once, and does not let the reader wait. */
        override fun inBackground(work: () -> Unit) = work()

        companion object {
            var given: Dependencies? = null
        }
    }

    @Before
    fun setUp() {
        Provider.given = object : SharedPhotoProvider.Dependencies {
            override fun attachmentDao() = dao
            override fun photoStore() = store
        }
        coEvery { dao.getById(photo.id) } returns photo.toEntity("alex")
        val info = ProviderInfo().apply { authority = "${context.packageName}.photos"; grantUriPermissions = true }
        Robolectric.buildContentProvider(Provider::class.java).create(info)
    }

    @Test
    fun `the other app reads the picture, as often as it likes`() {
        repeat(2) { assertThat(resolver.openInputStream(address)!!.use { it.readBytes() }).isEqualTo(picture) }
        assertThat(resolver.getType(address)).isEqualTo("image/jpeg")
    }

    @Test
    fun `it stays encrypted on the phone`() {
        resolver.openInputStream(address)!!.use { it.readBytes() }
        assertThat(temporary.root.list()).asList().containsExactly(photo.fileName)
        assertThat(File(temporary.root, photo.fileName).readBytes()).isNotEqualTo(picture)
    }

    @Test
    fun `it has a name and a size, which other apps ask for first`() {
        val before = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            resolver.query(address, null, null, null, null)!!.use { row ->
                assertThat(row.moveToFirst()).isTrue()
                assertThat(row.getString(row.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))).isEqualTo("photo-2025-12-24-120000.jpg")
                assertThat(row.getLong(row.getColumnIndexOrThrow(OpenableColumns.SIZE))).isEqualTo(picture.size.toLong())
            }
            resolver.query(address, arrayOf(OpenableColumns.SIZE, "_data"), null, null, null)!!.use { row ->
                row.moveToFirst()
                assertThat(row.isNull(row.getColumnIndexOrThrow("_data"))).isTrue()
            }
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test
    fun `a photo that was deleted or damaged meanwhile is not there`() {
        val gone = SharedPhotoProvider.addressOf(context, photo.copy(id = "gone"))
        assertThrows(FileNotFoundException::class.java) { resolver.openInputStream(gone) }
        resolver.query(gone, null, null, null, null)!!.use { assertThat(it.count).isEqualTo(0) }

        File(temporary.root, photo.fileName).appendText("x")
        assertThrows(FileNotFoundException::class.java) { resolver.openInputStream(address) }
    }

    @Test
    fun `nobody can write to it or delete it`() {
        assertThrows(FileNotFoundException::class.java) { resolver.openOutputStream(address, "w") }
        assertThat(resolver.delete(address, null, null)).isEqualTo(0)
        assertThat(resolver.openInputStream(address)!!.use { it.readBytes() }).isEqualTo(picture)
    }

    @Test
    fun `in the manifest it is closed to everybody who was not given an address`() {
        val info = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PROVIDERS)
            .providers!!.single { it.name == SharedPhotoProvider::class.java.name }
        assertThat(info.authority).isEqualTo("${context.packageName}.photos")
        assertThat(info.exported).isFalse()
        assertThat(info.grantUriPermissions).isTrue()
    }
}
