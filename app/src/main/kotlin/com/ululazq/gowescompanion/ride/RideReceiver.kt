package com.ululazq.gowescompanion.ride

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ululazq.gowescompanion.container
import kotlinx.coroutines.launch

/** Menerima alarm, tombol di notifikasi, dan event sistem yang menghapus alarm (reboot dan update app). */
class RideReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.container
        val controller = container.rideController
        val pending = goAsync()
        container.receiverScope.launch {
            try {
                when (intent.action) {
                    ACTION_TICK, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> controller.wakeUp()
                    ACTION_ATE -> controller.ate()
                    ACTION_DRANK -> controller.drank()
                    ACTION_SNOOZE_EAT -> controller.snoozeEat()
                    ACTION_SNOOZE_DRINK -> controller.snoozeDrink()
                    ACTION_FINISH -> controller.finish(notify = true)
                    ACTION_RESUME -> controller.resume(intent.getLongExtra(EXTRA_RIDE_ID, -1))
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_TICK = "com.ululazq.gowescompanion.TICK"
        const val ACTION_ATE = "com.ululazq.gowescompanion.ATE"
        const val ACTION_DRANK = "com.ululazq.gowescompanion.DRANK"
        const val ACTION_SNOOZE_EAT = "com.ululazq.gowescompanion.SNOOZE_EAT"
        const val ACTION_SNOOZE_DRINK = "com.ululazq.gowescompanion.SNOOZE_DRINK"
        const val ACTION_FINISH = "com.ululazq.gowescompanion.FINISH"
        const val ACTION_RESUME = "com.ululazq.gowescompanion.RESUME"
        private const val EXTRA_RIDE_ID = "ride_id"

        fun pendingIntent(context: Context, action: String, rideId: Long? = null): PendingIntent {
            val intent = Intent(context, RideReceiver::class.java).setAction(action)
            rideId?.let { intent.putExtra(EXTRA_RIDE_ID, it) }
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
