package com.youssefsolh.personalwallet.presentation.goals

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.math.BigDecimal

class GoalReachedNoticeTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO)
    private val data = GoalTestData()
    private val notice by lazy {
        GoalReachedNotice(data.observe, PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "test.preferences_pb") })
    }

    @After
    fun close() = scope.cancel()

    @Test
    fun `each goal that is reached is told about once`() = runBlocking {
        data.everyday("cash", "1000")
        data.goal("Trip", saved = "90", target = "100", created = 1)
        data.goal("Car", saved = "50", target = "50", created = 2)
        with(notice.observe().first()!!) {
            assertThat(destination).isEqualTo(GoalRoute("Car"))
            assertThat(text).isEqualTo(UiText.Resource(R.string.goal_notice_text, listOf(UiText.GoalName("🏖️ Car"))))
        }

        data.goals.putAside("Trip", "cash", BigDecimal.TEN).getOrThrow()
        assertThat(notice.observe().first()?.destination).isEqualTo(GoalRoute("Trip"))
        notice.onDismissed()
        // Closing one does not hide the other
        assertThat(notice.observe().first()?.destination).isEqualTo(GoalRoute("Car"))
        notice.onDismissed()
        assertThat(notice.observe().first()).isNull()
    }

    @Test
    fun `a goal that needs money again can be told about again`() = runBlocking {
        data.everyday("cash", "1000")
        data.goal("Trip", saved = "100", target = "100", created = 1)
        data.goal("Car", saved = "0", target = "50", created = 2)
        notice.onDismissed()
        data.goals.takeOut("Trip", "cash", BigDecimal.TEN).getOrThrow()
        data.goals.putAside("Car", "cash", BigDecimal("50")).getOrThrow()
        notice.onDismissed()

        data.goals.putAside("Trip", "cash", BigDecimal.TEN).getOrThrow()
        assertThat(notice.observe().first()?.destination).isEqualTo(GoalRoute("Trip"))
    }

    @Test
    fun `without a goal that is reached there is nothing to tell`() = runBlocking {
        assertThat(notice.observe().first()).isNull()
        data.everyday("cash", "1000")
        data.goal("Trip", saved = "99", target = "100")
        data.goal("Done", saved = "0", target = "100")
        data.goals.finish("Done", null).getOrThrow()
        assertThat(notice.observe().first()).isNull()
    }
}
