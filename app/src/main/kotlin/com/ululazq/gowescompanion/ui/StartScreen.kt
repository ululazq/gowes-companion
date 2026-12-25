package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.FetchStatus
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.domain.CotStatus
import com.ululazq.gowescompanion.domain.HourForecast
import com.ululazq.gowescompanion.domain.StartAdvisor
import com.ululazq.gowescompanion.domain.StartAvoid
import com.ululazq.gowescompanion.domain.StartOption
import com.ululazq.gowescompanion.domain.StartReason
import com.ululazq.gowescompanion.domain.Verdict
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private const val DEFAULT_RIDE_MIN = 180

enum class StartDay(val label: String) { TODAY("Hari ini"), TOMORROW("Besok") }

/** [picked] hanya berlaku untuk hari yang sedang dilihat. */
data class StartChoice(val day: StartDay, val picked: LocalTime? = null)

class StartUi(val settings: Settings, hours: List<HourForecast>, val status: FetchStatus, val choice: StartChoice, now: LocalDateTime) {
    val durationMin: Int = settings.plannedMinutes ?: DEFAULT_RIDE_MIN
    val date = now.toLocalDate().plusDays(if (choice.day == StartDay.TODAY) 0 else 1)
    val hasForecast = hours.isNotEmpty()
    val options: List<StartOption> =
        StartAdvisor.options(date, now, hours, durationMin, settings.bufferMin, ZoneId.systemDefault()) { settings.nextPrayer(it)?.time }
    val best: StartOption? = StartAdvisor.best(options, settings.startTime)
    val avoid: StartAvoid? = best?.let { StartAdvisor.avoid(options, it) }
    val picked: StartOption? = options.find { it.start == choice.picked } ?: best
}

class StartViewModel(private val container: AppContainer) : ViewModel() {
    private val now = MutableStateFlow(LocalDateTime.now())
    private val choice = MutableStateFlow(StartChoice(StartDay.TOMORROW))

    val ui = combine(container.settings.settings, container.autoConditions.hours, container.autoConditions.state, choice, now) { s, hours, auto, choice, now ->
        StartUi(s, hours, auto.status, choice, now)
    }.loadableIn(this)

    fun refresh(force: Boolean) {
        now.value = LocalDateTime.now()
        container.receiverScope.launch { container.autoConditions.refresh(force) }
    }

    fun choose(next: StartChoice) { choice.value = next }

    fun use(time: LocalTime) { viewModelScope.launch { container.settings.update { it.copy(startTime = time) } } }
}

@Composable
fun StartScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { StartViewModel(it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh(force = false)
        onPauseOrDispose { }
    }
    AppScaffold("Jam start terbaik", onBack = onBack) { padding ->
        LoadableContent(state, padding) { ui ->
            ScreenColumn(padding) {
                ChoiceRow(StartDay.entries, ui.choice.day, { it.label }, { viewModel.choose(StartChoice(it)) })
                val picked = ui.picked
                if (ui.best == null || picked == null) {
                    NoOptions(ui, onFetch = { viewModel.refresh(force = true) })
                } else {
                    BestStart(ui, ui.best)
                    UseButton(picked, ui.settings.startTime, viewModel::use)
                    Options(ui, picked) { viewModel.choose(ui.choice.copy(picked = it)) }
                    StartMethod(ui)
                }
            }
        }
    }
}

@Composable
private fun NoOptions(ui: StartUi, onFetch: () -> Unit) {
    when {
        !ui.settings.autoConditions -> BodyText("Fitur ini butuh prakiraan. Nyalakan AQI dan cuaca otomatis di Pengaturan.")
        ui.status == FetchStatus.LOADING -> BodyText("Mengambil prakiraan...")
        !ui.hasForecast -> {
            BodyText("Prakiraan belum ada. Sambungkan internet, lalu ambil lagi.")
            SecondaryButton("Ambil prakiraan", onFetch)
        }
        ui.choice.day == StartDay.TODAY -> BodyText("Jam start untuk hari ini sudah lewat semua. Lihat pilihan besok.")
        else -> BodyText("Prakiraannya belum mencakup ride ${formatMinutes(ui.durationMin)} di hari itu.")
    }
}

