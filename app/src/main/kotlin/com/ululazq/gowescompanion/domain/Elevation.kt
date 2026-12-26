package com.ululazq.gowescompanion.domain

import kotlin.math.max
import kotlin.math.roundToInt

data class BigClimb(val fromKm: Double, val toKm: Double, val gainM: Int) {
    val grade: Double get() = gainM / ((toKm - fromKm) * 10)
}

/** Ketinggian rute tiap [STEP_KM], dalam meter. */
object Elevation {
    const val STEP_KM = 0.2
    private const val MIN_GAIN_M = 60
    private const val MIN_GRADE = 2.0

    /** Turun sejauh ini di tengah tanjakan belum memutusnya. */
    private const val DIP_M = 15
    private const val DIP_SHARE = 0.2

    /** Kosong kalau filenya tidak punya ketinggian. */
    fun sample(points: List<GeoPoint>): List<Int> {
        if (points.count { it.elevation != null } < 2) return emptyList()
        val result = mutableListOf<Int>()
        var walked = 0.0
        var lastKm = 0.0
        var last: Double? = null
        points.forEachIndexed { i, point ->
            if (i > 0) walked += RouteMath.distanceKm(points[i - 1], point)
            val height = point.elevation ?: return@forEachIndexed
            val before = last ?: height
            while (result.size * STEP_KM <= walked) {
                val share = if (walked > lastKm) (result.size * STEP_KM - lastKm) / (walked - lastKm) else 1.0
                result += (before + (height - before) * share.coerceIn(0.0, 1.0)).roundToInt()
            }
            last = height
            lastKm = walked
        }
        return result
    }

    fun encode(heights: List<Int>): String = heights.joinToString(",")
    fun decode(text: String): List<Int> = text.split(',').mapNotNull { it.toIntOrNull() }

    fun climbs(heights: List<Int>): List<BigClimb> {
        val found = mutableListOf<BigClimb>()
        var low = 0
        var top = 0
        fun close() {
            trimmed(heights, low, top)?.let(found::add)
        }
        for (i in heights.indices) {
            if (heights[i] >= heights[top]) top = i
            val gain = heights[top] - heights[low]
            if (heights[top] - heights[i] > max(DIP_M.toDouble(), gain * DIP_SHARE) || heights[i] < heights[low]) {
                close()
                low = i
                top = i
            }
        }
        close()
        return found
    }

    /** Jalan datar sebelum tanjakan tidak ikut dihitung, supaya kemiringannya tidak terlihat landai. */
    private fun trimmed(heights: List<Int>, low: Int, top: Int): BigClimb? {
        val start = (low until top).maxByOrNull { i ->
            val gain = (heights[top] - heights[i]).toDouble()
            gain * gain / (top - i)
        } ?: return null
        val climb = BigClimb(start * STEP_KM, top * STEP_KM, heights[top] - heights[start])
        return climb.takeIf { it.gainM >= MIN_GAIN_M && it.grade >= MIN_GRADE }
    }
}
