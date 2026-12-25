package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.data.SavedRoute
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.domain.PacePoint
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.RideTime
import com.ululazq.gowescompanion.domain.TimeTarget
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class PaceUi(val settings: Settings, rides: List<Ride>, routes: List<SavedRoute>) {
    val km: Double? = settings.goalKm
    val route: SavedRoute? = routes.find { it.id == settings.goalRouteId }
    val time: RideTime? = km?.let { goal ->
        TimeTarget.estimate(goal, settings.goalGainM, rides.mapNotNull { it.toCoachRide(ZoneId.systemDefault()) }, LocalDate.now(), settings.speedKmh)
    }
    private val audax = km?.let(TimeTarget::audaxLimit)
    val limitMin: Int = settings.goalLimitMin ?: audax?.second ?: time?.targetMin ?: 0
    val limitLabel: String = when {
        settings.goalLimitMin != null -> "COT panitia"
        audax != null -> "Batas audax"
        else -> "COT dari Pelatih"
    }
    val points: List<PacePoint> = if (km == null || time == null) emptyList()
    else Pacing.points(km, settings.goalGainM, route?.climbs.orEmpty(), time.expectedMin, limitMin, settings.splitKm, settings.restMin)
    val tooSlow: Boolean = time != null && time.expectedMin > limitMin
    val encoded: String = Pacing.encode(points)
    val inUse: Boolean = points.isNotEmpty() && settings.rideTargets == encoded
}

class PaceViewModel(private val container: AppContainer) : ViewModel() {
    val ui = combine(container.settings.settings, container.rides.observeFinished(), container.routes.routes, ::PaceUi).loadableIn(this)

    fun update(change: (Settings) -> Settings) { viewModelScope.launch { container.settings.update(change) } }
}

@Composable
fun PaceScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { PaceViewModel(it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    var editStart by rememberSaveable { mutableStateOf(false) }
    AppScaffold("Target per titik", onBack = onBack) { padding ->
        LoadableContent(state, padding) { ui ->
            ScreenColumn(padding) {
                val km = ui.km
                val time = ui.time
                if (km == null || time == null) {
                    BodyText("Isi jaraknya dulu di Pelatih, atau buka salah satu rute lalu pilih Target waktu per titik.")
                } else {
                    PaceHeader(ui, km, time)
                    PaceControls(ui.settings, viewModel::update, onStart = { editStart = true })
                    if (ui.tooSlow) {
                        ErrorText("Perkiraanmu ${formatMinutes(time.expectedMin)}, lebih lama dari batasnya. Jam di bawah adalah batas paling lambat.")
                    }
                    PaceRows(ui.points, ui.settings.startTime, onlyLatest = ui.tooSlow)
                    UseTargets(ui, viewModel::update)
                    BodyText(paceMethod(ui))
                }
            }
        }
    }
    val ready = (state as? Loadable.Ready)?.data
    if (editStart && ready != null) {
        TimeDialog(
            title = "Jam start",
            initial = ready.settings.startTime,
            onConfirm = { time -> viewModel.update { it.copy(startTime = time) }; editStart = false },
            onDismiss = { editStart = false },
        )
    }
}

@Composable
private fun PaceHeader(ui: PaceUi, km: Double, time: RideTime) {
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        Text("${formatNumber(km)} km", style = MaterialTheme.typography.displayMedium)
        ui.route?.let { Text(it.name, style = MaterialTheme.typography.titleMedium) }
        BodyText("Perkiraan ${formatMinutes(time.expectedMin)}. ${ui.limitLabel} ${formatMinutes(ui.limitMin)}.")
    }
}

