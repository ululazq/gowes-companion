package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.data.RideDao
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.domain.Advice
import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.Coach
import com.ululazq.gowescompanion.domain.CoachRide
import com.ululazq.gowescompanion.domain.CotStatus
import com.ululazq.gowescompanion.domain.LongRide
import com.ululazq.gowescompanion.domain.RideTime
import com.ululazq.gowescompanion.domain.TimeTarget
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val DAY_MS = 86_400_000L
private const val SHOWN_WEEKS = 8

data class GoalForm(val distance: String, val gain: String, val limit: String) {
    val km get() = parseNumber(distance)?.takeIf { it in 1.0..600.0 }
    val gainM get() = gain.trim().toIntOrNull()?.takeIf { it in 0..20_000 }
    val limitMin get() = parseNumber(limit)?.takeIf { it in 0.5..100.0 }?.let { (it * 60).roundToInt() }

    val distanceError get() = "Isi 1 sampai 600 km".takeIf { distance.isNotBlank() && km == null }
    val gainError get() = "Isi angka bulat dalam meter".takeIf { gain.isNotBlank() && gainM == null }
    val limitError get() = "Isi 0,5 sampai 100 jam".takeIf { limit.isNotBlank() && limitMin == null }
}

data class CoachUi(val form: GoalForm, val settings: Settings, val rides: List<CoachRide>) {
    val today: LocalDate = LocalDate.now()
    val time: RideTime? = form.km?.let { TimeTarget.estimate(it, form.gainM, rides, today, settings.speedKmh) }
    val ladder: List<RideTime> = TimeTarget.ladder(rides, today, settings.speedKmh)
    val advice: List<Advice> = Coach.advise(rides, today, settings.zone2Upper)
    val nextMaxKm: Int? = LongRide.nextMaxKm(rides, today)
}

class CoachViewModel(rides: RideDao, private val settings: SettingsRepository) : ViewModel() {
    private val form = MutableStateFlow<GoalForm?>(null)

    val ui = combine(form.filterNotNull(), settings.settings, rides.observeFinished()) { form, s, list ->
        val zone = ZoneId.systemDefault()
        CoachUi(form, s, list.mapNotNull { it.toCoachRide(zone) })
    }.loadableIn(this)

    init {
        viewModelScope.launch {
            val s = settings.settings.first()
            form.value = GoalForm(
                distance = s.goalKm?.let(::formatNumber).orEmpty(),
                gain = s.goalGainM?.toString().orEmpty(),
                limit = s.goalLimitMin?.let { formatNumber(it / 60.0) }.orEmpty(),
            )
        }
    }

    fun edit(next: GoalForm) {
        form.value = next
        viewModelScope.launch {
            settings.update {
                val sameRoute = it.goalKm == next.km && it.goalGainM == next.gainM
                it.copy(
                    goalKm = next.km, goalGainM = next.gainM, goalLimitMin = next.limitMin,
                    goalRouteId = it.goalRouteId.takeIf { sameRoute },
                )
            }
        }
    }

    fun setDate(date: LocalDate?) {
        viewModelScope.launch { settings.update { it.copy(goalDate = date) } }
    }
}

@Composable
fun CoachScreen(onBack: () -> Unit, onUse: (RideTime) -> Unit, onPace: () -> Unit) {
    val viewModel = appViewModel { CoachViewModel(it.rides, it.settings) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    var pickDate by rememberSaveable { mutableStateOf(false) }

    AppScaffold("Pelatih", onBack = onBack) { padding ->
        LoadableContent(state, padding) { ui ->
            ScreenColumn(padding) {
                GoalFields(ui.form, viewModel::edit)
                if (ui.time == null) BodyText("Isi jarak untuk melihat COT yang pas buat kamu.")
                else TimeResult(ui, ui.time, onUse, onPace)
                AdviceList(ui)
                GoalPlan(ui, onPickDate = { pickDate = true })
                Ladder(ui.ladder)
                Method()
            }
        }
    }
    val ready = (state as? Loadable.Ready)?.data
    if (pickDate && ready != null) {
        DateDialog(
            initial = ready.settings.goalDate,
            today = ready.today,
            onConfirm = { viewModel.setDate(it); pickDate = false },
            onDismiss = { pickDate = false },
        )
    }
}

@Composable
private fun GoalFields(form: GoalForm, onEdit: (GoalForm) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
        NumberField(
            "Jarak", form.distance, { onEdit(form.copy(distance = it)) },
            unit = "km", error = form.distanceError, decimal = true,
        )
        NumberField(
            "Total tanjakan", form.gain, { onEdit(form.copy(gain = it)) },
            unit = "m", error = form.gainError, hint = "Boleh kosong kalau rutenya datar",
        )
        NumberField(
            "COT dari panitia", form.limit, { onEdit(form.copy(limit = it)) },
            unit = "jam", error = form.limitError, hint = "Isi kalau ikut event", decimal = true,
        )
    }
}

