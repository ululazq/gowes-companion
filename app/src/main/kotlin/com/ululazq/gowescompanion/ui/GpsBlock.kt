package com.ululazq.gowescompanion.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ululazq.gowescompanion.container
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.domain.CotStatus
import com.ululazq.gowescompanion.domain.PaceProgress
import com.ululazq.gowescompanion.domain.PacePoint
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.TrackTotals
import com.ululazq.gowescompanion.ride.GpsStatus
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlin.math.roundToInt

private const val MINUTE_MS = 60_000L

/** Lebih lama dari ini tanpa sinyal, posisinya sudah terlalu basi untuk memperkirakan jam sampai. */
private const val STALE_MS = 3 * MINUTE_MS

data class GpsUi(val exists: Boolean = true, val on: Boolean = false, val status: GpsStatus = GpsStatus.OFF, val totals: TrackTotals? = null)

class GpsToggle(val denied: Boolean, val set: (Boolean) -> Unit)

/** Menyalakan GPS meminta izin lokasi dulu kalau belum ada. */
@Composable
fun rememberGpsToggle(onChange: (Boolean) -> Unit): GpsToggle {
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        denied = result[Manifest.permission.ACCESS_FINE_LOCATION] != true
        if (!denied) onChange(true)
    }
    return GpsToggle(denied) { on ->
        when {
            !on -> onChange(false)
            context.container.gps.allowed() -> onChange(true)
            else -> request.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
}

@Composable
fun GpsDenied() {
    val context = LocalContext.current
    ErrorText("GPS butuh izin lokasi yang akurat. Buka Izin, Lokasi, lalu nyalakan Gunakan lokasi akurat.")
    SecondaryButton("Buka pengaturan app", context::openAppDetails)
}

@Composable
fun GpsBlock(ride: Ride, gps: GpsUi, now: Long, onChange: (Boolean) -> Unit) {
    if (!gps.exists) return
    val context = LocalContext.current
    val toggle = rememberGpsToggle(onChange)
    val allowed = rememberSystemStatus().location
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
        when {
            !gps.on -> SecondaryButton("Catat jarak dengan GPS", { toggle.set(true) })
            !allowed -> {
                Text("GPS belum bisa jalan tanpa izin lokasi.", style = MaterialTheme.typography.bodyLarge)
                SecondaryButton("Beri izin lokasi", { toggle.set(true) })
            }
            else -> {
                GpsNumbers(gps.totals)
                when (gps.status) {
                    GpsStatus.RECORDING -> Unit
                    GpsStatus.SEARCHING -> BodyText("Mencari sinyal GPS. Lebih cepat di tempat terbuka.")
                    GpsStatus.LOCATION_OFF -> {
                        ErrorText("Lokasi di HP sedang mati.")
                        SecondaryButton("Nyalakan lokasi HP", context::openLocationSettings)
                    }
                    GpsStatus.OFF -> BodyText("GPS sedang dinyalakan.")
                }
                EtaLines(ride, gps.totals, now)
            }
        }
        if (toggle.denied && !allowed) GpsDenied()
    }
}

@Composable
private fun GpsNumbers(totals: TrackTotals?) {
    val type = MaterialTheme.typography
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Jarak.m)) {
        Column(Modifier.weight(1f)) {
            Text("Jarak", style = type.bodyLarge, color = muted)
            Text("${formatKm(totals?.distanceKm ?: 0.0)} km", style = type.displaySmall)
        }
        Column(Modifier.weight(1f)) {
            Text("Rata-rata jalan", style = type.bodyLarge, color = muted)
            Text(totals?.movingKmh?.let { "${formatKm(it)} km/jam" } ?: "Belum ada", style = type.headlineSmall)
        }
    }
}

@Composable
private fun EtaLines(ride: Ride, totals: TrackTotals?, now: Long) {
    val points = remember(ride.targets) { Pacing.decode(ride.targets) }
    val seenAt = totals?.seenAt ?: return
    if (now - seenAt > STALE_MS) return
    val progress = Pacing.progress(points, totals.distanceKm, (now - ride.startedAt) / MINUTE_MS.toDouble()) ?: return
    fun clock(minutes: Int) = formatClock(ride.startedAt + minutes * MINUTE_MS)
    if (progress.next.km < progress.finishKm) NextPoint(progress, ::clock)

    val finishAt = ride.startedAt + progress.finishEtaMin * MINUTE_MS
    val limits = listOfNotNull(
        ride.cotLimitAt?.let { it to "batas sholat" },
        points.last().latestMin?.let { ride.startedAt + it * MINUTE_MS to "target" },
    )
    val broken = limits.filter { finishAt > it.first }.minByOrNull { it.first }
    val nearest = limits.minByOrNull { it.first }
    val finish = "Finis km ${formatKm(progress.finishKm)} sekitar ${clock(progress.finishEtaMin)}"
    RideLine(
        when {
            broken != null -> "$finish, lewat ${broken.second} ${formatClock(broken.first)}."
            nearest != null -> "$finish, masih sebelum ${nearest.second} ${formatClock(nearest.first)}."
            else -> "$finish."
        },
        late = broken != null,
    )
}

@Composable
private fun NextPoint(progress: PaceProgress, clock: (Int) -> String) {
    val next = progress.next
    val base = "Km ${formatKm(next.km)}, kurang ${formatKm(progress.leftKm)} km: sampai sekitar ${clock(progress.nextEtaMin)}"
    val limit = next.latestMin?.let { ", paling lambat ${clock(it)}" }.orEmpty()
    val status = when (progress.nextStatus) {
        CotStatus.TIDAK_MUAT -> " Telat."
        CotStatus.MEPET -> " Mepet."
        CotStatus.AMAN -> " Aman."
        else -> ""
    }
    RideLine("$base$limit.$status", late = progress.nextStatus == CotStatus.TIDAK_MUAT)
}

/** Dibaca sambil jalan, jadi lebih besar dari teks penjelasan biasa. */
@Composable
private fun RideLine(text: String, late: Boolean) {
    val style = MaterialTheme.typography.titleMedium
    if (late) StatusText(Nada.BAHAYA, text, style = style) else Text(text, style = style)
}

/** Tanpa GPS app tidak tahu posisinya, jadi yang ditampilkan titik pertama yang batas waktunya belum lewat. */
@Composable
fun NextByTime(ride: Ride, points: List<PacePoint>, now: Long) {
    val elapsed = ((now - ride.startedAt) / MINUTE_MS.toDouble()).roundToInt()
    val next = points.firstOrNull { (it.latestMin ?: return@firstOrNull false) >= elapsed } ?: return
    val latest = next.latestMin ?: return
    Text(
        "Km ${formatKm(next.km)} paling lambat ${formatClock(ride.startedAt + latest * MINUTE_MS)}.",
        style = MaterialTheme.typography.titleMedium,
    )
}
