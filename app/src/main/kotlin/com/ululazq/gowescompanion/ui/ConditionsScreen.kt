package com.ululazq.gowescompanion.ui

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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.data.ManualConditionsRepository
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.RideGate
import com.ululazq.gowescompanion.domain.Verdict
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ConditionsForm(val iqAir: String = "", val weatherCom: String = "", val rain: Rain = Rain.KERING) {
    val iqAirValue get() = iqAir.toAqi()
    val weatherComValue get() = weatherCom.toAqi()
    val iqAirError get() = iqAir.isNotBlank() && iqAirValue == null
    val weatherComError get() = weatherCom.isNotBlank() && weatherComValue == null
    val aqi get() = RideGate.effectiveAqi(iqAirValue, weatherComValue)
    val verdict: Verdict? get() = aqi?.let { RideGate.decide(it, rain) }
    val canSave get() = aqi != null && !iqAirError && !weatherComError

    private fun String.toAqi() = trim().toIntOrNull()?.takeIf { it in 0..999 }
}

class ConditionsViewModel(private val repository: ManualConditionsRepository) : ViewModel() {
    private val _form = MutableStateFlow(ConditionsForm())
    val form = _form.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observe(LocalDate.now()).first()?.let { saved ->
                _form.value = ConditionsForm(
                    saved.iqAir?.toString().orEmpty(),
                    saved.weatherCom?.toString().orEmpty(),
                    saved.rain,
                )
            }
        }
    }

    fun edit(change: (ConditionsForm) -> ConditionsForm) = _form.update(change)

    fun save(onSaved: () -> Unit) {
        val form = _form.value
        if (!form.canSave) return
        viewModelScope.launch {
            repository.save(LocalDate.now(), form.iqAirValue, form.weatherComValue, form.rain)
            onSaved()
        }
    }
}

@Composable
fun ConditionsScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { ConditionsViewModel(it.conditions) }
    val form by viewModel.form.collectAsStateWithLifecycle()
    ConditionsContent(form, viewModel::edit, onSave = { viewModel.save(onBack) }, onBack = onBack)
}

@Composable
private fun ConditionsContent(
    form: ConditionsForm,
    onEdit: ((ConditionsForm) -> ConditionsForm) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    AppScaffold("AQI dan hujan", onBack = onBack) { padding ->
        ScreenColumn(padding) {
            BodyText("Isi angka dari IQAir dan weather.com. App memakai yang tertinggi.")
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
                            .selectable(form.rain == rain, role = Role.RadioButton) { onEdit { it.copy(rain = rain) } }
                            .heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = form.rain == rain, onClick = null)
                        Text(rain.label, Modifier.padding(start = Jarak.m), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            val verdict = form.verdict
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
    }
}
