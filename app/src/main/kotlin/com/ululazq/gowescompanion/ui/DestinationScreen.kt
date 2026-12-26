package com.ululazq.gowescompanion.ui

import android.net.ConnectivityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.RoadDownload
import com.ululazq.gowescompanion.data.RouteResult
import com.ululazq.gowescompanion.domain.FoundSpot
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.KontrolNetral
import java.io.IOException
import kotlin.math.ceil
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONException

private const val MAX_KM = 250.0
private const val MAP_SPOT = "Titik di peta"

sealed interface PlanStep {
    data object Idle : PlanStep
    data object Locating : PlanStep
    data object Calculating : PlanStep
    data class NeedsData(val tiles: Set<String>, val bytes: Long) : PlanStep
    data class Downloading(val tiles: Set<String>) : PlanStep
    data class Failed(val message: String, val locationOff: Boolean = false) : PlanStep
    data class Done(val routeId: Long) : PlanStep
}

data class TripPlan(
    val name: String? = null,
    val destination: GeoPoint? = null,
    val fromPhone: Boolean = true,
    val start: GeoPoint? = null,
    val quiet: Boolean = false,
    /** Diisi saat tujuan dipilih dari hasil cari, supaya peta bergeser ke sana. */
    val focus: GeoPoint? = null,
    val step: PlanStep = PlanStep.Idle,
) {
    val busy get() = step is PlanStep.Locating || step is PlanStep.Calculating || step is PlanStep.Downloading
}

sealed interface SpotSearchState {
    data object Idle : SpotSearchState
    data object Loading : SpotSearchState
    data object Failed : SpotSearchState
    data class Done(val query: String, val spots: List<FoundSpot>) : SpotSearchState
}

class DestinationViewModel(private val container: AppContainer) : ViewModel() {
    private val _plan = MutableStateFlow(TripPlan())
    val plan = _plan.asStateFlow()
    private val _search = MutableStateFlow<SpotSearchState>(SpotSearchState.Idle)
    val search = _search.asStateFlow()
    val download = container.roads.download
    val camera = container.settings.settings.map { MapCamera(it.place.latitude, it.place.longitude, 11.0) }.loadableIn(this)
    private var working: Job? = null
    private var searching: Job? = null

    init {
        viewModelScope.launch {
            container.roads.download.collect { state ->
                val step = _plan.value.step
                if (step !is PlanStep.Downloading) return@collect
                when (state) {
                    RoadDownload.Idle -> build()
                    is RoadDownload.Running -> Unit
                    is RoadDownload.Failed -> _plan.update { it.copy(step = PlanStep.Failed(failureText(state.reason))) }
                }
            }
        }
    }

    fun find(query: String) {
        searching?.cancel()
        _search.value = SpotSearchState.Loading
        searching = viewModelScope.launch {
            _search.value = try {
                SpotSearchState.Done(query.trim(), container.spots.find(query, container.settings.settings.first().place))
            } catch (_: IOException) {
                SpotSearchState.Failed
            } catch (_: JSONException) {
                SpotSearchState.Failed
            }
        }
    }

    fun closeSearch() {
        searching?.cancel()
        _search.value = SpotSearchState.Idle
    }

    fun choose(spot: FoundSpot) {
        closeSearch()
        change { it.copy(name = spot.name, destination = spot.point, focus = spot.point) }
    }

    fun tapMap(point: GeoPoint) = change {
        if (!it.fromPhone && it.destination != null && it.start == null) it.copy(start = point)
        else it.copy(name = MAP_SPOT, destination = point, focus = null)
    }

    fun setFromPhone(on: Boolean) = change { it.copy(fromPhone = on, start = null) }
    fun setQuiet(on: Boolean) = change { it.copy(quiet = on) }

    private fun change(transform: (TripPlan) -> TripPlan) {
        if (_plan.value.busy) return
        _plan.update { transform(it).copy(step = PlanStep.Idle) }
    }

