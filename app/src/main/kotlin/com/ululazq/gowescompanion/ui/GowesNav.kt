package com.ululazq.gowescompanion.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.R
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private const val NO_DAY = -1L

private object Route {
    const val TODAY = "today"
    const val CHECKLIST = "checklist"
    const val FUEL = "fuel"
    const val HISTORY = "history"
    const val MORE = "more"
    const val CONDITIONS = "conditions"
    const val COT = "cot"
    const val RIDE = "ride"
    const val SETTINGS = "settings"
    const val BAND = "band"
    const val BAND_REPLY = "band-reply"
    const val HEART = "heart"
    const val ZONES = "zones"
    const val MAINTENANCE = "maintenance"
    const val DATA = "data"
    const val ROUTES = "routes"
    const val ROUTE = "route/{id}"
    const val ROUTE_PLAN = "route-plan/{id}"
    const val ROUTE_MAP = "route-map/{id}?day={day}"
    const val DESTINATION = "destination"
    const val OFFLINE = "offline"
    const val PLACE = "place"
    const val COACH = "coach"
    const val START = "start"
    const val PACE = "pace"
    const val DETAIL = "detail/{id}"
    fun route(id: Long) = "route/$id"
    fun routePlan(id: Long) = "route-plan/$id"
    fun routeMap(id: Long, day: LocalDate? = null) = "route-map/$id?day=${day?.toEpochDay() ?: NO_DAY}"
    fun detail(id: Long) = "detail/$id"
}

private enum class Tab(val route: String, val label: String, @param:DrawableRes val icon: Int) {
    TODAY(Route.TODAY, "Hari Ini", R.drawable.ic_directions_bike),
    ROUTES(Route.ROUTES, "Rute", R.drawable.ic_route),
    HISTORY(Route.HISTORY, "Riwayat", R.drawable.ic_history),
    MORE(Route.MORE, "Lainnya", R.drawable.ic_menu),
}

class NavViewModel(container: AppContainer) : ViewModel() {
    val ride = container.rideController.active.loadableIn(this)
    val bikeDue = container.bike.state.map { it.due.isNotEmpty() }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}

