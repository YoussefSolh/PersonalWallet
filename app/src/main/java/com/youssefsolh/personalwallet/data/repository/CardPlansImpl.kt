package com.youssefsolh.personalwallet.data.repository

import com.youssefsolh.personalwallet.domain.repository.CardPlans
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CardPlansImpl @Inject constructor() : CardPlans {
    private val plans = MutableStateFlow(emptyMap<String, String>())
    override fun observe() = plans
    override suspend fun set(cardId: String, plan: String?) = plans.update { if (plan == null) it - cardId else it + (cardId to plan) }
}
