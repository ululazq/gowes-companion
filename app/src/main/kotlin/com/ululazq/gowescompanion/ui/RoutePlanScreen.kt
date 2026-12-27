package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Download
import com.ululazq.gowescompanion.data.SavedRoute
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.domain.BigClimb
import com.ululazq.gowescompanion.domain.CoachRide
import com.ululazq.gowescompanion.domain.Elevation
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.GuideRoute
import com.ululazq.gowescompanion.domain.HourForecast
import com.ululazq.gowescompanion.domain.LongRide
import com.ululazq.gowescompanion.domain.Outlook
import com.ululazq.gowescompanion.domain.PlanDay
import com.ululazq.gowescompanion.domain.PlanInput
import com.ululazq.gowescompanion.domain.PlanStop
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.RidePlan
import com.ululazq.gowescompanion.domain.RidePlanner
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.domain.RouteSpot
import com.ululazq.gowescompanion.domain.RouteSpots
import com.ululazq.gowescompanion.domain.SpotKind
import com.ululazq.gowescompanion.domain.Town
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val DAY_STEP_KM = 10
private const val DEFAULT_DAY_KM = 80
private val UsualDayKm = 50..200
private val SpeedKmh = 10..40

/** [spots] null kalau data singgah belum diunduh. */
private class RouteShape(val saved: SavedRoute, val guide: GuideRoute?, val spots: List<RouteSpot>?, val towns: List<Town>) {
    val heights = Elevation.decode(saved.heights)
    val climbs = Elevation.climbs(heights)
    val repairGapKm = spots?.let { all -> RouteSpots.summary(all, guide?.lengthM ?: 0.0).first { it.kind == SpotKind.BENGKEL }.longestGapKm }
}

data class RoutePlanUi(
    val route: SavedRoute, val plan: RidePlan?, val settings: Settings, val dayKm: Int, val date: LocalDate,
    val heights: List<Int>, val climbs: List<BigClimb>, val hasSpots: Boolean, val repairGapKm: Double?, val rain: Rain?,
    val line: List<GeoPoint>, val stops: List<MapStop>,
)

/** Rencana ride untuk rute [id]. [date] null berarti jam start berikutnya. Berisi null kalau rutenya sudah dihapus. */
fun ridePlan(container: AppContainer, id: Long, date: Flow<LocalDate?>): Flow<RoutePlanUi?> {
    val shape = combine(
        container.routes.observe(id), container.offline.files.filterNotNull().map { it.spots }.distinctUntilChanged(),
    ) { saved, _ ->
        saved ?: return@combine null
        val points = RouteMath.decode(saved.line.ifEmpty { saved.points })
        val guide = if (points.size < 2) null else GuideRoute(points, emptyList())
        RouteShape(saved, guide, guide?.let { container.offline.spotsAlong(it, RouteSpots::detour) }, guide?.let { container.offline.townsNear(it) }.orEmpty())
    }
    return combine(
        shape, container.settings.settings, container.rides.observeFinished(), date, container.autoConditions.hours,
    ) { shape, s, rides, picked, hours ->
        shape ?: return@combine null
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now()
        val day = picked ?: now.toLocalDate().let { if (it.atTime(s.startTime).isAfter(now)) it else it.plusDays(1) }
        val dayKm = s.dayKm ?: usualDayKm(rides.mapNotNull { it.toCoachRide(zone) }, now.toLocalDate())
        val plan = shape.guide?.let {
            RidePlanner.plan(
                PlanInput(
                    it, shape.saved.distanceKm, shape.saved.climbs, shape.saved.gainM, s.speedKmh, day.atTime(s.startTime), dayKm,
                    LocalTime.of(s.dayEndHour, 0), shape.spots, shape.towns, zone,
                ),
            )
        }
        RoutePlanUi(
            shape.saved, plan, s, dayKm, day, shape.heights, shape.climbs, shape.spots != null, shape.repairGapKm,
            plan?.let { rainOn(it.days.first(), shape.guide, s, hours, zone) },
            shape.guide?.points.orEmpty(), if (plan == null) emptyList() else plan.stopsOn(shape.guide),
        )
    }.flowOn(Dispatchers.Default)
}

