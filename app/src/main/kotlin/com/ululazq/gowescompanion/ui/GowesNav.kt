package com.ululazq.gowescompanion.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.ride.RideController

private object Route {
    const val TODAY = "today"
    const val CHECKLIST = "checklist"
    const val FUEL = "fuel"
    const val HISTORY = "history"
    const val CONDITIONS = "conditions"
    const val COT = "cot"
    const val RIDE = "ride"
    const val SETTINGS = "settings"
    const val BAND = "band"
    const val ZONES = "zones"
    const val DETAIL = "detail/{id}"
    fun detail(id: Long) = "detail/$id"
}

private enum class Tab(val route: String, val label: String, @param:DrawableRes val icon: Int) {
    TODAY(Route.TODAY, "Hari Ini", R.drawable.ic_directions_bike),
    CHECKLIST(Route.CHECKLIST, "Checklist", R.drawable.ic_fact_check),
    FUEL(Route.FUEL, "Bekal", R.drawable.ic_lunch_dining),
    HISTORY(Route.HISTORY, "Riwayat", R.drawable.ic_history),
}

class ActiveRideViewModel(controller: RideController) : ViewModel() {
    val ride = controller.active.loadableIn(this)
}

/** [openRideId] diisi saat app dibuka dari notifikasi "Ride selesai". */
@Composable
fun GowesNav(openRideId: Long?, onRideOpened: () -> Unit) {
    val nav = rememberNavController()
    val plan = appViewModel { PlanViewModel(it.settings, it.checklist) }
    val currentRoute = nav.currentBackStackEntryAsState().value?.destination?.route

    ShowActiveRide(nav)
    LaunchedEffect(openRideId) {
        if (openRideId != null) {
            nav.navigate(Route.detail(openRideId)) { launchSingleTop = true }
            onRideOpened()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (Tab.entries.any { it.route == currentRoute }) TabBar(currentRoute, nav::openTab) },
    ) { padding ->
        NavHost(nav, startDestination = Route.TODAY, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable(Route.TODAY) {
                TodayScreen(
                    TodayNav(
                        conditions = { nav.open(Route.CONDITIONS) },
                        cot = { nav.open(Route.COT) },
                        checklist = { nav.openTab(Route.CHECKLIST) },
                        fuel = { nav.openTab(Route.FUEL) },
                        settings = { nav.open(Route.SETTINGS) },
                        ride = { nav.open(Route.RIDE) },
                    ),
                )
            }
            composable(Route.CHECKLIST) { ChecklistScreen() }
            composable(Route.FUEL) { FuelScreen(plan) }
            composable(Route.HISTORY) { HistoryScreen(onOpenRide = { nav.open(Route.detail(it)) }) }
            composable(Route.CONDITIONS) { ConditionsScreen(onBack = nav::back) }
            composable(Route.COT) { CotScreen(plan, onBack = nav::back) }
            composable(Route.RIDE) {
                RideScreen(
                    onBack = nav::back,
                    onEnded = { id ->
                        nav.navigate(Route.detail(id)) {
                            popUpTo(Route.RIDE) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(Route.SETTINGS) {
                SettingsScreen(
                    onBack = nav::back,
                    onBandHelp = { nav.open(Route.BAND) },
                    onZones = { nav.open(Route.ZONES) },
                )
            }
            composable(Route.BAND) { BandHelpScreen(onBack = nav::back) }
            composable(Route.ZONES) { HrZonesScreen(onBack = nav::back) }
            composable(Route.DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                RideDetailScreen(
                    rideId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = nav::back,
                    onResumed = {
                        nav.navigate(Route.RIDE) {
                            popUpTo(Route.DETAIL) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
        }
    }
}

/** Membuka layar ride sekali tiap ada sesi baru. Setelah itu user bebas kembali ke layar lain. */
@Composable
private fun ShowActiveRide(nav: NavHostController) {
    val viewModel = appViewModel { ActiveRideViewModel(it.rideController) }
    val state by viewModel.ride.collectAsStateWithLifecycle()
    var shownId by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(state) {
        val ready = state as? Loadable.Ready ?: return@LaunchedEffect
        val id = ready.data?.id
        if (id != null && id != shownId) nav.open(Route.RIDE)
        shownId = id
    }
}

@Composable
private fun TabBar(currentRoute: String?, onOpen: (String) -> Unit) {
    val labelStyle = MaterialTheme.typography.labelMedium
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab.route == currentRoute,
                onClick = { onOpen(tab.route) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = {
                    // Di huruf HP terbesar, label mengecil secukupnya supaya tidak patah di tengah kata
                    Text(
                        tab.label,
                        style = labelStyle,
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = labelStyle.fontSize),
                    )
                },
            )
        }
    }
}

private fun NavHostController.open(route: String) = navigate(route) { launchSingleTop = true }

private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(Route.TODAY) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Layar awal tidak pernah ikut tertutup, walau tombol kembali tertekan dua kali. */
private fun NavHostController.back() {
    if (previousBackStackEntry != null) popBackStack()
}
