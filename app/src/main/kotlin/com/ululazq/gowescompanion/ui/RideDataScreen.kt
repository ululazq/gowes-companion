package com.ululazq.gowescompanion.ui

import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.BackupReading
import com.ululazq.gowescompanion.data.ImportPreview
import com.ululazq.gowescompanion.data.RestoreResult
import com.ululazq.gowescompanion.domain.Backup
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed interface Transfer {
    data object Idle : Transfer
    data object Busy : Transfer
    data class Preview(val data: ImportPreview) : Transfer
    data class Restore(val backup: Backup) : Transfer
    data class Done(val message: String) : Transfer
    data class Failed(val message: String) : Transfer
}

class RideDataViewModel(private val container: AppContainer) : ViewModel() {
    private val files = container.rideFiles
    val finishedCount = container.rides.observeFinished().map { it.size }.loadableIn(this)

    private val _transfer = MutableStateFlow<Transfer>(Transfer.Idle)
    val transfer = _transfer.asStateFlow()

    fun export(uri: Uri) = process(CANNOT_WRITE_FILE) {
        Transfer.Done("${files.export(uri)} ride tersimpan ke file CSV.")
    }

    fun read(uri: Uri) = process(CANNOT_OPEN_FILE) {
        val preview = files.read(uri)
        when {
            preview == null -> Transfer.Failed(
                "Isi file itu tidak dikenali. Pilih CSV dari app ini, atau arsip Strava yang diminta saat bahasa Strava memakai Inggris.",
            )
            preview.new.isEmpty() && preview.changed.isEmpty() -> Transfer.Done(nothingNew(preview))
            else -> Transfer.Preview(preview)
        }
    }

    fun save(preview: ImportPreview) = process("Ride tidak bisa disimpan. Cek sisa penyimpanan HP.") {
        files.save(preview)
        Transfer.Done("Selesai. ${preview.new.size} ride ditambahkan, ${preview.changed.size} ride dilengkapi.")
    }

    fun backUp(uri: Uri) = process(CANNOT_WRITE_FILE) {
        Transfer.Done("Cadangan tersimpan, termasuk ${container.backups.save(uri)} ride. Simpan juga salinannya di luar HP.")
    }

    fun readBackup(uri: Uri) = process(CANNOT_OPEN_FILE) {
        when (val reading = container.backups.read(uri)) {
            is BackupReading.Ready -> Transfer.Restore(reading.backup)
            BackupReading.Unknown -> Transfer.Failed("File itu bukan cadangan Gowes Companion, atau isinya terpotong.")
            BackupReading.Newer -> Transfer.Failed("Cadangan itu dibuat versi app yang lebih baru. Perbarui app dulu.")
        }
    }

    fun restore(backup: Backup, onRestored: () -> Unit) = process("Cadangan tidak bisa dipulihkan. Data di HP tidak berubah.") {
        when (container.backups.restore(backup)) {
            RestoreResult.DONE -> {
                container.notifier.createChannels(container.settings.settings.first().sound)
                container.receiverScope.launch { container.autoConditions.refresh() }
                onRestored()
                Transfer.Done("Semua data sudah dipulihkan, termasuk ${backup.count("rides")} ride.")
            }
            RestoreResult.RIDE_ACTIVE -> Transfer.Failed("Selesaikan ride yang sedang berjalan dulu, lalu coba lagi.")
            RestoreResult.DAMAGED -> Transfer.Failed("Isi cadangan itu rusak. Data di HP tidak berubah.")
        }
    }

    fun cancel() { _transfer.value = Transfer.Idle }

    private fun nothingNew(preview: ImportPreview) =
        if (preview.alreadyLogged > 0) "Tidak ada yang baru. ${preview.alreadyLogged} ride di file itu sudah ada di log."
        else "Tidak ada ride sepeda di file itu."

    private fun process(failure: String, block: suspend () -> Transfer) {
        _transfer.value = Transfer.Busy
        viewModelScope.launch {
            _transfer.value = try {
                block()
            } catch (_: IOException) {
                Transfer.Failed(failure)
            } catch (_: SecurityException) {
                Transfer.Failed(failure)
            } catch (_: SQLiteException) {
                Transfer.Failed(failure)
            }
        }
    }
}

private const val CANNOT_WRITE_FILE = "File tidak bisa ditulis. Pilih folder lain, misalnya Download."

private val stravaSteps = listOf(
    "Buka strava.com di browser, lalu ganti bahasanya ke English di bagian bawah halaman.",
    "Masuk ke Settings, My Account, lalu cari Download or Delete Your Account dan tekan Get Started.",
    "Tekan Request Your Archive. Strava mengirim tautan unduhan lewat email.",
    "Unduh zip-nya ke HP, lalu pilih file itu di sini. Tidak perlu diekstrak.",
)

