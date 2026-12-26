package com.ululazq.gowescompanion.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import com.ululazq.gowescompanion.MainActivity
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.container
import com.ululazq.gowescompanion.data.ConditionsRepository
import com.ululazq.gowescompanion.data.DayConditions
import com.ululazq.gowescompanion.data.RideDao
import com.ululazq.gowescompanion.domain.Verdict
import com.ululazq.gowescompanion.ui.formatShortDate
import com.ululazq.gowescompanion.ui.summary
import com.ululazq.gowescompanion.ui.title
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class RideWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    private fun refresh(context: Context) {
        val pending = goAsync()
        val container = context.container
        container.receiverScope.launch {
            try {
                container.autoConditions.recompute()
                container.widget.update()
            } finally {
                pending.finish()
            }
        }
    }
}

class WidgetUpdater(
    private val context: Context,
    private val conditions: ConditionsRepository,
    private val rides: RideDao,
) {
    private val manager = AppWidgetManager.getInstance(context)
    private val provider = ComponentName(context, RideWidget::class.java)

    suspend fun keepUpdated() {
        combine(conditions.observeRecent(1), rides.observeActive().map { it != null }) { recent, running -> recent to running }
            .distinctUntilChanged()
            .collect { update() }
    }

    suspend fun update() {
        val ids = manager.getAppWidgetIds(provider)
        if (ids.isEmpty()) return
        val today = LocalDate.now()
        val views = render(today, conditions.observe(today).first(), rides.getActive() != null)
        manager.updateAppWidget(ids, views)
        refreshAtMidnight(today, ids)
    }

    private fun render(today: LocalDate, saved: DayConditions?, running: Boolean): RemoteViews {
        val look = Look.of(saved?.verdict)
        val day = formatShortDate(today)
        return RemoteViews(context.packageName, R.layout.widget_ride).apply {
            setInt(R.id.widget_verdict_block, "setBackgroundResource", look.background)
            setTextViewText(R.id.widget_verdict, saved?.verdict?.title ?: "Boleh gowes?")
            setTextViewText(
                R.id.widget_detail,
                if (saved == null) "AQI belum ada. $day" else "${saved.summary}. $day",
            )
            setTextColor(R.id.widget_verdict, context.getColor(look.text))
            setImageViewResource(R.id.widget_icon, look.icon)
            setInt(R.id.widget_icon, "setColorFilter", context.getColor(look.accent))
            setTextViewText(R.id.widget_start, if (running) "Buka ride" else "Mulai Ride")
            setOnClickPendingIntent(R.id.widget_verdict_block, openApp(start = false))
            setOnClickPendingIntent(R.id.widget_start, openApp(start = true))
        }
    }

    private fun openApp(start: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (start) intent.setAction(MainActivity.ACTION_START_RIDE)
        return PendingIntent.getActivity(
            context,
            if (start) 101 else 100,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** Putusan kemarin tidak boleh tertinggal. Alarm ini tidak membangunkan HP, cukup jalan saat layar dinyalakan. */
    private fun refreshAtMidnight(today: LocalDate, ids: IntArray) {
        val midnight = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = Intent(context, RideWidget::class.java)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        val pending = PendingIntent.getBroadcast(
            context, 102, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, midnight, MIDNIGHT_WINDOW_MS, pending)
    }

    private companion object {
        const val MIDNIGHT_WINDOW_MS = 10 * 60_000L
    }

    private enum class Look(
        @param:DrawableRes val background: Int,
        @param:DrawableRes val icon: Int,
        @param:ColorRes val accent: Int,
        @param:ColorRes val text: Int,
    ) {
        KOSONG(R.drawable.widget_kosong, R.drawable.ic_directions_bike, R.color.teks_kedua, R.color.teks),
        BOLEH(R.drawable.widget_boleh, R.drawable.ic_directions_bike, R.color.aksen, R.color.teks),
        SANTAI(R.drawable.widget_santai, R.drawable.ic_warning, R.color.peringatan, R.color.peringatan),
        JANGAN(R.drawable.widget_jangan, R.drawable.ic_block, R.color.bahaya, R.color.bahaya);

        companion object {
            fun of(verdict: Verdict?) = when (verdict) {
                null -> KOSONG
                Verdict.GAS, Verdict.GAS_HATI_HATI -> BOLEH
                Verdict.EASY_SPIN -> SANTAI
                Verdict.SKIP_AQI, Verdict.TUNDA_HUJAN -> JANGAN
            }
        }
    }
}
