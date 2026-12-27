package com.ululazq.gowescompanion.ui

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Download
import com.ululazq.gowescompanion.data.OfflineFiles
import com.ululazq.gowescompanion.data.RoadTile
import com.ululazq.gowescompanion.domain.OfflineRegion
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.KontrolNetral
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class OfflineViewModel(container: AppContainer) : ViewModel() {
    private val offline = container.offline
    val files = offline.files.filterNotNull().loadableIn(this)
    val download = offline.download

    init {
        viewModelScope.launch { offline.refresh() }
    }

    fun download(regions: Collection<OfflineRegion>, again: Boolean = false) = offline.download(regions, again)
    fun delete(region: OfflineRegion) { viewModelScope.launch { offline.delete(region) } }
    fun updateRoad(name: String) = offline.downloadRoads(setOf(name))
    fun deleteRoad(name: String) { viewModelScope.launch { offline.deleteRoad(name) } }
    fun downloadSpots() = offline.downloadSpots()
    fun deleteSpots() { viewModelScope.launch { offline.deleteSpots() } }
    fun cancel() = offline.cancel()
}

/** Daerah Indonesia per kotak 5 derajat. Batasnya garis bujur dan lintang, bukan batas provinsi. */
private val tileNames = mapOf(
    "E95_N0" to "Aceh dan Sumatera Utara",
    "E95_S5" to "Kepulauan Mentawai",
    "E100_N0" to "Riau dan sekitarnya",
    "E100_S5" to "Sumatera bagian tengah dan selatan",
    "E100_S10" to "Lampung bagian barat",
    "E105_N0" to "Natuna dan Kalimantan Barat bagian utara",
    "E105_S5" to "Bangka Belitung dan Kalimantan Barat",
    "E105_S10" to "Banten, Jakarta, Jawa Barat, sampai Pekalongan",
    "E110_N0" to "Kalimantan bagian utara",
    "E110_S5" to "Kalimantan Tengah dan Selatan",
    "E110_S10" to "Semarang, Yogyakarta, Jawa Timur, sampai Bali barat",
    "E115_N0" to "Kalimantan Utara dan Timur",
    "E115_S5" to "Kalimantan Timur dan Sulawesi Barat",
    "E115_S10" to "Bali, Lombok, Sumbawa, dan Makassar",
    "E120_N0" to "Sulawesi Utara dan Gorontalo",
    "E120_S5" to "Sulawesi Tengah dan Tenggara",
    "E120_S10" to "Flores dan sekitarnya",
    "E125_S5" to "Maluku",
)

@Composable
fun OfflineScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { OfflineViewModel(it) }
    val state by viewModel.files.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    AppScaffold("Peta offline", onBack = onBack, bottomBar = { DownloadBar(download, viewModel::cancel) }) { padding ->
        LoadableContent(state, padding) { files ->
            ScreenColumn(padding) {
                BodyText("Peta jalan dan data untuk membuat rute, disimpan di HP supaya bisa dipakai tanpa internet. Mencari nama tempat tetap butuh internet.")
                if (download !is Download.Running) DownloadAll(files, viewModel)
                Regions(files, download !is Download.Running, viewModel)
                Spots(files, download !is Download.Running, viewModel)
                OtherRoads(files, download !is Download.Running, viewModel)
            }
        }
    }
}

/** Tidak ikut tergulir, supaya tetap terlihat dari daerah paling bawah. */
@Composable
private fun DownloadBar(state: Download, onCancel: () -> Unit) {
    if (state is Download.Idle) return
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(Jarak.m),
            verticalArrangement = Arrangement.spacedBy(Jarak.s),
        ) {
            if (state is Download.Failed) {
                ErrorText(failureText(state.reason))
                return@Column
            }
            DownloadProgress(state)
            TextAction("Batal", onCancel, Modifier.align(Alignment.End))
        }
    }
}

@Composable
private fun DownloadAll(files: OfflineFiles, viewModel: OfflineViewModel) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val left = OfflineRegion.entries.filterNot(files::complete)
    if (left.isEmpty()) {
        StatusText(Nada.AMAN, "Semua daerah sudah ada di HP")
        return
    }
    val size = formatSize(files.leftMb(left))
    val metered = LocalContext.current.usesMobileData()
    if (metered) StatusText(Nada.PERINGATAN, "Sekarang kamu memakai kuota data")
    PrimaryButton(if (left.size == OfflineRegion.entries.size) "Unduh semua, sekitar $size" else "Unduh sisanya, sekitar $size", { asking = true })
    if (asking) {
        ConfirmDialog(
            title = "Unduh semua daerah?",
            text = "Sekitar $size untuk ${left.joinToString { it.title }}. " +
                (if (metered) "Sekarang kamu memakai kuota data. " else "") + "Kalau terputus, tinggal dilanjutkan.",
            confirm = "Unduh",
            onConfirm = { asking = false; viewModel.download(left) },
            onDismiss = { asking = false },
        )
    }
}

