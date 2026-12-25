package com.ululazq.gowescompanion.domain

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.math.roundToInt

enum class RideSource { APP, STRAVA }

/** Ride yang sudah selesai, dalam bentuk yang keluar masuk lewat file. */
data class RideLog(
    val startedAt: Long,
    val endedAt: Long,
    val distanceKm: Double? = null,
    val hrAvg: Int? = null,
    val hrMax: Int? = null,
    val elevationM: Int? = null,
    val eatCount: Int = 0,
    val drinkCount: Int = 0,
    val eatIgnored: Int = 0,
    val drinkIgnored: Int = 0,
    val verdict: Verdict? = null,
    val source: RideSource = RideSource.APP,
    val notes: String = "",
    val effort: Int? = null,
    val complaints: Set<Complaint> = emptySet(),
)

data class RideFile(val source: RideSource, val rides: List<RideLog>, val otherActivities: Int, val unreadable: Int)

object RideCsv {
    private val header = listOf(
        "mulai", "selesai", "durasi_menit", "jarak_km", "hr_rata", "hr_maks", "elevasi_m", "makan", "minum",
        "makan_diabaikan", "minum_diabaikan", "putusan", "sumber", "catatan", "capek", "keluhan",
    )

    /** Diawali BOM supaya Excel membaca hurufnya sebagai UTF-8. */
    fun write(rides: List<RideLog>, zone: ZoneId): String = buildString {
        append('\uFEFF')
        append(Csv.line(header))
        rides.sortedBy { it.startedAt }.forEach { r ->
            append(
                Csv.line(
                    listOf(
                        time(r.startedAt, zone), time(r.endedAt, zone), (r.endedAt - r.startedAt) / 60_000,
                        r.distanceKm, r.hrAvg, r.hrMax, r.elevationM, r.eatCount, r.drinkCount,
                        r.eatIgnored, r.drinkIgnored, r.verdict?.name, r.source.name, r.notes,
                        r.effort, Complaint.encode(r.complaints),
                    ),
                ),
            )
        }
    }

    /** Null berarti bukan CSV dari app ini dan bukan activities.csv Strava berbahasa Inggris. */
    fun read(text: String): RideFile? {
        val rows = Csv.parse(text)
        val columns = rows.firstOrNull()?.map { it.trim() } ?: return null
        val body = rows.drop(1)
        return when {
            columns.containsAll(listOf("mulai", "selesai", "jarak_km")) -> readOwn(columns, body)
            columns.containsAll(listOf("Activity Date", "Activity Type", "Elapsed Time")) -> readStrava(columns, body)
            else -> null
        }
    }

    private fun readOwn(columns: List<String>, rows: List<List<String>>): RideFile {
        val rides = rows.mapNotNull { row ->
            fun cell(name: String) = row.getOrNull(columns.indexOf(name))?.trim().orEmpty()
            val start = parseTime(cell("mulai"))
            val end = parseTime(cell("selesai"))
            if (start == null || end == null || end < start) return@mapNotNull null
            RideLog(
                startedAt = start,
                endedAt = end,
                distanceKm = cell("jarak_km").positive(),
                hrAvg = cell("hr_rata").toIntOrNull(),
                hrMax = cell("hr_maks").toIntOrNull(),
                elevationM = cell("elevasi_m").toIntOrNull(),
                eatCount = cell("makan").toIntOrNull() ?: 0,
                drinkCount = cell("minum").toIntOrNull() ?: 0,
                eatIgnored = cell("makan_diabaikan").toIntOrNull() ?: 0,
                drinkIgnored = cell("minum_diabaikan").toIntOrNull() ?: 0,
                verdict = Verdict.entries.find { it.name == cell("putusan") },
                source = RideSource.entries.find { it.name == cell("sumber") } ?: RideSource.APP,
                notes = cell("catatan"),
                effort = cell("capek").toIntOrNull()?.takeIf { it in 1..10 },
                complaints = Complaint.decode(cell("keluhan")),
            )
        }
        return RideFile(RideSource.APP, rides, otherActivities = 0, unreadable = rows.size - rides.size)
    }

    /** Strava menulis beberapa judul kolom dua kali. Yang kedua memakai satuan baku: jarak dalam meter. */
    private fun readStrava(columns: List<String>, rows: List<List<String>>): RideFile {
        val (cycling, others) = rows.partition { row ->
            val type = row.getOrNull(columns.indexOf("Activity Type")).orEmpty()
            type.contains("ride", ignoreCase = true) && !type.contains("virtual", ignoreCase = true)
        }
        val hasMeters = columns.count { it == "Distance" } > 1
        val rides = cycling.mapNotNull { row ->
            fun cell(name: String) = columns.indices
                .filter { columns[it] == name }
                .mapNotNull { row.getOrNull(it)?.trim()?.takeIf(String::isNotEmpty) }
                .lastOrNull().orEmpty()

            val start = parseStravaDate(cell("Activity Date"))
            val seconds = cell("Elapsed Time").positive()
            if (start == null || seconds == null) return@mapNotNull null
            val distance = if (hasMeters) {
                row.getOrNull(columns.lastIndexOf("Distance")).orEmpty().positive()?.div(1000)
            } else {
                cell("Distance").positive()
            }
            RideLog(
                startedAt = start,
                endedAt = start + (seconds * 1000).toLong(),
                distanceKm = distance?.let { (it * 100).roundToInt() / 100.0 }?.takeIf { it > 0 },
                hrAvg = cell("Average Heart Rate").positive()?.roundToInt(),
                hrMax = cell("Max Heart Rate").positive()?.roundToInt(),
                elevationM = cell("Elevation Gain").positive()?.roundToInt(),
                source = RideSource.STRAVA,
                notes = cell("Activity Name"),
            )
        }
        return RideFile(RideSource.STRAVA, rides, others.size, unreadable = cycling.size - rides.size)
    }

    private fun time(millis: Long, zone: ZoneId): String =
        DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(Instant.ofEpochSecond(millis / 1000).atZone(zone))

    private fun parseTime(text: String): Long? = try {
        OffsetDateTime.parse(text).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }

    private val stravaDates = listOf("MMM d, yyyy, h:mm:ss a", "d MMM yyyy, HH:mm:ss").map { pattern ->
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(pattern).toFormatter(Locale.ENGLISH)
    }

    /** Jam di ekspor Strava memakai UTC. */
    private fun parseStravaDate(text: String): Long? {
        val clean = text.replace(Regex("[\\s\\u00A0\\u202F]+"), " ").trim()
        return stravaDates.firstNotNullOfOrNull { format ->
            try {
                LocalDateTime.parse(clean, format).toInstant(ZoneOffset.UTC).toEpochMilli()
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    private fun String.positive(): Double? = replace(",", "").trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
}
