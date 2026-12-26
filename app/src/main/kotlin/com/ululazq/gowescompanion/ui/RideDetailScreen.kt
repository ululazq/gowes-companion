package com.ululazq.gowescompanion.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.ululazq.gowescompanion.data.HeartDao
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.data.RideDao
import com.ululazq.gowescompanion.data.RideFiles
import com.ululazq.gowescompanion.data.RideTrack
import com.ululazq.gowescompanion.data.TrackDao
import com.ululazq.gowescompanion.domain.Complaint
import com.ululazq.gowescompanion.domain.GpsTrack
import com.ululazq.gowescompanion.domain.HeartTotals
import com.ululazq.gowescompanion.domain.RideSource
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.domain.TrackCoverage
import com.ululazq.gowescompanion.domain.TrackTotals
import com.ululazq.gowescompanion.ride.RideController
import com.ululazq.gowescompanion.ride.roundedKm
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.KontrolNetral
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class LogForm(
    val distance: String, val hrAvg: String, val hrMax: String, val elevation: String, val notes: String,
    val effort: Int? = null, val complaints: Set<Complaint> = emptySet(),
) {
    val distanceKm get() = parseNumber(distance)?.takeIf { it > 0 && it <= 1000 }
    val elevationM get() = elevation.trim().toIntOrNull()?.takeIf { it in 0..20_000 }
    val hrAvgValue get() = hrAvg.toBpm()
    val hrMaxValue get() = hrMax.toBpm()

    val distanceError get() = "Isi angka, misalnya 58,29".takeIf { distance.isNotBlank() && distanceKm == null }
    val elevationError get() = "Isi angka bulat dalam meter".takeIf { elevation.isNotBlank() && elevationM == null }
    val hrAvgError get() = BPM_ERROR.takeIf { hrAvg.isNotBlank() && hrAvgValue == null }
    val hrMaxError: String?
        get() {
            val avg = hrAvgValue
            val max = hrMaxValue
            return when {
                hrMax.isNotBlank() && max == null -> BPM_ERROR
                avg != null && max != null && max < avg -> "HR maks lebih kecil dari rata-rata"
                else -> null
            }
        }
    val canSave get() = distanceError == null && hrAvgError == null && hrMaxError == null && elevationError == null

    private fun String.toBpm() = trim().toIntOrNull()?.takeIf { it in 30..240 }

    private companion object {
        const val BPM_ERROR = "Isi angka bulat 30 sampai 240"
    }
}

data class DetailUi(val ride: Ride?, val form: LogForm, val track: RideTrack?, val hasTrace: Boolean, val heart: HeartTotals?)

