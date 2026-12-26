package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.sentence.words.arabicWords
import com.youssefsolh.personalwallet.domain.sentence.words.bengaliWords
import com.youssefsolh.personalwallet.domain.sentence.words.chineseWords
import com.youssefsolh.personalwallet.domain.sentence.words.englishWords
import com.youssefsolh.personalwallet.domain.sentence.words.frenchWords
import com.youssefsolh.personalwallet.domain.sentence.words.hindiWords
import com.youssefsolh.personalwallet.domain.sentence.words.indonesianWords
import com.youssefsolh.personalwallet.domain.sentence.words.portugueseWords
import com.youssefsolh.personalwallet.domain.sentence.words.russianWords
import com.youssefsolh.personalwallet.domain.sentence.words.spanishWords

/**
 * The words of one language that mean something in a sentence about money. Each language is data in
 * a file of its own; how the words are used is the same for all of them.
 *
 * A list is a text with commas between the entries. An entry can have several words. Capitals and
 * accents make no difference.
 */
class SentenceWords(
    /** Which day it was, by how many days ago that is: "yesterday" is 1. */
    val daysAgo: Map<Int, String>,
    /** From Monday to Sunday. The last one before today is meant. */
    val weekdays: List<String>,
    /** The same, for words that also mean something else. They count only after [beforeDay] or next to nothing. */
    val unclearWeekdays: List<String> = emptyList(),
    /** What stands in front of a day and goes with it: "on", "last". */
    val beforeDay: String,
    val afterDay: String = "",
    /** Days to come. What was paid has a day in the past, so they are only named. */
    val tomorrow: String,
    /** What makes something else of a word of [tomorrow]: "la mañana" is the morning. */
    val beforeNotTomorrow: String = "",
    /** Before or behind a weekday, for the next one: "next Friday", "vendredi prochain". */
    val beforeNext: String = "",
    val afterNext: String = "",
    /** From January to December. */
    val months: List<String>,
    /** Makes a number the day of a month: before it, or behind it. */
    val beforeDayNumber: String = "",
    val afterDayNumber: String = "",
    /** Days of the month as words: "fifth=5". They need [beforeDayNumber]. */
    val dayNumbers: String = "",
    /** Before one of [dayNumbers] that is an hour then: "в половине шестого" is half past five. */
    val beforeHour: String = "",
    /** Whether [beforeDayNumber] is enough to make a number a day, as in "el 5". In "the 5 guys" it is not. */
    val plainDayNumbers: Boolean = true,
    val betweenDayAndMonth: String = "",
    /** Whether the day can stand behind the month. */
    val dayAfterMonth: Boolean = false,
    /** Whether 5/12 is the 12th of May, unless the region says so. Null where it can be either, as in English. */
    val monthFirst: Boolean? = false,
    /** Whether days are written with a point, so that "25.12" beside another number is one. */
    val pointInDays: Boolean = false,
    /** "3 days ago": what stands before the number, the words for days and weeks, and what stands behind them. */
    val beforeAgo: String = "",
    val afterAgo: String = "",
    /** Behind the number of a year: "2026年". */
    val yearWords: String = "",
    val dayWords: String,
    val weekWords: String,

    /**
     * Number words, "twenty=20". One that multiplies what stands before it is "ten=x10", and one that is added to a single
     * digit before it "teen=+10". From 100 on all of them multiply, as "hundred" does.
     */
    val numbers: String,
    /** Words for one that are articles as well: "un café". */
    val articles: String = "",
    /** Requests that end in a number word, such as "write it down" in Hindi. */
    val requests: String = "",
    /** Between number words: "two hundred and five". */
    val numberJoins: String = "",
    /** After a number: "and a half=0.5". */
    val fractionsAfter: String = "",
    /** Before a number, as in Hindi. */
    val fractionsBefore: String = "",
    /** What is said for the separator: "three point five". */
    val pointWords: String = "",
    /** "Three fifty" is 3.50. */
    val pairsAreDecimals: Boolean = false,
    /** The word with which a second number becomes the decimals: "tres con cincuenta". */
    val decimalJoins: String = "",
    /** The last digit counts tenths of the word before it: 一百五 is 150. */
    val lastDigitIsTenth: Boolean = false,
    /** Whether a thousand is left out after a fraction: "две с половиной" is 2.5 or 2,500. */
    val fractionsMayBeThousands: Boolean = false,
    /** "More than": the number behind it is not the exact one. The same goes for number words behind "several". */
    val beforeInexact: String = "",
    val several: String = "",
    /** Whether 1 200 is written with a space wherever the user lives. */
    val spacesInThousands: Boolean = false,
    /** Single digits come before the tens: "five and twenty". */
    val unitsFirst: Boolean = false,
    /** 60 and 80 go on to 79 and 99, as in French. */
    val sixtyGoesOn: Boolean = false,

    /** The words for a currency, or for all that share a name, see [CurrencyFamilies]. */
    val currencies: Map<String, String>,
    /** Everyday words, such as "livre", that are a currency only together with a word of [countries]. */
    val currenciesWithCountry: Map<String, String> = emptyMap(),
    /** Codes of currencies that mean something else here. They count only when the user has added them. */
    val otherCodes: String = "",
    /** Words for a country by the code of its currency, before or behind the currency: "Canadian" dollars. */
    val countries: Map<String, String> = emptyMap(),
    /** Hundredths, or thousandths where the currency has them. */
    val smallCoins: String = "",
    /** Tenths, as in Chinese. */
    val tenthCoins: String = "",

    /** Units, and things that are counted: the number before them is no amount. */
    val countedThings: String,
    /**
     * Counted things in a form that goes with some numbers only: with 1 and 21, or with 2, 3, 4 and 22. Behind any other
     * number such a word begins something new: "цветы 500 свечи 200" has two prices, and "2 свечи 200" has one.
     */
    val countedOne: String = "",
    val countedFew: String = "",
    /** Endings of a word for several things that it has behind a number only, and words that end like that by themselves. */
    val countedEndings: String = "",
    val notCounted: String = "",
    /** What has a unit that is a short weekday as well: the "вт" in "лампа 60 вт" is a watt, and in "обед 60 вт" a Tuesday. */
    val measuredThings: String = "",
    /** Between two numbers that are the size of something: "кровать 160 на 200". Signs such as "x" do so in every language. */
    val sizeJoins: String = "",
    /** Numbers that are a name together: "3 in 1". */
    val numberNames: String = "",
    /** Words whose number is a name: "bus 42". */
    val numberedThings: String,
    /** The same, for words whose number may also be the price. It is a name only beside another amount: "bus 42 3.50". */
    val sometimesNumbered: String = "",
    /** Those of them that may cost thousands. Of "заказ 2 340" nobody says that the order had the number 2. */
    val numberedOrBought: String = "",
    /** The same, for places. Beside a much larger amount their number is a name wherever it stands: "квартира 9 уборка 2600". */
    val places: String = "",
    /** The last letters of a word for several things. A small number before it may be how many there are. */
    val pluralEnding: String = "",
    val beforeTime: String = "",
    val unclearBeforeTime: String = "",
    /** Those of [unclearBeforeTime] that never stand before a price: "в 13.00" is a time when there is another number. */
    val beforeClock: String = "",
    val afterTime: String = "",
    /** "In total": the amount that counts stands next to it. */
    val totals: String,

    /** What stands before or behind the name of a wallet and goes with it: "with", "paid by". */
    val beforeWallet: String,
    val afterWallet: String = "",
    /**
     * Words for the same kind of wallet, each kind a list of its own. They find a wallet that is called just that: "debit"
     * finds the wallet "Card", but "card" is not "Card of the bank", because there may be others.
     */
    val walletKinds: List<String>,

    /** What stands before or behind an amount and goes with it: "for", "cost". */
    val beforeAmount: String,
    val afterAmount: String = "",
    /** After an amount: more comes on top, and nobody has said how much. */
    val more: String = "",
    /** Between a price and how often it was paid: "3.50 times 2". */
    val times: String = "",
    /** What is given on top of a price. With another amount, or after "and", nobody has said what it comes to. */
    val tips: String,
    /**
     * "Instead of". In front of an amount it says that this one was not paid. Where it stands between two amounts, as in
     * Hindi, people don't agree which of them it was, so then it is neither.
     */
    val beforeUnpaid: String = "",
    val betweenUnpaid: String = "",
    /** Between a price and how many shared it: "45 for 4". */
    val sharedBy: String = "",
    /** Behind or before the price of one piece, one kilo or one person. What was paid is not said then. */
    val forOne: String,
    val beforeForOne: String = "",
    /** The same, but only behind something that was counted: "2 nights at 95". */
    val beforePrice: String = "",
    /** "Each", when it can have the name of the thing behind it: "каждый билет 700". */
    val each: String = "",
    /** Before what was handed over: "gave 20". It is not the price when a smaller amount is there. */
    val handedOver: String = "",
    /** Behind the value of a banknote. */
    val notes: String = "",
    /** Money that came back from it. */
    val change: String,
    val percent: String = "",
    /** Discounts and coupons: beside them a second number may be any of these. */
    val settling: String,
    /** Before two amounts that are the ends of a range. */
    val between: String,
    /** Between two amounts of which only one is right, or none: "10 or 12", "10 to 12". */
    val or: String,
    /** What stands between the parts of a category's name: "Food and drinks". Signs do so in every language. */
    val nameJoins: String,
    /** Says that money was spent. */
    val spending: String,
    /** Says that money came in, wherever it stands. */
    val income: String,
    /** Pay for work. It is income only when the sentence is about nothing else: "maid salary 200" was paid by the user. */
    val wages: String,
    /** [wages] in the plural. Whoever speaks of several mostly pays them, so the type is never sure. */
    val severalWages: String = "",
    /** Usual words around it that say nothing about who was paid: "monthly", "Christmas". */
    val besideWages: String,
    /** Says that something came in, which is money only beside an amount or [wages]: not in "received parcel 5". */
    val received: String,
    /** What stands before the one who paid, and can follow [wages]: "salary from Acme". */
    val from: String = "",
    /** Says so only right before an amount: "got 50". */
    val incomeBeforeAmount: String = "",
    val transfer: String,
    /** Says that money went somewhere. With [toWallet] and one of the user's wallets it is a transfer: "sent 50 to Savings". */
    val sending: String,
    val toWallet: String,
    /** What follows a word of [transfer] or [debt] and makes it something to pay for: "transfer fee". */
    val payable: String = "",
    val debt: String,
    /** Two words of a debt that can have a name between them: "paid=back". */
    val debtPairs: String = "",
    /** Small words that nobody wants at the beginning or end of a description. */
    val beginnings: String,
    val endings: String,

    /** What the language writes together with a word, in front of it or behind it. */
    val prefixes: String = "",
    val suffixes: String = "",
    /** Words that must not be taken apart, in a language without spaces. */
    val wholeWords: String = "",
    /** The ones of [prefixes] that a name can have or not. */
    val article: String = ""
) {
    companion object {
        /** Products whose number can be a part of the name, everywhere. */
        internal const val MODELS =
            "iphone, ipad, galaxy, pixel, airpods, macbook, playstation, ps, xbox, gta, fifa, windows, rtx, gtx, ryzen, levis, levi's, boeing, airbus, " +
                "redmi, redmi note, poco, xiaomi, huawei, oppo, realme, kindle, air max, " +
                "плейстейшн, плейстейшен, пс, макбук, галакси, редми, ايفون, آيفون, ويندوز, جالاكسي, आईफोन, आइफोन, আইফোন, айфон, 苹果, 华为, 小米"

        /**
         * The languages in which the app offers to read a sentence, by their two-letter codes. There are words for Russian as
         * well, but it has not reached the goal yet, see docs/DECISIONS.md.
         */
        val offered: Set<String> = setOf("en", "ar", "es", "fr", "pt", "id", "hi", "bn", "zh")

        /** Whether the app offers it in this language. Older versions of Java call Indonesian "in". */
        fun isOffered(language: String): Boolean = (if (language == "in") "id" else language) in offered

        /** The words of a language by its two-letter code, or null when it has none. */
        fun of(language: String): SentenceWords? = when (language) {
            "en" -> englishWords
            "ar" -> arabicWords
            "es" -> spanishWords
            "fr" -> frenchWords
            "pt" -> portugueseWords
            "ru" -> russianWords
            // The older code for Indonesian is what Java gives
            "id", "in" -> indonesianWords
            "hi" -> hindiWords
            "bn" -> bengaliWords
            "zh" -> chineseWords
            else -> null
        }
    }
}
