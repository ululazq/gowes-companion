package com.ululazq.gowescompanion.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.RideTrace
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.domain.TracePoint
import kotlinx.coroutines.flow.Flow

@Dao
interface ChecklistDao {
    @Query("SELECT * FROM checklist_items ORDER BY id")
    fun observeAll(): Flow<List<ChecklistItem>>

    @Query("SELECT * FROM checklist_items")
    suspend fun getAll(): List<ChecklistItem>

    @Insert
    suspend fun insert(items: List<ChecklistItem>)

    @Update
    suspend fun update(item: ChecklistItem)

    @Delete
    suspend fun delete(item: ChecklistItem)

    @Query("UPDATE checklist_items SET checked = 0")
    suspend fun uncheckAll()

    @Query("DELETE FROM checklist_items WHERE fromCalculator = 1")
    suspend fun deleteCalculatorItems()

    @Transaction
    suspend fun replaceCalculatorItems(items: List<ChecklistItem>) {
        deleteCalculatorItems()
        insert(items)
    }
}

@Dao
interface ConditionsDao {
    @Query("SELECT * FROM conditions WHERE date = :date")
    fun observe(date: String): Flow<DayConditions?>

    @Query("SELECT * FROM conditions ORDER BY date DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<DayConditions>>

    @Query("SELECT * FROM conditions")
    suspend fun getAll(): List<DayConditions>

    @Query("SELECT * FROM conditions WHERE date = :date")
    suspend fun get(date: String): DayConditions?

    @Upsert
    suspend fun save(conditions: DayConditions)

    /** Satu transaksi, supaya angka yang baru disimpan user tidak tertimpa prakiraan. */
    @Transaction
    suspend fun saveAuto(conditions: DayConditions) {
        val saved = get(conditions.date)
        if (saved == null || saved.isAuto) save(conditions)
    }

    @Query("DELETE FROM conditions WHERE date = :date")
    suspend fun delete(date: String)

    @Query("DELETE FROM conditions WHERE date = :date AND iqAir IS NULL AND weatherCom IS NULL")
    suspend fun deleteAuto(date: String)
}

@Dao
interface RideDao {
    @Query("SELECT * FROM rides WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1")
    fun observeActive(): Flow<Ride?>

    @Query("SELECT * FROM rides WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun getActive(): Ride?

    @Query("SELECT * FROM rides WHERE id = :id")
    fun observe(id: Long): Flow<Ride?>

    @Query("SELECT * FROM rides WHERE id = :id")
    suspend fun get(id: Long): Ride?

    @Query("SELECT * FROM rides WHERE endedAt IS NOT NULL ORDER BY startedAt DESC")
    fun observeFinished(): Flow<List<Ride>>

    @Query("SELECT * FROM rides WHERE endedAt IS NOT NULL ORDER BY startedAt")
    suspend fun getFinished(): List<Ride>

    @Query("SELECT * FROM rides")
    suspend fun getAll(): List<Ride>

    @Insert
    suspend fun insert(ride: Ride): Long

    @Update
    suspend fun update(ride: Ride)

    @Insert
    suspend fun insertAll(rides: List<Ride>)

    @Update
    suspend fun updateAll(rides: List<Ride>)

    @Transaction
    suspend fun applyImport(new: List<Ride>, changed: List<Ride>) {
        insertAll(new)
        updateAll(changed)
    }

    @Query("DELETE FROM rides WHERE id = :id AND endedAt IS NOT NULL")
    suspend fun deleteRide(id: Long): Int

    @Query("DELETE FROM ride_tracks WHERE rideId = :id")
    suspend fun deleteTrack(id: Long)

    @Query("DELETE FROM track_points WHERE rideId = :id")
    suspend fun deletePoints(id: Long)

    @Query("DELETE FROM guides WHERE rideId = :id")
    suspend fun deleteGuide(id: Long)

    @Query("DELETE FROM ride_traces WHERE rideId = :id")
    suspend fun deleteTrace(id: Long)

    @Query("DELETE FROM ride_hearts WHERE rideId = :id")
    suspend fun deleteHeart(id: Long)

    @Transaction
    suspend fun deleteFinished(id: Long) {
        if (deleteRide(id) == 0) return
        deleteTrace(id)
        deleteHeart(id)
        deleteTrack(id)
        deleteGuide(id)
        deletePoints(id)
    }
}

@Dao
interface TrackDao {
    @Query("SELECT * FROM ride_tracks WHERE rideId = :rideId")
    fun observe(rideId: Long): Flow<RideTrack?>

    @Query("SELECT * FROM ride_tracks WHERE rideId = :rideId")
    suspend fun get(rideId: Long): RideTrack?

    @Query("SELECT rideId, path FROM ride_tracks WHERE path != ''")
    fun observePaths(): Flow<List<RidePath>>