private fun RidePlan.stopsOn(route: GuideRoute): List<MapStop> = days.flatMapIndexed { i, day ->
    val stops = day.stops.map { MapStop(it.at, it.title(), it.place(), it.spot?.spot?.point ?: route.pointAt(it.km * 1000), sleep = false, day = i + 1) }
    if (i == days.lastIndex) stops
    else stops + MapStop(day.end, "Menginap", day.lodging(), day.sleep?.spot?.point ?: route.pointAt(day.toKm * 1000), sleep = true, day = i + 1)
}

private fun usualDayKm(rides: List<CoachRide>, today: LocalDate): Int =
    LongRide.longestKm(rides, today)?.let { (it / DAY_STEP_KM).toInt() * DAY_STEP_KM }?.coerceIn(UsualDayKm) ?: DEFAULT_DAY_KM

/** Hanya untuk hari pertama di sekitar kota pilihan user, karena prakiraan kota lain tidak diambil. */
private fun rainOn(day: PlanDay, route: GuideRoute?, s: Settings, hours: List<HourForecast>, zone: ZoneId): Rain? {
    if (route == null || !s.place.near(route.points.first())) return null
    fun millis(at: LocalDateTime) = at.atZone(zone).toInstant().toEpochMilli()
    return Outlook.of(hours, millis(day.start), millis(day.end))?.rain
}

class RoutePlanViewModel(id: Long, private val container: AppContainer) : ViewModel() {
    private val date = MutableStateFlow<LocalDate?>(null)
    val download = container.offline.download
    val ui = ridePlan(container, id, date).loadableIn(this)

    init {
        viewModelScope.launch { container.offline.refresh() }
    }

    fun setDate(day: LocalDate) { date.value = day }
    fun update(transform: (Settings) -> Settings) { viewModelScope.launch { container.settings.update(transform) } }
    fun downloadSpots() = container.offline.downloadSpots()
}

