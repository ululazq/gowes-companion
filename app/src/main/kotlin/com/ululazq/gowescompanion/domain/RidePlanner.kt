package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** [dayEnd] jam paling lambat berhenti, hanya dipakai kalau rutenya perlu lebih dari sehari. */
data class PlanInput(
    val route: GuideRoute,
    /** Panjang rute aslinya. Garis yang sudah diringkas sedikit lebih pendek. */
    val distanceKm: Double,
    /** Tanjakan terkumpul tiap km dari [RouteMath.climbs]. */
    val climbs: List<Int>,
    val gainM: Int?,
    val speedKmh: Double,
    val start: LocalDateTime,
    val dayKm: Int,
    val dayEnd: LocalTime,
    /** Null kalau data singgah belum diunduh. */
    val spots: List<RouteSpot>?,
    val towns: List<Town>,
    val zone: ZoneId,
)

/** [spot] null kalau tidak ada tempat yang tercatat di dekat situ. [food] tempat makan di dekatnya. */
data class PlanStop(
    val km: Double, val at: LocalDateTime, val minutes: Int, val prayers: List<Prayer>, val meal: Boolean,
    val spot: RouteSpot?, val food: RouteSpot?, val town: String?,
)

/** Ruas tanpa minimarket atau tempat makan yang tercatat. */
data class DryStretch(val fromKm: Double, val toKm: Double, val minutes: Int)

data class PlanDay(
    val fromKm: Double, val toKm: Double, val start: LocalDateTime, val end: LocalDateTime,
    val movingMin: Int, val gainM: Int, val stops: List<PlanStop>,
    /** Penginapan di akhir hari. Null di hari terakhir, atau kalau tidak ada yang tercatat. */
    val sleep: RouteSpot?, val town: String?, val dry: DryStretch?, val dark: Boolean,
) {
    val km get() = toKm - fromKm
    val carbs get() = CarbCalculator.need(movingMin)
    val waterMinL get() = movingMin / 60.0 * RidePlanner.WATER_MIN_L
    val waterMaxL get() = movingMin / 60.0 * RidePlanner.WATER_MAX_L
}

data class RidePlan(val days: List<PlanDay>) {
    val movingMin get() = days.sumOf { it.movingMin }
    val start get() = days.first().start
    val end get() = days.last().end
}

/** Menyusun jam lewat, istirahat, sholat, makan, dan menginap di sepanjang rute. */
object RidePlanner {
    const val WATER_MIN_L = 0.5
    const val WATER_MAX_L = 0.75
    val DAY_KM = 30..300
    val DAY_END_HOUR = 14..22

    private const val STEP_M = 200.0
    private const val REST_FROM_MIN = 75.0
    private const val REST_BEST_MIN = 90.0
    private const val REST_LATEST_MIN = 105.0

    /** Kalau tidak ada tempat sampai [REST_LATEST_MIN], lebih baik terus sedikit daripada berhenti di pinggir jalan kosong. */
    private const val REST_STRETCH_MIN = 125.0
    private const val REST_LEN = 15
    private const val PRAYER_LEN = 20
    private const val MEAL_LEN = 60

    /** Istirahat digabung dengan sholat berikutnya, asal gowesnya tidak lebih lama dari ini tanpa berhenti. */
    private const val WAIT_PRAYER_MIN = 135.0
    private const val ALMOST_THERE_MIN = 30.0
    private const val MOSQUE_REACH_M = 10_000.0
    private const val FOOD_REACH_M = 1_500.0
    private const val NO_FOOD_M = 5_000.0

    /** Penginapan biasanya hanya ada di kota, jadi harinya boleh lebih pendek atau lebih panjang supaya sampai di sana. */
    private const val SLEEP_SHIFT_M = 25_000.0
    private const val TOWN_REACH_KM = 12.0

    /** Hari terakhir boleh sedikit lebih jauh, daripada menginap lagi untuk sisa beberapa km. */
    private const val DAY_STRETCH = 1.15
    private const val LAST_STRETCH = 1.25
    private const val MIN_ROUTE_M = 500
    private const val MIN_DAY_MIN = 120L
    private const val DRY_MIN = 60
    private const val MAX_DAYS = 60

    /** Matahari terbit kira-kira selama ini setelah Subuh. */
    private const val DAWN_MIN = 70L

    fun plan(input: PlanInput): RidePlan? {
        if (input.route.lengthM < MIN_ROUTE_M || input.speedKmh <= 0) return null
        val walk = Walk(input)
        val days = mutableListOf<PlanDay>()
        var from = 0.0
        var start = input.start
        while (from < input.route.lengthM - 1 && days.size < MAX_DAYS) {
            val day = walk.day(from, start)
            days += day
            from = day.toKm * 1000
            start = start.toLocalDate().plusDays(1).atTime(input.start.toLocalTime())
        }
        return RidePlan(days)
    }

