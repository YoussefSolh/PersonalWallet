package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.sentence.NamedCategory
import com.youssefsolh.personalwallet.domain.sentence.NamedWallet
import com.youssefsolh.personalwallet.domain.util.Periods
import java.util.TimeZone

/** A debit card that can be named in a question. */
data class NamedCard(val id: String, val name: String)

/** What the reader of a question has to know about the user, their app and their region. */
data class QuestionContext(
    /** The moment the question is asked, and where. */
    val now: Long,
    val zone: TimeZone = TimeZone.getDefault(),
    val periods: Periods = Periods(zone = zone),
    val wallets: List<NamedWallet> = emptyList(),
    val cards: List<NamedCard> = emptyList(),
    val categories: List<NamedCategory> = emptyList(),
    val tags: List<String> = emptyList(),
    /** Those with whom there are debts. */
    val people: List<String> = emptyList(),
    /** What the user has written in descriptions. It decides between the forms of a word that the question looks for. */
    val descriptions: List<String> = emptyList(),
    /** The currency that sums are in. */
    val defaultCurrency: String? = null,
    /** Whether 5/12 is the 12th of May where the user lives. */
    val monthFirst: Boolean? = null
)
