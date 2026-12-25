package com.ululazq.gowescompanion.domain

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

enum class CotStatus { AMAN, MEPET, TIDAK_MUAT, CEK_JAM }

data class CotResult(
    val latestFinish: LocalTime,
    val estimatedFinish: LocalTime,
    val status: CotStatus,
    /** Sisa menit antara perkiraan finis dan batas aman. Negatif kalau lewat. */
    val slackMin: Int,
    /** Durasi terpanjang yang masih muat, dibulatkan turun ke 5 menit. */
    val maxDurationMin: Int,
)

object PrayerCot {
    const val TIGHT_MARGIN_MIN = 15
    const val WARN_BEFORE_MIN = 30L

    /** Jarak antar sholat tidak pernah lebih dari ini, jadi selisih yang lebih besar berarti salah isi jam. */
    private const val MAX_GAP_MIN = 12 * 60
    private const val DAY_MIN = 24 * 60

    fun evaluate(prayer: LocalTime, start: LocalTime, bufferMin: Int, durationMin: Int): CotResult {
        val gap = Math.floorMod(minuteOfDay(prayer) - minuteOfDay(start), DAY_MIN)
        val window = gap - bufferMin
        val slack = window - durationMin
        val status = when {
            gap == 0 || gap > MAX_GAP_MIN -> CotStatus.CEK_JAM
            slack < 0 -> CotStatus.TIDAK_MUAT
            slack < TIGHT_MARGIN_MIN -> CotStatus.MEPET
            else -> CotStatus.AMAN
        }
        return CotResult(
            latestFinish = prayer.minusMinutes(bufferMin.toLong()),
            estimatedFinish = start.plusMinutes(durationMin.toLong()),
            status = status,
            slackMin = slack,
            maxDurationMin = if (window <= 0) 0 else window / 5 * 5,
        )
    }

    /** Batas aman untuk ride yang mulai di [startMillis], atau null kalau sholatnya masih lebih dari 12 jam lagi. */
    fun limitMillis(startMillis: Long, prayer: LocalTime, bufferMin: Int, zone: ZoneId): Long? {
        val start = Instant.ofEpochMilli(startMillis).atZone(zone)
        var next = start.with(prayer)
        if (!next.isAfter(start)) next = next.plusDays(1)
        if (Duration.between(start, next).toMinutes() > MAX_GAP_MIN) return null
        return next.minusMinutes(bufferMin.toLong()).toInstant().toEpochMilli()
    }

    private fun minuteOfDay(time: LocalTime) = time.hour * 60 + time.minute
}
