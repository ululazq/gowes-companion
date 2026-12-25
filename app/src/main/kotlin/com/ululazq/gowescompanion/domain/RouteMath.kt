package com.ululazq.gowescompanion.domain

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double, val elevation: Double? = null)

data class RouteStats(val distanceKm: Double, val gainM: Int?, val highestM: Int?)

/** Posisi titik di layar, utara di atas. */
class FittedRoute(val x: FloatArray, val y: FloatArray, val kmPerPx: Double)

object RouteMath {
    private const val EARTH_KM = 6371.0
    private const val KM_PER_DEGREE = 111.195

    /** Naik turun di bawah 3 m dianggap goyangan GPS, bukan tanjakan. */
    private const val CLIMB_THRESHOLD_M = 3.0
    private const val MAX_POINTS = 800

    fun stats(points: List<GeoPoint>): RouteStats {
        val elevations = points.mapNotNull { it.elevation }
        return RouteStats(
            distanceKm = points.zipWithNext(::distanceKm).sum(),
            gainM = if (elevations.size < 2) null else Climb().apply { elevations.forEach(::add) }.total.roundToInt(),
            highestM = elevations.maxOrNull()?.roundToInt(),
        )
    }

    fun distanceKm(a: GeoPoint, b: GeoPoint): Double {
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return 2 * EARTH_KM * asin(min(1.0, sqrt(h)))
    }

    private class Climb {
        private var reference: Double? = null
        var total = 0.0
            private set

        fun add(elevation: Double) {
            val from = reference ?: elevation
            if (elevation >= from + CLIMB_THRESHOLD_M) total += elevation - from
            if (reference == null || abs(elevation - from) >= CLIMB_THRESHOLD_M) reference = elevation
        }
    }

    /** Tanjakan terkumpul di tiap km penuh, lalu totalnya di finis. Kosong kalau file tidak punya ketinggian. */
    fun climbs(points: List<GeoPoint>): List<Int> {
        if (points.count { it.elevation != null } < 2) return emptyList()
        val climb = Climb()
        val result = mutableListOf(0)
        var walked = 0.0
        points.forEachIndexed { i, point ->
            if (i > 0) walked += distanceKm(points[i - 1], point)
            point.elevation?.let(climb::add)
            while (walked >= result.size) result += climb.total.roundToInt()
        }
        return result + climb.total.roundToInt()
    }

    /** File GPX bisa berisi puluhan ribu titik. Untuk gambar selebar layar HP, 800 titik sudah lebih dari cukup. */
    fun thin(points: List<GeoPoint>): List<GeoPoint> {
        if (points.size <= MAX_POINTS) return points
        val step = stats(points).distanceKm / (MAX_POINTS - 1)
        val kept = mutableListOf(points.first())
        var walked = 0.0
        points.zipWithNext { a, b ->
            walked += distanceKm(a, b)
            if (walked >= step) {
                kept += b
                walked = 0.0
            }
        }
        if (kept.last() != points.last()) kept += points.last()
        return kept
    }

    fun encode(points: List<GeoPoint>): String =
        points.joinToString(";") { "${(it.lat * 1e5).roundToLong()},${(it.lon * 1e5).roundToLong()}" }

    fun decode(text: String): List<GeoPoint> = text.split(';').mapNotNull { pair ->
        val lat = pair.substringBefore(',').toLongOrNull()
        val lon = pair.substringAfter(',').toLongOrNull()
        if (lat == null || lon == null) null else GeoPoint(lat / 1e5, lon / 1e5)
    }

    fun fit(points: List<GeoPoint>, width: Float, height: Float): FittedRoute {
        val middleLat = (points.minOf { it.lat } + points.maxOf { it.lat }) / 2
        val lonScale = cos(Math.toRadians(middleLat)) * KM_PER_DEGREE
        val east = points.map { it.lon * lonScale }
        val north = points.map { it.lat * KM_PER_DEGREE }
        val west = east.min()
        val top = north.max()
        val spanX = east.max() - west
        val spanY = top - north.min()
        val kmPerPx = maxOf(spanX / width, spanY / height, 1e-6)
        val marginX = (width - spanX / kmPerPx) / 2
        val marginY = (height - spanY / kmPerPx) / 2
        return FittedRoute(
            x = FloatArray(points.size) { (marginX + (east[it] - west) / kmPerPx).toFloat() },
            y = FloatArray(points.size) { (marginY + (top - north[it]) / kmPerPx).toFloat() },
            kmPerPx = kmPerPx,
        )
    }

    /** Panjang garis skala yang bulat dan tidak lebih dari [maxKm]. */
    fun scaleBarKm(maxKm: Double): Double =
        listOf(100.0, 50.0, 20.0, 10.0, 5.0, 2.0, 1.0, 0.5, 0.2, 0.1).firstOrNull { it <= maxKm } ?: 0.05
}
