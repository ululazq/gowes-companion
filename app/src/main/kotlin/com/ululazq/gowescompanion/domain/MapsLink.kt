package com.ululazq.gowescompanion.domain

import java.net.URLDecoder

/** [point] null berarti linknya hanya menyebut nama tempat. */
data class MapsSpot(val name: String?, val point: GeoPoint?)

/** [start] null berarti berangkat dari posisi HP. */
data class MapsTrip(val start: MapsSpot?, val stops: List<MapsSpot>, val destination: MapsSpot)

/** Membaca link Google Maps. Isinya hanya titik berangkat, titik lewat, dan tujuan, tanpa garis rutenya. */
object MapsLink {
    private val anyLink = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    private val google = Regex("(www\\.|maps\\.)?google\\.(com|[a-z]{2}|com?\\.[a-z]{2})")
    private val coordinates = Regex("(-?\\d{1,2}(?:\\.\\d+)?),\\s*(-?\\d{1,3}(?:\\.\\d+)?)")
    private const val MAX_TEXT = 4_000

    /** Link Google Maps pertama di [text], misalnya dari teks yang dibagikan Google Maps. */
    fun find(text: String): String? =
        anyLink.findAll(text.take(MAX_TEXT)).map { it.value.trimEnd('.', ',', ')') }.firstOrNull { isShort(it) || isFull(it) }

    fun isShort(link: String): Boolean = when (host(link)) {
        "maps.app.goo.gl" -> true
        "goo.gl" -> path(link).startsWith("/maps/")
        else -> false
    }

    fun isFull(link: String): Boolean {
        val host = host(link)
        return google.matches(host) && (host.startsWith("maps.") || path(link).startsWith("/maps"))
    }

    /** Null kalau linknya tidak punya tujuan. */
    fun read(link: String): MapsTrip? {
        if (!isFull(link)) return null
        val query = query(link)
        val parts = path(link).split('/').drop(2)
        val data = MapsData.parse(parts.firstOrNull { it.startsWith("data=") }?.removePrefix("data=")?.let(::decode) ?: query["data"].orEmpty())
        return when (parts.firstOrNull()) {
            "dir" -> directions(parts.drop(1).takeWhile { !it.startsWith("@") && !it.startsWith("data=") }, data)
            "place" -> place(parts.getOrNull(1), parts, data)
            "search" -> parts.getOrNull(1)?.let { spot(decode(it)) }?.let { MapsTrip(null, emptyList(), it) }
            else -> null
        } ?: fromQuery(query)
    }

    private fun directions(names: List<String>, data: List<MapsData>): MapsTrip? {
        val written = names.dropLastWhile { it.isEmpty() }
        if (written.size < 2) return null
        val ways = data.filter { it.field == 4 }.flatMap { it.children }.firstOrNull { it.field == 4 }?.children
            ?.filter { it.field == 1 && it.type == 'm' }.orEmpty()
        // Kalau jumlahnya tidak cocok, tidak pasti koordinat mana milik nama yang mana
        val matched = ways.takeIf { it.size == written.size }
        val spots = written.mapIndexed { i, name ->
            val at = matched?.get(i)?.children?.firstOrNull { it.field == 2 && it.type == 'm' }?.point(lat = 2, lon = 1)
            val read = spot(decode(name))
            if (at == null) read else MapsSpot(read?.name, read?.point ?: at)
        }
        val dragged = written.indices.map { i ->
            matched?.get(i)?.children?.filter { it.field == 3 && it.type == 'm' }.orEmpty()
                .mapNotNull { via -> via.children.firstOrNull { it.field == 1 && it.type == 'm' }?.point(lat = 2, lon = 1) }
                .map { MapsSpot(null, it) }
        }
        val between = spots.indices.flatMap { i -> listOf(spots[i]).drop(if (i == 0) 1 else 0) + if (i < spots.lastIndex) dragged[i] else emptyList() }
        return MapsTrip(spots.first(), between.dropLast(1).filterNotNull(), spots.last() ?: return null)
    }

