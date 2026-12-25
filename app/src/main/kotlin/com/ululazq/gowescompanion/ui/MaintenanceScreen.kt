package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.BikeRepository
import com.ululazq.gowescompanion.data.BikeState
import com.ululazq.gowescompanion.data.PartUse
import com.ululazq.gowescompanion.data.ServicePart
import com.ululazq.gowescompanion.domain.ServiceStatus
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val BAR_PARTS = 10

class MaintenanceViewModel(private val bike: BikeRepository) : ViewModel() {
    val state = bike.state.loadableIn(this)

    fun save(part: ServicePart) { viewModelScope.launch { bike.save(part) } }
    fun delete(part: ServicePart) { viewModelScope.launch { bike.delete(part) } }
    fun done(part: ServicePart) = save(part.copy(lastDoneAt = System.currentTimeMillis()))
    fun setOdometer(km: Double) { viewModelScope.launch { bike.setOdometer(km) } }
}

/** Ringkasan satu baris untuk layar Hari Ini. */
val BikeState.summary: String
    get() = when {
        parts.isEmpty() -> "Belum ada daftar perawatan"
        due.size == 1 -> "${due.single().part.name}: sudah waktunya"
        due.size > 1 -> "${due.size} perawatan sudah waktunya"
        else -> {
            val next = parts.minBy { it.part.intervalKm - it.usedKm }
            "${next.part.name} ${(next.part.intervalKm - next.usedKm).roundToInt()} km lagi"
        }
    }

@Composable
fun MaintenanceScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { MaintenanceViewModel(it.bike) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var editOdometer by rememberSaveable { mutableStateOf(false) }
    var add by rememberSaveable { mutableStateOf(false) }

    AppScaffold("Perawatan sepeda", onBack = onBack) { padding ->
        LoadableContent(state, padding) { bike ->
            ScreenColumn(padding, spacing = Jarak.s) {
                Odometer(bike, onEdit = { editOdometer = true })
                SectionTitle("Jadwal perawatan")
                BodyText("Km dihitung dari jarak di log ride. Angka awalnya patokan umum, ubah sesuai sepeda kamu.")
                bike.parts.forEachIndexed { i, use ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PartRow(use, viewModel::done, viewModel::save, viewModel::delete)
                }
                SecondaryButton("Tambah perawatan", { add = true })
            }
            if (editOdometer) {
                OdometerDialog(
                    bike,
                    onSave = { viewModel.setOdometer(it); editOdometer = false },
                    onDismiss = { editOdometer = false },
                )
            }
        }
    }
    if (add) PartDialog(null, onSave = { viewModel.save(it); add = false }, onDismiss = { add = false })
}

@Composable
private fun Odometer(bike: BikeState, onEdit: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        BodyText(if (bike.hasReading) "Odometer sepeda" else "Total dari log ride")
        Text("${bike.odometerKm.roundToInt()} km", style = MaterialTheme.typography.displayMedium)
        if (bike.ridesWithoutKm > 0) {
            BodyText("${bike.ridesWithoutKm} ride belum diisi jaraknya, jadi belum ikut dihitung.")
        }
        SecondaryButton(if (bike.hasReading) "Ubah odometer" else "Isi odometer sepeda", onEdit, Modifier.padding(top = Jarak.xs))
    }
}

