package com.ululazq.gowescompanion.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.AutoState
import com.ululazq.gowescompanion.data.DayConditions
import com.ululazq.gowescompanion.data.FetchStatus
import com.ululazq.gowescompanion.data.SavedRoute
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.data.isAuto
import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.CotStatus
import com.ululazq.gowescompanion.domain.Outlook
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.Verdict
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.angkaKartu
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

data class TodayUi(
    val date: LocalDate,
    val conditions: DayConditions?,
    val auto: AutoState,
    val checklist: ChecklistUi,
    val settings: Settings,
    val rideRunning: Boolean,
    /** Rute yang dipandu begitu ride dimulai. */
    val route: SavedRoute?,
) {
    val prayer = settings.nextPrayer(date.atTime(settings.startTime))
    val cot = settings.cotResult(prayer)
    val targets = Pacing.decode(settings.rideTargets)

    /** Hal yang perlu dipastikan sebelum mulai. Tidak pernah memblokir, keputusan tetap di user. */
    val concerns: List<String> = buildList {
        when (conditions?.verdict) {
            null -> add("AQI hari ini belum ada.")
            Verdict.GAS, Verdict.GAS_HATI_HATI -> Unit
            else -> add("Putusan hari ini: ${conditions.verdict.title}. ${conditions.verdict.detail}")
        }
        if (!checklist.ready) add("Checklist masih kurang ${checklist.missing} item wajib.")
        if (cot?.status == CotStatus.TIDAK_MUAT) add("Durasi rencana tidak muat sebelum COT sholat.")
        if (!settings.eatEnabled) add("Pengingat makan sedang dimatikan.")
    }
}

class TodayViewModel(private val container: AppContainer) : ViewModel() {
    private val date = MutableStateFlow(LocalDate.now())

    @OptIn(ExperimentalCoroutinesApi::class)
    val ui = date.flatMapLatest { day ->
        combine(
            combine(container.conditions.observe(day), container.autoConditions.state) { conditions, auto -> conditions to auto },
            container.checklist.items,
            container.settings.settings,
            container.rideController.active,
            container.settings.settings.map { it.rideRouteId }.distinctUntilChanged()
                .flatMapLatest { id -> if (id == null) flowOf(null) else container.routes.observe(id) },
        ) { (conditions, auto), items, settings, ride, route ->
            TodayUi(day, conditions, auto, ChecklistUi(items, settings.showNotOwned), settings, ride != null, route)
        }
    }.loadableIn(this)

    /** App bisa tetap hidup semalaman, jadi tanggal dan prakiraannya dicek lagi tiap layar dibuka. */
    fun refresh() {
        date.value = LocalDate.now()
        container.receiverScope.launch { container.autoConditions.refresh() }
    }

    fun startRide() { viewModelScope.launch { container.rideController.start() } }
}

class TodayNav(
    val conditions: () -> Unit,
    val cot: () -> Unit,
    val checklist: () -> Unit,
    val fuel: () -> Unit,
    val settings: () -> Unit,
    val ride: () -> Unit,
    val start: () -> Unit,
    val pace: () -> Unit,
    val route: (Long) -> Unit,
)

