package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Download
import com.ululazq.gowescompanion.data.SavedRoute
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.GuideRoute
import com.ululazq.gowescompanion.domain.GuideText
import com.ululazq.gowescompanion.domain.HourForecast
import com.ululazq.gowescompanion.domain.Place
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.domain.RouteSpot
import com.ululazq.gowescompanion.domain.RouteSpots
import com.ululazq.gowescompanion.domain.RouteWind
import com.ululazq.gowescompanion.domain.SpotKind
import com.ululazq.gowescompanion.domain.SpotSummary
import com.ululazq.gowescompanion.domain.WindMath
import com.ululazq.gowescompanion.domain.WindText
import com.ululazq.gowescompanion.ride.GuideView
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Prakiraannya untuk satu kota, jadi tidak dipakai untuk rute yang jauh dari sana. */
private const val FORECAST_REACH_KM = 50.0
private const val WIND_AHEAD_M = 10_000.0

/** [start] jam mulai yang dipakai menghitung angin tiap bagian rute. */
data class WindUi(val wind: RouteWind, val start: LocalDateTime, val speedKmh: Double, val place: String)

/** [stops] null kalau data singgah belum diunduh. */
data class RouteInfo(val wind: WindUi?, val stops: List<SpotSummary>?)

/** Yang ada di depan saat ride. [wind] plus berarti dari depan, untuk [windKm] berikutnya. */
data class AheadUi(val wind: Int?, val windKm: Int, val stops: List<RouteSpot>, val alongM: Double)

private fun Flow<GuideRoute?>.withSpots(container: AppContainer) =
    combine(this, container.offline.files.filterNotNull().map { it.spots }.distinctUntilChanged()) { route, _ ->
        route to route?.let { container.offline.spotsAlong(it) }
    }

internal fun Place.near(point: GeoPoint) = RouteMath.distanceKm(GeoPoint(latitude, longitude), point) <= FORECAST_REACH_KM

fun routeInfo(container: AppContainer, route: Flow<SavedRoute?>): Flow<RouteInfo> {
    val shape = route.map { it?.line?.ifEmpty { it.points } }.distinctUntilChanged()
        .map { line -> line?.let { GuideRoute(RouteMath.decode(it), emptyList()) }?.takeIf { it.points.size >= 2 } }
    return combine(shape.withSpots(container), container.autoConditions.hours, container.settings.settings) { (guide, spots), hours, s ->
        RouteInfo(guide?.let { windOf(it, hours, s) }, spots?.let { RouteSpots.summary(it, guide?.lengthM ?: 0.0) })
    }.flowOn(Dispatchers.Default)
}

private fun windOf(route: GuideRoute, hours: List<HourForecast>, s: Settings): WindUi? {
    if (!s.place.near(route.points.first())) return null
    val now = LocalDateTime.now()
    val start = now.toLocalDate().atTime(s.startTime).let { if (it.isBefore(now)) it.plusDays(1) else it }
    val at = start.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    return WindMath.along(route, hours, at, s.speedKmh)?.let { WindUi(it, start, s.speedKmh, s.place.name) }
}

/** [line] garis rute yang sedang diikuti, [speed] rata-rata ride ini kalau sudah ada. */
fun rideAhead(container: AppContainer, line: Flow<List<GeoPoint>>, speed: Flow<Double?>): Flow<AheadUi?> {
    val shape = line.map { points -> if (points.size < 2) null else GuideRoute(points, emptyList()) }
    val along = container.navigator.view.map { it?.aheadM() }.distinctUntilChanged()
    val pace = combine(speed, container.settings.settings) { speed, s -> (speed ?: s.speedKmh).roundToInt() to s.place }.distinctUntilChanged()
    return combine(shape.withSpots(container), along, container.autoConditions.hours, pace) { (route, spots), alongM, hours, (kmh, place) ->
        if (route == null || alongM == null) return@combine null
        val untilM = minOf(alongM + WIND_AHEAD_M, route.lengthM)
        val wind = if (untilM - alongM < 1_000 || !place.near(route.points.first())) null
        else WindMath.average(route, alongM, untilM, hours, System.currentTimeMillis(), kmh.toDouble(), startM = alongM)
        AheadUi(wind?.roundToInt(), ((untilM - alongM) / 1000).roundToInt(), RouteSpots.ahead(spots.orEmpty(), alongM), alongM)
    }.flowOn(Dispatchers.Default)
}

