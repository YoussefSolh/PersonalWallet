package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.question.words.arabicQuestions
import com.youssefsolh.personalwallet.domain.question.words.bengaliQuestions
import com.youssefsolh.personalwallet.domain.question.words.chineseQuestions
import com.youssefsolh.personalwallet.domain.question.words.englishQuestions
import com.youssefsolh.personalwallet.domain.question.words.frenchQuestions
import com.youssefsolh.personalwallet.domain.question.words.hindiQuestions
import com.youssefsolh.personalwallet.domain.question.words.indonesianQuestions
import com.youssefsolh.personalwallet.domain.question.words.portugueseQuestions
import com.youssefsolh.personalwallet.domain.question.words.russianQuestions
import com.youssefsolh.personalwallet.domain.question.words.spanishQuestions

/**
 * The words of one language that mean something in a question about money. As in
 * [com.youssefsolh.personalwallet.domain.sentence.SentenceWords] each language is data and the rules are the same for all
 * of them. Numbers, days, months, currencies and what is written together with a word come from there.
 *
 * A list is a text with commas between the entries. An entry can have several words, and the longest one that fits
 * wins, whichever list it is in. Capitals and accents make no difference.
 */
class QuestionWords(
    /** Asks for an amount: "how much". */
    val howMuch: String,
    /** Asks for a number of entries, whatever is counted: "how many times". */
    val howMany: String,
    /** Spending by name: "expenses", "spent on". No question word is needed beside it. */
    val spending: String,
    /** Says that money was spent, in a question: "did I pay". */
    val spent: String,
    /** The same two for income. */
    val income: String,
    val earned: String,
    /** What was bought, by name: "purchases". It is spending beside a question word. */
    val purchases: String,
    /** Entries of any type: "transactions". */
    val entries: String,
    /** What people do often and pay for: "go to", "order". It is about money only when it is counted. */
    val doing: String = "",

    val average: String,
    val perDay: String,
    val perWeek: String,
    val perMonth: String,
    val perYear: String,
    val perEntry: String,
    val biggest: String,

    /** Asks for what there is: "balance", "do I have". */
    val balance: String,
    /** What is not used up yet: "left", "still spend". */
    val left: String,
    val budget: String,
    /** Between the user and a person. */
    val owesMe: String,
    val iOwe: String,

    /** The same around the name of the person: "utang … ke saya". Pairs with "=" between them. */
    val owesMeAround: String = "",
    val iOweAround: String = "",

    /** Says that two periods are to be compared: "compare", "more than". */
    val compare: String,
    /** The period before the other one: "the month before". */
    val periodBefore: String,

    val periods: Map<NamedPeriod, String>,
    /** Those that go from their first day to today: "since the beginning of the year". */
    val periodsUntilToday: Map<NamedPeriod, String> = emptyMap(),
    /** From January to December, the forms that only a question has: "в марте". */
    val moreMonths: List<String> = emptyList(),
    val allTime: String,
    /** "The last 3 months": what stands before the number, and behind the unit. One of the two is needed. */
    val beforeLast: String = "",
    val afterLast: String = "",
    /** The same as one word, as the dual in Arabic: "=2 month". */
    val lastUnits: String = "",
    val dayUnits: String,
    val weekUnits: String,
    val monthUnits: String,
    val yearUnits: String,
    /** Before or behind the first day of a period that goes on until today. */
    val beforeSince: String = "",
    val afterSince: String = "",
    /** "Until now". Behind "from March" it makes "since March", and it means nothing behind "this month". */
    val untilNow: String = "",
    /** "From" and "to", around two periods and between them. [rangeJoins] are enough alone, [rangeAnds] are not. */
    val beforeRange: String = "",
    val rangeJoins: String,
    val rangeAnds: String = "",
    val afterRange: String = "",
    /** The same two when they are written together with what follows: "من مارس لمايو", "بين مارس ومايو". */
    val rangePrefix: String = "",
    val andPrefix: String = "",
    /** Before a month or a year, and part of it: "the month of". */
    val beforePeriod: String = "",
    val afterPeriod: String = "",

    /** What stands before or behind the name of a wallet, when a category has the same name. */
    val beforeWallet: String = "",
    val afterWallet: String = "",
    /** What a name can be called beside it: "category", "tag". Anywhere else it is no small word. */
    val labels: String = "",
    /** Says that it is about what somebody else pays, or what things cost in general. Only a debt can be asked for like that. */
    val others: String = "",
    /** Small words that change nothing. */
    val fillers: String,
    /** Between two things. A question is about one. */
    val ands: String,
    /** What the form has no place for. A question with one of these is not understood, whatever else it says. */
    val unsupported: String,

    /**
     * Where something stands that the user looks for in the descriptions: "on", "at" in front of it, or in other languages
     * behind it. A word that nobody knows in any other place makes the question unclear.
     */
    val beforeThing: String,
    val afterThing: String = "",
    /** What can stand between such a word and the thing: "the", "my". */
    val articles: String = "",
    /** Verbs whose object is such a thing: "paid Netflix", "bought shoes". */
    val takesThing: String,
    /** Whether the object stands in front of the verb. */
    val thingBeforeVerb: Boolean = false,
    /** Whether it can stand right behind "expenses", as in "pengeluaran baju". */
    val thingBehindSpending: Boolean = false,
    /** Said of the thing itself, wherever it stands: "how much did Netflix cost". */
    val itCosts: String = "",
    /** Several words that are one thing, which other rules would take apart: "corte de pelo". Behind "=" stands what to look for. */
    val oneThing: String = "",
    /** Small words inside a thing that is not in such a list: "food for the cat". */
    val insideThing: String = "",
    /** Behind these comes a verb, and not a thing: "how much did I ...". */
    val beforeVerb: String = "",
    /** Only asks when it stands at the end: "or not". */
    val atEnd: String = "",
    /** "In a week=week": a step when an average is asked for, and nothing otherwise. */
    val stepsOfAverage: String = "",
    /** "Morning" by itself, which the sentences take for the one of today. */
    val partsOfDay: String = "",
    /** Endings of words such as "finally", which are never a thing. */
    val adverbEndings: String = "",
    /** Languages without endings and small words, where the place says nothing. */
    val thingsStandAnywhere: Boolean = false,
    /** Asks to see entries, and not what they come to. */
    val showing: String,
    /** "The 5th" in a range, when it has no month of its own: what stands in front of the number. */
    val beforeMonthNumber: String = "",
    /** "Last December": in front of the month or behind it. */
    val beforeLastMonth: String = "",
    val afterLastMonth: String = "",
    /** A verb and its object with other words between them: "打=车", so that "打了几次车" is about "打车". */
    val splitVerbs: String = "",

    /** What else people say for a category with that very name: "eat out=eating out". */
    val otherNames: String = "",
    /**
     * Forms and spellings of one word that no ending explains, as people name their categories with them: "مطعم=مطاعم".
     * Not words that only mean nearly the same.
     */
    val sameWords: String = "",

    /** Which word of a name says what it is: the last one of "car insurance", and the first one of "seguro de coche". */
    val headIsLast: Boolean = false,
    /** Endings that a name can lose or change, so that "продуктам" finds "Продукты". */
    val nameEndings: String = "",
    /** Whether a word is looked for without its ending, because it has many: "пицц" finds "пицца" and "пиццу". */
    val searchesStems: Boolean = false,
    /** The shortest beginning of a word that has to be left. */
    val shortestStem: Int = 3,
    /** Names and things that must not be taken apart, in a language without spaces. */
    val wholeWords: String = "",
    /** What is written together with the next word besides what sentences have, "l'" for example. */
    val elisions: String = "",
    /** What is written together with a word that the user looks for, in front of it and behind it. */
    val textPrefixes: String = "",
    val textSuffixes: String = ""
) {
    companion object {
        /**
         * The languages in which the app offers to answer questions, by their two-letter codes. An exam that others have
         * written decides about each one, see docs/DECISIONS.md.
         */
        val offered: Set<String> = setOf("en", "pt", "id", "bn", "zh", "ru")

        fun isOffered(language: String): Boolean = (if (language == "in") "id" else language) in offered

        /** The words of a language by its two-letter code, or null when it has none. */
        fun of(language: String): QuestionWords? = when (language) {
            "en" -> englishQuestions
            "ar" -> arabicQuestions
            "es" -> spanishQuestions
            "fr" -> frenchQuestions
            "pt" -> portugueseQuestions
            "ru" -> russianQuestions
            // The older code for Indonesian is what Java gives
            "id", "in" -> indonesianQuestions
            "hi" -> hindiQuestions
            "bn" -> bengaliQuestions
            "zh" -> chineseQuestions
            else -> null
        }
    }
}
