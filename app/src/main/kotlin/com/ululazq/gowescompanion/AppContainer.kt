package com.ululazq.gowescompanion

import android.app.Application
import android.content.Context
import com.ululazq.gowescompanion.data.AppDatabase
import com.ululazq.gowescompanion.data.AutoConditions
import com.ululazq.gowescompanion.data.Backups
import com.ululazq.gowescompanion.data.BikeRepository
import com.ululazq.gowescompanion.data.ChecklistRepository
import com.ululazq.gowescompanion.data.ConditionsRepository
import com.ululazq.gowescompanion.data.ForecastScheduler
import com.ululazq.gowescompanion.data.MapsLinks
import com.ululazq.gowescompanion.data.OfflineData
import com.ululazq.gowescompanion.data.OpenMeteo
import com.ululazq.gowescompanion.data.RideFiles
import com.ululazq.gowescompanion.data.RoadRouter
import com.ululazq.gowescompanion.data.RouteRepository
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.data.SpotSearch
import com.ululazq.gowescompanion.ride.BandProbe
import com.ululazq.gowescompanion.ride.CurrentPosition
import com.ululazq.gowescompanion.ride.GpsRecorder
import com.ululazq.gowescompanion.ride.HeartMonitor
import com.ululazq.gowescompanion.ride.Navigator
import com.ululazq.gowescompanion.ride.RideAlarm
import com.ululazq.gowescompanion.ride.RideController
import com.ululazq.gowescompanion.ride.RideNotifier
import com.ululazq.gowescompanion.ride.Speaker
import com.ululazq.gowescompanion.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val database = AppDatabase.create(context)

    /** Dipakai receiver notifikasi dan alarm, yang harus selesai walau tidak ada layar terbuka. */
    val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsRepository(context)
    val checklist = ChecklistRepository(database.checklistDao())
    val conditions = ConditionsRepository(database.conditionsDao())
    val openMeteo = OpenMeteo()
    val autoConditions = AutoConditions(context, settings, conditions, openMeteo, ForecastScheduler(context))
    val rides = database.rideDao()
    val tracks = database.trackDao()
    val bike = BikeRepository(rides, database.serviceDao(), settings)
    val routes = RouteRepository(context, database.routeDao())
    val rideFiles = RideFiles(context, rides, tracks)
    val backups = Backups(context, database, settings)
    val notifier = RideNotifier(context)
    val bandProbe = BandProbe(context, notifier)
    val offline = OfflineData(context, receiverScope)
    val router = RoadRouter(context, offline)
    val spots = SpotSearch()
    val mapsLinks = MapsLinks()
    val speaker = Speaker(context)
    val guides = database.guideDao()
    val navigator = Navigator(context, guides, settings, notifier, speaker, router, receiverScope)
    val hearts = database.heartDao()
    val heart = HeartMonitor(context, rides, hearts, settings, notifier)
    val gps = GpsRecorder(context, rides, tracks, settings, notifier, navigator, heart)
    val position = CurrentPosition(context, gps)
    val rideController = RideController(
        context, rides, settings, conditions, notifier, RideAlarm(context), tracks, gps, database.routeDao(), navigator,
        hearts,
    )
    val widget = WidgetUpdater(context, conditions, rides)
}

class GowesApp : Application() {
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.receiverScope.launch {
            container.notifier.createChannels(container.settings.settings.first().sound)
        }
        container.receiverScope.launch { container.widget.keepUpdated() }
        container.receiverScope.launch { container.autoConditions.keepUpdated() }
    }
}

val Context.container: AppContainer get() = (applicationContext as GowesApp).container
