package com.ululazq.gowescompanion.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.OfflineMap
import com.ululazq.gowescompanion.data.RouteRepository
import com.ululazq.gowescompanion.data.SavedRoute
import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.GuideLine
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

sealed interface RouteImport {
    data object Idle : RouteImport
    data object Reading : RouteImport
    data class Done(val id: Long) : RouteImport
    data class Failed(val message: String) : RouteImport
}

class RoutesViewModel(private val repository: RouteRepository) : ViewModel() {
    val routes = repository.routes.loadableIn(this)

    private val _importState = MutableStateFlow<RouteImport>(RouteImport.Idle)
    val importState = _importState.asStateFlow()

    fun import(uri: Uri) {
        _importState.value = RouteImport.Reading
        viewModelScope.launch {
            _importState.value = try {
                repository.import(uri)?.let(RouteImport::Done)
                    ?: RouteImport.Failed("File itu bukan GPX yang berisi jalur. Pilih file berakhiran .gpx.")
            } catch (_: IOException) {
                RouteImport.Failed(CANNOT_OPEN_FILE)
            } catch (_: SecurityException) {
                RouteImport.Failed(CANNOT_OPEN_FILE)
            }
        }
    }

    fun opened() { _importState.value = RouteImport.Idle }
}

@Composable
fun RoutesScreen(onOpen: (Long) -> Unit, onPlan: () -> Unit) {
    val viewModel = appViewModel { RoutesViewModel(it.routes) }
    val state by viewModel.routes.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    // Tipe file GPX berbeda-beda tergantung aplikasi asalnya, jadi semua file ditampilkan
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::import) }

    LaunchedEffect(importState) {
        (importState as? RouteImport.Done)?.let {
            viewModel.opened()
            onOpen(it.id)
        }
    }
    val reading = importState == RouteImport.Reading
    val pick = { picker.launch(arrayOf("*/*")) }
    val hasRoutes = (state as? Loadable.Ready)?.data?.isNotEmpty() == true
    AppScaffold(
        "Rute",
        actions = {
            if (hasRoutes) {
                IconButton(onClick = pick, enabled = !reading) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = "Impor file GPX")
                }
            }
        },
    ) { padding ->
        LoadableContent(state, padding) { routes ->
            ScreenColumn(padding) {
                (importState as? RouteImport.Failed)?.let { ErrorText(it.message) }
                if (reading) BodyText("Membaca file...")
                if (routes.isEmpty()) BodyText("Belum ada rute. Buat dari peta atau link Google Maps, atau ambil file GPX dari Strava, Komoot, atau Garmin Connect.")
                PrimaryButton("Buat rute baru", onPlan)
                if (routes.isEmpty()) SecondaryButton("Impor file GPX", pick, enabled = !reading)
                routes.forEach { route ->
                    JourneyCard(route.name, route.points, { onOpen(route.id) }) {
                        CardStat("Jarak", formatNumber(route.distanceKm), "km")
                        route.gainM?.let { CardStat("Tanjakan", "$it", "m") }
                    }
                }
            }
        }
    }
}

/** Sama dengan dua desimal yang tampil di Pelatih. Kalau beda, mengubah COT di sana dianggap mengganti rute. */
private fun roundedGoal(km: Double): Double = (km * 100).roundToInt() / 100.0

const val CANNOT_OPEN_FILE = "File itu tidak bisa dibuka. Salin dulu ke penyimpanan HP, lalu coba lagi."

@Composable
fun ErrorText(text: String, modifier: Modifier = Modifier) {
    StatusText(Nada.BAHAYA, text, modifier.semantics { liveRegion = LiveRegionMode.Polite }, MaterialTheme.typography.titleMedium)
}

/** [chosen] berarti rute ini dipandu di ride berikutnya. */
data class RouteDetailUi(val route: SavedRoute?, val speedKmh: Double, val chosen: Boolean)

sealed interface RoutePreview {
    /** Peta daerahnya belum ada di HP, jadi hanya garisnya yang digambar. */
    data object Shape : RoutePreview
    data class OnMap(val offline: OfflineMap, val line: List<GeoPoint>, val stops: List<MapStop>) : RoutePreview
}

