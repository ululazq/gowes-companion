package com.ululazq.gowescompanion.domain

import kotlin.math.abs
import kotlin.math.hypot

enum class GuidePhase { MENUJU_RUTE, DI_RUTE, KELUAR, TERBALIK, SAMPAI }

data class NextTurn(val turn: Turn, val inM: Double, val then: Turn?)

/** Letak rute dari posisi sekarang. [side] dihitung dari arah jalan, null kalau belum bergerak. */
data class WayBack(val distanceM: Double, val bearing: Double, val side: Double?)

data class GuideState(
    val phase: GuidePhase,
    val alongM: Double,
    val leftM: Double,
    val next: NextTurn? = null,
    val wayBack: WayBack? = null,
    val climb: ClimbAhead? = null,
)

sealed interface GuideEvent {
    /** [now] berarti beloknya sudah di depan mata. */
    data class Turning(val next: NextTurn, val now: Boolean) : GuideEvent
    data class LeftRoute(val wayBack: WayBack) : GuideEvent
    data object BackOnRoute : GuideEvent
    data object WrongWay : GuideEvent
    data object Arrived : GuideEvent
}

class GuideStep(val state: GuideState, val events: List<GuideEvent>)

/**
 * Mencocokkan posisi GPS ke garis rute. Jalan yang sama bisa dilewati dua kali, jadi yang dicari bukan titik terdekat,
 * melainkan titik dekat yang sesuai dengan jarak tempuh dan arah jalan.
 */
class RouteFollower(private val route: GuideRoute, startM: Double? = null) {
    private var along: Double? = null
    private var expected = startM ?: 0.0
    private var peak = 0.0
    private var low = 0.0

    private var last: GpsFix? = null
    private var anchor: GpsFix? = null
    private var heading: Double? = null
    private var speed = DEFAULT_SPEED

    /** Arah jalan terakhir, null kalau belum bergerak. */
    val headingNow: Double? get() = heading

    private var missed = 0
    private var missedM = 0.0
    private var missedFrom: GeoPoint? = null
    private var jumpTo: Double? = null
    private var jumps = 0
    private var phase = GuidePhase.MENUJU_RUTE
    private var remindOffAt = 0L

    private var stageOf: Turn? = null
    private var stage = 0

    private class Match(val atM: Double, val offM: Double, val cost: Double)

    fun step(fix: GpsFix): GuideStep {
        val here = GeoPoint(fix.lat, fix.lon)
        val moved = last?.let { RouteMath.distanceKm(GeoPoint(it.lat, it.lon), here) * 1000 } ?: 0.0
        last = fix
        updateHeading(fix, here)

        val events = mutableListOf<GuideEvent>()
        if (phase == GuidePhase.SAMPAI) return GuideStep(GuideState(phase, route.lengthM, 0.0), events)

        expected += moved
        val reach = REACH_M + fix.accuracyM * 0.6
        val known = along
        val window = maxOf(WINDOW_M, moved * 1.5)
        val near = if (known == null) null else search(here, reach) { m, off, opposite ->
            if (abs(m - expected) > window && abs(m - known) > window) null
            else off + 0.3 * abs(m - expected) + if (opposite) 60.0 else 0.0
        }
        if (near != null) {
            settle(near.atM, events)
        } else {
            missed++
            missedM += moved
            if (missedFrom == null) missedFrom = here
            rejoin(here, reach, known)?.let { settle(it, events) } ?: leave(here, fix.at, events)
        }
        return GuideStep(stateNow(here, events), events)
    }

    /** Loncat ke bagian lain rute hanya kalau beberapa titik berturut-turut setuju. */
    private fun rejoin(here: GeoPoint, reach: Double, known: Double?): Double? {
        val far = search(here, reach) { m, off, opposite ->
            off + 0.01 * abs(m - expected) + (if (opposite) 60.0 else 0.0) + if (known != null && m < known - 100) 40.0 else 0.0
        }
        if (far == null) {
            jumpTo = null
            jumps = 0
            return null
        }
        if (known == null) return far.atM
        jumps = if (jumpTo.let { it != null && abs(it - far.atM) < 200 }) jumps + 1 else 1
        jumpTo = far.atM
        return far.atM.takeIf { jumps >= if (phase == GuidePhase.KELUAR) 2 else 3 }
    }

    private fun settle(m: Double, events: MutableList<GuideEvent>) {
        val before = along
        val jumped = before == null || abs(m - before) > WINDOW_M || phase == GuidePhase.KELUAR
        along = m
        expected = m
        missed = 0
        missedM = 0.0
        missedFrom = null
        jumpTo = null
        jumps = 0
        if (phase == GuidePhase.KELUAR) events += GuideEvent.BackOnRoute
        if (jumped) {
            peak = m
            low = m
        }
        if (m >= peak) {
            peak = m
            low = m
        }
        low = minOf(low, m)
        val wasWrong = phase == GuidePhase.TERBALIK
        phase = when {
            route.lengthM - m <= ARRIVE_M -> GuidePhase.SAMPAI
            m > low + 30 -> {
                peak = m
                low = m
                GuidePhase.DI_RUTE
            }
            peak - m > WRONG_WAY_M || (wasWrong && m < peak) -> GuidePhase.TERBALIK
            else -> GuidePhase.DI_RUTE
        }
        if (phase == GuidePhase.TERBALIK && !wasWrong) events += GuideEvent.WrongWay
        if (phase == GuidePhase.SAMPAI) events += GuideEvent.Arrived
    }

