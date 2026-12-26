package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.subscriptions.SubscriptionHints
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSubscriptionHints : SubscriptionHints {
    override val declined = MutableStateFlow(emptySet<String>())
    override suspend fun decline(ruleId: String, existing: Set<String>) { declined.value = (declined.value intersect existing) + ruleId }
    override suspend fun undoDecline(ruleId: String) { declined.value -= ruleId }
}
