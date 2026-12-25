package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.help.CrashReportContent
import com.youssefsolh.personalwallet.presentation.help.CrashReportUiState
import com.youssefsolh.personalwallet.presentation.help.HelpContent
import com.youssefsolh.personalwallet.presentation.help.HelpTopic
import com.youssefsolh.personalwallet.presentation.help.LicenseContent
import com.youssefsolh.personalwallet.presentation.help.OpenSource
import com.youssefsolh.personalwallet.presentation.help.OpenSourceContent
import com.youssefsolh.personalwallet.presentation.help.ReportAndContactButtons
import com.youssefsolh.personalwallet.presentation.help.WhatsNewContent
import com.youssefsolh.personalwallet.presentation.ui.screen.StartupFailedContent
import org.junit.Test
import org.robolectric.annotation.Config

class HelpPicturesTest : ScreenPictures() {

    /** Every way to get help is offered, though a build without addresses leaves two of them out. */
    @Composable
    private fun Help() = HelpContent(
        open = setOf(HelpTopic.LOCK),
        onToggle = {},
        onNavigateBack = {},
        more = {
            ReportAndContactButtons(
                modifier = Modifier.padding(16.dp),
                title = stringResource(R.string.help_more_title),
                onOpenReport = {},
                onContact = {},
                onOpenWebsite = {}
            )
        }
    )

    @Test
    @Config(qualifiers = "+h1000dp")
    fun help() = capture("help") { Help() }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun helpInArabic() = captureArabic("help") { Help() }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun helpWithLargeText() = captureLargeText("help") { Help() }

    /** The page that stands in for the app when it can't open its data. */
    @Test
    fun startupFailedWithReport() = capture("startup_failed_report") {
        StartupFailedContent(
            onRetry = {},
            onStartEmpty = {},
            waysToGetHelp = {
                ReportAndContactButtons(title = null, onOpenReport = {}, onContact = {}, onOpenWebsite = null)
            }
        )
    }

    @Test
    fun whatsNew() = capture("whats_new") { WhatsNewContent(onNavigateBack = {}) }

    @Test
    fun whatsNewInArabic() = captureArabic("whats_new") { WhatsNewContent(onNavigateBack = {}) }

    @Composable
    private fun OpenSourceList() = OpenSourceContent(
        openSource = OPEN_SOURCE,
        onNavigateBack = {},
        onOpenAppLicense = {},
        onOpenSoftware = {},
        onOpenSourceCode = {}
    )

    @Test
    fun openSource() = capture("open_source") { OpenSourceList() }

    @Test
    fun openSourceInArabic() = captureArabic("open_source") { OpenSourceList() }

    @Test
    fun openSourceWithLargeText() = captureLargeText("open_source") { OpenSourceList() }

    @Test
    fun license() = capture("license") {
        LicenseContent(openSource = OPEN_SOURCE, softwareId = OPEN_SOURCE.software[1].id, onNavigateBack = {})
    }

    @Test
    fun licenseInArabic() = captureArabic("license") {
        LicenseContent(openSource = OPEN_SOURCE, softwareId = OPEN_SOURCE.software[1].id, onNavigateBack = {})
    }

    @Composable
    private fun CrashReport(comesFirst: Boolean, hasAddress: Boolean = true) = CrashReportContent(
        state = CrashReportUiState(isLoading = false, report = REPORT),
        comesFirst = comesFirst,
        hasAddress = hasAddress,
        onSend = {},
        onDelete = {},
        onClose = {}
    )

    @Test
    fun crashReport() = capture("crash_report") { CrashReport(comesFirst = false) }

    @Test
    fun crashReportInArabic() = captureArabic("crash_report") { CrashReport(comesFirst = false) }

    @Test
    fun crashReportWithLargeText() = captureLargeText("crash_report") { CrashReport(comesFirst = false) }

    /** Without an address, so the report can only be shared. */
    @Test
    fun crashReportInsteadOfTheApp() = capture("crash_report_first") { CrashReport(comesFirst = true, hasAddress = false) }

    @Test
    fun crashReportInsteadOfTheAppWithLargeText() = captureLargeText("crash_report_first") { CrashReport(comesFirst = true) }

    private companion object {
        val REPORT = """
            Time: 2026-12-24 11:05, 2026-12-24 11:03 UTC
            App: 0.3.0 (12)
            Android: 14 (API 34)
            Phone: Example One
            What: crash

            java.lang.IllegalStateException
              at com.example.wallets.ui.HomeKt.Home(SourceFile:118)
              at androidx.compose.runtime.internal.ComposableLambdaImpl.invoke(SourceFile:52)
              at android.os.Handler.dispatchMessage(Handler.java:106)
              at android.os.Looper.loop(Looper.java:294)
              at android.app.ActivityThread.main(ActivityThread.java:8177)
            Caused by: java.lang.NumberFormatException
              at java.math.BigDecimal.<init>(BigDecimal.java:597)
              at com.example.wallets.data.WalletMapper.toWallet(SourceFile:41)
              ... 3 more
        """.trimIndent()

        val OPEN_SOURCE = OpenSource(
            software = listOf(
                software("Compose UI", "1.7.2", "androidx.compose.ui:ui-android", "Apache License 2.0", 1),
                OpenSource.Software(
                    name = "Example Codec",
                    version = "1.17.0",
                    source = "org.example:codec",
                    licenses = listOf("Apache License 2.0"),
                    parts = listOf(OpenSource.Part("Apache License 2.0", 1), OpenSource.Part("NOTICE", 2))
                ),
                software("Kotlin Stdlib", "2.0.20", "org.jetbrains.kotlin:kotlin-stdlib", "Apache License 2.0", 1),
                software("SQLCipher for Android", "4.6.1", "net.zetetic:sqlcipher-android", "SQLCipher license (BSD style)", 1),
                software("SQLite", null, "SQLCipher for Android", "Public domain", 1)
            ),
            appLicense = 0,
            texts = listOf(
                "GNU GENERAL PUBLIC LICENSE\nVersion 3, 29 June 2007",
                "Apache License\nVersion 2.0, January 2004\nhttp://www.apache.org/licenses/\n\n" +
                    "TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION\n\n1. Definitions.\n\n" +
                    "\"License\" shall mean the terms and conditions for use, reproduction, and distribution as " +
                    "defined by Sections 1 through 9 of this document.",
                "Example Codec\nCopyright 2002-2024 The Example Foundation"
            )
        )

        private fun software(name: String, version: String?, source: String, license: String, text: Int) =
            OpenSource.Software(name, version, source, listOf(license), listOf(OpenSource.Part(license, text)))
    }
}
