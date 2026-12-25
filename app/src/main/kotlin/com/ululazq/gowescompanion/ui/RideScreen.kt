package com.ululazq.gowescompanion.ui

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.PrayerCot
import com.ululazq.gowescompanion.domain.ReminderTimer
import com.ululazq.gowescompanion.domain.RideEngine
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RideViewModel(container: AppContainer) : ViewModel() {
    private val controller = container.rideController
    val ride = controller.active.loadableIn(this)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val track = controller.active.map { it?.id }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(null) else container.tracks.observe(id)
    }

    val gps = combine(container.settings.settings, container.gps.status, track) { s, status, track ->
        GpsUi(container.gps.exists(), s.gps, status, track?.totals)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GpsUi())

    fun setGps(on: Boolean) { viewModelScope.launch { controller.setGps(on) } }

    fun ate() { viewModelScope.launch { controller.ate() } }
    fun drank() { viewModelScope.launch { controller.drank() } }
    fun finish() { viewModelScope.launch { controller.finish(notify = false) } }
}

/** [onEnded] juga dipanggil kalau ride diselesaikan dari notifikasi saat layar ini terbuka. */
@Composable
fun RideScreen(onBack: () -> Unit, onEnded: (Long) -> Unit) {
    val viewModel = appViewModel { RideViewModel(it) }
    val state by viewModel.ride.collectAsStateWithLifecycle()
    val gps by viewModel.gps.collectAsStateWithLifecycle()
    var lastId by rememberSaveable { mutableStateOf<Long?>(null) }
    var askFinish by rememberSaveable { mutableStateOf(false) }
    ShowOverLockScreen()

    LaunchedEffect(state) {
        val ready = state as? Loadable.Ready ?: return@LaunchedEffect
        val ride = ready.data
        val ended = lastId
        when {
            ride != null -> lastId = ride.id
            ended != null -> onEnded(ended)
            else -> onBack()
        }
    }

    AppScaffold("Ride", onBack = onBack) { padding ->
        LoadableContent(state, padding) { ride ->
            if (ride != null) {
                val now by rememberNow()
                ScreenColumn(padding) {
                    RideContent(ride, now, viewModel::ate, viewModel::drank)
                    GpsBlock(ride, gps, now, viewModel::setGps)
                    RideEnd(ride, gps, now, onFinish = { askFinish = true })
                }
            }
        }
    }

    if (askFinish) {
        ConfirmDialog(
            title = "Selesai ride?",
            text = "Semua pengingat berhenti dan ride masuk ke riwayat.",
            confirm = "Selesai ride",
            onConfirm = { askFinish = false; viewModel.finish() },
            onDismiss = { askFinish = false },
            dismiss = "Lanjut gowes",
        )
    }
}

@Composable
private fun RideContent(ride: Ride, now: Long, onAte: () -> Unit, onDrank: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val type = MaterialTheme.typography
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(Jarak.m),
    ) {
        Text(
            formatStopwatch(now - ride.startedAt),
            Modifier.weight(1f),
            style = type.displaySmall,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = type.displaySmall.fontSize),
        )
        Text("Makan ${ride.eat.count} kali", style = type.titleMedium)
    }

    if (!rememberSystemStatus().notifications) {
        Text(
            "Notifikasi mati. Pengingat tidak sampai ke band.",
            style = type.bodyLarge,
            color = MaterialTheme.colorScheme.error,
        )
        SecondaryButton("Nyalakan notifikasi", onClick = context::openNotificationSettings)
    }

    EatBlock(ride.eat, now)
    PrimaryButton(
        "Sudah makan",
        onClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onAte() },
        minHeight = 128.dp,
    )

    Row(
        Modifier.fillMaxWidth().padding(top = Jarak.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Jarak.m),
    ) {
        Column(Modifier.weight(1f)) {
            val drinkAt = ride.drink.nextAt
            if (drinkAt == null) {
                Text("Pengingat minum mati", style = type.bodyLarge, color = muted)
            } else if (ride.drink.pendingSince != null) {
                Text("Minum sekarang", style = type.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Berikutnya ${formatCountdown(drinkAt - now)}", style = type.bodyLarge, color = muted)
            } else {
                Text("Minum berikutnya", style = type.bodyLarge, color = muted)
                Text(formatCountdown(drinkAt - now), style = type.displaySmall)
            }
        }
        SecondaryButton(
            "Sudah minum",
            onClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onDrank() },
            modifier = Modifier.weight(1f),
            minHeight = 80.dp,
        )
    }
}

@Composable
private fun RideEnd(ride: Ride, gps: GpsUi, now: Long, onFinish: () -> Unit) {
    val points = remember(ride.targets) { Pacing.decode(ride.targets) }
    val planned = points.any { it.latestMin != null }
    if (planned && !gps.on) NextByTime(ride, points, now)
    ride.cotLimitAt?.let { CotLine(it, now) }
    SecondaryButton("Selesai ride", onFinish, Modifier.padding(top = Jarak.m), minHeight = 64.dp)
    if (planned) {
        val start = remember(ride.startedAt) { Instant.ofEpochMilli(ride.startedAt).atZone(ZoneId.systemDefault()).toLocalTime() }
        Column {
            SectionTitle("Target per titik")
            PaceRows(points, start, doneKm = gps.totals?.distanceKm?.takeIf { gps.on })
        }
    }
}

@Composable
private fun EatBlock(eat: ReminderTimer, now: Long) {
    val interval = eat.intervalMin
    val nextAt = eat.nextAt
    val type = MaterialTheme.typography
    if (interval == null || nextAt == null) {
        Text("Pengingat makan dimatikan di Pengaturan.", style = type.bodyLarge)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        if (eat.pendingSince != null) {
            Surface(
                Modifier.fillMaxWidth().padding(bottom = Jarak.s),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(
                    RideEngine.eatMessages[eat.turn % RideEngine.eatMessages.size],
                    Modifier.padding(Jarak.m),
                    style = type.headlineMedium,
                )
            }
        }
        Text("Makan berikutnya", style = type.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            formatCountdown((nextAt - now).coerceAtMost(interval * 60_000L)),
            style = type.displayLarge,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 40.sp, maxFontSize = type.displayLarge.fontSize),
        )
        val dashes = interval.coerceAtMost(30)
        val left = ceil((nextAt - now).coerceAtLeast(0) / (interval * 60_000.0) * dashes).toInt()
        MarkaBar(left, dashes, "${minutesUntil(nextAt, now)} menit lagi waktunya makan", height = 24.dp)
    }
}

@Composable
private fun CotLine(limitAt: Long, now: Long) {
    val turnBackAt = limitAt - PrayerCot.WARN_BEFORE_MIN * 60_000L
    val late = now >= turnBackAt
    Text(
        if (late) "Mulai arah pulang. Finis paling lambat ${formatClock(limitAt)}."
        else "Arah pulang jam ${formatClock(turnBackAt)}, finis paling lambat ${formatClock(limitAt)}.",
        style = MaterialTheme.typography.titleSmall,
        color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun rememberNow(): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(1_000L - value % 1_000L)
            }
        }
    }
}

/** Tombol "Sudah makan" bisa ditekan tanpa membuka kunci HP di toptube bag. */
@Composable
private fun ShowOverLockScreen() {
    val activity = LocalActivity.current ?: return
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) return
    DisposableEffect(activity) {
        activity.setShowWhenLocked(true)
        onDispose { activity.setShowWhenLocked(false) }
    }
}
