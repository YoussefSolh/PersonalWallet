package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.presentation.start.FirstStartContent
import org.junit.Test

/** What an app without data shows. */
class StartPicturesTest : ScreenPictures() {

    @Test
    fun firstStart() = capture("first_start") { FirstStart() }

    @Test
    fun firstStartArabic() = captureArabic("first_start") { FirstStart() }

    @Test
    fun firstStartLargeText() = captureLargeText("first_start") { FirstStart() }

    @Composable
    private fun FirstStart() = FirstStartContent(
        currency = CatalogCurrency("EUR", "Euro", "€", 2),
        isStarting = false,
        error = null,
        onChangeCurrency = {},
        onStart = {},
        onHaveBackup = {}
    )
}