@Composable
private fun PartRow(
    use: PartUse,
    onDone: (ServicePart) -> Unit,
    onSave: (ServicePart) -> Unit,
    onDelete: (ServicePart) -> Unit,
) {
    val part = use.part
    var menuOpen by remember { mutableStateOf(false) }
    var askDone by rememberSaveable(part.id) { mutableStateOf(false) }
    var edit by rememberSaveable(part.id) { mutableStateOf(false) }
    var askDelete by rememberSaveable(part.id) { mutableStateOf(false) }

    Column(Modifier.padding(vertical = Jarak.s), verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(part.name, style = MaterialTheme.typography.titleMedium)
                StatusText(use)
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Atur ${part.name}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Ubah") }, onClick = { edit = true; menuOpen = false })
                    DropdownMenuItem(text = { Text("Hapus") }, onClick = { askDelete = true; menuOpen = false })
                }
            }
        }
        val used = "${use.usedKm.roundToInt()} dari ${part.intervalKm} km"
        MarkaBar((use.usedKm / part.intervalKm * BAR_PARTS).toInt().coerceAtMost(BAR_PARTS), BAR_PARTS, used)
        BodyText(used + ". " + (part.lastDoneAt?.let { "Terakhir ${formatShortDate(localDateOf(it))}" } ?: "Belum pernah dicatat"))
        SecondaryButton("Sudah dikerjakan", { askDone = true })
    }

    if (askDone) {
        ConfirmDialog(
            title = "${part.name} sudah dikerjakan?",
            text = "Dicatat hari ini, lalu hitungannya mulai lagi dari 0 km. Kalau dikerjakan di hari lain, pilih Ubah di menu.",
            confirm = "Catat hari ini",
            onConfirm = { askDone = false; onDone(part) },
            onDismiss = { askDone = false },
        )
    }
    if (askDelete) {
        ConfirmDialog(
            title = "Hapus ${part.name}?",
            text = "Jadwal dan tanggal terakhirnya hilang. Log ride tidak berubah.",
            confirm = "Hapus",
            onConfirm = { askDelete = false; onDelete(part) },
            onDismiss = { askDelete = false },
        )
    }
    if (edit) PartDialog(part, onSave = { edit = false; onSave(it) }, onDismiss = { edit = false })
}

@Composable
private fun StatusText(use: PartUse) {
    val colors = MaterialTheme.colorScheme
    val left = (use.part.intervalKm - use.usedKm).roundToInt()
    Text(
        when (use.status) {
            ServiceStatus.WAKTUNYA -> if (left < 0) "Lewat ${-left} km" else "Sudah waktunya"
            ServiceStatus.SEGERA -> "Sebentar lagi, sisa $left km"
            ServiceStatus.AMAN -> "Sisa $left km"
        },
        style = MaterialTheme.typography.titleSmall,
        color = if (use.status == ServiceStatus.WAKTUNYA) colors.error else colors.onSurfaceVariant,
    )
}

@Composable
private fun OdometerDialog(bike: BikeState, onSave: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(if (bike.hasReading) bike.odometerKm.roundToInt().toString() else "") }
    val km = parseNumber(text)?.takeIf { it in 0.0..500_000.0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Odometer sepeda sekarang", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
                NumberField(
                    "Odometer", text, { text = it }, unit = "km", decimal = true,
                    error = "Isi angka, misalnya 1250".takeIf { text.isNotBlank() && km == null },
                )
                BodyText("Ride setelah ini ditambahkan otomatis. Ride yang sudah lewat dianggap sudah termasuk.")
            }
        },
        confirmButton = { TextButton(onClick = { km?.let(onSave) }, enabled = km != null) { Text("Simpan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun PartDialog(part: ServicePart?, onSave: (ServicePart) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(part?.name.orEmpty()) }
    var interval by rememberSaveable { mutableStateOf(part?.intervalKm?.toString().orEmpty()) }
    var lastDoneAt by rememberSaveable { mutableStateOf(part?.lastDoneAt) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    val km = interval.trim().toIntOrNull()?.takeIf { it in 10..50_000 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (part == null) "Tambah perawatan" else "Ubah perawatan", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Nama") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                )
                NumberField(
                    "Tiap", interval, { interval = it }, unit = "km",
                    error = "Isi 10 sampai 50000".takeIf { interval.isNotBlank() && km == null },
                )
                BodyText("Terakhir dikerjakan: ${lastDoneAt?.let { formatShortDate(localDateOf(it)) } ?: "belum dicatat"}")
                SecondaryButton("Pilih tanggal", { pickDate = true })
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (km != null) {
                        val base = part ?: ServicePart(name = "", intervalKm = km)
                        onSave(base.copy(name = name.trim(), intervalKm = km, lastDoneAt = lastDoneAt))
                    }
                },
                enabled = name.isNotBlank() && km != null,
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
    if (pickDate) {
        PastDateDialog(
            initial = lastDoneAt?.let(::localDateOf) ?: LocalDate.now(),
            onPick = { date ->
                lastDoneAt = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                pickDate = false
            },
            onDismiss = { pickDate = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PastDateDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    // Pemilih tanggal Material bekerja dalam UTC, jadi tanggalnya diubah bolak-balik lewat UTC
    fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val today = remember { LocalDate.now() }
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = initial.utcMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today.utcMillis()
            override fun isSelectableYear(year: Int) = year <= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    picker.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                },
                enabled = picker.selectedDateMillis != null,
            ) { Text("Pakai tanggal ini") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    ) {
        DatePicker(picker)
    }
}
