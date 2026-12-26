package com.ululazq.gowescompanion.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ululazq.gowescompanion.domain.CoachRide
import com.ululazq.gowescompanion.domain.Complaint
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.GuideLine
import com.ululazq.gowescompanion.domain.GuideRoute
import com.ululazq.gowescompanion.domain.HeartTotals
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.ReminderTimer
import com.ululazq.gowescompanion.domain.RideLog
import com.ululazq.gowescompanion.domain.RideSource
import com.ululazq.gowescompanion.domain.RideState
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.domain.TrackTotals
import com.ululazq.gowescompanion.domain.Verdict
import java.time.Instant
import java.time.ZoneId

enum class ChecklistGroup(val label: String) {
    BADAN("Badan"),
    SEPEDA("Sepeda"),
    BEKAL("Bekal"),
    TAS("Tas"),
    DARURAT("Darurat"),
}

@Entity(tableName = "checklist_items")
data class ChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: ChecklistGroup,
    val name: String,
    val note: String? = null,
    val required: Boolean = true,
    val checked: Boolean = false,
    /** Barang yang belum dimiliki tidak menahan status siap berangkat. */
    val notOwned: Boolean = false,
    val fromCalculator: Boolean = false,
)

/** Satu baris per hari. [date] memakai format ISO, misalnya 2026-01-09. */
@Entity(tableName = "conditions")
data class DayConditions(
    @PrimaryKey val date: String,
    val iqAir: Int?,
    val weatherCom: Int?,
    val aqi: Int,
    val rain: Rain,
    val verdict: Verdict,
)

/** Angka yang diisi user selalu punya minimal satu dari dua sumber ini. */
val DayConditions.isAuto: Boolean get() = iqAir == null && weatherCom == null

/** Sesi yang sedang berjalan dan log ride memakai tabel yang sama. [endedAt] null berarti masih berjalan. */
@Entity(tableName = "rides")
data class Ride(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long? = null,
    @Embedded(prefix = "eat_") val eat: ReminderTimer,
    @Embedded(prefix = "drink_") val drink: ReminderTimer,
    val cotLimitAt: Long? = null,
    val cotWarned: Boolean = false,
    val verdict: Verdict? = null,
    val distanceKm: Double? = null,
    val hrAvg: Int? = null,
    val hrMax: Int? = null,
    val notes: String = "",
    val elevationM: Int? = null,
    @ColumnInfo(defaultValue = "APP") val source: RideSource = RideSource.APP,
    /** Nilai capek 1 sampai 10. */
    val effort: Int? = null,
    /** Dibaca lewat [Complaint.decode]. */
    @ColumnInfo(defaultValue = "") val complaints: String = "",
    /** Target waktu yang berlaku saat ride dimulai, dibaca lewat Pacing.decode. */
    @ColumnInfo(defaultValue = "") val targets: String = "",
) {
    fun state() = RideState(startedAt, eat, drink, cotLimitAt, cotWarned)

    fun with(state: RideState) =
        copy(eat = state.eat, drink = state.drink, cotLimitAt = state.cotLimitAt, cotWarned = state.cotWarned)

    /** Hanya kolom yang masih kosong yang diisi. Catatan yang sudah ditulis user tidak pernah ditimpa. */
    fun filledWith(log: RideLog) = copy(
        distanceKm = distanceKm ?: log.distanceKm,
        hrAvg = hrAvg ?: log.hrAvg,
        hrMax = hrMax ?: log.hrMax,
        elevationM = elevationM ?: log.elevationM,
        notes = notes.ifBlank { log.notes },
        effort = effort ?: log.effort,
        complaints = complaints.ifBlank { Complaint.encode(log.complaints) },
    )

    fun toLog(endedAt: Long) = RideLog(
        startedAt, endedAt, distanceKm, hrAvg, hrMax, elevationM, eat.count, drink.count,
        eat.ignoredAt(endedAt), drink.ignoredAt(endedAt), verdict, source, notes,
        effort, Complaint.decode(complaints),
    )

    /** Null kalau masih berjalan atau jaraknya belum diisi. */
    fun toCoachRide(zone: ZoneId): CoachRide? {
        val end = endedAt ?: return null
        val minutes = (end - startedAt) / 60_000.0
        return CoachRide(
            date = Instant.ofEpochMilli(startedAt).atZone(zone).toLocalDate(),
            minutes = minutes,
            km = distanceKm?.takeIf { it > 0 && minutes > 0 } ?: return null,
            gainM = elevationM,
            hrAvg = hrAvg,
            eatCount = eat.count,
            eatIgnored = eat.ignoredAt(end),
            fromApp = source == RideSource.APP,
            effort = effort,
            complaints = Complaint.decode(complaints),
        )
    }

    companion object {
        fun from(log: RideLog) = Ride(
            startedAt = log.startedAt,
            endedAt = log.endedAt,
            eat = ReminderTimer(intervalMin = null, nextAt = null, count = log.eatCount, ignored = log.eatIgnored),
            drink = ReminderTimer(intervalMin = null, nextAt = null, count = log.drinkCount, ignored = log.drinkIgnored),
            verdict = log.verdict,
            distanceKm = log.distanceKm,
            hrAvg = log.hrAvg,
            hrMax = log.hrMax,
            notes = log.notes,
            elevationM = log.elevationM,
            source = log.source,
            effort = log.effort,
            complaints = Complaint.encode(log.complaints),
        )
    }
}

