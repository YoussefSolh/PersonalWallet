package com.youssefsolh.personalwallet.presentation.entry

import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.sharing.BillProblem
import com.youssefsolh.personalwallet.domain.sharing.DividedBill
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.sharing.FriendShares
import com.youssefsolh.personalwallet.domain.sharing.MAX_FRIENDS
import com.youssefsolh.personalwallet.domain.sharing.MAX_SHARES
import com.youssefsolh.personalwallet.domain.sharing.debtChanges
import com.youssefsolh.personalwallet.domain.sharing.divideByAmounts
import com.youssefsolh.personalwallet.domain.sharing.divideByShares
import com.youssefsolh.personalwallet.domain.sharing.myPartOf
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.cutTo
import com.youssefsolh.personalwallet.domain.util.personKey
import com.youssefsolh.personalwallet.domain.util.tidyName
import com.youssefsolh.personalwallet.presentation.cards.offersInstalments
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatOpenly
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.readAmount
import com.youssefsolh.personalwallet.presentation.viewmodel.withLastWallet
import java.math.BigDecimal
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

/*
 * An expense that is shared with friends, on the form of a transaction. The amount at the top of the form is what was paid
 * for everybody. What is saved as the expense is only the user's part of it.
 */

enum class SharingWay { EQUALLY, BY_SHARES, BY_AMOUNTS }

/** A friend as they stand on the form. */
@Serializable
data class FriendInput(
    val name: String,
    val shares: Int = 1,
    /** What they owe, as plain text, see [MoneyParser.parsePlain]. Only used when the bill is divided by amounts. */
    val amount: String = "",
    @Transient val amountError: UiText? = null
)

@Serializable
data class SharingInput(
    val isPaidByOther: Boolean = false,

    // The user has paid
    val way: SharingWay = SharingWay.EQUALLY,
    val myShares: Int = 1,
    val friends: List<FriendInput> = emptyList(),
    /** The name that is being typed. It counts when the form is saved, also if nobody has tapped "Add". */
    val newName: String = "",

    // Somebody else has paid
    val payer: String = "",
    /** Everybody, the user included. */
    val people: Int = 2,
    /** As typed. Null while everybody has the same. */
    val myPart: String? = null,
    /** Null for the currency of the wallet that is chosen on the form. */
    val currencyCode: String? = null
)

/** What the user can do about sharing. A friend is told by their place. */
class SharingActions(
    val onShare: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onPaidByOther: (Boolean) -> Unit = {},
    val onNameTyped: (String) -> Unit = {},
    /** Adds this friend, or the one whose name was typed. */
    val onAdd: (name: String?) -> Unit = {},
    val onRemove: (place: Int) -> Unit = {},
    val onWay: (SharingWay) -> Unit = {},
    /** Null for the shares of the user. */
    val onShares: (place: Int?, shares: Int) -> Unit = { _, _ -> },
    val onAmountChanged: (place: Int, String) -> Unit = { _, _ -> },
    val onPayerChanged: (String) -> Unit = {},
    val onPeople: (Int) -> Unit = {},
    val onMyPartChanged: (String) -> Unit = {},
    val onCurrency: (Currency) -> Unit = {}
) {
    /** Each of them changes the state of the form with [update]. */
    constructor(update: ((AddTransactionUiState) -> AddTransactionUiState) -> Unit) : this(
        onShare = { update { if (it.offersSharing) it.sharedAs(SharingInput()) else it } },
        onStop = { update { it.sharedAs(null) } },
        onPaidByOther = { other -> update { state -> state.changed { it.copy(isPaidByOther = other) } } },
        onNameTyped = { text -> update { state -> state.changed { it.copy(newName = text.cutTo(Limits.NAME_LENGTH)) } } },
        onAdd = { name -> update { state -> state.changed { it.withFriend(name ?: it.newName) } } },
        onRemove = { place -> update { state -> state.changed { it.copy(friends = it.friends.filterIndexed { index, _ -> index != place }) } } },
        onWay = { way -> update { it.dividedBy(way) } },
        onShares = { place, shares ->
            val sound = shares.coerceIn(1, MAX_SHARES)
            update { state -> state.changed { if (place == null) it.copy(myShares = sound) else it.withFriendAt(place) { friend -> friend.copy(shares = sound) } } }
        },
        onAmountChanged = { place, text ->
            update { state -> state.changed { it.withFriendAt(place) { friend -> friend.copy(amount = MoneyParser.shorten(text), amountError = null) } } }
        },
        onPayerChanged = { name -> update { state -> state.changed { it.copy(payer = name.cutTo(Limits.NAME_LENGTH)) } } },
        onPeople = { people -> update { state -> state.changed { it.copy(people = people.coerceIn(2, MAX_FRIENDS + 1), myPart = null) } } },
        onMyPartChanged = { text -> update { state -> state.changed { it.copy(myPart = MoneyParser.shorten(text)) } } },
        onCurrency = { currency -> update { state -> state.changed { it.copy(currencyCode = currency.code) } } }
    )
}

