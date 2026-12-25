package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

/** [cot] null berarti jam sholatnya belum diisi. */
data class StartOption(val start: LocalTime, val finish: LocalTime, val verdict: Verdict, val cot: CotStatus?, val outlook: Outlook) {
    val rainLikely: Boolean get() = (outlook.rainChance ?: 0) >= StartAdvisor.RAIN_LIKELY
    val tooHot: Boolean get() = (outlook.feelsLikeMax ?: 0) >= StartAdvisor.TOO_HOT

    /** Tidak ada yang perlu dikhawatirkan selain memilih udara yang paling bersih. */
    val good: Boolean
        get() = (verdict == Verdict.GAS || verdict == Verdict.GAS_HATI_HATI) && cot != CotStatus.TIDAK_MUAT && !rainLikely && !tooHot
}

/** Pertimbangan pertama yang membuat satu jam start kalah dari jam lain. */
enum class StartReason { VERDICT, PRAYER, RAIN, HEAT, AIR }

/** Jam start berurutan yang kalah karena [reason] yang sama. */
class StartAvoid(val options: List<StartOption>, val reason: StartReason) {
    val from: LocalTime get() = options.first().start
    val until: LocalTime get() = options.last().start
}

object StartAdvisor {
    const val RAIN_LIKELY = 50

    /** Batas "Danger" di tabel heat index NWS adalah 103 F, sekitar 39 C. */
    const val TOO_HOT = 39

    /** AQI resmi dirata-rata 24 jam, jadi hampir sama di semua jam. PM2.5 per jam yang membedakan. */
    private const val PM_STEP = 5
    private const val NEAR_HOURS = 3

    val starts: List<LocalTime> =
        (0L..7L).map { LocalTime.of(4, 30).plusMinutes(it * 30) } + (0L..2L).map { LocalTime.of(15, 0).plusMinutes(it * 30) }

    /** Jam yang sudah lewat dan jam yang belum tercakup prakiraan tidak ikut. */
    fun options(
        date: LocalDate, now: LocalDateTime, hours: List<HourForecast>, durationMin: Int, bufferMin: Int, zone: ZoneId,
        prayerAfter: (LocalDateTime) -> LocalTime?,
    ): List<StartOption> = starts.map(date::atTime).filter { it.isAfter(now) }.mapNotNull { start ->
        val from = start.atZone(zone).toInstant().toEpochMilli()
        val outlook = Outlook.of(hours, from, from + durationMin * 60_000L) ?: return@mapNotNull null
        StartOption(
            start = start.toLocalTime(),
            finish = start.plusMinutes(durationMin.toLong()).toLocalTime(),
            verdict = RideGate.decide(outlook.aqi, outlook.rain),
            cot = prayerAfter(start)?.let { PrayerCot.evaluate(it, start.toLocalTime(), bufferMin, durationMin).status },
            outlook = outlook,
        )
    }

    /** Urutannya: putusan, COT sholat, peluang hujan, panas, PM2.5, lalu yang paling dekat dengan jam start [usual]. */
    fun best(options: List<StartOption>, usual: LocalTime): StartOption? =
        options.minWithOrNull(order.thenBy { distance(it.start, usual) })

    /** Jam terburuk di sekitar [best], beserta jam di sebelahnya yang sama buruknya. Jam yang jauh tidak disebut. */
    fun avoid(options: List<StartOption>, best: StartOption): StartAvoid? {
        val near = options.filter { distance(it.start, best.start) <= NEAR_HOURS * 3600 }
        val worst = near.maxWithOrNull(order) ?: return null
        val reason = StartReason.entries.firstOrNull { level(it, worst) > level(it, best) } ?: return null
        fun same(option: StartOption) = level(reason, option) == level(reason, worst)
        val at = near.indexOf(worst)
        return StartAvoid(near.take(at).takeLastWhile(::same) + near.drop(at).takeWhile(::same), reason)
    }

    private val order: Comparator<StartOption> =
        StartReason.entries.map { reason -> compareBy<StartOption> { level(reason, it) } }.reduce { a, b -> a.then(b) }

    private fun level(reason: StartReason, option: StartOption): Int = when (reason) {
        StartReason.VERDICT -> severity(option.verdict)
        StartReason.PRAYER -> cotRank(option.cot)
        StartReason.RAIN -> if (option.rainLikely) 1 else 0
        StartReason.HEAT -> if (option.tooHot) 1 else 0
        StartReason.AIR -> (option.outlook.pm25 ?: 0) / PM_STEP
    }

    private fun distance(a: LocalTime, b: LocalTime) = abs(a.toSecondOfDay() - b.toSecondOfDay())

    private fun severity(verdict: Verdict) = when (verdict) {
        Verdict.GAS -> 0
        Verdict.GAS_HATI_HATI -> 1
        Verdict.EASY_SPIN -> 2
        Verdict.TUNDA_HUJAN -> 3
        Verdict.SKIP_AQI -> 4
    }

    private fun cotRank(cot: CotStatus?) = when (cot) {
        null, CotStatus.AMAN -> 0
        // Jam sholat manual hanya satu, jadi batas untuk start sesudahnya tidak diketahui
        CotStatus.MEPET, CotStatus.CEK_JAM -> 1
        CotStatus.TIDAK_MUAT -> 2
    }
}