/** [openRideId] diisi saat app dibuka dari notifikasi "Ride selesai", [startRequested] dari tombol di widget, [shared] dari tombol Bagikan app lain. */
@Composable
fun GowesNav(
    openRideId: Long?, onRideOpened: () -> Unit, startRequested: Boolean, onStartHandled: () -> Unit, shared: String?, onSharedHandled: () -> Unit,
) {
    val nav = rememberNavController()
    val plan = appViewModel { PlanViewModel(it.settings, it.checklist) }
    val status = appViewModel { NavViewModel(it) }
    val bikeDue by status.bikeDue.collectAsStateWithLifecycle()
    val currentRoute = nav.currentBackStackEntryAsState().value?.destination?.route

    ShowActiveRide(nav, status)
    LaunchedEffect(shared) { if (shared != null) nav.open(Route.DESTINATION) }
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
        bottomBar = { if (Tab.entries.any { it.route == currentRoute }) TabBar(currentRoute, bikeDue, nav::openTab) },
    ) { padding ->
        NavHost(nav, startDestination = Route.TODAY, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable(Route.TODAY) {
                TodayScreen(
                    TodayNav(
                        conditions = { nav.open(Route.CONDITIONS) },
                        cot = { nav.open(Route.COT) },
                        checklist = { nav.open(Route.CHECKLIST) },
                        fuel = { nav.open(Route.FUEL) },
                        settings = { nav.open(Route.SETTINGS) },
                        ride = { nav.open(Route.RIDE) },
                        start = { nav.open(Route.START) },
                        pace = { nav.open(Route.PACE) },
                        route = { nav.open(Route.route(it)) },
                    ),
                    startRequested = startRequested,
                    onStartHandled = onStartHandled,
                )
            }
            composable(Route.CHECKLIST) { ChecklistScreen(onBack = nav::back) }
            composable(Route.FUEL) { FuelScreen(plan, onBack = nav::back) }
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
                    onOffline = { nav.open(Route.OFFLINE) },
                )
            }
            composable(Route.SETTINGS) {
                SettingsScreen(onBack = nav::back, onPlace = { nav.open(Route.PLACE) })
            }
            composable(Route.MORE) {
                MoreScreen(
                    MoreNav(
                        coach = { nav.open(Route.COACH) },
                        maintenance = { nav.open(Route.MAINTENANCE) },
                        zones = { nav.open(Route.ZONES) },
                        band = { nav.open(Route.BAND) },
                        offline = { nav.open(Route.OFFLINE) },
                        data = { nav.open(Route.DATA) },
                        settings = { nav.open(Route.SETTINGS) },
                    ),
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
            composable(Route.ROUTES) {
                RoutesScreen(onOpen = { nav.open(Route.route(it)) }, onPlan = { nav.open(Route.DESTINATION) })
            }
            composable(Route.DESTINATION) {
                DestinationScreen(
                    shared, onSharedHandled,
                    onBack = nav::back,
                    // Kembali dari hasilnya membuka pilihan tadi, supaya bisa dibuat ulang dengan jarak atau arah lain
                    onRoute = { nav.open(Route.route(it)) },
                )
            }
            composable(Route.OFFLINE) { OfflineScreen(onBack = nav::back) }
            composable(Route.ROUTE, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                RouteDetailScreen(
                    id = entry.arguments?.getLong("id") ?: 0L,
                    onBack = nav::back,
                    onFollow = { riding ->
                        nav.popBackStack(Route.TODAY, inclusive = false)
                        if (riding) nav.open(Route.RIDE)
                    },
                    onUse = { km ->
                        plan.useDistance(km)
                        nav.popBackStack(Route.TODAY, inclusive = false)
                        nav.open(Route.FUEL)
                    },
                    onCoach = { nav.open(Route.COACH) },
                    onPace = { nav.open(Route.PACE) },
                    onPlan = { entry.arguments?.getLong("id")?.let { nav.open(Route.routePlan(it)) } },
                    onMap = { entry.arguments?.getLong("id")?.let { nav.open(Route.routeMap(it)) } },
                )
            }
            composable(Route.ROUTE_PLAN, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                val id = entry.arguments?.getLong("id") ?: 0L
                RoutePlanScreen(id, onBack = nav::back, onMap = { nav.open(Route.routeMap(id, it)) })
            }
            composable(
                Route.ROUTE_MAP,
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("day") {
                        type = NavType.LongType
                        defaultValue = NO_DAY
                    },
                ),
            ) { entry ->
                val day = entry.arguments?.getLong("day")?.takeIf { it != NO_DAY }?.let(LocalDate::ofEpochDay)
                RouteMapScreen(entry.arguments?.getLong("id") ?: 0L, day, onBack = nav::back)
            }
            composable(Route.BAND) { BandHelpScreen(onBack = nav::back, onReplyTest = { nav.open(Route.BAND_REPLY) }, onHeart = { nav.open(Route.HEART) }) }
            composable(Route.BAND_REPLY) { BandReplyScreen(onBack = nav::back) }
            composable(Route.HEART) { HeartScreen(onBack = nav::back) }
            composable(Route.ZONES) { HrZonesScreen(onBack = nav::back, onHeart = { nav.open(Route.HEART) }) }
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
private fun ShowActiveRide(nav: NavHostController, viewModel: NavViewModel) {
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
private fun TabBar(currentRoute: String?, bikeDue: Boolean, onOpen: (String) -> Unit) {
    // Di huruf HP terbesar, label dibatasi 1,2x supaya empat tab tetap muat tanpa patah di tengah kata
    val labelStyle = MaterialTheme.typography.labelMedium.let { style ->
        val scale = LocalDensity.current.fontScale
        style.copy(fontSize = style.fontSize * (scale.coerceAtMost(1.2f) / scale))
    }
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        Tab.entries.forEach { tab ->
            val due = bikeDue && tab == Tab.MORE
            NavigationBarItem(
                selected = tab.route == currentRoute,
                onClick = { onOpen(tab.route) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (due) Badge(containerColor = MaterialTheme.colorScheme.tertiary)
                        },
                    ) { Icon(painterResource(tab.icon), contentDescription = null) }
                },
                label = {
                    // Ikon di sini tidak dibacakan TalkBack, jadi arti tandanya ikut labelnya
                    val spoken = if (due) Modifier.semantics { contentDescription = "${tab.label}, ada perawatan yang sudah waktunya" } else Modifier
                    Text(tab.label, spoken, style = labelStyle, maxLines = 1)
                },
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
