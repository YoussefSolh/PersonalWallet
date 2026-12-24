package com.youssefsolh.personalwallet.presentation.help

import android.content.Context
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.createGraph
import androidx.navigation.toRoute
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HelpRoutesTest {

    private val controller = NavHostController(ApplicationProvider.getApplicationContext<Context>()).apply {
        navigatorProvider.addNavigator(ComposeNavigator())
        val controller = this
        graph = createGraph(startDestination = HelpRoute) { helpScreens(controller) }
    }

    /** Home and Settings know the routes only as objects. */
    @Test
    fun `every screen behind About can be opened`() {
        listOf<Any>(WhatsNewRoute, OpenSourceRoute, LicenseRoute(), CrashReportRoute, HelpRoute).forEach { route ->
            controller.navigate(route)
            assertThat(controller.currentDestination!!.hasRoute(route::class)).isTrue()
        }
    }

    @Test
    fun `an entry keeps its id on the way from the list to its licence`() {
        val id = "androidx.example:ui-android/Example & 100% more? (part/1)"
        controller.navigate(LicenseRoute(id))
        assertThat(controller.currentBackStackEntry!!.toRoute<LicenseRoute>().softwareId).isEqualTo(id)

        controller.navigate(LicenseRoute())
        assertThat(controller.currentBackStackEntry!!.toRoute<LicenseRoute>().softwareId).isNull()
    }
}