class RideDetailViewModel(
    private val rideId: Long,
    private val rides: RideDao,
    private val controller: RideController,
    private val files: RideFiles,
    tracks: TrackDao,
    hearts: HeartDao,
) : ViewModel() {
    private val edited = MutableStateFlow<LogForm?>(null)

    val ui = combine(
        rides.observe(rideId), edited, tracks.observe(rideId), tracks.observeHasTrace(rideId), hearts.observe(rideId),
    ) { ride, form, track, hasTrace, heart ->
        DetailUi(ride, form ?: ride.toForm(), track, hasTrace, heart?.totals)
    }.loadableIn(this)

    /** Null berarti belum mengekspor, false berarti gagal. */
    private val _exported = MutableStateFlow<Boolean?>(null)
    val exported = _exported.asStateFlow()

    fun export(uri: Uri, ride: Ride) {
        viewModelScope.launch {
            _exported.value = try {
                files.exportGpx(uri, rideId, "Ride ${formatShortDate(localDateOf(ride.startedAt))}")
                true
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
    }

    fun edit(form: LogForm) { edited.value = form }

    fun save(form: LogForm, onDone: () -> Unit) {
        if (!form.canSave) return
        viewModelScope.launch {
            val ride = rides.get(rideId) ?: return@launch
            rides.update(
                ride.copy(
                    distanceKm = form.distanceKm,
                    hrAvg = form.hrAvgValue,
                    hrMax = form.hrMaxValue,
                    elevationM = form.elevationM,
                    notes = form.notes.trim(),
                    effort = form.effort,
                    complaints = Complaint.encode(form.complaints),
                ),
            )
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        viewModelScope.launch {
            rides.deleteFinished(rideId)
            onDone()
        }
    }

    fun resume(onDone: () -> Unit) {
        viewModelScope.launch {
            if (controller.active.first() == null) controller.resume(rideId)
            onDone()
        }
    }

    private fun Ride?.toForm() = LogForm(
        distance = this?.distanceKm?.let(::formatNumber).orEmpty(),
        hrAvg = this?.hrAvg?.toString().orEmpty(),
        hrMax = this?.hrMax?.toString().orEmpty(),
        elevation = this?.elevationM?.toString().orEmpty(),
        notes = this?.notes.orEmpty(),
        effort = this?.effort,
        complaints = Complaint.decode(this?.complaints.orEmpty()),
    )
}

private const val RESUME_WINDOW_MS = 10 * 60_000L

@Composable
fun RideDetailScreen(rideId: Long, onBack: () -> Unit, onResumed: () -> Unit) {
    val viewModel = appViewModel { RideDetailViewModel(rideId, it.rides, it.rideController, it.rideFiles, it.tracks, it.hearts) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val exported by viewModel.exported.collectAsStateWithLifecycle()
    var askDelete by rememberSaveable { mutableStateOf(false) }

    AppScaffold(
        "Ringkasan ride",
        onBack = onBack,
        actions = {
            IconButton(onClick = { askDelete = true }) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = "Hapus ride")
            }
        },
    ) { padding ->
        LoadableContent(state, padding) { ui ->
            val ride = ui.ride
            val endedAt = ride?.endedAt
            if (ride == null || endedAt == null) {
                CenterMessage(if (ride == null) "Ride ini sudah dihapus." else "Ride ini masih berjalan.", padding)
            } else {
                ScreenColumn(padding) {
                    Summary(ride, endedAt)
                    if (ride.source == RideSource.APP && System.currentTimeMillis() - endedAt in 0 until RESUME_WINDOW_MS) {
                        SecondaryButton("Belum selesai, lanjutkan ride", { viewModel.resume(onResumed) })
                    }
                    EffortFields(ui.form, viewModel::edit)
                    ui.track?.let { GpsSummary(it.totals, it.path, ride, endedAt, ui.form, viewModel::edit) }
                    ExportGpx(ride, ui.track, ui.hasTrace, exported) { viewModel.export(it, ride) }
                    ui.heart?.let { HeartSummary(it, endedAt - ride.startedAt, ui.form, viewModel::edit) }
                    SectionTitle("Isi log")
                    LogFields(ui.form, viewModel::edit)
                    PrimaryButton("Simpan log", { viewModel.save(ui.form, onBack) }, enabled = ui.form.canSave)
                }
            }
        }
    }

    if (askDelete) {
        ConfirmDialog(
            title = "Hapus ride ini?",
            text = "Ringkasan dan catatannya hilang permanen dari HP.",
            confirm = "Hapus ride",
            onConfirm = { askDelete = false; viewModel.delete(onBack) },
            onDismiss = { askDelete = false },
        )
    }
}

@Composable
private fun Summary(ride: Ride, endedAt: Long) {
    val type = MaterialTheme.typography
    val eatIgnored = ride.eat.ignoredAt(endedAt)
    val drinkIgnored = ride.drink.ignoredAt(endedAt)
    InfoCard {
        BodyText("${formatShortDate(localDateOf(ride.startedAt))}, ${formatClock(ride.startedAt)} sampai ${formatClock(endedAt)}")
        StatRow(Modifier.padding(vertical = Jarak.s)) {
            val duration = endedAt - ride.startedAt
            CardStat("Waktu", formatCompactDuration(duration))
            ride.distanceKm?.let { CardStat("Jarak", formatNumber(it), "km") }
            averageKmh(ride.distanceKm, duration)?.let { CardStat("Rata-rata", formatKm(it), "km/jam") }
        }
        if (ride.source == RideSource.STRAVA) {
            Text("Diimpor dari Strava", style = type.titleMedium)
        } else {
            Text("Makan ${ride.eat.count} kali, minum ${ride.drink.count} kali", style = type.titleMedium)
            val ignored = "Pengingat diabaikan: makan $eatIgnored, minum $drinkIgnored."
            when {
                eatIgnored > 0 -> StatusText(Nada.PERINGATAN, ignored)
                drinkIgnored > 0 -> BodyText(ignored)
                else -> BodyText("Tidak ada pengingat yang diabaikan.")
            }
        }
        ride.verdict?.let { BodyText("Putusan pagi itu: ${it.title}") }
    }
}

@Composable
private fun EffortFields(form: LogForm, onEdit: (LogForm) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
        SectionTitle("Seberapa capek?")
        BodyText(form.effort?.let(::effortText) ?: "1 sangat ringan, 10 sudah tidak sanggup lagi. Nilai seluruh ride, bukan bagian terberatnya.")
        ChoiceRow(
            (1..10).toList(), form.effort, { "$it" },
            { onEdit(form.copy(effort = if (form.effort == it) null else it)) },
            perRow = 5, spoken = ::effortText,
        )
        BodyText("Ada keluhan? Pilih semua yang terasa.", Modifier.padding(top = Jarak.s))
        MultiChoice(Complaint.entries, form.complaints, { it.label }, { onEdit(form.copy(complaints = it)) })
    }
}

private fun effortText(effort: Int): String = "$effort dari 10, " + when (effort) {
    in 1..4 -> "santai"
    in 5..6 -> "sedang"
    in 7..8 -> "berat"
    else -> "habis-habisan"
}

@Composable
private fun GpsSummary(totals: TrackTotals, path: String, ride: Ride, endedAt: Long, form: LogForm, onEdit: (LogForm) -> Unit) {
    val coverage = GpsTrack.coverage(totals, ride.startedAt, endedAt) ?: return
    val points = remember(path) { RouteMath.decode(path) }
    val km = formatNumber(totals.roundedKm)
    SectionTitle("Rekaman GPS")
    Text(
        listOfNotNull("$km km", totals.movingKmh?.let { "rata-rata jalan ${formatKm(it)} km/jam" }).joinToString(", "),
        style = MaterialTheme.typography.titleMedium,
    )
    val problem = when (coverage) {
        TrackCoverage.LENGKAP -> null
        TrackCoverage.TELAT_MULAI -> "GPS baru merekam ${formatDuration((totals.firstAt ?: ride.startedAt) - ride.startedAt)} setelah start, jadi jarak aslinya lebih jauh."
        TrackCoverage.SEMPAT_HILANG -> "Sinyal sempat hilang, dan ${formatKm(totals.gapKm)} km ditarik garis lurus. Jarak aslinya bisa lebih jauh."
        TrackCoverage.BERHENTI_DULUAN -> "Rekaman berhenti jam ${formatClock(totals.seenAt ?: endedAt)}, sebelum ride selesai."
    }
    if (problem != null) BodyText(problem)
    if (form.distance != km && (problem != null || form.distance.isBlank())) {
        SecondaryButton("Pakai $km km untuk log", { onEdit(form.copy(distance = km)) })
    }
    if (points.size >= 2) RouteMap(points, "Jalur ride, $km km")
}

@Composable
private fun ExportGpx(ride: Ride, track: RideTrack?, hasTrace: Boolean, exported: Boolean?, onExport: (Uri) -> Unit) {
    if (!hasTrace) {
        if (track?.path.orEmpty().isNotEmpty()) BodyText("Ekspor GPX hanya untuk ride yang direkam mulai versi 0.9.")
        return
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri -> uri?.let(onExport) }
    val name = remember(ride.startedAt) {
        DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT).format(Instant.ofEpochMilli(ride.startedAt).atZone(ZoneId.systemDefault()))
    }
    SecondaryButton("Ekspor ke GPX", { saver.launch("gowes-$name.gpx") })
    when (exported) {
        null -> BodyText("Untuk diunggah ke Strava atau Komoot. File ini berisi jalur lengkapmu, termasuk titik awal dan akhirnya.")
        true -> StatusText(Nada.AMAN, "GPX tersimpan. Unggah lewat situs Strava atau Komoot.", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        false -> ErrorText("File tidak bisa ditulis. Pilih folder lain, misalnya Download.")
    }
}

@Composable
private fun HeartSummary(heart: HeartTotals, rideMs: Long, form: LogForm, onEdit: (LogForm) -> Unit) {
    val avg = heart.avg ?: return
    SectionTitle("Detak jantung dari band")
    Text("Rata-rata $avg bpm, maks ${heart.max} bpm", style = MaterialTheme.typography.titleMedium)
    val read = formatDuration(heart.seconds * 1000L)
    BodyText(
        if (heart.covers(rideMs)) "${formatDuration(heart.aboveSec * 1000L)} di atas batas Zone 2."
        else "Band hanya terbaca $read dari ${formatDuration(rideMs)}, jadi angkanya belum tentu mewakili seluruh ride.",
    )
    if (form.hrAvg != "$avg" || form.hrMax != "${heart.max}") {
        SecondaryButton("Pakai angka ini untuk log", { onEdit(form.copy(hrAvg = "$avg", hrMax = "${heart.max}")) })
    }
}

@Composable
private fun LogFields(form: LogForm, onEdit: (LogForm) -> Unit) {
    NumberField("Jarak", form.distance, { onEdit(form.copy(distance = it)) }, unit = "km", error = form.distanceError, decimal = true)
    NumberField("HR rata-rata", form.hrAvg, { onEdit(form.copy(hrAvg = it)) }, unit = "bpm", error = form.hrAvgError)
    NumberField("HR maks", form.hrMax, { onEdit(form.copy(hrMax = it)) }, unit = "bpm", error = form.hrMaxError)
    NumberField("Total tanjakan", form.elevation, { onEdit(form.copy(elevation = it)) }, unit = "m", error = form.elevationError)
    KontrolNetral {
        OutlinedTextField(
            value = form.notes,
            onValueChange = { onEdit(form.copy(notes = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Catatan") },
            supportingText = { Text("Misalnya kondisi kaki, rute, atau apa yang dimakan", style = MaterialTheme.typography.bodyMedium) },
            minLines = 3,
            shape = MaterialTheme.shapes.small,
        )
    }
}
