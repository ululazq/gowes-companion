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
import kotlinx.coroutines.flow.Flow

@Dao
interface ChecklistDao {
    @Query("SELECT * FROM checklist_items ORDER BY id")
    fun observeAll(): Flow<List<ChecklistItem>>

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
    suspend fun deleteFinished(id: Long)
}

@Dao
interface ServiceDao {
    @Query("SELECT * FROM service_parts ORDER BY id")
    fun observeAll(): Flow<List<ServicePart>>

    @Upsert
    suspend fun save(part: ServicePart)

    @Delete
    suspend fun delete(part: ServicePart)
}

@Dao
interface RouteDao {
    @Query("SELECT * FROM routes ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<SavedRoute>>

    @Query("SELECT * FROM routes WHERE id = :id")
    fun observe(id: Long): Flow<SavedRoute?>

    @Insert
    suspend fun insert(route: SavedRoute): Long

    @Query("DELETE FROM routes WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(
    entities = [ChecklistItem::class, DayConditions::class, Ride::class, ServicePart::class, SavedRoute::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun checklistDao(): ChecklistDao
    abstract fun conditionsDao(): ConditionsDao
    abstract fun rideDao(): RideDao
    abstract fun serviceDao(): ServiceDao
    abstract fun routeDao(): RouteDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "gowes.db")
                .addCallback(SeedDefaults)
                .addMigrations(AddServiceAndRoutes)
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
}

private fun seedServiceParts(db: SupportSQLiteDatabase) = DefaultServiceParts.items.forEach { part ->
    db.execSQL("INSERT INTO service_parts (name, intervalKm) VALUES (?, ?)", arrayOf<Any?>(part.name, part.intervalKm))
}
