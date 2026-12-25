package com.ululazq.gowescompanion.data

import com.ululazq.gowescompanion.domain.ForecastJson
import com.ululazq.gowescompanion.domain.FoundPlace
import com.ululazq.gowescompanion.domain.Place
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

class RawForecast(val air: String, val weather: String)

/** Satu-satunya tempat app ini memakai internet. Tanpa key dan tanpa akun. */
class OpenMeteo {
    suspend fun forecast(place: Place): RawForecast = coroutineScope {
        val query = "latitude=${place.latitude}&longitude=${place.longitude}&forecast_days=3&timeformat=unixtime&timezone=GMT"
        val air = async { get("https://air-quality-api.open-meteo.com/v1/air-quality?$query&hourly=us_aqi,pm2_5") }
        val weather = async {
            get(
                "https://api.open-meteo.com/v1/forecast?$query" +
                    "&hourly=weather_code,precipitation_probability,apparent_temperature,wind_speed_10m",
            )
        }
        RawForecast(air.await(), weather.await())
    }

    suspend fun search(name: String): List<FoundPlace> {
        val encoded = URLEncoder.encode(name.trim(), "UTF-8")
        return ForecastJson.places(
            get("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=20&language=id&countryCode=ID"),
        )
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${connection.responseCode}")
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10_000
    }
}
