package com.ululazq.gowescompanion.ride

import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.ululazq.gowescompanion.data.ConditionsRepository
import com.ululazq.gowescompanion.data.Guide
import com.ululazq.gowescompanion.data.HeartDao
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.data.RideDao
import com.ululazq.gowescompanion.data.RouteDao
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.data.TrackDao
import com.ululazq.gowescompanion.domain.GpsTrack
import com.ululazq.gowescompanion.domain.PacePoint
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.PrayerCot
import com.ululazq.gowescompanion.domain.ReminderTimer
import com.ululazq.gowescompanion.domain.RideEngine
import com.ululazq.gowescompanion.domain.RideState
import com.ululazq.gowescompanion.domain.TrackCoverage
import com.ululazq.gowescompanion.domain.TrackTotals
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt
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
    private val tracks: TrackDao,
    private val gps: GpsRecorder,
    private val routes: RouteDao,
    private val navigator: Navigator,
    private val hearts: HeartDao,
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
            val id = rides.insert(
                Ride(
                    startedAt = now,
                    eat = state.eat,
                    drink = state.drink,
                    cotLimitAt = state.cotLimitAt,
                    verdict = conditions.observe(LocalDate.now(zone)).first()?.verdict,
                    targets = targetsFor(config),
                ),
            )
            config.rideRouteId?.let { routes.get(it) }?.let { navigator.follow(Guide.of(id, it)) }
            settings.update { it.copy(rideTargets = "", rideRouteId = null) }
            alarm.schedule(RideEngine.nextWakeAt(state))
        }
        startService(withGps = true)
    }

    /** Tanpa rencana per titik, jarak rencana tetap dipakai supaya perkiraan finisnya ada. */
    private fun targetsFor(config: Settings): String = config.rideTargets.ifEmpty {
        val km = config.planDistanceKm
        val minutes = config.plannedMinutes
        if (km == null || minutes == null) "" else Pacing.encode(listOf(PacePoint(km, minutes)))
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
            context.keepAwakeBriefly()
            result.events.forEach(notifier::show)
        }
    }

    /** Dari alarm atau reboot: bunyikan yang sudah waktunya, lalu hidupkan lagi service kalau tadi dimatikan. */
    suspend fun wakeUp() {
        tick()
        // Service yang masih hidup tidak dimulai lagi, karena dari background jenis lokasinya bisa lepas dan GPS mati
        if (rides.getActive() != null && !RideService.running) startService(withGps = false)
    }

    /** GPS hanya boleh dinyalakan saat app terlihat, jadi disambung lagi tiap app dibuka. */
    suspend fun attachGps() {
        if (gps.status.value == GpsStatus.OFF && settings.settings.first().gps && rides.getActive() != null) startService(withGps = true)
    }

    suspend fun setGps(on: Boolean) {
        settings.update { it.copy(gps = on) }
        if (rides.getActive() != null) startService(withGps = on)
    }

    /** Mengembalikan true kalau ada ride berjalan yang langsung dipandu. Selain itu rutenya menunggu ride berikutnya. */
    suspend fun followRoute(routeId: Long): Boolean {
        settings.update { it.copy(gps = true) }
        var riding = false
        exclusive {
            val ride = rides.getActive()
            val route = routes.get(routeId)
            if (ride != null && route != null) {
                navigator.follow(Guide.of(ride.id, route))
                riding = true
            }
        }
        if (riding) startService(withGps = true) else settings.update { it.copy(rideRouteId = routeId) }
        return riding
    }

    suspend fun stopGuide() = exclusive { rides.getActive()?.let { navigator.stop(it.id) } }

    suspend fun ate() = change { now -> notifier.cancelEat(); copy(eat = eat.done(now)) }
    suspend fun drank() = change { now -> notifier.cancelDrink(); copy(drink = drink.done(now)) }
    suspend fun snoozeEat() = change { now -> notifier.cancelEat(); copy(eat = eat.snoozed(now)) }
    suspend fun snoozeDrink() = change { now -> notifier.cancelDrink(); copy(drink = drink.snoozed(now)) }

    suspend fun finish(notify: Boolean) = exclusive {
        val ride = rides.getActive() ?: return@exclusive
        val now = System.currentTimeMillis()
        val totals = tracks.close(ride.id)?.totals
        val complete = totals != null && GpsTrack.coverage(totals, ride.startedAt, now) == TrackCoverage.LENGKAP
        val heart = hearts.get(ride.id)?.totals?.takeIf { it.covers(now - ride.startedAt) }
        rides.update(
            ride.copy(
                endedAt = now,
                distanceKm = ride.distanceKm ?: totals?.takeIf { complete }?.roundedKm,
                hrAvg = ride.hrAvg ?: heart?.avg,
                hrMax = ride.hrMax ?: heart?.max,
            ),
        )
        alarm.cancel()
        notifier.cancelReminders()
        navigator.pause()
        if (notify) notifier.showFinished(ride, now, totals?.distanceKm)
    }

    /** Untuk ride yang tidak sengaja diselesaikan. */
    suspend fun resume(id: Long) = exclusive {
        val ride = rides.get(id)
        if (ride == null || rides.getActive() != null) return@exclusive
        val state = RideEngine.resume(ride.state(), System.currentTimeMillis())
        // Jarak dari GPS dan detak jantung dari band masih akan berubah, sedangkan angka yang diketik user dibiarkan
        val fromGps = ride.distanceKm != null && ride.distanceKm == tracks.get(id)?.totals?.roundedKm
        val heart = hearts.get(id)?.totals
        rides.update(
            ride.with(state).copy(
                endedAt = null,
                distanceKm = ride.distanceKm.takeIf { !fromGps },
                hrAvg = ride.hrAvg.takeIf { it != heart?.avg },
                hrMax = ride.hrMax.takeIf { it != heart?.max },
            ),
        )
        notifier.cancelFinished()
        alarm.schedule(RideEngine.nextWakeAt(state))
        startService(withGps = true)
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

    private suspend fun startService(withGps: Boolean) {
        val useGps = withGps && gps.allowed() && settings.settings.first().gps
        try {
            ContextCompat.startForegroundService(
                context, Intent(context, RideService::class.java).putExtra(RideService.EXTRA_GPS, useGps),
            )
        } catch (_: IllegalStateException) {
            // Sistem menolak start dari background. Alarm tetap terjadwal dan mencoba lagi di pengingat berikutnya.
        }
    }
}

/** Memberi waktu notifikasi diteruskan ke band sebelum CPU tidur lagi. */
internal fun Context.keepAwakeBriefly() {
    getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gowes:pengingat")
        .acquire(10_000L)
}

/** Dua angka di belakang koma, sama dengan yang tampil di log. */
val TrackTotals.roundedKm: Double get() = (distanceKm * 100).roundToInt() / 100.0
