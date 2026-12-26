package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.DayConditions
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.domain.RideDistance
import com.ululazq.gowescompanion.domain.RideSource
import com.ululazq.gowescompanion.domain.RideStats
import com.ululazq.gowescompanion.domain.RideTotals
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

private const val RECENT_VERDICTS = 14
private val BarHeight = 72.dp
private val dayLabels = listOf("Sn", "Sl", "Rb", "Km", "Jm", "Sb", "Mg")
private val dayNames = listOf("Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu")

data class HistoryUi(
    val rides: List<Ride>,
    val totals: RideTotals,
    val week: List<Double>,
    val paths: Map<Long, String>,
    val verdicts: List<DayConditions>,
)

class HistoryViewModel(container: AppContainer) : ViewModel() {
    val ui = combine(
        container.rides.observeFinished(),
        container.conditions.observeRecent(RECENT_VERDICTS),
        container.tracks.observePaths().distinctUntilChanged(),
    ) { list, verdicts, paths ->
        val distances = list.mapNotNull { ride -> ride.distanceKm?.let { RideDistance(localDateOf(ride.startedAt), it) } }
        val today = LocalDate.now()
        HistoryUi(
            list, RideStats.totals(distances, today), RideStats.week(distances, today),
            paths.associate { it.rideId to it.path }, verdicts,
        )
    }.loadableIn(this)
}

@Composable
fun HistoryScreen(onOpenRide: (Long) -> Unit, onOpenData: () -> Unit) {
    val viewModel = appViewModel { HistoryViewModel(it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    AppScaffold("Riwayat", actions = { TextAction("Ekspor/impor", onOpenData) }) { padding ->
        LoadableContent(state, padding) { ui ->
            if (ui.rides.isEmpty() && ui.verdicts.isEmpty()) {
                CenterMessage("Belum ada ride. Riwayat Strava bisa diambil lewat Ekspor/impor.", padding)
            } else {
                HistoryList(ui, onOpenRide, Modifier.padding(padding))
            }
        }
    }
}

@Composable
private fun HistoryList(ui: HistoryUi, onOpenRide: (Long) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 640.dp).fillMaxSize().padding(horizontal = Jarak.m),
            contentPadding = PaddingValues(bottom = Jarak.xl),
            verticalArrangement = Arrangement.spacedBy(Jarak.sm),
        ) {
            if (ui.rides.isEmpty()) {
                item(key = "kosong") { BodyText("Belum ada ride.") }
            } else {
                item(key = "minggu") { WeekSummary(ui.totals, ui.week) }
                items(ui.rides, key = { it.id }) { ride ->
                    RideCard(ride, ui.paths[ride.id].orEmpty(), { onOpenRide(ride.id) })
                }
            }
            if (ui.verdicts.isNotEmpty()) {
                item(key = "putusan") {
                    MoreInfo("Putusan harian") {
                        ui.verdicts.forEach { VerdictRow(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekSummary(totals: RideTotals, week: List<Double>) {
    Column(Modifier.padding(horizontal = Jarak.xs), verticalArrangement = Arrangement.spacedBy(Jarak.m)) {
        Stat("Minggu ini", formatNumber(totals.weekKm), unit = "km", style = MaterialTheme.typography.displayMedium)
        WeekBars(week)
        StatRow(Modifier.padding(bottom = Jarak.xs)) {
            CardStat("Bulan ini", formatNumber(totals.monthKm), "km")
            totals.longestKm?.let { CardStat("Ride terpanjang", formatNumber(it), "km") }
        }
    }
}

@Composable
private fun WeekBars(week: List<Double>) {
    val longest = week.max()
    val ridden = week.withIndex().filter { it.value > 0 }.joinToString { (i, km) -> "${dayNames[i]} ${formatNumber(km)} km" }
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = ridden.ifEmpty { "Belum ada jarak minggu ini" } },
        verticalAlignment = Alignment.Bottom,
    ) {
        week.forEachIndexed { i, km ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
                val height = if (km > 0) (BarHeight * (km / longest).toFloat()).coerceAtLeast(Jarak.s) else Jarak.xs
                Box(
                    Modifier
                        .width(22.dp)
                        .height(height)
                        .background(if (km > 0) colors.onSurface else colors.outline, MaterialTheme.shapes.extraSmall),
                )
                Text(dayLabels[i], style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun RideCard(ride: Ride, path: String, onClick: () -> Unit) {
    val duration = (ride.endedAt ?: ride.startedAt) - ride.startedAt
    val km = ride.distanceKm
    val date = formatShortDate(localDateOf(ride.startedAt))
    JourneyCard(
        title = ride.title,
        path = path,
        onClick = onClick,
        detail = if (ride.source == RideSource.STRAVA) "$date, dari Strava" else date,
    ) {
        CardStat("Jarak", km?.let(::formatNumber) ?: "Isi", km?.let { "km" })
        CardStat("Waktu", formatCompactDuration(duration))
        averageKmh(km, duration)?.let { CardStat("Rata-rata", formatKm(it), "km/jam") }
    }
}

/** Termasuk waktu berhenti, karena jarak yang diketik sendiri tidak punya catatan kapan sepedanya diam. */
fun averageKmh(km: Double?, durationMs: Long): Double? =
    if (km == null || durationMs < 60_000L) null else km / (durationMs / 3_600_000.0)

/** Strava punya nama ride. Ride dari app dinamai dari jam mulainya. */
private val Ride.title: String
    get() {
        val name = notes.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        if (source == RideSource.STRAVA && name != null) return name
        return when (Instant.ofEpochMilli(startedAt).atZone(ZoneId.systemDefault()).hour) {
            in 3..10 -> "Gowes pagi"
            in 11..14 -> "Gowes siang"
            in 15..17 -> "Gowes sore"
            else -> "Gowes malam"
        }
    }

@Composable
private fun VerdictRow(day: DayConditions) {
    Row(horizontalArrangement = Arrangement.spacedBy(Jarak.sm)) {
        Icon(painterResource(day.verdict.icon), contentDescription = null, tint = day.verdict.nada.color)
        Column {
            Text(day.verdict.title, style = MaterialTheme.typography.titleMedium)
            BodyText("${formatShortDate(LocalDate.parse(day.date))}, ${day.summary}")
        }
    }
}
