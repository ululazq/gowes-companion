package com.ululazq.gowescompanion.ui

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.Ride
import com.ululazq.gowescompanion.domain.OfflineRegion
import com.ululazq.gowescompanion.domain.Pacing
import com.ululazq.gowescompanion.domain.PrayerCot
import com.ululazq.gowescompanion.domain.ReminderTimer
import com.ululazq.gowescompanion.domain.RideEngine
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.ride.HeartStatus
import com.ululazq.gowescompanion.ride.HeartView
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal val ShortWindow = 600.dp

data class HeartUi(val view: HeartView, val avg: Int?, val zone2Upper: Int)

@OptIn(ExperimentalCoroutinesApi::class)
class RideViewModel(private val container: AppContainer) : ViewModel() {
    private val controller = container.rideController
    val ride = controller.active.loadableIn(this)

    private val track = controller.active.map { it?.id }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(null) else container.tracks.observe(id)
    }

    val gps = combine(container.settings.settings, container.gps.status, track) { s, status, track ->
        GpsUi(container.gps.exists(), s.gps, status, track?.totals)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GpsUi())

    private val heartTotals = controller.active.map { it?.id }.distinctUntilChanged().flatMapLatest { id ->
        if (id == null) flowOf(null) else container.hearts.observe(id)
    }

    /** Null kalau belum ada band yang disambungkan. */
    val heart = combine(container.settings.settings, container.heart.view, heartTotals) { s, view, heart ->
        s.heartAddress?.let { HeartUi(view, heart?.totals?.avg, s.zone2Upper) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Terisi kalau ride ini mengikuti rute, juga sebelum posisi pertamanya ketemu. */
    val routeName = controller.active.map { it?.id }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else container.guides.observeName(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val guide = container.navigator.view

    val offlineMap = container.offline.map.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val position = container.gps.position
    val line = controller.active.map { it?.id }.distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else container.guides.observeLine(id) }
        .distinctUntilChanged()
        .map { it?.let(RouteMath::decode).orEmpty() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ahead = rideAhead(container, line, track.map { it?.totals?.movingKmh })
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        openMap()
    }

    fun openMap() { viewModelScope.launch { container.offline.refresh() } }

    fun setGps(on: Boolean) { viewModelScope.launch { controller.setGps(on) } }
    fun stopGuide() { viewModelScope.launch { controller.stopGuide() } }

    fun ate() { viewModelScope.launch { controller.ate() } }
    fun drank() { viewModelScope.launch { controller.drank() } }
    fun finish() { viewModelScope.launch { controller.finish(notify = false) } }
}

/** [onEnded] juga dipanggil kalau ride diselesaikan dari notifikasi saat layar ini terbuka. */
@Composable
fun RideScreen(onBack: () -> Unit, onEnded: (Long) -> Unit, onOffline: () -> Unit) {
    val viewModel = appViewModel { RideViewModel(it) }
    val state by viewModel.ride.collectAsStateWithLifecycle()
    val gps by viewModel.gps.collectAsStateWithLifecycle()
    var lastId by rememberSaveable { mutableStateOf<Long?>(null) }
    val routeName by viewModel.routeName.collectAsStateWithLifecycle()
    val guide by viewModel.guide.collectAsStateWithLifecycle()
    val heart by viewModel.heart.collectAsStateWithLifecycle()
    val ahead by viewModel.ahead.collectAsStateWithLifecycle()
    var askFinish by rememberSaveable { mutableStateOf(false) }
    var askStopGuide by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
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

    val riding = (state as? Loadable.Ready)?.data != null
    AppScaffold(
        "Ride",
        onBack = onBack,
        actions = { if (riding) TextAction("Selesai", { askFinish = true }) },
        bottomBar = { if (riding) RideButtons(viewModel::ate, viewModel::drank) },
    ) { padding ->
        LoadableContent(state, padding) { ride ->
            if (ride != null) {
                val now by rememberNow()
                ScreenColumn(padding, spacing = Jarak.m) {
                    if (!rememberSystemStatus().notifications) {
                        AlertRow("Notifikasi mati, band tidak bergetar", context::openNotificationSettings)
                    }
                    if (routeName != null) GuideBlock(guide?.takeIf { it.rideId == ride.id }, gps, now)
                    if (gps.on && routeName != null) MapBlock(viewModel, onOffline)
                    EatRing(ride.eat, now, small = routeName != null, Modifier.align(Alignment.CenterHorizontally))
                    RideStatsGrid(ride, gps, now)
                    heart?.let { HeartBlock(it) }
                    if (routeName != null) ahead?.let { AheadBlock(it) }
                    GpsBlock(ride, gps, now, viewModel::setGps)
                    // Tanpa rute, waktu sampai ke titik berikutnya lebih penting daripada peta
                    if (gps.on && routeName == null) MapBlock(viewModel, onOffline)
                    RidePlan(ride, gps, now)
                    routeName?.let { name ->
                        Column {
                            SectionTitle("Mengikuti rute")
                            Text(name, Modifier.padding(vertical = Jarak.s), style = MaterialTheme.typography.titleMedium)
                            SecondaryButton("Berhenti ikuti rute", { askStopGuide = true })
                        }
                    }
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
    if (askStopGuide) {
        ConfirmDialog(
            title = "Berhenti ikuti rute?",
            text = "Petunjuk arahnya berhenti. Ride dan pengingat makan tetap jalan.",
            confirm = "Berhenti",
            onConfirm = { askStopGuide = false; viewModel.stopGuide() },
            onDismiss = { askStopGuide = false },
            dismiss = "Tetap ikuti",
        )
    }
}

/** Tertutup sejak awal, karena peta yang terus bergerak menghabiskan baterai. */
@Composable
private fun MapBlock(viewModel: RideViewModel, onOffline: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (!open) {
        SecondaryButton("Lihat peta", { open = true })
        return
    }
    val offline by viewModel.offlineMap.collectAsStateWithLifecycle()
    val position by viewModel.position.collectAsStateWithLifecycle()
    val line by viewModel.line.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.openMap() }
    val map = offline ?: return
    val at = position?.point ?: line.firstOrNull()
    val covered = at != null && map.covers(at.lat, at.lon)
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(covered) { view.bringIntoView() }
    if (at != null && covered) {
        val height = (windowSize().height * 0.38f).coerceIn(136.dp, 360.dp)
        RideMap(map, position, at, line, { open = false }, Modifier.fillMaxWidth().height(height).bringIntoViewRequester(view))
        return
    }
    val region = at?.let { OfflineRegion.of(it.lat, it.lon) }
    Column(Modifier.bringIntoViewRequester(view), verticalArrangement = Arrangement.spacedBy(Jarak.m)) {
        SecondaryButton("Tutup peta", { open = false })
        BodyText(
            when {
                at == null -> "Peta muncul begitu posisi GPS ketemu."
                region == null -> "Peta offline hanya ada untuk Indonesia."
                else -> "Peta ${region.title} belum ada di HP. Peta saat ride hanya memakai yang sudah diunduh, supaya posisimu tidak terkirim ke server peta."
            },
        )
        if (region != null) SecondaryButton("Unduh peta offline", onOffline)
    }
}

/** Selalu di bawah jempol, tidak ikut tergulir. */
@Composable
private fun RideButtons(onAte: () -> Unit, onDrank: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val type = MaterialTheme.typography
    val height = if (windowSize().height < ShortWindow) 72.dp else 112.dp
    val press = { action: () -> Unit -> haptics.performHapticFeedback(HapticFeedbackType.LongPress); action() }
    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(Jarak.m),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.widthIn(max = 640.dp).height(height), horizontalArrangement = Arrangement.spacedBy(Jarak.sm)) {
            Button({ press(onAte) }, Modifier.weight(1.5f).fillMaxHeight(), shape = MaterialTheme.shapes.large) {
                ButtonLabel("Sudah makan", type.headlineMedium)
            }
            OutlinedButton(
                { press(onDrank) },
                Modifier.weight(1f).fillMaxHeight(),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) {
                ButtonLabel("Sudah minum", type.titleLarge)
            }
        }
    }
}

@Composable
private fun ButtonLabel(text: String, style: TextStyle) = Text(
    text,
    style = style,
    textAlign = TextAlign.Center,
    maxLines = 2,
    autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = style.fontSize),
)

@Composable
internal fun windowSize(): DpSize {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { DpSize(size.width.toDp(), size.height.toDp()) }
}

/** Cincin yang berkurang sampai waktunya makan, lalu penuh dan amber sampai dijawab. [small] menyisakan angkanya saja. */
@Composable
private fun EatRing(eat: ReminderTimer, now: Long, small: Boolean, modifier: Modifier = Modifier) {
    val interval = eat.intervalMin
    val nextAt = eat.nextAt
    val type = MaterialTheme.typography
    if (interval == null || nextAt == null) {
        BodyText("Pengingat makan dimatikan di Pengaturan.")
        return
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val pending = eat.pendingSince != null
    val left = (nextAt - now).coerceIn(0L, interval * 60_000L)
    val part = if (pending) 1f else left / (interval * 60_000f)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val line = if (pending) Nada.PERINGATAN.color else MaterialTheme.colorScheme.onSurface
    val window = windowSize()
    val food = RideEngine.eatMessages[eat.turn % RideEngine.eatMessages.size].substringAfter(": ").replaceFirstChar(Char::uppercase)
    // Saat HP dimiringkan tidak ada tempat untuk cincin. Saat dipandu, tempatnya untuk arah.
    if (small || window.height < ShortWindow) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            RingText(if (pending) "Makan sekarang" else "Makan lagi", type.titleMedium, if (pending) line else muted)
            RingText(if (pending) food else formatCountdown(left), type.displayMedium)
        }
        return
    }
    val size = minOf(window.height * 0.42f, window.width * 0.76f).coerceIn(180.dp, 296.dp)
    Box(
        modifier
            .size(size)
            .drawBehind {
                val stroke = 14.dp.toPx()
                val area = Size(this.size.width - stroke, this.size.height - stroke)
                val corner = Offset(stroke / 2, stroke / 2)
                drawArc(track, 0f, 360f, useCenter = false, corner, area, style = Stroke(stroke))
                drawArc(line, -90f, 360f * part, useCenter = false, corner, area, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            .padding(size * 0.15f),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (pending) {
                Icon(painterResource(R.drawable.ic_lunch_dining), contentDescription = null, tint = line)
                RingText("Makan sekarang", type.titleLarge, line)
                RingText(food, type.headlineMedium, maxLines = 3)
                RingText("Berikutnya ${formatCountdown(left)}", type.titleMedium, muted)
            } else {
                RingText("Makan lagi", type.titleMedium, muted)
                RingText(formatCountdown(left), type.displayLarge)
                if (eat.count > 0) RingText("Sudah makan ${eat.count} kali", type.titleMedium, muted)
            }
        }
    }
}

@Composable
private fun RingText(text: String, style: TextStyle, color: Color = Color.Unspecified, maxLines: Int = 1) = Text(
    text,
    style = style,
    color = color,
    textAlign = TextAlign.Center,
    maxLines = maxLines,
    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize),
)

