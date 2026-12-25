package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.settings
    val settings = repository.settings.loadableIn(this)

    fun update(change: (Settings) -> Settings) { viewModelScope.launch { repository.update(change) } }

    fun setSound(on: Boolean) {
        viewModelScope.launch {
            repository.update { it.copy(sound = on) }
            container.notifier.createChannels(on)
        }
    }

    fun setGps(on: Boolean) { viewModelScope.launch { container.rideController.setGps(on) } }

    fun setAutoConditions(on: Boolean) {
        container.receiverScope.launch { container.autoConditions.setEnabled(on) }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onBandHelp: () -> Unit, onZones: () -> Unit, onPlace: () -> Unit, onData: () -> Unit) {
    val viewModel = appViewModel { SettingsViewModel(it) }
    val state by viewModel.settings.collectAsStateWithLifecycle()
    val gps = rememberGpsToggle(viewModel::setGps)
    val located = rememberSystemStatus().location
    AppScaffold("Pengaturan", onBack = onBack) { padding ->
        LoadableContent(state, padding) { s ->
            ScreenColumn(padding, spacing = Jarak.s) {
                SectionTitle("Pengingat")
                SwitchRow("Pengingat makan", s.eatEnabled, { on -> viewModel.update { it.copy(eatEnabled = on) } })
                if (s.eatEnabled) {
                    IntervalRow("makan", s.eatIntervalMin, 10..60) { value -> viewModel.update { it.copy(eatIntervalMin = value) } }
                }
                SwitchRow("Pengingat minum", s.drinkEnabled, { on -> viewModel.update { it.copy(drinkEnabled = on) } })
                if (s.drinkEnabled) {
                    IntervalRow("minum", s.drinkIntervalMin, 5..60) { value -> viewModel.update { it.copy(drinkIntervalMin = value) } }
                }
                SwitchRow("Bunyi", s.sound, viewModel::setSound, detail = "Getar tetap jalan walau bunyi mati")
                BodyText("Perubahan interval berlaku mulai ride berikutnya.")

                SectionTitle("Data otomatis")
                SwitchRow(
                    "AQI dan cuaca otomatis", s.autoConditions, viewModel::setAutoConditions,
                    detail = "Diambil saat app dibuka dan tiap sekitar 3 jam",
                )
                LinkRow("Lokasi", "${s.place.name}. Untuk AQI, cuaca, dan jam sholat", onPlace)

                SectionTitle("GPS")
                SwitchRow(
                    "Catat jarak dengan GPS", s.gps && located, gps.set,
                    detail = "Hanya selama ride. Baterai lebih cepat habis.",
                )
                if (gps.denied && !located) GpsDenied()

                SectionTitle("Data")
                LinkRow("Cadangan lengkap", "Simpan atau pulihkan semua isi app dalam satu file", onData)

                SectionTitle("Band dan zona")
                LinkRow("Notifikasi ke Huawei Band", "Cara mengaktifkan dan tes getar", onBandHelp)
                LinkRow("Zona HR", "Tabel zona dan batas Zone 2 kamu", onZones)

                SectionTitle("Izin HP")
                Permissions()
            }
        }
    }
}

@Composable
private fun IntervalRow(name: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    StepperRow(
        title = "Tiap $value menit",
        value = "$value",
        name = "interval $name",
        onMinus = { onChange((value - 5).coerceIn(range)) },
        onPlus = { onChange((value + 5).coerceIn(range)) },
        canMinus = value > range.first,
        canPlus = value < range.last,
    )
}

@Composable
private fun Permissions() {
    val context = LocalContext.current
    val system = rememberSystemStatus()
    PermissionBlock(
        "Notifikasi", system.notifications, "Diizinkan", "Belum diizinkan",
        "Semua pengingat dikirim lewat notifikasi. Band hanya bergetar kalau HP menampilkan notifikasinya.",
        "Buka izin notifikasi", context::openNotificationSettings,
    )
    PermissionBlock(
        "Alarm tepat waktu", system.exactAlarm, "Diizinkan", "Belum diizinkan",
        "Supaya pengingat muncul pas di menitnya walau layar mati. Selama ride, ikon alarm muncul di status bar.",
        "Buka izin alarm", context::openExactAlarmSettings,
    )
    PermissionBlock(
        "Hemat baterai", system.batteryUnrestricted, "Sudah dimatikan untuk app ini", "Masih membatasi app ini",
        "Kalau masih aktif, HP bisa menghentikan pengingat di tengah ride. Ketuk tombol di bawah lalu pilih Izinkan. " +
            "Kalau yang terbuka daftar aplikasi, cari Gowes Companion lalu pilih Jangan optimalkan atau Tidak dibatasi. " +
            "Di sebagian merek HP, nyalakan juga Mulai otomatis di pengaturan aplikasi.",
        "Matikan hemat baterai", context::openBatterySettings,
    )
    PermissionBlock(
        "Lokasi", system.location, "Diizinkan", "Belum diizinkan, dan boleh dibiarkan",
        "Hanya untuk mencatat jarak dengan GPS selama ride. Jalurnya disimpan di HP dan tidak pernah dikirim.",
    )
    PermissionBlock(
        "Berjalan di latar depan", null, "", "",
        "Menjaga sesi tetap hidup saat HP dikunci atau app ditutup. Tandanya notifikasi Ride berjalan. Tidak perlu diatur.",
    )
    PermissionBlock(
        "Menahan HP tetap bangun", null, "", "",
        "Hanya 10 detik tiap pengingat, supaya notifikasinya sempat terkirim ke band. Tidak perlu diatur.",
    )
    PermissionBlock(
        "Mulai setelah HP menyala", null, "", "",
        "Kalau HP restart di tengah ride, pengingat dijadwalkan lagi. Tidak perlu diatur.",
    )
    PermissionBlock(
        "Internet", null, "", "",
        "Hanya untuk mengambil prakiraan dan mencari lokasi di Open-Meteo. Yang dikirim cuma koordinat kota pilihanmu " +
            "dan nama yang kamu cari. Log ride, rute, dan data lain tetap di HP.",
    )
}

@Composable
private fun PermissionBlock(
    title: String,
    granted: Boolean?,
    grantedText: String,
    deniedText: String,
    reason: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (granted != null) {
            Text(
                if (granted) grantedText else deniedText,
                style = MaterialTheme.typography.titleSmall,
                color = if (granted) colors.tertiary else colors.error,
            )
        }
        BodyText(reason)
        if (granted == false && action != null) SecondaryButton(action, onAction)
    }
}
