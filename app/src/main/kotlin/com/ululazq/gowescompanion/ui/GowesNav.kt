package com.ululazq.gowescompanion.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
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
    const val MAINTENANCE = "maintenance"
    const val DATA = "data"
    const val ROUTES = "routes"
    const val ROUTE = "route/{id}"
    const val PLACE = "place"
    const val COACH = "coach"
    const val START = "start"
    const val PACE = "pace"
    const val DETAIL = "detail/{id}"
    fun route(id: Long) = "route/$id"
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

/** [openRideId] diisi saat app dibuka dari notifikasi "Ride selesai", [startRequested] dari tombol di widget. */
@Composable
fun GowesNav(openRideId: Long?, onRideOpened: () -> Unit, startRequested: Boolean, onStartHandled: () -> Unit) {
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
    LaunchedEffect(startRequested, currentRoute) {
        if (!startRequested) return@LaunchedEffect
        when (currentRoute) {
            null, Route.TODAY -> Unit
            // Ride sudah jalan. Permintaannya dihapus supaya tidak memulai ride baru setelah yang ini selesai.
            Route.RIDE -> onStartHandled()
            else -> nav.popBackStack(Route.TODAY, inclusive = false)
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
                        maintenance = { nav.open(Route.MAINTENANCE) },
                        routes = { nav.open(Route.ROUTES) },
                        coach = { nav.open(Route.COACH) },
                        start = { nav.open(Route.START) },
                        pace = { nav.open(Route.PACE) },
                    ),
                    startRequested = startRequested,
                    onStartHandled = onStartHandled,
                )
            }
            composable(Route.CHECKLIST) { ChecklistScreen() }
            composable(Route.FUEL) { FuelScreen(plan) }
            composable(Route.HISTORY) { HistoryScreen(onOpenRide = { nav.open(Route.detail(it)) }, onOpenData = { nav.open(Route.DATA) }) }
            composable(Route.CONDITIONS) { ConditionsScreen(onBack = nav::back, onPlace = { nav.open(Route.PLACE) }) }
            composable(Route.COT) { CotScreen(plan, onBack = nav::back, onPlace = { nav.open(Route.PLACE) }) }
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
                    onPlace = { nav.open(Route.PLACE) },
                    onData = { nav.open(Route.DATA) },
                )
            }
            composable(Route.COACH) {
                CoachScreen(
                    onBack = nav::back,
                    onUse = { time ->
                        plan.usePlan(time)
                        nav.open(Route.COT)
                    },
                    onPace = { nav.open(Route.PACE) },
                )
            }
            composable(Route.START) { StartScreen(onBack = nav::back) }
            composable(Route.PACE) { PaceScreen(onBack = nav::back) }
            composable(Route.PLACE) { PlaceScreen(onBack = nav::back) }
            composable(Route.MAINTENANCE) { MaintenanceScreen(onBack = nav::back) }
            composable(Route.DATA) { RideDataScreen(onBack = nav::back, onRestored = plan::reload) }
            composable(Route.ROUTES) { RoutesScreen(onBack = nav::back, onOpen = { nav.open(Route.route(it)) }) }
            composable(Route.ROUTE, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                RouteDetailScreen(
                    id = entry.arguments?.getLong("id") ?: 0L,
                    onBack = nav::back,
                    onUse = { km ->
                        plan.useDistance(km)
                        nav.popBackStack(Route.TODAY, inclusive = false)
                        nav.openTab(Route.FUEL)
                    },
                    onCoach = { nav.open(Route.COACH) },
                    onPace = { nav.open(Route.PACE) },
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
    // Di huruf HP terbesar, label dibatasi 1,2x supaya empat tab tetap muat tanpa patah di tengah kata
    val labelStyle = MaterialTheme.typography.labelMedium.let { style ->
        val scale = LocalDensity.current.fontScale
        style.copy(fontSize = style.fontSize * (scale.coerceAtMost(1.2f) / scale))
    }
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab.route == currentRoute,
                onClick = { onOpen(tab.route) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(tab.label, style = labelStyle, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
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
