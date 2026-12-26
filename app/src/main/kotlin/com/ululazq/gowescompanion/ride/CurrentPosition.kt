package com.ululazq.gowescompanion.ride

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.ululazq.gowescompanion.domain.GeoPoint
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Posisi HP satu kali, untuk titik berangkat. Hanya dari satelit, karena lokasi jaringan bertanya ke server pembuat HP. */
class CurrentPosition(private val context: Context, private val gps: GpsRecorder) {
    private val manager = context.getSystemService(LocationManager::class.java)

    fun turnedOn(): Boolean = gps.exists() && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)

    @SuppressLint("MissingPermission")
    suspend fun find(): GeoPoint? {
        if (!gps.allowed() || !turnedOn()) return null
        val recent = manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < FRESH_NANOS && it.accuracy <= 50f }
        val location = recent ?: withTimeoutOrNull(WAIT_MS) { ask() }
        return location?.let { GeoPoint(it.latitude, it.longitude) }
    }

    @SuppressLint("MissingPermission")
    private suspend fun ask(): Location? = suspendCancellableCoroutine { waiting ->
        val signal = CancellationSignal()
        waiting.invokeOnCancellation { signal.cancel() }
        LocationManagerCompat.getCurrentLocation(
            manager, LocationManager.GPS_PROVIDER, signal, ContextCompat.getMainExecutor(context),
        ) { if (waiting.isActive) waiting.resume(it) }
    }

    private companion object {
        const val FRESH_NANOS = 60_000_000_000L
        const val WAIT_MS = 45_000L
    }
}