/** [startRequested] bernilai true saat tombol di widget ditekan. Alurnya sama dengan menekan tombol di layar ini. */
@Composable
fun TodayScreen(nav: TodayNav, startRequested: Boolean, onStartHandled: () -> Unit) {
    val viewModel = appViewModel { TodayViewModel(it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val system = rememberSystemStatus()
    var askConcerns by rememberSaveable { mutableStateOf(false) }
    var askNotifications by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    // Ditolak pun ride tetap jalan. Layar ride yang menampilkan peringatannya.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.startRide() }
    val begin = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !system.notifications) askNotifications = true
        else viewModel.startRide()
    }

    val ready = (state as? Loadable.Ready)?.data
    val pressStart = {
        when {
            ready == null -> Unit
            ready.rideRunning -> nav.ride()
            ready.concerns.isEmpty() -> begin()
            else -> askConcerns = true
        }
    }
    LaunchedEffect(startRequested, ready != null) {
        if (startRequested && ready != null) {
            onStartHandled()
            pressStart()
        }
    }
    AppScaffold(
        title = "Hari ini",
        actions = {
            ready?.date?.let { BodyText(formatDay(it), Modifier.padding(end = Jarak.m)) }
        },
        bottomBar = {
            if (ready != null) {
                Box(Modifier.fillMaxWidth().padding(Jarak.m), contentAlignment = Alignment.Center) {
                    PrimaryButton(
                        if (ready.rideRunning) "Buka ride" else "Mulai Ride",
                        onClick = pressStart,
                        modifier = Modifier.widthIn(max = 640.dp),
                        minHeight = 64.dp,
                        style = MaterialTheme.typography.angkaKartu,
                    )
                }
            }
        },
    ) { padding ->
        LoadableContent(state, padding) { ui ->
            ScreenColumn(padding) {
                VerdictBlock(ui.conditions, ui.auto, nav.conditions)
                if (!system.allGood) AlertRow(warningText(system), nav.settings)
                PlanCard(ui, nav)
                NextRide(ui, nav)
                Row(horizontalArrangement = Arrangement.spacedBy(Jarak.sm)) {
                    val list = ui.checklist
                    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                    Tile(
                        if (list.ready) R.drawable.ic_check_circle else R.drawable.ic_fact_check,
                        "Checklist", "${list.requiredDone}", "/ ${list.requiredTotal}", nav.checklist,
                        tint = if (list.ready) Nada.AMAN.color else quiet,
                    )
                    val need = ui.settings.plannedMinutes?.let(CarbCalculator::need)
                    Tile(R.drawable.ic_lunch_dining, "Bekal", need?.let { "${it.mealCount}" } ?: "Isi", if (need == null) "durasi" else "item", nav.fuel, quiet)
                }
            }
        }
    }

    if (askConcerns && ready != null) {
        ConfirmDialog(
            title = "Cek dulu sebelum jalan",
            text = ready.concerns.joinToString("\n\n"),
            confirm = "Tetap mulai",
            onConfirm = { askConcerns = false; begin() },
            onDismiss = { askConcerns = false },
            dismiss = "Balik cek",
        )
    }
    if (askNotifications) {
        ConfirmDialog(
            title = "Izinkan notifikasi",
            text = "Pengingat makan dan minum dikirim lewat notifikasi HP, lalu diteruskan Huawei Health ke band. " +
                "Tanpa izin ini, band tidak akan bergetar.",
            confirm = "Lanjut",
            onConfirm = {
                askNotifications = false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onDismiss = { askNotifications = false },
        )
    }
}

/** Yang sudah dipilih khusus untuk ride berikutnya. */
@Composable
private fun NextRide(ui: TodayUi, nav: TodayNav) {
    val finish = ui.targets.lastOrNull()
    if (ui.route == null && finish == null) return
    GroupCard {
        ui.route?.let { route -> LinkRow("Ikuti rute", "${route.name}, ${formatKm(route.distanceKm)} km", { nav.route(route.id) }) }
        if (ui.route != null && finish != null) RowDivider()
        if (finish != null) LinkRow("Target per titik", "${formatKm(finish.km)} km, ${ui.targets.size} titik", nav.pace)
    }
}

/** Satu jawaban: gowes atau tidak. Angka dan alasan lengkapnya di layar AQI. */
@Composable
private fun VerdictBlock(conditions: DayConditions?, auto: AutoState, onClick: () -> Unit) {
    val nada = conditions?.verdict?.nada ?: Nada.NETRAL
    TapCard(onClick, Modifier.fillMaxWidth(), onClickLabel = "Buka AQI dan cuaca") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Jarak.sm)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                Icon(
                    painterResource(conditions?.verdict?.icon ?: R.drawable.ic_directions_bike), contentDescription = null,
                    Modifier.padding(Jarak.sm).size(32.dp), tint = nada.color,
                )
            }
            Column {
                Text(conditions?.verdict?.title ?: "Boleh gowes hari ini?", style = MaterialTheme.typography.headlineMedium, color = nada.textColor)
                BodyText(conditions?.verdict?.reason ?: missingText(auto))
            }
        }
        if (conditions != null) ConditionStats(conditions, auto)
    }
}