/** An expense that can be shared: not a fee, not what the app has booked itself, and not what is paid in instalments. */
private val AddTransactionUiState.canBeShared: Boolean
    get() = type == TransactionType.EXPENSE && categoryId !in SystemCategories.ids && stored?.isTransferFee != true &&
        (instalments == null || !offersInstalments)

val AddTransactionUiState.offersSharing: Boolean get() = canBeShared && sharing == null

/** What the user has said about it, while it counts. It is kept when the type changes, but only an expense is shared. */
val AddTransactionUiState.shared: SharingInput? get() = sharing?.takeIf { canBeShared }

val AddTransactionUiState.isPaidByOther: Boolean get() = shared?.isPaidByOther == true

// Which currency it is in. Only when somebody else has paid, no wallet can tell

private val AddTransactionUiState.currencyOfOther: Currency?
    get() = currencies.find { it.code == (sharing?.currencyCode ?: sourceWallet?.currency) }

/** How the amounts of the form are written. */
val AddTransactionUiState.unit: MoneyUnit? get() = (if (isPaidByOther) currencyOfOther?.unit else null) ?: sourceWallet?.unit

val AddTransactionUiState.currencyCode: String? get() = (if (isPaidByOther) currencyOfOther?.code else null) ?: sourceWallet?.currency

internal val AddTransactionUiState.decimals: Int get() = unit?.decimals ?: CurrencyDecimals.DEFAULT

// Changing it

private fun AddTransactionUiState.changed(change: (SharingInput) -> SharingInput): AddTransactionUiState =
    sharing?.let { sharedAs(change(it)) } ?: this

/** The user's part is another one now. If its categories made it up, they go on doing so. */
private fun AddTransactionUiState.sharedAs(sharing: SharingInput?): AddTransactionUiState =
    copy(sharing = sharing, sharingError = null).withPayingWallet().withPartsLike(this)

/** As long as somebody else has paid no wallet is needed. After that one has to be chosen again. */
internal fun AddTransactionUiState.withPayingWallet(): AddTransactionUiState =
    if (isPaidByOther || sourceWalletId != null || !areWalletsLoaded) this else withLastWallet()

private fun SharingInput.withFriend(name: String): SharingInput {
    val tidy = tidyName(name)
    val isNew = personKey(tidy).isNotEmpty() && friends.none { personKey(it.name) == personKey(tidy) }
    return copy(friends = if (isNew && friends.size < MAX_FRIENDS) friends + FriendInput(tidy) else friends, newName = "")
}

private fun SharingInput.withFriendAt(place: Int, change: (FriendInput) -> FriendInput): SharingInput =
    copy(friends = friends.mapIndexed { index, friend -> if (index == place) change(friend) else friend })

/** Begins with the amounts that everybody has at the moment, so that only the difference has to be typed. */
private fun AddTransactionUiState.dividedBy(way: SharingWay): AddTransactionUiState {
    val parts = if (way == SharingWay.BY_AMOUNTS) bill?.friends.orEmpty().associate { personKey(it.person) to it.amount } else emptyMap()
    return changed { sharing ->
        sharing.copy(
            way = way,
            friends = sharing.friends.map { friend ->
                parts[personKey(friend.name)]?.let { friend.copy(amount = MoneyFormatter.plain(it, decimals), amountError = null) } ?: friend
            }
        )
    }
}