    private fun leave(here: GeoPoint, now: Long, events: MutableList<GuideEvent>) {
        if (along == null) return
        if (phase != GuidePhase.KELUAR) {
            // Sinyal yang bergoyang saat berhenti tidak boleh dianggap keluar rute
            val away = missedFrom?.let { RouteMath.distanceKm(it, here) * 1000 } ?: 0.0
            if (missed < 3 || away < 25) return
            phase = GuidePhase.KELUAR
        } else if (now < remindOffAt || missedM < 400) {
            return
        }
        remindOffAt = now + REMIND_MS
        missedM = 0.0
        events += GuideEvent.LeftRoute(wayBack(here))
    }

    private fun stateNow(here: GeoPoint, events: MutableList<GuideEvent>): GuideState {
        val m = along ?: 0.0
        val base = GuideState(phase, m, route.lengthM - m)
        return when (phase) {
            GuidePhase.MENUJU_RUTE -> base.copy(wayBack = wayBackToStart(here))
            GuidePhase.KELUAR -> base.copy(wayBack = wayBack(here))
            GuidePhase.TERBALIK, GuidePhase.SAMPAI -> base
            GuidePhase.DI_RUTE -> {
                val next = nextTurn(m)
                next?.let { warn(it, events) }
                base.copy(next = next, climb = route.climbAhead(m))
            }
        }
    }

    private fun nextTurn(m: Double): NextTurn? {
        val i = route.turns.indexOfFirst { it.atM > m - PASSED_M }
        val turn = route.turns.getOrNull(i) ?: return null
        val then = route.turns.getOrNull(i + 1)?.takeIf { it.atM - turn.atM < JOIN_M }
        return NextTurn(turn, (turn.atM - m).coerceAtLeast(0.0), then)
    }

    /** Dua kali per belokan: sekali untuk bersiap, sekali saat harus belok. */
    private fun warn(next: NextTurn, events: MutableList<GuideEvent>) {
        if (stageOf != next.turn) {
            val joined = stageOf?.let { next.turn.atM - it.atM < JOIN_M } == true
            stageOf = next.turn
            stage = if (joined) 1 else 0
        }
        val nowM = (speed * 9).coerceIn(40.0, 80.0)
        val soonM = (speed * 25).coerceIn(150.0, 250.0)
        when {
            stage < 2 && next.inM <= nowM -> {
                stage = 2
                events += GuideEvent.Turning(next, now = true)
            }
            stage < 1 && next.inM <= soonM && next.inM > nowM * 1.4 && next.turn.kind != TurnKind.LURUS -> {
                stage = 1
                events += GuideEvent.Turning(next, now = false)
            }
        }
    }

    private fun wayBack(here: GeoPoint): WayBack = toward(here, nearest(here))

    /** Sebelum bergabung, yang dituju awal rute. Kalau ada bagian rute yang jauh lebih dekat, bagian itu saja. */
    private fun wayBackToStart(here: GeoPoint): WayBack {
        val start = toward(here, route.points.first())
        val closest = wayBack(here)
        return if (closest.distanceM < start.distanceM / 2) closest else start
    }

    private fun toward(here: GeoPoint, target: GeoPoint): WayBack {
        val bearing = Bearing.between(here, target)
        return WayBack(RouteMath.distanceKm(here, target) * 1000, bearing, heading?.let { Bearing.turn(it, bearing) })
    }

    private fun nearest(here: GeoPoint): GeoPoint {
        var best = route.points.first()
        var bestM = Double.MAX_VALUE
        eachSegment(here) { i, t, off ->
            if (off < bestM) {
                bestM = off
                val a = route.points[i]
                val b = route.points[i + 1]
                best = GeoPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
            }
        }
        return best
    }

    private inline fun search(here: GeoPoint, reach: Double, cost: (Double, Double, Boolean) -> Double?): Match? {
        var best: Match? = null
        eachSegment(here) { i, t, off ->
            if (off <= reach) {
                val m = route.at[i] + (route.at[i + 1] - route.at[i]) * t
                val opposite = heading?.let {
                    abs(Bearing.turn(it, Bearing.between(route.points[i], route.points[i + 1]))) > 120
                } == true
                val c = cost(m, off, opposite)
                if (c != null && c < (best?.cost ?: Double.MAX_VALUE)) best = Match(m, off, c)
            }
        }
        return best
    }

    private inline fun eachSegment(here: GeoPoint, visit: (Int, Double, Double) -> Unit) {
        var ax = Bearing.east(here, route.points[0])
        var ay = Bearing.north(here, route.points[0])
        for (i in 0 until route.points.lastIndex) {
            val bx = Bearing.east(here, route.points[i + 1])
            val by = Bearing.north(here, route.points[i + 1])
            val dx = bx - ax
            val dy = by - ay
            val length2 = dx * dx + dy * dy
            val t = if (length2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / length2).coerceIn(0.0, 1.0)
            visit(i, t, hypot(ax + dx * t, ay + dy * t))
            ax = bx
            ay = by
        }
    }

    private fun updateHeading(fix: GpsFix, here: GeoPoint) {
        val from = anchor
        if (from == null) {
            anchor = fix
            return
        }
        val a = GeoPoint(from.lat, from.lon)
        val m = RouteMath.distanceKm(a, here) * 1000
        if (m < 10) return
        heading = Bearing.between(a, here)
        val seconds = (fix.at - from.at) / 1000.0
        if (seconds > 0) speed = speed * 0.5 + (m / seconds).coerceIn(1.0, 20.0) * 0.5
        anchor = fix
    }

    private companion object {
        const val DEFAULT_SPEED = 6.0
        const val REACH_M = 22.0
        const val WINDOW_M = 250.0
        const val WRONG_WAY_M = 120.0
        const val ARRIVE_M = 30.0
        const val PASSED_M = 5.0
        const val JOIN_M = 60.0
        const val REMIND_MS = 3 * 60_000L
    }
}
