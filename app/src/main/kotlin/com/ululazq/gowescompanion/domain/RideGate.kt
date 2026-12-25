package com.ululazq.gowescompanion.domain

enum class Rain(val label: String) {
    KERING("Kering"),
    GERIMIS("Gerimis"),
    HUJAN_DERAS("Hujan deras"),
    PETIR("Petir"),
}

enum class Verdict { GAS, GAS_HATI_HATI, EASY_SPIN, SKIP_AQI, TUNDA_HUJAN }

object RideGate {
    const val EASY_SPIN_FROM = 100
    const val SKIP_ABOVE = 150

    /** Dua sumber sering beda. Pakai angka tertinggi. */
    fun effectiveAqi(iqAir: Int?, weatherCom: Int?): Int? = listOfNotNull(iqAir, weatherCom).maxOrNull()

    fun decide(aqi: Int, rain: Rain): Verdict = when {
        aqi > SKIP_ABOVE -> Verdict.SKIP_AQI
        rain == Rain.HUJAN_DERAS || rain == Rain.PETIR -> Verdict.TUNDA_HUJAN
        aqi >= EASY_SPIN_FROM -> Verdict.EASY_SPIN
        rain == Rain.GERIMIS -> Verdict.GAS_HATI_HATI
        else -> Verdict.GAS
    }
}
