package com.youssefsolh.personalwallet.presentation.exporting

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.ProviderInfo
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.exporting.ExportExample
import com.youssefsolh.personalwallet.data.exporting.SavingPlace
import com.youssefsolh.personalwallet.data.exporting.Spreadsheet
import com.youssefsolh.personalwallet.data.exporting.TablesExporter
import com.youssefsolh.personalwallet.domain.usecase.GetPeriodsUseCase
import com.youssefsolh.personalwallet.presentation.photos.AfterClosing
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.FixedTime
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

/**
 * Taking everything out of the app as the user does it, down to the tables in the saved file. Only
 * the other apps are played: the file picker and the share sheet.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h900dp-xhdpi")
class ExportScreenTest {

    @get:Rule(order = 0)
    val time = FixedTime(locale = Locale.US)

    @get:Rule(order = 1)
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val app = ExportExample(context, time)

    @Before
    fun setUp() {
        // It remembers the app's folders, and they are others in every test
        val info = ProviderInfo().apply { authority = "${context.packageName}.fileprovider"; grantUriPermissions = true }
        Robolectric.buildContentProvider(FileProvider::class.java).create(info)
        AppLock.markUnlocked()
        runBlocking { app.fill() }
    }

    @After
    fun tearDown() {
        app.close()
        File(context.cacheDir, "exports").deleteRecursively()
        leaveAndComeBack()
        leaveAndComeBack()
    }

    private var isClosed by mutableStateOf(false)

    private fun show(exporter: TablesExporter = app.exporter(TranslatedExportWords(context))) {
        val afterClosing = AfterClosing(CoroutineScope(Dispatchers.Main.immediate)) {}
        val viewModel = ExportViewModel(
            exporter, app.folder, app.wallets, app.attachments, GetPeriodsUseCase(FakePeriodSettings()), afterClosing, SavedStateHandle()
        )
        rule.setContent { if (!isClosed) ExportScreen(onNavigateBack = { isClosed = true }, viewModel = viewModel) }
        // The wallets have been read
        waitFor(button(R.string.export_wallets_some))
    }

    private fun text(@StringRes id: Int) = hasText(context.getString(id))
    private fun button(@StringRes id: Int): SemanticsMatcher = (text(id) or hasContentDescription(context.getString(id))) and hasClickAction()

    private fun waitFor(what: SemanticsMatcher) =
        rule.waitUntil(WAIT_MILLIS) { rule.onAllNodes(what).fetchSemanticsNodes().size == 1 }

    private fun tap(what: SemanticsMatcher, isOnPage: Boolean = false) {
        waitFor(what)
        if (isOnPage) rule.onNode(what).performScrollTo()
        rule.onNode(what).performClick()
        rule.waitForIdle()
    }

    private fun leaveAndComeBack() {
        AppLock.onAppHidden()
        AppLock.onAppShown()
    }

    @Test
    fun `everything is put into a file, saved and sent`() {
        show()
        tap(button(R.string.export_create))
        waitFor(text(R.string.export_ready_title))

        // The user picks a place in another app, and need not unlock this one afterwards
        tap(button(R.string.action_save))
        val request = shadowOf(rule.activity).nextStartedActivityForResult.intent
        assertThat(request.action).isEqualTo(Intent.ACTION_CREATE_DOCUMENT)
        assertThat(request.type).isEqualTo("application/zip")
        assertThat(request.getStringExtra(Intent.EXTRA_TITLE)).matches("personal-wallet-export-\\d{4}-\\d{2}-\\d{2}\\.zip")
        leaveAndComeBack()
        assertThat(AppLock.unlocked.value).isTrue()
        val place = SavingPlace.prepare(context)
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(request, Activity.RESULT_OK, Intent().setData(place)) }
        waitFor(text(R.string.export_saved))
        val saved = Spreadsheet.unpack(SavingPlace.bytes)
        assertThat(saved).hasSize(10)
        assertThat(saved.getValue("Transactions.csv").toString(Charsets.UTF_8)).contains("Until Friday")

        tap(button(R.string.export_share))
        val sheet = shadowOf(context).nextStartedActivity
        assertThat(sheet.action).isEqualTo(Intent.ACTION_CHOOSER)
        val send = IntentCompat.getParcelableExtra(sheet, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertThat(send.type).isEqualTo("application/zip")
        assertThat(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotEqualTo(0)
        val address = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertThat(context.contentResolver.openInputStream(address)!!.use { it.readBytes() }).isEqualTo(SavingPlace.bytes)

        tap(button(R.string.action_done))
        assertThat(isClosed).isTrue()
    }

    @Test
    fun `only one wallet, and changing one's mind about dates`() {
        show()
        tap(button(R.string.export_period_own), isOnPage = true)
        waitFor(isDialog())
        tap(button(R.string.action_cancel))
        rule.onNode(button(R.string.period_all)).assertIsSelected()

        tap(button(R.string.export_wallets_some), isOnPage = true)
        // Without a wallet there would be nothing in the file
        rule.onNode(button(R.string.action_ok)).assertIsNotEnabled()
        tap(hasText("Points") and hasClickAction() and hasAnyAncestor(isDialog()))
        tap(button(R.string.action_ok))
        waitFor(text(R.string.export_wallets_note))

        tap(button(R.string.export_create))
        waitFor(text(R.string.export_ready_title))
        val file = File(context.cacheDir, "exports").walk().single { it.isFile }
        val transactions = Spreadsheet.unpack(file.readBytes()).getValue("Transactions.csv").toString(Charsets.UTF_8)
        // The names of the columns, one that went out and one that came in
        assertThat(transactions.trim().lines()).hasSize(3)
        assertThat(transactions).contains("Old books")
    }

    @Test
    fun `Back stops the writing, and only then closes the page`() {
        val exporter: TablesExporter = mockk { coEvery { export(any(), any()) } coAnswers { awaitCancellation() } }
        show(exporter)
        tap(button(R.string.export_create))
        waitFor(text(R.string.export_working))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        waitFor(button(R.string.export_create))
        assertThat(isClosed).isFalse()

        tap(button(R.string.export_create))
        waitFor(text(R.string.export_working))
        tap(button(R.string.action_cancel))
        waitFor(button(R.string.export_create))
        tap(button(R.string.action_back))
        assertThat(isClosed).isTrue()
    }

    private companion object {
        const val WAIT_MILLIS = 20_000L
    }
}