// Working it out

/** What was paid for everybody. */
internal val AddTransactionUiState.total: BigDecimal? get() = (readAmount() as? MoneyParser.Result.Ok)?.value

private fun AddTransactionUiState.readFriend(friend: FriendInput): MoneyParser.Result {
    // What is stored stays what it is, also with more decimals than can be typed
    val stored = storedDebts.find { personKey(it.debt.person) == personKey(friend.name) && it.debt.currency == currencyCode }?.debt?.amount
    return readAmount(friend.amount, decimals, stored)
}

/** How the bill is divided that the user has paid. Null when somebody else has paid, or without a valid amount. */
val AddTransactionUiState.bill: DividedBill?
    get() {
        val sharing = shared?.takeUnless { it.isPaidByOther }?.let { it.withFriend(it.newName) } ?: return null
        val total = total ?: return null
        val friends = sharing.friends
        return when (sharing.way) {
            SharingWay.EQUALLY -> divideByShares(total, decimals, myShares = 1, friends = friends.map { FriendShares(it.name) })
            SharingWay.BY_SHARES -> divideByShares(total, decimals, sharing.myShares, friends.map { FriendShares(it.name, it.shares) })
            SharingWay.BY_AMOUNTS -> divideByAmounts(
                total, friends.map { FriendPart(it.name, (readFriend(it) as? MoneyParser.Result.Ok)?.value ?: BigDecimal.ZERO) }
            )
        }
    }

/** What this friend owes, once that is known. */
fun AddTransactionUiState.partOf(friend: FriendInput): BigDecimal? =
    bill?.friends?.find { personKey(it.person) == personKey(friend.name) }?.amount?.takeIf { it.signum() > 0 }

/** The text in the field for the user's own part when somebody else has paid: what was typed, or the same as everybody has. */
val AddTransactionUiState.myPartText: String
    get() {
        val sharing = shared ?: return ""
        return sharing.myPart ?: total?.let { myPartOf(it, decimals, sharing.people) }?.takeIf { it.signum() > 0 }
            ?.let { MoneyFormatter.plain(it, decimals) }.orEmpty()
    }

private fun AddTransactionUiState.readMyPart(): MoneyParser.Result =
    readAmount(myPartText, decimals, stored?.takeIf { it.fromWalletId == null && it.originalCurrency == currencyCode }?.amount)

/** What the user spends: the whole amount, or their part of a shared one. This is what the categories have to make up. */
val AddTransactionUiState.spent: BigDecimal?
    get() = when {
        shared == null -> total
        isPaidByOther -> (readMyPart() as? MoneyParser.Result.Ok)?.value
        else -> bill?.mine
    }

/** "Your part: $15.00". The amounts come of what is on the form, so there is nothing to hide. */
internal fun AddTransactionUiState.spentText(): UiText? =
    spent?.takeIf { (isPaidByOther || bill?.friends?.isNotEmpty() == true) && it.signum() > 0 }?.let { uiText(R.string.share_my_part, openly(it)) }

private fun AddTransactionUiState.openly(amount: BigDecimal) = UiText.Plain(formatOpenly(amount, unit ?: MoneyUnit(symbol = "")))

// Checking and saving it

/** Finds what keeps it from being saved. Without a valid amount there is nothing to say yet. */
internal fun AddTransactionUiState.checkSharing(): AddTransactionUiState {
    val sharing = shared ?: return copy(sharingError = null)
    if (sharing.isPaidByOther) return copy(sharingError = problemOfMyPart(sharing))
    val named = sharing.withFriend(sharing.newName)
    val friends = if (sharing.way != SharingWay.BY_AMOUNTS) named.friends else named.friends.map {
        it.copy(amountError = (readFriend(it) as? MoneyParser.Result.Error)?.toUiText(decimals))
    }
    val problem = if (friends.any { it.amountError != null }) null else bill?.let(::problemOf)
    return copy(sharing = named.copy(friends = friends), sharingError = problem ?: uiText(R.string.share_error_nobody).takeIf { friends.isEmpty() })
}