    @Query("SELECT * FROM ride_tracks")
    suspend fun getAll(): List<RideTrack>

    @Upsert
    suspend fun save(track: RideTrack)

    @Insert
    suspend fun addPoint(point: TrackPoint)

    @Query("SELECT * FROM track_points WHERE rideId = :rideId ORDER BY id")
    suspend fun points(rideId: Long): List<TrackPoint>

    @Query("DELETE FROM track_points WHERE rideId = :rideId")
    suspend fun deletePoints(rideId: Long)

    @Query("SELECT * FROM ride_traces WHERE rideId = :rideId")
    suspend fun trace(rideId: Long): RideTraceRow?

    @Query("SELECT EXISTS(SELECT 1 FROM ride_traces WHERE rideId = :rideId AND points != '')")
    fun observeHasTrace(rideId: Long): Flow<Boolean>

    @Query("SELECT * FROM ride_traces")
    suspend fun getAllTraces(): List<RideTraceRow>

    @Upsert
    suspend fun saveTrace(trace: RideTraceRow)

    /** [RideTrack.path] tidak ikut ditulis, supaya titik GPS yang telat datang tidak menghapus jalur yang sudah jadi. */
    @Transaction
    suspend fun step(track: RideTrack, point: TrackPoint?) {
        save(track.copy(path = get(track.rideId)?.path.orEmpty()))
        if (point != null) addPoint(point)
    }

    /** Ride yang dilanjutkan bisa ditutup lebih dari sekali, jadi titik baru disambung ke jalur lama. */
    @Transaction
    suspend fun close(rideId: Long): RideTrack? {
        val track = get(rideId) ?: return null
        val points = points(rideId)
        val path = RouteMath.decode(track.path) + points.map { GeoPoint(it.lat, it.lon) }
        val closed = track.copy(path = RouteMath.encode(RouteMath.thin(path)))
        save(closed)
        val timed = points.filter { it.at > 0 }.map { TracePoint(it.lat, it.lon, it.at, it.hr) }
        if (timed.isNotEmpty()) {
            val before = trace(rideId)?.points.orEmpty()
            saveTrace(RideTraceRow(rideId, RideTrace.encode(RideTrace.decode(before) + timed)))
        }
        deletePoints(rideId)
        return closed
    }
}

@Dao
interface HeartDao {
    @Query("SELECT * FROM ride_hearts WHERE rideId = :rideId")
    fun observe(rideId: Long): Flow<RideHeart?>

    @Query("SELECT * FROM ride_hearts WHERE rideId = :rideId")
    suspend fun get(rideId: Long): RideHeart?

    @Query("SELECT * FROM ride_hearts")
    suspend fun getAll(): List<RideHeart>

    @Upsert
    suspend fun save(heart: RideHeart)
}

@Dao
interface ServiceDao {
    @Query("SELECT * FROM service_parts ORDER BY id")
    fun observeAll(): Flow<List<ServicePart>>

    @Query("SELECT * FROM service_parts")
    suspend fun getAll(): List<ServicePart>

    @Upsert
    suspend fun save(part: ServicePart)

    @Delete
    suspend fun delete(part: ServicePart)
}

@Dao
interface RouteDao {
    @Query("SELECT * FROM routes ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<SavedRoute>>

    @Query("SELECT * FROM routes")
    suspend fun getAll(): List<SavedRoute>

    @Query("SELECT * FROM routes WHERE id = :id")
    fun observe(id: Long): Flow<SavedRoute?>

    @Query("SELECT * FROM routes WHERE id = :id")
    suspend fun get(id: Long): SavedRoute?

    @Insert
    suspend fun insert(route: SavedRoute): Long

    @Query("DELETE FROM routes WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface GuideDao {
    @Query("SELECT * FROM guides WHERE rideId = :rideId")
    suspend fun get(rideId: Long): Guide?

    @Query("SELECT name FROM guides WHERE rideId = :rideId")
    fun observeName(rideId: Long): Flow<String?>

    @Query("SELECT line FROM guides WHERE rideId = :rideId")
    fun observeLine(rideId: Long): Flow<String?>

    @Query("SELECT * FROM guides")
    suspend fun getAll(): List<Guide>

    @Upsert
    suspend fun save(guide: Guide)

    @Query("UPDATE guides SET alongM = :alongM WHERE rideId = :rideId")
    suspend fun setAlong(rideId: Long, alongM: Double)

    @Query("DELETE FROM guides WHERE rideId = :rideId")
    suspend fun delete(rideId: Long)

    @Query("DELETE FROM guides")
    suspend fun deleteAll()
}

@Database(
    entities = [
        ChecklistItem::class, DayConditions::class, Ride::class, ServicePart::class, SavedRoute::class, RideTrack::class,
        TrackPoint::class, Guide::class, RideTraceRow::class, RideHeart::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun checklistDao(): ChecklistDao
    abstract fun conditionsDao(): ConditionsDao
    abstract fun rideDao(): RideDao
    abstract fun serviceDao(): ServiceDao
    abstract fun routeDao(): RouteDao
    abstract fun trackDao(): TrackDao
    abstract fun guideDao(): GuideDao
    abstract fun heartDao(): HeartDao

    companion object {
        const val VERSION = 6

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "gowes.db")
                .addCallback(SeedDefaults)
                .addMigrations(AddServiceAndRoutes, AddTracksAndEffort, AddGuides, AddTracesAndHearts, AddHeights)
                .build()
    }

    /** Hanya jalan sekali saat database dibuat, jadi item bawaan yang dihapus user tidak muncul lagi. */
    private object SeedDefaults : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            DefaultChecklist.items.forEach { item ->
                db.execSQL(
                    "INSERT INTO checklist_items (category, name, note, required, checked, notOwned, fromCalculator) " +
                        "VALUES (?, ?, ?, ?, 0, ?, 0)",
                    arrayOf<Any?>(item.category.name, item.name, item.note, item.required.toInt(), item.notOwned.toInt()),
                )
            }
            seedServiceParts(db)
        }

        private fun Boolean.toInt() = if (this) 1 else 0
    }

