package com.ululazq.gowescompanion.ride

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.location.LocationRequestCompat
import com.ululazq.gowescompanion.data.RideDao
import com.ululazq.gowescompanion.data.RideTrack
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.data.TrackDao
import com.ululazq.gowescompanion.data.TrackPoint
import com.ululazq.gowescompanion.domain.Bearing
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.GpsFix
import com.ululazq.gowescompanion.domain.GpsTrack
import com.ululazq.gowescompanion.domain.PaceWarning
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.RouteMath
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withTimeoutOrNull

enum class GpsStatus { OFF, SEARCHING, RECORDING, LOCATION_OFF }

/** [heading] null sebelum user bergerak. */
data class RidePosition(val point: GeoPoint, val heading: Double?)

private sealed interface GpsUpdate {
    data class Fix(val fix: GpsFix) : GpsUpdate
    data class Provider(val on: Boolean) : GpsUpdate
}

/** Memakai GPS bawaan Android, bukan layanan Google, supaya tetap jalan di HP tanpa Google Play. */
class GpsRecorder(
    private val context: Context,
    private val rides: RideDao,
    private val tracks: TrackDao,
    private val settings: SettingsRepository,
    private val notifier: RideNotifier,
    private val navigator: Navigator,
    private val heart: HeartMonitor,
) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val _status = MutableStateFlow(GpsStatus.OFF)
    val status = _status.asStateFlow()
    private val _position = MutableStateFlow<RidePosition?>(null)

    /** Hanya di memori, untuk menggambar posisi di peta. */
    val position = _position.asStateFlow()
    private var turnedAt: GeoPoint? = null

    fun exists(): Boolean = LocationManager.GPS_PROVIDER in manager.allProviders

    /** Lokasi perkiraan meleset sampai beberapa km, jadi yang dibutuhkan izin lokasi akurat. */
    fun allowed(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Jalan selama service hidup. Berhenti dan lanjut sendiri mengikuti ride dan sakelar GPS. */
    suspend fun record() {
        combine(rides.observeActive(), settings.settings) { ride, s -> ride?.id.takeIf { s.gps } }
            .distinctUntilChanged()
            .collectLatest { rideId ->
                try {
                    if (rideId != null && exists() && allowed()) follow(rideId)
                } catch (_: SecurityException) {
                    // Izin dicabut di tengah ride. Notifikasi ride menampilkan bahwa GPS berhenti.
                } finally {
                    _status.value = GpsStatus.OFF
                    _position.value = null
                    turnedAt = null
                }
            }
    }

    @SuppressLint("MissingPermission")
    private suspend fun follow(rideId: Long) {
        val updates = Channel<GpsUpdate>(Channel.UNLIMITED)
        val listener = object : LocationListenerCompat {
            override fun onLocationChanged(location: Location) { updates.trySend(GpsUpdate.Fix(location.toFix())) }
            override fun onProviderEnabled(provider: String) { updates.trySend(GpsUpdate.Provider(true)) }
            override fun onProviderDisabled(provider: String) { updates.trySend(GpsUpdate.Provider(false)) }
        }
        val request = LocationRequestCompat.Builder(INTERVAL_MS).setQuality(LocationRequestCompat.QUALITY_HIGH_ACCURACY).build()
        LocationManagerCompat.requestLocationUpdates(
            manager, LocationManager.GPS_PROVIDER, request, ContextCompat.getMainExecutor(context), listener,
        )
        try {
            _status.value =
                if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) GpsStatus.SEARCHING else GpsStatus.LOCATION_OFF
            readAll(rideId, updates)
        } finally {
            LocationManagerCompat.removeUpdates(manager, listener)
        }
    }

    private suspend fun readAll(rideId: Long, updates: Channel<GpsUpdate>) {
        val ride = rides.get(rideId) ?: return
        val targets = Pacing.decode(ride.targets)
        var track = tracks.get(rideId) ?: RideTrack(rideId)
        var savedAt = 0L
        var goodAt = SystemClock.elapsedRealtime()
        while (true) {
            val update = withTimeoutOrNull(LOST_MS) { updates.receive() }
            if (update is GpsUpdate.Provider) _status.value = if (update.on) GpsStatus.SEARCHING else GpsStatus.LOCATION_OFF
            if (update is GpsUpdate.Fix) {
                move(update.fix)
                navigator.onFix(rideId, update.fix)
            }
            val before = track.totals
            val after = if (update is GpsUpdate.Fix) GpsTrack.add(before, update.fix) else before
            if (after == before) {
                val lost = SystemClock.elapsedRealtime() - goodAt > LOST_MS
                if (lost && _status.value == GpsStatus.RECORDING) _status.value = GpsStatus.SEARCHING
                continue
            }
            goodAt = SystemClock.elapsedRealtime()
            _status.value = GpsStatus.RECORDING

            val seenAt = after.seenAt ?: continue
            val moved = after.distanceKm > before.distanceKm || before.firstAt == null
            val lat = after.anchorLat
            val lon = after.anchorLon
            val point = if (moved && lat != null && lon != null && (before.firstAt == null || after.distanceKm - track.savedKm >= POINT_KM)) {
                TrackPoint(rideId = rideId, lat = lat, lon = lon, at = after.anchorAt ?: seenAt, hr = heart.freshBpm())
            } else {
                null
            }
            val warnings = if (!moved) emptyList() else Pacing.warnings(
                targets, after.distanceKm, ride.startedAt, seenAt, ride.cotLimitAt, track.warnedKm, track.warnedCot,
            )
            track = track.copy(
                totals = after,
                savedKm = if (point != null) after.distanceKm else track.savedKm,
                warnedKm = warnings.filterIsInstance<PaceWarning.Point>().maxOfOrNull { it.km } ?: track.warnedKm,
                warnedCot = track.warnedCot || warnings.any { it is PaceWarning.Prayer },
            )
            if (moved || seenAt - savedAt >= SAVE_MS) {
                tracks.step(track, point)
                savedAt = seenAt
            }
            warnings.forEach(notifier::show)
        }
    }

    /** Arah dihitung dari perpindahan, karena arah dari GPS berputar-putar saat berhenti. */
    private fun move(fix: GpsFix) {
        if (fix.accuracyM > MAX_ACCURACY_M) return
        val here = GeoPoint(fix.lat, fix.lon)
        val from = turnedAt
        val moved = from != null && RouteMath.distanceKm(from, here) * 1000 >= TURN_M
        if (from == null || moved) turnedAt = here
        _position.value = RidePosition(here, if (from != null && moved) Bearing.between(from, here) else _position.value?.heading)
    }

    /** Jam satelit bisa beda dengan jam HP, sedangkan awal dan akhir ride memakai jam HP. */
    private fun Location.toFix() = GpsFix(
        at = System.currentTimeMillis() - (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000,
        lat = latitude,
        lon = longitude,
        accuracyM = if (hasAccuracy()) accuracy else Float.MAX_VALUE,
    )

    private companion object {
        const val INTERVAL_MS = 3_000L
        const val LOST_MS = 20_000L
        const val SAVE_MS = 30_000L
        const val POINT_KM = 0.02
        const val MAX_ACCURACY_M = 50f
        const val TURN_M = 10
    }
}
