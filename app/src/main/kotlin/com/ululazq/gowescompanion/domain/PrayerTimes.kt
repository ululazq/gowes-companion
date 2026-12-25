package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

enum class Prayer(val label: String) {
    SUBUH("Subuh"),
    DZUHUR("Dzuhur"),
    ASHAR("Ashar"),
    MAGHRIB("Maghrib"),
    ISYA("Isya"),
}

data class Place(val name: String, val latitude: Double, val longitude: Double) {
    companion object {
        val JAKARTA = Place("Jakarta", -6.21462, 106.84513)
    }
}

data class NextPrayer(val prayer: Prayer?, val time: LocalTime) {
    val label: String get() = prayer?.label ?: "Sholat"
}

/** Kriteria Kemenag: Subuh 20 derajat, Isya 18 derajat, Ashar mazhab Syafi'i, ditambah menit ihtiyat. */
object PrayerTimes {
    private const val IHTIYAT_MIN = 2.0
    private const val IHTIYAT_DZUHUR_MIN = 3.0

    /** Dicocokkan dengan jadwal resmi enam kota. Bagian di atas 2 menit setara matahari terbenam 1 derajat. */
    private const val IHTIYAT_MAGHRIB_MIN = 2.8

    fun of(date: LocalDate, place: Place, zone: ZoneId): Map<Prayer, LocalTime> {
        val offset = zone.rules.getOffset(date.atTime(LocalTime.NOON)).totalSeconds / 3600.0
        val day = date.toEpochDay() - EPOCH_DAY_2000
        fun at(guess: Double, ihtiyat: Double, angle: (Double) -> Double?): LocalTime {
            var hour = guess
            repeat(3) {
                val sun = sun(day + (hour - offset) / 24 - 0.5)
                val noon = 12 - sun.equation - place.longitude / 15 + offset
                val altitude = angle(sun.declination)
                val away = if (altitude == null) 0.0 else hoursFromNoon(altitude, place.latitude, sun.declination)
                hour = if (guess < 12) noon - away else noon + away
            }
            return LocalTime.MIN.plusMinutes(ceil(hour * 60 + ihtiyat).toLong())
        }
        return mapOf(
            Prayer.SUBUH to at(5.0, IHTIYAT_MIN) { -20.0 },
            Prayer.DZUHUR to at(12.0, IHTIYAT_DZUHUR_MIN) { null },
            Prayer.ASHAR to at(15.0, IHTIYAT_MIN) { declination ->
                Math.toDegrees(atan(1 / (1 + tan(Math.toRadians(abs(place.latitude - declination))))))
            },
            Prayer.MAGHRIB to at(18.0, IHTIYAT_MAGHRIB_MIN) { -0.833 },
            Prayer.ISYA to at(19.0, IHTIYAT_MIN) { -18.0 },
        )
    }

    fun next(after: LocalDateTime, place: Place, zone: ZoneId): NextPrayer {
        val today = of(after.toLocalDate(), place, zone).entries.firstOrNull { it.value > after.toLocalTime() }
        val (prayer, time) = today ?: of(after.toLocalDate().plusDays(1), place, zone).entries.first()
        return NextPrayer(prayer, time)
    }

    private class Sun(val declination: Double, val equation: Double)

    /** Rumus almanak ringkas USNO, meleset kurang dari semenit untuk abad ini. [d] dihitung dari 1 Januari 2000 siang UTC. */
    private fun sun(d: Double): Sun {
        val anomaly = Math.toRadians(357.529 + 0.98560028 * d)
        val mean = (280.459 + 0.98564736 * d).mod(360.0)
        val longitude = Math.toRadians(mean + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly))
        val tilt = Math.toRadians(23.439 - 0.00000036 * d)
        val ascension = Math.toDegrees(atan2(cos(tilt) * sin(longitude), cos(longitude))) / 15
        return Sun(
            declination = Math.toDegrees(asin(sin(tilt) * sin(longitude))),
            equation = (mean / 15 - ascension + 12).mod(24.0) - 12,
        )
    }

    private fun hoursFromNoon(altitude: Double, latitude: Double, declination: Double): Double {
        val lat = Math.toRadians(latitude)
        val dec = Math.toRadians(declination)
        val cosine = (sin(Math.toRadians(altitude)) - sin(lat) * sin(dec)) / (cos(lat) * cos(dec))
        return Math.toDegrees(acos(cosine.coerceIn(-1.0, 1.0))) / 15
    }

    private val EPOCH_DAY_2000 = LocalDate.of(2000, 1, 1).toEpochDay()
}
