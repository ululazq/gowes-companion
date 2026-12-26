package com.ululazq.gowescompanion.domain

import kotlin.math.roundToInt

/** Prakiraan untuk satu jam mulai [at] (epoch milidetik). Kolom null berarti sumbernya tidak memberi angka. */
data class HourForecast(
    val at: Long,
    val aqi: Int?,
    val weatherCode: Int?,
    val rainChance: Int?,
    val feelsLike: Double?,
    val windKmh: Double?,
    val pm25: Double? = null,
    /** Arah datangnya angin dalam derajat, 0 berarti dari utara. */
    val windFrom: Double? = null,
)

/** Kondisi terburuk selama ride, bukan rata-ratanya. */
data class Outlook(
    val from: Long,
    val until: Long,
    val aqi: Int,
    val rain: Rain,
    val rainChance: Int?,
    val feelsLikeMax: Int?,
    val windMaxKmh: Int?,
    /** Rata-rata selama ride, karena yang penting jumlah yang terhirup. */
    val pm25: Int? = null,
) {
    companion object {
        private const val HOUR = 3_600_000L

        fun of(hours: List<HourForecast>, from: Long, until: Long): Outlook? {
            val ride = hours.filter { it.at < until && it.at + HOUR > from }
            // Kalau ujung ride di luar prakiraan, lebih baik tidak memutuskan daripada memutuskan dari sebagian jam.
            if (ride.isEmpty() || ride.last().at + HOUR < until || ride.first().at > from) return null
            return Outlook(
                from = from,
                until = until,
                aqi = ride.mapNotNull { it.aqi }.maxOrNull() ?: return null,
                rain = ride.mapNotNull { it.weatherCode }.maxOfOrNull(::rainOf) ?: return null,
                rainChance = ride.mapNotNull { it.rainChance }.maxOrNull(),
                feelsLikeMax = ride.mapNotNull { it.feelsLike }.maxOrNull()?.roundToInt(),
                windMaxKmh = ride.mapNotNull { it.windKmh }.maxOrNull()?.roundToInt(),
                pm25 = ride.mapNotNull { it.pm25 }.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            )
        }

        /** Kode cuaca WMO. Hujan sedang ikut dihitung deras, karena jalan sudah basah dan jarak pandang turun. */
        fun rainOf(code: Int): Rain = when (code) {
            in 95..99 -> Rain.PETIR
            63, 65, 66, 67, 81, 82 -> Rain.HUJAN_DERAS
            in 71..77, 85, 86 -> Rain.HUJAN_DERAS
            in 51..57, 61, 80 -> Rain.GERIMIS
            else -> Rain.KERING
        }
    }
}
