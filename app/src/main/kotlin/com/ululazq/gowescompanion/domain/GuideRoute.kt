package com.ululazq.gowescompanion.domain

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** [code] sama dengan kode petunjuk BRouter. [angle] dipakai untuk menggambar panah, minus berarti kiri. */
enum class TurnKind(val code: Int, val label: String, val angle: Int) {
    LURUS(1, "Lurus", 0),
    KIRI(2, "Belok kiri", -90),
    SERONG_KIRI(3, "Serong kiri", -45),
    TAJAM_KIRI(4, "Tajam ke kiri", -135),
    KANAN(5, "Belok kanan", 90),
    SERONG_KANAN(6, "Serong kanan", 45),
    TAJAM_KANAN(7, "Tajam ke kanan", 135),
    AMBIL_KIRI(8, "Ambil kiri", -25),
    AMBIL_KANAN(9, "Ambil kanan", 25),
    PUTAR_BALIK(10, "Putar balik", 180),
    BUNDARAN(14, "Bundaran", 0),
    ;

    companion object {
        /** Null untuk kode yang tidak perlu diucapkan, misalnya garis lurus di luar jalan. */
        fun of(code: Int): TurnKind? = when (code) {
            11, 15 -> PUTAR_BALIK
            13 -> BUNDARAN
            17 -> SERONG_KIRI
            18 -> SERONG_KANAN
            else -> entries.firstOrNull { it.code == code }
        }

        fun ofAngle(degrees: Double): TurnKind {
            val left = degrees < 0
            return when (abs(degrees)) {
                in 0.0..<55.0 -> if (left) SERONG_KIRI else SERONG_KANAN
                in 55.0..<120.0 -> if (left) KIRI else KANAN
                in 120.0..<160.0 -> if (left) TAJAM_KIRI else TAJAM_KANAN
                else -> PUTAR_BALIK
            }
        }
    }
}

/** [index] menunjuk titik di garis rute. [exit] hanya untuk bundaran, 0 kalau tidak diketahui. */
data class TurnMark(val index: Int, val kind: TurnKind, val exit: Int = 0)

/** Garis yang cukup rapat untuk dipandu, beserta letak beloknya. */
data class GuideLine(val points: List<GeoPoint>, val turns: List<TurnMark>) {
    companion object {
        fun encodeTurns(turns: List<TurnMark>): String = turns.joinToString(";") { "${it.index},${it.kind.code},${it.exit}" }

        fun decodeTurns(text: String): List<TurnMark> = text.split(';').mapNotNull { part ->
            val numbers = part.split(',').mapNotNull { it.toIntOrNull() }
            if (numbers.size != 3) null else TurnKind.of(numbers[1])?.let { TurnMark(numbers[0], it, numbers[2]) }
        }
    }
}

data class Turn(val atM: Double, val kind: TurnKind, val exit: Int)

/** Tanjakan di depan. [startsInM] 0 berarti sedang dilewati, dan [gainM] serta [lengthM] adalah sisanya. */
data class ClimbAhead(val startsInM: Double, val gainM: Int, val lengthM: Double)

class GuideRoute(val points: List<GeoPoint>, marks: List<TurnMark>, private val climbs: List<Int> = emptyList(), climbKm: Double? = null) {
    /** Jarak dari start ke tiap titik, dalam meter. */
    val at = DoubleArray(points.size).also { sums ->
        for (i in 1 until points.size) sums[i] = sums[i - 1] + RouteMath.distanceKm(points[i - 1], points[i]) * 1000
    }
    val lengthM: Double = at.lastOrNull() ?: 0.0
    val turns: List<Turn> = marks.filter { it.index in points.indices }.map { Turn(at[it.index], it.kind, it.exit) }.sortedBy { it.atM }

    /** Tanjakan dihitung dari file aslinya, yang sedikit lebih panjang daripada garis yang sudah diringkas. */
    private val climbScale = if (climbKm == null || climbKm <= 0) 1.0 else lengthM / (climbKm * 1000)

