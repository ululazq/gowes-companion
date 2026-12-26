package com.ululazq.gowescompanion.domain

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

val RoutedPath.lengthKm: Double get() = points.zipWithNext(RouteMath::distanceKm).sum()

/** Menyambung [next] di ujung rute ini. Belokan di sambungannya dihitung dari sudutnya. */
operator fun RoutedPath.plus(next: RoutedPath): RoutedPath {
    if (points.isEmpty()) return next
    if (next.points.isEmpty()) return this
    val same = PathShape.samePlace(points.last(), next.points.first())
    val joined = points + if (same) next.points.drop(1) else next.points
    val shift = if (same) points.size - 1 else points.size
    val joint = shift.takeIf { same }?.let { PathShape.turnAt(joined, it) }
    val turns = this.turns.filter { it.index < shift } + listOfNotNull(joint) +
        next.turns.map { it.copy(index = it.index + shift) }.filter { it.index > shift }
    return RoutedPath(joined, turns)
}

object PathShape {
    private const val NEAR_M = 15.0
    private const val MIN_TURN = 35.0

    fun samePlace(a: GeoPoint, b: GeoPoint) = a.lat == b.lat && a.lon == b.lon

    /** Titik lewat sering jatuh di ujung gang. Masuk lalu keluar lagi lewat jalan yang sama dibuang dari rutenya. */
    fun withoutSpurs(path: RoutedPath): RoutedPath {
        val kept = mutableListOf<Int>()
        val cut = mutableSetOf<Int>()
        path.points.forEachIndexed { i, point ->
            when {
                kept.isNotEmpty() && samePlace(path.points[kept.last()], point) -> Unit
                kept.size >= 2 && samePlace(path.points[kept[kept.size - 2]], point) -> {
                    cut -= kept.removeAt(kept.lastIndex)
                    cut += kept.last()
                }
                else -> kept += i
            }
        }
        val points = kept.map { path.points[it] }
        val marks = path.turns.associateBy { it.index }
        val turns = kept.mapIndexedNotNull { new, old ->
            if (old in cut) turnAt(points, new) else marks[old]?.copy(index = new)
        }
        return RoutedPath(points, turns)
    }

    fun turnAt(points: List<GeoPoint>, index: Int): TurnMark? {
        if (index !in 1 until points.lastIndex) return null
        val at = points[index]
        val before = (index - 1 downTo 0).firstOrNull { RouteMath.distanceKm(points[it], at) * 1000 >= NEAR_M } ?: 0
        val after = (index + 1..points.lastIndex).firstOrNull { RouteMath.distanceKm(points[it], at) * 1000 >= NEAR_M } ?: points.lastIndex
        val angle = Bearing.turn(Bearing.between(points[before], at), Bearing.between(at, points[after]))
        return if (abs(angle) < MIN_TURN) null else TurnMark(index, TurnKind.ofAngle(angle))
    }

    /** Bagian rute yang jalannya sudah dilewati, 0 sampai 1. */
    fun repeatedShare(points: List<GeoPoint>): Double {
        val seen = HashSet<Set<Pair<Double, Double>>>()
        var total = 0.0
        var again = 0.0
        points.zipWithNext { a, b ->
            val km = RouteMath.distanceKm(a, b)
            total += km
            if (!seen.add(setOf(a.lat to a.lon, b.lat to b.lon))) again += km
        }
        return if (total == 0.0) 0.0 else again / total
    }
}

enum class LoopDirection(val label: String, val bearing: Double?) {
    BEBAS("Bebas", null), UTARA("Utara", 0.0), TIMUR("Timur", 90.0), SELATAN("Selatan", 180.0), BARAT("Barat", 270.0)
}

/** Rute memutar: titik di lingkaran yang menyinggung titik berangkat, lalu lingkarannya disesuaikan sampai jaraknya pas. */
class LoopSearch(private val start: GeoPoint, private val targetKm: Double, private val bearings: List<Double>) {
    private class Candidate(val path: RoutedPath, val score: Double, val off: Double)

