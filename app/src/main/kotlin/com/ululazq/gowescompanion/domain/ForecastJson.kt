package com.ululazq.gowescompanion.domain

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class FoundPlace(val place: Place, val region: String)

/** Membaca jawaban Open-Meteo. Semua fungsi melempar [JSONException] kalau bentuknya bukan yang diharapkan. */
object ForecastJson {
    fun hours(air: String, weather: String): List<HourForecast> {
        val airHours = JSONObject(air).getJSONObject("hourly")
        val airTimes = airHours.getJSONArray("time")
        val aqi = airHours.getJSONArray("us_aqi")
        val aqiAt = (0 until airTimes.length()).associate { airTimes.getLong(it) to aqi.number(it)?.toInt() }
        // Prakiraan yang disimpan versi 0.4 belum punya kolom ini
        val pm = airHours.optJSONArray("pm2_5")
        val pmAt = if (pm == null) emptyMap() else (0 until airTimes.length()).associate { airTimes.getLong(it) to pm.number(it) }

        val hourly = JSONObject(weather).getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val code = hourly.getJSONArray("weather_code")
        val chance = hourly.getJSONArray("precipitation_probability")
        val feels = hourly.getJSONArray("apparent_temperature")
        val wind = hourly.getJSONArray("wind_speed_10m")
        // Baru ada sejak versi 0.9
        val windFrom = hourly.optJSONArray("wind_direction_10m")
        return (0 until times.length()).map { i ->
            val at = times.getLong(i)
            HourForecast(
                at = at * 1000,
                aqi = aqiAt[at],
                weatherCode = code.number(i)?.toInt(),
                rainChance = chance.number(i)?.toInt(),
                feelsLike = feels.number(i),
                windKmh = wind.number(i),
                pm25 = pmAt[at],
                windFrom = windFrom?.number(i),
            )
        }
    }

    /** Kalau tidak ada yang cocok, Open-Meteo tidak mengirim "results" sama sekali. */
    fun places(json: String): List<FoundPlace> {
        val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).map { i ->
            val item = results.getJSONObject(i)
            val name = item.getString("name")
            val region = listOf("admin2", "admin1").map(item::optString).filter { it.isNotBlank() && it != name }.distinct()
            FoundPlace(Place(name, item.getDouble("latitude"), item.getDouble("longitude")), region.joinToString(", "))
        }
    }

    private fun JSONArray.number(index: Int): Double? = if (isNull(index)) null else getDouble(index)
}
