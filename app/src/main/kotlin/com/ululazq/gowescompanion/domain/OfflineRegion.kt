package com.ululazq.gowescompanion.domain

import org.json.JSONArray
import org.json.JSONObject

/** Daerah yang bisa disimpan di HP. [mapMb] perkiraan ukuran petanya, [roads] kotak data jalan yang dilewatinya. */
enum class OfflineRegion(val id: String, val title: String, val mapMb: Int, val roads: Set<String>) {
    JAWA("jawa", "Jawa", 253, setOf("E105_S10", "E110_S10", "E115_S10")),
    SUMATERA(
        "sumatera", "Sumatera", 192,
        setOf("E95_N5", "E95_N0", "E95_S5", "E100_N0", "E100_S5", "E100_S10", "E105_N0", "E105_S5", "E105_S10"),
    ),
    KALIMANTAN("kalimantan", "Kalimantan", 114, setOf("E105_N0", "E105_S5", "E110_N0", "E110_S5", "E115_N0", "E115_S5")),
    SULAWESI("sulawesi", "Sulawesi", 85, setOf("E115_S5", "E115_S10", "E120_N0", "E120_S5", "E120_S10", "E125_N0")),
    NUSA_TENGGARA(
        "nusa-tenggara", "Bali dan Nusa Tenggara", 73, setOf("E110_S10", "E115_S10", "E115_S15", "E120_S10", "E120_S15", "E125_S10"),
    ),
    MALUKU("maluku", "Maluku", 35, setOf("E120_S5", "E125_N0", "E125_S5", "E125_S10", "E130_S5", "E130_S10")),
    PAPUA(
        "papua", "Papua", 56,
        setOf("E125_N0", "E125_S5", "E130_N0", "E130_S5", "E130_S10", "E135_S5", "E135_S10", "E140_S5", "E140_S10"),
    ),
    ;

    companion object {
        /** Batasnya dibuat lewat laut, jadi cukup beberapa garis lurus. Null kalau di luar Indonesia. */
        fun of(lat: Double, lon: Double): OfflineRegion? = when {
            lat !in -11.5..6.5 || lon !in 94.5..141.1 -> null
            (lon < 105.95 && lat > -5.97) || (lon < 108.7 && lat > -3.6) -> SUMATERA
            lat < -4.9 && (lon < 114.43 || (lon < 116.5 && lat in -7.3..-6.6)) -> JAWA
            lat < -7.9 && lon < 125.3 -> NUSA_TENGGARA
            lat > -4.9 && lon < (if (lat > 0) 119.3 else 118.0) -> KALIMANTAN
            lat in -2.6..-1.6 && lon in 124.25..127.0 -> MALUKU
            lon < 125.4 || (lat > 2.9 && lon < 127.3) -> SULAWESI
            (lon > 129.35 && lat > -2.6) || (lon > 131.5 && lat > -5.2) || lon > 135.1 -> PAPUA
            else -> MALUKU
        }

        /** Ukuran data jalan dalam MB, diukur Desember 2026. Hanya untuk perkiraan sebelum mengunduh. */
        fun roadMb(name: String): Double = sizes[name] ?: 0.0

        private val sizes = mapOf(
            "E95_N0" to 13.7, "E95_N5" to 8.6, "E95_S5" to 0.3, "E100_N0" to 35.8, "E100_S5" to 18.8, "E100_S10" to 1.2,
            "E105_N0" to 2.3, "E105_S5" to 4.1, "E105_S10" to 41.9, "E110_N0" to 10.7, "E110_S5" to 7.8, "E110_S10" to 38.5,
            "E115_N0" to 7.2, "E115_S5" to 12.2, "E115_S10" to 10.1, "E120_N0" to 3.5, "E120_S5" to 6.3, "E120_S10" to 6.5,
            "E120_S15" to 1.4, "E125_N0" to 1.6, "E125_S5" to 1.7, "E125_S10" to 1.9, "E130_N0" to 0.1, "E130_S5" to 2.1,
            "E130_S10" to 0.4, "E135_S5" to 3.5, "E135_S10" to 0.4, "E140_S5" to 3.7, "E140_S10" to 4.0,
        )
    }
}

/** Tiap daerah punya file sendiri, jadi lapisan yang sama digambar sekali per daerah. */
object OfflineStyle {
    /** [files] berisi id daerah dan letak filenya. */
    fun build(template: String, files: Map<String, String>): String {
        val style = JSONObject(template)
        val sources = JSONObject()
        files.forEach { (id, path) -> sources.put(id, JSONObject().put("type", "vector").put("url", "pmtiles://file://$path")) }
        val layers = JSONArray()
        val original = style.getJSONArray("layers")
        for (i in 0 until original.length()) {
            val layer = original.getJSONObject(i)
            if (layer.getString("type") == "background") {
                layers.put(layer)
            } else {
                files.keys.forEach { id ->
                    layers.put(JSONObject(layer.toString()).put("id", "${layer.getString("id")}-$id").put("source", id))
                }
            }
        }
        return style.put("sources", sources).put("layers", layers).toString()
    }
}
