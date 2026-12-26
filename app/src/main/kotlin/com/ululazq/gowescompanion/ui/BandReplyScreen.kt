package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.ride.BandSignal
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BandReplyViewModel(container: AppContainer) : ViewModel() {
    private val probe = container.bandProbe
    private val notifier = container.notifier
    val signals = probe.signals
    val listening = probe.listening

    private val _sending = MutableStateFlow(false)
    val sending = _sending.asStateFlow()

    fun toggleMusic() = if (listening.value) probe.stopMusicButtons() else probe.startMusicButtons()

    /** Jeda memberi waktu mengunci HP, karena sebagian HP tidak meneruskan notifikasi saat layar menyala. */
    fun send() {
        if (_sending.value) return
        viewModelScope.launch {
            _sending.value = true
            delay(5_000)
            notifier.showButtonTest()
            delay(5_000)
            notifier.showReplyTest()
            _sending.value = false
        }
    }

    override fun onCleared() = probe.stopMusicButtons()
}

@Composable
fun BandReplyScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { BandReplyViewModel(it) }
    val signals by viewModel.signals.collectAsStateWithLifecycle()
    val listening by viewModel.listening.collectAsStateWithLifecycle()
    val sending by viewModel.sending.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val canNotify = rememberSystemStatus().notifications
    if (listening) KeepScreenOn()

    AppScaffold("Tes jawab dari band", onBack = onBack) { padding ->
        ScreenColumn(padding) {
            BodyText("Tekan tombolnya di band, bukan di HP.")
            TestCard(
                "1. Tombol musik",
                "Tekan Mulai, buka layar musik di band, lalu tekan lagu berikutnya dan sebelumnya. Biarkan halaman ini terbuka.",
            ) {
                if (listening) SecondaryButton("Berhenti", viewModel::toggleMusic)
                else PrimaryButton("Mulai", viewModel::toggleMusic)
            }
            TestCard(
                "2. Tombol notifikasi",
                "Tekan Kirim lalu kunci HP. Dua notifikasi menyusul dalam 10 detik. Buka di band, dan tekan tombol atau balasan cepat kalau ada.",
            ) {
                if (canNotify) SecondaryButton(if (sending) "Kunci HP sekarang" else "Kirim", viewModel::send, enabled = !sending)
                else SecondaryButton("Buka izin notifikasi", context::openNotificationSettings)
            }
            SectionTitle("Yang diterima app")
            InfoCard(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                if (signals.isEmpty()) BodyText("Belum ada.")
                signals.forEach { SignalRow(it) }
            }
        }
    }
}

@Composable
private fun TestCard(title: String, steps: String, button: @Composable () -> Unit) {
    InfoCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        BodyText(steps, Modifier.padding(bottom = Jarak.s))
        button()
    }
}

@Composable
private fun SignalRow(signal: BandSignal) {
    Column(Modifier.fillMaxWidth().padding(vertical = Jarak.xs)) {
        Text(signal.what, style = MaterialTheme.typography.titleMedium)
        BodyText(listOfNotNull(formatClock(signal.at), signal.from?.let { "dari $it" }).joinToString(", "))
    }
}

/** Android membungkam app yang memutar suara tanpa layar terbuka, lalu tombol musiknya pindah ke app lain. */
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}
