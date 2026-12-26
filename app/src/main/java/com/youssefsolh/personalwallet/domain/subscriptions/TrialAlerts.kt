package com.youssefsolh.personalwallet.domain.subscriptions

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.usecase.AlertSource
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** Free trials in their last days. */
class TrialAlerts @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val walletRepository: WalletRepository
) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = flow { emitAll(recurringRepository.getAll()) }.map { rules ->
        val today = LocalDays.number(now())
        val ending = rules.filter { SubscriptionRules.isTrialEnding(it, today) }
        // Mostly there is none
        if (ending.isEmpty()) return@map emptyList()
        val wallets = walletRepository.getAllWallets().first()
        ending.map { rule ->
            val lastDay = rule.trialEndsOn ?: today
            val unit = wallets.find { it.id == rule.fromWalletId }?.unit ?: MoneyUnit(symbol = "")
            Alert(TellTrialsUseCase.keyOf(rule), lastDay - SubscriptionRules.TRIAL_DAYS_BEFORE, Alert.Subject.Trial(rule, lastDay, unit))
        }
    }
}
