package com.youssefsolh.personalwallet.presentation.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.InterestTerms
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.INTEREST_RATES
import com.youssefsolh.personalwallet.domain.util.InterestCalendar
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.ChoiceChip
import com.youssefsolh.personalwallet.presentation.ui.common.FieldLabel
import com.youssefsolh.personalwallet.presentation.ui.common.NumberField
import com.youssefsolh.personalwallet.presentation.ui.common.SwitchRow
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.below
import com.youssefsolh.personalwallet.presentation.ui.common.formatList
import com.youssefsolh.personalwallet.presentation.ui.common.rememberLabelRoom
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.ui.window.FieldMenu
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.GregorianCalendar
import java.util.Locale

/** What the form of a wallet asks about an account, as plain texts. */
data class AccountForm(
    val type: AccountType? = null,
    val rate: String = "",
    val every: InterestPeriod = InterestPeriod.MONTH,
    val day: String = InterestCalendar.LAST_DAY.toString(),
    val month: Int = InterestCalendar.LAST_MONTH,
    val isEveryday: Boolean = true,
    val lowBalance: String = "",
    val rateError: UiText? = null,
    val dayError: UiText? = null,
    val lowBalanceError: UiText? = null
) {
    val hasErrors: Boolean get() = listOfNotNull(rateError, dayError, lowBalanceError).isNotEmpty()

    /** Interest is only asked about where there is some, and the rest of it only once there is a rate. */
    val asksForRate: Boolean get() = type == AccountType.SAVINGS_ACCOUNT
    val asksForDays: Boolean get() = asksForRate && rate.isNotBlank()

    /** Where it says something. A wallet from before keeps its switch when that is off. */
    val asksForEveryday: Boolean get() = type == AccountType.BANK || type == AccountType.SAVINGS_ACCOUNT || !isEveryday

    /** Not for cash, which everybody sees, nor for a wallet that nobody has called anything yet: its form is as it always was. */
    val asksForLowBalance: Boolean get() = type != null && type != AccountType.CASH || lowBalance.isNotEmpty()

    /** Money put aside is not for every day, unless the user says so. */
    fun of(type: AccountType?): AccountForm =
        if (type == this.type) this else copy(type = type, isEveryday = type != AccountType.SAVINGS_ACCOUNT)

    /** For FormMemory. */
    fun toFields(): Map<String, String?> = mapOf(
        "type" to type?.name, "interest" to rate, "every" to every.name, "day" to day, "month" to month.toString(),
        "everyday" to isEveryday.toString(), "low" to lowBalance
    )

    fun checked(decimals: Int, storedLowBalance: BigDecimal? = null): AccountForm = copy(
        rateError = uiText(R.string.error_interest_rate).takeIf { asksForDays && ratePerYear() == null },
        dayError = uiText(R.string.error_card_day).takeIf { asksForDays && dayOfMonth() == null },
        lowBalanceError = if (lowBalance.isBlank()) null else (readAmount(lowBalance, decimals, storedLowBalance) as? MoneyParser.Result.Error)?.toUiText(decimals)
    )

    private fun ratePerYear(): BigDecimal? = (MoneyParser.parseRate(rate) as? MoneyParser.Result.Ok)?.value?.takeIf { it in INTEREST_RATES }
    private fun dayOfMonth(): Int? = day.trim().toIntOrNull()?.takeIf { it in CardTerms.DAYS }

    /** What a form without errors says. */
    fun toTerms(decimals: Int, storedLowBalance: BigDecimal? = null) = AccountTerms(
        type = type,
        interest = ratePerYear()?.takeIf { asksForDays }?.let {
            InterestTerms(it, every, dayOfMonth() ?: InterestCalendar.LAST_DAY, month)
        },
        isEveryday = isEveryday,
        lowBalance = lowBalance.takeIf { it.isNotBlank() }?.let { (readAmount(it, decimals, storedLowBalance) as? MoneyParser.Result.Ok)?.value }
    )

    companion object {
        fun of(wallet: Wallet) = AccountForm(
            type = wallet.accountType,
            rate = wallet.interestRate?.stripTrailingZeros()?.toPlainString().orEmpty(),
            every = wallet.interestEvery ?: InterestPeriod.MONTH,
            day = (wallet.interestDay ?: InterestCalendar.LAST_DAY).toString(),
            month = wallet.interestMonth ?: InterestCalendar.LAST_MONTH,
            isEveryday = wallet.isEveryday,
            lowBalance = wallet.lowBalance?.let { MoneyFormatter.plain(it, wallet.unit.decimals) }.orEmpty()
        )

        fun restored(kept: Map<String, String?>) = AccountForm(
            type = kept["type"]?.let { AccountType.valueOf(it) },
            rate = kept["interest"].orEmpty(),
            every = kept["every"]?.let { InterestPeriod.valueOf(it) } ?: InterestPeriod.MONTH,
            day = kept["day"].orEmpty(),
            month = kept["month"]?.toIntOrNull() ?: InterestCalendar.LAST_MONTH,
            isEveryday = kept["everyday"]?.toBoolean() ?: true,
            lowBalance = kept["low"].orEmpty()
        )
    }
}

