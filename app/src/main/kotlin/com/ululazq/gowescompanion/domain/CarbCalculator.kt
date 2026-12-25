package com.ululazq.gowescompanion.domain

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** [per3Hours] adalah jumlah bawaan untuk ride 3 jam. [isMeal] berarti dihitung sebagai jatah makan tiap 30 menit. */
enum class Food(val label: String, val carbGram: Int, val per3Hours: Int, val isMeal: Boolean) {
    ROTI("Roti coklat Sari Roti", 30, 2, true),
    PISANG("Pisang", 25, 2, true),
    COKLAT("Coklat bar / Beng-Beng", 22, 2, true),
    KURMA("Kurma kemasan kecil", 30, 1, true),
    GEL("Gel EJ Sport", 25, 0, true),
    ISOTONIK("Isotonik 500 ml", 30, 1, false),
    AIR("Air mineral 1,5 L buat isi bidon", 0, 1, false),
}

enum class CarbStatus { KURANG, CUKUP, LEBIH }

data class CarbNeed(
    val durationMin: Int,
    val minGram: Int,
    val maxGram: Int,
    val mealCount: Int,
) {
    fun statusOf(totalGram: Int): CarbStatus = when {
        totalGram < minGram -> CarbStatus.KURANG
        totalGram <= maxGram -> CarbStatus.CUKUP
        else -> CarbStatus.LEBIH
    }
}

object CarbCalculator {
    const val MIN_GRAM_PER_HOUR = 40
    const val MAX_GRAM_PER_HOUR = 60
    const val MINUTES_PER_MEAL = 30
    const val MAX_DURATION_MIN = 12 * 60

    /** Kalau durasi dan jarak sama-sama diisi, pakai yang lebih lama supaya bekal tidak kurang. */
    fun plannedMinutes(durationMin: Int?, distanceKm: Double?, speedKmh: Double): Int? {
        val fromDistance = distanceKm
            ?.takeIf { it > 0 && speedKmh > 0 }
            ?.let { (it / speedKmh * 60).roundToInt() }
        return listOfNotNull(durationMin?.takeIf { it > 0 }, fromDistance)
            .maxOrNull()
            ?.takeIf { it <= MAX_DURATION_MIN }
    }

    fun need(durationMin: Int): CarbNeed = CarbNeed(
        durationMin = durationMin,
        minGram = (durationMin * MIN_GRAM_PER_HOUR / 60.0).roundToInt(),
        maxGram = (durationMin * MAX_GRAM_PER_HOUR / 60.0).roundToInt(),
        mealCount = ceil(durationMin / MINUTES_PER_MEAL.toDouble()).toInt(),
    )

    fun shoppingList(durationMin: Int): Map<Food, Int> {
        val scale = durationMin / 180.0
        val list = Food.entries.associateWith { (it.per3Hours * scale).roundToInt() }.toMutableMap()
        list[Food.ISOTONIK] = max(1, list.getValue(Food.ISOTONIK))
        list[Food.AIR] = max(1, ceil(scale).toInt())

        val missingMeals = need(durationMin).mealCount - mealItems(list)
        if (missingMeals > 0) list[Food.PISANG] = list.getValue(Food.PISANG) + missingMeals
        return list
    }

    fun mealItems(list: Map<Food, Int>): Int = list.entries.sumOf { (food, qty) -> if (food.isMeal) qty else 0 }

    fun totalGram(list: Map<Food, Int>): Int = list.entries.sumOf { (food, qty) -> food.carbGram * qty }
}