private fun AddTransactionUiState.problemOf(bill: DividedBill): UiText? = when (bill.problem) {
    BillProblem.NOBODY_ELSE, BillProblem.NAME_MISSING -> uiText(R.string.share_error_nobody)
    BillProblem.FRIEND_HAS_NOTHING -> uiText(R.string.share_error_too_small)
    BillProblem.MORE_THAN_TOTAL -> uiText(R.string.share_error_too_much)
    BillProblem.NOTHING_FOR_ME -> uiText(R.string.share_error_nothing_for_me)
    null -> problemOfPayments(DebtDirection.LENT, bill.friends)
}

private fun AddTransactionUiState.problemOfMyPart(sharing: SharingInput): UiText? {
    val total = total
    val part = readMyPart()
    return when {
        personKey(sharing.payer).isEmpty() -> uiText(R.string.share_error_payer)
        total == null -> null
        part is MoneyParser.Result.Error ->
            if (sharing.myPart == null) uiText(R.string.share_error_too_small) else part.toUiText(decimals)
        part is MoneyParser.Result.Ok && part.value > total -> uiText(R.string.share_error_too_much)
        part is MoneyParser.Result.Ok -> problemOfPayments(DebtDirection.BORROWED, listOf(FriendPart(sharing.payer, part.value)))
        else -> null
    }
}

/** Whoever has paid something back keeps at least that much of a part. */
private fun AddTransactionUiState.problemOfPayments(direction: DebtDirection, wanted: List<FriendPart>): UiText? {
    val (same, others) = storedDebts.partition { it.debt.direction == direction && it.debt.currency == currencyCode }
    if (others.any { it.payments.isNotEmpty() }) return uiText(R.string.error_shared_part_paid_back)
    return debtChanges(same, wanted).paidMore.firstOrNull()?.let { uiText(R.string.share_error_paid_back, it.person, openly(it.paid)) }
}

/** What goes with [spent] into the use case, once [checkSharing] has found nothing. */
internal fun AddTransactionUiState.readSharing(): Sharing? {
    val sharing = shared ?: return null
    return if (sharing.isPaidByOther) Sharing.PaidBy(tidyName(sharing.payer)) else bill?.let { Sharing.PaidByMe(it.friends) }
}

/** The form's side of a stored expense with these [debts]. Null when it is not shared. */
internal fun sharingInputOf(expense: Transaction, debts: List<PersonDebtWithPayments>, decimals: Int): SharingInput? {
    val total = expense.sharedTotal ?: return null
    val borrowed = debts.firstOrNull { it.debt.direction == DebtDirection.BORROWED }
    if (borrowed != null || expense.fromWalletId == null) {
        return SharingInput(
            isPaidByOther = true, payer = borrowed?.debt?.person.orEmpty(), myPart = MoneyFormatter.plain(expense.amount, decimals),
            currencyCode = expense.originalCurrency
        )
    }
    val parts = divideByAmounts(total, debts.map { FriendPart(it.debt.person, it.debt.amount) }).friends
    val equally = divideByShares(total, decimals, myShares = 1, friends = parts.map { FriendShares(it.person) }).friends
    val isEqual = parts.isNotEmpty() && parts.zip(equally).all { (part, equal) -> part.amount.compareTo(equal.amount) == 0 }
    return SharingInput(
        way = if (isEqual) SharingWay.EQUALLY else SharingWay.BY_AMOUNTS,
        friends = parts.map { FriendInput(it.person, amount = MoneyFormatter.plain(it.amount, decimals)) }
    )
}

// For when Android closes the app in the background

internal fun SharingInput.toText(): String = Json.encodeToString(this)

internal fun sharingFromText(text: String?): SharingInput? = try {
    text?.let { Json.decodeFromString<SharingInput>(it) }
} catch (_: SerializationException) {
    // Kept by another version of the app
    null
}
