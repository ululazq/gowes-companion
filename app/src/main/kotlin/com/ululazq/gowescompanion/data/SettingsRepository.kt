package com.ululazq.gowescompanion.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ululazq.gowescompanion.domain.CarbCalculator
import java.io.IOException
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

data class Settings(
    val eatEnabled: Boolean = true,
    val eatIntervalMin: Int = 30,
    val drinkEnabled: Boolean = true,
    val drinkIntervalMin: Int = 15,
    val sound: Boolean = false,
    val prayerTime: LocalTime? = null,
    val startTime: LocalTime = LocalTime.of(5, 30),
    val bufferMin: Int = 45,
    val planDurationMin: Int? = 180,
    val planDistanceKm: Double? = null,
    val speedKmh: Double = 19.0,
    val hrRest: Int = 65,
    val hrMax: Int = 183,
    val zone2Upper: Int = 140,
    val showNotOwned: Boolean = true,
    val odometerKm: Double? = null,
    val odometerAt: Long? = null,
) {
    val plannedMinutes: Int? get() = CarbCalculator.plannedMinutes(planDurationMin, planDistanceKm, speedKmh)
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class SettingsRepository(context: Context) {
    private val store = context.applicationContext.dataStore

    val settings: Flow<Settings> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map(::read)

    suspend fun update(transform: (Settings) -> Settings) {
        store.edit { prefs -> write(prefs, transform(read(prefs))) }
    }

    private fun read(p: Preferences): Settings {
        val d = Settings()
        return Settings(
            eatEnabled = p[Keys.eatEnabled] ?: d.eatEnabled,
            eatIntervalMin = p[Keys.eatInterval] ?: d.eatIntervalMin,
            drinkEnabled = p[Keys.drinkEnabled] ?: d.drinkEnabled,
            drinkIntervalMin = p[Keys.drinkInterval] ?: d.drinkIntervalMin,
            sound = p[Keys.sound] ?: d.sound,
            prayerTime = p[Keys.prayerMinute]?.let(::minuteToTime),
            startTime = p[Keys.startMinute]?.let(::minuteToTime) ?: d.startTime,
            bufferMin = p[Keys.buffer] ?: d.bufferMin,
            // 0 menandai kolom yang sengaja dikosongkan user
            planDurationMin = (p[Keys.planDuration] ?: d.planDurationMin)?.takeIf { it > 0 },
            planDistanceKm = p[Keys.planDistance],
            speedKmh = p[Keys.speed] ?: d.speedKmh,
            hrRest = p[Keys.hrRest] ?: d.hrRest,
            hrMax = p[Keys.hrMax] ?: d.hrMax,
            zone2Upper = p[Keys.zone2Upper] ?: d.zone2Upper,
            showNotOwned = p[Keys.showNotOwned] ?: d.showNotOwned,
            odometerKm = p[Keys.odometerKm],
            odometerAt = p[Keys.odometerAt],
        )
    }

    private fun write(p: MutablePreferences, s: Settings) {
        p[Keys.eatEnabled] = s.eatEnabled
        p[Keys.eatInterval] = s.eatIntervalMin
        p[Keys.drinkEnabled] = s.drinkEnabled
        p[Keys.drinkInterval] = s.drinkIntervalMin
        p[Keys.sound] = s.sound
        s.prayerTime?.let { p[Keys.prayerMinute] = timeToMinute(it) } ?: p.remove(Keys.prayerMinute)
        p[Keys.startMinute] = timeToMinute(s.startTime)
        p[Keys.buffer] = s.bufferMin
        p[Keys.planDuration] = s.planDurationMin ?: 0
        s.planDistanceKm?.let { p[Keys.planDistance] = it } ?: p.remove(Keys.planDistance)
        p[Keys.speed] = s.speedKmh
        p[Keys.hrRest] = s.hrRest
        p[Keys.hrMax] = s.hrMax
        p[Keys.zone2Upper] = s.zone2Upper
        p[Keys.showNotOwned] = s.showNotOwned
        s.odometerKm?.let { p[Keys.odometerKm] = it } ?: p.remove(Keys.odometerKm)
        s.odometerAt?.let { p[Keys.odometerAt] = it } ?: p.remove(Keys.odometerAt)
    }

    private fun minuteToTime(minute: Int) = LocalTime.of(minute / 60, minute % 60)
    private fun timeToMinute(time: LocalTime) = time.hour * 60 + time.minute

    private object Keys {
        val eatEnabled = booleanPreferencesKey("eat_enabled")
        val eatInterval = intPreferencesKey("eat_interval")
        val drinkEnabled = booleanPreferencesKey("drink_enabled")
        val drinkInterval = intPreferencesKey("drink_interval")
        val sound = booleanPreferencesKey("sound")
        val prayerMinute = intPreferencesKey("prayer_minute")
        val startMinute = intPreferencesKey("start_minute")
        val buffer = intPreferencesKey("buffer")
        val planDuration = intPreferencesKey("plan_duration")
        val planDistance = doublePreferencesKey("plan_distance")
        val speed = doublePreferencesKey("speed")
        val hrRest = intPreferencesKey("hr_rest")
        val hrMax = intPreferencesKey("hr_max")
        val zone2Upper = intPreferencesKey("zone2_upper")
        val showNotOwned = booleanPreferencesKey("show_not_owned")
        val odometerKm = doublePreferencesKey("odometer_km")
        val odometerAt = longPreferencesKey("odometer_at")
    }
}
