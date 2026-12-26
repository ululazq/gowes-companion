package com.ululazq.gowescompanion.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ululazq.gowescompanion.MainActivity
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.container
import com.ululazq.gowescompanion.ui.failureText
import com.ululazq.gowescompanion.ui.formatSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/** Menjaga unduhan besar tetap jalan saat layar mati. Unduhannya sendiri ada di [OfflineData]. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private var awake: PowerManager.WakeLock? = null
    private var lastStart = 0

    override fun onCreate() {
        super.onCreate()
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Unduhan Peta", NotificationManager.IMPORTANCE_LOW).apply { description = "Kemajuan unduhan peta offline" },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        try {
            ServiceCompat.startForeground(this, ID, progress(Download.Running(0, 0)), type)
        } catch (_: IllegalStateException) {
            // Jatah harian Android untuk unduhan di belakang layar habis. Unduhannya tetap jalan selama app terbuka.
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (awake == null) {
            awake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gowes:unduh")
                .apply { acquire(MAX_AWAKE_MS) }
            scope.launch { watch() }
        }
        return START_NOT_STICKY
    }

    private suspend fun watch() {
        container.offline.download.conflate().collect { state ->
            when (state) {
                is Download.Running -> {
                    manager.notify(ID, progress(state))
                    delay(1_000)
                }
                Download.Idle -> end()
                is Download.Failed -> {
                    end()
                    manager.notify(ID_FAILED, notice("Unduhan peta berhenti", failureText(state.reason)).setAutoCancel(true).build())
                }
            }
        }
    }

    private fun end() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Unduhan baru yang masih antre tidak boleh ikut berhenti
        stopSelf(lastStart)
    }

    private fun progress(state: Download.Running): Notification {
        val total = state.totalBytes
        val text = if (total == 0L) "Menghubungi server..." else "${formatSize(state.doneBytes / 1e6)} dari ${formatSize(total / 1e6)}"
        return notice("Mengunduh peta offline", text)
            .setProgress(1000, if (total == 0L) 0 else (state.doneBytes * 1000 / total).toInt(), total == 0L)
            .setOngoing(true)
            .build()
    }

    /** Tidak diteruskan ke jam, karena berganti tiap detik. */
    private fun notice(title: String, text: String) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_directions_bike)
        .setContentTitle(title)
        .setContentText(text)
        .setSilent(true)
        .setLocalOnly(true)
        .setOnlyAlertOnce(true)
        .setContentIntent(
            PendingIntent.getActivity(this, ID, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )

    override fun onTimeout(startId: Int, fgsType: Int) = end()

    override fun onDestroy() {
        awake?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "unduhan"
        private const val ID = 90
        private const val ID_FAILED = 91
        private const val MAX_AWAKE_MS = 6 * 3_600_000L

        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            } catch (_: IllegalStateException) {
                // App sudah tidak terlihat, jadi unduhan jalan tanpa service
            }
        }
    }
}
