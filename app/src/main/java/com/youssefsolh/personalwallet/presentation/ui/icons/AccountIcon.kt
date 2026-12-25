package com.youssefsolh.personalwallet.presentation.ui.icons

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.ui.theme.TonalColors
import com.youssefsolh.personalwallet.ui.theme.Tone

/** The icon for each kind of account, card and goal. Its name always stands next to it. */
enum class AccountIcon(@param:DrawableRes val image: Int, val tone: Tone) {
    CASH(R.drawable.symbol_payments, Tone.GREEN),
    BANK(R.drawable.symbol_account_balance, Tone.BLUE),
    SAVINGS_ACCOUNT(R.drawable.symbol_savings, Tone.PINK),
    DEBIT_CARD(R.drawable.symbol_payment_card, Tone.TEAL),
    CREDIT_CARD(R.drawable.symbol_credit_card, Tone.PURPLE),
    PREPAID_CARD(R.drawable.symbol_add_card, Tone.ORANGE),
    E_WALLET(R.drawable.symbol_smartphone, Tone.YELLOW),
    GOAL(R.drawable.symbol_target, Tone.RED),
    OTHER(R.drawable.symbol_account_balance_wallet, Tone.GRAY)
}

/** An account's icon in its shape, for the start of a line. */
@Composable
fun AccountAvatar(icon: AccountIcon, modifier: Modifier = Modifier, size: Dp = 40.dp) =
    IconInShape(icon.image, icon.tone.colors, modifier, size)

/** For the small pictures at the start of a line. A share of the size, so that they look alike in every size. */
val PictureShape = RoundedCornerShape(percent = 33)

/** The one form all icons in a list have. It is decoration: the words next to it are what gets read out. */
@Composable
fun IconInShape(@DrawableRes image: Int, colors: TonalColors, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Surface(modifier = modifier.size(size), shape = PictureShape, color = colors.container, contentColor = colors.content) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(image), contentDescription = null, modifier = Modifier.size(size * ICON_SHARE))
        }
    }
}

/** 20 dp in a picture of 36 dp, the size of most lists. */
internal const val ICON_SHARE = 0.56f
