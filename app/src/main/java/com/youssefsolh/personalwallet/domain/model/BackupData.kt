package com.youssefsolh.personalwallet.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class BackupData(
    val wallets: List<Wallet>,
    val transactions: List<Transaction>,
    val categories: List<Category>,
    /** Added in format 2. Missing (empty) in older backups. */
    val currencies: List<Currency> = emptyList(),
    /** Missing (empty) in backups made before budgets and recurring transactions existed. */
    val budgets: List<Budget> = emptyList(),
    val recurring: List<RecurringTransaction> = emptyList(),
    /** Added in format 3, with the transactions that belong to them. */
    val personDebts: List<PersonDebt> = emptyList(),
    val debtPayments: List<DebtPayment> = emptyList(),
    /** Added in format 4. The pictures themselves are files next to the backup. */
    val attachments: List<Attachment> = emptyList(),
    /** Added in format 6, with the deleted ones that transactions still name. */
    val debitCards: List<DebitCard> = emptyList(),
    /** Added in format 8, with what belongs to them. */
    val circles: List<SavingsCircle> = emptyList(),
    val circleMembers: List<CircleMember> = emptyList(),
    val circlePayments: List<CirclePayment> = emptyList(),
    val loans: List<Loan> = emptyList(),
    val loanPayments: List<LoanPayment> = emptyList(),
    val belongings: List<Belonging> = emptyList(),
    val belongingValues: List<BelongingValue> = emptyList(),
    /** Added in format 7. Missing (null) in older backups, and in one of data that is not shown on the phone. */
    val reminders: @Serializable(with = LenientReminders::class) BackedUpReminders? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val version: String = CURRENT_VERSION,
    /** What is not in it as it is stored. Only for telling the user, and not a part of the file. */
    @Transient
    val flaws: List<BackupFlaw> = emptyList()
) {
    companion object {
        /**
         * Format 2 adds currencies, format 3 debts with people, format 4 starting balances, savings
         * goals, subcategories, other budget periods and photos, format 5 transactions in several categories,
         * tags, credit cards, instalments and second rates, format 6 kinds of accounts, interest and debit cards,
         * format 7 debit cards of recurring transactions and the settings of the reminders, format 8 savings circles, loans,
         * belongings, subscriptions and expenses shared with friends. Bump when a change needs newer code to read.
         */
        const val CURRENT_VERSION = "8"

        /** From this format on every transaction says which currency it is in. */
        const val VERSION_WITH_CURRENCIES = 2

        /** From this format on every wallet comes with its starting balance. */
        const val VERSION_WITH_OPENING_BALANCES = 4

        /** And every currency with the number of its decimals. */
        const val VERSION_WITH_CURRENCY_DECIMALS = 4

        /** The first format. It did not say which one it was, so a file that doesn't is of this one. */
        const val FIRST_VERSION = "1.0"

        fun majorVersion(version: String): Int = version.substringBefore('.').toIntOrNull() ?: Int.MAX_VALUE
    }
}
