package com.ululazq.gowescompanion.domain

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/** Angin searah rute dalam km/jam. Plus dari depan, minus dari belakang. */
data class WindStretch(val fromKm: Double, val toKm: Double, val head: Int)

/** [go] dan [back] hanya terisi untuk rute yang kembali ke titik awal. */
data class RouteWind(val stretches: List<WindStretch>, val whole: Int, val go: Int? = null, val back: Int? = null)

object WindMath {
    private const val HOUR = 3_600_000L
    private const val PART_KM = 10.0

    /** Di bawah ini bedanya hampir tidak terasa di jalan. */
    const val FELT_KMH = 5

    /** [from] arah datangnya angin, [heading] arah gowes. */
    fun headwind(windKmh: Double, from: Double, heading: Double): Double = windKmh * cos(Math.toRadians(from - heading))

    fun along(route: GuideRoute, hours: List<HourForecast>, startAt: Long, speedKmh: Double): RouteWind? {
        if (route.points.size < 2 || route.lengthM < 1_000 || speedKmh <= 0) return null
        fun part(fromM: Double, toM: Double) = average(route, fromM, toM, hours, startAt, speedKmh)?.roundToInt()
        val length = route.lengthM
        val count = (length / 1000 / PART_KM).roundToInt().coerceIn(2, 8)
        val parts = (0 until count).map { i ->
            val from = length * i / count
            val to = length * (i + 1) / count
            WindStretch(from / 1000, to / 1000, part(from, to) ?: return null)
        }
        val round = RouteMath.distanceKm(route.points.first(), route.points.last()) * 1000 < maxOf(500.0, length * 0.05)
        return RouteWind(
            join(parts), part(0.0, length) ?: return null,
            go = if (round) part(0.0, length / 2) else null,
            back = if (round) part(length / 2, length) else null,
        )
    }

    /** Null kalau prakiraannya tidak mencakup jam lewatnya. */
    fun average(route: GuideRoute, fromM: Double, toM: Double, hours: List<HourForecast>, startAt: Long, speedKmh: Double, startM: Double = 0.0): Double? {
        val first = hours.firstOrNull()?.at ?: return null
        var sum = 0.0
        var meters = 0.0
        for (i in 0 until route.points.lastIndex) {
            val a = maxOf(route.at[i], fromM)
            val b = minOf(route.at[i + 1], toM)
            if (b <= a) continue
            val at = startAt + (((a + b) / 2 - startM) / 1000 / speedKmh * HOUR).toLong()
            if (at < first) return null
            val hour = hours.getOrNull(((at - first) / HOUR).toInt()) ?: return null
            val wind = headwind(hour.windKmh ?: return null, hour.windFrom ?: return null, Bearing.between(route.points[i], route.points[i + 1]))
            sum += wind * (b - a)
            meters += b - a
        }
        return if (meters == 0.0) null else sum / meters
    }

    /** Bagian berurutan yang rasanya sama dijadikan satu. */
    private fun join(parts: List<WindStretch>): List<WindStretch> = parts.fold(emptyList()) { joined, next ->
        val last = joined.lastOrNull()
        if (last == null || feel(last.head) != feel(next.head)) joined + next
        else {
            val before = last.toKm - last.fromKm
            val added = next.toKm - next.fromKm
            joined.dropLast(1) + last.copy(toKm = next.toKm, head = ((last.head * before + next.head * added) / (before + added)).roundToInt())
        }
    }

    private fun feel(head: Int): Int = if (abs(head) < FELT_KMH) 0 else if (head > 0) 1 else -1
}

object WindText {
    fun feel(head: Int): String = when {
        head >= WindMath.FELT_KMH -> "lawan angin $head km/jam"
        head <= -WindMath.FELT_KMH -> "didorong angin ${-head} km/jam"
        else -> "angin hampir tidak terasa"
    }

    fun summary(wind: RouteWind): String =
        if (wind.go != null && wind.back != null) "Berangkat ${feel(wind.go)}, pulang ${feel(wind.back)}"
        else "Rata-rata ${feel(wind.whole)}"
}
