package com.ululazq.gowescompanion.domain

import kotlin.math.roundToLong

data class TracePoint(val lat: Double, val lon: Double, val at: Long, val hr: Int? = null)

/** Jalur ride lengkap dengan jamnya, untuk diekspor. Tiap titik ditulis sebagai selisih dari titik sebelumnya supaya hemat tempat. */
object RideTrace {
    /** Istirahat di satu tempat tidak memutus jalur, tapi pindah jauh tanpa sinyal iya. */
    private const val GAP_MS = 120_000L
    private const val GAP_KM = 0.3

    fun encode(points: List<TracePoint>): String {
        var lat = 0L
        var lon = 0L
        var sec = 0L
        return points.joinToString(";") { p ->
            val nextLat = (p.lat * 1e5).roundToLong()
            val nextLon = (p.lon * 1e5).roundToLong()
            val nextSec = p.at / 1000
            val text = "${nextLat - lat},${nextLon - lon},${nextSec - sec}" + p.hr?.let { ",$it" }.orEmpty()
            lat = nextLat
            lon = nextLon
            sec = nextSec
            text
        }
    }

    fun decode(text: String): List<TracePoint> {
        var lat = 0L
        var lon = 0L
        var sec = 0L
        return text.split(';').mapNotNull { item ->
            val parts = item.split(',')
            lat += parts[0].toLongOrNull() ?: return@mapNotNull null
            lon += parts.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
            sec += parts.getOrNull(2)?.toLongOrNull() ?: return@mapNotNull null
            TracePoint(lat / 1e5, lon / 1e5, sec * 1000, parts.getOrNull(3)?.toIntOrNull())
        }
    }

    fun segments(points: List<TracePoint>): List<List<TracePoint>> {
        val result = mutableListOf<MutableList<TracePoint>>()
        points.forEach { p ->
            val last = result.lastOrNull()?.last()
            val broken = last != null && p.at - last.at > GAP_MS &&
                RouteMath.distanceKm(GeoPoint(last.lat, last.lon), GeoPoint(p.lat, p.lon)) > GAP_KM
            if (last == null || broken) result += mutableListOf(p) else result.last() += p
        }
        return result
    }
}
