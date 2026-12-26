package com.ululazq.gowescompanion.ride

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.session.MediaSession
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.ululazq.gowescompanion.MainActivity
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.domain.GuideEvent
import com.ululazq.gowescompanion.domain.GuideText
import com.ululazq.gowescompanion.domain.PaceWarning
import com.ululazq.gowescompanion.domain.RideEngine
import com.ululazq.gowescompanion.domain.RideEvent
import com.ululazq.gowescompanion.ui.formatClock
import com.ululazq.gowescompanion.ui.formatDuration
import com.ululazq.gowescompanion.ui.formatKm
import com.ululazq.gowescompanion.ui.minutesUntil

class RideNotifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private enum class Channel(val key: String, val title: String, val description: String, val vibration: LongArray) {
        EAT("makan", "Pengingat Makan", "Tiga getar panjang", longArrayOf(0, 600, 200, 600, 200, 600)),
        DRINK("minum", "Pengingat Minum", "Dua getar pendek", longArrayOf(0, 150, 120, 150)),
        COT("cot", "Peringatan COT", "Getar sangat panjang, lalu dua pendek", longArrayOf(0, 1200, 300, 200, 150, 200)),
        TURN("arah", "Petunjuk Arah", "Satu getar panjang", longArrayOf(0, 500)),
        OFF_ROUTE("keluar_rute", "Keluar Rute", "Empat getar cepat", longArrayOf(0, 120, 80, 120, 80, 120, 80, 120)),
        HEART("detak", "Detak Jantung", "Tiga getar pendek", longArrayOf(0, 200, 150, 200, 150, 200)),
        SESSION("sesi", "Sesi Ride", "Status ride yang sedang berjalan", longArrayOf(0, 80)),
    }

    /**
     * Android mengunci bunyi dan getar setelah channel dibuat. Karena itu versi bunyi dan versi senyap
     * memakai id berbeda, dan hanya satu yang ada pada satu waktu.
     */
    fun createChannels(sound: Boolean) {
        Channel.entries.forEach { channel ->
            if (channel != Channel.SESSION) manager.deleteNotificationChannel(idOf(channel, !sound))
            val withSound = sound && channel != Channel.SESSION
            val importance =
                if (channel == Channel.SESSION) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_HIGH
            manager.createNotificationChannel(
                NotificationChannel(idOf(channel, withSound), channel.title, importance).apply {
                    description = channel.description
                    enableVibration(true)
                    vibrationPattern = channel.vibration
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    if (withSound) {
                        setSound(
                            Settings.System.DEFAULT_NOTIFICATION_URI,
                            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
                        )
                    } else {
                        setSound(null, null)
                    }
                },
            )
        }
    }

    fun canNotify(): Boolean = manager.areNotificationsEnabled() &&
        (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            )

    fun show(event: RideEvent) {
        when (event) {
            is RideEvent.Eat -> alert(
                Channel.EAT, ID_EAT, event.message, "Makan ke-${event.number}. Jangan tunggu lapar.",
                listOf(
                    action("Sudah makan", RideReceiver.ACTION_ATE),
                    action("Tunda ${RideEngine.SNOOZE_MIN} menit", RideReceiver.ACTION_SNOOZE_EAT),
                    action("Selesai ride", RideReceiver.ACTION_FINISH),
                ),
            )
            is RideEvent.Drink -> alert(
                Channel.DRINK, ID_DRINK, event.message, "Minum ke-${event.number}.",
                listOf(
                    action("Sudah minum", RideReceiver.ACTION_DRANK),
                    action("Tunda ${RideEngine.SNOOZE_MIN} menit", RideReceiver.ACTION_SNOOZE_DRINK),
                    action("Selesai ride", RideReceiver.ACTION_FINISH),
                ),
            )
            is RideEvent.Cot -> alert(
                Channel.COT, ID_COT, "Mendekati COT sholat, mulai arah pulang",
                "Finis paling lambat ${formatClock(event.limitAt)}.", emptyList(),
            )
        }
    }

    fun show(warning: PaceWarning) = when (warning) {
        is PaceWarning.Point -> alert(
            Channel.COT, ID_PACE_POINT, "Telat ke km ${formatKm(warning.km)}",
            "Perkiraan sampai ${formatClock(warning.etaAt)}, targetnya paling lambat ${formatClock(warning.latestAt)}.", emptyList(),
        )
        is PaceWarning.Prayer -> alert(
            Channel.COT, ID_PACE_COT, "Finis bisa lewat batas sholat",
            "Kalau rutenya tetap penuh, finis sekitar ${formatClock(warning.etaAt)}. Batasnya ${formatClock(warning.limitAt)}.", emptyList(),
        )
    }

    fun show(event: GuideEvent) {
        val off = event is GuideEvent.LeftRoute || event == GuideEvent.WrongWay
        if (!off) manager.cancel(ID_OFF_ROUTE)
        if (event == GuideEvent.BackOnRoute) return
        alert(
            if (off) Channel.OFF_ROUTE else Channel.TURN, if (off) ID_OFF_ROUTE else ID_TURN,
            GuideText.title(event), GuideText.detail(event), emptyList(), guide = true,
        )
    }

    fun showHighHeart(bpm: Int, upper: Int) = alert(
        Channel.HEART, ID_HEART, "Detak jantung $bpm", "Sudah 3 menit di atas batas Zone 2 kamu ($upper). Turunkan pace.", emptyList(),
    )

    fun showNewRoute(title: String, text: String) {
        manager.cancel(ID_OFF_ROUTE)
        alert(Channel.TURN, ID_TURN, title, text, emptyList(), guide = true)
    }

    fun cancelGuide() {
        manager.cancel(ID_TURN)
        manager.cancel(ID_OFF_ROUTE)
    }

    fun showTestEat() = alert(
        Channel.EAT, ID_TEST_EAT, "Tes makan: roti/pisang", "Kalau ini muncul di band, pengingat makan sudah sampai.", emptyList(),
    )

    fun showTestDrink() = alert(
        Channel.DRINK, ID_TEST_DRINK, "Tes minum: 3-4 teguk", "Kalau ini muncul di band, pengingat minum sudah sampai.", emptyList(),
    )

    /** Tanpa notifikasi musik, sebagian HP tidak menganggap app ini sedang memutar apa pun. */
    fun showMusicTest(token: MediaSession.Token) {
        val notification = Notification.Builder(context, activeId(Channel.SESSION))
            .setSmallIcon(R.drawable.ic_directions_bike)
            .setContentTitle("Berikutnya: sudah makan")
            .setContentText("Sebelumnya: sudah minum")
            .setStyle(Notification.MediaStyle().setMediaSession(token))
            .setContentIntent(openApp(null))
            .setOnlyAlertOnce(true)
            .build()
        notify(ID_TEST_MUSIC, notification)
    }

    fun cancelMusicTest() = manager.cancel(ID_TEST_MUSIC)

    fun showButtonTest() = alert(
        Channel.EAT, ID_TEST_BUTTON, "Tes tombol", "Tekan salah satu tombolnya di band.",
        listOf(action("Sudah makan", RideReceiver.ACTION_TEST_ATE), action("Sudah minum", RideReceiver.ACTION_TEST_DRANK)),
    )

    /** Bentuknya pesan chat, karena balasan cepat di band biasanya hanya ada untuk pesan. */
    fun showReplyTest() {
        val input = RemoteInput.Builder(RideReceiver.KEY_REPLY)
            .setLabel("Balas")
            .setChoices(arrayOf("Sudah makan", "Sudah minum"))
            .build()
        val reply = NotificationCompat.Action.Builder(0, "Balas", RideReceiver.replyIntent(context))
            .addRemoteInput(input)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .build()
        val style = NotificationCompat.MessagingStyle(Person.Builder().setName("Kamu").build())
            .addMessage("Tes balasan: sudah makan?", System.currentTimeMillis(), Person.Builder().setName("Gowes Companion").build())
        manager.cancel(ID_TEST_REPLY)
        val notification = base(Channel.EAT, "Tes balasan", "Sudah makan?")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setStyle(style)
            .setContentIntent(openApp(null))
            .setAutoCancel(true)
            .addAction(reply)
            .build()
        notify(ID_TEST_REPLY, notification)
    }

    fun cancelButtonTest() = manager.cancel(ID_TEST_BUTTON)
    fun cancelReplyTest() = manager.cancel(ID_TEST_REPLY)

    fun showFinished(ride: Ride, endedAt: Long, gpsKm: Double?) {
        val distance = gpsKm?.let { "${formatKm(it)} km, " }.orEmpty()
        val text = "$distance${formatDuration(endedAt - ride.startedAt)}, makan ${ride.eat.count} kali, minum ${ride.drink.count} kali. " +
            "Ketuk untuk isi log."
        val notification = base(Channel.SESSION, "Ride selesai", text)
            .setContentIntent(openApp(ride.id))
            .setAutoCancel(true)
            .addAction(action("Lanjutkan ride", RideReceiver.ACTION_RESUME, ride.id))
            .build()
        notify(ID_FINISHED, notification)
    }

    /** [ride] null dipakai sesaat setelah service hidup, sebelum database terbaca. */
    fun ongoing(ride: Ride?, now: Long, gps: String? = null): Notification {
        val eatAt = ride?.eat?.nextAt
        val title = if (eatAt == null) "Ride berjalan" else "Ride berjalan, makan berikutnya dalam ${minutesUntil(eatAt, now)} menit"
        val text = ride?.let { r ->
            listOfNotNull(
                gps,
                r.drink.nextAt?.let { "Minum dalam ${minutesUntil(it, now)} menit" },
                "sudah makan ${r.eat.count} kali",
            ).joinToString(", ")
        }
        return base(Channel.SESSION, title, text.orEmpty())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(null))
            .addAction(action("Sudah makan", RideReceiver.ACTION_ATE))
            .addAction(action("Selesai ride", RideReceiver.ACTION_FINISH))
            .build()
    }

    fun updateOngoing(ride: Ride, now: Long, gps: String?) = notify(ID_ONGOING, ongoing(ride, now, gps))

    fun cancelEat() = manager.cancel(ID_EAT)
    fun cancelDrink() = manager.cancel(ID_DRINK)
    fun cancelFinished() = manager.cancel(ID_FINISHED)

    fun cancelReminders() {
        cancelEat()
        cancelDrink()
        manager.cancel(ID_COT)
        manager.cancel(ID_PACE_POINT)
        manager.cancel(ID_PACE_COT)
        manager.cancel(ID_HEART)
    }

    private fun alert(
        channel: Channel, id: Int, title: String, text: String, actions: List<NotificationCompat.Action>, guide: Boolean = false,
    ) {
        // Notifikasi lama dihapus dulu supaya band menganggapnya baru, bukan pembaruan diam-diam
        manager.cancel(id)
        val builder = base(channel, title, text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (guide) NotificationCompat.CATEGORY_NAVIGATION else NotificationCompat.CATEGORY_REMINDER)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(null))
            .setAutoCancel(true)
        // Petunjuk belok yang sudah lewat hanya membingungkan
        if (guide) builder.setTimeoutAfter(GUIDE_MS)
        actions.forEach(builder::addAction)
        notify(id, builder.build())
    }

    private fun base(channel: Channel, title: String, text: String) =
        NotificationCompat.Builder(context, activeId(channel))
            .setSmallIcon(R.drawable.ic_directions_bike)
            .setColor(ContextCompat.getColor(context, R.color.marka))
            // Tanpa group sendiri, sistem menumpuk semuanya jadi satu dan tombol "Sudah makan" tersembunyi
            .setGroup(channel.key)
            .setContentTitle(title)
            .setContentText(text)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

    private fun notify(id: Int, notification: Notification) {
        if (canNotify()) manager.notify(id, notification)
    }

    private fun activeId(channel: Channel): String {
        val soundId = idOf(channel, true)
        return if (manager.getNotificationChannel(soundId) != null) soundId else idOf(channel, false)
    }

    private fun idOf(channel: Channel, sound: Boolean) = if (sound) "${channel.key}_bunyi" else channel.key

    private fun action(label: String, action: String, rideId: Long? = null) =
        NotificationCompat.Action(0, label, RideReceiver.pendingIntent(context, action, rideId))

    private fun openApp(finishedRideId: Long?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        finishedRideId?.let { intent.putExtra(MainActivity.EXTRA_RIDE_ID, it) }
        return PendingIntent.getActivity(
            context,
            if (finishedRideId == null) 0 else 1,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val ID_ONGOING = 1
        private const val ID_EAT = 2
        private const val ID_DRINK = 3
        private const val ID_COT = 4
        private const val ID_FINISHED = 5
        private const val ID_TEST_EAT = 6
        private const val ID_TEST_DRINK = 7
        private const val ID_PACE_POINT = 8
        private const val ID_PACE_COT = 9
        private const val ID_TEST_MUSIC = 10
        private const val ID_TEST_BUTTON = 11
        private const val ID_TEST_REPLY = 12
        private const val ID_TURN = 13
        private const val ID_OFF_ROUTE = 14
        private const val ID_HEART = 15
        private const val GUIDE_MS = 90_000L
    }
}
