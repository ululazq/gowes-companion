package com.ululazq.gowescompanion.domain

import kotlin.math.roundToInt

object HeartRate {
    private val VALID = 30..240

    /** Isi karakteristik Bluetooth 0x2A37. Null kalau alatnya bilang tidak menempel di kulit atau angkanya mustahil. */
    fun parse(data: ByteArray): Int? {
        if (data.size < 2) return null
        val flags = data[0].toInt()
        val contactKnown = flags and 0x04 != 0
        val contact = flags and 0x02 != 0
        if (contactKnown && !contact) return null
        val low = data[1].toInt() and 0xFF
        val bpm = when {
            flags and 0x01 == 0 -> low
            data.size < 3 -> return null
            else -> low or ((data[2].toInt() and 0xFF) shl 8)
        }
        return bpm.takeIf { it in VALID }
    }
}

/** Rekaman detak jantung satu ride. [beats] adalah bpm dikali detik, supaya rata-ratanya tidak condong ke bagian yang sering terbaca. */
data class HeartTotals(val seconds: Int = 0, val beats: Long = 0, val max: Int = 0, val aboveSec: Int = 0) {
    val avg: Int? get() = if (seconds == 0) null else (beats.toDouble() / seconds).roundToInt()

    fun add(bpm: Int, forSec: Int, zone2Upper: Int) = HeartTotals(
        seconds + forSec, beats + bpm.toLong() * forSec, maxOf(max, bpm), aboveSec + if (bpm > zone2Upper) forSec else 0,
    )

    /** Kalau band cuma terbaca sebentar, rata-ratanya tidak mewakili seluruh ride. */
    fun covers(rideMs: Long): Boolean = seconds >= MIN_SEC && seconds * 1000L >= rideMs * MIN_SHARE

    private companion object {
        const val MIN_SEC = 60
        const val MIN_SHARE = 0.8
    }
}

/** Memberi tahu kalau detak jantung lama di atas batas Zone 2. Tanjakan pendek tidak dihitung. */
class ZoneGuard {
    private var aboveSince: Long? = null
    private var alertedAt: Long? = null

    fun shouldAlert(bpm: Int, upper: Int, at: Long): Boolean {
        val since = aboveSince
        when {
            bpm <= upper - SLACK_BPM -> aboveSince = null
            since == null && bpm > upper -> aboveSince = at
        }
        val start = aboveSince ?: return false
        if (bpm <= upper || at - start < HOLD_MS) return false
        if (alertedAt?.let { at - it < AGAIN_MS } == true) return false
        alertedAt = at
        return true
    }

    /** Angka yang terputus lama tidak boleh dianggap terus di atas batas. */
    fun lost() { aboveSince = null }

    companion object {
        const val HOLD_MS = 3 * 60_000L
        const val AGAIN_MS = 10 * 60_000L
        private const val SLACK_BPM = 3
    }
}
