package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.data.AutoState
import com.ululazq.gowescompanion.data.DayConditions
import com.ululazq.gowescompanion.data.FetchStatus
import com.ululazq.gowescompanion.data.isAuto
import com.ululazq.gowescompanion.domain.Outlook
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.RideGate
import com.ululazq.gowescompanion.domain.Verdict
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [rain] null berarti user belum memilih, jadi mengikuti prakiraan. */
data class ConditionsForm(val iqAir: String = "", val weatherCom: String = "", val rain: Rain? = null) {
    val iqAirValue get() = iqAir.toAqi()
    val weatherComValue get() = weatherCom.toAqi()
    val iqAirError get() = iqAir.isNotBlank() && iqAirValue == null
    val weatherComError get() = weatherCom.isNotBlank() && weatherComValue == null
    val aqi get() = RideGate.effectiveAqi(iqAirValue, weatherComValue)
    val canSave get() = aqi != null && !iqAirError && !weatherComError

    private fun String.toAqi() = trim().toIntOrNull()?.takeIf { it in 0..999 }
}

data class ConditionsUi(val form: ConditionsForm, val auto: AutoState, val saved: DayConditions?, val place: String) {
    val rain: Rain = form.rain ?: auto.outlook?.rain ?: Rain.KERING
    val verdict: Verdict? = form.aqi?.let { RideGate.decide(it, rain) }
    val manualActive: Boolean = saved != null && !saved.isAuto
}

class ConditionsViewModel(private val container: AppContainer) : ViewModel() {
    private val form = MutableStateFlow(ConditionsForm())
    private val today = LocalDate.now()

    val ui = combine(
        form,
        container.autoConditions.state,
        container.conditions.observe(today),
        container.settings.settings.map { it.place.name },
    ) { form, auto, saved, place -> ConditionsUi(form, auto, saved, place) }.loadableIn(this)

    init {
        viewModelScope.launch {
            container.conditions.observe(today).first()?.takeIf { !it.isAuto }?.let { saved ->
                form.value = ConditionsForm(
                    saved.iqAir?.toString().orEmpty(),
                    saved.weatherCom?.toString().orEmpty(),
                    saved.rain,
                )
            }
        }
    }

    fun edit(change: (ConditionsForm) -> ConditionsForm) = form.update(change)

    fun save(ui: ConditionsUi, onSaved: () -> Unit) {
        if (!ui.form.canSave) return
        viewModelScope.launch {
            container.conditions.save(today, ui.form.iqAirValue, ui.form.weatherComValue, ui.rain)
            onSaved()
        }
    }

    fun fetch() {
        container.receiverScope.launch { container.autoConditions.refresh(force = true) }
    }

    fun useAuto() {
        form.value = ConditionsForm()
        container.receiverScope.launch { container.autoConditions.useAuto() }
    }
}