/** TalkBack membacakannya sebagai satu kalimat, bukan potongan. */
@Composable
private fun ConditionStats(conditions: DayConditions, auto: AutoState) {
    val outlook = auto.outlook?.takeIf { conditions.isAuto }
    val chance = outlook?.rainChance
    val spoken = "${conditions.summary}. ${sourceText(outlook)}"
    StatRow(Modifier.padding(top = Jarak.m).clearAndSetSemantics { contentDescription = spoken }) {
        Stat("AQI", "${conditions.aqi}", Modifier.weight(1f))
        Stat("Hujan", chance?.toString() ?: conditions.rain.label, Modifier.weight(1f), unit = chance?.let { "%" })
        outlook?.feelsLikeMax?.let { Stat("Terasa", "$it", Modifier.weight(1f), unit = "°C") }
    }
}

private fun missingText(auto: AutoState): String = when {
    !auto.enabled -> "Ketuk untuk isi AQI dan hujan."
    auto.status == FetchStatus.FAILED -> "AQI belum bisa diambil. Ketuk untuk isi sendiri."
    else -> "Mengambil AQI dan cuaca..."
}

private fun sourceText(outlook: Outlook?): String {
    if (outlook == null) return "Ketuk untuk ubah."
    val chance = outlook.rainChance?.let { ", peluang hujan $it%" }.orEmpty()
    return "Prakiraan jam ${formatClockRange(outlook.from, outlook.until)}$chance."
}

@Composable
private fun PlanCard(ui: TodayUi, nav: TodayNav) {
    val s = ui.settings
    val prayer = ui.prayer
    val finish = ui.cot?.estimatedFinish ?: s.plannedMinutes?.let { s.startTime.plusMinutes(it.toLong()) }
    val limit = prayer?.time?.minusMinutes(s.bufferMin.toLong())
    GroupCard {
        Row(Modifier.padding(horizontal = Jarak.s, vertical = Jarak.xs), verticalAlignment = Alignment.Bottom) {
            PlanCell("Start", formatClock(s.startTime), "Bandingkan jam start", nav.start)
            PlanCell("Finis", finish?.let(::formatClock) ?: "Isi", "Atur durasi ride", nav.cot)
            PlanCell("Batas sholat", limit?.let(::formatClock) ?: "Isi", "Atur jam sholat", nav.cot)
        }
        val status = ui.cot?.status
        if (prayer != null && status != null && status != CotStatus.AMAN) {
            val until = "${prayer.label} ${formatClock(prayer.time)}"
            StatusText(
                status.nada,
                when (status) {
                    CotStatus.MEPET -> "Mepet dengan $until"
                    CotStatus.TIDAK_MUAT -> "Tidak muat sebelum $until"
                    else -> "Cek lagi jam sholatnya"
                },
                Modifier.padding(start = Jarak.m, end = Jarak.m, bottom = Jarak.m),
            )
        }
    }
}

@Composable
private fun RowScope.PlanCell(label: String, value: String, action: String, onClick: () -> Unit) {
    Stat(
        label, value,
        Modifier
            .weight(1f)
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = action, onClick = onClick)
            .padding(horizontal = Jarak.s, vertical = Jarak.sm),
    )
}

@Composable
private fun RowScope.Tile(@DrawableRes icon: Int, label: String, value: String, unit: String, onClick: () -> Unit, tint: Color) {
    TapCard(onClick, Modifier.weight(1f)) {
        Icon(painterResource(icon), contentDescription = null, Modifier.padding(bottom = Jarak.s), tint = tint)
        Stat(label, value, unit = unit)
    }
}

private fun warningText(system: SystemStatus): String = when {
    !system.notifications -> "Izinkan notifikasi supaya band bergetar"
    !system.exactAlarm -> "Izinkan alarm supaya pengingat tepat waktu"
    else -> "Matikan hemat baterai supaya pengingat tidak berhenti"
}
