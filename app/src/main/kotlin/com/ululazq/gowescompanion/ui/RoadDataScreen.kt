package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.RoadDownload
import com.ululazq.gowescompanion.data.RoadTile
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

class RoadDataViewModel(container: AppContainer) : ViewModel() {
    private val roads = container.roads
    val tiles = roads.tiles.filterNotNull().loadableIn(this)
    val download = roads.download

    init {
        viewModelScope.launch { roads.refresh() }
    }

    fun update(name: String) = roads.download(setOf(name))
    fun delete(name: String) { viewModelScope.launch { roads.delete(name) } }
    fun cancel() = roads.cancel()
}

/** Daerah Indonesia per kotak 5 derajat. Batasnya garis bujur dan lintang, bukan batas provinsi. */
private val regions = mapOf(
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

fun roadRegion(tile: String): String = regions[tile] ?: "Daerah $tile"

@Composable
fun RoadDataScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { RoadDataViewModel(it) }
    val state by viewModel.tiles.collectAsStateWithLifecycle()
    val download by viewModel.download.collectAsStateWithLifecycle()
    val busy = download is RoadDownload.Running
    AppScaffold("Data jalan", onBack = onBack) { padding ->
        LoadableContent(state, padding) { tiles ->
            ScreenColumn(padding) {
                BodyText("Dipakai untuk menghitung rute ke tujuan tanpa internet. Perbarui sesekali supaya jalan baru ikut terbaca.")
                if (busy) {
                    RoadProgress(download)
                    SecondaryButton("Batal", viewModel::cancel)
                }
                (download as? RoadDownload.Failed)?.let { ErrorText(failureText(it.reason)) }
                if (tiles.isEmpty()) BodyText("Belum ada. Data diunduh saat kamu membuat rute pertama ke suatu daerah.")
                else GroupCard {
                    tiles.forEachIndexed { i, tile ->
                        if (i > 0) RowDivider()
                        TileRow(tile, !busy, { viewModel.update(tile.name) }, { viewModel.delete(tile.name) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TileRow(tile: RoadTile, enabled: Boolean, onUpdate: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.padding(start = Jarak.m, end = Jarak.m, top = Jarak.m, bottom = Jarak.xs)) {
        Text(roadRegion(tile.name), style = MaterialTheme.typography.titleMedium)
        BodyText("${formatMegabytes(tile.bytes)}, diunduh ${formatShortDate(localDateOf(tile.savedAt))}")
        Row(horizontalArrangement = Arrangement.spacedBy(Jarak.s)) {
            TextAction("Perbarui", onUpdate, enabled = enabled)
            TextAction("Hapus", onDelete, enabled = enabled)
        }
    }
}
