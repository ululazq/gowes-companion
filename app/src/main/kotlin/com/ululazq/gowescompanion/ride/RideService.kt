package com.ululazq.gowescompanion.ride

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.ululazq.gowescompanion.container
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.domain.RideEngine
import com.ululazq.gowescompanion.ui.formatKm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RideService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val refresh = MutableStateFlow(0)
    private var loop: Job? = null
    private var gpsJob: Job? = null
    private var lastRide: Ride? = null

    /** Hitungan menit di notifikasi berhenti saat CPU tidur, jadi disegarkan begitu layar menyala. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh.update { it + 1 }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        var gps = intent?.getBooleanExtra(EXTRA_GPS, false) == true
        try {
            try {
                showForeground(gps)
            } catch (e: SecurityException) {
                // Android 14 ke atas menolak jenis lokasi kalau app tidak sedang terlihat
                if (!gps) throw e
                gps = false
                showForeground(gps = false)
            }
        } catch (_: IllegalStateException) {
            // Terjadi kalau sistem menghidupkan ulang service dari background. Alarm yang melanjutkan pengingat.
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        if (loop == null) {
            loop = scope.launch { run() }
            scope.launch { container.heart.record() }
        }
        if (gps && gpsJob?.isActive != true) gpsJob = scope.launch { container.gps.record() }
        // Sistem memasang notifikasi di atas belakangan, jadi bisa menimpa hitungan yang lebih baru
        scope.launch {
            delay(SETTLE_MS)
            refresh.update { it + 1 }
        }
        return START_STICKY
    }

    private fun showForeground(gps: Boolean) {
        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) type = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (gps && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        ServiceCompat.startForeground(
            this, RideNotifier.ID_ONGOING, container.notifier.ongoing(lastRide, System.currentTimeMillis()), type,
        )
    }

    private suspend fun gpsText(ride: Ride): String? {
        if (!container.settings.settings.first().gps) return null
        return when (container.gps.status.value) {
            GpsStatus.OFF -> "GPS berhenti, buka app untuk menyalakan lagi"
            GpsStatus.LOCATION_OFF -> "Lokasi HP mati"
            else -> container.tracks.get(ride.id)?.totals?.distanceKm?.let { "${formatKm(it)} km" }
        }
    }

    private suspend fun run() {
        val controller = container.rideController
        combine(controller.active, refresh, container.gps.status) { ride, _, _ -> ride }.collectLatest { ride ->
            lastRide = ride
            if (ride == null) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                while (true) {
                    controller.tick()
                    val now = System.currentTimeMillis()
                    container.notifier.updateOngoing(ride, now, gpsText(ride))
                    delay(untilNextUpdate(ride, now))
                }
            }
        }
    }

    private fun untilNextUpdate(ride: Ride, now: Long): Long {
        val nextDue = RideEngine.nextWakeAt(ride.state())?.minus(now) ?: MINUTE_MS
        return nextDue.coerceIn(1_000L, MINUTE_MS)
    }

    override fun onDestroy() {
        running = false
        unregisterReceiver(screenReceiver)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val EXTRA_GPS = "gps"
        private const val MINUTE_MS = 60_000L
        private const val SETTLE_MS = 1_000L

        @Volatile
        var running = false
            private set
    }
}
