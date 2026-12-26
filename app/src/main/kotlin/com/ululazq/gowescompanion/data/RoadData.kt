package com.ululazq.gowescompanion.data

import android.content.Context
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.RoadTiles
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RoadTile(val name: String, val bytes: Long, val savedAt: Long)

sealed interface RoadDownload {
    data object Idle : RoadDownload
    data class Running(val doneBytes: Long, val totalBytes: Long) : RoadDownload
    data class Failed(val reason: Reason) : RoadDownload
    enum class Reason { OFFLINE, NO_SPACE }
}

/** Data jalan OpenStreetMap untuk BRouter, disimpan di HP. Hanya diunduh kalau user menekan tombolnya. */
class RoadData(context: Context, private val scope: CoroutineScope) {
    private val base = File(context.filesDir, "brouter")
    val dir = File(base, "segments")

    private val _tiles = MutableStateFlow<List<RoadTile>?>(null)
    val tiles = _tiles.asStateFlow()

    private val _download = MutableStateFlow<RoadDownload>(RoadDownload.Idle)
    val download = _download.asStateFlow()
    private var job: Job? = null

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _tiles.value = dir.listFiles().orEmpty()
            .filter { it.name.endsWith(SUFFIX) }
            .map { RoadTile(it.name.removeSuffix(SUFFIX), it.length(), it.lastModified()) }
            .sortedBy { it.name }
    }

    suspend fun missing(from: GeoPoint, to: GeoPoint): Set<String> = withContext(Dispatchers.IO) {
        RoadTiles.between(from, to).filterTo(linkedSetOf()) { !fileOf(it).exists() && !emptyMark(it).exists() }
    }

    /** Ukuran unduhan dalam byte. Kotak yang isinya laut saja tidak ada di server, dan itu ditandai supaya tidak ditanyakan lagi. */
    suspend fun sizeOf(names: Set<String>): Long = withContext(Dispatchers.IO) {
        names.sumOf { name ->
            val connection = Http.open(urlOf(name), compressed = false)
            try {
                connection.requestMethod = "HEAD"
                when (connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> connection.contentLengthLong.coerceAtLeast(0)
                    HttpURLConnection.HTTP_NOT_FOUND -> {
                        dir.mkdirs()
                        emptyMark(name).createNewFile()
                        0L
                    }
                    else -> throw IOException("HTTP ${connection.responseCode}")
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    /** Tetap jalan walau layarnya ditutup. Yang terputus dilanjutkan dari byte terakhir. */
    fun download(names: Set<String>) {
        if (job?.isActive == true) return
        val previous = job
        _download.value = RoadDownload.Running(0, 0)
        job = scope.launch {
            // Yang baru dibatalkan bisa masih menulis ke file yang sama
            previous?.join()
            _download.value = try {
                fetchAll(names)
            } catch (_: IOException) {
                RoadDownload.Failed(RoadDownload.Reason.OFFLINE)
            }
            refresh()
        }
    }

    fun cancel() {
        job?.cancel()
        _download.value = RoadDownload.Idle
    }

    suspend fun delete(name: String) {
        withContext(Dispatchers.IO) { fileOf(name).delete() }
        refresh()
    }

    private suspend fun fetchAll(names: Set<String>): RoadDownload = withContext(Dispatchers.IO) {
        val total = sizeOf(names)
        dir.mkdirs()
        val started = names.sumOf { partOf(it).length() }
        if (dir.usableSpace < total - started + SPARE_BYTES) return@withContext RoadDownload.Failed(RoadDownload.Reason.NO_SPACE)
        var before = 0L
        names.filter { !emptyMark(it).exists() }.forEach { name ->
            fetch(name) { done ->
                _download.update { if (it is RoadDownload.Running) RoadDownload.Running(before + done, total) else it }
            }
            before += fileOf(name).length()
        }
        RoadDownload.Idle
    }

    private suspend fun fetch(name: String, onProgress: (Long) -> Unit) {
        val part = partOf(name)
        val tag = File(dir, "$name.tag")
        val connection = Http.open(urlOf(name), compressed = false)
        try {
            val from = part.length()
            val known = if (tag.exists()) tag.readText() else ""
            // Datanya diperbarui tiap hari, jadi sisa unduhan hanya disambung kalau filenya masih sama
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
            if (!part.renameTo(fileOf(name))) throw IOException("file tidak bisa disimpan")
            tag.delete()
        } finally {
            connection.disconnect()
        }
    }

    private fun fileOf(name: String) = File(dir, name + SUFFIX)
    private fun partOf(name: String) = File(dir, "$name.part")
    private fun emptyMark(name: String) = File(dir, "$name.kosong")
    private fun urlOf(name: String) = "https://brouter.de/brouter/segments4/$name$SUFFIX"

    private companion object {
        const val SUFFIX = ".rd5"
        const val SPARE_BYTES = 50_000_000L
        const val HTTP_RANGE_INVALID = 416
    }
}
