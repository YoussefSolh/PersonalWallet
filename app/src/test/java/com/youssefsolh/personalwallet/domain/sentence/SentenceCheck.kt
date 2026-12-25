package com.youssefsolh.personalwallet.domain.sentence

import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.util.TimeZone

/** Those the app offers, and those that only wait for a better exam. */
internal val LANGUAGES_WITH_WORDS = SentenceWords.offered + "ru"

/**
 * Reads sentences for a test and compares what was understood. It is Wednesday, 16 December 2026,
 * 15:00 in Cairo. Days are given as days ago.
 */
internal class SentenceCheck(private val language: String, private val context: SentenceContext) {
    private val reader = SentenceReader()
    private val today = LocalDays.number(context.now, context.zone)
    private val problems = mutableListOf<String>()

    fun read(text: String): ReadSentence = reader.read(text, language, context)

    /** Every field that is not given has to be empty. */
    fun expect(
        text: String,
        amount: String? = null,
        description: String = "",
        daysAgo: Int? = null,
        wallet: String? = null,
        currency: String? = null,
        type: TransactionType? = null,
        category: String? = null,
        tags: List<String> = emptyList(),
        otherKind: OtherKind? = null
    ) {
        val expected = ReadSentence(
            amount?.toBigDecimal(), currency, type, daysAgo?.let { today - it }, wallet, category, description, tags, otherKind
        )
        val read = read(text)
        if (read != expected) problems += "\"$text\"\n    wanted $expected\n    read   $read"
    }

    /** For the amount alone; null when it has to stay empty. */
    fun amounts(vararg sentences: Pair<String, String?>) = sentences.forEach { (text, amount) ->
        val read = read(text).amount?.toPlainString()
        if (read != amount) problems += "\"$text\": wanted $amount, read $read"
    }

    fun days(vararg sentences: Pair<String, Int?>) = sentences.forEach { (text, daysAgo) ->
        val read = read(text).day?.let { (today - it).toInt() }
        if (read != daysAgo) problems += "\"$text\": wanted $daysAgo days ago, read $read"
    }

    fun types(vararg sentences: Pair<String, TransactionType?>) = sentences.forEach { (text, type) ->
        val read = read(text).type.takeIf { it != TransactionType.EXPENSE }
        if (read != type) problems += "\"$text\": wanted $type, read $read"
    }

    fun others(vararg sentences: Pair<String, OtherKind?>) = sentences.forEach { (text, kind) ->
        val read = read(text).otherKind
        if (read != kind) problems += "\"$text\": wanted $kind, read $read"
    }

    /** All problems at once, so that a changed rule shows everything it has changed. */
    fun done() = assertWithMessage(problems.joinToString("\n", prefix = "${problems.size} sentences\n")).that(problems).isEmpty()

    companion object {
        /** 16 December 2026, 13:00 UTC. */
        const val NOW = 1_797_426_000_000L
        val CAIRO: TimeZone = TimeZone.getTimeZone("Africa/Cairo")

        fun context(
            vararg wallets: NamedWallet,
            categories: List<NamedCategory> = emptyList(),
            currencies: List<NamedCurrency>,
            decimalSeparator: Char = '.',
            groupingSeparator: Char? = ','
        ) = SentenceContext(
            now = NOW, zone = CAIRO, wallets = wallets.toList(), categories = categories, currencies = currencies,
            defaultWalletId = wallets.firstOrNull()?.id, decimalSeparator = decimalSeparator, groupingSeparator = groupingSeparator
        )

        fun expenses(vararg names: Pair<String, String>) = names.map { (id, name) -> NamedCategory(id, name, TransactionType.EXPENSE) }

        fun income(vararg names: Pair<String, String>) = names.map { (id, name) -> NamedCategory(id, name, TransactionType.INCOME) }
    }
}
