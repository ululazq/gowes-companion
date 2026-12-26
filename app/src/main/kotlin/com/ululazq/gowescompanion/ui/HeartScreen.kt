package com.ululazq.gowescompanion.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.ride.FoundBand
import com.ululazq.gowescompanion.ride.HeartMonitor
import com.ululazq.gowescompanion.ride.HeartStatus
import com.ululazq.gowescompanion.ride.HeartView
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class HeartViewModel(container: AppContainer) : ViewModel() {
    private val monitor = container.heart
    private val repository = container.settings
    private val notifier = container.notifier
    private val active = container.rideController.active
    val exists = monitor.exists
    val settings = repository.settings.loadableIn(this)
    val view = monitor.view

    /** Null berarti belum mencari. */
    private val _found = MutableStateFlow<List<FoundBand>?>(null)
    val found = _found.asStateFlow()
    private val _testing = MutableStateFlow(false)
    val testing = _testing.asStateFlow()

    fun allowed() = monitor.allowed()
    fun bluetoothOn() = monitor.on

    private val round = MutableStateFlow(0)

    /** Setelah izin diberikan atau Bluetooth dinyalakan, tidak perlu menunggu putaran berikutnya. */
    fun reconnect() = round.update { it + 1 }

    /** Selama ride, sambungannya sudah dipegang RideService. */
    suspend fun preview() = combine(active, repository.settings, round) { ride, s, round ->
        Triple(s.heartAddress.takeIf { ride == null }, s.heartName, round)
    }.distinctUntilChanged().collectLatest { (address, name) -> if (address != null) monitor.preview(address, name) }

    fun startSearch() { _found.value = emptyList() }
    suspend fun search() = monitor.find().collect { bands -> _found.update { if (it == null) null else bands } }
    fun stopSearch() { _found.value = null }

    fun choose(band: FoundBand) {
        viewModelScope.launch {
            repository.update { it.copy(heartAddress = band.address, heartName = band.name) }
            stopSearch()
        }
    }

    fun forget() { viewModelScope.launch { repository.update { it.copy(heartAddress = null, heartName = null) } } }

    fun setAlert(on: Boolean) { viewModelScope.launch { repository.update { it.copy(heartAlert = on) } } }

    /** Jeda memberi waktu mengunci HP, karena sebagian HP tidak meneruskan notifikasi saat layar menyala. */
    fun testVibration() {
        if (_testing.value) return
        viewModelScope.launch {
            _testing.value = true
            delay(5_000)
            notifier.showTestEat()
            _testing.value = false
        }
    }
}

private val steps = listOf(
    "Di band, buka Pengaturan, lalu Siaran data detak jantung (HR Data Broadcasts).",
    "Tekan centang supaya siarannya menyala.",
    "Tekan Cari band di bawah, lalu pilih band kamu.",
)

@Composable
fun HeartScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { HeartViewModel(it) }
    val state by viewModel.settings.collectAsStateWithLifecycle()
    val view by viewModel.view.collectAsStateWithLifecycle()
    val found by viewModel.found.collectAsStateWithLifecycle()
    val testing by viewModel.testing.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.preview() } }

    AppScaffold("Detak jantung", onBack = onBack) { padding ->
        LoadableContent(state, padding) { s ->
            ScreenColumn(padding) {
                if (!viewModel.exists) {
                    StatusText(Nada.NETRAL, "HP ini tidak punya Bluetooth LE, jadi band tidak bisa dibaca.")
                    return@ScreenColumn
                }
                if (s.heartAddress == null) Unpaired(viewModel, found) else Paired(viewModel, s, view, testing)
                StatusCard(
                    Nada.PERINGATAN,
                    "Cek getar pengingat",
                    detail = "Sebagian band Huawei memutus Huawei Health selama siaran menyala. Kalau band kamu begitu, pengingat makan " +
                        "hanya bergetar di HP. Tes dulu sebelum ride, atau taruh HP di tempat yang terasa getarnya.",
                    titleStyle = MaterialTheme.typography.titleMedium,
                )
                GroupCard {
                    SwitchRow(
                        "Ingatkan kalau terlalu tinggi", s.heartAlert, viewModel::setAlert,
                        detail = "Notifikasi setelah 3 menit di atas ${s.zone2Upper} bpm, batas Zone 2 kamu. Paling sering tiap 10 menit.",
                    )
                }
                MoreInfo("Alat lain") {
                    BodyText("Sabuk dada dan jam merek lain juga bisa, asal menyiarkan detak jantung lewat Bluetooth.")
                }
            }
        }
    }
}

