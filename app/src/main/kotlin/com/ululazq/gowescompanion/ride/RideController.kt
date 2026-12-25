package com.ululazq.gowescompanion.ride

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.ululazq.gowescompanion.data.ConditionsRepository
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.data.RideDao
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.domain.PrayerCot
import com.ululazq.gowescompanion.domain.ReminderTimer
import com.ululazq.gowescompanion.domain.RideEngine
import com.ululazq.gowescompanion.domain.RideState
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Satu-satunya tempat yang mengubah sesi ride. Layar, service, alarm, dan tombol notifikasi semuanya lewat sini,
 * dan statusnya selalu ditulis ke database dulu, jadi sesi tetap utuh walau proses app dimatikan sistem.
 */
class RideController(
    private val context: Context,
    private val rides: RideDao,
    private val settings: SettingsRepository,
    private val conditions: ConditionsRepository,
    private val notifier: RideNotifier,
    private val alarm: RideAlarm,
) {
    private val mutex = Mutex()

    val active: Flow<Ride?> = rides.observeActive().distinctUntilChanged()

    suspend fun start() = exclusive {
        if (rides.getActive() == null) {
            val config = settings.settings.first()
            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val state = RideEngine.start(
                now = now,
                eatIntervalMin = config.eatIntervalMin.takeIf { config.eatEnabled },
                drinkIntervalMin = config.drinkIntervalMin.takeIf { config.drinkEnabled },
                cotLimitAt = config.nextPrayer(LocalDateTime.now(zone))
                    ?.let { PrayerCot.limitMillis(now, it.time, config.bufferMin, zone) },
            )
            notifier.createChannels(config.sound)
            notifier.cancelFinished()
            rides.insert(
                Ride(
                    startedAt = now,
                    eat = state.eat,
                    drink = state.drink,
                    cotLimitAt = state.cotLimitAt,
                    verdict = conditions.observe(LocalDate.now(zone)).first()?.verdict,
                ),
            )
            alarm.schedule(RideEngine.nextWakeAt(state))
        }
        startService()
    }

    /** Aman dipanggil berkali-kali: jadwal yang sudah dibunyikan langsung maju ke giliran berikutnya. */
    suspend fun tick() = exclusive {
        val ride = rides.getActive()
        if (ride == null) {
            alarm.cancel()
            return@exclusive
        }
        val result = RideEngine.tick(ride.state(), System.currentTimeMillis())
        if (result.state != ride.state()) rides.update(ride.with(result.state))
        alarm.schedule(RideEngine.nextWakeAt(result.state))
        if (result.events.isNotEmpty()) {
            keepAwakeBriefly()
            result.events.forEach(notifier::show)
        }
    }

    /** Dari alarm atau reboot: bunyikan yang sudah waktunya, lalu hidupkan lagi service kalau tadi dimatikan. */
    suspend fun wakeUp() {
        tick()
        if (rides.getActive() != null) startService()
    }

    suspend fun ate() = change { now -> notifier.cancelEat(); copy(eat = eat.done(now)) }
    suspend fun drank() = change { now -> notifier.cancelDrink(); copy(drink = drink.done(now)) }
    suspend fun snoozeEat() = change { now -> notifier.cancelEat(); copy(eat = eat.snoozed(now)) }
    suspend fun snoozeDrink() = change { now -> notifier.cancelDrink(); copy(drink = drink.snoozed(now)) }

    suspend fun finish(notify: Boolean) = exclusive {
        val ride = rides.getActive() ?: return@exclusive
        val now = System.currentTimeMillis()
        rides.update(ride.copy(endedAt = now))
        alarm.cancel()
        notifier.cancelReminders()
        if (notify) notifier.showFinished(ride, now)
    }

    /** Untuk ride yang tidak sengaja diselesaikan. */
    suspend fun resume(id: Long) = exclusive {
        val ride = rides.get(id)
        if (ride == null || rides.getActive() != null) return@exclusive
        val state = RideEngine.resume(ride.state(), System.currentTimeMillis())
        rides.update(ride.with(state).copy(endedAt = null))
        notifier.cancelFinished()
        alarm.schedule(RideEngine.nextWakeAt(state))
        startService()
    }

    private fun ReminderTimer.snoozed(now: Long) = snooze(now, RideEngine.SNOOZE_MIN)

    private suspend fun change(transform: RideState.(Long) -> RideState) = exclusive {
        val ride = rides.getActive() ?: return@exclusive
        val state = ride.state().transform(System.currentTimeMillis())
        rides.update(ride.with(state))
        alarm.schedule(RideEngine.nextWakeAt(state))
    }

    private suspend fun exclusive(block: suspend () -> Unit) =
        withContext(NonCancellable) { mutex.withLock { block() } }

    private fun startService() {
        try {
            ContextCompat.startForegroundService(context, Intent(context, RideService::class.java))
        } catch (_: IllegalStateException) {
            // Sistem menolak start dari background. Alarm tetap terjadwal dan mencoba lagi di pengingat berikutnya.
        }
    }

    /** Memberi waktu notifikasi diteruskan ke band sebelum CPU tidur lagi. */
    private fun keepAwakeBriefly() {
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gowes:pengingat")
            .acquire(10_000L)
    }
}