@Composable
fun RideDataScreen(onBack: () -> Unit, onRestored: () -> Unit) {
    val viewModel = appViewModel { RideDataViewModel(it) }
    val countState by viewModel.finishedCount.collectAsStateWithLifecycle()
    val transfer by viewModel.transfer.collectAsStateWithLifecycle()
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let(viewModel::export) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::read) }
    val backupSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(viewModel::backUp) }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::readBackup) }
    val busy = transfer == Transfer.Busy

    AppScaffold("Data ride", onBack = onBack) { padding ->
        LoadableContent(countState, padding) { count ->
            Column(Modifier.padding(padding)) {
                TransferStatus(transfer)
                ScreenColumn(PaddingValues(), Modifier.weight(1f)) {
                    SectionTitle("Cadangan lengkap")
                    BodyText(
                        "Ride dan jalur GPS-nya, checklist, rute, perawatan, putusan harian, dan pengaturan dalam satu file. " +
                            "Pakai ini kalau ganti HP atau mau menghapus app.",
                    )
                    PrimaryButton("Simpan cadangan", { backupSaver.launch("gowes-companion-cadangan-${LocalDate.now()}.json") }, enabled = !busy)
                    SecondaryButton("Pulihkan dari cadangan", { backupPicker.launch(arrayOf("*/*")) }, enabled = !busy)
                    BodyText("File ini berisi jalur ride dan lokasi pilihanmu. Jangan dibagikan ke orang lain.")
                    SectionTitle("Ekspor ke CSV")
                    BodyText(
                        "Hanya log ride. Bisa dibuka di Excel atau Google Sheets, dan bisa diimpor lagi tanpa menghapus data yang sudah ada.",
                    )
                    SecondaryButton(
                        if (count == 0) "Belum ada ride untuk diekspor" else "Ekspor $count ride",
                        { saver.launch("gowes-companion-${LocalDate.now()}.csv") },
                        enabled = count > 0 && !busy,
                    )
                    SectionTitle("Impor ride")
                    BodyText("Pilih CSV dari app ini, atau zip arsip Strava. Ride yang sudah ada tidak akan dobel, dan isian kamu tidak ditimpa.")
                    SecondaryButton("Pilih file", { picker.launch(arrayOf("*/*")) }, enabled = !busy)
                    SectionTitle("Cara ambil arsip Strava")
                    Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
                        stravaSteps.forEachIndexed { i, step -> BodyText("${i + 1}. $step") }
                    }
                }
            }
        }
    }

    (transfer as? Transfer.Restore)?.backup?.let { backup ->
        ConfirmDialog(
            title = "Ganti semua data?",
            text = describe(backup),
            confirm = "Ganti semua data",
            onConfirm = { viewModel.restore(backup, onRestored) },
            onDismiss = viewModel::cancel,
        )
    }
    (transfer as? Transfer.Preview)?.data?.let { preview ->
        ConfirmDialog(
            title = if (preview.new.isEmpty()) "Lengkapi ${preview.changed.size} ride?" else "Impor ${preview.new.size} ride?",
            text = describe(preview),
            confirm = if (preview.new.isEmpty()) "Lengkapi" else "Impor",
            onConfirm = { viewModel.save(preview) },
            onDismiss = viewModel::cancel,
        )
    }
}

private fun describe(backup: Backup): String =
    "Cadangan ${formatShortDate(localDateOf(backup.createdAt))} jam ${formatClock(backup.createdAt)} berisi ${backup.count("rides")} ride, " +
        "${backup.count("routes")} rute, dan ${backup.count("checklist_items")} item checklist.\n\n" +
        "Semua data yang ada di app sekarang diganti dengan isi file ini, dan tidak bisa dibatalkan."

private fun describe(preview: ImportPreview): String = buildList {
    if (preview.new.isNotEmpty()) {
        add("${preview.new.size} ride baru, total ${formatNumber(preview.new.sumOf { it.distanceKm ?: 0.0 })} km.")
    }
    if (preview.alreadyLogged > 0) {
        add("${preview.alreadyLogged} ride sudah ada di log. ${preview.changed.size} di antaranya dilengkapi jarak, HR, atau catatannya.")
    }
    if (preview.file.otherActivities > 0) add("${preview.file.otherActivities} aktivitas selain gowes di jalan dilewati.")
    if (preview.file.unreadable > 0) add("${preview.file.unreadable} baris rusak dan dilewati.")
    preview.file.rides.maxByOrNull { it.startedAt }?.let {
        add("Ride terbaru di file: ${formatShortDate(localDateOf(it.startedAt))} mulai ${formatClock(it.startedAt)}. Pastikan jamnya cocok.")
    }
}.joinToString("\n\n")

/** Di luar kolom yang digulir, karena tombolnya bisa jauh di bawah. */
@Composable
private fun TransferStatus(transfer: Transfer) {
    val modifier = Modifier.padding(horizontal = Jarak.m, vertical = Jarak.s)
    when (transfer) {
        Transfer.Busy -> Status("Memproses file...", modifier)
        is Transfer.Done -> Status(transfer.message, modifier)
        is Transfer.Failed -> ErrorText(transfer.message, modifier)
        else -> Unit
    }
}

@Composable
private fun Status(text: String, modifier: Modifier) {
    Text(text, modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleMedium)
}
