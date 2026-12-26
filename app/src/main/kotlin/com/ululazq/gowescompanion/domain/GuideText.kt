package com.ululazq.gowescompanion.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Kalimat petunjuk arah, sama untuk layar, notifikasi, dan suara. */
object GuideText {
    private val locale = Locale.forLanguageTag("id-ID")
    private val compass = listOf("utara", "timur laut", "timur", "tenggara", "selatan", "barat daya", "barat", "barat laut")

    fun distance(m: Double): String = if (m < 950) "${rounded(m)} m" else "${km(m)} km"

    private fun spokenDistance(m: Double): String = if (m < 950) "${rounded(m)} meter" else "${km(m)} kilometer"

    private fun rounded(m: Double): Int = if (m < 100) ((m / 10).roundToInt() * 10).coerceAtLeast(10) else (m / 50).roundToInt() * 50

    private fun km(m: Double): String = String.format(locale, "%.1f", m / 1000).removeSuffix(",0")

    fun turn(turn: Turn): String =
        if (turn.kind == TurnKind.BUNDARAN && turn.exit > 0) "Bundaran, keluar ke-${turn.exit}" else turn.kind.label

    fun then(next: NextTurn): String? = next.then?.let { "lalu ${turn(it).replaceFirstChar(Char::lowercase)}" }

    fun side(wayBack: WayBack): String {
        val side = wayBack.side ?: return "ke arah ${compass[((wayBack.bearing / 45).roundToInt()) % 8]}"
        val hand = if (side < 0) "kiri" else "kanan"
        return when (abs(side)) {
            in 0.0..<25.0 -> "lurus di depan"
            in 25.0..<65.0 -> "di $hand depan"
            in 65.0..<115.0 -> "di $hand"
            in 115.0..<155.0 -> "di $hand belakang"
            else -> "di belakang"
        }
    }

    fun title(event: GuideEvent): String = when (event) {
        is GuideEvent.Turning -> if (event.now) turn(event.next.turn) else "${turn(event.next.turn)}, ${distance(event.next.inM)}"
        is GuideEvent.LeftRoute -> "Keluar dari rute"
        GuideEvent.BackOnRoute -> "Kembali di rute"
        GuideEvent.WrongWay -> "Arahmu terbalik dari rute"
        GuideEvent.Arrived -> "Sampai tujuan"
    }

    fun detail(event: GuideEvent): String = when (event) {
        is GuideEvent.Turning -> then(event.next)?.replaceFirstChar(Char::uppercase) ?: if (event.now) "Sekarang" else "Siap-siap"
        is GuideEvent.LeftRoute -> "Rute ${distance(event.wayBack.distanceM)} ${side(event.wayBack)}"
        GuideEvent.BackOnRoute -> "Lanjutkan"
        GuideEvent.WrongWay -> "Putar balik kalau aman"
        GuideEvent.Arrived -> "Rutenya selesai"
    }

    fun spoken(event: GuideEvent): String = when (event) {
        is GuideEvent.Turning -> {
            val what = listOfNotNull(turn(event.next.turn), then(event.next)).joinToString(", ")
            if (event.now) what else "${spokenDistance(event.next.inM)} lagi, ${what.replaceFirstChar(Char::lowercase)}"
        }
        is GuideEvent.LeftRoute -> "Keluar dari rute. Rute ${spokenDistance(event.wayBack.distanceM)} ${side(event.wayBack)}"
        GuideEvent.BackOnRoute -> "Kembali di rute"
        GuideEvent.WrongWay -> "Arahmu terbalik dari rute"
        GuideEvent.Arrived -> "Sampai tujuan"
    }

    fun spokenWayBack(m: Double): String = "Jalan kembali ke rute, ${spokenDistance(m)}"

    fun spokenNewRoute(m: Double): String = "Rute baru, ${spokenDistance(m)} ke tujuan"
}