    private class Walk(private val input: PlanInput) {
        private val route = input.route
        private val length = route.lengthM
        private val spots = input.spots.orEmpty()
        private val multi = length / 1000 > input.dayKm * LAST_STRETCH

        private fun climbed(m: Double): Double {
            if (input.climbs.size < 2) return (input.gainM ?: 0) * m / length
            val km = (m / length * input.distanceKm).coerceIn(0.0, input.distanceKm)
            val low = km.toInt().coerceAtMost(input.climbs.size - 2)
            // Angka terakhir letaknya di finis, bukan di km bulat
            val span = if (low == input.climbs.size - 2) (input.distanceKm - low).coerceAtLeast(0.01) else 1.0
            return input.climbs[low] + (input.climbs[low + 1] - input.climbs[low]) * ((km - low) / span).coerceIn(0.0, 1.0)
        }

        /** Menit gowes dari start sampai [m]. Yang menanjak memakan waktu lebih lama. */
        private fun minutes(m: Double) = (m / 1000 + climbed(m) / 100 * TimeTarget.FLAT_KM_PER_100_M) / input.speedKmh * 60

        fun day(from: Double, start: LocalDateTime): PlanDay {
            val left = (length - from) / 1000
            if (!multi || left <= input.dayKm * LAST_STRETCH) {
                val last = ride(from, length, start)
                if (!multi || !last.end.isAfter(limit(start).plusMinutes(ALMOST_THERE_MIN.toLong()))) return last
            }
            // Sisanya dibagi rata, supaya hari terakhir tidak tinggal beberapa km
            val even = left / ceil(left / (input.dayKm * DAY_STRETCH)) * 1000
            var target = minOf(from + even, length)
            val limit = limit(start)
            while (target > from + STEP_M * 5 && ride(from, target, start).end.isAfter(limit)) target -= 1_000
            val shift = minOf(SLEEP_SHIFT_M, (target - from) / 3)
            val sleep = spots.filter { it.spot.kind == SpotKind.PENGINAPAN && it.atM in target - shift..target + shift && it.atM < length }
                .sortedBy { abs(it.atM - target) + 2 * it.offM }
                .firstOrNull { it.atM <= target || !ride(from, it.atM, start).end.isAfter(limit) }
            return ride(from, sleep?.atM ?: target, start).copy(sleep = sleep)
        }

        /** Berangkat sore pun tetap ada yang ditempuh hari itu. */
        private fun limit(start: LocalDateTime): LocalDateTime {
            val evening = start.toLocalDate().atTime(input.dayEnd)
            val least = start.plusMinutes(MIN_DAY_MIN)
            return if (evening.isAfter(least)) evening else least
        }

        private fun ride(from: Double, until: Double, start: LocalDateTime): PlanDay {
            val times = prayerTimes(start.toLocalDate(), pointAt((from + until) / 2))
            val stops = mutableListOf<PlanStop>()
            val done = times.filterValues { !it.isAfter(start) }.keys.toMutableSet()
            var stopped = 0L
            var restedAt = from
            var m = from
            fun clock(at: Double) = start.plusSeconds(((minutes(at) - minutes(from)) * 60).roundToLong()).plusMinutes(stopped)
            fun stop(at: Double, long: Int, prayers: List<Prayer>, meal: Boolean, spot: RouteSpot?) {
                stops += PlanStop(at / 1000, clock(at), long, prayers, meal, spot, if (meal && spot?.spot?.kind != SpotKind.MAKAN) food(at, spot) else null, town(pointAt(at)))
                stopped += long
                restedAt = at
                m = at
            }
            while (m < until) {
                m = minOf(m + STEP_M, until)
                val left = minutes(until) - minutes(m)
                val now = clock(m)
                val due = times.entries.firstOrNull { (prayer, at) -> prayer !in done && !now.isBefore(at) }
                if (due != null) {
                    if (left <= ALMOST_THERE_MIN) {
                        done += due.key
                        continue
                    }
                    val meal = due.key == Prayer.DZUHUR || due.key == Prayer.MAGHRIB
                    val place = prayerSpot(m, until, meal)
                    val at = place?.atM ?: m
                    // Dua waktu sholat bisa masuk sebelum masjid berikutnya
                    val prayers = times.filter { (prayer, time) -> prayer !in done && !clock(at).isBefore(time) }.keys.toList()
                    done += prayers
                    stop(at, if (meal) MEAL_LEN else PRAYER_LEN, prayers, meal, place)
                    continue
                }
                val ridden = minutes(m) - minutes(restedAt)
                if (ridden < REST_FROM_MIN || left <= ALMOST_THERE_MIN) continue
                val next = times.entries.firstOrNull { it.key !in done }?.value
                if (next != null && ridden + ChronoUnit.MINUTES.between(now, next) <= WAIT_PRAYER_MIN) continue
                val rest = restSpot(m, until, ridden)
                if (rest != null) stop(rest.atM, REST_LEN, emptyList(), false, rest)
                else if (ridden >= REST_LATEST_MIN) stop(m, REST_LEN, emptyList(), false, null)
            }
            val end = clock(until)
            return PlanDay(
                fromKm = from / 1000, toKm = until / 1000, start = start, end = end,
                movingMin = (minutes(until) - minutes(from)).roundToInt(), gainM = (climbed(until) - climbed(from)).roundToInt(),
                stops = stops, sleep = null, town = town(pointAt(until)), dry = dry(from, until), dark = dark(start, end, times),
            )
        }

