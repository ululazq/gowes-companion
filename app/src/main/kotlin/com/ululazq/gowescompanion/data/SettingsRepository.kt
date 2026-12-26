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
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.NextPrayer
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.Place
import com.ululazq.gowescompanion.domain.PrayerTimes
import com.ululazq.gowescompanion.domain.RidePlanner
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class Settings(
    val eatEnabled: Boolean = true,
    val eatIntervalMin: Int = 30,
    val drinkEnabled: Boolean = true,
    val drinkIntervalMin: Int = 15,
    val sound: Boolean = false,
    val autoConditions: Boolean = true,
    val place: Place = Place.JAKARTA,
    val autoPrayer: Boolean = true,
    /** Jam sholat yang diisi user, hanya dipakai kalau [autoPrayer] mati. */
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
    val goalKm: Double? = null,
    val goalGainM: Int? = null,
    val goalDate: LocalDate? = null,
    /** Batas waktu dari panitia event, kalau ada. */
    val goalLimitMin: Int? = null,
    /** Rute asal target di atas, supaya tanjakannya dibagi sesuai letaknya. Null kalau target diketik sendiri. */
    val goalRouteId: Long? = null,
    val splitKm: Int = 25,
    val restMin: Int = 10,
    /** Target waktu untuk ride berikutnya, dibaca lewat Pacing.decode. Dikosongkan begitu ride dimulai. */
    val rideTargets: String = "",
    val gps: Boolean = false,
    /** Rute yang dipandu di ride berikutnya. Dikosongkan begitu ride dimulai. */
    val rideRouteId: Long? = null,
    val guideVoice: Boolean = false,
    /** Band yang dibaca detak jantungnya selama ride. */
    val heartAddress: String? = null,
    val heartName: String? = null,
    val heartAlert: Boolean = true,
    /** Jarak terjauh sehari untuk rencana beberapa hari. Null berarti mengikuti ride terpanjang di log. */
    val dayKm: Int? = null,
    val dayEndHour: Int = 17,
) {
    val plannedMinutes: Int? get() = CarbCalculator.plannedMinutes(planDurationMin, planDistanceKm, speedKmh)

    fun nextPrayer(after: LocalDateTime): NextPrayer? =
        if (autoPrayer) PrayerTimes.next(after, place, ZoneId.systemDefault())
        else prayerTime?.let { NextPrayer(null, it) }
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

    suspend fun dump(): Map<String, Any> = store.data.first().asMap().entries.associate { (key, value) -> key.name to value }

    /** Melempar RuntimeException kalau ada isi yang tidak mungkin dibuat app ini. */
    fun check(values: Map<String, Any>) {
        val s = read(mutablePreferencesOf().apply { putAll(values) })
        require(s.eatIntervalMin in 5..120 && s.drinkIntervalMin in 5..120 && s.bufferMin in 0..180)
        require(s.speedKmh in 5.0..50.0 && s.hrRest in 20..240 && s.hrMax in 20..240 && s.zone2Upper in 20..240)
        require(s.place.latitude in -90.0..90.0 && s.place.longitude in -180.0..180.0)
        require(s.dayKm?.let { it in RidePlanner.DAY_KM } ?: true && s.dayEndHour in RidePlanner.DAY_END_HOUR)
        require(s.splitKm in Pacing.STEP_KM && s.restMin in Pacing.REST_MIN)
    }

    suspend fun replace(values: Map<String, Any>) {
        store.edit { prefs ->
            prefs.clear()
            prefs.putAll(values)
        }
    }

    private fun MutablePreferences.putAll(values: Map<String, Any>) = values.forEach { (name, value) ->
        when (value) {
            is Boolean -> this[booleanPreferencesKey(name)] = value
            is Int -> this[intPreferencesKey(name)] = value
            is Long -> this[longPreferencesKey(name)] = value
            is Double -> this[doublePreferencesKey(name)] = value
            is String -> this[stringPreferencesKey(name)] = value
        }
    }

    private fun read(p: Preferences): Settings {
        val d = Settings()
        return Settings(
            eatEnabled = p[Keys.eatEnabled] ?: d.eatEnabled,
            eatIntervalMin = p[Keys.eatInterval] ?: d.eatIntervalMin,
            drinkEnabled = p[Keys.drinkEnabled] ?: d.drinkEnabled,
            drinkIntervalMin = p[Keys.drinkInterval] ?: d.drinkIntervalMin,
            sound = p[Keys.sound] ?: d.sound,
            autoConditions = p[Keys.autoConditions] ?: d.autoConditions,
            place = readPlace(p) ?: d.place,
            autoPrayer = p[Keys.autoPrayer] ?: d.autoPrayer,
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
            goalKm = p[Keys.goalKm],
            goalGainM = p[Keys.goalGain],
            goalDate = p[Keys.goalDay]?.let(LocalDate::ofEpochDay),
            goalLimitMin = p[Keys.goalLimit],
            goalRouteId = p[Keys.goalRoute],
            splitKm = p[Keys.splitKm] ?: d.splitKm,
            restMin = p[Keys.restMin] ?: d.restMin,
            rideTargets = p[Keys.rideTargets] ?: d.rideTargets,
            gps = p[Keys.gps] ?: d.gps,
            rideRouteId = p[Keys.rideRoute],
            guideVoice = p[Keys.guideVoice] ?: d.guideVoice,
            heartAddress = p[Keys.heartAddress],
            heartName = p[Keys.heartName],
            heartAlert = p[Keys.heartAlert] ?: d.heartAlert,
            dayKm = p[Keys.dayKm],
            dayEndHour = p[Keys.dayEndHour] ?: d.dayEndHour,
        )
    }

    private fun readPlace(p: Preferences): Place? =
        Place(p[Keys.placeName] ?: return null, p[Keys.latitude] ?: return null, p[Keys.longitude] ?: return null)

    private fun write(p: MutablePreferences, s: Settings) {
        p[Keys.autoConditions] = s.autoConditions
        p[Keys.placeName] = s.place.name
        p[Keys.latitude] = s.place.latitude
        p[Keys.longitude] = s.place.longitude
        p[Keys.autoPrayer] = s.autoPrayer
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
        s.goalKm?.let { p[Keys.goalKm] = it } ?: p.remove(Keys.goalKm)
        s.goalGainM?.let { p[Keys.goalGain] = it } ?: p.remove(Keys.goalGain)
        s.goalDate?.let { p[Keys.goalDay] = it.toEpochDay() } ?: p.remove(Keys.goalDay)
        s.goalLimitMin?.let { p[Keys.goalLimit] = it } ?: p.remove(Keys.goalLimit)
        s.goalRouteId?.let { p[Keys.goalRoute] = it } ?: p.remove(Keys.goalRoute)
        p[Keys.splitKm] = s.splitKm
        p[Keys.restMin] = s.restMin
        p[Keys.rideTargets] = s.rideTargets
        p[Keys.gps] = s.gps
        s.rideRouteId?.let { p[Keys.rideRoute] = it } ?: p.remove(Keys.rideRoute)
        p[Keys.guideVoice] = s.guideVoice
        s.heartAddress?.let { p[Keys.heartAddress] = it } ?: p.remove(Keys.heartAddress)
        s.heartName?.let { p[Keys.heartName] = it } ?: p.remove(Keys.heartName)
        p[Keys.heartAlert] = s.heartAlert
        s.dayKm?.let { p[Keys.dayKm] = it } ?: p.remove(Keys.dayKm)
        p[Keys.dayEndHour] = s.dayEndHour
    }

    private fun minuteToTime(minute: Int) = LocalTime.of(minute / 60, minute % 60)
    private fun timeToMinute(time: LocalTime) = time.hour * 60 + time.minute

    private object Keys {
        val eatEnabled = booleanPreferencesKey("eat_enabled")
        val eatInterval = intPreferencesKey("eat_interval")
        val drinkEnabled = booleanPreferencesKey("drink_enabled")
        val drinkInterval = intPreferencesKey("drink_interval")
        val sound = booleanPreferencesKey("sound")
        val autoConditions = booleanPreferencesKey("auto_conditions")
        val placeName = stringPreferencesKey("place_name")
        val latitude = doublePreferencesKey("latitude")
        val longitude = doublePreferencesKey("longitude")
        val autoPrayer = booleanPreferencesKey("auto_prayer")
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
        val goalKm = doublePreferencesKey("goal_km")
        val goalGain = intPreferencesKey("goal_gain")
        val goalDay = longPreferencesKey("goal_day")
        val goalLimit = intPreferencesKey("goal_limit")
        val goalRoute = longPreferencesKey("goal_route")
        val splitKm = intPreferencesKey("split_km")
        val restMin = intPreferencesKey("rest_min")
        val rideTargets = stringPreferencesKey("ride_targets")
        val gps = booleanPreferencesKey("gps")
        val rideRoute = longPreferencesKey("ride_route")
        val guideVoice = booleanPreferencesKey("guide_voice")
        val heartAddress = stringPreferencesKey("heart_address")
        val heartName = stringPreferencesKey("heart_name")
        val heartAlert = booleanPreferencesKey("heart_alert")
        val dayKm = intPreferencesKey("day_km")
        val dayEndHour = intPreferencesKey("day_end_hour")
    }
}
