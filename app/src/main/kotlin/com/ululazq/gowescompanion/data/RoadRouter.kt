package com.ululazq.gowescompanion.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import btools.router.FormatJson
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import com.ululazq.gowescompanion.domain.Bearing
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.LoopDirection
import com.ululazq.gowescompanion.domain.LoopSearch
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.domain.RouteProgress
import com.ululazq.gowescompanion.domain.RoutedPath
import com.ululazq.gowescompanion.domain.RouterJson
import com.ululazq.gowescompanion.domain.plus
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

sealed interface RouteResult {
    data class Found(val path: RoutedPath) : RouteResult
    data class NeedsData(val tiles: Set<String>) : RouteResult

    /** Salah satu titiknya tidak dekat jalan mana pun yang boleh dilewati sepeda. */
    data object FarFromRoad : RouteResult

    /** Titik nomor [index] ada di area yang tidak tersambung ke jalan umum. */
    data class Isolated(val index: Int) : RouteResult
    data object NoRoad : RouteResult
}

/** Menghitung rute sepeda di HP dengan BRouter. Tidak memakai internet. */
class RoadRouter(private val context: Context, private val roads: OfflineData) {
    private val mutex = Mutex()
    private val profiles = File(roads.dir.parentFile, "profiles")

    /** Rute lewat semua [points] berurutan. [heading] mencegah rute pengganti yang langsung menyuruh putar balik. */
    suspend fun route(points: List<GeoPoint>, quiet: Boolean, heading: Double? = null, onProgress: (Double) -> Unit = {}): RouteResult {
        val missing = roads.missing(points)
        if (missing.isNotEmpty()) return RouteResult.NeedsData(missing)
        return connect(points, quiet, heading, onProgress)
    }

    private suspend fun connect(points: List<GeoPoint>, quiet: Boolean, heading: Double?, onProgress: (Double) -> Unit): RouteResult = mutex.withLock {
        // Taman atau stasiun bisa hanya tersambung lewat tangga, jadi tangga boleh kalau tidak ada jalan lain
        calculate(points, quiet, heading, stairs = false, onProgress).takeIf { it is RouteResult.Found }
            ?: calculate(points, quiet, heading, stairs = true, onProgress).let { result ->
                // Di tengah ride titik awalnya posisi HP yang sebenarnya, jadi tidak digeser
                if (heading == null) result.orMoved(points) { calculate(it, quiet, null, stairs = false, onProgress) } else result
            }
    }

    /** Menggeser titik yang terisolasi sampai 200 m, karena jalan umum terdekat biasanya di sebelahnya. */
    private suspend fun RouteResult.orMoved(points: List<GeoPoint>, route: suspend (List<GeoPoint>) -> RouteResult): RouteResult {
        var at = points
        var last = this
        repeat(points.size) {
            val from = at[(last as? RouteResult.Isolated ?: return last).index]
            val tries = MOVES_M.flatMap { meters -> MOVES_DEG.map { Bearing.move(from, meters, it) } }
            // Rute memutar memakai titik yang sama untuk awal dan akhir
            val (moved, result) = tries.firstNotNullOfOrNull { to ->
                val moved = at.map { if (it == from) to else it }
                route(moved).takeIf { it is RouteResult.Found || it is RouteResult.Isolated && moved[it.index] != to }?.let { moved to it }
            } ?: return last
            at = moved
            last = result
        }
        return last
    }

    /** Berangkat lewat [points], lalu pulang ke titik pertama lewat jalan lain kalau ada. */
    suspend fun returnTrip(points: List<GeoPoint>, quiet: Boolean, onProgress: (Double) -> Unit): RouteResult {
        // Pulangnya dihitung dua kali: jalan terpendek dulu, lalu jalan lainnya
        val outShare = points.zipWithNext(RouteMath::distanceKm).sum().let { it / (it + 2 * RouteMath.distanceKm(points.last(), points.first()) + 0.1) }
        val onBack = { share: Double -> onProgress(outShare + (1 - outShare) * share) }
        val out = route(points, quiet) { onProgress(outShare * it) }
        if (out !is RouteResult.Found) return out
        val home = listOf(out.path.points.last(), out.path.points.first())
        val back = mutex.withLock {
            calculate(home, quiet, null, stairs = false, onBack, other = true).takeIf { it is RouteResult.Found }
                ?: calculate(home, quiet, null, stairs = true, onBack, other = true)
        }
        return if (back is RouteResult.Found) RouteResult.Found(out.path + back.path)
        else when (val same = route(home, quiet, onProgress = onBack)) {
            is RouteResult.Found -> RouteResult.Found(out.path + same.path)
            else -> same
        }
    }

