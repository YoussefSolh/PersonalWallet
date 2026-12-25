package com.youssefsolh.personalwallet.screenshot

import android.provider.Settings
import com.youssefsolh.personalwallet.BuildConfig
import com.youssefsolh.personalwallet.domain.exporting.ExportPeriod
import com.youssefsolh.personalwallet.domain.exporting.range
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import com.youssefsolh.personalwallet.presentation.exporting.ExportActions
import com.youssefsolh.personalwallet.presentation.exporting.ExportContent
import com.youssefsolh.personalwallet.presentation.exporting.ExportStep
import com.youssefsolh.personalwallet.presentation.exporting.ExportUiState
import com.youssefsolh.personalwallet.presentation.exporting.ReadyFile
import com.youssefsolh.personalwallet.presentation.exporting.WalletsDialog
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.TimeZone

/** Every step of taking everything out of the app. A long page is drawn on a tall screen. */
class ExportPicturesTest : ScreenPictures() {

    /** Like the setting that removes animations. The circle that turns while the file is saved would never come to rest. */
    @Before
    fun removeAnimations() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    /** 24 December 2026, 17:00 UTC. */
    private val now = 1_798_131_600_000L
    private val utc = TimeZone.getTimeZone("UTC")

    private fun wallet(id: String, name: String, currency: String, kind: WalletKind = WalletKind.NORMAL) =
        Wallet(id = id, name = name, balance = BigDecimal.TEN, currency = currency, kind = kind)

    private val wallets = listOf(
        wallet("bank", "Everyday account", "EUR"), wallet("cash", "Cash", "EUR"), wallet("trip", "Trip to Osaka", "JPY"),
        wallet("holiday", "🏖️ Holiday", "EUR", WalletKind.SAVINGS), wallet("bike", "🚲 Bicycle", "EUR", WalletKind.FINISHED_GOAL)
    )

    private fun choosing(monthStartDay: Int = 1) = ExportUiState(
        ranges = ExportPeriod.entries.mapNotNull { period -> period.range(Periods(monthStartDay, utc), now)?.let { period to it } }.toMap(),
        wallets = wallets,
        hasPhotos = true
    )

    /** From 2 March to 18 April 2026. */
    private val someDays = ReportBuckets.Range(1_772_409_600_000L, 1_776_556_799_999L)

    private val narrowed = choosing(monthStartDay = 25).let {
        it.copy(
            period = ExportPeriod.OWN_DATES, ranges = it.ranges + (ExportPeriod.OWN_DATES to someDays),
            chosenWalletIds = setOf("bank", "trip", "holiday"), withPhotos = true
        )
    }

    private val file = ReadyFile("${BuildConfig.PLAIN_NAME}-export-2026-12-24.zip", size = 348_160, transactionCount = 2_418)
    private val ready = ExportUiState(step = ExportStep.READY, file = file)

    private fun show(name: String, state: ExportUiState) = capture(name) { ExportContent(state, ExportActions()) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun choice() = show("export_choice", choosing())

    @Test
    fun `an app with one wallet and no photos asks for the time only`() =
        show("export_choice_simple", choosing().copy(wallets = wallets.take(1), hasPhotos = false))

    @Test
    @Config(qualifiers = "+h1250dp")
    fun `choice of some dates and wallets`() = show("export_choice_narrowed", narrowed)

    @Test
    @Config(qualifiers = "+w800dp-h360dp-land")
    fun `on a phone held sideways`() = show("export_choice_landscape", choosing())

    @Test
    @Config(qualifiers = "+w800dp-h360dp-land")
    fun `ready on a phone held sideways`() = show("export_ready_landscape", ready)

    @Test
    @Config(qualifiers = "+h1250dp")
    fun `choice in Arabic`() = captureArabic("export_choice") { ExportContent(narrowed, ExportActions()) }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun `choice with large text`() = captureLargeText("export_choice") { ExportContent(narrowed, ExportActions()) }

    @Test
    fun `choosing wallets`() = capture("export_wallets") {
        WalletsDialog(wallets, chosen = setOf("bank", "holiday"), onChosen = {}, onDismiss = {})
    }

    @Test
    fun `choosing wallets in Arabic`() = captureArabic("export_wallets") {
        WalletsDialog(wallets, chosen = setOf("bank", "holiday"), onChosen = {}, onDismiss = {})
    }

    @Test
    fun writing() = show("export_writing", ExportUiState(step = ExportStep.WRITING, progress = 0.42f))

    @Test
    fun ready() = show("export_ready", ready)

    @Test
    fun `ready, but not with all photos, and being saved`() =
        show("export_ready_missing", ready.copy(file = file.copy(missingPhotoCount = 3, size = 48_160_000), isSaving = true))

    @Test
    fun `ready in Arabic`() = captureArabic("export_ready") { ExportContent(ready, ExportActions()) }

    @Test
    fun `ready with large text`() = captureLargeText("export_ready") { ExportContent(ready, ExportActions()) }
}