@Composable
private fun RideStatsGrid(ride: Ride, gps: GpsUi, now: Long) {
    val totals = gps.totals
    val measured = gps.on || totals != null
    val duration: @Composable RowScope.() -> Unit = {
        Stat("Durasi", formatStopwatch(now - ride.startedAt), Modifier.weight(1f))
    }
    if (!measured) {
        StatRow { duration(); DrinkStat(ride.drink, now) }
        return
    }
    StatRow {
        duration()
        Stat("Jarak", formatKm(totals?.distanceKm ?: 0.0), Modifier.weight(1f), unit = "km")
    }
    StatRow {
        val speed = totals?.movingKmh
        Stat("Rata-rata", speed?.let(::formatKm) ?: "-", Modifier.weight(1f), unit = speed?.let { "km/jam" })
        DrinkStat(ride.drink, now)
    }
}

@Composable
private fun RowScope.DrinkStat(drink: ReminderTimer, now: Long) {
    val nextAt = drink.nextAt
    when {
        nextAt == null -> Stat("Pengingat minum", "Mati", Modifier.weight(1f))
        drink.pendingSince != null ->
            StatusText(Nada.PERINGATAN, "Minum sekarang", Modifier.weight(1f), MaterialTheme.typography.titleLarge)
        else -> Stat("Minum lagi", formatCountdown(nextAt - now), Modifier.weight(1f))
    }
}

