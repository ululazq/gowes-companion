package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.ride.RideNotifier
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class BandTest { SIAP, MENUNGGU, TERKIRIM }

class BandHelpViewModel(
    private val settings: SettingsRepository,
    private val notifier: RideNotifier,
) : ViewModel() {
    private val _test = MutableStateFlow(BandTest.SIAP)
    val test = _test.asStateFlow()

    /** Jeda memberi waktu mengunci HP, karena sebagian HP tidak meneruskan notifikasi saat layar menyala. */
    fun runTest() {
        if (_test.value == BandTest.MENUNGGU) return
        viewModelScope.launch {
            _test.value = BandTest.MENUNGGU
            notifier.createChannels(settings.settings.first().sound)
            delay(5_000)
            notifier.showTestEat()
            delay(5_000)
            notifier.showTestDrink()
            _test.value = BandTest.TERKIRIM
        }
    }
}

private val steps = listOf(
    "Buka aplikasi Huawei Health di HP.",
    "Masuk ke Perangkat, lalu pilih Band 11 Pro.",
    "Buka Notifikasi dan nyalakan sakelar utamanya.",
    "Cari Gowes Companion di daftar aplikasi, lalu aktifkan.",
    "Pastikan band terhubung lewat Bluetooth dan mode Jangan Ganggu di band mati.",
)

@Composable
fun BandHelpScreen(onBack: () -> Unit, onReplyTest: () -> Unit, onHeart: () -> Unit) {
    val viewModel = appViewModel { BandHelpViewModel(it.settings, it.notifier) }
    val test by viewModel.test.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val canNotify = rememberSystemStatus().notifications

    AppScaffold("Huawei Band", onBack = onBack) { padding ->
        ScreenColumn(padding) {
            SectionTitle("Nyalakan notifikasi di band")
            InfoCard {
                steps.forEachIndexed { index, step ->
                    Text("${index + 1}. $step", Modifier.padding(vertical = Jarak.xs), style = MaterialTheme.typography.bodyLarge)
                }
            }
            BodyText("Kalau Gowes Companion belum ada di daftar, kirim tes sekali dulu lalu buka lagi daftarnya.")

            SectionTitle("Tes pengingat")
            if (canNotify) {
                PrimaryButton("Tes notifikasi ke band", viewModel::runTest, enabled = test != BandTest.MENUNGGU)
                Text(
                    when (test) {
                        BandTest.SIAP -> "Setelah ditekan, kunci HP. Tes makan muncul 5 detik kemudian, lalu tes minum."
                        BandTest.MENUNGGU -> "Kunci HP sekarang dan lihat band kamu."
                        BandTest.TERKIRIM -> "Dua tes sudah dikirim dari HP. Kalau band diam, ulangi langkah di atas."
                    },
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else {
                StatusText(
                    Nada.PERINGATAN, "Notifikasi HP untuk app ini masih mati, jadi tesnya belum bisa dikirim.",
                    style = MaterialTheme.typography.titleMedium,
                )
                PrimaryButton("Buka izin notifikasi", context::openNotificationSettings)
            }
            GroupCard {
                LinkRow("Detak jantung", "Baca detak jantung dari band selama ride", onHeart)
                RowDivider()
                LinkRow("Tes jawab dari band", "Coba jawab makan dan minum tanpa memegang HP", onReplyTest)
            }
            MoreInfo("Kenapa getarnya bisa sama") {
                BodyText(
                    "Huawei Health yang meneruskan notifikasi HP ke band. Di HP, makan bergetar tiga kali panjang dan minum dua kali " +
                        "pendek, tapi band bisa memakai polanya sendiri. Lihat teksnya untuk membedakan.",
                )
            }
        }
    }
}