@Composable
private fun Regions(files: OfflineFiles, enabled: Boolean, viewModel: OfflineViewModel) {
    var deleting by rememberSaveable { mutableStateOf<OfflineRegion?>(null) }
    SectionTitle("Per daerah")
    GroupCard {
        OfflineRegion.entries.forEachIndexed { i, region ->
            if (i > 0) RowDivider()
            RegionRow(region, files, enabled, { viewModel.download(listOf(region), it) }, { deleting = region })
        }
    }
    deleting?.let { region ->
        ConfirmDialog(
            title = "Hapus ${region.title}?",
            text = "Peta dan data jalannya dihapus dari HP. Rute yang sudah kamu simpan tetap ada.",
            confirm = "Hapus",
            onConfirm = { deleting = null; viewModel.delete(region) },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun RegionRow(region: OfflineRegion, files: OfflineFiles, enabled: Boolean, onDownload: (Boolean) -> Unit, onDelete: () -> Unit) {
    val map = files.map(region)
    val started = map != null || region in files.partial
    val left = formatSize(files.leftMb(listOf(region)))
    ItemRow(
        title = region.title,
        detail = {
            when {
                map != null && files.complete(region) -> {
                    val roads = files.roads.filter { it.name in region.roads }.sumOf { it.bytes }
                    StatusText(Nada.AMAN, "Ada di HP, ${formatSize((map.bytes + roads) / 1e6)}, diunduh ${formatShortDate(localDateOf(map.savedAt))}")
                }
                started -> BodyText("Belum lengkap, kurang sekitar $left")
                else -> BodyText("Sekitar $left")
            }
        },
    ) {
        if (files.complete(region)) TextAction("Perbarui", { onDownload(true) }, enabled = enabled)
        else TextAction(if (started) "Lanjutkan" else "Unduh", { onDownload(false) }, enabled = enabled)
        if (started) TextAction("Hapus", onDelete, enabled = enabled)
    }
}

/** Perkiraan sebelum mengunduh, diukur Desember 2026. */
internal const val SPOTS_MB = 1.8

@Composable
private fun Spots(files: OfflineFiles, enabled: Boolean, viewModel: OfflineViewModel) {
    val saved = files.spots
    SectionTitle("Tempat singgah")
    GroupCard {
        ItemRow(
            title = "Minimarket, masjid, tempat makan, dan lainnya",
            detail = {
                if (saved == null) BodyText("Se-Indonesia, sekitar ${formatSize(SPOTS_MB)}")
                else StatusText(Nada.AMAN, "Ada di HP, ${formatSize(saved.bytes / 1e6)}, diunduh ${formatShortDate(localDateOf(saved.savedAt))}")
            },
        ) {
            TextAction(if (saved == null) "Unduh" else "Perbarui", viewModel::downloadSpots, enabled = enabled)
            if (saved != null) TextAction("Hapus", viewModel::deleteSpots, enabled = enabled)
        }
    }
}

/** Data jalan yang diunduh saat membuat rute, tanpa petanya. */
@Composable
private fun OtherRoads(files: OfflineFiles, enabled: Boolean, viewModel: OfflineViewModel) {
    val covered = files.maps.flatMap { it.region.roads }
    val others = files.roads.filter { it.name !in covered }
    if (others.isEmpty()) return
    SectionTitle("Data jalan tanpa peta")
    GroupCard {
        others.forEachIndexed { i, tile ->
            if (i > 0) RowDivider()
            RoadRow(tile, enabled, { viewModel.updateRoad(tile.name) }, { viewModel.deleteRoad(tile.name) })
        }
    }
}

@Composable
private fun RoadRow(tile: RoadTile, enabled: Boolean, onUpdate: () -> Unit, onDelete: () -> Unit) = ItemRow(
    title = tileNames[tile.name] ?: "Daerah ${tile.name}",
    detail = { BodyText("${formatSize(tile.bytes / 1e6)}, diunduh ${formatShortDate(localDateOf(tile.savedAt))}") },
) {
    TextAction("Perbarui", onUpdate, enabled = enabled)
    TextAction("Hapus", onDelete, enabled = enabled)
}

@Composable
private fun ItemRow(title: String, detail: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = Jarak.m, end = Jarak.m, top = Jarak.m, bottom = Jarak.xs)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        detail()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Jarak.s)) { actions() }
    }
}

@Composable
fun DownloadProgress(state: Download) {
    val running = state as? Download.Running ?: return
    val total = running.totalBytes
    Text(
        if (total == 0L) "Menghubungi server..." else "Mengunduh ${formatSize(running.doneBytes / 1e6)} dari ${formatSize(total / 1e6)}",
        style = MaterialTheme.typography.titleMedium,
    )
    ProgressBar(if (total == 0L) 0f else running.doneBytes.toFloat() / total)
}

@Composable
fun ProgressBar(share: Float) = KontrolNetral {
    LinearProgressIndicator(
        progress = { share.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 6.dp),
        drawStopIndicator = {},
    )
}

fun failureText(reason: Download.Reason): String = when (reason) {
    Download.Reason.OFFLINE -> "Unduhan terputus. Cek internet, lalu coba lagi. Yang sudah terunduh tidak diulang."
    Download.Reason.NO_SPACE -> "Penyimpanan HP tidak cukup. Kosongkan sedikit, lalu coba lagi."
}

/** Android menganggap internet yang mati sebagai kuota data. */
fun Context.usesMobileData(): Boolean =
    getSystemService(ConnectivityManager::class.java).run { activeNetwork != null && isActiveNetworkMetered }
