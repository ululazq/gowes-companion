package com.ululazq.gowescompanion.ride

import android.content.Context
import com.ululazq.gowescompanion.data.Guide
import com.ululazq.gowescompanion.data.GuideDao
import com.ululazq.gowescompanion.data.RoadRouter
import com.ululazq.gowescompanion.data.RouteResult
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.GpsFix
import com.ululazq.gowescompanion.domain.GuideBuilder
import com.ululazq.gowescompanion.domain.GuideEvent
import com.ululazq.gowescompanion.domain.GuideLine
import com.ululazq.gowescompanion.domain.GuidePhase
import com.ululazq.gowescompanion.domain.GuideState
import com.ululazq.gowescompanion.domain.GuideText
import com.ululazq.gowescompanion.domain.Rejoin
import com.ululazq.gowescompanion.domain.RouteFollower
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.domain.RoutedPath
import com.ululazq.gowescompanion.domain.lengthKm
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Panduan terakhir untuk ditampilkan. [at] jam posisinya diterima. */
data class GuideView(val rideId: Long, val state: GuideState, val at: Long, val rerouting: Boolean)

/** Memandu ride yang sedang berjalan. Menerima tiap titik GPS dari [GpsRecorder]. */
class Navigator(
    private val context: Context,
    private val guides: GuideDao,
    private val settings: SettingsRepository,
    private val notifier: RideNotifier,
    private val speaker: Speaker,
    private val router: RoadRouter,
    private val scope: CoroutineScope,
) {
    private class Active(val guide: Guide) {
        val route = guide.toRoute()
        val follower = RouteFollower(route, guide.alongM.takeIf { it > 0 })
        var savedM = guide.alongM
    }

    private val mutex = Mutex()
    private var active: Active? = null

    /** Ride yang sudah diperiksa dan ternyata tidak mengikuti rute, supaya database tidak dibaca tiap 3 detik. */
    private var idleRide: Long? = null
    private var rerouting: Job? = null
    private var retryAt = 0L

    private val _view = MutableStateFlow<GuideView?>(null)
    val view = _view.asStateFlow()

    /** Hanya ride terakhir yang bisa dilanjutkan, jadi panduan ride lama tidak disimpan. */
    suspend fun follow(guide: Guide) = mutex.withLock {
        guides.deleteAll()
        guides.save(guide)
        reset()
    }

    suspend fun stop(rideId: Long) = mutex.withLock {
        guides.delete(rideId)
        reset()
    }

    /** Ride selesai. Rutenya disimpan dulu karena ride bisa dilanjutkan lagi. */
    suspend fun pause() = mutex.withLock { reset() }

    private fun reset() {
        rerouting?.cancel()
        rerouting = null
        active = null
        idleRide = null
        retryAt = 0
        _view.value = null
        notifier.cancelGuide()
        speaker.release()
    }

    suspend fun onFix(rideId: Long, fix: GpsFix) = mutex.withLock {
        if (fix.accuracyM > MAX_ACCURACY_M || idleRide == rideId) return@withLock
        val current = active?.takeIf { it.guide.rideId == rideId } ?: load(rideId) ?: return@withLock
        val step = current.follower.step(fix)
        val state = step.state
        _view.value = GuideView(rideId, state, fix.at, rerouting?.isActive == true)
        step.events.forEach { announce(it) }
        if (abs(state.alongM - current.savedM) >= SAVE_M) {
            guides.setAlong(rideId, state.alongM)
            current.savedM = state.alongM
        }
        if (state.phase == GuidePhase.KELUAR) reroute(current, fix, state.alongM)
    }

    private suspend fun load(rideId: Long): Active? {
        val guide = guides.get(rideId)
        // Rute kurang dari dua titik tidak bisa dipandu
        val loaded = guide?.takeIf { RouteMath.decode(it.line).size >= 2 }?.let(::Active)
        if (loaded == null) idleRide = rideId
        active = loaded
        return loaded
    }

    /** Ke tujuan lewat jalan baru, atau untuk rute lewat beberapa titik, kembali ke garis rutenya di depan. */
    private fun reroute(from: Active, fix: GpsFix, alongM: Double) {
        val here = GeoPoint(fix.lat, fix.lon)
        val back = if (from.guide.rejoin) Rejoin.target(from.route, here, alongM) else null
        val target = back?.let(from.route.points::get) ?: from.guide.destination ?: return
        if (rerouting?.isActive == true || fix.at < retryAt) return
        retryAt = fix.at + RETRY_MS
        _view.update { it?.copy(rerouting = true) }
        rerouting = scope.launch {
            val result = router.route(listOf(here, target), from.guide.quiet, from.follower.headingNow)
            mutex.withLock {
                // Selama dihitung, user bisa sudah kembali ke rute atau mengganti rute
                if (result is RouteResult.Found && active === from && _view.value?.state?.phase == GuidePhase.KELUAR) {
                    if (back == null) replace(from.guide, result.path) else rejoin(from, result.path, back)
                }
                _view.update { it?.copy(rerouting = false) }
            }
        }
    }

    private suspend fun replace(old: Guide, path: RoutedPath) {
        val line = GuideBuilder.fromRouter(path.points, path.turns)
        val km = RouteMath.stats(path.points).distanceKm
        val guide = old.copy(
            distanceKm = km,
            line = RouteMath.encode(line.points),
            turns = GuideLine.encodeTurns(line.turns),
            profile = RouteMath.climbs(path.points).joinToString(","),
            alongM = 0.0,
        )
        guides.save(guide)
        active = Active(guide)
        tell("Rute baru", "${GuideText.distance(km * 1000)} ke tujuan", GuideText.spokenNewRoute(km * 1000))
    }

    private suspend fun rejoin(from: Active, path: RoutedPath, index: Int) {
        val old = from.guide
        val line = Rejoin.splice(GuideBuilder.fromRouter(path.points, path.turns), GuideLine(from.route.points, GuideLine.decodeTurns(old.turns)), index)
        val backKm = path.lengthKm
        val oldKm = from.route.lengthM / 1000
        val fromKm = from.route.at[index] / 1000
        val guide = old.copy(
            distanceKm = backKm + oldKm - fromKm,
            line = RouteMath.encode(line.points),
            turns = GuideLine.encodeTurns(line.turns),
            profile = Rejoin.climbs(RouteMath.climbs(path.points), backKm, old.climbs, oldKm, fromKm).joinToString(","),
            alongM = 0.0,
        )
        guides.save(guide)
        active = Active(guide)
        tell("Jalan kembali ke rute", "${GuideText.distance(backKm * 1000)} lagi", GuideText.spokenWayBack(backKm * 1000))
    }

    private suspend fun announce(event: GuideEvent) {
        if (settings.settings.first().guideVoice) speaker.say(GuideText.spoken(event))
        context.keepAwakeBriefly()
        notifier.show(event)
    }

    private suspend fun tell(title: String, text: String, spoken: String) {
        if (settings.settings.first().guideVoice) speaker.say(spoken)
        context.keepAwakeBriefly()
        notifier.showNewRoute(title, text)
    }

    private companion object {
        const val MAX_ACCURACY_M = 35f
        const val SAVE_M = 100.0
        const val RETRY_MS = 30_000L
    }
}
