package com.ululazq.gowescompanion.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.ReminderTimer
import com.ululazq.gowescompanion.domain.RideLog
import com.ululazq.gowescompanion.domain.RideSource
import com.ululazq.gowescompanion.domain.RideState
import com.ululazq.gowescompanion.domain.Verdict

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
    )

    fun toLog(endedAt: Long) = RideLog(
        startedAt, endedAt, distanceKm, hrAvg, hrMax, elevationM, eat.count, drink.count,
        eat.ignoredAt(endedAt), drink.ignoredAt(endedAt), verdict, source, notes,
    )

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

/** [points] adalah jalur yang sudah diringkas untuk gambar peta. Jarak dan tanjakan dihitung dari file aslinya. */
@Entity(tableName = "routes")
data class SavedRoute(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val importedAt: Long,
    val distanceKm: Double,
    val gainM: Int?,
    val highestM: Int?,
    val points: String,
)
