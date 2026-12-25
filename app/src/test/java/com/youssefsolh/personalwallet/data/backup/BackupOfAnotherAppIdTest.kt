package com.youssefsolh.personalwallet.data.backup

import android.app.Application
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.longuse.currenciesAsText
import com.youssefsolh.personalwallet.longuse.withoutIds
import com.youssefsolh.personalwallet.testutil.FakeDocuments
import com.youssefsolh.personalwallet.testutil.TestPhone
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * With another application id the app is another app for Android, and a backup is the only way for the data from the
 * old one to the new one. Version 0.4.0 has written these files, under the id it had: they come back complete,
 * whatever id the app has that reads them.
 */
@RunWith(RobolectricTestRunner::class)
class BackupOfAnotherAppIdTest {

    @get:Rule
    val space = TemporaryFolder()

    private val written = File(javaClass.getResource("/backups/version-0.4.0")!!.toURI())
    private val folder = File(written, "folder")
    private val records = folder.listFiles { file: File -> file.isFile }!!.single()
    private val card by lazy { FakeDocuments.install(File(space.root, "card")) }
    private val phone by lazy { TestPhone("new", File(space.root, "new"), startsAt = 1_800_000_000_000L) }

    @Before
    fun setUp() {
        mockkObject(WorkManager.Companion)
        every { WorkManager.getInstance(any()) } returns mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        phone.database.close()
        unmockkObject(WorkManager.Companion)
    }

    private suspend fun restore(source: BackupSource): Int =
        phone.restorer.restore(source, phone.restorer.open(source).getOrThrow().backup).getOrThrow()

    private suspend fun everythingIsThere() {
        val old: BackupData = BackupFormat.decode(records.readText())
        // So that nobody compares nothing with nothing
        with(old) {
            assertThat(listOf(wallets, transactions, currencies, budgets, recurring, personDebts, debtPayments, attachments).map { it.size })
                .containsExactly(4, 7, 2, 2, 1, 1, 1, 2).inOrder()
            assertThat(categories.count { it.isCustom }).isEqualTo(3)
        }
        val new = phone.repository.createBackup().getOrThrow()
        assertThat(new.withoutIds()).isEqualTo(old.withoutIds())
        assertThat(new.currenciesAsText()).isEqualTo(old.currenciesAsText())
        assertThat(phone.pictures().map { String(it.toByteArray()) })
            .containsExactly("The receipt from the market", "The letter about the loan")
    }

    @Test
    fun `a file brings everything, photos included`() = runBlocking {
        val file = card.add("backup.zip", File(written, "file.backup").readBytes())
        restore(BackupSource.File(DocumentsContract.buildDocumentUriUsingTree(card.tree, file.id)))
        everythingIsThere()
    }

    @Test
    fun `a folder brings everything, and the photos follow`() = runBlocking {
        val old = card.add(records.name, records.readBytes())
        val photos = DocumentsContract.createDocument(
            ApplicationProvider.getApplicationContext<Application>().contentResolver, DocumentsContract.buildDocumentUriUsingTree(card.tree, old.parent!!),
            DocumentsContract.Document.MIME_TYPE_DIR, "wallet-backup-photos"
        )!!
        File(folder, "wallet-backup-photos").listFiles()!!
            .forEach { card.add(it.name, it.readBytes(), DocumentsContract.getDocumentId(photos)) }

        val storage = phone.folder.storageOf(card.tree)
        val found = phone.keeper.list(storage).getOrThrow().single()
        assertThat(found.isWhole).isTrue()
        // So the new app never clears away what the old one has saved
        assertThat(found.isOwn).isFalse()

        assertThat(restore(BackupSource.Kept(storage, found))).isEqualTo(2)
        assertThat(phone.photoReturn.run(isLastTry = false)).isFalse()
        assertThat(phone.photoReturn.state.first().toCome).isEqualTo(0)
        everythingIsThere()
    }
}