/** Garisnya tampil dulu. Tempat berhentinya menyusul, karena rencana rute ratusan km butuh beberapa detik. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun routePreview(container: AppContainer, id: Long): Flow<RoutePreview> = combine(
    container.routes.observe(id).filterNotNull().map { it.line.ifEmpty { it.points } }.distinctUntilChanged(), container.offline.map,
) { line, map -> line to map }.transformLatest { (text, map) ->
    val line = RouteMath.decode(text)
    if (line.size < 2 || !line.all { map.covers(it.lat, it.lon) }) return@transformLatest emit(RoutePreview.Shape)
    emit(RoutePreview.OnMap(map, line, emptyList()))
    emitAll(ridePlan(container, id, flowOf(null)).map { RoutePreview.OnMap(map, line, it?.stops.orEmpty()) })
}.distinctUntilChanged().flowOn(Dispatchers.Default)

class RouteDetailViewModel(
    private val id: Long,
    private val container: AppContainer,
) : ViewModel() {
    private val repository = container.routes
    private val settings = container.settings
    private val rides = container.rideController
    val info = routeInfo(container, repository.observe(id)).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val download = container.offline.download
    val preview = routePreview(container, id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { container.offline.refresh() }
        container.receiverScope.launch { container.autoConditions.refresh() }
    }

    fun downloadSpots() = container.offline.downloadSpots()

    val ui = combine(repository.observe(id), settings.settings) { route, s ->
        RouteDetailUi(route, s.speedKmh, s.rideRouteId == id)
    }.loadableIn(this)

    fun follow(onDone: (Boolean) -> Unit) { viewModelScope.launch { onDone(rides.followRoute(id)) } }

    fun unfollow() { viewModelScope.launch { settings.update { it.copy(rideRouteId = null) } } }

    fun setAsGoal(route: SavedRoute, onDone: () -> Unit) {
        viewModelScope.launch {
            settings.update { it.copy(goalKm = roundedGoal(route.distanceKm), goalGainM = route.gainM, goalRouteId = route.id) }
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            repository.delete(id)
            onDone()
        }
    }
}

/** [onFollow] menerima true kalau ada ride berjalan yang langsung dipandu. */
@Composable
fun RouteDetailScreen(
    id: Long, onBack: () -> Unit, onFollow: (Boolean) -> Unit, onUse: (Double) -> Unit, onCoach: () -> Unit, onPace: () -> Unit,
    onPlan: () -> Unit, onMap: () -> Unit,
) {
    val viewModel = appViewModel { RouteDetailViewModel(id, it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val info by viewModel.info.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    val preview by viewModel.preview.collectAsStateWithLifecycle()
    var askDelete by rememberSaveable { mutableStateOf(false) }
    AppScaffold(
        "Detail rute",
        onBack = onBack,
        actions = {
            IconButton(onClick = { askDelete = true }) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = "Hapus rute")
            }
        },
    ) { padding ->
        LoadableContent(state, padding) { ui ->
            val route = ui.route
            if (route == null) CenterMessage("Rute ini sudah dihapus.", padding)
            else ScreenColumn(padding) {
                RouteContent(
                    route, ui.speedKmh, onUse,
                    map = { RoutePicture(route, preview, onMap) },
                    more = {
                        GroupCard { LinkRow("Rencana lengkap", "Jam lewat, istirahat, sholat, makan, elevasi, dan bekal", onPlan) }
                        info?.wind?.let { RouteWindInfo(it) }
                        info?.let { RouteStopsInfo(it.stops, download, viewModel::downloadSpots) }
                    },
                    follow = { FollowRoute(route, ui.chosen, { viewModel.follow(onFollow) }, viewModel::unfollow) },
                    onCoach = { viewModel.setAsGoal(route, onCoach) },
                    onPace = { viewModel.setAsGoal(route, onPace) },
                )
            }
        }
    }
    if (askDelete) {
        ConfirmDialog(
            title = "Hapus rute ini?",
            text = "Rute hilang dari app. Kalau asalnya file GPX, filenya tidak ikut terhapus.",
            confirm = "Hapus rute",
            onConfirm = { askDelete = false; viewModel.delete(onBack) },
            onDismiss = { askDelete = false },
        )
    }
}