    /** [route] mengembalikan null kalau titik-titik itu tidak tersambung jalan. */
    suspend fun run(route: suspend (List<GeoPoint>) -> RoutedPath?): RoutedPath? {
        var best: Candidate? = null
        var tries = 0
        for (bearing in bearings) {
            var radiusM = targetKm * 1000 / (2 * PI * ROAD_FACTOR)
            for (round in 1..MAX_ROUNDS) {
                if (tries++ == MAX_TRIES) return best?.usable()
                val path = route(circle(start, radiusM, bearing))?.let(PathShape::withoutSpurs) ?: break
                val km = path.lengthKm
                if (km < targetKm * 0.05) break
                val off = abs(km / targetKm - 1)
                val repeated = PathShape.repeatedShare(path.points)
                val score = off + repeated
                if (score < (best?.score ?: Double.MAX_VALUE)) best = Candidate(path, score, off)
                if (off <= CLOSE && repeated <= FEW_REPEATS) return path
                // Jaraknya sudah pas tapi banyak jalan yang diulang, jadi arahnya yang diganti
                if (off <= CLOSE) break
                radiusM *= (targetKm / km).coerceIn(0.4, 2.5)
            }
        }
        return best?.usable()
    }

    private fun Candidate.usable() = path.takeIf { off <= MAX_OFF }

    companion object {
        private const val ROAD_FACTOR = 1.3
        private const val CLOSE = 0.1
        private const val FEW_REPEATS = 0.15
        private const val MAX_OFF = 0.4
        private const val MAX_ROUNDS = 3
        private const val MAX_TRIES = 6
        private const val STOPS = 4

        /** Berlawanan arah jarum jam, supaya di Indonesia lebih banyak belok kiri yang tidak memotong jalur. */
        fun circle(start: GeoPoint, radiusM: Double, bearing: Double): List<GeoPoint> {
            val center = Bearing.move(start, radiusM, bearing)
            val stops = (1..STOPS).map { Bearing.move(center, radiusM, bearing + 180 - it * 360.0 / (STOPS + 1)) }
            return listOf(start) + stops + start
        }

        /** Untuk arah bebas, [first] diacak pemanggil supaya rute berikutnya berbeda. */
        fun bearings(direction: LoopDirection, first: Double): List<Double> =
            if (direction.bearing == null) listOf(0.0, 180.0, 90.0, 270.0).map { (first + it) % 360 }
            else listOf(0.0, 30.0, -30.0).map { (direction.bearing + it + 360) % 360 }
    }
}

/** Jalan kembali ke rute yang ditinggalkan, supaya titik lewat berikutnya tetap dilewati. */
object Rejoin {
    private const val NEAREST_M = 50.0
    private const val FARTHEST_M = 3_000.0

    /** Titik rute di depan yang paling dekat dari [here]. */
    fun target(route: GuideRoute, here: GeoPoint, alongM: Double): Int {
        val ahead = route.points.indices.filter { route.at[it] in alongM + NEAREST_M..alongM + FARTHEST_M }
        return ahead.minByOrNull { RouteMath.distanceKm(here, route.points[it]) }
            ?: route.at.indexOfFirst { it > alongM + NEAREST_M }.takeIf { it >= 0 }
            ?: route.points.lastIndex
    }

    /** [back] diikuti sampai titik [index] di [old], lalu sisa rute lama. */
    fun splice(back: GuideLine, old: GuideLine, index: Int): GuideLine {
        val rest = RoutedPath(old.points.drop(index), old.turns.filter { it.index >= index }.map { it.copy(index = it.index - index) })
        // Ujung jalan kembali bisa meleset beberapa meter dari titik rute
        val joined = RoutedPath(back.points.dropLast(1) + rest.points.first(), back.turns) + rest
        return GuideLine(joined.points, joined.turns)
    }

    /** Tanjakan terkumpul tiap km untuk rute gabungan. [climbs] milik rute lama yang panjangnya [oldKm]. */
    fun climbs(backClimbs: List<Int>, backKm: Double, climbs: List<Int>, oldKm: Double, fromKm: Double): List<Int> {
        if (climbs.size < 2 || backClimbs.size < 2) return emptyList()
        val total = backKm + (oldKm - fromKm).coerceAtLeast(0.0)
        fun at(km: Double) = if (km <= backKm) valueAt(backClimbs, backKm, km) else {
            valueAt(backClimbs, backKm, backKm) + valueAt(climbs, oldKm, fromKm + km - backKm) - valueAt(climbs, oldKm, fromKm)
        }
        return (0..total.toInt()).map { at(it.toDouble()).toInt() } + at(total).toInt()
    }

    /** Nilai terakhir di [climbs] milik garis finis, bukan km penuh. */
    private fun valueAt(climbs: List<Int>, lengthKm: Double, km: Double): Double {
        val from = km.toInt().coerceIn(0, climbs.size - 2)
        val start = from.toDouble()
        val end = if (from == climbs.size - 2) lengthKm else start + 1
        val t = if (end <= start) 1.0 else ((km - start) / (end - start)).coerceIn(0.0, 1.0)
        return climbs[from] + (climbs[from + 1] - climbs[from]) * t
    }
}
