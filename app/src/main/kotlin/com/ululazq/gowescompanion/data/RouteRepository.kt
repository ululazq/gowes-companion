package com.ululazq.gowescompanion.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.ululazq.gowescompanion.domain.Elevation
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.Gpx
import com.ululazq.gowescompanion.domain.GuideBuilder
import com.ululazq.gowescompanion.domain.GuideLine
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.domain.RoutedPath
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
        dao.insert(routeOf(gpx.name ?: fileName(uri) ?: "Rute tanpa nama", gpx.points, GuideBuilder.fromTrack(gpx.points)))
    }

    /** Menyimpan rute hasil hitungan app sendiri. [destination] null untuk rute memutar atau yang lewat beberapa titik. */
    suspend fun save(name: String, path: RoutedPath, destination: GeoPoint?, quiet: Boolean): Long = withContext(Dispatchers.Default) {
        val route = routeOf(name, path.points, GuideBuilder.fromRouter(path.points, path.turns))
        dao.insert(route.copy(destLat = destination?.lat, destLon = destination?.lon, quiet = quiet, rejoin = destination == null))
    }

    private fun routeOf(name: String, points: List<GeoPoint>, guide: GuideLine): SavedRoute {
        val stats = RouteMath.stats(points)
        return SavedRoute(
            name = name,
            importedAt = System.currentTimeMillis(),
            distanceKm = stats.distanceKm,
            gainM = stats.gainM,
            highestM = stats.highestM,
            points = RouteMath.encode(RouteMath.thin(points)),
            profile = RouteMath.climbs(points).joinToString(","),
            heights = Elevation.encode(Elevation.sample(points)),
            line = RouteMath.encode(guide.points),
            turns = GuideLine.encodeTurns(guide.turns),
        )
    }

    private fun fileName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } else null
        }
}