    fun build() {
        val asked = _plan.value
        val destination = asked.destination ?: return
        working?.cancel()
        working = viewModelScope.launch {
            val from = if (asked.fromPhone) {
                step(PlanStep.Locating)
                container.position.find() ?: return@launch step(noPosition())
            } else {
                asked.start ?: return@launch step(PlanStep.Failed("Ketuk titik berangkatnya di peta dulu."))
            }
            if (RouteMath.distanceKm(from, destination) > MAX_KM) {
                return@launch step(PlanStep.Failed("Tujuannya lebih dari ${MAX_KM.toInt()} km. Pilih yang lebih dekat, lalu sambung dari sana."))
            }
            step(PlanStep.Calculating)
            var result = container.router.route(from, destination, asked.quiet)
            if (result is RouteResult.NeedsData) {
                val bytes = try {
                    container.roads.sizeOf(result.tiles)
                } catch (_: IOException) {
                    return@launch step(PlanStep.Failed("Data jalan daerah ini belum ada di HP, dan mengunduhnya butuh internet."))
                }
                if (bytes > 0) return@launch step(PlanStep.NeedsData(result.tiles, bytes))
                // Yang kurang ternyata laut semua
                result = container.router.route(from, destination, asked.quiet)
            }
            when (result) {
                is RouteResult.Found ->
                    step(PlanStep.Done(container.routes.save("Ke ${asked.name ?: MAP_SPOT}", result.path, destination, asked.quiet)))
                is RouteResult.NeedsData, RouteResult.NoRoad ->
                    step(PlanStep.Failed("Tidak ada jalan sepeda yang menyambung ke sana. Coba tujuan lain di dekatnya."))
                RouteResult.FarFromRoad -> step(PlanStep.Failed("Titik berangkat atau tujuannya terlalu jauh dari jalan. Pilih titik di jalan."))
            }
        }
    }

    private fun noPosition() =
        if (container.position.turnedOn()) PlanStep.Failed("Posisi HP belum ketemu. Coba di tempat terbuka, atau pilih titik berangkat di peta.")
        else PlanStep.Failed("Lokasi di HP sedang mati.", locationOff = true)

    private fun step(step: PlanStep) = _plan.update { it.copy(step = step) }

    fun download(tiles: Set<String>) {
        container.roads.download(tiles)
        step(PlanStep.Downloading(tiles))
    }

    fun cancel() {
        working?.cancel()
        if (_plan.value.step is PlanStep.Downloading) {
            step(PlanStep.Idle)
            container.roads.cancel()
        }
        step(PlanStep.Idle)
    }

    fun opened() = step(PlanStep.Idle)
}

fun failureText(reason: RoadDownload.Reason): String = when (reason) {
    RoadDownload.Reason.OFFLINE -> "Unduhan terputus. Cek internet, lalu coba lagi. Yang sudah terunduh tidak diulang."
    RoadDownload.Reason.NO_SPACE -> "Penyimpanan HP tidak cukup. Kosongkan sedikit, lalu coba lagi."
}

fun formatMegabytes(bytes: Long): String = "${ceil(bytes / 1e6).toInt()} MB"