    /** Rute memutar sepanjang kira-kira [km]. Arah bebas diacak, supaya tiap dibuat hasilnya berbeda. */
    suspend fun loop(start: GeoPoint, km: Double, direction: LoopDirection, quiet: Boolean, onProgress: (Double) -> Unit): RouteResult {
        var needed: Set<String> = emptySet()
        var far = false
        var isolated = false
        var tries = 0
        val bearings = LoopSearch.bearings(direction, Random.nextDouble(360.0))
        val path = LoopSearch(start, km, bearings).run { stops ->
            val missing = roads.missing(stops)
            if (missing.isNotEmpty()) {
                if (needed.isEmpty()) needed = missing
                return@run null
            }
            val before = tries++
            val result = connect(stops, quiet, null) { onProgress((before + it) / LoopSearch.MAX_TRIES) }
            if (result is RouteResult.FarFromRoad) far = true
            if (result is RouteResult.Isolated && stops[result.index] == start) isolated = true
            (result as? RouteResult.Found)?.path
        }
        return when {
            path != null -> RouteResult.Found(path)
            needed.isNotEmpty() -> RouteResult.NeedsData(needed)
            isolated -> RouteResult.Isolated(0)
            far -> RouteResult.FarFromRoad
            else -> RouteResult.NoRoad
        }
    }

    /** [other] mencari jalan terbaik di luar rute terpendeknya. */
    private suspend fun calculate(
        points: List<GeoPoint>, quiet: Boolean, heading: Double?, stairs: Boolean, onProgress: (Double) -> Unit, other: Boolean = false,
    ): RouteResult = coroutineScope {
        copyProfiles()
        val rc = RoutingContext().apply {
            localFunction = File(profiles, if (quiet) "fastbike-lowtraffic.brf" else "fastbike.brf").path
            // Tanpa mode ini BRouter tidak menuliskan petunjuk belok
            turnInstructionMode = 2
            keyValues = hashMapOf("allow_steps" to if (stairs) "1" else "0")
            if (heading != null) {
                startDirection = heading.roundToInt()
                forceUseStartDirection = true
            }
            if (other) setAlternativeIdx(1)
        }
        val stops = RoutingParamCollector().getWayPointList(points.joinToString("|", transform = ::text))
        val engine = withContext(Dispatchers.Default) { RoutingEngine(null, null, roads.dir, stops, rc, 0).apply { quite = true } }
        val started = SystemClock.elapsedRealtime()
        val running = async(Dispatchers.Default) { engine.doRun(MAX_MS) }
        val watching = launch(Dispatchers.Default) { watch(engine, RouteProgress(points, if (other) 2 else 1), points.lastIndex, onProgress) }
        try {
            running.await()
        } catch (e: CancellationException) {
            engine.terminate()
            throw e
        } finally {
            watching.cancel()
        }
        val took = SystemClock.elapsedRealtime() - started
        val error = engine.errorMessage
        if (error != null) Log.w("RoadRouter", error)
        when {
            error == null -> try {
                RouteResult.Found(RouterJson.read(FormatJson(rc).format(engine.foundTrack)))
            } catch (_: JSONException) {
                RouteResult.NoRoad
            }
            "not mapped" in error -> RouteResult.FarFromRoad
            // Area terisolasi cepat habis dijelajahi. Kalau lama, sebabnya lain dan menggeser titik percuma.
            took > ISOLATED_MS -> RouteResult.NoRoad
            // Ruas nomor n berakhir di titik n + 1
            "target island" in error -> RouteResult.Isolated((error.substringAfterLast(' ').toIntOrNull() ?: 0) + 1)
            "no track found" in error -> RouteResult.Isolated(0)
            else -> RouteResult.NoRoad
        }
    }

    private suspend fun watch(engine: RoutingEngine, progress: RouteProgress, legs: Int, onProgress: (Double) -> Unit) {
        while (true) {
            delay(WATCH_MS)
            val share = try {
                val front = engine.getOpenSet().asList().chunked(2) { (lon, lat) -> GeoPoint(lat / 1e6 - 90, lon / 1e6 - 180) }
                val phase = when {
                    engine.airDistanceCostFactor != 0.0 -> RouteProgress.Phase.ROUGH
                    engine.lastAirDistanceCostFactor != 0.0 -> RouteProgress.Phase.EXACT
                    else -> RouteProgress.Phase.WRITING
                }
                // BRouter menamai titiknya from, via1, via2, sampai to
                val found = engine.getFoundRawTrack()?.endPoint?.name?.let { it.removePrefix("via").toIntOrNull() ?: legs } ?: 0
                progress.update(phase, found, front, engine.getLinksProcessed())
            } catch (_: RuntimeException) {
                // BRouter bisa sedang berganti tahap saat dibaca, dan rutenya tidak boleh gagal hanya karena angka kemajuan
                continue
            }
            onProgress(share)
        }
    }

    /** BRouter membaca aturannya dari file biasa. Ditulis ulang tiap app hidup supaya ikut versi app. */
    private var copied = false
    private suspend fun copyProfiles() = withContext(Dispatchers.IO) {
        if (copied) return@withContext
        profiles.mkdirs()
        context.assets.list(ASSETS).orEmpty().forEach { name ->
            context.assets.open("$ASSETS/$name").use { input -> File(profiles, name).outputStream().use(input::copyTo) }
        }
        copied = true
    }

    private fun text(p: GeoPoint) = String.format(Locale.ROOT, "%.6f,%.6f", p.lon, p.lat)

    private companion object {
        const val ASSETS = "brouter"
        const val ISOLATED_MS = 15_000L
        const val WATCH_MS = 250L
        val MOVES_M = listOf(100.0, 200.0)
        val MOVES_DEG = listOf(0.0, 90.0, 180.0, 270.0)
        /** Rute ratusan km di HP lama bisa beberapa menit. User bisa membatalkannya kapan saja. */
        const val MAX_MS = 600_000L
    }
}
