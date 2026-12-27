package com.ululazq.gowescompanion.ui

import android.os.SystemClock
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Download
import com.ululazq.gowescompanion.data.RouteResult
import com.ululazq.gowescompanion.domain.FoundSpot
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.LoopDirection
import com.ululazq.gowescompanion.domain.LoopSearch
import com.ululazq.gowescompanion.domain.MapsLink
import com.ululazq.gowescompanion.domain.MapsTrip
import com.ululazq.gowescompanion.domain.RouteProgress
import com.ululazq.gowescompanion.domain.RoutedPath
import com.ululazq.gowescompanion.domain.lengthKm
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.KontrolNetral
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.json.JSONException

private const val MAX_KM = 1_000.0

/** Rute yang lebih jauh terlalu lama dihitung ulang di tengah ride, jadi yang dicari jalan kembali ke garisnya. */
private const val REROUTE_KM = 100.0
private const val MAP_SPOT = "Titik di peta"
private const val LINK_SPOT = "titik di link"
private const val MAX_QUERY = 100
private const val MAX_STOPS = 8
private const val LOOP_STEP_KM = 5
private val LoopKm = 10..200

data class Stop(val name: String, val point: GeoPoint)

/** Link Google Maps yang sedang atau gagal dibuka. */
data class LinkState(val link: String, val error: String? = null)

sealed interface PlanStep {
    data object Idle : PlanStep
    data object Locating : PlanStep
    data class Calculating(val share: Double = 0.0, val minutesLeft: Int? = null) : PlanStep
    data class NeedsData(val tiles: Set<String>, val bytes: Long) : PlanStep
    data class Downloading(val tiles: Set<String>) : PlanStep
    data class Failed(val message: String, val locationOff: Boolean = false) : PlanStep
    data class Done(val routeId: Long) : PlanStep
}

