package com.youssefsolh.personalwallet.domain.shortfall

import com.youssefsolh.personalwallet.domain.left.PlannedMoney
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import java.math.BigDecimal

/** What can be said about the next weeks. Only [isAllClear] means that nothing is missing. */
data class ShortfallOutlook(
    /** The first one first. */
    val shortfalls: List<Shortfall> = emptyList(),
    /** Below zero before anything planned. They fall no further than that, so they are no shortfall. */
    val belowZero: List<Wallet> = emptyList(),
    /** Something planned would take them below zero, alone or together, and nobody has entered yet what is in them. */
    val withoutBalance: List<Wallet> = emptyList(),
    /** Cash and savings that hold less than is planned to come out of them. Nobody is warned of that: they are filled up without a plan. */
    val notEnough: List<Wallet> = emptyList(),
    /** What should be paid and is in no number: its day has long passed or is not known, or its currency has no exchange rate. */
    val notCounted: List<PlannedMoney> = emptyList(),
    /** The app was not used for so long that its clock may be wrong and much is not entered. Then all the rest is empty. */
    val isUnknown: Boolean = false
) {
    val isAllClear: Boolean get() = this == ShortfallOutlook()
}

/**
 * On [day] there will be too little money for what is planned. It is worked out from plans alone, so it says what is
 * missing and by when, and neither what may be spent until then nor what to do about it. Days are numbers, see LocalDays.
 */
data class Shortfall(
    val subject: Subject,
    val level: Level,
    /** The first day at whose end there is less than there should be. */
    val day: Long,
    /** How much is missing at the end of that day. */
    val missing: BigDecimal,
    /** When more is missing some days later, before anything puts it right: the day on which it is most. */
    val worst: Missing?,
    /** What there is today, before anything planned. */
    val balance: BigDecimal,
    /** What happens from today up to the day on which most is missing, the first one first. */
    val steps: List<Step>,
    /** What others should pay back until then. Nobody knows whether they will, so it does not count. */
    val notCounted: List<PlannedMoney> = emptyList(),
    /**
     * In the last two months enough money came in between these days that no plan knows of, a salary that is entered by hand
     * for example. Then nobody can say that anything is missing, and the app only mentions it.
     */
    val isDoubtful: Boolean = false
) {
    /** Where the money runs short. */
    sealed interface Subject {
        /** Tells it from every other one. It names nothing. */
        val id: String
        val currency: String
        val unit: MoneyUnit

        data class Account(val wallet: Wallet) : Subject {
            override val id get() = "account/${wallet.id}"
            override val currency get() = wallet.currency
            override val unit get() = wallet.unit
        }

        /** All money for everyday spending in one currency: a bill that no account was named for can be paid from any of them. */
        data class Everyday(override val currency: String, override val unit: MoneyUnit, val wallets: List<Wallet>) : Subject {
            override val id get() = "everyday/$currency"
        }
    }

    enum class Level {
        /** Less than the user wants to have in the account. */
        LOW,

        /** Below zero. */
        ZERO
    }

    data class Missing(val day: Long, val amount: BigDecimal)

    /** What one plan does to the money, and what is there at the end of its day. */
    data class Step(
        val planned: PlannedMoney,
        val day: Long,
        /** Below zero when it goes out. In the currency of the subject. */
        val change: BigDecimal,
        val balance: BigDecimal,
        /** Converted at a saved rate, so it can turn out a little different. */
        val isConverted: Boolean
    )

    /** What takes the money on the first day, the largest payment first. */
    val causes: List<Step> = steps.filter { it.day == day && it.change.signum() < 0 }.sortedBy { it.change }

    val isAbout: Boolean get() = steps.any { it.isConverted }

    /** The most that is missing, on whichever day. */
    val mostMissing: BigDecimal get() = worst?.amount ?: missing

    val key: String get() = keyOf(subject.id, level, day)

    companion object {
        fun keyOf(subjectId: String, level: Level, day: Long) = "$PREFIX$subjectId/$level/$day"

        internal const val PREFIX = "short/"
    }
}
