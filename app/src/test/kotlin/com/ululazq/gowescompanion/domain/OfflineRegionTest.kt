package com.ululazq.gowescompanion.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineRegionTest {
    private fun check(region: OfflineRegion, vararg places: Triple<String, Double, Double>) =
        places.forEach { (name, lat, lon) -> assertEquals(name, region, OfflineRegion.of(lat, lon)) }

    @Test
    fun `kota masuk ke pulaunya`() {
        check(
            OfflineRegion.JAWA, Triple("Jakarta", -6.2, 106.8), Triple("Merak", -5.93, 106.0), Triple("Anyer", -6.06, 105.92),
            Triple("Banyuwangi", -8.2, 114.37), Triple("Sumenep", -7.0, 113.87), Triple("Kangean", -6.9, 115.3), Triple("Karimunjawa", -5.85, 110.4),
        )
        check(
            OfflineRegion.SUMATERA, Triple("Banda Aceh", 5.55, 95.32), Triple("Bandar Lampung", -5.43, 105.26), Triple("Bakauheni", -5.87, 105.75),
            Triple("Pangkalpinang", -2.13, 106.11), Triple("Tanjung Pandan", -2.74, 107.63), Triple("Batam", 1.1, 104.03), Triple("Natuna", 3.9, 108.38),
        )
        check(
            OfflineRegion.KALIMANTAN, Triple("Pontianak", -0.03, 109.33), Triple("Singkawang", 0.9, 108.98), Triple("Banjarmasin", -3.32, 114.59),
            Triple("Balikpapan", -1.27, 116.83), Triple("Tarakan", 3.3, 117.6), Triple("Derawan", 2.28, 118.24),
        )
        check(
            OfflineRegion.SULAWESI, Triple("Makassar", -5.14, 119.42), Triple("Majene", -3.54, 118.97), Triple("Palu", -0.9, 119.87),
            Triple("Manado", 1.47, 124.84), Triple("Bitung", 1.44, 125.19), Triple("Wakatobi", -5.33, 123.53), Triple("Talaud", 4.0, 126.7),
        )
        check(
            OfflineRegion.NUSA_TENGGARA, Triple("Gilimanuk", -8.16, 114.44), Triple("Denpasar", -8.65, 115.22), Triple("Mataram", -8.58, 116.12),
            Triple("Labuan Bajo", -8.49, 119.88), Triple("Kupang", -10.18, 123.6), Triple("Kalabahi", -8.22, 124.52),
        )
        check(
            OfflineRegion.MALUKU, Triple("Ambon", -3.7, 128.18), Triple("Ternate", 0.79, 127.38), Triple("Sanana", -2.06, 125.98),
            Triple("Tual", -5.64, 132.75), Triple("Saumlaki", -7.98, 131.3), Triple("Dobo", -5.77, 134.22), Triple("Morotai", 2.05, 128.3),
        )
        check(
            OfflineRegion.PAPUA, Triple("Sorong", -0.88, 131.25), Triple("Waisai", -0.43, 130.82), Triple("Fakfak", -2.92, 132.3),
            Triple("Kaimana", -3.66, 133.77), Triple("Timika", -4.55, 136.89), Triple("Jayapura", -2.53, 140.72), Triple("Merauke", -8.5, 140.4),
        )
    }

    @Test
    fun `luar negeri tidak punya daerah`() {
        assertNull(OfflineRegion.of(35.68, 139.69))
        assertNull(OfflineRegion.of(13.75, 100.5))
    }

    @Test
    fun `data jalan daerah memuat kotak kotanya`() {
        listOf(-6.2 to 106.8, -7.25 to 112.75, -5.43 to 105.26, 3.59 to 98.67, -5.14 to 119.42, -8.65 to 115.22, -10.18 to 123.6, -2.53 to 140.72, 1.44 to 125.19)
            .forEach { (lat, lon) ->
                assertTrue("$lat,$lon", RoadTiles.name(lat, lon) in OfflineRegion.of(lat, lon)!!.roads)
            }
    }

    @Test
    fun `gaya peta punya satu lapisan per daerah`() {
        val template = """{"version":8,"sources":{},"layers":[{"id":"background","type":"background"},{"id":"water","type":"fill","source-layer":"water"}]}"""
        val style = JSONObject(OfflineStyle.build(template, linkedMapOf("jawa" to "/data/jawa.1.pmtiles", "papua" to "/data/papua.2.pmtiles")))
        assertEquals("pmtiles://file:///data/jawa.1.pmtiles", style.getJSONObject("sources").getJSONObject("jawa").getString("url"))
        val layers = style.getJSONArray("layers")
        assertEquals(listOf("background", "water-jawa", "water-papua"), List(layers.length()) { layers.getJSONObject(it).getString("id") })
        assertEquals("papua", layers.getJSONObject(2).getString("source"))
    }
}
