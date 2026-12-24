package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.personKey
import com.youssefsolh.personalwallet.domain.util.tidyName

/** Everything between the user and one person, who is known by the name alone, see [personKey]. */
data class PersonWithDebts(
    /** As it was typed last. */
    val name: String,
    /** What is not paid back yet, in the order in which it is paid back, see [PAYMENT_ORDER]. */
    val open: List<PersonDebtWithPayments>,
    /** What has been paid back, the newest first. */
    val settled: List<PersonDebtWithPayments>
) {
    val debts: List<PersonDebtWithPayments> get() = open + settled
}

/** What is due first comes first. After that comes what has no due date, the oldest first. */
val PAYMENT_ORDER: Comparator<PersonDebtWithPayments> =
    compareBy({ it.debt.dueDate ?: Long.MAX_VALUE }, { it.debt.date }, { it.debt.createdAt }, { it.debt.id })

private val NEWEST_FIRST: Comparator<PersonDebtWithPayments> =
    compareByDescending<PersonDebtWithPayments> { it.debt.date }.thenByDescending { it.debt.createdAt }

/** One entry for each person, those with the newest debts first. */
fun List<PersonDebtWithPayments>.byPerson(): List<PersonWithDebts> =
    sortedWith(NEWEST_FIRST).groupBy { personKey(it.debt.person) }.values.map(::personWith)

/** The debts with the person of this [name], or null when there are none. */
fun List<PersonDebtWithPayments>.withPerson(name: String): PersonWithDebts? {
    val key = personKey(name)
    return filter { personKey(it.debt.person) == key }.ifEmpty { null }?.let(::personWith)
}

private fun personWith(debts: List<PersonDebtWithPayments>): PersonWithDebts {
    val (settled, open) = debts.partition { it.isSettled }
    return PersonWithDebts(
        name = tidyName(debts.maxWith(compareBy({ it.debt.createdAt }, { it.debt.id })).debt.person),
        open = open.sortedWith(PAYMENT_ORDER),
        settled = settled.sortedWith(NEWEST_FIRST)
    )
}
