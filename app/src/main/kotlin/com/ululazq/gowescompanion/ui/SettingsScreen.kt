package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.ride.VoiceStatus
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

    val voice = container.speaker.status

    /** Langsung dicoba, supaya ketahuan sebelum di jalan kalau suaranya belum ada. */
    fun setVoice(on: Boolean) {
        update { it.copy(guideVoice = on) }
        if (on) container.speaker.say("Suara petunjuk arah menyala") else container.speaker.release()
    }

    /** Selama ride dipandu, suaranya masih dipakai. */
    override fun onCleared() {
        if (container.navigator.view.value == null) container.speaker.release()
    }

    fun setGps(on: Boolean) { viewModelScope.launch { container.rideController.setGps(on) } }

    fun setAutoConditions(on: Boolean) {
        container.receiverScope.launch { container.autoConditions.setEnabled(on) }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onPlace: () -> Unit) {
    val viewModel = appViewModel { SettingsViewModel(it) }
    val state by viewModel.settings.collectAsStateWithLifecycle()
    val voice by viewModel.voice.collectAsStateWithLifecycle()
    val gps = rememberGpsToggle(viewModel::setGps)
    val system = rememberSystemStatus()
    val located = system.location
    AppScaffold("Pengaturan", onBack = onBack) { padding ->
        LoadableContent(state, padding) { s ->
            ScreenColumn(padding, spacing = Jarak.s) {
                if (!system.allGood) Permissions(system)
                SectionTitle("Pengingat")
                GroupCard {
                    SwitchRow("Pengingat makan", s.eatEnabled, { on -> viewModel.update { it.copy(eatEnabled = on) } })
                    if (s.eatEnabled) {
                        IntervalRow("makan", s.eatIntervalMin, 10..60) { value -> viewModel.update { it.copy(eatIntervalMin = value) } }
                    }
                    RowDivider()
                    SwitchRow("Pengingat minum", s.drinkEnabled, { on -> viewModel.update { it.copy(drinkEnabled = on) } })
                    if (s.drinkEnabled) {
                        IntervalRow("minum", s.drinkIntervalMin, 5..60) { value -> viewModel.update { it.copy(drinkIntervalMin = value) } }
                    }
                    RowDivider()
                    SwitchRow("Bunyi", s.sound, viewModel::setSound, detail = "Getar tetap jalan walau bunyi mati")
                }
                BodyText("Perubahan interval berlaku mulai ride berikutnya.")

                SectionTitle("Data otomatis")
                GroupCard {
                    SwitchRow(
                        "AQI dan cuaca otomatis", s.autoConditions, viewModel::setAutoConditions,
                        detail = "Diambil saat app dibuka dan tiap sekitar 3 jam",
                    )
                    RowDivider()
                    LinkRow("Lokasi", "${s.place.name}. Untuk AQI, cuaca, dan jam sholat", onPlace)
                }

                SectionTitle("GPS dan petunjuk arah")
                GroupCard {
                    SwitchRow(
                        "Catat jarak dengan GPS", s.gps && located, gps.set,
                        detail = "Hanya selama ride. Baterai lebih cepat habis.",
                    )
                    RowDivider()
                    SwitchRow(
                        "Suara petunjuk arah", s.guideVoice, viewModel::setVoice,
                        detail = "Dibacakan lewat earphone atau speaker HP saat mengikuti rute",
                    )
                }
                if (gps.denied && !located) GpsDenied()
                if (s.guideVoice && voice == VoiceStatus.MISSING) VoiceMissing()
                if (system.allGood) Permissions(system)
            }
        }
    }
}

@Composable
private fun VoiceMissing() {
    val context = LocalContext.current
    ErrorText("Suara Bahasa Indonesia belum terpasang di HP. Pasang lewat pengaturan suara, lalu nyalakan lagi di sini.")
    SecondaryButton("Buka pengaturan suara", context::openVoiceSettings)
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

/** Muncul paling atas selama masih ada yang harus diizinkan. */
@Composable
private fun Permissions(system: SystemStatus) {
    val context = LocalContext.current
    SectionTitle("Izin HP")
    GroupCard {
        PermissionBlock(
            "Notifikasi", system.notifications, "Tanpa ini band tidak bergetar.",
            "Buka izin notifikasi", context::openNotificationSettings,
        )
        RowDivider()
        PermissionBlock(
            "Alarm tepat waktu", system.exactAlarm, "Supaya pengingat pas di menitnya walau layar mati.",
            "Buka izin alarm", context::openExactAlarmSettings,
        )
        RowDivider()
        PermissionBlock(
            "Hemat baterai mati", system.batteryUnrestricted,
            "HP bisa menghentikan pengingat di tengah ride. Pilih Izinkan, atau cari Gowes Companion lalu pilih Tidak dibatasi. " +
                "Di sebagian merek HP, nyalakan juga Mulai otomatis di pengaturan aplikasi.",
            "Matikan hemat baterai", context::openBatterySettings,
        )
    }
    MoreInfo("Izin lain") {
        OtherPermission("Lokasi", "Untuk mencatat jarak dan memandu rute selama ride, dan sebagai titik berangkat saat membuat rute. " +
                "Posisi dan jalurmu disimpan di HP dan tidak pernah dikirim.")
        OtherPermission("Perangkat di sekitar", "Bluetooth, hanya untuk membaca detak jantung dari band yang kamu sambungkan. Angkanya disimpan di HP.")
        OtherPermission("Berjalan di latar depan", "Menjaga sesi tetap hidup saat HP dikunci atau app ditutup, dan menyelesaikan unduhan peta.")
        OtherPermission("Menahan HP tetap bangun", "10 detik tiap pengingat, supaya notifikasinya sempat terkirim ke band, dan selama peta sedang diunduh.")
        OtherPermission("Mulai setelah HP menyala", "Kalau HP restart di tengah ride, pengingat dijadwalkan lagi.")
        OtherPermission(
            "Internet",
            "Prakiraan dan cari kota dari Open-Meteo. Untuk membuat dan melihat rute: gambar peta dari OpenFreeMap, cari tempat dari Photon, " +
                "dan data jalan dari BRouter. Link Google Maps yang kamu buka dikirim ke Google. Peta offline dan tempat singgah diunduh dari GitHub. Server itu melihat alamat internetmu, kota pilihanmu, " +
                "nama yang kamu cari, serta daerah peta yang kamu buka atau unduh. Posisi GPS, log ride, dan rutemu tetap di HP.",
        )
    }
}

@Composable
private fun OtherPermission(title: String, reason: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall)
        BodyText(reason)
    }
}

@Composable
private fun PermissionBlock(title: String, granted: Boolean, reason: String, action: String, onAction: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(Jarak.m), verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        StatusText(if (granted) Nada.AMAN else Nada.PERINGATAN, title, style = MaterialTheme.typography.titleMedium)
        if (!granted) {
            BodyText(reason)
            SecondaryButton(action, onAction, Modifier.padding(top = Jarak.s))
        }
    }
}