@Composable
fun DestinationScreen(onBack: () -> Unit, onRoute: (Long) -> Unit) {
    val viewModel = appViewModel { DestinationViewModel(it) }
    val camera by viewModel.camera.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    // Diukur dari layar, bukan dari sisa ruang, karena keyboard membuat sisa ruangnya ikut lebih lebar dari tinggi
    val sideways = windowSize().let { it.width > it.height }
    val field = @Composable { SpotField(query, { query = it }, search, { viewModel.find(query) }, viewModel::closeSearch) }
    LaunchedEffect(plan.step) {
        (plan.step as? PlanStep.Done)?.let {
            viewModel.opened()
            onRoute(it.routeId)
        }
    }
    AppScaffold("Ke mana?", onBack = onBack) { padding ->
        LoadableContent(camera, padding) { place ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(padding).imePadding()) {
                val panelMax = maxHeight * 0.6f
                val map: @Composable (Modifier) -> Unit = { modifier ->
                    Box(modifier) {
                        StreetMap(place, plan.start, plan.destination, plan.focus, viewModel::tapMap, Modifier.fillMaxSize())
                        if (search != SpotSearchState.Idle) SpotResults(search, viewModel::choose)
                    }
                }
                if (sideways) {
                    Row {
                        map(Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            field()
                            TripPanel(plan, viewModel)
                        }
                    }
                } else {
                    Column {
                        field()
                        map(Modifier.weight(1f).fillMaxWidth())
                        Column(Modifier.heightIn(max = panelMax).verticalScroll(rememberScrollState())) { TripPanel(plan, viewModel) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotField(query: String, onChange: (String) -> Unit, search: SpotSearchState, onSearch: () -> Unit, onClose: () -> Unit) {
    val focus = LocalFocusManager.current
    val submit = {
        if (query.trim().length >= 2) {
            focus.clearFocus()
            onSearch()
        }
    }
    Column(Modifier.padding(start = Jarak.m, end = Jarak.m, bottom = Jarak.s)) {
        KontrolNetral {
            OutlinedTextField(
                value = query,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Nama tempat atau jalan") },
                singleLine = true,
                trailingIcon = {
                    if (search == SpotSearchState.Idle) TextAction("Cari", submit, enabled = query.trim().length >= 2)
                    else TextAction("Tutup", onClose)
                },
                textStyle = MaterialTheme.typography.titleMedium,
                shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
            )
        }
    }
}

@Composable
private fun SpotResults(search: SpotSearchState, onChoose: (FoundSpot) -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Jarak.m)) {
            when (search) {
                SpotSearchState.Idle -> Unit
                SpotSearchState.Loading -> BodyText("Mencari tempat...")
                SpotSearchState.Failed -> BodyText("Tidak bisa mencari. Cek internet, lalu coba lagi.")
                is SpotSearchState.Done ->
                    if (search.spots.isEmpty()) {
                        BodyText("\"${search.query}\" tidak ketemu. Coba nama lain, atau tutup lalu ketuk peta.")
                    } else {
                        GroupCard(Modifier.padding(bottom = Jarak.m)) {
                            search.spots.forEachIndexed { i, spot ->
                                if (i > 0) RowDivider()
                                LinkRow(spot.name, spot.detail.ifEmpty { "Indonesia" }, { onChoose(spot) })
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun TripPanel(plan: TripPlan, viewModel: DestinationViewModel) {
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(Jarak.m),
        verticalArrangement = Arrangement.spacedBy(Jarak.sm),
    ) {
        if (plan.destination == null) {
            Text("Ketuk tujuanmu di peta, atau cari namanya.", style = MaterialTheme.typography.titleMedium)
            return@Column
        }
        Text(
            plan.name ?: MAP_SPOT, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (!plan.busy) {
            val from = if (plan.fromPhone) "Dari posisi HP" else "Dari titik di peta"
            MoreInfo("$from, ${if (plan.quiet) "jalan sepi" else "jalan biasa"}") {
                Text("Berangkat dari", style = MaterialTheme.typography.titleSmall)
                ChoiceRow(listOf(true, false), plan.fromPhone, { if (it) "Posisi HP" else "Titik di peta" }, viewModel::setFromPhone)
                Text("Pilih jalan", style = MaterialTheme.typography.titleSmall)
                ChoiceRow(listOf(false, true), plan.quiet, { if (it) "Lebih sepi" else "Biasa" }, viewModel::setQuiet)
            }
        }
        StepContent(plan, viewModel)
    }
}

@Composable
private fun StepContent(plan: TripPlan, viewModel: DestinationViewModel) {
    val context = LocalContext.current
    val gps = rememberGpsToggle { viewModel.build() }
    val build = { if (plan.fromPhone) gps.set(true) else viewModel.build() }
    when (val step = plan.step) {
        PlanStep.Idle, is PlanStep.Done -> {
            if (!plan.fromPhone && plan.start == null) BodyText("Ketuk titik berangkatnya di peta.")
            else PrimaryButton("Buat rute", build)
            if (gps.denied) GpsDenied()
        }
        PlanStep.Locating -> Waiting("Mencari posisi HP. Lebih cepat di tempat terbuka.", viewModel::cancel)
        PlanStep.Calculating -> Waiting("Menghitung rute...", viewModel::cancel)
        is PlanStep.NeedsData -> {
            val metered = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
            BodyText(
                "Data jalan daerah ini belum ada di HP. Cukup diunduh sekali, setelah itu rute dihitung tanpa internet." +
                    if (metered) " Sekarang kamu memakai kuota data." else "",
            )
            PrimaryButton("Unduh ${formatMegabytes(step.bytes)}", { viewModel.download(step.tiles) })
        }
        is PlanStep.Downloading -> DownloadProgress(viewModel)
        is PlanStep.Failed -> {
            ErrorText(step.message)
            if (step.locationOff) SecondaryButton("Nyalakan lokasi HP", context::openLocationSettings)
            PrimaryButton("Coba lagi", build)
        }
    }
}

@Composable
private fun DownloadProgress(viewModel: DestinationViewModel) {
    val state by viewModel.download.collectAsStateWithLifecycle()
    RoadProgress(state)
    Waiting("Biarkan app terbuka sampai selesai.", viewModel::cancel)
}

@Composable
fun RoadProgress(state: RoadDownload) {
    val running = state as? RoadDownload.Running ?: return
    val total = running.totalBytes
    Text(
        if (total == 0L) "Menghubungi server..." else "Mengunduh ${formatMegabytes(running.doneBytes)} dari ${formatMegabytes(total)}",
        style = MaterialTheme.typography.titleMedium,
    )
    KontrolNetral {
        LinearProgressIndicator(
            progress = { if (total == 0L) 0f else (running.doneBytes.toFloat() / total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 6.dp),
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun Waiting(text: String, onCancel: () -> Unit) {
    BodyText(text)
    SecondaryButton("Batal", onCancel)
}