    private object AddServiceAndRoutes : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE rides ADD COLUMN elevationM INTEGER")
            db.execSQL("ALTER TABLE rides ADD COLUMN source TEXT NOT NULL DEFAULT 'APP'")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS service_parts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "name TEXT NOT NULL, intervalKm INTEGER NOT NULL, lastDoneAt INTEGER)",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS routes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "name TEXT NOT NULL, importedAt INTEGER NOT NULL, distanceKm REAL NOT NULL, " +
                    "gainM INTEGER, highestM INTEGER, points TEXT NOT NULL)",
            )
            seedServiceParts(db)
        }
    }

    private object AddTracksAndEffort : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE rides ADD COLUMN effort INTEGER")
            db.execSQL("ALTER TABLE rides ADD COLUMN complaints TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE rides ADD COLUMN targets TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE routes ADD COLUMN profile TEXT NOT NULL DEFAULT ''")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS ride_tracks (rideId INTEGER NOT NULL, distanceKm REAL NOT NULL, " +
                    "movingMs INTEGER NOT NULL, gapKm REAL NOT NULL, firstAt INTEGER, seenAt INTEGER, anchorAt INTEGER, " +
                    "anchorLat REAL, anchorLon REAL, savedKm REAL NOT NULL, warnedKm REAL NOT NULL, " +
                    "warnedCot INTEGER NOT NULL, path TEXT NOT NULL, PRIMARY KEY(rideId))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS track_points (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "rideId INTEGER NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL)",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS index_track_points_rideId ON track_points (rideId)")
        }
    }

    private object AddGuides : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE routes ADD COLUMN line TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE routes ADD COLUMN turns TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE routes ADD COLUMN destLat REAL")
            db.execSQL("ALTER TABLE routes ADD COLUMN destLon REAL")
            db.execSQL("ALTER TABLE routes ADD COLUMN quiet INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS guides (rideId INTEGER NOT NULL, name TEXT NOT NULL, distanceKm REAL NOT NULL, " +
                    "line TEXT NOT NULL, turns TEXT NOT NULL, profile TEXT NOT NULL, destLat REAL, destLon REAL, " +
                    "quiet INTEGER NOT NULL, alongM REAL NOT NULL, PRIMARY KEY(rideId))",
            )
        }
    }

    private object AddTracesAndHearts : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE track_points ADD COLUMN at INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE track_points ADD COLUMN hr INTEGER")
            db.execSQL("ALTER TABLE routes ADD COLUMN rejoin INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE guides ADD COLUMN rejoin INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE TABLE IF NOT EXISTS ride_traces (rideId INTEGER NOT NULL, points TEXT NOT NULL, PRIMARY KEY(rideId))")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS ride_hearts (rideId INTEGER NOT NULL, seconds INTEGER NOT NULL, " +
                    "beats INTEGER NOT NULL, max INTEGER NOT NULL, aboveSec INTEGER NOT NULL, PRIMARY KEY(rideId))",
            )
        }
    }

    private object AddHeights : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE routes ADD COLUMN heights TEXT NOT NULL DEFAULT ''")
    }
}

private fun seedServiceParts(db: SupportSQLiteDatabase) = DefaultServiceParts.items.forEach { part ->
    db.execSQL("INSERT INTO service_parts (name, intervalKm) VALUES (?, ?)", arrayOf<Any?>(part.name, part.intervalKm))
}
