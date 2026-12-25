package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.DebitCard
import java.util.Calendar
import java.util.TimeZone

/** The last day on which the card can be used, as a number, see [LocalDays]. Null when the user has not said it. */
val DebitCard.lastDay: Long?
    get() = expiry?.let { yearAndMonth ->
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            // Months count from 0 here, so this is the first day of the month after it
            set(yearAndMonth / 100, yearAndMonth % 100, 1)
        }.timeInMillis.floorDiv(LocalDays.DAY_MILLIS) - 1
    }

/** The date on a card, in the ways people write it: "11/28", "11/2028", "1128", "11 28". */
object CardExpiry {
    private val form = Regex("""\s*(\d{1,2})\s*[/.\-\s]\s*(\d{2}|\d{4})\s*|\s*(\d{2})(\d{2}|\d{4})\s*""")

    /** Year * 100 + month, or null when it is none. Digits of any script count. */
    fun parse(text: String): Int? {
        val digits = text.map { if (it.isDigit()) '0' + Character.digit(it, 10) else it }.joinToString("")
        val found = form.matchEntire(digits)?.groupValues ?: return null
        val month = found[1].ifEmpty { found[3] }.toInt()
        val year = found[2].ifEmpty { found[4] }.toInt().let { if (it < 100) 2000 + it else it }
        return (year * 100 + month).takeIf(DebitCard::isExpiry)
    }

    /** "11/28", as it stands on the card. */
    fun toText(yearAndMonth: Int): String = "%02d/%02d".format(java.util.Locale.ROOT, yearAndMonth % 100, yearAndMonth / 100 % 100)
}
