package com.youssefsolh.personalwallet.domain.sharing

import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.util.personKey
import java.math.BigDecimal

/** What has to happen to the debts of a bill so that they are right again after it was changed. */
data class DebtChanges(
    val kept: List<KeptDebt> = emptyList(),
    val added: List<FriendPart> = emptyList(),
    /** Nothing was paid back of these. */
    val removed: List<PersonDebtWithPayments> = emptyList(),
    /** These have paid back more than their new part. As long as there are any, nothing may be changed. */
    val paidMore: List<PaidMore> = emptyList()
)

data class KeptDebt(val debt: PersonDebtWithPayments, val amount: BigDecimal)

data class PaidMore(val person: String, val paid: BigDecimal)

/** Goes from the debts a bill [had] to the parts that are [wanted], in which nobody is named twice. */
fun debtChanges(had: List<PersonDebtWithPayments>, wanted: List<FriendPart>): DebtChanges {
    val hadByPerson = had.groupBy { personKey(it.debt.person) }
    val wantedByPerson = wanted.associateBy { personKey(it.person) }
    val kept = mutableListOf<KeptDebt>()
    val removed = mutableListOf<PersonDebtWithPayments>()
    val paidMore = mutableListOf<PaidMore>()
    for ((person, debts) in hadByPerson) {
        val part = wantedByPerson[person]?.amount ?: BigDecimal.ZERO
        val paid = debts.fold(BigDecimal.ZERO) { sum, debt -> sum + debt.paid }
        if (paid > part) {
            paidMore += PaidMore(debts.first().debt.person, paid)
            continue
        }
        // Two debts of one bill are with one person only after a name was corrected. Each keeps what was paid of it
        debts.forEachIndexed { index, debt ->
            val amount = if (index == 0) debt.paid + (part - paid) else debt.paid
            if (amount.signum() > 0) kept += KeptDebt(debt, amount) else removed += debt
        }
    }
    return DebtChanges(kept, added = wanted.filter { personKey(it.person) !in hadByPerson }, removed, paidMore)
}
