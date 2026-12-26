package com.ululazq.gowescompanion.domain

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OutlookTest {
    private val hour = 3_600_000L
    private fun hours(vararg values: Pair<Int?, Int?>) =
        values.mapIndexed { i, (aqi, code) -> HourForecast(i * hour, aqi, code, i * 10, 25.4 + i, 5.0 + i) }

    @Test
    fun `memakai jam terburuk selama ride`() {
        val outlook = Outlook.of(hours(200 to 95, 80 to 3, 112 to 51, 90 to 2, 180 to 95), hour + hour / 2, 4 * hour)!!
        assertEquals(112, outlook.aqi)
        assertEquals(Rain.GERIMIS, outlook.rain)
        assertEquals(30, outlook.rainChance)
        assertEquals(28, outlook.feelsLikeMax)
        assertEquals(8, outlook.windMaxKmh)
    }

    @Test
    fun `tanpa data lengkap tidak ada putusan`() {
        assertNull(Outlook.of(emptyList(), 0, hour))
        assertNull(Outlook.of(hours(80 to 3, 80 to 3), hour, 3 * hour))
        assertNull(Outlook.of(hours(null to 3, null to 3), 0, 2 * hour))
        assertNull(Outlook.of(hours(80 to null), 0, hour))
    }

    @Test
    fun `satu jam kosong tidak membatalkan jam lain`() {
        assertEquals(90, Outlook.of(hours(null to 3, 90 to null), 0, 2 * hour)?.aqi)
    }

    @Test
    fun `kode cuaca WMO`() {
        assertEquals(Rain.KERING, Outlook.rainOf(3))
        assertEquals(Rain.KERING, Outlook.rainOf(45))
        assertEquals(Rain.GERIMIS, Outlook.rainOf(53))
        assertEquals(Rain.GERIMIS, Outlook.rainOf(80))
        assertEquals(Rain.HUJAN_DERAS, Outlook.rainOf(63))
        assertEquals(Rain.HUJAN_DERAS, Outlook.rainOf(82))
        assertEquals(Rain.PETIR, Outlook.rainOf(95))
    }

    @Test
    fun `membaca jawaban Open-Meteo dan mencocokkan jamnya`() {
        val air = """{"hourly":{"time":[1798156800,1798160400],"us_aqi":[114,null]}}"""
        val weather = """{"hourly":{"time":[1798160400,1798156800],"weather_code":[51,3],
            "precipitation_probability":[49,null],"apparent_temperature":[32.4,31.1],"wind_speed_10m":[6.6,5],"wind_direction_10m":[225,null]}}"""
        val hours = ForecastJson.hours(air, weather)
        assertEquals(HourForecast(1798160400000, null, 51, 49, 32.4, 6.6, windFrom = 225.0), hours[0])
        assertEquals(HourForecast(1798156800000, 114, 3, null, 31.1, 5.0), hours[1])
        assertThrows(JSONException::class.java) { ForecastJson.hours("<html>", weather) }
        assertThrows(JSONException::class.java) { ForecastJson.hours("{}", weather) }
    }

    @Test
    fun `membaca hasil cari lokasi`() {
        val found = ForecastJson.places(
            """{"results":[{"name":"Sentul","latitude":-6.51889,"longitude":106.84833,"admin1":"Jawa Barat","admin2":"Kabupaten Bogor"},
            {"name":"Jakarta","latitude":-6.21462,"longitude":106.84513,"admin1":"Jakarta"}]}""",
        )
        assertEquals(FoundPlace(Place("Sentul", -6.51889, 106.84833), "Kabupaten Bogor, Jawa Barat"), found[0])
        assertEquals("", found[1].region)
        assertTrue(ForecastJson.places("""{"generationtime_ms":0.04}""").isEmpty())
    }
}
