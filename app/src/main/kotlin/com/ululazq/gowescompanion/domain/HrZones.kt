package com.ululazq.gowescompanion.domain

import kotlin.math.roundToInt

data class HrZone(val number: Int, val name: String, val fromBpm: Int, val toBpm: Int)

object HrZones {
    private val names = listOf("Pemulihan", "Endurance", "Tempo", "Ambang", "Maksimal")

    fun isValid(rest: Int, max: Int): Boolean = rest in 30..120 && max in 120..230 && max - rest >= 40

    /** Karvonen: istirahat + persen x (maks - istirahat), dengan batas 50, 60, 70, 80, 90, dan 100 persen. */
    fun karvonen(rest: Int, max: Int): List<HrZone> {
        val bounds = (5..10).map { tenth -> (rest + (max - rest) * tenth / 10.0).roundToInt() }
        return names.mapIndexed { i, name ->
            val isLast = i == names.lastIndex
            HrZone(i + 1, name, bounds[i], if (isLast) bounds[i + 1] else bounds[i + 1] - 1)
        }
    }
}
