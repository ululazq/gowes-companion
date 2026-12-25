package com.ululazq.gowescompanion.ride

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.ululazq.gowescompanion.MainActivity

class RideAlarm(private val context: Context) {
    private val manager = context.getSystemService(AlarmManager::class.java)

    fun canBeExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    fun schedule(at: Long?) {
        when {
            at == null -> cancel()
            // setAlarmClock tidak dibatasi Doze, sedangkan setExactAndAllowWhileIdle dijatah sekitar 9 menit sekali
            canBeExact() -> manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, openApp()), tickIntent())
            else -> manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, tickIntent())
        }
    }

    fun cancel() = manager.cancel(tickIntent())

    private fun tickIntent(): PendingIntent = RideReceiver.pendingIntent(context, RideReceiver.ACTION_TICK)

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