@Composable
fun ConditionsScreen(onBack: () -> Unit, onPlace: () -> Unit) {
    val viewModel = appViewModel { ConditionsViewModel(it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    AppScaffold("AQI dan cuaca", onBack = onBack) { padding ->
        LoadableContent(state, padding) { ui ->
            ScreenColumn(padding) {
                if (ui.auto.enabled) AutoSection(ui, viewModel::fetch, viewModel::useAuto, onPlace)
                ManualSection(ui, viewModel::edit, onSave = { viewModel.save(ui, onBack) })
            }
        }
    }
}

@Composable
private fun AutoSection(ui: ConditionsUi, onFetch: () -> Unit, onUseAuto: () -> Unit, onPlace: () -> Unit) {
    val auto = ui.auto
    val outlook = auto.outlook
    val uri = LocalUriHandler.current
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
        SectionTitle("Prakiraan otomatis")
        if (outlook != null) OutlookRows(outlook)
        val status = when {
            auto.status == FetchStatus.LOADING -> "Mengambil data..."
            auto.status == FetchStatus.FAILED && outlook == null -> "Belum bisa mengambil data. Cek internet lalu coba lagi."
            auto.status == FetchStatus.FAILED -> "Belum bisa mengambil data baru. Ini data ${fetchedText(auto)}."
            outlook == null -> "Belum ada prakiraan untuk jam ride kamu."
            else -> "Data ${fetchedText(auto)}."
        }
        BodyText(status)
        if (ui.manualActive) {
            BodyText("Putusan hari ini memakai angka yang kamu isi, bukan prakiraan.")
            SecondaryButton("Pakai prakiraan otomatis", onUseAuto)
        } else {
            SecondaryButton("Ambil ulang", onFetch, enabled = auto.status != FetchStatus.LOADING)
        }
        BodyText(
            "AQI ini hasil model dengan petak sekitar 45 km, bukan sensor di dekatmu. Udara di jalan bisa lebih buruk. " +
                "Kalau ragu, cek IQAir lalu isi angkanya di bawah.",
        )
        LinkRow("Lokasi", ui.place, onPlace)
        LinkRow(
            "Sumber data", "Open-Meteo.com, lisensi CC BY 4.0. AQI dari model CAMS.",
            {
                try {
                    uri.openUri("https://open-meteo.com/")
                } catch (_: IllegalArgumentException) {
                    // HP tanpa browser. Alamatnya sudah tertulis di baris ini.
                }
            },
        )
    }
}

private fun fetchedText(auto: AutoState): String {
    val at = auto.fetchedAt ?: return "lama"
    val day = localDateOf(at)
    return if (day == LocalDate.now()) "jam ${formatClock(at)}" else "${formatShortDate(day)} jam ${formatClock(at)}"
}

@Composable
private fun OutlookRows(outlook: Outlook) {
    BodyText("Kondisi terburuk jam ${formatClockRange(outlook.from, outlook.until)}, mengikuti jam start dan durasi rencanamu.")
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        OutlookRow("AQI", "sekitar ${outlook.aqi}")
        OutlookRow("Hujan", outlook.rain.label)
        outlook.rainChance?.let { OutlookRow("Peluang hujan", "$it%") }
        outlook.feelsLikeMax?.let { OutlookRow("Terasa sampai", "$it°C") }
        outlook.windMaxKmh?.let { OutlookRow("Angin sampai", "$it km/jam") }
    }
}

@Composable
private fun OutlookRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Jarak.m)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ManualSection(ui: ConditionsUi, onEdit: ((ConditionsForm) -> ConditionsForm) -> Unit, onSave: () -> Unit) {
    val form = ui.form
    SectionTitle("Isi sendiri")
    BodyText("Isi angka dari IQAir dan weather.com. App memakai yang tertinggi, dan prakiraan tidak menimpanya hari ini.")
    val error = "Isi angka bulat 0 sampai 999"
    NumberField(
        "AQI dari IQAir", form.iqAir, { text -> onEdit { it.copy(iqAir = text) } },
        error = error.takeIf { form.iqAirError },
    )
    NumberField(
        "AQI dari weather.com", form.weatherCom, { text -> onEdit { it.copy(weatherCom = text) } },
        error = error.takeIf { form.weatherComError },
    )
    SectionTitle("Hujan")
    Column(Modifier.selectableGroup()) {
        Rain.entries.forEach { rain ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(ui.rain == rain, role = Role.RadioButton) { onEdit { it.copy(rain = rain) } }
                    .heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = ui.rain == rain, onClick = null)
                Text(rain.label, Modifier.padding(start = Jarak.m), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    val verdict = ui.verdict
    if (verdict == null) {
        BodyText("Isi minimal satu angka AQI untuk melihat putusannya.")
    } else {
        val (background, foreground) = verdictColors(verdict)
        Surface(Modifier.fillMaxWidth(), color = background, contentColor = foreground, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(Jarak.m)) {
                Text(verdict.title, style = MaterialTheme.typography.displaySmall)
                Text("AQI ${form.aqi}. ${verdict.detail}", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    PrimaryButton("Simpan untuk hari ini", onSave, enabled = form.canSave)
}
