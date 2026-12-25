package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ululazq.gowescompanion.domain.CotResult
import com.ululazq.gowescompanion.domain.CotStatus
import com.ululazq.gowescompanion.domain.PrayerTimes
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalTime
import java.time.ZoneId

private enum class TimeTarget { PRAYER, START }

val CotStatus.label: String
    get() = when (this) {
        CotStatus.AMAN -> "Aman"
        CotStatus.MEPET -> "Mepet"
        CotStatus.TIDAK_MUAT -> "Tidak muat"
        CotStatus.CEK_JAM -> "Cek lagi jamnya"
    }

@Composable
fun cotColors(status: CotStatus): Pair<Color, Color> {
    val colors = MaterialTheme.colorScheme
    return when (status) {
        CotStatus.AMAN -> colors.tertiaryContainer to colors.onTertiaryContainer
        CotStatus.MEPET -> colors.primaryContainer to colors.onPrimaryContainer
        CotStatus.TIDAK_MUAT, CotStatus.CEK_JAM -> colors.errorContainer to colors.onErrorContainer
    }
}

@Composable
fun CotScreen(viewModel: PlanViewModel, onBack: () -> Unit, onPlace: () -> Unit) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<TimeTarget?>(null) }

    AppScaffold("COT sholat", onBack = onBack) { padding ->
        LoadableContent(state, padding) { plan ->
            val s = plan.settings
            ScreenColumn(padding) {
                SwitchRow(
                    "Jam sholat otomatis", s.autoPrayer, { on -> viewModel.updateSettings { it.copy(autoPrayer = on) } },
                    detail = "Dihitung di HP, tanpa internet",
                )
                if (s.autoPrayer) {
                    PrayerSchedule(plan)
                    LinkRow("Lokasi", s.place.name, onPlace)
                } else {
                    LinkRow(
                        "Jam sholat berikutnya", s.prayerTime?.let(::formatClock) ?: "Belum diisi. Ketuk untuk isi.",
                        onClick = { editing = TimeTarget.PRAYER },
                    )
                }
                LinkRow("Jam start", formatClock(s.startTime), onClick = { editing = TimeTarget.START })
                StepperRow(
                    title = "Buffer sebelum sholat",
                    value = "${s.bufferMin}",
                    name = "buffer",
                    detail = "Menit buat mandi dan siap-siap",
                    onMinus = { viewModel.updateSettings { it.copy(bufferMin = (it.bufferMin - 5).coerceAtLeast(0)) } },
                    onPlus = { viewModel.updateSettings { it.copy(bufferMin = (it.bufferMin + 5).coerceAtMost(180)) } },
                    canMinus = s.bufferMin > 0,
                    canPlus = s.bufferMin < 180,
                )
                CotVerdict(plan, onUseDuration = viewModel::useDuration)
                SectionTitle("Rencana ride")
                PlanFields(plan.form, viewModel::edit)
                BodyText("Selama ride, app memberi peringatan 30 menit sebelum batas aman supaya kamu mulai arah pulang.")
            }
        }
        val ready = (state as? Loadable.Ready)?.data
        editing?.let { target ->
            if (ready == null) return@let
            TimeDialog(
                title = if (target == TimeTarget.PRAYER) "Jam sholat berikutnya" else "Jam start",
                initial = if (target == TimeTarget.PRAYER) ready.settings.prayerTime ?: LocalTime.NOON else ready.settings.startTime,
                onConfirm = { time ->
                    viewModel.updateSettings {
                        if (target == TimeTarget.PRAYER) it.copy(prayerTime = time) else it.copy(startTime = time)
                    }
                    editing = null
                },
                onDismiss = { editing = null },
            )
        }
    }
}

/** Lima jam hari ini. Yang dipakai untuk COT ditandai dengan teks, bukan hanya warna. */
@Composable
private fun PrayerSchedule(plan: PlanUi) {
    val times = remember(plan.today, plan.settings.place) {
        PrayerTimes.of(plan.today, plan.settings.place, ZoneId.systemDefault())
    }
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        times.forEach { (prayer, time) ->
            val next = prayer == plan.prayer?.prayer
            val color = if (next) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            val style = if (next) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                Text(if (next) "${prayer.label}, batas ride ini" else prayer.label, Modifier.weight(1f), color, style = style)
                Text(formatClock(time), color = color, style = style)
            }
        }
    }
}

@Composable
private fun CotVerdict(plan: PlanUi, onUseDuration: (Int) -> Unit) {
    val cot = plan.cot
    if (cot == null) {
        BodyText(
            if (plan.prayer == null) "Isi jam sholat untuk melihat batas finisnya."
            else "Isi durasi atau jarak di bawah untuk melihat perkiraan finis.",
        )
        return
    }
    val (background, foreground) = cotColors(cot.status)
    Surface(Modifier.fillMaxWidth(), color = background, contentColor = foreground, shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(Jarak.m)) {
            Text(cot.status.label, style = MaterialTheme.typography.displaySmall)
            if (cot.status == CotStatus.CEK_JAM) {
                Text(
                    "Jam sholatnya sebelum jam start, atau lebih dari 12 jam lagi.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                Text(
                    "Finis paling lambat ${formatClock(cot.latestFinish)}. Perkiraan finis ${formatClock(cot.estimatedFinish)}.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
    if (cot.status == CotStatus.TIDAK_MUAT) Suggestion(cot, plan.settings.speedKmh, onUseDuration)
}

@Composable
private fun Suggestion(cot: CotResult, speedKmh: Double, onUseDuration: (Int) -> Unit) {
    if (cot.maxDurationMin < 15) {
        BodyText("Tidak ada durasi yang muat. Start lebih pagi, atau ride setelah sholat.")
        return
    }
    val km = (cot.maxDurationMin / 60.0 * speedKmh).toInt()
    BodyText("Yang muat: ${formatMinutes(cot.maxDurationMin)}, sekitar $km km.")
    SecondaryButton("Pakai ${formatMinutes(cot.maxDurationMin)}", onClick = { onUseDuration(cot.maxDurationMin) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(title: String, initial: LocalTime, onConfirm: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val picker = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { TimeInput(picker) },
        confirmButton = { TextButton(onClick = { onConfirm(LocalTime.of(picker.hour, picker.minute)) }) { Text("Simpan jam") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}