    fun pointAt(alongM: Double): GeoPoint {
        val found = at.binarySearch(alongM.coerceIn(0.0, lengthM))
        if (found >= 0) return points[found]
        val next = (-found - 1).coerceIn(1, points.lastIndex)
        val a = points[next - 1]
        val b = points[next]
        val t = (alongM - at[next - 1]) / (at[next] - at[next - 1])
        return GeoPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }

    fun climbAhead(alongM: Double): ClimbAhead? {
        if (climbs.size < 2 || climbScale <= 0) return null
        val km = alongM / climbScale / 1000
        val endKm = lengthM / climbScale / 1000
        val from = km.toInt().coerceIn(0, climbs.size - 2)
        fun gain(k: Int) = climbs[k + 1] - climbs[k]
        var start = from
        while (start < climbs.size - 1 && gain(start) < STEEP_M_PER_KM) start++
        if (start >= climbs.size - 1) return null
        var end = start
        while (end < climbs.size - 1 && gain(end) >= STEEP_M_PER_KM / 2) end++
        val inside = start == from && km > start
        // Di tengah km yang sedang dilewati, tanjakannya dianggap rata
        val passed = if (inside) (gain(start) * (km - start)).toInt() else 0
        val left = climbs[end] - climbs[start] - passed
        if (left < MIN_CLIMB_M) return null
        val startKm = if (inside) km else start.toDouble()
        return ClimbAhead(
            startsInM = (startKm - km).coerceAtLeast(0.0) * 1000 * climbScale,
            gainM = left,
            lengthM = (minOf(end.toDouble(), endKm) - startKm) * 1000 * climbScale,
        )
    }

    private companion object {
        const val STEEP_M_PER_KM = 25
        const val MIN_CLIMB_M = 30
    }
}

/** Arah dalam derajat searah jarum jam, 0 berarti utara. */
object Bearing {
    private const val M_PER_DEGREE = 111_195.0

    fun east(from: GeoPoint, to: GeoPoint) = (to.lon - from.lon) * M_PER_DEGREE * cos(Math.toRadians(from.lat))
    fun north(from: GeoPoint, to: GeoPoint) = (to.lat - from.lat) * M_PER_DEGREE

    fun of(east: Double, north: Double): Double = (Math.toDegrees(atan2(east, north)) + 360) % 360
    fun between(from: GeoPoint, to: GeoPoint): Double = of(east(from, to), north(from, to))

    fun move(from: GeoPoint, meters: Double, degrees: Double): GeoPoint {
        val r = Math.toRadians(degrees)
        return GeoPoint(
            from.lat + meters * cos(r) / M_PER_DEGREE,
            from.lon + meters * sin(r) / (M_PER_DEGREE * cos(Math.toRadians(from.lat))),
        )
    }

    /** Selisih dari [from] ke [to], antara -180 dan 180. Minus berarti ke kiri. */
    fun turn(from: Double, to: Double): Double = ((to - from + 540) % 360) - 180
}

object GuideBuilder {
    private const val TOLERANCE_M = 2.0

    /** Satu baris database tidak boleh lebih dari 2 MB, jadi rute yang sangat panjang diringkas lebih kasar. */
    private const val MAX_POINTS = 40_000
    private const val NEAR_M = 15.0
    private const val FAR_M = 45.0
    private const val MIN_TURN = 35.0
    private const val MIN_KINK = 50.0
    private const val MERGE_M = 30.0

    /** GPX tidak berisi petunjuk belok, jadi beloknya ditebak dari bentuk garis. */
    fun fromTrack(points: List<GeoPoint>): GuideLine {
        val line = simplify(points, emptySet()).map { points[it] }
        return GuideLine(line, findTurns(line))
    }

    /** Petunjuk belok dari penghitung rute menunjuk titik tertentu, jadi titik itu tidak boleh ikut diringkas. */
    fun fromRouter(points: List<GeoPoint>, turns: List<TurnMark>): GuideLine {
        val valid = turns.filter { it.index in points.indices }
        val kept = simplify(points, valid.mapTo(HashSet()) { it.index })
        val place = kept.withIndex().associate { (new, old) -> old to new }
        return GuideLine(kept.map { points[it] }, valid.map { it.copy(index = place.getValue(it.index)) })
    }