/** Dibulatkan 50 m, supaya layar tidak dihitung ulang tiap titik GPS. */
private fun GuideView.aheadM(): Double = (state.alongM / 50).roundToInt() * 50.0

@Composable
fun AheadBlock(ahead: AheadUi) {
    if (ahead.wind == null && ahead.stops.isEmpty()) return
    Column {
        SectionTitle("Di depan", Modifier.padding(bottom = Jarak.s))
        GroupCard {
            ahead.wind?.let { AheadRow(WindText.feel(it).replaceFirstChar(Char::uppercase), "${ahead.windKm} km berikutnya", null) }
            ahead.stops.forEachIndexed { i, stop ->
                if (i > 0 || ahead.wind != null) RowDivider()
                AheadRow(
                    stop.spot.kind.label, listOf(stop.spot.name, if (stop.left) "kiri jalan" else "kanan jalan").distinct().joinToString(", "),
                    GuideText.distance(stop.atM - ahead.alongM),
                )
            }
        }
    }
}

@Composable
private fun AheadRow(title: String, detail: String, value: String?) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.heightIn(min = 56.dp).padding(horizontal = Jarak.m, vertical = Jarak.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Jarak.sm),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (value != null) Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
    }
}

@Composable
fun RouteWindInfo(ui: WindUi) {
    MoreInfo(WindText.summary(ui.wind)) {
        BodyText("Kalau start ${formatLongDate(ui.start.toLocalDate())} jam ${formatClock(ui.start.toLocalTime())} di ${formatNumber(ui.speedKmh)} km/jam:")
        ui.wind.stretches.forEach {
            Text(
                "Km ${it.fromKm.roundToInt()} sampai ${it.toKm.roundToInt()}: ${WindText.feel(it.head)}",
                style = MaterialTheme.typography.titleMedium,
            )
        }
        BodyText("Dari prakiraan ${ui.place}. Itu angin di tempat terbuka, jadi di antara gedung dan pohon biasanya lebih pelan.")
    }
}

@Composable
fun RouteStopsInfo(stops: List<SpotSummary>?, download: Download, onDownload: () -> Unit) {
    if (stops == null) {
        if (download is Download.Running) {
            BodyText("Unduhan sedang berjalan. Tempat singgah muncul setelah selesai.")
            return
        }
        if (download is Download.Failed) ErrorText(failureText(download.reason))
        GroupCard {
            LinkRow("Cari tempat singgah di rute ini", "Unduh data minimarket, masjid, tempat makan, dan penginapan, sekitar ${formatSize(SPOTS_MB)}", onDownload)
        }
        return
    }
    val total = stops.joinToString(", ") { "${it.count} ${it.kind.text()}" }
    MoreInfo(if (stops.all { it.count == 0 }) "Tidak ada tempat singgah yang tercatat" else total) {
        stops.filter { it.count > 0 }.forEach {
            Text(
                "Terjauh ${formatKm(it.longestGapKm)} km tanpa ${it.kind.text()}", style = MaterialTheme.typography.titleMedium,
            )
        }
        BodyText("Yang dihitung paling jauh 150 m dari rute. Selama ride, yang terdekat di depan muncul di layar Ride.")
        BodyText("Data dari OpenStreetMap. Tempat yang belum dicatat relawan tidak muncul, dan jam bukanya tidak diketahui.")
    }
}

private fun SpotKind.text() = if (this == SpotKind.SPBU) label else label.lowercase()
