package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ululazq.gowescompanion.data.ConditionsRepository
import com.ululazq.gowescompanion.data.DayConditions
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.data.RideDao
import com.ululazq.gowescompanion.domain.RideDistance
import com.ululazq.gowescompanion.domain.RideSource
import com.ululazq.gowescompanion.domain.RideStats
import com.ululazq.gowescompanion.domain.RideTotals
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import kotlinx.coroutines.flow.combine

private const val RECENT_VERDICTS = 14

data class HistoryUi(val rides: List<Ride>, val totals: RideTotals, val verdicts: List<DayConditions>)

class HistoryViewModel(rides: RideDao, conditions: ConditionsRepository) : ViewModel() {
    val ui = combine(rides.observeFinished(), conditions.observeRecent(RECENT_VERDICTS)) { list, verdicts ->
        val distances = list.mapNotNull { ride -> ride.distanceKm?.let { RideDistance(localDateOf(ride.startedAt), it) } }
        HistoryUi(list, RideStats.totals(distances, LocalDate.now()), verdicts)
    }.loadableIn(this)
}

@Composable
fun HistoryScreen(onOpenRide: (Long) -> Unit, onOpenData: () -> Unit) {
    val viewModel = appViewModel { HistoryViewModel(it.rides, it.conditions) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    AppScaffold("Riwayat", actions = { TextAction("Ekspor/impor", onOpenData) }) { padding ->
        LoadableContent(state, padding) { ui ->
            if (ui.rides.isEmpty() && ui.verdicts.isEmpty()) {
                CenterMessage("Belum ada ride. Tekan Mulai Ride di tab Hari Ini, nanti ringkasannya muncul di sini. Riwayat Strava bisa diambil lewat Ekspor/impor.", padding)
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
            contentPadding = PaddingValues(top = Jarak.s, bottom = Jarak.xl),
        ) {
            if (ui.rides.isNotEmpty()) {
                item(key = "total") { Totals(ui.totals) }
                item(key = "judul-ride") { SectionTitle("Semua ride", Modifier.padding(bottom = Jarak.s)) }
                itemsIndexed(ui.rides, key = { _, ride -> ride.id }) { i, ride ->
                    GroupPart(first = i == 0, last = i == ui.rides.lastIndex) {
                        LinkRow(rideTitle(ride), rideDetail(ride), { onOpenRide(ride.id) })
                        if (i < ui.rides.lastIndex) RowDivider()
                    }
                }
            }
            if (ui.verdicts.isNotEmpty()) {
                item(key = "judul-putusan") { SectionTitle("Putusan harian", Modifier.padding(bottom = Jarak.s)) }
                itemsIndexed(ui.verdicts, key = { _, day -> day.date }) { i, day ->
                    GroupPart(first = i == 0, last = i == ui.verdicts.lastIndex) {
                        VerdictRow(day)
                        if (i < ui.verdicts.lastIndex) RowDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun VerdictRow(day: DayConditions) {
    Row(Modifier.padding(horizontal = Jarak.m, vertical = Jarak.sm), horizontalArrangement = Arrangement.spacedBy(Jarak.sm)) {
        Icon(painterResource(day.verdict.icon), contentDescription = null, tint = day.verdict.nada.color)
        Column {
            Text(day.verdict.title, style = MaterialTheme.typography.titleMedium)
            BodyText("${formatShortDate(LocalDate.parse(day.date))}, ${day.summary}")
        }
    }
}

@Composable
private fun Totals(totals: RideTotals) {
    val type = MaterialTheme.typography
    InfoCard {
        BodyText("Minggu ini")
        Text("${formatNumber(totals.weekKm)} km", style = type.headlineSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(Jarak.xl), modifier = Modifier.padding(top = Jarak.s)) {
            Column {
                BodyText("Bulan ini")
                Text("${formatNumber(totals.monthKm)} km", style = type.titleMedium)
            }
            Column {
                BodyText("Ride terpanjang")
                Text(totals.longestKm?.let { "${formatNumber(it)} km" } ?: "Belum ada jarak", style = type.titleMedium)
            }
        }
    }
}

private fun rideTitle(ride: Ride): String =
    ride.distanceKm?.let { "${formatNumber(it)} km" } ?: "Jarak belum diisi"

private fun rideDetail(ride: Ride): String {
    val duration = formatDuration((ride.endedAt ?: ride.startedAt) - ride.startedAt)
    val extra = if (ride.source == RideSource.STRAVA) "dari Strava" else "makan ${ride.eat.count} kali"
    val effort = ride.effort?.let { ", capek $it dari 10" }.orEmpty()
    val base = "${formatShortDate(localDateOf(ride.startedAt))}, $duration, $extra$effort"
    return if (ride.notes.isBlank()) base else "$base. ${ride.notes}"
}
