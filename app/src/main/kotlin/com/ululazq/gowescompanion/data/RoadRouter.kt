package com.ululazq.gowescompanion.data

import android.content.Context
import android.util.Log
import btools.router.FormatJson
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.LoopDirection
import com.ululazq.gowescompanion.domain.LoopSearch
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

sealed interface RouteResult {
    data class Found(val path: RoutedPath) : RouteResult
    data class NeedsData(val tiles: Set<String>) : RouteResult

    /** Salah satu titiknya tidak dekat jalan mana pun yang boleh dilewati sepeda. */
    data object FarFromRoad : RouteResult
    data object NoRoad : RouteResult
}

/** Menghitung rute sepeda di HP dengan BRouter. Tidak memakai internet. */
class RoadRouter(private val context: Context, private val roads: OfflineData) {
    private val mutex = Mutex()
    private val profiles = File(roads.dir.parentFile, "profiles")

    /** Rute lewat semua [points] berurutan. [heading] mencegah rute pengganti yang langsung menyuruh putar balik. */
    suspend fun route(points: List<GeoPoint>, quiet: Boolean, heading: Double? = null): RouteResult {
        val missing = roads.missing(points)
        if (missing.isNotEmpty()) return RouteResult.NeedsData(missing)
        return mutex.withLock {
            // Taman atau stasiun bisa hanya tersambung lewat tangga, jadi tangga boleh kalau tidak ada jalan lain
            calculate(points, quiet, heading, stairs = false).takeIf { it is RouteResult.Found }
                ?: calculate(points, quiet, heading, stairs = true)
        }
    }

    /** Berangkat lewat [points], lalu pulang ke titik pertama lewat jalan lain kalau ada. */
    suspend fun returnTrip(points: List<GeoPoint>, quiet: Boolean): RouteResult {
        val out = route(points, quiet)
        if (out !is RouteResult.Found) return out
        val home = listOf(points.last(), points.first())
        val back = mutex.withLock { calculate(home, quiet, null, stairs = false, other = true) }
        return if (back is RouteResult.Found) RouteResult.Found(out.path + back.path)
        else when (val same = route(home, quiet)) {
            is RouteResult.Found -> RouteResult.Found(out.path + same.path)
            else -> same
        }
    }

    /** Rute memutar sepanjang kira-kira [km]. Arah bebas diacak, supaya tiap dibuat hasilnya berbeda. */
    suspend fun loop(start: GeoPoint, km: Double, direction: LoopDirection, quiet: Boolean): RouteResult {
        var needed: Set<String> = emptySet()
        var far = false
        val bearings = LoopSearch.bearings(direction, Random.nextDouble(360.0))
        val path = LoopSearch(start, km, bearings).run { stops ->
            val missing = roads.missing(stops)
            if (missing.isNotEmpty()) {
                if (needed.isEmpty()) needed = missing
                return@run null
            }
            val result = mutex.withLock { calculate(stops, quiet, null, stairs = false) }
            if (result is RouteResult.FarFromRoad) far = true
            (result as? RouteResult.Found)?.path
        }
        return when {
            path != null -> RouteResult.Found(path)
            needed.isNotEmpty() -> RouteResult.NeedsData(needed)
            far -> RouteResult.FarFromRoad
            else -> RouteResult.NoRoad
        }
    }

    /** [other] mencari jalan terbaik di luar rute terpendeknya. */
    private suspend fun calculate(
        points: List<GeoPoint>, quiet: Boolean, heading: Double?, stairs: Boolean, other: Boolean = false,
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
        val running = async(Dispatchers.Default) { engine.doRun(MAX_MS) }
        try {
            running.await()
        } catch (e: CancellationException) {
            engine.terminate()
            throw e
        }
        val error = engine.errorMessage
        if (error != null) Log.w("RoadRouter", error)
        when {
            error == null -> try {
                RouteResult.Found(RouterJson.read(FormatJson(rc).format(engine.foundTrack)))
            } catch (_: JSONException) {
                RouteResult.NoRoad
            }
            "not mapped" in error || "island" in error -> RouteResult.FarFromRoad
            else -> RouteResult.NoRoad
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
        /** Rute ratusan km di HP lama bisa beberapa menit. User bisa membatalkannya kapan saja. */
        const val MAX_MS = 600_000L
    }
}