@Composable
private fun TimeResult(ui: CoachUi, time: RideTime, onUse: (RideTime) -> Unit, onPace: () -> Unit) {
    val start = ui.settings.startTime
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        BodyText("COT yang disarankan")
        Text(formatMinutes(time.targetMin), style = MaterialTheme.typography.displayMedium)
        Text("Perkiraan finis dalam ${formatMinutes(time.expectedMin)}.", style = MaterialTheme.typography.titleMedium)
        if (time.targetMin <= CarbCalculator.MAX_DURATION_MIN) {
            BodyText(
                "Start ${formatClock(start)}, sampai sekitar ${formatClock(start.plusMinutes(time.expectedMin.toLong()))}, " +
                    "paling lambat ${formatClock(start.plusMinutes(time.targetMin.toLong()))}.",
            )
        }
        BodyText(time.basis(ui.settings.speedKmh))
        if (time.beyondLongest) BodyText("Kamu belum pernah sejauh ini dalam 90 hari terakhir, jadi cadangannya ditambah.")
    }
    ui.form.limitMin?.let { LimitBlock(time, it, "COT panitia ${formatMinutes(it)}") }
    TimeTarget.audaxLimit(time.km)?.takeIf { ui.form.limitMin == null }?.let { (km, limit) ->
        LimitBlock(time, limit, "Batas audax $km km: ${formatMinutes(limit)}")
    }
    if (time.targetMin <= CarbCalculator.MAX_DURATION_MIN) {
        PrimaryButton("Pakai untuk rencana ride", { onUse(time) })
    }
    SecondaryButton("Target waktu per titik", onPace)
}

