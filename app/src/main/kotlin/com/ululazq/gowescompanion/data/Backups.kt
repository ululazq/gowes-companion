package com.ululazq.gowescompanion.data

import android.content.Context
import android.database.Cursor
import android.net.Uri
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ululazq.gowescompanion.domain.Backup
import com.ululazq.gowescompanion.domain.BackupJson
import com.ululazq.gowescompanion.domain.BackupTable
import java.io.FileNotFoundException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

sealed interface BackupReading {
    data class Ready(val backup: Backup) : BackupReading
    data object Unknown : BackupReading

    /** Dibuat versi app yang lebih baru, jadi ada kolom yang belum dikenal versi ini. */
    data object Newer : BackupReading
}

enum class RestoreResult { DONE, RIDE_ACTIVE, DAMAGED }

/** Seluruh isi app dalam satu file. Tabelnya disalin apa adanya, jadi kolom baru ikut tanpa mengubah kode ini. */
class Backups(private val context: Context, private val database: AppDatabase, private val settings: SettingsRepository) {

    /** Mengembalikan jumlah ride yang tersimpan. */
    suspend fun save(uri: Uri): Int = withContext(Dispatchers.IO) {
        val values = settings.dump()
        val backup = database.withTransaction {
            val db = database.openHelper.writableDatabase
            Backup(AppDatabase.VERSION, System.currentTimeMillis(), values, TABLES.mapValues { (_, query) -> db.query(query).use(::readAll) })
        }
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw FileNotFoundException(uri.toString())
        output.use { it.write(BackupJson.write(backup).toByteArray()) }
        backup.count("rides")
    }

    suspend fun read(uri: Uri): BackupReading = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
        val backup = BackupJson.read(input.use { it.readTextWithLimit() })
        when {
            backup == null || !backup.tables.keys.containsAll(REQUIRED) -> BackupReading.Unknown
            backup.schema > AppDatabase.VERSION -> BackupReading.Newer
            else -> BackupReading.Ready(backup)
        }
    }

    /** Mengganti semua data. Kalau ada satu saja yang tidak bisa dibaca app, tidak ada yang berubah. */
    suspend fun restore(backup: Backup): RestoreResult = withContext(Dispatchers.IO + NonCancellable) {
        try {
            settings.check(backup.settings)
            val replaced = database.withTransaction {
                if (database.rideDao().getActive() != null) return@withTransaction false
                val db = database.openHelper.writableDatabase
                db.execSQL("DELETE FROM track_points")
                db.execSQL("DELETE FROM guides")
                TABLES.keys.forEach { table ->
                    db.execSQL("DELETE FROM $table")
                    backup.tables[table]?.let { insertAll(db, table, it) }
                }
                readEverything()
                true
            }
            if (!replaced) return@withContext RestoreResult.RIDE_ACTIVE
            settings.replace(backup.settings)
            RestoreResult.DONE
        } catch (e: CancellationException) {
            throw e
        } catch (_: RuntimeException) {
            // File yang diubah manual bisa gagal dengan banyak cara, dan semuanya membatalkan transaksi
            RestoreResult.DAMAGED
        }
    }

    private fun insertAll(db: SupportSQLiteDatabase, table: String, data: BackupTable) {
        val known = db.query("SELECT * FROM $table LIMIT 0").use { it.columnNames.toSet() }
        val used = data.columns.indices.filter { data.columns[it] in known }
        val names = used.joinToString { data.columns[it] }
        val marks = used.joinToString { "?" }
        data.rows.forEach { row -> db.execSQL("INSERT INTO $table ($names) VALUES ($marks)", Array(used.size) { row[used[it]] }) }
    }

    /** Nilai yang tidak dikenal, misalnya nama putusan yang salah ketik, baru ketahuan saat Room membacanya. */
    private suspend fun readEverything() {
        database.checklistDao().getAll()
        database.conditionsDao().getAll()
        database.rideDao().getAll()
        database.serviceDao().getAll()
        database.routeDao().getAll()
        database.trackDao().getAll()
        database.trackDao().getAllTraces()
        database.heartDao().getAll()
    }

    private fun readAll(cursor: Cursor): BackupTable {
        val rows = buildList {
            while (cursor.moveToNext()) add(List(cursor.columnCount) { cursor.cell(it) })
        }
        return BackupTable(cursor.columnNames.toList(), rows)
    }

    private fun Cursor.cell(index: Int): Any? = when (getType(index)) {
        Cursor.FIELD_TYPE_INTEGER -> getLong(index)
        Cursor.FIELD_TYPE_FLOAT -> getDouble(index)
        Cursor.FIELD_TYPE_STRING -> getString(index)
        else -> null
    }

    private companion object {
        const val OF_FINISHED = "rideId IN (SELECT id FROM rides WHERE endedAt IS NOT NULL)"

        /** Ride yang masih berjalan tidak ikut, karena pengingatnya tidak bisa dipindahkan. */
        val TABLES = mapOf(
            "checklist_items" to "SELECT * FROM checklist_items",
            "conditions" to "SELECT * FROM conditions",
            "rides" to "SELECT * FROM rides WHERE endedAt IS NOT NULL",
            "service_parts" to "SELECT * FROM service_parts",
            "routes" to "SELECT * FROM routes",
            "ride_tracks" to "SELECT * FROM ride_tracks WHERE $OF_FINISHED",
            "ride_traces" to "SELECT * FROM ride_traces WHERE $OF_FINISHED",
            "ride_hearts" to "SELECT * FROM ride_hearts WHERE $OF_FINISHED",
        )
        val REQUIRED = setOf("checklist_items", "rides", "routes", "service_parts")
    }
}
