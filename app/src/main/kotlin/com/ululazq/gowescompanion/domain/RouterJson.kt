package com.ululazq.gowescompanion.domain

import org.json.JSONObject

data class RoutedPath(val points: List<GeoPoint>, val turns: List<TurnMark>)

/** Membaca hasil hitungan BRouter. Melempar JSONException kalau isinya tidak lengkap. */
object RouterJson {
    fun read(text: String): RoutedPath {
        val feature = JSONObject(text).getJSONArray("features").getJSONObject(0)
        val line = feature.getJSONObject("geometry").getJSONArray("coordinates")
        val points = List(line.length()) { i ->
            val p = line.getJSONArray(i)
            GeoPoint(p.getDouble(1), p.getDouble(0), if (p.length() > 2) p.getDouble(2) else null)
        }
        val hints = feature.getJSONObject("properties").optJSONArray("voicehints")
        val turns = (0 until (hints?.length() ?: 0)).mapNotNull { i ->
            val hint = hints!!.getJSONArray(i)
            // Nomor pintu keluar bernilai minus di negara yang berjalan di kiri
            TurnKind.of(hint.getInt(1))?.let { TurnMark(hint.getInt(0), it, kotlin.math.abs(hint.getInt(2))) }
        }
        return RoutedPath(points, turns)
    }
}

data class FoundSpot(val name: String, val detail: String, val point: GeoPoint)

/** Hasil cari nama tempat dari Photon. */
object SpotJson {
    fun read(text: String): List<FoundSpot> {
        val features = JSONObject(text).getJSONArray("features")
        return (0 until features.length()).mapNotNull { i ->
            val feature = features.getJSONObject(i)
            val p = feature.getJSONObject("properties")
            val at = feature.getJSONObject("geometry").getJSONArray("coordinates")
            val street = p.optString("street")
            val name = p.optString("name").ifEmpty { street }.ifEmpty { return@mapNotNull null }
            val area = listOf(street, p.optString("district"), p.optString("city"), p.optString("county"), p.optString("state"))
                .filter { it.isNotEmpty() && it != name }.distinct()
            FoundSpot(name, area.takeLast(3).joinToString(", "), GeoPoint(at.getDouble(1), at.getDouble(0)))
        }.distinctBy { it.name to it.detail }
    }
}

/** Data jalan dibagi per kotak 5 derajat, dan namanya diambil dari sudut kiri bawah. */
object RoadTiles {
    fun name(lat: Double, lon: Double): String {
        val south = Math.floorDiv(Math.floor(lat).toInt(), 5) * 5
        val west = Math.floorDiv(Math.floor(lon).toInt(), 5) * 5
        return (if (west < 0) "W${-west}" else "E$west") + "_" + if (south < 0) "S${-south}" else "N$south"
    }

    /** Jalan bisa memutar keluar dari kotak kedua ujungnya, jadi daerah di sekitarnya ikut. */
    fun between(a: GeoPoint, b: GeoPoint): Set<String> {
        val south = minOf(a.lat, b.lat) - MARGIN
        val north = maxOf(a.lat, b.lat) + MARGIN
        val west = minOf(a.lon, b.lon) - MARGIN
        val east = maxOf(a.lon, b.lon) + MARGIN
        val names = linkedSetOf(name(a.lat, a.lon), name(b.lat, b.lon))
        listOf(south, north).forEach { lat -> listOf(west, east).forEach { lon -> names += name(lat, lon) } }
        return names
    }

    private const val MARGIN = 0.05
}
