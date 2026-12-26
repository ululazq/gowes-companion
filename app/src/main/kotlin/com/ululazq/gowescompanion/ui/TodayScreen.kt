package com.ululazq.gowescompanion.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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
import com.ululazq.gowescompanion.data.BikeState
import com.ululazq.gowescompanion.data.DayConditions
import com.ululazq.gowescompanion.data.FetchStatus
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.data.isAuto
import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.CotStatus
import com.ululazq.gowescompanion.domain.Outlook
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.Verdict
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

data class TodayUi(
    val date: LocalDate,
    val conditions: DayConditions?,
    val auto: AutoState,
    val checklist: ChecklistUi,
    val settings: Settings,
    val rideRunning: Boolean,
    val bike: BikeState,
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
            container.bike.state,
        ) { (conditions, auto), items, settings, ride, bike ->
            TodayUi(day, conditions, auto, ChecklistUi(items, settings.showNotOwned), settings, ride != null, bike)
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
    val maintenance: () -> Unit,
    val routes: () -> Unit,
    val coach: () -> Unit,
    val start: () -> Unit,
    val pace: () -> Unit,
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
        title = ready?.date?.let(::formatLongDate) ?: "Hari ini",
        actions = {
            IconButton(onClick = nav.settings) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Pengaturan")
            }
        },
        bottomBar = {
            if (ready != null) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Box(Modifier.fillMaxWidth().padding(Jarak.m), contentAlignment = Alignment.Center) {
                        PrimaryButton(
                            if (ready.rideRunning) "Buka ride" else "Mulai Ride",
                            onClick = pressStart,
                            modifier = Modifier.widthIn(max = 640.dp),
                            minHeight = 64.dp,
                        )
                    }
                }
            }
        },
    ) { padding ->
        LoadableContent(state, padding) { ui ->
            ScreenColumn(padding) {
                VerdictBlock(ui.conditions, ui.auto, nav.conditions)
                if (!system.allGood) SystemWarning(system, nav.settings)
                GroupCard {
                    CotRow(ui, nav.cot)
                    RowDivider()
                    LinkRow("Jam start", "${formatClock(ui.settings.startTime)}. Bandingkan dengan jam lain untuk hari ini dan besok", nav.start)
                    ui.targets.lastOrNull()?.let { finish ->
                        RowDivider()
                        LinkRow("Target per titik", "${formatKm(finish.km)} km, ${ui.targets.size} titik. Dipakai di ride berikutnya", nav.pace)
                    }
                }
                GroupCard {
                    LinkRow(
                        "Checklist",
                        if (ui.checklist.ready) "Siap berangkat" else "Kurang ${ui.checklist.missing} item wajib",
                        nav.checklist,
                    )
                    RowDivider()
                    val need = ui.settings.plannedMinutes?.let(CarbCalculator::need)
                    LinkRow(
                        "Bekal",
                        if (need == null) "Isi durasi atau jarak dulu"
                        else "${formatMinutes(need.durationMin)}: ${need.mealCount} item, ${need.minGram}-${need.maxGram} g karbo",
                        nav.fuel,
                    )
                    RowDivider()
                    LinkRow("Pelatih", "COT untuk tiap jarak dan apa yang perlu dilatih", nav.coach)
                    RowDivider()
                    LinkRow("Perawatan sepeda", ui.bike.summary, nav.maintenance, alert = ui.bike.due.isNotEmpty())
                    RowDivider()
                    LinkRow("Rute", "Jarak, tanjakan, dan bentuk rute dari file GPX", nav.routes)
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

@Composable
private fun VerdictBlock(conditions: DayConditions?, auto: AutoState, onClick: () -> Unit) {
    StatusCard(
        nada = conditions?.verdict?.nada ?: Nada.NETRAL,
        title = conditions?.verdict?.title ?: "Boleh gowes hari ini?",
        detail = conditions?.verdict?.detail ?: missingText(auto),
        icon = conditions?.verdict?.icon ?: R.drawable.ic_directions_bike,
        onClick = onClick,
        onClickLabel = "Buka AQI dan cuaca",
    ) {
        if (conditions != null) ConditionChips(conditions, auto)
    }
}

/** TalkBack membacakannya sebagai satu kalimat, bukan potongan. */
@Composable
private fun ConditionChips(conditions: DayConditions, auto: AutoState) {
    val spoken = "${conditions.summary}. ${sourceText(conditions, auto)}"
    val outlook = auto.outlook?.takeIf { conditions.isAuto }
    val chip = conditions.verdict.nada.chipColor
    FlowRow(
        Modifier.padding(top = Jarak.xs).clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(Jarak.s),
        verticalArrangement = Arrangement.spacedBy(Jarak.s),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        DataChip("AQI ${if (conditions.isAuto) "±" else ""}${conditions.aqi}", chip)
        DataChip(conditions.rain.label, chip)
        if (outlook == null) {
            BodyText("Ketuk untuk ubah.")
        } else {
            DataChip("${formatClock(outlook.from)}–${formatClock(outlook.until)}", chip)
            rainWarning(conditions, outlook)?.let { DataChip("Peluang hujan $it%", chip) }
        }
    }
}

private fun missingText(auto: AutoState): String = when {
    !auto.enabled -> "Ketuk untuk isi AQI dan hujan."
    auto.status == FetchStatus.FAILED -> "AQI dan cuaca belum bisa diambil. Cek internet, atau ketuk untuk isi sendiri."
    else -> "Mengambil AQI dan cuaca..."
}

private fun sourceText(conditions: DayConditions, auto: AutoState): String {
    val outlook = auto.outlook
    if (!conditions.isAuto || outlook == null) return "Ketuk untuk ubah."
    val hours = "Prakiraan jam ${formatClockRange(outlook.from, outlook.until)}"
    return rainWarning(conditions, outlook)?.let { "$hours, tapi peluang hujan $it%." } ?: "$hours."
}

/** "Kering" berarti paling mungkin kering. Kalau peluang hujannya besar, user tetap perlu tahu sebelum berangkat. */
private fun rainWarning(conditions: DayConditions, outlook: Outlook): Int? =
    outlook.rainChance?.takeIf { conditions.rain == Rain.KERING && it >= 50 }

@Composable
private fun CotRow(ui: TodayUi, onClick: () -> Unit) {
    val prayer = ui.prayer
    val cot = ui.cot
    LinkRow(
        "COT sholat",
        when {
            prayer == null -> "Jam sholat belum diisi"
            cot == null -> "${prayer.label} ${formatClock(prayer.time)}. Isi durasi ride dulu."
            cot.status == CotStatus.CEK_JAM -> "${prayer.label} ${formatClock(prayer.time)}. Cek lagi jamnya."
            else -> "${cot.status.label}. ${prayer.label} ${formatClock(prayer.time)}, finis paling lambat ${formatClock(cot.latestFinish)}, perkiraan ${formatClock(cot.estimatedFinish)}"
        },
        onClick,
    )
}

@Composable
private fun SystemWarning(system: SystemStatus, onFix: () -> Unit) {
    val (title, detail) = when {
        !system.notifications -> "Notifikasi belum diizinkan" to "Pengingat tidak akan sampai ke band."
        !system.exactAlarm -> "Alarm tepat waktu belum diizinkan" to "Pengingat bisa telat."
        else -> "Hemat baterai masih aktif" to "HP bisa mematikan pengingat di tengah ride."
    }
    StatusCard(Nada.PERINGATAN, title, detail = detail, titleStyle = MaterialTheme.typography.titleMedium) {
        OutlinedButton(
            onFix,
            Modifier.heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurfaceVariant),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) {
            Text("Buka pengaturan izin", style = MaterialTheme.typography.labelLarge)
        }
    }
}
