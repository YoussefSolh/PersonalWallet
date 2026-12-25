package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountAvatar
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountIcon
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryAvatar
import com.youssefsolh.personalwallet.presentation.ui.icons.CategoryIcon
import com.youssefsolh.personalwallet.presentation.ui.icons.IconPage
import com.youssefsolh.personalwallet.presentation.ui.icons.IconInShape
import com.youssefsolh.personalwallet.ui.theme.LocalDrawnIcons
import com.youssefsolh.personalwallet.ui.theme.Tone
import org.junit.Test
import org.robolectric.annotation.Config

/** Whether the icons are one family, can be told apart where they are small, and stand out from their grounds. */
class IconPicturesTest : ScreenPictures() {

    /** Every icon with its name, in every tone in turn. */
    @Test
    @Config(qualifiers = "+w840dp-h1100dp")
    fun all() = capture("icons_all") { All() }

    @Test
    @Config(qualifiers = "+w840dp-h1100dp")
    fun allInArabic() = captureArabic("icons_all") { All() }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun categories() = capture("icons_categories") { Categories() }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun categoriesInArabic() = captureArabic("icons_categories") { Categories() }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun categoriesAsEmoji() = capture("icons_categories_emoji") {
        CompositionLocalProvider(LocalDrawnIcons provides false) { Categories() }
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun page() = capture("icons_page") { Page("☕") }

    @Test
    fun pageInArabic() = captureArabic("icons_page") { Page("☕") }

    @Test
    fun pageWithLargeText() = captureLargeText("icons_page") { Page("🎁") }

    @Test
    @Config(qualifiers = "+w800dp-h360dp-land")
    fun pageInALowWindow() = draw("icons_page_low", ThemeMode.LIGHT) { Page("🎁") }

    @Composable
    private fun Page(selected: String) = IconPage(selected = selected, onChosen = {}, onClose = {})

    @Composable
    private fun All() = Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryIcon.entries.forEachIndexed { index, icon ->
                Named(stringResource(icon.nameRes)) {
                    IconInShape(icon.image, Tone.entries[index % Tone.entries.size].colors, size = 36.dp)
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccountIcon.entries.forEach { icon -> Named(icon.name) { AccountAvatar(icon) } }
        }
    }

    @Composable
    private fun Named(name: String, picture: @Composable () -> Unit) = Column(
        modifier = Modifier.width(72.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        picture()
        Text(name, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    /** The categories the app comes with, as they stand on a card in a list. */
    @Composable
    private fun Categories() = Card(modifier = Modifier.padding(16.dp).fillMaxWidth()) {
        DefaultCategories.getDefaultCategories().chunked(2).forEach { pair ->
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                pair.forEach { category ->
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CategoryAvatar(icon = category.icon, colorHex = category.color, size = 36.dp)
                        Text(category.displayName(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
