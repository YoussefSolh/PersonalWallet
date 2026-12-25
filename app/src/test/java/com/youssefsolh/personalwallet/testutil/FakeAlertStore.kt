package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.repository.AlertMarks
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.CardPlans
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeAlertStore : AlertStore {
    override val marks = MutableStateFlow(AlertMarks())
    var isAsked = false
    override suspend fun markSeen(keys: Collection<String>) = marks.update { it.copy(seen = it.seen + keys) }
    override suspend fun clear(keys: Collection<String>) = marks.update { it.copy(cleared = it.cleared + keys) }
    override suspend fun putBack(keys: Collection<String>) = marks.update { it.copy(cleared = it.cleared - keys.toSet()) }
    override suspend fun putOff(billKeys: Collection<String>, day: Long) =
        marks.update { it.copy(putOff = it.putOff + billKeys.associateWith { day }) }
    override suspend fun setAnswered(billKey: String, transactionId: String) =
        marks.update { it.copy(answered = it.answered + (billKey to transactionId)) }
    override suspend fun forgetOthers(current: Set<String>, today: Long) =
        marks.update { it.copy(seen = it.seen intersect current, cleared = it.cleared intersect current) }
    override suspend fun wasAsked() = isAsked
    override suspend fun setAsked() { isAsked = true }
}

class FakeCardPlans : CardPlans {
    val plans = MutableStateFlow(emptyMap<String, String>())
    override fun observe() = plans
    override suspend fun set(cardId: String, plan: String?) =
        plans.update { if (plan == null) it - cardId else it + (cardId to plan) }
}