    private fun place(name: String?, parts: List<String>, data: List<MapsData>): MapsTrip? {
        val at = data.firstNotNullOfOrNull { it.find { node -> node.point(lat = 3, lon = 4) } }
            ?: parts.firstOrNull { it.startsWith("@") }?.let { coordinates.matchAt(it, 1) }?.let(::point)
        val read = name?.let { spot(decode(it)) }
        if (read == null && at == null) return null
        return MapsTrip(null, emptyList(), MapsSpot(read?.name, at ?: read?.point))
    }

    private fun fromQuery(query: Map<String, String>): MapsTrip? {
        val asked = query["destination"] ?: query["daddr"] ?: query["query"] ?: query["q"] ?: return null
        val ends = asked.split(" to:").mapNotNull(::spot)
        val stops = query["waypoints"].orEmpty().split('|').mapNotNull(::spot)
        return MapsTrip((query["origin"] ?: query["saddr"])?.let(::spot), stops + ends.dropLast(1), ends.lastOrNull() ?: return null)
    }

    private fun spot(text: String): MapsSpot? {
        val clean = text.removePrefix("loc:").trim()
        if (clean.isEmpty()) return null
        return coordinates.matchEntire(clean)?.let(::point)?.let { MapsSpot(null, it) } ?: MapsSpot(clean, null)
    }

    private fun point(match: MatchResult): GeoPoint? = pointOf(match.groupValues[1].toDouble(), match.groupValues[2].toDouble())

    internal fun pointOf(lat: Double?, lon: Double?): GeoPoint? =
        if (lat == null || lon == null || lat !in -85.0..85.0 || lon !in -180.0..180.0) null else GeoPoint(lat, lon)

    private fun host(link: String): String {
        if (!link.startsWith("https://", ignoreCase = true) && !link.startsWith("http://", ignoreCase = true)) return ""
        return link.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }.lowercase()
    }

    private fun path(link: String): String = link.substringAfter("://").substringBefore('?').substringBefore('#').let { rest ->
        if ('/' in rest) "/" + rest.substringAfter('/') else ""
    }

    private fun query(link: String): Map<String, String> = link.substringAfter('?', "").substringBefore('#').split('&')
        .filter { '=' in it }.associate { it.substringBefore('=') to decode(it.substringAfter('=')) }

    private fun decode(text: String): String = try {
        URLDecoder.decode(text, "UTF-8")
    } catch (_: IllegalArgumentException) {
        text
    }
}

/** Bagian "data=" berisi pohon yang ditulis berurutan: "!2m2" berarti dua tanda berikutnya adalah isinya. */
internal class MapsData(val field: Int, val type: Char, private val value: String, val children: List<MapsData>) {
    fun point(lat: Int, lon: Int): GeoPoint? = MapsLink.pointOf(number(lat), number(lon))

    fun <T> find(read: (MapsData) -> T?): T? = read(this) ?: children.firstNotNullOfOrNull { it.find(read) }

    private fun number(field: Int) = children.firstOrNull { it.field == field && it.type == 'd' }?.value?.toDoubleOrNull()

    companion object {
        private val token = Regex("(\\d{1,4})([a-z])(.*)")
        private const val MAX_TOKENS = 2_000
        private const val MAX_DEPTH = 20

        fun parse(text: String): List<MapsData> {
            val tokens = text.split('!').drop(1).take(MAX_TOKENS).mapNotNull { token.matchEntire(it)?.groupValues }
            return read(tokens, 0, tokens.size, 0)
        }

        private fun read(tokens: List<List<String>>, from: Int, until: Int, depth: Int): List<MapsData> {
            val nodes = mutableListOf<MapsData>()
            var i = from
            while (i < until) {
                val (_, field, type, value) = tokens[i]
                val inside = if (type == "m") (value.toIntOrNull() ?: 0).coerceIn(0, until - i - 1) else 0
                val children = if (depth < MAX_DEPTH) read(tokens, i + 1, i + 1 + inside, depth + 1) else emptyList()
                nodes += MapsData(field.toInt(), type[0], value, children)
                i += inside + 1
            }
            return nodes
        }
    }
}