    private fun simplify(points: List<GeoPoint>, keep: Set<Int>): List<Int> {
        var tolerance = TOLERANCE_M
        while (true) {
            val kept = simplify(points, keep, tolerance)
            if (kept.size <= MAX_POINTS) return kept
            tolerance *= 2
        }
    }

    /** Douglas-Peucker tanpa rekursi, karena file GPX bisa berisi puluhan ribu titik. */
    private fun simplify(points: List<GeoPoint>, keep: Set<Int>, toleranceM: Double): List<Int> {
        val kept = BooleanArray(points.size)
        val fixed = (keep + 0 + points.lastIndex).sorted()
        fixed.forEach { kept[it] = true }
        val ranges = ArrayDeque(fixed.zipWithNext())
        while (ranges.isNotEmpty()) {
            val (from, to) = ranges.removeLast()
            val a = points[from]
            val x = Bearing.east(a, points[to])
            val y = Bearing.north(a, points[to])
            val length = hypot(x, y)
            var worst = toleranceM
            var split = -1
            for (i in from + 1 until to) {
                val px = Bearing.east(a, points[i])
                val py = Bearing.north(a, points[i])
                val t = if (length == 0.0) 0.0 else ((px * x + py * y) / (length * length)).coerceIn(0.0, 1.0)
                val off = hypot(px - x * t, py - y * t)
                if (off > worst) {
                    worst = off
                    split = i
                }
            }
            if (split >= 0) {
                kept[split] = true
                ranges.addLast(from to split)
                ranges.addLast(split to to)
            }
        }
        return points.indices.filter { kept[it] }
    }

    private class Corner(val index: Int, val atM: Double, val sharp: Double, val angle: Double)

    /** Belokan jalan mengubah arah di satu tempat, sedangkan tikungan melengkung mengubahnya pelan-pelan. */
    private fun findTurns(line: List<GeoPoint>): List<TurnMark> {
        val route = GuideRoute(line, emptyList())
        val length = route.lengthM
        val corners = mutableListOf<Corner>()
        for (i in 1 until line.lastIndex) {
            val m = route.at[i]
            if (m < MERGE_M || length - m < NEAR_M) continue
            val before = pointAt(route, m - NEAR_M)
            val after = pointAt(route, m + NEAR_M)
            val near = Bearing.turn(Bearing.between(before, line[i]), Bearing.between(line[i], after))
            val far = Bearing.turn(
                Bearing.between(pointAt(route, m - FAR_M), before),
                Bearing.between(after, pointAt(route, m + FAR_M)),
            )
            val sameSide = near * far > 0
            val clear = if (sameSide && abs(far) >= MIN_TURN) abs(near) >= MIN_TURN && abs(near) >= abs(far) * 0.6 else abs(near) >= MIN_KINK
            if (!clear) continue
            val corner = Corner(i, m, near, if (sameSide && abs(far) > abs(near)) far else near)
            val last = corners.lastOrNull()
            when {
                last == null || m - last.atM > MERGE_M || last.sharp * near < 0 -> corners += corner
                abs(near) > abs(last.sharp) -> corners[corners.lastIndex] = corner
            }
        }
        return corners.map { TurnMark(it.index, TurnKind.ofAngle(it.angle)) }
    }

    private fun pointAt(route: GuideRoute, m: Double): GeoPoint {
        val target = m.coerceIn(0.0, route.lengthM)
        val found = route.at.binarySearch(target)
        if (found >= 0) return route.points[found]
        val next = (-found - 1).coerceIn(1, route.points.lastIndex)
        val a = route.points[next - 1]
        val b = route.points[next]
        val span = route.at[next] - route.at[next - 1]
        val t = if (span <= 0) 0.0 else (target - route.at[next - 1]) / span
        return GeoPoint(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }
}
