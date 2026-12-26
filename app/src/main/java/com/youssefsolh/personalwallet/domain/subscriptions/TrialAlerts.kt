package com.youssefsolh.personalwallet.domain.subscriptions

import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.usecase.AlertSource
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

/** Free trials in their last days. */
class TrialAlerts @Inject constructor(
    private val recurringRepository: RecurringTransactionRepository,
    private val walletRepository: WalletRepository
) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = flow {
        emitAll(
            combine(recurringRepository.getAll(), walletRepository.getAllWallets()) { rules, wallets ->
                val today = LocalDays.number(now())
                rules.filter { SubscriptionRules.isTrialEnding(it, today) }.map { rule ->
                    val lastDay = rule.trialEndsOn ?: today
                    val unit = wallets.find { it.id == rule.fromWalletId }?.unit ?: MoneyUnit(symbol = "")
                    Alert(TellTrialsUseCase.keyOf(rule), lastDay - SubscriptionRules.TRIAL_DAYS_BEFORE, Alert.Subject.Trial(rule, lastDay, unit))
                }
            }
        )
    }
}
