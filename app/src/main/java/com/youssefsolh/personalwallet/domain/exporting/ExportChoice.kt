package com.youssefsolh.personalwallet.domain.exporting

import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.ReportBuckets

/** What the user can choose from for the transactions in the file. */
enum class ExportPeriod {
    ALL,
    THIS_YEAR,
    LAST_YEAR,

    /** The month before the one that is going on, the way the user counts months. */
    LAST_MONTH,

    /** From one day to another that the user picks. */
    OWN_DATES
}

/** The first and the last moment of the period, seen from [now]. Null when it has none, and when only the user knows. */
fun ExportPeriod.range(periods: Periods, now: Long): ReportBuckets.Range? = when (this) {
    ExportPeriod.ALL, ExportPeriod.OWN_DATES -> null
    ExportPeriod.THIS_YEAR -> periods.containing(now, ReportGranularity.YEAR)
    ExportPeriod.LAST_YEAR ->
        periods.containing(periods.containing(now, ReportGranularity.YEAR).start - 1, ReportGranularity.YEAR)
    ExportPeriod.LAST_MONTH -> periods.month(periods.month(now).start - 1)
}

/** What goes into the file. */
data class ExportChoice(
    /** When the transactions are from, or null for all of them. Everything else is in the file as it is now. */
    val period: ReportBuckets.Range? = null,
    /**
     * The wallets and savings goals the file is about, or null for all there are.
     *
     * A choice is for showing somebody one part of one's money. So the file then holds only what these
     * wallets have to do with: their transactions and recurring entries, the debts whose money went
     * through them, and the categories and currencies that are used there. Budgets count for all
     * wallets together and stay out.
     */
    val walletIds: Set<String>? = null,
    /** Whether the photos of what is in the tables come along, as pictures that anybody can open. */
    val withPhotos: Boolean = false
) {
    val isAboutEverything: Boolean get() = walletIds == null
}
