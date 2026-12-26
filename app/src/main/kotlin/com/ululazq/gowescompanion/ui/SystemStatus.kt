package com.ululazq.gowescompanion.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ululazq.gowescompanion.container
import com.ululazq.gowescompanion.ride.RideAlarm

/** [location] tidak ikut [allGood], karena GPS hanya pilihan tambahan. */
data class SystemStatus(
    val notifications: Boolean, val exactAlarm: Boolean, val batteryUnrestricted: Boolean, val location: Boolean,
) {
    val allGood get() = notifications && exactAlarm && batteryUnrestricted
}

/** Dibaca ulang tiap kali layar aktif lagi, karena user mengubahnya di Pengaturan HP. */
@Composable
fun rememberSystemStatus(): SystemStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(readStatus(context)) }
    LifecycleResumeEffect(Unit) {
        status = readStatus(context)
        onPauseOrDispose { }
    }
    return status
}

private fun readStatus(context: Context) = SystemStatus(
    notifications = context.container.notifier.canNotify(),
    exactAlarm = RideAlarm(context).canBeExact(),
    batteryUnrestricted = context.getSystemService(PowerManager::class.java)
        .isIgnoringBatteryOptimizations(context.packageName),
    location = context.container.gps.allowed(),
)

private fun Context.packageUri(): Uri = Uri.fromParts("package", packageName, null)

private fun Context.openFirstAvailable(vararg intents: Intent) {
    for (intent in intents) {
        try {
            startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            continue
        }
    }
}

private fun Context.appDetails() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri())

fun Context.openAppDetails() = openFirstAvailable(appDetails())

fun Context.openLocationSettings() = openFirstAvailable(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

/** Layar ini ada di semua HP, tapi Android tidak menyediakan nama resminya. */
fun Context.openVoiceSettings() = openFirstAvailable(Intent("com.android.settings.TTS_SETTINGS"), Intent(Settings.ACTION_SETTINGS))

fun Context.openNotificationSettings() = openFirstAvailable(
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName),
    appDetails(),
)

/** Play Store membatasi intent ini, tapi app ini dipasang langsung dari APK. */
@SuppressLint("BatteryLife")
fun Context.openBatterySettings() = openFirstAvailable(
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri()),
    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
    appDetails(),
)

fun Context.openExactAlarmSettings() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        openFirstAvailable(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri()), appDetails())
    }
}
