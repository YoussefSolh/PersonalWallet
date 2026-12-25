package com.youssefsolh.personalwallet.presentation.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountAvatar
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountIcon
import com.youssefsolh.personalwallet.presentation.ui.icons.PictureShape

/** What a page of the app is made of, seen from far away. */
enum class MiniPart { TOTAL, LINES, ADD, TABS, FIELD, SQUARES, BUTTON, BARS, CHART, SWITCH }

/** A page of the app in a few strokes. The part at [marked] is the one that the chapter is about. */
class MiniPage(vararg val parts: MiniPart, val marked: Int)

/**
 * The page drawn small, with the colours of the app. There are no words in it, so it needs no translation, and
 * a screen reader passes over it: the steps below say the same.
 */
@Composable
fun MiniPagePicture(page: MiniPage, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .width(168.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(2.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
            .padding(horizontal = 10.dp, vertical = 14.dp)
            .clearAndSetSemantics { },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        page.parts.forEachIndexed { index, part ->
            val mark = if (index == page.marked) Modifier.border(2.dp, colors.primary, RoundedCornerShape(10.dp)) else Modifier
            Box(modifier = mark.fillMaxWidth().padding(5.dp)) { Part(part) }
        }
    }
}

@Composable
private fun Part(part: MiniPart) {
    val colors = MaterialTheme.colorScheme
    when (part) {
        MiniPart.TOTAL -> Column(
            modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(colors.primaryContainer).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Stroke(40.dp, colors.onPrimaryContainer, 4.dp)
            Stroke(72.dp, colors.onPrimaryContainer, 9.dp)
        }

        MiniPart.LINES -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Line(AccountIcon.CASH)
            Line(AccountIcon.BANK)
            Line(AccountIcon.CREDIT_CARD)
        }

        MiniPart.ADD -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Row(
                modifier = Modifier.clip(MaterialTheme.shapes.small).background(colors.primaryContainer).padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(painterResource(R.drawable.symbol_add), contentDescription = null, Modifier.size(12.dp), colors.onPrimaryContainer)
                Stroke(22.dp, colors.onPrimaryContainer)
            }
        }

        MiniPart.TABS -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            listOf(R.drawable.symbol_home, R.drawable.symbol_receipt_long, R.drawable.symbol_pie_chart, R.drawable.symbol_edit_calendar)
                .forEach { Icon(painterResource(it), contentDescription = null, Modifier.size(14.dp), colors.onSurfaceVariant) }
        }

        MiniPart.FIELD -> Box(
            modifier = Modifier.fillMaxWidth().height(24.dp).border(1.dp, colors.outline, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) { Stroke(48.dp, colors.onSurfaceVariant) }

        MiniPart.SQUARES -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(2) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(AccountIcon.PREPAID_CARD, AccountIcon.GOAL, AccountIcon.DEBIT_CARD, AccountIcon.CASH).forEach { Box(Modifier.size(24.dp).clip(PictureShape).background(it.tone.colors.container)) }
                }
            }
        }

        MiniPart.BUTTON -> Box(
            modifier = Modifier.fillMaxWidth().height(22.dp).clip(CircleShape).background(colors.primary),
            contentAlignment = Alignment.Center
        ) { Stroke(40.dp, colors.onPrimary) }

        MiniPart.BARS -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(104.dp, 64.dp, 32.dp).forEach { width ->
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.surfaceContainerHighest)) {
                    Stroke(width, colors.primary, 6.dp)
                }
            }
        }

        MiniPart.CHART -> Row(
            modifier = Modifier.fillMaxWidth().height(44.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom
        ) {
            listOf(18.dp, 30.dp, 24.dp, 42.dp, 34.dp).forEach { height ->
                Box(Modifier.width(12.dp).height(height).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(colors.primary))
            }
        }

        MiniPart.SWITCH -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Stroke(56.dp, colors.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier.size(width = 26.dp, height = 14.dp).clip(CircleShape).background(colors.primary).padding(3.dp),
                contentAlignment = Alignment.CenterEnd
            ) { Box(Modifier.size(8.dp).background(colors.onPrimary, CircleShape)) }
        }
    }
}

@Composable
private fun Line(icon: AccountIcon) = Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
) {
    AccountAvatar(icon, size = 18.dp)
    Stroke(44.dp, MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.weight(1f))
    Stroke(24.dp, MaterialTheme.colorScheme.onSurface)
}

/** In place of words and amounts. */
@Composable
private fun Stroke(width: Dp, color: Color, height: Dp = 5.dp) =
    Box(Modifier.width(width).height(height).clip(CircleShape).background(color))