@Composable
private fun PaceControls(s: Settings, onUpdate: ((Settings) -> Settings) -> Unit, onStart: () -> Unit) {
    Column {
        LinkRow("Jam start", formatClock(s.startTime), onStart)
        StepperRow(
            title = "Jarak antar titik",
            value = "${s.splitKm} km",
            name = "jarak antar titik",
            onMinus = { onUpdate { it.copy(splitKm = (it.splitKm - 5).coerceIn(Pacing.STEP_KM)) } },
            onPlus = { onUpdate { it.copy(splitKm = (it.splitKm + 5).coerceIn(Pacing.STEP_KM)) } },
            canMinus = s.splitKm > Pacing.STEP_KM.first,
            canPlus = s.splitKm < Pacing.STEP_KM.last,
        )
        StepperRow(
            title = "Istirahat tiap titik",
            value = "${s.restMin}",
            name = "istirahat",
            detail = "Dalam menit",
            onMinus = { onUpdate { it.copy(restMin = (it.restMin - 5).coerceIn(Pacing.REST_MIN)) } },
            onPlus = { onUpdate { it.copy(restMin = (it.restMin + 5).coerceIn(Pacing.REST_MIN)) } },
            canMinus = s.restMin > Pacing.REST_MIN.first,
            canPlus = s.restMin < Pacing.REST_MIN.last,
        )
    }
}

@Composable
private fun UseTargets(ui: PaceUi, onUpdate: ((Settings) -> Settings) -> Unit) {
    if (ui.inUse) {
        Text("Target ini dipakai di ride berikutnya.", style = MaterialTheme.typography.titleMedium)
        SecondaryButton("Batal pakai", { onUpdate { it.copy(rideTargets = "") } })
    } else {
        PrimaryButton("Pakai di ride berikutnya", { onUpdate { it.copy(rideTargets = ui.encoded) } })
    }
}

private fun paceMethod(ui: PaceUi): String {
    val climb = when {
        ui.settings.goalGainM == null -> "Rutenya dianggap datar."
        ui.route?.climbs?.isNotEmpty() == true -> "Ruas yang menanjak di file GPX mendapat waktu lebih banyak."
        ui.route != null -> "Rute ini belum punya letak tanjakan, jadi tanjakannya dibagi rata. Impor ulang file GPX-nya supaya lebih pas."
        else -> "Tanjakannya dibagi rata, karena letaknya tidak diketahui."
    }
    return "$climb Perkiraannya sudah termasuk istirahat di tiap titik. Selama ride, targetnya tampil di layar ride, dan GPS bisa memberi tahu kalau kamu telat."
}

/** Dipakai layar rencana dan layar ride. [doneKm] menandai titik yang sudah lewat. */
@Composable
fun PaceRows(points: List<PacePoint>, start: LocalTime, modifier: Modifier = Modifier, onlyLatest: Boolean = false, doneKm: Double? = null) {
    Column(modifier) {
        points.forEachIndexed { i, point ->
            val done = doneKm != null && point.km <= doneKm
            val name = if (i == points.lastIndex) "Finis km ${formatKm(point.km)}" else "Km ${formatKm(point.km)}"
            val latest = point.latestMin?.let { clockAfter(start, it) }
            val main = if (onlyLatest && latest != null) latest else clockAfter(start, point.expectedMin)
            val detail = listOfNotNull(
                latest?.let { if (onlyLatest) "paling lambat" else "paling lambat $it" },
                point.restMin.takeIf { it > 0 }?.let { "istirahat $it menit" },
            ).joinToString(", ").replaceFirstChar { it.uppercase() }
            Column(Modifier.padding(vertical = Jarak.s).semantics(mergeDescendants = true) {}) {
                val color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Jarak.m)) {
                    Text(if (done) "$name, sudah lewat" else name, Modifier.weight(1f), color, style = MaterialTheme.typography.titleMedium)
                    Text(main, color = color, style = MaterialTheme.typography.titleMedium)
                }
                if (detail.isNotEmpty()) BodyText(detail)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** Event panjang bisa selesai di hari berikutnya. */
fun clockAfter(start: LocalTime, minutes: Int): String {
    val days = (start.hour * 60 + start.minute + minutes) / (24 * 60)
    val clock = formatClock(start.plusMinutes(minutes.toLong()))
    return if (days == 0) clock else "$clock (+$days hari)"
}
