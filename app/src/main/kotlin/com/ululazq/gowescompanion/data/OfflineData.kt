package com.ululazq.gowescompanion.data

import android.content.Context
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.GuideRoute
import com.ululazq.gowescompanion.domain.OfflineRegion
import com.ululazq.gowescompanion.domain.OfflineStyle
import com.ululazq.gowescompanion.domain.RoadTiles
import com.ululazq.gowescompanion.domain.RouteSpot
import com.ululazq.gowescompanion.domain.RouteSpots
import com.ululazq.gowescompanion.domain.SpotKind
import com.ululazq.gowescompanion.domain.Town
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RoadTile(val name: String, val bytes: Long, val savedAt: Long)
data class SavedMap(val region: OfflineRegion, val file: File, val bytes: Long, val savedAt: Long)
data class SavedSpots(val bytes: Long, val savedAt: Long)

/** [seaOnly] kotak yang isinya laut saja, dan [partial] peta yang baru terunduh sebagian. [spots] tempat singgah se-Indonesia. */
data class OfflineFiles(
    val roads: List<RoadTile>,
    val maps: List<SavedMap>,
    val seaOnly: Set<String>,
    val partial: Map<OfflineRegion, Long>,
    val spots: SavedSpots? = null,
) {
    fun map(region: OfflineRegion) = maps.firstOrNull { it.region == region }

    fun missingRoads(region: OfflineRegion): Set<String> = region.roads - seaOnly - roads.mapTo(mutableSetOf()) { it.name }

    fun complete(region: OfflineRegion) = map(region) != null && missingRoads(region).isEmpty()

    /** Perkiraan dalam MB. Data jalan di perbatasan dipakai dua daerah, jadi hanya dihitung sekali. */
    fun leftMb(regions: Collection<OfflineRegion>): Double =
        regions.filter { map(it) == null }.sumOf { (it.mapMb - (partial[it] ?: 0L) / 1e6).coerceAtLeast(0.0) } +
            regions.flatMapTo(mutableSetOf()) { missingRoads(it) }.sumOf { OfflineRegion.roadMb(it) }
}

/** Gaya peta yang membaca file di HP. Berlaku untuk [regions] saja. */
data class OfflineMap(val style: String, val regions: Set<OfflineRegion>) {
    fun covers(lat: Double, lon: Double): Boolean = OfflineRegion.of(lat, lon) in regions
}

sealed interface Download {
    data object Idle : Download
    data class Running(val doneBytes: Long, val totalBytes: Long) : Download
    data class Failed(val reason: Reason) : Download
    enum class Reason { OFFLINE, NO_SPACE }
}

/** Peta dan data jalan yang disimpan di HP. Hanya diunduh kalau user menekan tombolnya. */
class OfflineData(private val context: Context, private val scope: CoroutineScope) {
    private val base = File(context.filesDir, "brouter")
    val dir = File(base, "segments")
    private val mapDir = File(context.filesDir, "peta")

    private val _files = MutableStateFlow<OfflineFiles?>(null)
    val files = _files.asStateFlow()

    /** Kosong kalau belum ada peta yang disimpan. */
    val map = files.filterNotNull().map { state ->
        val template = context.assets.open("peta/gaya.json").bufferedReader().use { it.readText() }
        OfflineMap(
            OfflineStyle.build(template, state.maps.associate { it.region.id to it.file.path }),
            state.maps.mapTo(mutableSetOf()) { it.region },
        )
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private val _download = MutableStateFlow<Download>(Download.Idle)
    val download = _download.asStateFlow()
    private var job: Job? = null

    private class Item(val url: String, val part: File, val target: () -> File, val seaMark: File? = null)

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val roads = dir.listFiles().orEmpty()
        val maps = mapDir.listFiles().orEmpty()
        _files.value = OfflineFiles(
            roads = roads.filter { it.name.endsWith(ROAD) }
                .map { RoadTile(it.name.removeSuffix(ROAD), it.length(), it.lastModified()) }
                .sortedBy { it.name },
            maps = OfflineRegion.entries.mapNotNull { region ->
                val file = maps.filter { it.isMapOf(region) }.maxByOrNull { it.name } ?: return@mapNotNull null
                SavedMap(region, file, file.length(), file.lastModified())
            },
            seaOnly = roads.filter { it.name.endsWith(SEA) }.mapTo(mutableSetOf()) { it.name.removeSuffix(SEA) },
            partial = OfflineRegion.entries.associateWith { partOf(it).length() }.filterValues { it > 0 },
            spots = spotFile.takeIf { it.exists() }?.let { SavedSpots(it.length(), it.lastModified()) },
        )
    }

