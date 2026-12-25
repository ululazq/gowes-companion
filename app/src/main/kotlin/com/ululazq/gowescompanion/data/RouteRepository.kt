package com.ululazq.gowescompanion.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ululazq.gowescompanion.domain.Gpx
import com.ululazq.gowescompanion.domain.RouteMath
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class RouteRepository(private val context: Context, private val dao: RouteDao) {
    val routes: Flow<List<SavedRoute>> = dao.observeAll()

    fun observe(id: Long): Flow<SavedRoute?> = dao.observe(id)
    suspend fun delete(id: Long) = dao.delete(id)

    /** Mengembalikan id rute baru, atau null kalau file itu bukan GPX yang berisi jalur. */
    suspend fun import(uri: Uri): Long? = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        val gpx = input.use { Gpx.read(it.buffered()) } ?: return@withContext null
        val stats = RouteMath.stats(gpx.points)
        dao.insert(
            SavedRoute(
                name = gpx.name ?: fileName(uri) ?: "Rute tanpa nama",
                importedAt = System.currentTimeMillis(),
                distanceKm = stats.distanceKm,
                gainM = stats.gainM,
                highestM = stats.highestM,
                points = RouteMath.encode(RouteMath.thin(gpx.points)),
                profile = RouteMath.climbs(gpx.points).joinToString(","),
            ),
        )
    }

    private fun fileName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } else null
        }
}
