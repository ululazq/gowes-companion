package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.OfflineMap
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng

private const val STOP_ZOOM = 15.0
private const val BUTTONS_DP = 56f

class RouteMapViewModel(id: Long, date: LocalDate?, container: AppContainer) : ViewModel() {
    val ui = ridePlan(container, id, flowOf(date)).loadableIn(this)
    val offline = container.offline.map.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null sampai petanya pertama kali digambar. Disimpan di sini supaya memutar layar tidak mengulang dari awal. */
    var camera: MapCamera? = null

    init {
        viewModelScope.launch { container.offline.refresh() }
    }
}

/** [date] tanggal yang dipilih di Rencana lengkap, supaya jam berhentinya sama. */
@Composable
fun RouteMapScreen(id: Long, date: LocalDate?, onBack: () -> Unit) {
    val viewModel = appViewModel { RouteMapViewModel(id, date, it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    AppScaffold("Peta rute", onBack = onBack) { padding ->
        LoadableContent(state, padding) { ui ->
            val line = ui?.line.orEmpty()
            if (ui == null || line.size < 2) CenterMessage("Rute ini sudah dihapus.", padding)
            else BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
                val panelMax = maxHeight * 0.5f
                val map: @Composable (Modifier) -> Unit = { ZoomableRoute(viewModel, offline, line, ui.stops, chosen, { chosen = it }, it) }
                if (maxWidth > maxHeight) {
                    Row {
                        map(Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { StopPanel(ui, chosen) { chosen = it } }
                    }
                } else {
                    Column {
                        map(Modifier.weight(1f).fillMaxWidth())
                        // Ruang untuk keterangan dua baris, supaya petanya jarang berubah ukuran saat ganti tempat
                        Column(Modifier.heightIn(min = 224.dp, max = panelMax).verticalScroll(rememberScrollState())) { StopPanel(ui, chosen) { chosen = it } }
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomableRoute(
    viewModel: RouteMapViewModel, offline: OfflineMap?, line: List<GeoPoint>, stops: List<MapStop>, chosen: Int?,
    onChoose: (Int?) -> Unit, modifier: Modifier,
) = BoxWithConstraints(modifier) {
    val whole = remember(line, maxWidth, maxHeight) { fitRoute(line, maxWidth.value, maxHeight.value, BUTTONS_DP) }
    val camera = remember { viewModel.camera ?: MapCamera(whole.lat, whole.lon, whole.zoom).also { viewModel.camera = it } }
    val map = remember { MapState() }
    fun goTo(lat: Double, lon: Double, zoom: Double) = map.map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), zoom))

    RouteStreetMap(map, camera, offline, line, stops, chosen, onChoose, "Peta rute. Cubit untuk memperbesar, geser untuk berpindah.", Modifier.fillMaxSize())
    LaunchedEffect(map.map, chosen, stops) {
        chosen?.let(stops::getOrNull)?.let { goTo(it.place.lat, it.place.lon, maxOf(camera.zoom, STOP_ZOOM)) }
    }
    Column(Modifier.align(Alignment.CenterEnd).padding(Jarak.s)) {
        MapButton(R.drawable.ic_add, "Perbesar peta") { map.map?.animateCamera(CameraUpdateFactory.zoomIn()) }
        MapButton(R.drawable.ic_remove, "Perkecil peta") { map.map?.animateCamera(CameraUpdateFactory.zoomOut()) }
        MapButton(R.drawable.ic_route, "Lihat seluruh rute") {
            onChoose(null)
            goTo(whole.lat, whole.lon, whole.zoom)
        }
    }
}

@Composable
private fun StopPanel(ui: RoutePlanUi, chosen: Int?, onChoose: (Int) -> Unit) {
    val stops = ui.stops
    val at = chosen?.takeIf { it in stops.indices } ?: -1
    val stop = stops.getOrNull(at)
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = Jarak.sm), verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
        if (stops.isNotEmpty()) {
            Row(Modifier.padding(horizontal = Jarak.s), verticalAlignment = Alignment.CenterVertically) {
                StepButton("Tempat sebelumnya", back = true, enabled = at > 0) { onChoose(at - 1) }
                Text(
                    when {
                        stop == null -> "${stops.size} tempat berhenti"
                        stops.last().day > 1 -> "${at + 1} dari ${stops.size}, hari ${stop.day}"
                        else -> "${at + 1} dari ${stops.size}"
                    },
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                )
                StepButton("Tempat berikutnya", back = false, enabled = at < stops.lastIndex) { onChoose(at + 1) }
            }
        }
        if (stop != null) {
            Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) { PlanRow(stop.at, stop.title, stop.detail) }
        } else {
            Column(Modifier.padding(horizontal = Jarak.m), verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
                Text(ui.route.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val badges = when {
                    stops.isEmpty() -> ""
                    stops.any { it.sleep } -> " Angka: tempat berhenti, yang kotak untuk menginap."
                    else -> " Angka: tempat berhenti."
                }
                BodyText("Lingkaran kosong: berangkat. Titik penuh: tujuan.$badges")
            }
        }
        if (stops.isNotEmpty() && !ui.hasSpots) {
            BodyText("Nama tempatnya masih kosong. Unduh data tempat singgah di Detail rute.", Modifier.padding(horizontal = Jarak.m))
        }
    }
}

@Composable
private fun StepButton(name: String, back: Boolean, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(56.dp), enabled = enabled) {
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = name, Modifier.rotate(if (back) 180f else 0f))
    }
}