@Composable
private fun RouteContent(
    route: SavedRoute, speedKmh: Double, onUse: (Double) -> Unit, map: @Composable () -> Unit, more: @Composable () -> Unit,
    follow: @Composable () -> Unit,
    onCoach: () -> Unit, onPace: () -> Unit,
) {
    val km = formatNumber(route.distanceKm)
    val minutes = CarbCalculator.plannedMinutes(null, route.distanceKm, speedKmh)
    Text(route.name, style = MaterialTheme.typography.titleLarge)
    StatRow {
        Stat("Jarak", km, Modifier.weight(1f), unit = "km")
        Stat("Total tanjakan", route.gainM?.toString() ?: "-", Modifier.weight(1f), unit = route.gainM?.let { "m" })
        Stat("Titik tertinggi", route.highestM?.toString() ?: "-", Modifier.weight(1f), unit = route.highestM?.let { "m" })
    }
    map()
    if (minutes != null) {
        BodyText("Sekitar ${formatMinutes(minutes)} di ${formatNumber(speedKmh)} km/jam. Tanjakan dan istirahat belum dihitung.")
    }
    follow()
    more()
    SecondaryButton("Pakai jarak ini untuk bekal", { onUse(route.distanceKm) }, enabled = minutes != null)
    if (minutes == null) BodyText("Perkiraan durasinya lebih dari 12 jam, di luar batas kalkulator bekal.")
    SecondaryButton("Hitung COT rute ini", onCoach)
    SecondaryButton("Target waktu per titik", onPace)
}

@Composable
private fun RoutePicture(route: SavedRoute, preview: RoutePreview?, onOpen: () -> Unit) {
    val points = remember(route.points) { RouteMath.decode(route.points) }
    if (points.size < 2) return
    val description = "Rute ${route.name}, ${formatNumber(route.distanceKm)} km"
    Box {
        when (preview) {
            null -> Surface(Modifier.fillMaxWidth().height(300.dp), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {}
            RoutePreview.Shape -> RouteMap(points, description, Modifier.clip(MaterialTheme.shapes.large).clickable(onClickLabel = "Buka peta", onClick = onOpen))
            is RoutePreview.OnMap -> RoutePreviewMap(preview.offline, preview.line, preview.stops, description, onOpen)
        }
        Surface(Modifier.align(Alignment.TopStart).padding(Jarak.sm), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
            TextAction("Buka peta", onOpen)
        }
    }
}

@Composable
private fun FollowRoute(route: SavedRoute, chosen: Boolean, onFollow: () -> Unit, onUnfollow: () -> Unit) {
    if (route.line.isEmpty()) {
        BodyText("Rute ini disimpan sebelum app bisa memandu. Impor lagi file GPX-nya supaya bisa diikuti.")
        return
    }
    val gps = rememberGpsToggle { onFollow() }
    val turns = remember(route.turns) { GuideLine.decodeTurns(route.turns).size }
    if (chosen) {
        StatusText(Nada.AMAN, "Dipandu begitu kamu tekan Mulai Ride", style = MaterialTheme.typography.titleMedium)
        SecondaryButton("Batal ikuti rute", onUnfollow)
    } else {
        PrimaryButton("Ikuti rute ini", { gps.set(true) })
        if (gps.denied) GpsDenied()
    }
    MoreInfo(if (turns == 0) "Tidak ada belokan" else "Ada $turns petunjuk belok") {
        BodyText(
            when {
                route.rejoin -> "Belokannya dari data jalan OpenStreetMap. Kalau kamu keluar rute, app mencari jalan kembali ke rute ini."
                route.destLat != null -> "Belokannya dari data jalan OpenStreetMap. Kalau kamu keluar rute, app menghitung rute baru sendiri."
                else -> "Belokannya ditebak dari bentuk jalur GPX, jadi bisa kurang pas di jalan berkelok dan simpang yang rapat."
            },
        )
        BodyText("Tetap ikuti rambu. App tidak tahu jalan yang sedang ditutup atau berubah arah.")
    }
}
