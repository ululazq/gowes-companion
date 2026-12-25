package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.domain.HrZone
import com.ululazq.gowescompanion.domain.HrZones
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

data class HrForm(val rest: String, val max: String) {
    val values: Pair<Int, Int>?
        get() {
            val r = rest.trim().toIntOrNull() ?: return null
            val m = max.trim().toIntOrNull() ?: return null
            return (r to m).takeIf { HrZones.isValid(r, m) }
        }
}

data class HrUi(val form: HrForm, val zones: List<HrZone>?, val zone2Upper: Int)

class HrZonesViewModel(private val settings: SettingsRepository) : ViewModel() {
    private val form = MutableStateFlow<HrForm?>(null)

    val ui = combine(form.filterNotNull(), settings.settings) { form, s ->
        HrUi(form, form.values?.let { (rest, max) -> HrZones.karvonen(rest, max) }, s.zone2Upper)
    }.loadableIn(this)

    init {
        viewModelScope.launch {
            val s = settings.settings.first()
            form.value = HrForm(s.hrRest.toString(), s.hrMax.toString())
        }
    }

    fun edit(next: HrForm) {
        form.value = next
        val (rest, max) = next.values ?: return
        viewModelScope.launch { settings.update { it.copy(hrRest = rest, hrMax = max) } }
    }

    fun setZone2Upper(value: Int) {
        viewModelScope.launch { settings.update { it.copy(zone2Upper = value.coerceIn(100, 180)) } }
    }
}

@Composable
fun HrZonesScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { HrZonesViewModel(it.settings) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    AppScaffold("Zona HR", onBack = onBack) { padding ->
        LoadableContent(state, padding) { ui ->
            ScreenColumn(padding) {
                NumberField("HR istirahat", ui.form.rest, { viewModel.edit(ui.form.copy(rest = it)) }, unit = "bpm")
                NumberField("HR maks", ui.form.max, { viewModel.edit(ui.form.copy(max = it)) }, unit = "bpm")
                val zones = ui.zones
                if (zones == null) {
                    Text(
                        "Cek angkanya. HR istirahat 30-120, HR maks 120-230, dan selisihnya minimal 40.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    ZoneTable(zones)
                }

                SectionTitle("Zone 2 versi kamu")
                StepperRow(
                    title = "Batas atas",
                    value = "${ui.zone2Upper}",
                    name = "batas atas Zone 2",
                    detail = "bpm",
                    onMinus = { viewModel.setZone2Upper(ui.zone2Upper - 1) },
                    onPlus = { viewModel.setZone2Upper(ui.zone2Upper + 1) },
                    canMinus = ui.zone2Upper > 100,
                    canPlus = ui.zone2Upper < 180,
                )
                Text(
                    "Catatan rumus kamu menyebut Zone 2 di 100-133 bpm. Menurut rasa dan talk test, 136-140 masih Zone 2.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                zones?.get(1)?.let { z2 ->
                    BodyText(
                        "Tabel di atas memakai Karvonen dengan Zone 2 di 60-70 persen, hasilnya ${z2.fromBpm}-${z2.toBpm} bpm. " +
                            "Rumus lain memberi angka lain. Kalau masih bisa ngobrol satu kalimat penuh, itu patokan yang lebih jujur.",
                    )
                }
                BodyText("Layar ini cuma referensi. App tidak membaca HR dari band.")
            }
        }
    }
}

@Composable
private fun ZoneTable(zones: List<HrZone>) {
    Column {
        zones.forEach { zone ->
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.padding(vertical = Jarak.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${zone.number}", Modifier.widthIn(min = 40.dp), style = MaterialTheme.typography.headlineMedium)
                Text(zone.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text("${zone.fromBpm}-${zone.toBpm} bpm", style = MaterialTheme.typography.titleMedium)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