        /** Tempat yang dicapai paling dekat dengan 90 menit gowes. Minimarket didahulukan karena ada air dan makanan. */
        private fun restSpot(m: Double, until: Double, ridden: Double): RouteSpot? {
            fun riddenAt(spot: RouteSpot) = ridden + minutes(spot.atM) - minutes(m)
            val ahead = spots.filter {
                it.atM >= m && minutes(until) - minutes(it.atM) > ALMOST_THERE_MIN / 2 && restCost(it.spot.kind) != null && riddenAt(it) <= REST_STRETCH_MIN
            }
            return ahead.filter { riddenAt(it) <= REST_LATEST_MIN }.minByOrNull { abs(riddenAt(it) - REST_BEST_MIN) + restCost(it.spot.kind)!! + detourMin(it) }
                ?: ahead.minByOrNull { riddenAt(it) + detourMin(it) }
        }

        /** Dalam menit, supaya bisa dibandingkan dengan selisih waktunya. */
        private fun restCost(kind: SpotKind): Double? = when (kind) {
            SpotKind.MINIMARKET -> 0.0
            SpotKind.SPBU, SpotKind.MAKAN -> 5.0
            SpotKind.MASJID -> 10.0
            SpotKind.BENGKEL, SpotKind.PENGINAPAN -> null
        }

        private fun detourMin(spot: RouteSpot) = 2 * spot.offM / 1000 / input.speedKmh * 60

        /** Masjid terdekat di depan, kalau bisa yang dekat tempat makan. Tanpa masjid, tempat makan atau SPBU. */
        private fun prayerSpot(m: Double, until: Double, meal: Boolean): RouteSpot? {
            val ahead = spots.filter { it.atM >= m && it.atM <= minOf(m + MOSQUE_REACH_M, until - 1) }
            val kinds = if (meal) listOf(SpotKind.MASJID, SpotKind.MAKAN, SpotKind.SPBU) else listOf(SpotKind.MASJID, SpotKind.SPBU)
            return kinds.firstNotNullOfOrNull { kind ->
                ahead.filter { it.spot.kind == kind }.minByOrNull {
                    it.atM - m + 2 * it.offM + if (meal && kind != SpotKind.MAKAN && food(it.atM, it) == null) NO_FOOD_M else 0.0
                }
            }
        }

        private fun food(at: Double, near: RouteSpot?): RouteSpot? {
            val around = spots.filter { abs(it.atM - at) <= FOOD_REACH_M && it != near }
            return listOf(SpotKind.MAKAN, SpotKind.MINIMARKET).firstNotNullOfOrNull { kind ->
                around.filter { it.spot.kind == kind }.minByOrNull { abs(it.atM - at) + 2 * it.offM }
            }
        }

        private fun dry(from: Double, until: Double): DryStretch? {
            if (input.spots == null) return null
            val at = spots.filter { (it.spot.kind == SpotKind.MINIMARKET || it.spot.kind == SpotKind.MAKAN) && it.atM > from && it.atM < until }.map { it.atM }
            val (a, b) = (listOf(from) + at + until).zipWithNext().maxBy { (a, b) -> minutes(b) - minutes(a) }
            val long = (minutes(b) - minutes(a)).roundToInt()
            return if (long < DRY_MIN) null else DryStretch(a / 1000, b / 1000, long)
        }

        private fun dark(start: LocalDateTime, end: LocalDateTime, times: Map<Prayer, LocalDateTime>): Boolean =
            start.isBefore(times.getValue(Prayer.SUBUH).plusMinutes(DAWN_MIN)) || end.isAfter(times.getValue(Prayer.MAGHRIB))

        private fun prayerTimes(date: LocalDate, point: GeoPoint): Map<Prayer, LocalDateTime> =
            PrayerTimes.of(date, Place("", point.lat, point.lon), input.zone).mapValues { date.atTime(it.value) }

        private fun town(point: GeoPoint): String? =
            input.towns.minByOrNull { RouteMath.distanceKm(it.point, point) }?.takeIf { RouteMath.distanceKm(it.point, point) <= TOWN_REACH_KM }?.name

        private fun pointAt(m: Double): GeoPoint {
            val found = route.at.binarySearch(m)
            return route.points[(if (found >= 0) found else -found - 1).coerceIn(0, route.points.lastIndex)]
        }
    }
}