@Composable
private fun LimitBlock(time: RideTime, limitMin: Int, title: String) {
    val limit = TimeTarget.check(time, limitMin)
    val (background, foreground) = cotColors(limit.status)
    Surface(Modifier.fillMaxWidth(), color = background, contentColor = foreground, shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(Jarak.m)) {
            Text(limit.status.label, style = MaterialTheme.typography.headlineSmall)
            Text(
                "$title. Butuh rata-rata ${formatNumber((limit.neededKmh * 10).roundToInt() / 10.0)} km/jam, termasuk berhenti.",
                style = MaterialTheme.typography.bodyLarge,
            )
            if (limit.status == CotStatus.TIDAK_MUAT) {
                Text(
                    "Perkiraanmu lewat ${formatMinutes(time.expectedMin - limitMin)} dari batas.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun AdviceList(ui: CoachUi) {
    SectionTitle("Yang perlu dilatih")
    if (ui.advice.isEmpty()) BodyText("Dari data yang ada, tidak ada yang perlu dibenahi. Lanjutkan pola sekarang.")
    ui.advice.forEach { advice ->
        val text = advice.text(ui.settings)
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(text.title, style = MaterialTheme.typography.titleMedium)
            Text(text.detail, style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (ui.nextMaxKm != null && ui.advice.none { it is Advice.Comeback || it is Advice.Spike || it is Advice.NeedRides }) {
        BodyText("Ride berikutnya paling jauh ${ui.nextMaxKm} km, supaya naiknya tidak lebih dari 10 persen.")
    }
}

@Composable
private fun GoalPlan(ui: CoachUi, onPickDate: () -> Unit) {
    val date = ui.settings.goalDate
    val km = ui.form.km
    SectionTitle("Menuju event")
    LinkRow("Tanggal event", date?.let(::formatShortDate) ?: "Isi untuk melihat target ride tiap minggu", onPickDate)
    if (date == null) return
    val plan = km?.let { LongRide.buildUp(it, date, ui.rides, ui.today) }
    when {
        !date.isAfter(ui.today) -> BodyText("Tanggalnya sudah lewat. Ganti kalau ada event berikutnya.")
        km == null -> BodyText("Isi jaraknya dulu di atas.")
        plan == null -> BodyText("Belum ada ride berjarak dalam 90 hari terakhir sebagai titik awal. Mulai dari ride pendek, lalu isi jaraknya di Riwayat.")
        else -> {
            Text(plan.summary(km), style = MaterialTheme.typography.bodyLarge)
            Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
                plan.weeks.take(SHOWN_WEEKS).forEach { week ->
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(week.label, style = MaterialTheme.typography.titleMedium)
                        BodyText("Mulai ${formatShortDate(week.monday)}")
                    }
                }
            }
            val rest = plan.weeks.size - SHOWN_WEEKS
            if (rest > 0) BodyText("Masih ada $rest minggu lagi setelah ini. Rencananya dihitung ulang dari ride yang benar-benar kamu jalani.")
        }
    }
}

@Composable
private fun Ladder(times: List<RideTime>) {
    SectionTitle("COT untuk jarak lain")
    BodyText("Untuk rute datar.")
    Column {
        times.forEach { time ->
            Column(Modifier.padding(vertical = Jarak.s).semantics(mergeDescendants = true) {}) {
                Row(Modifier.fillMaxWidth()) {
                    Text("${formatNumber(time.km)} km", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text(formatMinutes(time.targetMin), style = MaterialTheme.typography.titleMedium)
                }
                BodyText("Perkiraan ${formatMinutes(time.expectedMin)}")
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun Method() {
    SectionTitle("Cara hitungnya")
    BodyText("Semua dihitung di HP dari log ride, tanpa internet dan tanpa AI. Tiap 100 m tanjakan dianggap 3 km datar. COT adalah perkiraan ditambah cadangan 10 persen, atau 20 persen kalau datanya kurang.")
    BodyText("Batas naik 10 persen berasal dari studi pada pelari, belum dari pesepeda. Rata-rata HR satu ride juga hanya gambaran kasar. Ini bukan saran medis: kalau dada nyeri, pusing, atau sesak, berhenti dan cari bantuan.")
}

@OptIn(ExperimentalMaterial3Api::class)
private class DatesAfter(private val today: LocalDate) : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis > today.toEpochDay() * DAY_MS
    override fun isSelectableYear(year: Int) = year >= today.year
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(initial: LocalDate?, today: LocalDate, onConfirm: (LocalDate?) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = initial?.takeIf { it.isAfter(today) }?.let { it.toEpochDay() * DAY_MS },
        yearRange = today.year..today.year + 2,
        selectableDates = remember(today) { DatesAfter(today) },
    )
    val picked = picker.selectedDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { picked?.let { onConfirm(LocalDate.ofEpochDay(it / DAY_MS)) } }, enabled = picked != null) { Text("Simpan tanggal") }
        },
        dismissButton = {
            if (initial != null) TextButton(onClick = { onConfirm(null) }) { Text("Hapus tanggal") }
            else TextButton(onClick = onDismiss) { Text("Batal") }
        },
    ) {
        // Judul bawaan terpotong di layar HP, jadi diganti yang lebih kecil
        DatePicker(
            picker,
            Modifier.verticalScroll(rememberScrollState()),
            headline = {
                Text(
                    picked?.let { formatShortDate(LocalDate.ofEpochDay(it / DAY_MS)) } ?: "Belum dipilih",
                    Modifier.padding(start = Jarak.l, bottom = Jarak.m),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
        )
    }
}