@Composable
private fun BestStart(ui: StartUi, best: StartOption) {
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        BodyText(formatLongDate(ui.date))
        Text("Start ${formatClock(best.start)}", style = MaterialTheme.typography.displayMedium)
        Text(
            if (best.good) "Selesai sekitar ${formatClock(best.finish)}. ${best.facts()}."
            else "Tidak ada jam yang benar-benar pas. Ini yang paling mending, tapi ${best.problems().joinToString(", ")}.",
            style = MaterialTheme.typography.bodyLarge,
        )
        ui.avoid?.let { avoid ->
            Text(
                "Hindari ${avoid.range()}, ${avoid.text(best)}.",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun UseButton(picked: StartOption, current: LocalTime, onUse: (LocalTime) -> Unit) {
    if (picked.start == current) BodyText("Jam start rencanamu sudah ${formatClock(current)}.")
    else PrimaryButton("Pakai jam ${formatClock(picked.start)}", { onUse(picked.start) })
}

@Composable
private fun Options(ui: StartUi, picked: StartOption, onPick: (LocalTime) -> Unit) {
    Column(Modifier.selectableGroup()) {
        SectionTitle("Semua pilihan")
        ui.options.forEach { option ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(option == picked, role = Role.RadioButton) { onPick(option.start) }
                    .heightIn(min = 72.dp)
                    .padding(vertical = Jarak.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Jarak.m),
            ) {
                RadioButton(selected = option == picked, onClick = null)
                Column(Modifier.weight(1f)) {
                    val range = "${formatClock(option.start)} sampai ${formatClock(option.finish)}"
                    Text(if (option == ui.best) "$range, paling pas" else range, style = MaterialTheme.typography.titleMedium)
                    BodyText(option.facts())
                    val problems = option.problems()
                    if (problems.isNotEmpty()) {
                        Text(
                            problems.joinToString(", ").replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun StartMethod(ui: StartUi) {
    BodyText(
        "Dihitung untuk ride ${formatMinutes(ui.durationMin)}, sesuai rencana di Bekal. Urutan pertimbangannya: putusan AQI dan hujan, " +
            "batas sholat, peluang hujan, panas, lalu udara paling bersih.",
    )
    BodyText(
        "Angka AQI resmi dirata-rata 24 jam, jadi hampir sama di semua jam. Yang dibandingkan antar jam adalah PM2.5, debu halus " +
            "dalam mikrogram per meter kubik. Makin kecil makin bersih. Datanya model, bukan sensor di dekatmu.",
    )
}

private fun StartOption.facts(): String = listOfNotNull(
    outlook.pm25?.let { "PM2.5 $it" } ?: "AQI ${outlook.aqi}",
    outlook.rainChance?.let { "peluang hujan $it%" },
    outlook.feelsLikeMax?.let { "terasa sampai $it°C" },
).joinToString(", ")

private fun StartOption.problems(): List<String> = buildList {
    when (verdict) {
        Verdict.GAS -> Unit
        Verdict.GAS_HATI_HATI -> add("ada gerimis")
        else -> add("putusannya ${verdict.title}")
    }
    when (cot) {
        CotStatus.TIDAK_MUAT -> add("finisnya lewat batas sholat")
        CotStatus.MEPET -> add("mepet batas sholat")
        CotStatus.CEK_JAM -> add("batas sholatnya belum diketahui")
        else -> Unit
    }
    if (rainLikely) add("peluang hujannya besar")
    if (tooHot) add("terlalu panas")
}

private fun StartAvoid.range(): String =
    if (from == until) formatClock(from) else "${formatClock(from)} sampai ${formatClock(until)}"

private fun StartAvoid.text(best: StartOption): String = when (reason) {
    StartReason.VERDICT -> options.first().verdict.let { if (it == Verdict.GAS_HATI_HATI) "ada gerimis" else "putusannya ${it.title}" }
    StartReason.PRAYER -> when (options.first().cot) {
        CotStatus.MEPET -> "mepet batas sholat"
        CotStatus.CEK_JAM -> "batas sholatnya belum diketahui"
        else -> "finisnya lewat batas sholat"
    }
    StartReason.RAIN -> "peluang hujannya sampai ${options.maxOf { it.outlook.rainChance ?: 0 }}%"
    StartReason.HEAT -> "terasa sampai ${options.maxOf { it.outlook.feelsLikeMax ?: 0 }}°C"
    StartReason.AIR -> "PM2.5 naik dari ${best.outlook.pm25} ke ${options.maxOf { it.outlook.pm25 ?: 0 }}"
}
