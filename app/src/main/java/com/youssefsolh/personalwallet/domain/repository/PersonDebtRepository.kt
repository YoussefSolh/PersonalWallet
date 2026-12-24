package com.youssefsolh.personalwallet.domain.repository

import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import kotlinx.coroutines.flow.Flow

interface PersonDebtRepository {
    /** All debts with people, settled ones included, newest first. */
    suspend fun getAll(): Flow<List<PersonDebtWithPayments>>
    suspend fun getById(id: String): PersonDebtWithPayments?
    suspend fun insertDebt(debt: PersonDebt)
    suspend fun updateDebt(debt: PersonDebt)

    /** Deletes the debt with its payments and photos. */
    suspend fun deleteDebt(id: String)
    suspend fun insertPayment(payment: DebtPayment)
    suspend fun deletePayment(id: String)
}
