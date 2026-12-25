package com.ululazq.gowescompanion.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.ululazq.gowescompanion.data.DayConditions
import com.ululazq.gowescompanion.data.isAuto
import com.ululazq.gowescompanion.domain.Verdict

val Verdict.title: String
    get() = when (this) {
        Verdict.GAS -> "GAS"
        Verdict.GAS_HATI_HATI -> "GAS, hati-hati"
        Verdict.EASY_SPIN -> "Easy spin saja"
        Verdict.SKIP_AQI -> "SKIP outdoor"
        Verdict.TUNDA_HUJAN -> "TUNDA dulu"
    }

val Verdict.detail: String
    get() = when (this) {
        Verdict.GAS -> "Long ride Zone 2 penuh."
        Verdict.GAS_HATI_HATI -> "Long ride boleh. Gerimis bikin jalan licin, pelan di tikungan dan cat marka."
        Verdict.EASY_SPIN -> "Tanpa long ride. Maksimal 30 menit santai."
        Verdict.SKIP_AQI -> "Udara di atas 150. Jangan gowes di luar hari ini."
        Verdict.TUNDA_HUJAN -> "Hujan deras atau petir. Tunggu reda, atau skip hari ini."
    }

/** "Sekitar" menandai angka prakiraan, bukan angka sensor yang diisi user. */
val DayConditions.summary: String
    get() = "AQI ${if (isAuto) "sekitar " else ""}$aqi, ${rain.label.lowercase()}"

/** Pasangan warna latar dan teks. */
@Composable
fun verdictColors(verdict: Verdict): Pair<Color, Color> = with(MaterialTheme.colorScheme) {
    when (verdict) {
        Verdict.GAS, Verdict.GAS_HATI_HATI -> tertiary to onTertiary
        Verdict.EASY_SPIN -> primaryContainer to onPrimaryContainer
        Verdict.SKIP_AQI, Verdict.TUNDA_HUJAN -> error to onError
    }
}