    /** Kotak data jalan yang dilewati [points] berurutan dan belum ada di HP. */
    suspend fun missing(points: List<GeoPoint>): Set<String> = withContext(Dispatchers.IO) {
        points.zipWithNext(RoadTiles::between).flatten().filterTo(linkedSetOf()) { !roadFile(it).exists() && !seaMark(it).exists() }
    }

    /** Ukuran unduhan dalam byte. */
    suspend fun sizeOf(roads: Set<String>): Long = sizeOf(roads.map(::roadItem))

    /** Kotak yang isinya laut saja tidak ada di server, dan itu ditandai supaya tidak ditanyakan lagi. */
    private suspend fun sizeOf(items: List<Item>): Long = withContext(Dispatchers.IO) {
        items.sumOf { item ->
            ensureActive()
            val connection = Http.open(item.url, compressed = false)
            try {
                connection.requestMethod = "HEAD"
                val code = connection.responseCode
                when {
                    code == HttpURLConnection.HTTP_OK -> connection.contentLengthLong.coerceAtLeast(0)
                    code == HttpURLConnection.HTTP_NOT_FOUND && item.seaMark != null -> {
                        item.seaMark.parentFile?.mkdirs()
                        item.seaMark.createNewFile()
                        0L
                    }
                    else -> throw IOException("HTTP $code")
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    fun downloadRoads(names: Set<String>) = start(names.map(::roadItem))

    /** Yang sudah ada dilewati, kecuali kalau [again]. */
    fun download(regions: Collection<OfflineRegion>, again: Boolean = false) {
        val state = _files.value ?: return
        val maps = regions.filter { again || state.map(it) == null }
        val roads = regions.flatMapTo(linkedSetOf()) { if (again) it.roads - state.seaOnly else state.missingRoads(it) }
        start(maps.map(::mapItem) + roads.map(::roadItem) + if (state.spots == null) listOf(spotItem()) else emptyList())
    }

    fun downloadSpots() = start(listOf(spotItem()))

    suspend fun deleteSpots() {
        withContext(Dispatchers.IO) { spotFile.delete() }
        refresh()
    }

    /** Null kalau datanya belum diunduh. */
    suspend fun spotsAlong(route: GuideRoute, reach: (SpotKind) -> Double = RouteSpots::roadside): List<RouteSpot>? =
        readSpots { RouteSpots.read(it, route.points, reach) }?.let { RouteSpots.along(route, it, reach) }

    suspend fun townsNear(route: GuideRoute): List<Town> = readSpots { RouteSpots.towns(it, route.points) }.orEmpty()

    private suspend fun <T> readSpots(read: (BufferedReader) -> T): T? = withContext(Dispatchers.IO) {
        if (!spotFile.exists()) return@withContext null
        try {
            GZIPInputStream(spotFile.inputStream()).bufferedReader().use(read)
        } catch (_: IOException) {
            null
        }
    }

    /** Yang terputus dilanjutkan dari byte terakhir. */
    private fun start(items: List<Item>) {
        if (job?.isActive == true || items.isEmpty()) return
        val previous = job
        _download.value = Download.Running(0, 0)
        job = scope.launch {
            // Yang baru dibatalkan bisa masih menulis ke file yang sama
            previous?.join()
            val result = try {
                fetchAll(items)
            } catch (_: IOException) {
                Download.Failed(Download.Reason.OFFLINE)
            }
            refresh()
            _download.value = result
        }
        DownloadService.start(context)
    }

    fun cancel() {
        val running = job ?: return
        running.cancel()
        _download.value = Download.Idle
        scope.launch {
            running.join()
            refresh()
        }
    }

    suspend fun deleteRoad(name: String) {
        withContext(Dispatchers.IO) { roadFile(name).delete() }
        refresh()
    }

    /** Data jalan yang juga dipakai daerah lain tidak ikut dihapus. */
    suspend fun delete(region: OfflineRegion) {
        val shared = _files.value?.maps.orEmpty().filter { it.region != region }.flatMapTo(mutableSetOf()) { it.region.roads }
        withContext(Dispatchers.IO) {
            mapDir.listFiles().orEmpty().filter { it.isMapOf(region) }.forEach { it.delete() }
            partOf(region).delete()
            tagOf(partOf(region)).delete()
            (region.roads - shared).forEach { roadFile(it).delete() }
        }
        refresh()
    }

    private suspend fun fetchAll(items: List<Item>): Download = withContext(Dispatchers.IO) {
        val total = sizeOf(items)
        val wanted = items.filter { it.seaMark?.exists() != true }
        wanted.forEach { it.part.parentFile?.mkdirs() }
        val started = wanted.sumOf { it.part.length() }
        if (context.filesDir.usableSpace < total - started + SPARE_BYTES) return@withContext Download.Failed(Download.Reason.NO_SPACE)
        var before = 0L
        wanted.forEach { item ->
            before += fetchPatiently(item) { done ->
                _download.update { if (it is Download.Running) Download.Running(before + done, total) else it }
            }
        }
        Download.Idle
    }

    /** Sinyal yang putus sebentar tidak boleh menghentikan unduhan besar. */
    private suspend fun fetchPatiently(item: Item, onProgress: (Long) -> Unit): Long {
        var failures = 0
        while (true) {
            val before = item.part.length()
            try {
                return fetch(item, onProgress)
            } catch (e: IOException) {
                failures = if (item.part.length() > before) 0 else failures + 1
                if (failures >= RETRY_MS.size) throw e
                delay(RETRY_MS[failures])
            }
        }
    }

    private suspend fun fetch(item: Item, onProgress: (Long) -> Unit): Long {
        val part = item.part
        val tag = tagOf(part)
        val connection = Http.open(item.url, compressed = false)
        try {
            val from = part.length()
            val known = if (tag.exists()) tag.readText() else ""
            // Filenya bisa diperbarui di server, jadi sisa unduhan hanya disambung kalau masih file yang sama
            if (from > 0 && known.isNotEmpty()) {
                connection.setRequestProperty("Range", "bytes=$from-")
                connection.setRequestProperty("If-Range", known)
            }
            val code = connection.responseCode
            if (code == HTTP_RANGE_INVALID) {
                part.delete()
                throw IOException("sisa unduhan tidak cocok")
            }
            val resumed = code == HttpURLConnection.HTTP_PARTIAL
            if (!resumed && code != HttpURLConnection.HTTP_OK) throw IOException("HTTP $code")
            tag.writeText(connection.getHeaderField("ETag").orEmpty())
            var done = if (resumed) from else 0L
            val expected = done + connection.contentLengthLong
            FileOutputStream(part, resumed).use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        onProgress(done)
                    }
                }
                output.fd.sync()
            }
            if (done != expected) throw IOException("unduhan terputus")
            val target = item.target()
            if (!part.renameTo(target)) throw IOException("file tidak bisa disimpan")
            tag.delete()
            OfflineRegion.entries.firstOrNull { target.isMapOf(it) }?.let { region ->
                mapDir.listFiles().orEmpty().filter { it.isMapOf(region) && it != target }.forEach { it.delete() }
            }
            return done
        } finally {
            connection.disconnect()
        }
    }

    private fun roadItem(name: String) =
        Item("https://brouter.de/brouter/segments4/$name$ROAD", File(dir, "$name.part"), { roadFile(name) }, seaMark(name))

    /** MapLibre mengingat isi file dari namanya, jadi peta yang diperbarui harus bernama lain. */
    private fun mapItem(region: OfflineRegion) =
        Item("$MAPS_URL/${region.id}$MAP", partOf(region), { File(mapDir, "${region.id}.${System.currentTimeMillis()}$MAP") })

    private val spotFile = File(mapDir, SPOTS)
    private fun spotItem() = Item("$MAPS_URL/$SPOTS", File(mapDir, "singgah.part"), { spotFile })

    private fun File.isMapOf(region: OfflineRegion) = name.startsWith("${region.id}.") && name.endsWith(MAP)
    private fun partOf(region: OfflineRegion) = File(mapDir, "${region.id}.part")
    private fun tagOf(part: File) = File(part.path.removeSuffix(".part") + ".tag")
    private fun roadFile(name: String) = File(dir, name + ROAD)
    private fun seaMark(name: String) = File(dir, name + SEA)

    private companion object {
        const val MAPS_URL = "https://github.com/ululazq/gowes-companion/releases/download/peta"
        const val ROAD = ".rd5"
        const val SEA = ".kosong"
        const val MAP = ".pmtiles"
        const val SPOTS = "singgah.csv.gz"
        const val SPARE_BYTES = 50_000_000L
        const val HTTP_RANGE_INVALID = 416
        val RETRY_MS = longArrayOf(0, 2_000, 5_000)
    }
}
