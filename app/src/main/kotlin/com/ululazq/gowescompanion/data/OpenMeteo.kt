package com.ululazq.gowescompanion.data

import com.ululazq.gowescompanion.domain.ForecastJson
import com.ululazq.gowescompanion.domain.FoundPlace
import com.ululazq.gowescompanion.domain.Place
import java.net.URLEncoder
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class RawForecast(val air: String, val weather: String)

/** Prakiraan AQI dan cuaca. Tanpa key dan tanpa akun. */
class OpenMeteo {
    suspend fun forecast(place: Place): RawForecast = coroutineScope {
        val query = "latitude=${place.latitude}&longitude=${place.longitude}&forecast_days=3&timeformat=unixtime&timezone=GMT"
        val air = async { Http.get("https://air-quality-api.open-meteo.com/v1/air-quality?$query&hourly=us_aqi,pm2_5") }
        val weather = async {
            Http.get(
                "https://api.open-meteo.com/v1/forecast?$query" +
                    "&hourly=weather_code,precipitation_probability,apparent_temperature,wind_speed_10m,wind_direction_10m",
            )
        }
        RawForecast(air.await(), weather.await())
    }

    suspend fun search(name: String): List<FoundPlace> {
        val encoded = URLEncoder.encode(name.trim(), "UTF-8")
        return ForecastJson.places(
            Http.get("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=20&language=id&countryCode=ID"),
        )
    }
}