data class TripPlan(
    /** Rute memutar dari titik berangkat, tanpa tujuan. */
    val loop: Boolean = false,
    val loopKm: Int = 40,
    val direction: LoopDirection = LoopDirection.BEBAS,
    val name: String? = null,
    val destination: GeoPoint? = null,
    val stops: List<Stop> = emptyList(),
    /** Ketukan atau hasil cari berikutnya jadi titik lewat. */
    val addingStop: Boolean = false,
    val goBack: Boolean = false,
    val fromPhone: Boolean = true,
    val start: Stop? = null,
    val quiet: Boolean = false,
    /** Diisi saat tujuan dipilih dari hasil cari, supaya peta bergeser ke sana. */
    val focus: GeoPoint? = null,
    val link: LinkState? = null,
    val step: PlanStep = PlanStep.Idle,
) {
    val ready get() = (loop || destination != null) && (fromPhone || start != null)

    /** Rute yang harus melewati titik tertentu tidak boleh diganti jalan pintas ke tujuan. */
    val direct get() = !loop && !goBack && stops.isEmpty()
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
    val download = container.offline.download
    val offlineMap = container.offline.map.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val camera = container.settings.settings.map { MapCamera(it.place.latitude, it.place.longitude, 11.0) }.loadableIn(this)
    private var working: Job? = null
    private var searching: Job? = null

    init {
        viewModelScope.launch { container.offline.refresh() }
        viewModelScope.launch {
            container.offline.download.collect { state ->
                val step = _plan.value.step
                if (step !is PlanStep.Downloading) return@collect
                when (state) {
                    Download.Idle -> build()
                    is Download.Running -> Unit
                    is Download.Failed -> _plan.update { it.copy(step = PlanStep.Failed(failureText(state.reason))) }
                }
            }
        }
    }

    /** Isinya boleh nama tempat, link Google Maps, atau teks yang memuat link itu. */
    fun find(query: String) {
        val link = MapsLink.find(query)
        if (link != null) return openLink(link)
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

    fun openLink(link: String) {
        closeSearch()
        working?.cancel()
        _plan.value = TripPlan(link = LinkState(link))
        working = viewModelScope.launch {
            _plan.value = try {
                container.mapsLinks.open(link)?.let { planOf(it) } ?: failed(link, "Link itu tidak berisi tujuan. Bagikan rute atau tempat dari Google Maps.")
            } catch (_: IOException) {
                failed(link, "Link itu tidak bisa dibuka. Cek internet, lalu coba lagi.")
            } catch (_: JSONException) {
                failed(link, "Link itu tidak bisa dibuka sekarang. Coba lagi nanti.")
            }
        }
    }

    private fun failed(link: String, message: String) = TripPlan(link = LinkState(link, message))

    private suspend fun planOf(trip: MapsTrip): TripPlan {
        val near = container.settings.settings.first().place
        val places = (listOfNotNull(trip.start) + trip.stops + trip.destination).map { spot ->
            val name = spot.name?.substringBefore(',')?.trim()
            val point = spot.point ?: container.spots.find(spot.name.orEmpty(), near).firstOrNull()?.point
                ?: container.spots.find(name.orEmpty(), near).firstOrNull()?.point
                ?: return TripPlan(link = LinkState("", "$name di link itu tidak ketemu di peta. Cari sendiri tujuannya."))
            Stop(name ?: MAP_SPOT, point)
        }
        val start = if (trip.start == null) null else places.first().let { if (trip.start.name == null) it.copy(name = LINK_SPOT) else it }
        val destination = places.last()
        // Yang ditampilkan peta tujuannya, karena titik berangkat di link biasanya posisi HP
        return TripPlan(
            name = destination.name, destination = destination.point, stops = places.drop(if (start == null) 0 else 1).dropLast(1),
            fromPhone = start == null, start = start, focus = destination.point,
        )
    }

    fun closeSearch() {
        searching?.cancel()
        _search.value = SpotSearchState.Idle
    }

    fun choose(spot: FoundSpot) {
        closeSearch()
        change { it.pick(Stop(spot.name, spot.point)).copy(focus = spot.point) }
    }

    fun tapMap(point: GeoPoint) = change { it.pick(Stop(MAP_SPOT, point)).copy(focus = null) }

    private fun TripPlan.pick(spot: Stop) = when {
        loop -> copy(fromPhone = false, start = spot)
        addingStop -> copy(stops = stops + spot, addingStop = false)
        !fromPhone && destination != null && start == null -> copy(start = spot)
        else -> copy(name = spot.name, destination = spot.point)
    }

    fun setLoop(on: Boolean) = change { it.copy(loop = on, addingStop = false) }
    fun setLoopKm(km: Int) = change { it.copy(loopKm = km.coerceIn(LoopKm)) }
    fun setDirection(direction: LoopDirection) = change { it.copy(direction = direction) }
    fun setGoBack(on: Boolean) = change { it.copy(goBack = on) }
    fun addStop(on: Boolean) = change { it.copy(addingStop = on) }
    fun removeStop(index: Int) = change { plan -> plan.copy(stops = plan.stops.filterIndexed { i, _ -> i != index }) }
    fun setFromPhone(on: Boolean) = change { it.copy(fromPhone = on, start = null) }
    fun setQuiet(on: Boolean) = change { it.copy(quiet = on) }

    private fun change(transform: (TripPlan) -> TripPlan) {
        if (_plan.value.busy) return
        working?.cancel()
        _plan.update { transform(it).copy(step = PlanStep.Idle, link = null) }
    }

    fun build() {
        val asked = _plan.value
        if (!asked.loop && asked.destination == null) return
        working?.cancel()
        working = viewModelScope.launch {
            val from = if (asked.fromPhone) {
                step(PlanStep.Locating)
                container.position.find() ?: return@launch step(noPosition())
            } else {
                asked.start?.point ?: return@launch step(PlanStep.Failed("Ketuk titik berangkatnya di peta dulu."))
            }
            if (asked.straightKm(from) > MAX_KM) {
                return@launch step(PlanStep.Failed("Rutenya lebih dari ${MAX_KM.toInt()} km. Pilih yang lebih dekat, lalu sambung dari sana."))
            }
            step(PlanStep.Calculating())
            val started = SystemClock.elapsedRealtime()
            val job = coroutineContext.job
            val onProgress = { share: Double -> if (job.isActive) progress(asked, share, SystemClock.elapsedRealtime() - started) }
            var result = calculate(asked, from, onProgress)
            if (result is RouteResult.NeedsData) {
                val bytes = try {
                    container.offline.sizeOf(result.tiles)
                } catch (_: IOException) {
                    return@launch step(PlanStep.Failed("Data jalan daerah ini belum ada di HP, dan mengunduhnya butuh internet."))
                }
                if (bytes > 0) return@launch step(PlanStep.NeedsData(result.tiles, bytes))
                // Yang kurang ternyata laut semua
                result = calculate(asked, from, onProgress)
            }
            when (result) {
                is RouteResult.Found -> {
                    val destination = asked.destination.takeIf { asked.direct && result.path.lengthKm <= REROUTE_KM }
                    step(PlanStep.Done(container.routes.save(asked.title(result.path.lengthKm), result.path, destination, asked.quiet)))
                }
                is RouteResult.Isolated -> step(PlanStep.Failed(asked.isolated(result.index)))
                is RouteResult.NeedsData, RouteResult.NoRoad -> step(
                    PlanStep.Failed(
                        if (asked.loop) "Rute memutar sejauh itu tidak ketemu dari sini. Coba arah atau jarak lain."
                        else "Tidak ada jalan sepeda yang menyambung ke sana. Coba titik lain di dekatnya.",
                    ),
                )
                RouteResult.FarFromRoad -> step(PlanStep.Failed("Ada titik yang terlalu jauh dari jalan. Pilih titik di jalan."))
            }
        }
    }

    private fun progress(asked: TripPlan, share: Double, elapsedMs: Long) = _plan.update { plan ->
        val before = plan.step as? PlanStep.Calculating ?: return@update plan
        val now = maxOf(before.share, share)
        // Rute memutar berhenti begitu ada yang pas, jadi sisa waktunya tidak bisa diperkirakan
        plan.copy(step = PlanStep.Calculating(now, if (asked.loop) null else RouteProgress.minutesLeft(elapsedMs, now)))
    }

    private suspend fun calculate(plan: TripPlan, from: GeoPoint, onProgress: (Double) -> Unit): RouteResult {
        if (plan.loop) return container.router.loop(from, plan.loopKm.toDouble(), plan.direction, plan.quiet, onProgress)
        val points = plan.through(from)
        return if (plan.goBack) container.router.returnTrip(points, plan.quiet, onProgress)
        else container.router.route(points, plan.quiet, onProgress = onProgress)
    }

    private fun TripPlan.isolated(index: Int): String {
        val which = when (index) {
            0 -> "Titik berangkatnya"
            in 1..stops.size -> "Titik lewat nomor $index"
            else -> "Tujuannya"
        }
        return "$which ada di area yang tidak tersambung ke jalan umum, misalnya kompleks tertutup. Pilih titik lain di dekatnya."
    }

    private fun TripPlan.through(from: GeoPoint) = listOf(from) + stops.map { it.point } + listOfNotNull(destination)

    private fun TripPlan.straightKm(from: GeoPoint): Double {
        if (loop) return 0.0
        val points = through(from)
        return RoutedPath(if (goBack) points + from else points, emptyList()).lengthKm
    }

    private fun TripPlan.title(km: Double): String = when {
        loop && direction == LoopDirection.BEBAS -> "Memutar ${km.roundToInt()} km"
        loop -> "Memutar ${km.roundToInt()} km ke ${direction.label.lowercase()}"
        else -> "Ke ${name ?: MAP_SPOT}" + (if (stops.isEmpty()) "" else " lewat ${stops.size} titik") + if (goBack) ", pulang pergi" else ""
    }

    private fun noPosition() =
        if (container.position.turnedOn()) PlanStep.Failed("Posisi HP belum ketemu. Coba di tempat terbuka, atau pilih titik berangkat di peta.")
        else PlanStep.Failed("Lokasi di HP sedang mati.", locationOff = true)

    private fun step(step: PlanStep) = _plan.update { it.copy(step = step) }

    fun download(tiles: Set<String>) {
        if (container.offline.download.value is Download.Running) {
            step(PlanStep.Failed("Unduhan peta offline masih jalan. Tunggu selesai, lalu coba lagi."))
            return
        }
        container.offline.downloadRoads(tiles)
        step(PlanStep.Downloading(tiles))
    }

    fun cancel() {
        working?.cancel()
        if (_plan.value.step is PlanStep.Downloading) {
            step(PlanStep.Idle)
            container.offline.cancel()
        }
        step(PlanStep.Idle)
    }

    fun opened() = step(PlanStep.Idle)
}

@Composable
fun DestinationScreen(shared: String?, onSharedHandled: () -> Unit, onBack: () -> Unit, onRoute: (Long) -> Unit) {
    val viewModel = appViewModel { DestinationViewModel(it) }
    val camera by viewModel.camera.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val offlineMap by viewModel.offlineMap.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    // Diukur dari layar, bukan dari sisa ruang, karena keyboard membuat sisa ruangnya ikut lebih lebar dari tinggi
    val sideways = windowSize().let { it.width > it.height }
    val field = @Composable { SpotField(query, { query = it }, plan, search, { viewModel.find(query) }, viewModel::closeSearch) }
    LaunchedEffect(shared) {
        if (shared != null) {
            if (MapsLink.find(shared) == null) query = shared.trim().take(MAX_QUERY)
            viewModel.find(if (MapsLink.find(shared) == null) query else shared)
            onSharedHandled()
        }
    }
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
                        StreetMap(
                            place, offlineMap, plan.start?.point, plan.destination.takeUnless { plan.loop },
                            plan.stops.map { it.point }.takeUnless { plan.loop }.orEmpty(), plan.focus,
                            viewModel::tapMap, Modifier.fillMaxSize(),
                        )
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
private fun SpotField(query: String, onChange: (String) -> Unit, plan: TripPlan, search: SpotSearchState, onSearch: () -> Unit, onClose: () -> Unit) {
    val focus = LocalFocusManager.current
    val submit = {
        if (query.trim().length >= 2) {
            focus.clearFocus()
            onSearch()
        }
    }
    val label = when {
        plan.loop -> "Berangkat dari tempat lain"
        plan.addingStop -> "Tempat yang mau dilewati"
        else -> "Nama tempat atau jalan"
    }
    Column(Modifier.padding(start = Jarak.m, end = Jarak.m, bottom = Jarak.s)) {
        KontrolNetral {
            OutlinedTextField(
                value = query,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(label) },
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
        val link = plan.link
        if (link != null && link.error == null) {
            Waiting("Membuka link Google Maps...") { viewModel.setLoop(false) }
            return@Column
        }
        if (link?.error != null) {
            ErrorText(link.error)
            if (link.link.isNotEmpty()) SecondaryButton("Buka link lagi", { viewModel.openLink(link.link) })
        }
        if (plan.addingStop) {
            Text("Ketuk titik yang mau dilewati, atau cari namanya.", style = MaterialTheme.typography.titleMedium)
            SecondaryButton("Batal", { viewModel.addStop(false) })
            return@Column
        }
        if (!plan.busy) ChoiceRow(listOf(false, true), plan.loop, { if (it) "Memutar" else "Ke tujuan" }, viewModel::setLoop)
        when {
            plan.loop -> LoopSettings(plan, viewModel)
            plan.destination == null -> {
                // Satu kalimat saja, karena di huruf besar peta di atasnya jadi terlalu tipis untuk diketuk
                Text("Ketuk tujuanmu di peta, cari namanya, atau tempel link Google Maps.", style = MaterialTheme.typography.titleMedium)
                return@Column
            }
            else -> DestinationSettings(plan, viewModel)
        }
        StepContent(plan, viewModel)
    }
}

@Composable
private fun DestinationSettings(plan: TripPlan, viewModel: DestinationViewModel) {
    Text(plan.name ?: MAP_SPOT, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    if (plan.busy) return
    val through = if (plan.stops.isEmpty()) "" else ", lewat ${plan.stops.size} titik"
    MoreInfo("${plan.from()}$through, ${plan.road()}${if (plan.goBack) ", pulang pergi" else ""}") {
        OptionTitle("Titik yang dilewati")
        if (plan.stops.isNotEmpty()) StopList(plan.stops, viewModel::removeStop)
        if (plan.stops.size < MAX_STOPS) SecondaryButton("Tambah titik", { viewModel.addStop(true) })
        OptionTitle("Pulangnya")
        ChoiceRow(listOf(false, true), plan.goBack, { if (it) "Lewat jalan lain" else "Sekali jalan" }, viewModel::setGoBack)
        CommonSettings(plan, viewModel)
    }
}

@Composable
private fun StopList(stops: List<Stop>, onRemove: (Int) -> Unit) = Column {
    stops.forEachIndexed { i, stop ->
        if (i > 0) RowDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${i + 1}. ${stop.name}", Modifier.weight(1f).padding(vertical = Jarak.s),
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            TextAction("Hapus", { onRemove(i) }, Modifier.semantics { contentDescription = "Hapus titik ${i + 1}" })
        }
    }
}

@Composable
private fun LoopSettings(plan: TripPlan, viewModel: DestinationViewModel) {
    if (plan.busy) {
        Text("Memutar ${plan.loopKm} km", style = MaterialTheme.typography.titleLarge)
        return
    }
    GroupCard {
        StepperRow(
            "Jarak", "${plan.loopKm} km", "jarak",
            { viewModel.setLoopKm(plan.loopKm - LOOP_STEP_KM) }, { viewModel.setLoopKm(plan.loopKm + LOOP_STEP_KM) },
            canMinus = plan.loopKm > LoopKm.first, canPlus = plan.loopKm < LoopKm.last,
        )
    }
    val direction = if (plan.direction == LoopDirection.BEBAS) "arah bebas" else "ke ${plan.direction.label.lowercase()}"
    MoreInfo("${plan.from()}, $direction, ${plan.road()}") {
        OptionTitle("Arah")
        ChoiceRow(LoopDirection.entries, plan.direction, { it.label }, viewModel::setDirection, perRow = 3)
        CommonSettings(plan, viewModel)
    }
}

@Composable
private fun CommonSettings(plan: TripPlan, viewModel: DestinationViewModel) {
    OptionTitle("Berangkat dari")
    ChoiceRow(listOf(true, false), plan.fromPhone, { if (it) "Posisi HP" else "Titik di peta" }, viewModel::setFromPhone)
    OptionTitle("Pilih jalan")
    ChoiceRow(listOf(false, true), plan.quiet, { if (it) "Lebih sepi" else "Biasa" }, viewModel::setQuiet)
}

@Composable
private fun OptionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)

private fun TripPlan.from() = when {
    fromPhone -> "Dari posisi HP"
    start == null || start.name == MAP_SPOT -> "Dari titik di peta"
    else -> "Dari ${start.name}"
}

private fun TripPlan.road() = if (quiet) "jalan sepi" else "jalan biasa"

@Composable
private fun StepContent(plan: TripPlan, viewModel: DestinationViewModel) {
    val context = LocalContext.current
    val gps = rememberGpsToggle { viewModel.build() }
    val build = { if (plan.fromPhone) gps.set(true) else viewModel.build() }
    when (val step = plan.step) {
        PlanStep.Idle, is PlanStep.Done -> {
            if (plan.ready) PrimaryButton(if (plan.loop) "Buat rute memutar" else "Buat rute", build)
            else BodyText("Ketuk titik berangkatnya di peta.")
            if (gps.denied) GpsDenied()
        }
        PlanStep.Locating -> Waiting("Mencari posisi HP. Lebih cepat di tempat terbuka.", viewModel::cancel)
        is PlanStep.Calculating -> CalculatingProgress(step, plan.loop, viewModel::cancel)
        is PlanStep.NeedsData -> {
            BodyText(
                "Data jalan daerah ini belum ada di HP. Cukup diunduh sekali, setelah itu rute dihitung tanpa internet." +
                    if (context.usesMobileData()) " Sekarang kamu memakai kuota data." else "",
            )
            PrimaryButton("Unduh ${formatSize(step.bytes / 1e6)}", { viewModel.download(step.tiles) })
        }
        is PlanStep.Downloading -> RoadProgress(viewModel)
        is PlanStep.Failed -> {
            ErrorText(step.message)
            if (step.locationOff) SecondaryButton("Nyalakan lokasi HP", context::openLocationSettings)
            PrimaryButton("Coba lagi", build)
        }
    }
}

@Composable
private fun CalculatingProgress(step: PlanStep.Calculating, loop: Boolean, onCancel: () -> Unit) {
    val percent = (step.share * 100).toInt().coerceIn(0, 99)
    Text("${if (loop) "Mencari rute memutar" else "Menghitung rute"}, $percent%", style = MaterialTheme.typography.titleMedium)
    ProgressBar(step.share.toFloat())
    BodyText(
        when {
            loop -> "Paling banyak ${LoopSearch.MAX_TRIES} rute dicoba. Selesai lebih cepat kalau ada yang langsung pas."
            step.minutesLeft == null -> "Makin jauh jaraknya, makin lama."
            step.minutesLeft <= 1 -> "Kira-kira kurang dari 1 menit lagi."
            else -> "Kira-kira ${step.minutesLeft} menit lagi."
        },
    )
    SecondaryButton("Batal", onCancel)
}

@Composable
private fun RoadProgress(viewModel: DestinationViewModel) {
    val state by viewModel.download.collectAsStateWithLifecycle()
    DownloadProgress(state)
    BodyText("Layar boleh dimatikan. Kemajuannya juga ada di notifikasi.")
    SecondaryButton("Batal", viewModel::cancel)
}

@Composable
private fun Waiting(text: String, onCancel: () -> Unit) {
    BodyText(text)
    SecondaryButton("Batal", onCancel)
}
