package com.ululazq.gowescompanion.ui

import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.domain.Advice
import com.ululazq.gowescompanion.domain.BuildUp
import com.ululazq.gowescompanion.domain.HrZones
import com.ululazq.gowescompanion.domain.LongRideWeek
import com.ululazq.gowescompanion.domain.PaceSource
import com.ululazq.gowescompanion.domain.RideTime
import com.ululazq.gowescompanion.domain.TimeTarget
import com.ululazq.gowescompanion.domain.WeekKind
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class AdviceText(val title: String, val detail: String)

fun Advice.text(settings: Settings): AdviceText = when (this) {
    is Advice.NeedRides -> AdviceText(
        "Datanya belum cukup",
        "Baru ada $have ride dengan jarak dalam 90 hari terakhir. Saran keluar setelah ada $need. " +
            "Isi jarak di Riwayat, atau impor riwayat Strava.",
    )
    is Advice.Comeback -> AdviceText(
        "Mulai lagi dari yang pendek",
        "Ride terakhirmu $days hari lalu. Ride berikutnya cukup sampai $maxKm km dan santai, baru naik bertahap.",
    )
    is Advice.Spike -> AdviceText(
        "Kasih waktu pulih",
        "${formatShortDate(date)} kamu gowes ${km.roundToInt()} km, padahal 30 hari sebelumnya paling jauh " +
            "${longestBeforeKm.roundToInt()} km. Beberapa hari ini ride pendek dan santai dulu.",
    )
    is Advice.EatMore -> AdviceText(
        "Makan lebih sering",
        "Di $rides ride panjang terakhir kamu mencatat ${oneDecimal(itemsPerHour)} item per jam, sekitar $gramPerHour g karbo. " +
            "Targetnya 40 sampai 60 g, atau 2 item per jam.",
    )
    is Advice.RideRegularly -> AdviceText(
        "Rutinkan dulu",
        "$emptyWeeks dari 4 minggu terakhir kosong. Usahakan ada ride tiap minggu, pendek pun cukup.",
    )
    is Advice.TooHard -> AdviceText(
        "Lebih sering santai",
        "$hard dari $total ride dalam 4 minggu terakhir rata-rata HR-nya di atas ${settings.zone2Upper} bpm. " +
            "Dari tiap 3 ride, buat 2 di bawah angka itu.",
    )
    is Advice.AddHardRide -> AdviceText("Boleh tambah satu ride kencang", hardRide(rides, settings))
    is Advice.Efficiency -> if (percent > 0) AdviceText(
        "Makin efisien",
        "Di detak jantung yang sama, 4 minggu terakhir kamu $percent persen lebih cepat daripada dua bulan sebelumnya.",
    ) else AdviceText(
        "Lebih pelan di detak yang sama",
        "Sekitar ${abs(percent)} persen dibanding dua bulan sebelumnya. Bisa karena capek, bisa juga karena panas, angin, atau macet. " +
            "Kalau kaki terasa berat, ambil seminggu ringan.",
    )
}

private fun hardRide(rides: Int, settings: Settings): String {
    val all = "Semua $rides ride dalam 4 minggu terakhir santai."
    if (!HrZones.isValid(settings.hrRest, settings.hrMax)) return "$all Seminggu sekali, isi satu ride dengan 3 kali 8 menit lebih kencang."
    val zone = HrZones.karvonen(settings.hrRest, settings.hrMax)[3]
    return "$all Seminggu sekali, isi satu ride dengan 3 kali 8 menit di ${zone.fromBpm}-${zone.toBpm} bpm, jeda 4 menit santai."
}

fun RideTime.basis(speedKmh: Double): String = when (source) {
    PaceSource.RECENT -> "Dari $basedOn ride 90 hari terakhir yang jaraknya paling mirip, sudah termasuk waktu berhenti."
    PaceSource.OLD -> "Dari $basedOn ride setahun terakhir, karena 90 hari ini datanya kurang. COT-nya dilonggarkan."
    PaceSource.SETTINGS ->
        "Belum dari datamu. Ini memakai ${formatNumber(speedKmh)} km/jam dari rencana ride. " +
            "Isi jarak minimal ${TimeTarget.MIN_RIDES} ride di Riwayat supaya lebih pas."
}

fun BuildUp.summary(goalKm: Double): String = when {
    enough && reachKm >= goalKm -> "Belakangan ini kamu sudah pernah sejauh ini. Tinggal jaga rutinnya."
    enough -> "Cukup. Sebelum event kamu bisa sampai ride $reachKm km, sekitar ${(reachKm / goalKm * 100).roundToInt()} persen dari jarak event."
    else -> "Waktunya kurang untuk ${formatNumber(goalKm)} km. Dengan naik bertahap kamu baru sampai $reachKm km. " +
        "Yang masuk akal di tanggal itu sekitar $realisticKm km."
}

val LongRideWeek.label: String
    get() = when (kind) {
        WeekKind.NAIK -> "Ride terpanjang $km km"
        WeekKind.RINGAN -> "Minggu ringan, paling jauh $km km"
        WeekKind.TAPER -> "Seminggu sebelum event, paling jauh $km km"
    }

private fun oneDecimal(value: Double) = String.format(Locale.forLanguageTag("id-ID"), "%.1f", value)
