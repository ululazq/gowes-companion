package com.ululazq.gowescompanion.data

import android.content.Context
import android.net.Uri
import com.ululazq.gowescompanion.domain.Gpx
import com.ululazq.gowescompanion.domain.ImportPlan
import com.ululazq.gowescompanion.domain.LoggedRide
import com.ululazq.gowescompanion.domain.RideCsv
import com.ululazq.gowescompanion.domain.RideFile
import com.ululazq.gowescompanion.domain.RideTrace
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.time.ZoneId
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Hasil baca file yang belum disimpan. User melihat ringkasannya dulu. */
data class ImportPreview(val file: RideFile, val new: List<Ride>, val changed: List<Ride>, val alreadyLogged: Int)

class RideFiles(private val context: Context, private val rides: RideDao, private val tracks: TrackDao) {

    suspend fun export(uri: Uri): Int = withContext(Dispatchers.IO) {
        val logs = rides.getFinished().mapNotNull { ride -> ride.endedAt?.let(ride::toLog) }
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException(uri.toString())
        output.use { it.write(RideCsv.write(logs, ZoneId.systemDefault()).toByteArray()) }
        logs.size
    }

    suspend fun exportGpx(uri: Uri, rideId: Long, name: String) = withContext(Dispatchers.IO) {
        val points = RideTrace.decode(tracks.trace(rideId)?.points.orEmpty())
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException(uri.toString())
        output.use { it.write(Gpx.write(name, points).toByteArray()) }
    }

    /** Null berarti isinya bukan log ride yang dikenal. */
    suspend fun read(uri: Uri): ImportPreview? = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        val file = input.use { readCsvText(it.buffered()) }?.let(RideCsv::read) ?: return@withContext null
        val saved = rides.getFinished()
        val plan = ImportPlan.create(saved.map { LoggedRide(it.id, it.startedAt, it.endedAt ?: it.startedAt) }, file.rides)
        ImportPreview(
            file = file,
            new = plan.new.map { Ride.from(it) },
            changed = saved.mapNotNull { ride -> plan.matches[ride.id]?.let(ride::filledWith)?.takeIf { it != ride } },
            alreadyLogged = plan.matches.size,
        )
    }

    suspend fun save(preview: ImportPreview) = rides.applyImport(preview.new, preview.changed)

    /** Arsip Strava berupa zip yang berisi activities.csv di antara ribuan file lain. */
    private fun readCsvText(input: BufferedInputStream): String? {
        input.mark(2)
        val isZip = input.read() == 'P'.code && input.read() == 'K'.code
        input.reset()
        if (!isZip) return input.readTextWithLimit()
        val zip = ZipInputStream(input)
        while (true) {
            val entry = zip.nextEntry ?: return null
            if (entry.name.substringAfterLast('/') == "activities.csv") return zip.readTextWithLimit()
        }
    }
}

private const val MAX_BYTES = 40 * 1024 * 1024

/** Mencegah app kehabisan memori kalau user salah memilih file, misalnya video. */
internal fun InputStream.readTextWithLimit(): String {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return bytes.toString(Charsets.UTF_8.name())
        bytes.write(buffer, 0, count)
        if (bytes.size() > MAX_BYTES) throw IOException("File lebih besar dari batas")
    }
}
