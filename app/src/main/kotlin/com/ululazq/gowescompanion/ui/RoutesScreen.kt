package com.ululazq.gowescompanion.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.RouteRepository
import com.ululazq.gowescompanion.data.SavedRoute
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.RouteMath
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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
fun RoutesScreen(onOpen: (Long) -> Unit) {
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
                if (routes.isEmpty()) {
                    BodyText("Belum ada rute tersimpan. Ambil file GPX dari Strava, Komoot, atau Garmin Connect.")
                    PrimaryButton("Impor file GPX", pick, enabled = !reading)
                }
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

data class RouteDetailUi(val route: SavedRoute?, val speedKmh: Double)

class RouteDetailViewModel(
    private val id: Long,
    private val repository: RouteRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    val ui = combine(repository.observe(id), settings.settings) { route, s -> RouteDetailUi(route, s.speedKmh) }.loadableIn(this)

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

@Composable
fun RouteDetailScreen(id: Long, onBack: () -> Unit, onUse: (Double) -> Unit, onCoach: () -> Unit, onPace: () -> Unit) {
    val viewModel = appViewModel { RouteDetailViewModel(id, it.routes, it.settings) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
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
                    onCoach = { viewModel.setAsGoal(route, onCoach) },
                    onPace = { viewModel.setAsGoal(route, onPace) },
                )
            }
        }
    }
    if (askDelete) {
        ConfirmDialog(
            title = "Hapus rute ini?",
            text = "Rute hilang dari app. File GPX aslinya tidak ikut terhapus.",
            confirm = "Hapus rute",
            onConfirm = { askDelete = false; viewModel.delete(onBack) },
            onDismiss = { askDelete = false },
        )
    }
}

@Composable
private fun RouteContent(route: SavedRoute, speedKmh: Double, onUse: (Double) -> Unit, onCoach: () -> Unit, onPace: () -> Unit) {
    val points = remember(route.points) { RouteMath.decode(route.points) }
    val km = formatNumber(route.distanceKm)
    val minutes = CarbCalculator.plannedMinutes(null, route.distanceKm, speedKmh)
    Text(route.name, style = MaterialTheme.typography.titleLarge)
    StatRow {
        Stat("Jarak", km, Modifier.weight(1f), unit = "km")
        Stat("Total tanjakan", route.gainM?.toString() ?: "-", Modifier.weight(1f), unit = route.gainM?.let { "m" })
        Stat("Titik tertinggi", route.highestM?.toString() ?: "-", Modifier.weight(1f), unit = route.highestM?.let { "m" })
    }
    if (points.size >= 2) RouteMap(points, "Bentuk rute ${route.name}, $km km")
    if (minutes != null) {
        BodyText("Sekitar ${formatMinutes(minutes)} di ${formatNumber(speedKmh)} km/jam. Tanjakan dan istirahat belum dihitung.")
    }
    PrimaryButton("Pakai jarak ini untuk bekal", { onUse(route.distanceKm) }, enabled = minutes != null)
    if (minutes == null) BodyText("Perkiraan durasinya lebih dari 12 jam, di luar batas kalkulator bekal.")
    SecondaryButton("Hitung COT rute ini", onCoach)
    SecondaryButton("Target waktu per titik", onPace)
}
