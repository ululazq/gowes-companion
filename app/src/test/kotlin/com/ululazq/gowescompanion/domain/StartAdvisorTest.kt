package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StartAdvisorTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val date = LocalDate.of(2026, 1, 9)
    private val night = LocalDateTime.of(2026, 1, 8, 21, 0)
    private val noon = LocalTime.of(12, 0)

    private fun hours(change: (Int, HourForecast) -> HourForecast = { _, h -> h }) = (0..23).map { hour ->
        val at = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        change(hour, HourForecast(at, aqi = 80, weatherCode = 1, rainChance = 10, feelsLike = 30.0, windKmh = 5.0, pm25 = 22.0))
    }

    private fun options(hours: List<HourForecast> = hours(), now: LocalDateTime = night, minutes: Int = 180, prayer: LocalTime? = noon) =
        StartAdvisor.options(date, now, hours, minutes, bufferMin = 45, zone) { prayer }

    private fun best(options: List<StartOption>, usual: Int = 5) = StartAdvisor.best(options, LocalTime.of(usual, 30))

    @Test
    fun `kalau semua sama dipilih yang paling dekat dengan jam start biasa`() {
        assertEquals(LocalTime.of(5, 30), best(options())!!.start)
        assertNull(StartAdvisor.avoid(options(prayer = null), best(options(prayer = null))!!))
    }

    @Test
    fun `udara paling bersih menang dan jam kotor disebut`() {
        val options = options(hours { hour, h -> h.copy(pm25 = if (hour < 8) 20.0 else 40.0) })
        val best = best(options, usual = 7)!!
        assertEquals(LocalTime.of(5, 0), best.start)
        assertTrue(best.good)
        // Start jam 8 masih selesai sebelum batas sholat, jadi alasannya udara
        val avoid = StartAdvisor.avoid(options, best)!!
        assertEquals(LocalTime.of(8, 0), avoid.until)
        assertEquals(StartReason.AIR, avoid.reason)
    }

    @Test
    fun `batas sholat lebih penting daripada udara`() {
        val options = options(hours { hour, h -> h.copy(pm25 = if (hour < 9) 50.0 else 5.0) }, minutes = 240)
        val best = best(options)!!
        assertFalse(best.start.isAfter(LocalTime.of(7, 0)))
        assertEquals(StartReason.PRAYER, StartAdvisor.avoid(options, best)!!.reason)
    }

    @Test
    fun `hujan deras dan peluang hujan dihindari`() {
        val storm = options(hours { hour, h -> if (hour in 4..6) h.copy(weatherCode = 95) else h })
        assertEquals(LocalTime.of(7, 0), best(storm)!!.start)
        val likely = options(hours { hour, h -> if (hour >= 8) h.copy(rainChance = 70) else h })
        assertEquals(LocalTime.of(5, 0), best(likely)!!.start)
    }

    @Test
    fun `jam berurutan yang sama buruknya disebut sebagai rentang`() {
        val drizzle = options(hours { hour, h -> if (hour < 7) h.copy(weatherCode = 51) else h })
        val best = best(drizzle)!!
        assertEquals(LocalTime.of(7, 0), best.start)
        val avoid = StartAdvisor.avoid(drizzle, best)!!
        assertEquals(StartReason.VERDICT, avoid.reason)
        assertEquals(LocalTime.of(4, 30) to LocalTime.of(6, 30), avoid.from to avoid.until)
    }

    @Test
    fun `jam yang lewat atau di luar prakiraan tidak ditawarkan`() {
        val now = date.atTime(6, 10)
        assertEquals(LocalTime.of(6, 30), options(now = now).first().start)
        assertTrue(options(hours = emptyList()).isEmpty())
        assertNull(best(emptyList()))
    }

    @Test
    fun `prakiraan lama tanpa PM2 5 tetap bisa dibaca`() {
        val air = """{"hourly":{"time":[1767913200],"us_aqi":[90]}}"""
        val weather = """{"hourly":{"time":[1767913200],"weather_code":[1],"precipitation_probability":[5],""" +
            """"apparent_temperature":[31.2],"wind_speed_10m":[4.0]}}"""
        assertNull(ForecastJson.hours(air, weather).single().pm25)
        val withPm = """{"hourly":{"time":[1767913200],"us_aqi":[90],"pm2_5":[27.4]}}"""
        assertEquals(27.4, ForecastJson.hours(withPm, weather).single().pm25!!, 0.0)
    }
}
