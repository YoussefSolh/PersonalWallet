package com.youssefsolh.personalwallet.presentation.ui.icons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.presentation.ui.common.parseColorOrNull
import com.youssefsolh.personalwallet.ui.theme.LocalDrawnIcons
import com.youssefsolh.personalwallet.ui.theme.TonalColors
import com.youssefsolh.personalwallet.ui.theme.Tone

/**
 * A category's or a goal's icon in its shape. [icon] is the emoji that is saved. A goal, and anything
 * else without a colour of its own, has the quiet one of the app.
 */
@Composable
fun CategoryAvatar(icon: String, colorHex: String?, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val colors = parseColorOrNull(colorHex)?.let { Tone.nearest(it).colors } ?: quietColors
    Surface(modifier = modifier.size(size), shape = PictureShape, color = colors.container, contentColor = colors.content) {
        Box(contentAlignment = Alignment.Center) { CategoryMark(icon, size * ICON_SHARE) }
    }
}

/** For what has no colour of its own. */
val quietColors: TonalColors
    @Composable
    @ReadOnlyComposable
    get() = TonalColors(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)

/** Only the icon, drawn or as the emoji itself. It is decoration; the name next to it is what gets read out. */
@Composable
fun CategoryMark(icon: String, size: Dp, modifier: Modifier = Modifier) {
    val drawn = if (LocalDrawnIcons.current) CategoryIcon.of(icon) else null
    if (drawn != null) {
        Icon(painterResource(drawn.image), contentDescription = null, modifier = modifier.size(size))
    } else {
        // Sized in dp, and with a style of its own because the height of a line grows with the font
        // setting too: either would push the emoji out of its box
        Text(
            text = icon,
            style = TextStyle(fontSize = with(LocalDensity.current) { (size * 0.9f).toSp() }),
            modifier = modifier.clearAndSetSemantics { }
        )
    }
}
