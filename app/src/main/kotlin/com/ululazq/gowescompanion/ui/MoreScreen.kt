package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ululazq.gowescompanion.AppContainer
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.BikeState
import com.ululazq.gowescompanion.domain.HrZone
import com.ululazq.gowescompanion.domain.HrZones
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlinx.coroutines.flow.combine

data class MoreUi(val zone2: HrZone, val bike: BikeState)

class MoreViewModel(container: AppContainer) : ViewModel() {
    val ui = combine(container.settings.settings, container.bike.state) { s, bike ->
        MoreUi(HrZones.karvonen(s.hrRest, s.hrMax)[1], bike)
    }.loadableIn(this)
}

class MoreNav(
    val coach: () -> Unit,
    val maintenance: () -> Unit,
    val zones: () -> Unit,
    val band: () -> Unit,
    val offline: () -> Unit,
    val data: () -> Unit,
    val settings: () -> Unit,
)

@Composable
fun MoreScreen(nav: MoreNav) {
    val viewModel = appViewModel { MoreViewModel(it) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    AppScaffold("Lainnya") { padding ->
        LoadableContent(state, padding) { ui ->
            ScreenColumn(padding) {
                GroupCard {
                    MenuRow(R.drawable.ic_bar_chart, "Pelatih", nav.coach)
                    RowDivider()
                    MenuRow(R.drawable.ic_wrench, "Perawatan sepeda", nav.maintenance) { BikeValue(ui.bike) }
                    RowDivider()
                    MenuRow(R.drawable.ic_heart_rate, "Zona HR", nav.zones) { BodyText("${ui.zone2.fromBpm}-${ui.zone2.toBpm}") }
                }
                GroupCard {
                    MenuRow(R.drawable.ic_watch, "Huawei Band", nav.band)
                    RowDivider()
                    MenuRow(R.drawable.ic_map, "Peta offline", nav.offline)
                    RowDivider()
                    MenuRow(R.drawable.ic_save, "Cadangan", nav.data)
                    RowDivider()
                    MenuRow(R.drawable.ic_settings, "Pengaturan", nav.settings)
                }
            }
        }
    }
}

@Composable
private fun BikeValue(bike: BikeState) {
    val spoken = Modifier.clearAndSetSemantics { contentDescription = bike.summary }
    if (bike.due.isEmpty()) {
        bike.parts.minOfOrNull { it.leftKm }?.let { BodyText("$it km lagi", spoken) }
        return
    }
    val color = Nada.PERINGATAN.color
    Row(spoken, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Jarak.xs)) {
        Icon(painterResource(Nada.PERINGATAN.icon), contentDescription = null, Modifier.size(18.dp), tint = color)
        Text(
            bike.due.singleOrNull()?.part?.name ?: "${bike.due.size} perawatan",
            style = MaterialTheme.typography.titleSmall,
            color = color,
        )
    }
}