@Composable
private fun Unpaired(viewModel: HeartViewModel, found: List<FoundBand>?) {
    InfoCard {
        steps.forEachIndexed { i, step ->
            Text("${i + 1}. $step", Modifier.padding(vertical = Jarak.xs), style = MaterialTheme.typography.bodyLarge)
        }
    }
    val gate = rememberBluetoothGate(viewModel, viewModel::startSearch)
    if (found == null) {
        PrimaryButton("Cari band", gate.open)
        if (gate.denied) BluetoothDenied()
        return
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.search() } }
    SectionTitle("Yang ditemukan")
    if (found.isEmpty()) {
        val location = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) " Lokasi di HP juga harus menyala." else ""
        BodyText(
            "Mencari... Pastikan siarannya menyala dan band dekat dengan HP.$location",
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    } else {
        GroupCard {
            found.forEachIndexed { i, band ->
                if (i > 0) RowDivider()
                LinkRow(
                    band.name, if (band.broadcasting) "Sedang menyiarkan detak jantung" else "Siarannya belum terlihat",
                    { viewModel.choose(band) },
                )
            }
        }
    }
    SecondaryButton("Berhenti mencari", viewModel::stopSearch)
}

@Composable
private fun Paired(viewModel: HeartViewModel, s: Settings, view: HeartView, testing: Boolean) {
    InfoCard(Modifier.semantics(mergeDescendants = true) { }) {
        Text(s.heartName ?: "Band kamu", style = MaterialTheme.typography.titleMedium)
        view.bpm?.let { StatValue("$it", "bpm", MaterialTheme.typography.displayMedium) }
        BodyText(statusText(view.status))
    }
    val gate = rememberBluetoothGate(viewModel, viewModel::reconnect)
    when (view.status) {
        HeartStatus.NOT_ALLOWED -> PrimaryButton("Beri izin Bluetooth", gate.open)
        HeartStatus.BLUETOOTH_OFF -> PrimaryButton("Nyalakan Bluetooth", gate.open)
        else -> SecondaryButton(if (testing) "Kunci HP sekarang" else "Tes getar di band", viewModel::testVibration, enabled = !testing)
    }
    if (gate.denied) BluetoothDenied()
    BodyText("Biarkan siarannya menyala selama ride. Angkanya muncul di layar Ride dan masuk ke log.")
    SecondaryButton("Lepas band ini", viewModel::forget)
}

private fun statusText(status: HeartStatus): String = when (status) {
    HeartStatus.OFF -> "Belum tersambung."
    HeartStatus.NOT_ALLOWED -> "App belum boleh memakai Bluetooth."
    HeartStatus.BLUETOOTH_OFF -> "Bluetooth HP mati."
    HeartStatus.SEARCHING -> "Mencari band. Pastikan siaran detak jantungnya menyala."
    HeartStatus.CONNECTED -> "Tersambung, menunggu angka. Pastikan band menempel di pergelangan."
    HeartStatus.READING -> "Terbaca."
    HeartStatus.NOT_BROADCASTING -> "Band tersambung tapi belum menyiarkan detak jantung. Nyalakan siarannya di band."
}

/** [open] meminta izin lalu menyalakan Bluetooth kalau perlu, baru melanjutkan. */
private class BluetoothGate(val denied: Boolean, val open: () -> Unit)

@Composable
private fun rememberBluetoothGate(viewModel: HeartViewModel, onReady: () -> Unit): BluetoothGate {
    var denied by rememberSaveable { mutableStateOf(false) }
    val turnOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (viewModel.bluetoothOn()) onReady()
    }
    fun enable() = if (viewModel.bluetoothOn()) onReady() else turnOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        denied = !viewModel.allowed()
        if (!denied) enable()
    }
    return BluetoothGate(denied) {
        if (viewModel.allowed()) enable() else request.launch(HeartMonitor.PERMISSIONS.toTypedArray())
    }
}

@Composable
private fun BluetoothDenied() {
    val context = LocalContext.current
    val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Perangkat di sekitar" else "Lokasi"
    ErrorText("App butuh izin $name untuk mencari band. Buka Izin, lalu izinkan $name.")
    SecondaryButton("Buka pengaturan app", context::openAppDetails)
}
