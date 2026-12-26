package com.youssefsolh.personalwallet.domain.sentence

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.sentence.SentenceCheck.Companion.expenses
import java.math.BigDecimal
import org.junit.Test

/**
 * Practice, not an exam: the sentences in `resources/sentences/practice/ru.txt` were written by whoever worked on the rules
 * for Russian. They keep what has been reached. The fourth exam in [SentenceExamTest] is what counts.
 */
class RussianPracticeTest {

    private val sentences = requireNotNull(javaClass.getResourceAsStream("/sentences/practice/ru.txt")).bufferedReader().readLines()
        .filter { '|' in it && !it.startsWith("//") }
        .map { line -> line.split('|').map { it.trim() }.let { (text, amounts) -> text to amounts.split('/').map { it.toBigDecimalOrNull() } } }

    /** Russians also live where numbers are written in another way. */
    @Test
    fun `no amount is wrong and few are empty, with the separators of Russia and with others`() {
        for ((decimal, grouping) in listOf(',' to '\u00A0', '.' to ',')) {
            val mistakes = sentences.mapNotNull { (text, accepted) ->
                val amount = read(text, decimal, grouping).amount
                if (accepted.any { it same amount }) null else "$text: $amount instead of $accepted" to (amount == null)
            }
            assertWithMessage("Wrong with '$decimal'").that(mistakes.filterNot { (_, isEmpty) -> isEmpty }.map { it.first }).isEmpty()
            assertWithMessage(mistakes.joinToString("\n") { it.first }).that(mistakes.size).isAtMost(MOST_EMPTY)
        }
    }

    @Test
    fun `a watt is no Tuesday, and an hour no day of the month`() {
        val today = read("обед 350 сегодня").day!!
        for (text in listOf("обед 350 вт", "обед 350 во вт", "вт обед 350", "обед вт 350")) assertWithMessage(text).that(read(text).day).isEqualTo(today - 1)
        for (text in listOf("лампа 60 вт 120", "лампа 60вт 120", "лампа 60 Вт", "чайник 2200 вт", "такси в половине шестого 510")) {
            assertWithMessage(text).that(read(text).day).isNull()
        }
        assertThat(read("лампа 60 вт 120").description).isEqualTo("лампа 60 вт")
        assertThat(read("подарки 25.12 3400").day).isEqualTo(today - 356)
    }

    @Test
    fun `what was counted stays in the description`() {
        assertThat(read("кровать 160 на 200 18 900").description).isEqualTo("кровать 160 на 200")
        assertThat(read("бензин 95 40 литров 2 380").description).isEqualTo("бензин 95 40 литров")
        assertThat(read("кофе 3 в 1 45 р").description).isEqualTo("кофе 3 в 1")
        assertThat(read("45 р. 50 коп. хлеб").description).isEqualTo("хлеб")
    }

    private infix fun BigDecimal?.same(other: BigDecimal?) = if (this == null || other == null) this == other else compareTo(other) == 0

    private fun read(text: String, decimal: Char = ',', grouping: Char = '\u00A0') = SentenceCheck(
        "ru",
        SentenceCheck.context(
            NamedWallet("cash", "Наличные", "RUB"), NamedWallet("card", "Карта Тинькофф", "RUB"), NamedWallet("bank", "Сбербанк", "RUB"), NamedWallet("eur", "Евро", "EUR"),
            categories = expenses("food" to "Еда и напитки", "groceries" to "Продукты", "transport" to "Транспорт", "home" to "Дом", "health" to "Здоровье"),
            currencies = listOf(NamedCurrency("RUB", "₽"), NamedCurrency("EUR", "€"), NamedCurrency("USD", "$")),
            decimalSeparator = decimal, groupingSeparator = grouping
        )
    ).read(text)

    private companion object {
        const val MOST_EMPTY = 14
    }
}