@Composable
fun RoutePlanScreen(id: Long, onBack: () -> Unit, onMap: (LocalDate) -> Unit) {
    val viewModel = appViewModel { RoutePlanViewModel(id, it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    var editTime by rememberSaveable { mutableStateOf(false) }
    var editDate by rememberSaveable { mutableStateOf(false) }
    AppScaffold("Rencana ride", onBack = onBack) { padding ->
        LoadableContent(state, padding) { ui ->
            val plan = ui?.plan
            if (ui == null) CenterMessage("Rute ini sudah dihapus.", padding)
            else ScreenColumn(padding) {
                if (plan == null) {
                    Text(ui.route.name, style = MaterialTheme.typography.titleLarge)
                    BodyText("Rute ini terlalu pendek untuk direncanakan.")
                } else {
                    PlanHeader(ui, plan)
                    GroupCard { LinkRow("Lihat di peta", "Rute dan ${ui.stops.size} tempat berhenti", { onMap(ui.date) }) }
                    PlanSettings(ui, plan, viewModel::update, onDate = { editDate = true }, onTime = { editTime = true })
                    Climbs(ui)
                    if (!ui.hasSpots) MissingSpots(download, viewModel::downloadSpots)
                    plan.days.forEachIndexed { i, day -> DayPlan(i, day, plan.days.size) }
                    ToBring(ui, plan)
                    PlanMethod(ui)
                }
            }
        }
    }
    val ready = (state as? Loadable.Ready)?.data
    if (editTime && ready != null) {
        TimeDialog(
            "Jam start", ready.settings.startTime,
            onConfirm = { time -> viewModel.update { it.copy(startTime = time) }; editTime = false },
            onDismiss = { editTime = false },
        )
    }
    if (editDate && ready != null) {
        DateDialog(
            ready.date, first = LocalDate.now(), canClear = false,
            onConfirm = { it?.let(viewModel::setDate); editDate = false }, onDismiss = { editDate = false },
        )
    }
}

@Composable
private fun PlanHeader(ui: RoutePlanUi, plan: RidePlan) {
    val days = plan.days.size
    InfoCard {
        Text(ui.route.name, style = MaterialTheme.typography.titleMedium)
        Text(
            if (days == 1) "Sampai jam ${formatClock(plan.end.toLocalTime())}" else "$days hari perjalanan",
            style = MaterialTheme.typography.headlineSmall,
        )
        BodyText(
            if (days == 1) "Berangkat ${formatDay(ui.date)} jam ${formatClock(plan.start.toLocalTime())}."
            else "Berangkat ${formatDay(ui.date)} jam ${formatClock(plan.start.toLocalTime())}, sampai ${formatDay(plan.end.toLocalDate())} jam ${formatClock(plan.end.toLocalTime())}.",
        )
    }
    StatRow {
        Stat("Jarak", formatKm(ui.route.distanceKm), Modifier.weight(1f), unit = "km")
        Stat("Total tanjakan", ui.route.gainM?.toString() ?: "-", Modifier.weight(1f), unit = ui.route.gainM?.let { "m" })
        Stat("Titik tertinggi", ui.route.highestM?.toString() ?: "-", Modifier.weight(1f), unit = ui.route.highestM?.let { "m" })
    }
    val stopped = plan.days.sumOf { day -> day.stops.sumOf { it.minutes } }
    Text("${formatMinutes(plan.movingMin)} di atas sepeda", style = MaterialTheme.typography.titleMedium)
    if (stopped > 0) BodyText("Ditambah ${formatMinutes(stopped)} untuk istirahat, sholat, dan makan.")
}

@Composable
private fun PlanSettings(ui: RoutePlanUi, plan: RidePlan, onUpdate: ((Settings) -> Settings) -> Unit, onDate: () -> Unit, onTime: () -> Unit) {
    val s = ui.settings
    GroupCard {
        LinkRow("Tanggal", formatLongDate(ui.date), onDate)
        RowDivider()
        LinkRow("Jam start", formatClock(s.startTime), onTime)
    }
    val speed = s.speedKmh.roundToInt()
    val daily = if (plan.days.size > 1) ", sekitar ${ui.dayKm} km sehari" else ""
    MoreInfo("${formatNumber(s.speedKmh)} km/jam di jalan datar$daily") {
        StepperRow(
            "Kecepatan", "$speed", "kecepatan", detail = "Km/jam di jalan datar",
            onMinus = { onUpdate { it.copy(speedKmh = (speed - 1).toDouble()) } },
            onPlus = { onUpdate { it.copy(speedKmh = (speed + 1).toDouble()) } },
            canMinus = speed > SpeedKmh.first, canPlus = speed < SpeedKmh.last,
        )
        StepperRow(
            "Jarak sehari", "${ui.dayKm}", "jarak sehari", detail = "Km, kalau perlu beberapa hari",
            onMinus = { onUpdate { it.copy(dayKm = (ui.dayKm - DAY_STEP_KM).coerceIn(RidePlanner.DAY_KM)) } },
            onPlus = { onUpdate { it.copy(dayKm = (ui.dayKm + DAY_STEP_KM).coerceIn(RidePlanner.DAY_KM)) } },
            canMinus = ui.dayKm > RidePlanner.DAY_KM.first, canPlus = ui.dayKm < RidePlanner.DAY_KM.last,
        )
        StepperRow(
            "Berhenti paling lambat", "${s.dayEndHour}.00", "jam berhenti", detail = "Kalau perlu beberapa hari",
            onMinus = { onUpdate { it.copy(dayEndHour = (it.dayEndHour - 1).coerceIn(RidePlanner.DAY_END_HOUR)) } },
            onPlus = { onUpdate { it.copy(dayEndHour = (it.dayEndHour + 1).coerceIn(RidePlanner.DAY_END_HOUR)) } },
            canMinus = s.dayEndHour > RidePlanner.DAY_END_HOUR.first, canPlus = s.dayEndHour < RidePlanner.DAY_END_HOUR.last,
        )
    }
}

@Composable
private fun Climbs(ui: RoutePlanUi) {
    if (ui.heights.size < 2) {
        BodyText("Grafik ketinggian hanya ada untuk rute yang dibuat atau diimpor mulai versi 0.10.")
        return
    }
    SectionTitle("Elevasi")
    ElevationChart(ui.heights, ui.route.distanceKm, ui.route.highestM)
    val hardest = ui.climbs.sortedByDescending { it.gainM }.take(5).sortedBy { it.fromKm }
    if (hardest.isEmpty()) {
        BodyText("Tidak ada tanjakan panjang di rute ini.")
        return
    }
    val top = hardest.maxBy { it.gainM }
    MoreInfo("Tanjakan terberat di km ${formatKm(top.fromKm)}, naik ${top.gainM} m") {
        hardest.forEach {
            Text(
                "Km ${formatKm(it.fromKm)} sampai ${formatKm(it.toKm)}: naik ${it.gainM} m, rata-rata ${formatKm(it.grade)} persen",
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun MissingSpots(download: Download, onDownload: () -> Unit) {
    RouteStopsInfo(null, download, onDownload)
    BodyText("Tanpa data itu, jam istirahatnya tetap dihitung tetapi nama tempatnya kosong.")
}

@Composable
private fun DayPlan(index: Int, day: PlanDay, count: Int) {
    val date = formatDay(day.start.toLocalDate())
    SectionTitle(if (count == 1) "Jadwal" else "Hari ${index + 1}, $date")
    if (count > 1) {
        BodyText("Km ${day.fromKm.roundToInt()} sampai ${day.toKm.roundToInt()}, ${formatMinutes(day.movingMin)} di atas sepeda, naik ${day.gainM} m.")
    }
    GroupCard {
        PlanRow(day.start, "Berangkat", "Km ${day.fromKm.roundToInt()}")
        day.stops.forEach { stop ->
            RowDivider()
            PlanRow(stop.at, stop.title(), stop.place())
        }
        RowDivider()
        if (index == count - 1) PlanRow(day.end, "Sampai", listOfNotNull("Km ${day.toKm.roundToInt()}", day.town).joinToString(", "))
        else PlanRow(day.end, "Menginap", day.lodging())
    }
    BodyText("Bekal ${if (count == 1) "ride ini" else "hari ini"}: ${range("${day.carbs.minGram}", "${day.carbs.maxGram}")} g karbo dan ${range(liters(day.waterMinL), liters(day.waterMaxL))} liter air.")
    day.dry?.let {
        StatusText(
            Nada.PERINGATAN,
            "Km ${it.fromKm.roundToInt()} sampai ${it.toKm.roundToInt()} tidak ada minimarket atau tempat makan yang tercatat, sekitar ${formatMinutes(it.minutes)}. Isi bidon sebelum masuk ke sana.",
        )
    }
}

@Composable
internal fun PlanRow(at: LocalDateTime, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = Jarak.m, vertical = Jarak.sm),
        horizontalArrangement = Arrangement.spacedBy(Jarak.m),
    ) {
        Text(formatClock(at.toLocalTime()), Modifier.widthIn(min = 56.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            BodyText(detail)
        }
    }
}

private fun PlanStop.title(): String {
    val what = prayers.map { it.label } + listOfNotNull("makan".takeIf { meal })
    val name = if (what.isEmpty()) "Istirahat" else what.joinToString(" dan ")
    return "$name, ${if (minutes == 60) "1 jam" else "$minutes menit"}"
}

private fun PlanStop.place(): String {
    val where = "km ${km.roundToInt()}" + town?.let { ", $it" }.orEmpty()
    val spot = spot ?: return "${where.replaceFirstChar(Char::uppercase)}. Tidak ada tempat yang tercatat di sekitar sini."
    val eat = food?.let { ". Makan di ${it.spot.name}" }.orEmpty()
    val side = if (spot.left) "kiri" else "kanan"
    return "${spot.spot.name}, ${if (spot.roadside) "$side jalan" else "${spot.away()} di $side rute"}, $where$eat"
}

/** Dibulatkan ke 100 m, karena jaraknya lurus dan jalan ke sananya bisa lebih jauh. */
private fun RouteSpot.away(): String {
    val meters = (offM / 100).roundToInt() * 100
    return if (meters < 1000) "$meters m" else "${formatKm(meters / 1000.0)} km"
}

private fun PlanDay.lodging(): String {
    val where = "km ${toKm.roundToInt()}" + town?.let { ", $it" }.orEmpty()
    return sleep?.let { "${it.spot.name}, ${if (it.roadside) "" else "${it.away()} dari rute, "}$where. Pastikan dulu ada kamar." }
        ?: "${where.replaceFirstChar(Char::uppercase)}. Tidak ada penginapan yang tercatat di sekitar sini, jadi cari dulu sebelum berangkat."
}

private fun range(from: String, to: String) = if (from == to) from else "$from sampai $to"

private fun liters(value: Double) = formatKm((value * 2).roundToInt().coerceAtLeast(1) / 2.0)

@Composable
private fun ToBring(ui: RoutePlanUi, plan: RidePlan) {
    val days = plan.days.size
    val items = listOfNotNull(
        "Lampu depan dan belakang, karena ada bagian yang dilewati saat gelap.".takeIf { plan.days.any { it.dark } },
        when (ui.rain) {
            null, Rain.KERING -> null
            else -> "Jas hujan. Hari ${if (days == 1) "itu" else "pertama"} diperkirakan hujan di sekitar ${ui.settings.place.name}."
        },
        "Ban dalam cadangan, pompa, dan alat." + ui.repairGapKm?.takeIf { it >= 1 }?.let { " Jarak terjauh tanpa bengkel yang tercatat ${it.roundToInt()} km." }.orEmpty(),
        "Baju ganti, charger, dan powerbank untuk $days hari.".takeIf { days > 1 },
        "Powerbank, karena GPS menyala ${formatMinutes(plan.movingMin)}.".takeIf { days == 1 && plan.movingMin >= 300 },
    )
    SectionTitle("Yang perlu dibawa")
    InfoCard { items.forEach { Text(it, Modifier.padding(vertical = Jarak.xs), style = MaterialTheme.typography.titleMedium) } }
}

@Composable
private fun PlanMethod(ui: RoutePlanUi) {
    MoreInfo("Cara hitungnya") {
        BodyText("Kecepatannya dari pengaturanmu, dan tiap 100 m tanjakan dianggap 3 km datar. Lampu merah, macet, angin, dan cuaca belum dihitung.")
        BodyText("Istirahat 15 menit kira-kira tiap 90 menit gowes. Jarak tiap hari digeser sampai 25 km supaya berakhir di dekat penginapan. Sholat 20 menit di masjid terdekat setelah waktunya masuk, atau 1 jam kalau sekalian makan.")
        BodyText("Karbonya 40 sampai 60 g per jam, dan airnya setengah sampai tiga perempat liter per jam. Saat panas, minum lebih banyak.")
        if (ui.settings.dayKm == null) BodyText("Jarak sehari mengikuti ride terpanjangmu 30 hari terakhir, atau $DEFAULT_DAY_KM km kalau belum ada.")
        BodyText("Nama tempat dari OpenStreetMap, paling jauh 500 m dari rute, atau 5 km untuk penginapan. Jaraknya garis lurus. Jam buka dan kamar kosong tidak diketahui.")
    }
}
