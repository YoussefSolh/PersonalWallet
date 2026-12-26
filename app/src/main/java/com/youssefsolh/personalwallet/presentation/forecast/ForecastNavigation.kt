package com.youssefsolh.personalwallet.presentation.forecast

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.shortfall.ShortfallsRoute
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening
import kotlinx.serialization.Serializable

/** What the wallets may hold in the next twelve months. */
@Serializable
data object ForecastRoute

fun NavGraphBuilder.forecastScreens(navController: NavHostController) {
    composable<ForecastRoute> { entry ->
        ForecastScreen(onNavigateBack = { navController.from(entry) { popBackStack() } }, onOpenShortfalls = { navController.from(entry) { navigate(ShortfallsRoute) } })
    }
}

/** The way there from the Planning tab. */
@Composable
fun ForecastLine(onOpen: () -> Unit) {
    Card(onClick = opening(FORECAST, onOpen), modifier = Modifier.fillMaxWidth().asButton()) {
        Column(modifier = Modifier.fillMaxWidth().markedWhileOpen(FORECAST).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(text = stringResource(R.string.forecast_title), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.forecast_line),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The line in the list it is opened from. */
private const val FORECAST = "forecast"