/** What belongs to the kind of account it is, and nothing else. */
@Composable
fun AccountFields(form: AccountForm, unit: MoneyUnit?, onChanged: (AccountForm) -> Unit) {
    if (form.asksForRate) InterestFields(form, onChanged)
    if (form.asksForLowBalance) {
        AmountField(
            value = form.lowBalance,
            onValueChange = { onChanged(form.copy(lowBalance = MoneyParser.shorten(it), lowBalanceError = null)) },
            label = stringResource(R.string.low_balance_label),
            unit = unit,
            error = form.lowBalanceError,
            hint = stringResource(R.string.low_balance_hint)
        )
    }
}

/** Below the other switch of the form, because it is about where the money counts. */
@Composable
fun EverydaySwitch(form: AccountForm, onChanged: (AccountForm) -> Unit) {
    if (!form.asksForEveryday) return
    SwitchRow(
        title = stringResource(R.string.everyday_title),
        subtitle = stringResource(R.string.everyday_message, stringResource(R.string.left_title)),
        checked = form.isEveryday,
        onCheckedChange = { onChanged(form.copy(isEveryday = it)) }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InterestFields(form: AccountForm, onChanged: (AccountForm) -> Unit) {
    NumberField(
        value = form.rate,
        onValueChange = { onChanged(form.copy(rate = MoneyParser.shorten(it), rateError = null)) },
        label = stringResource(R.string.interest_rate_label),
        symbol = "%",
        error = form.rateError,
        hint = stringResource(R.string.interest_rate_hint)
    )
    if (!form.asksForDays) return
    Column {
        Text(stringResource(R.string.interest_every_label), style = MaterialTheme.typography.titleSmall)
        FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InterestPeriod.entries.forEach { period ->
                ChoiceChip(selected = form.every == period, onClick = { onChanged(form.copy(every = period)) }, label = stringResource(period.label))
            }
        }
    }
    if (form.every != InterestPeriod.MONTH) MonthDropdown(form.every, form.month) { onChanged(form.copy(month = it)) }
    NumberField(
        value = form.day,
        onValueChange = { onChanged(form.copy(day = MoneyParser.shorten(it), dayError = null)) },
        label = stringResource(R.string.interest_day_label),
        decimals = 0,
        error = form.dayError,
        hint = stringResource(R.string.interest_day_hint)
    )
}

private val InterestPeriod.label: Int
    get() = when (this) {
        InterestPeriod.MONTH -> R.string.interest_every_month
        InterestPeriod.QUARTER -> R.string.interest_every_quarter
        InterestPeriod.YEAR -> R.string.interest_every_year
    }

/** One of twelve months, or one of three rows of four months. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthDropdown(every: InterestPeriod, month: Int, onChosen: (Int) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // As they are called by themselves. Some languages, such as Russian, have another form for them in a date
    val names = remember(LocalConfiguration.current) {
        val name = SimpleDateFormat("LLLL", Locale.getDefault(Locale.Category.FORMAT))
        List(12) { name.format(GregorianCalendar(2026, it, 1).time) }
    }
    @Composable
    fun textOf(month: Int): String = if (every == InterestPeriod.YEAR) names[month - 1] else formatList((month..12 step every.months).map { names[it - 1] })
    val options = (1..every.months).toList()
    val selected = options.first { (it - month) % every.months == 0 }
    val room = rememberLabelRoom()
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = Modifier.below(room)) {
        OutlinedTextField(
            value = textOf(selected),
            onValueChange = {},
            readOnly = true,
            label = { FieldLabel(stringResource(if (every == InterestPeriod.YEAR) R.string.interest_month_label else R.string.interest_months_label), room = room) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        FieldMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(textOf(option)) },
                    onClick = {
                        expanded = false
                        onChosen(option)
                    }
                )
            }
        }
    }
}
