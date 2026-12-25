package com.mayankforge.robuxsniper.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mayankforge.robuxsniper.R
import com.mayankforge.robuxsniper.data.ListingEntity
import com.mayankforge.robuxsniper.data.MarketPoint
import com.mayankforge.robuxsniper.data.PricePoint

private enum class Tab(val route: String, val label: String, @param:DrawableRes val icon: Int) {
    DASHBOARD("dashboard", "Dashboard", R.drawable.ic_dashboard),
    DEALS("deals", "Deals", R.drawable.ic_deals),
    HISTORY("history", "Prices", R.drawable.ic_chart),
    ALERTS("alerts", "Alerts", R.drawable.ic_bell),
    SETTINGS("settings", "Settings", R.drawable.ic_settings),
}

/** Everything a screen needs from Android itself. */
interface SystemActions {
    fun startScanning()
    fun openUrl(url: String)
    fun pickSound()
    fun openBatterySettings()
    fun openNotificationSettings()
}

private data class Loaded<T>(val value: T?, val done: Boolean)

@Composable
fun SniperRoot(
    viewModel: MainViewModel,
    actions: SystemActions,
    soundName: String,
    requestedListing: String?,
    onListingShown: () -> Unit,
    navigation: NavHostController = rememberNavController(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val entry by navigation.currentBackStackEntryAsState()

    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }

    var askTerms by rememberSaveable { mutableStateOf(false) }
    if (askTerms) {
        AlertDialog(
            onDismissRequest = { askTerms = false },
            title = { Text("Before you start") },
            text = {
                Text(
                    "Eldorado's terms do not allow systematically extracting its content without permission. Repeated automatic checks may " +
                        "fall under that rule, so ask Eldorado if you want to be sure.\n\n" +
                        "The app checks at a slow pace, stops when Eldorado refuses, and keeps the prices on your phone for your own use.",
                )
            },
            confirmButton = {
                TextButton({
                    askTerms = false
                    viewModel.update { it.copy(termsAccepted = true) }
                    actions.startScanning()
                }) { Text("Start scanning") }
            },
            dismissButton = { TextButton({ actions.openUrl(TERMS_PAGE) }) { Text("Read the terms") } },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = Palette.Navy) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = entry?.destination?.route == tab.route,
                        onClick = { navigation.openTab(tab.route) },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { Text(tab.label, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Palette.Signal, selectedTextColor = Palette.Text, indicatorColor = Palette.SignalWash,
                        ),
                    )
                }
            }
        },
    ) { insets ->
        NavHost(navigation, Tab.DASHBOARD.route, Modifier.padding(insets).consumeWindowInsets(insets)) {
            composable(Tab.DASHBOARD.route) {
                DashboardScreen(
                    state, { if (state.settings.termsAccepted) actions.startScanning() else askTerms = true }, { viewModel.stopScanning() }, { viewModel.checkNow() }, navigation::openListing,
                    { navigation.openTab(Tab.DEALS.route) }, { navigation.openTab(Tab.SETTINGS.route) },
                    actions::openBatterySettings, actions::openNotificationSettings,
                )
            }
            composable(Tab.DEALS.route) { DealsScreen(state, navigation::openListing, { viewModel.checkNow() }) }
            composable(Tab.HISTORY.route) {
                var range by rememberSaveable { mutableStateOf(HistoryRange.DAY) }
                val points by produceState<List<MarketPoint>?>(null, range) { viewModel.marketPoints(range.hours).collect { value = it } }
                HistoryScreen(points, range, state.settings.maxPrice, { range = it })
            }
            composable(Tab.ALERTS.route) { AlertsScreen(state.alerts, navigation::openListing, { viewModel.clearAlerts() }) }
            composable(Tab.SETTINGS.route) {
                SettingsScreen(
                    state, soundName, { viewModel.update(it) }, actions::pickSound, { viewModel.sendTestNotification() },
                    actions::openBatterySettings, actions::openNotificationSettings, { actions.openUrl(FEE_PAGE) },
                )
            }
            composable("listing/{id}", listOf(navArgument("id") { type = NavType.StringType })) { destination ->
                val id = destination.arguments?.getString("id").orEmpty()
                val listing by produceState(Loaded<ListingEntity>(null, false), id) { viewModel.listing(id).collect { value = Loaded(it, true) } }
                val points by produceState(emptyList<PricePoint>(), id) { viewModel.pricePoints(id).collect { value = it } }
                DetailsScreen(listing.value, listing.done, points, state.settings, { navigation.popBackStack() }, actions::openUrl)
            }
        }
        // Placed after NavHost: on a cold start from a notification there is no screen graph before it.
        LaunchedEffect(requestedListing) {
            if (requestedListing != null) {
                navigation.openListing(requestedListing)
                onListingShown()
            }
        }
    }
}

private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

private fun NavHostController.openListing(id: String) = navigate("listing/${android.net.Uri.encode(id)}") { launchSingleTop = true }

const val TERMS_PAGE = "https://www.eldorado.gg/terms-of-service"
const val FEE_PAGE = "https://support.eldorado.gg/en/articles/8409025-seller-fees"
