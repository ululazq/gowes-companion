package com.ululazq.gowescompanion.data

import com.ululazq.gowescompanion.domain.FoundSpot
import com.ululazq.gowescompanion.domain.MapsLink
import com.ululazq.gowescompanion.domain.MapsTrip
import com.ululazq.gowescompanion.domain.Place
import com.ululazq.gowescompanion.domain.SpotJson
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Http {
    /** Nama app saja. Bawaan Android ikut mengirim merek dan versi HP. */
    const val USER_AGENT = "GowesCompanion"
    private const val TIMEOUT_MS = 10_000

    fun open(url: String, compressed: Boolean = true): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = TIMEOUT_MS
        readTimeout = TIMEOUT_MS
        setRequestProperty("User-Agent", USER_AGENT)
        // Dengan kompresi, ukuran filenya tidak ikut dikirim dan unduhan tidak bisa disambung
        if (!compressed) setRequestProperty("Accept-Encoding", "identity")
    }

    suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val connection = open(url)
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

/** Membuka link pendek Google Maps sampai ketemu alamat lengkapnya. Halaman petanya sendiri tidak pernah diunduh. */
class MapsLinks {
    /** Null kalau link itu tidak menuju Google Maps, misalnya sudah kedaluwarsa. */
    suspend fun open(link: String): MapsTrip? = withContext(Dispatchers.IO) {
        var next = link
        repeat(MAX_HOPS) {
            if (!MapsLink.isShort(next)) return@withContext MapsLink.read(next)
            val connection = Http.open("https://" + next.substringAfter("://"))
            next = try {
                connection.instanceFollowRedirects = false
                if (connection.responseCode !in 300..399) return@withContext null
                connection.getHeaderField("Location") ?: return@withContext null
            } finally {
                connection.disconnect()
            }
        }
        MapsLink.read(next)
    }

    private companion object {
        const val MAX_HOPS = 3
    }
}

/** Mencari nama tempat di Photon, layanan Komoot. Yang jadi patokan dekat adalah kota pilihan user, bukan posisi GPS. */
class SpotSearch {
    suspend fun find(name: String, near: Place): List<FoundSpot> {
        val query = URLEncoder.encode(name.trim(), "UTF-8")
        return SpotJson.read(Http.get("https://photon.komoot.io/api/?q=$query&limit=12&lat=${near.latitude}&lon=${near.longitude}"))
    }
}