@Composable
private fun HeartBlock(heart: HeartUi) {
    val bpm = heart.view.bpm
    val high = bpm != null && bpm > heart.zone2Upper
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
        StatRow {
            Stat(
                "Detak jantung", bpm?.toString() ?: "-", Modifier.weight(1f), unit = bpm?.let { "bpm" },
                color = if (high) Nada.PERINGATAN.color else Color.Unspecified,
            )
            Stat("Rata-rata detak", heart.avg?.toString() ?: "-", Modifier.weight(1f), unit = heart.avg?.let { "bpm" })
        }
        when {
            high -> StatusText(Nada.PERINGATAN, "Di atas Zone 2 kamu, batasnya ${heart.zone2Upper} bpm.")
            heart.view.status == HeartStatus.READING || heart.view.status == HeartStatus.CONNECTED -> Unit
            heart.view.status == HeartStatus.NOT_ALLOWED -> BodyText("Band tidak terbaca karena izin Bluetooth belum ada.")
            heart.view.status == HeartStatus.BLUETOOTH_OFF -> BodyText("Band tidak terbaca karena Bluetooth HP mati.")
            else -> BodyText("Mencari band. Pastikan siaran detak jantungnya menyala.")
        }
    }
}

@Composable
private fun RidePlan(ride: Ride, gps: GpsUi, now: Long) {
    val points = remember(ride.targets) { Pacing.decode(ride.targets) }
    val planned = points.any { it.latestMin != null }
    if (planned && !gps.on) NextByTime(ride, points, now)
    ride.cotLimitAt?.let { CotLine(it, now) }
    if (planned) {
        val start = remember(ride.startedAt) { Instant.ofEpochMilli(ride.startedAt).atZone(ZoneId.systemDefault()).toLocalTime() }
        Column {
            SectionTitle("Target per titik")
            PaceRows(points, start, Modifier.padding(top = Jarak.s), doneKm = gps.totals?.distanceKm?.takeIf { gps.on })
        }
    }
}

@Composable
private fun CotLine(limitAt: Long, now: Long) {
    val turnBackAt = limitAt - PrayerCot.WARN_BEFORE_MIN * 60_000L
    val late = now >= turnBackAt
    val style = MaterialTheme.typography.titleMedium
    if (late) StatusText(Nada.PERINGATAN, "Mulai arah pulang. Finis paling lambat ${formatClock(limitAt)}.", style = style)
    else Text(
        "Arah pulang jam ${formatClock(turnBackAt)}, finis paling lambat ${formatClock(limitAt)}.",
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
