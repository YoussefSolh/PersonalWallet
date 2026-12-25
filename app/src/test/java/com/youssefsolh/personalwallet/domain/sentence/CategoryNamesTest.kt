package com.youssefsolh.personalwallet.domain.sentence

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.io.File
import org.junit.Test

/** The names of the built-in categories, as the app writes them, in every language that reads sentences. */
class CategoryNamesTest {

    private val folders = SentenceWords.offered.associateWith { language ->
        when (language) {
            "en" -> "values"
            "id" -> "values-in"
            else -> "values-$language"
        }
    }

    private fun categories(folder: String): List<NamedCategory> {
        val text = File("src/main/res/$folder/strings.xml").readText()
        return Regex("<string name=\"category_((?:expense|income)_[a-z_]+)\">([^<]*)</string>").findAll(text)
            .map { it.groupValues[1] to it.groupValues[2].replace("&amp;", "&").replace("\\'", "'") }
            .map { (id, name) -> NamedCategory(id, name, if (id.startsWith("income")) TransactionType.INCOME else TransactionType.EXPENSE) }
            .toList()
    }

    @Test
    fun `a category and an amount are understood in either order`() {
        val problems = mutableListOf<String>()
        for ((language, folder) in folders) {
            val categories = categories(folder)
            assertThat(categories.size).isAtLeast(30)
            val wallet = NamedWallet("w", "Main", if (language == "id") "IDR" else "EUR")
            val context = SentenceContext(
                now = SentenceCheck.NOW, zone = SentenceCheck.CAIRO, wallets = listOf(wallet), categories = categories,
                currencies = listOf(NamedCurrency("EUR", "€"), NamedCurrency("IDR", "Rp", 0)), defaultWalletId = "w"
            )
            for (category in categories) {
                for (text in listOf("${category.name} 57", "57 ${category.name}")) {
                    val read = SentenceReader().read(text, language, context)
                    // "Gift 57" does not say that somebody gave it to the user, and then it is no income
                    val isRight = read.amount?.toInt() == 57 && read.day == null && read.otherKind == null && read.description.isNotEmpty() &&
                        (read.categoryId == category.id || category.type == TransactionType.INCOME)
                    if (!isRight) problems += "$language \"$text\": $read"
                }
            }
        }
        assertThat(problems).isEmpty()
    }

    /** What the field shows as an example, and the help repeats. */
    @Test
    fun `the example in each language is understood`() {
        for ((language, folder) in folders) {
            val texts = File("src/main/res/$folder/strings_sentence.xml").readText()
            val example = Regex("<string name=\"sentence_example\">([^<]*)</string>").find(texts)!!.groupValues[1]
            val read = SentenceReader().read(
                example, language, SentenceContext(now = SentenceCheck.NOW, zone = SentenceCheck.CAIRO, decimalSeparator = if (language in setOf("es", "fr", "pt", "ru", "id")) ',' else '.')
            )
            assertWithMessage(example).that(read.amount).isNotNull()
            assertWithMessage(example).that(read.day).isEqualTo(LocalDays.number(SentenceCheck.NOW, SentenceCheck.CAIRO) - 1)
            assertWithMessage(example).that(read.description).isNotEmpty()
        }
    }
}
