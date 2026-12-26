package com.ululazq.gowescompanion.ui

import androidx.annotation.DrawableRes
import com.ululazq.gowescompanion.R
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

/** Alasan dalam beberapa kata untuk Hari Ini. Penjelasan lengkapnya di layar AQI. */
val Verdict.reason: String
    get() = when (this) {
        Verdict.GAS -> "Long ride boleh"
        Verdict.GAS_HATI_HATI -> "Gerimis, jalan licin"
        Verdict.EASY_SPIN -> "Maksimal 30 menit santai"
        Verdict.SKIP_AQI -> "Udara tidak sehat"
        Verdict.TUNDA_HUJAN -> "Hujan deras atau petir"
    }

/** "Sekitar" menandai angka prakiraan, bukan angka sensor yang diisi user. */
val DayConditions.summary: String
    get() = "AQI ${if (isAuto) "sekitar " else ""}$aqi, ${rain.label.lowercase()}"

val Verdict.nada: Nada
    get() = when (this) {
        Verdict.GAS, Verdict.GAS_HATI_HATI -> Nada.AMAN
        Verdict.EASY_SPIN -> Nada.PERINGATAN
        Verdict.SKIP_AQI, Verdict.TUNDA_HUJAN -> Nada.BAHAYA
    }

@get:DrawableRes
val Verdict.icon: Int get() = if (nada == Nada.AMAN) R.drawable.ic_directions_bike else nada.icon
