package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.math.BigDecimal
import java.util.TimeZone

/** A wallet that can be named in a sentence, or a debit card. That has the account it pays from as its [accountId]. */
data class NamedWallet(val id: String, val name: String, val currencyCode: String, val accountId: String = id)

/** A category that can be named in a sentence, with the [name] it has on the screen. */
data class NamedCategory(val id: String, val name: String, val type: TransactionType)

/** A currency that is in use in the app. */
data class NamedCurrency(val code: String, val symbol: String, val decimals: Int = 2)

/** What the reader of a sentence has to know about the user, their app and their region. */
data class SentenceContext(
    /** The moment the sentence is read, and where: "yesterday" depends on both. */
    val now: Long,
    val zone: TimeZone = TimeZone.getDefault(),
    val wallets: List<NamedWallet> = emptyList(),
    val categories: List<NamedCategory> = emptyList(),
    val currencies: List<NamedCurrency> = emptyList(),
    /** The wallet the form takes when the sentence names none. Its currency says how many decimals an amount has. */
    val defaultWalletId: String? = null,
    /** How numbers are written where the user lives. */
    val decimalSeparator: Char = '.',
    val groupingSeparator: Char? = ',',
    /** Whether 5/12 is the 12th of May where the user lives. Null: as is usual in the language, and none in English. */
    val monthFirst: Boolean? = null,
    /** What the form is for as long as the sentence says nothing else. Null for an expense. */
    val type: TransactionType? = null
)

/** What a sentence was about when it was not about an income or an expense. */
enum class OtherKind { TRANSFER, DEBT }

/** What was understood of a sentence. Whatever was not, or not surely, is null. */
data class ReadSentence(
    val amount: BigDecimal? = null,
    /** The code of the currency, only when the sentence names one: "5 euros". */
    val currency: String? = null,
    /** Null when nothing in the sentence says so. Then it is an expense. */
    val type: TransactionType? = null,
    /** The calendar day, counted from 1 January 1970, as [com.youssefsolh.personalwallet.domain.util.LocalDays] counts. */
    val day: Long? = null,
    val walletId: String? = null,
    val categoryId: String? = null,
    /** What is left of the sentence, as it was written. */
    val description: String = "",
    /** Without the "#". */
    val tags: List<String> = emptyList(),
    /** Set for "sent 50 to savings" or "lent Omar 50", which the form for a sentence cannot fill in. */
    val otherKind: OtherKind? = null,
    /** The sentence speaks of a day to come: "tomorrow". Then [day] is null. */
    val isInFuture: Boolean = false,
    /** There is a word for pay, but it is not clear whether the user got it or paid it. Then [type] is null. */
    val isTypeUnsure: Boolean = false,
    /** The sentence names a currency, but not which of several: "3000 dinars". Then [currency] is null, and the [amount] may be in another one. */
    val isCurrencyUnclear: Boolean = false
)