/** [lastDoneAt] null berarti belum pernah dicatat, jadi semua km di log ikut dihitung. */
@Entity(tableName = "service_parts")
data class ServicePart(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val intervalKm: Int,
    val lastDoneAt: Long? = null,
)

/**
 * [points] adalah jalur yang sudah diringkas untuk gambar peta. Jarak dan tanjakan dihitung dari file aslinya.
 * [line] lebih rapat, dipakai untuk memandu ride. Kosong untuk rute yang diimpor sebelum versi 0.7.
 */
@Entity(tableName = "routes")
data class SavedRoute(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val importedAt: Long,
    val distanceKm: Double,
    val gainM: Int?,
    val highestM: Int?,
    val points: String,
    /** Tanjakan terkumpul tiap km, dipisah koma. Kosong untuk rute tanpa ketinggian atau yang diimpor versi lama. */
    @ColumnInfo(defaultValue = "") val profile: String = "",
    @ColumnInfo(defaultValue = "") val line: String = "",
    /** Letak belok di [line], dibaca lewat GuideLine.decodeTurns. */
    @ColumnInfo(defaultValue = "") val turns: String = "",
    /** Hanya diisi untuk rute yang dihitung app ini, supaya bisa dihitung ulang kalau user keluar rute. */
    val destLat: Double? = null,
    val destLon: Double? = null,
    @ColumnInfo(defaultValue = "0") val quiet: Boolean = false,
    /** Rute lewat beberapa titik. Kalau user keluar rute, yang dicari jalan kembali ke garisnya, bukan langsung ke tujuan. */
    @ColumnInfo(defaultValue = "0") val rejoin: Boolean = false,
    /** Ketinggian tiap 200 m, dibaca lewat Elevation.decode. Kosong untuk rute dari sebelum versi 0.10. */
    @ColumnInfo(defaultValue = "") val heights: String = "",
) {
    val climbs: List<Int> get() = profile.split(',').mapNotNull { it.toIntOrNull() }
}

/**
 * Salinan rute yang sedang diikuti satu ride. Rute aslinya boleh dihapus, dan jalan pengganti saat keluar rute
 * tidak mengubah rute yang tersimpan.
 */
@Entity(tableName = "guides")
data class Guide(
    @PrimaryKey val rideId: Long,
    val name: String,
    val distanceKm: Double,
    val line: String,
    val turns: String,
    val profile: String,
    val destLat: Double?,
    val destLon: Double?,
    val quiet: Boolean,
    @ColumnInfo(defaultValue = "0") val rejoin: Boolean = false,
    /** Letak terakhir di rute, supaya jalan yang dilewati dua kali tidak tertukar setelah app hidup lagi. */
    val alongM: Double = 0.0,
) {
    val destination: GeoPoint? get() = if (destLat == null || destLon == null) null else GeoPoint(destLat, destLon)

    val climbs: List<Int> get() = profile.split(',').mapNotNull { it.toIntOrNull() }

    fun toRoute() = GuideRoute(RouteMath.decode(line), GuideLine.decodeTurns(turns), climbs, distanceKm)

    companion object {
        fun of(rideId: Long, route: SavedRoute) = Guide(
            rideId, route.name, route.distanceKm, route.line, route.turns, route.profile, route.destLat, route.destLon, route.quiet,
            route.rejoin,
        )
    }
}

/** Terpisah dari [Ride] karena berubah tiap beberapa detik. Layar dan pengingat tidak perlu ikut dihitung ulang. */
@Entity(tableName = "ride_tracks")
data class RideTrack(
    @PrimaryKey val rideId: Long,
    @Embedded val totals: TrackTotals = TrackTotals(),
    /** Jarak saat titik peta terakhir disimpan. */
    val savedKm: Double = 0.0,
    val warnedKm: Double = 0.0,
    val warnedCot: Boolean = false,
    /** Jalur yang sudah diringkas, diisi saat ride selesai. */
    val path: String = "",
)

/** Bentuk jalur satu ride, untuk gambar kecil di Riwayat. */
data class RidePath(val rideId: Long, val path: String)

/** Penampung jalur selama ride berjalan. Isinya dipindah ke [RideTrack.path] dan [RideTraceRow] lalu dihapus. */
@Entity(tableName = "track_points", indices = [Index("rideId")])
data class TrackPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rideId: Long,
    val lat: Double,
    val lon: Double,
    /** 0 untuk titik yang direkam sebelum versi 0.9, yang belum menyimpan jam. */
    @ColumnInfo(defaultValue = "0") val at: Long = 0,
    val hr: Int? = null,
)

/** Jalur dengan jam dan detak jantung untuk ekspor GPX, dibaca lewat RideTrace.decode. */
@Entity(tableName = "ride_traces")
data class RideTraceRow(@PrimaryKey val rideId: Long, val points: String)

/** Dari band yang menyiarkan detak jantung. Terpisah dari [Ride] karena berubah terus selama ride. */
@Entity(tableName = "ride_hearts")
data class RideHeart(@PrimaryKey val rideId: Long, @Embedded val totals: HeartTotals)
