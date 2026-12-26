package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.ChecklistGroup
import com.ululazq.gowescompanion.data.ChecklistItem
import com.ululazq.gowescompanion.data.ChecklistRepository
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.KontrolNetral
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class ChecklistUi(val items: List<ChecklistItem>, val showNotOwned: Boolean) {
    private val required = items.filter { it.required && !it.notOwned }
    val requiredTotal = required.size
    val requiredDone = required.count { it.checked }
    val missing = requiredTotal - requiredDone

    /** Checklist tanpa item wajib tidak pernah dianggap siap. */
    val ready = requiredTotal > 0 && missing == 0
    val hasNotOwned = items.any { it.notOwned }
    fun visibleIn(group: ChecklistGroup) = items.filter { it.category == group && (showNotOwned || !it.notOwned) }
}

class ChecklistViewModel(
    private val repository: ChecklistRepository,
    private val settings: SettingsRepository,
) : ViewModel() {
    val ui = combine(repository.items, settings.settings) { items, s -> ChecklistUi(items, s.showNotOwned) }.loadableIn(this)

    fun update(item: ChecklistItem) { viewModelScope.launch { repository.update(item) } }
    fun delete(item: ChecklistItem) { viewModelScope.launch { repository.delete(item) } }
    fun add(group: ChecklistGroup, name: String, required: Boolean) { viewModelScope.launch { repository.add(group, name, required) } }
    fun reset() { viewModelScope.launch { repository.reset() } }
    fun showNotOwned(show: Boolean) { viewModelScope.launch { settings.update { it.copy(showNotOwned = show) } } }
}

@Composable
fun ChecklistScreen(onBack: () -> Unit) {
    val viewModel = appViewModel { ChecklistViewModel(it.checklist, it.settings) }
    val state by viewModel.ui.collectAsStateWithLifecycle()
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var addTo by rememberSaveable { mutableStateOf<ChecklistGroup?>(null) }

    AppScaffold(
        "Checklist",
        onBack = onBack,
        actions = { TextAction("Reset", { confirmReset = true }) },
    ) { padding ->
        LoadableContent(state, padding) { ui ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    ReadyHeader(ui)
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = Jarak.m), contentPadding = PaddingValues(bottom = Jarak.xl)) {
                        ChecklistGroup.entries.forEach { group ->
                            val visible = ui.visibleIn(group)
                            item(key = group.name) { SectionTitle(group.label, Modifier.padding(bottom = Jarak.s)) }
                            itemsIndexed(visible, key = { _, item -> item.id }) { i, item ->
                                GroupPart(first = i == 0, last = false) {
                                    ItemRow(item, onChange = viewModel::update, onDelete = { viewModel.delete(item) })
                                    RowDivider()
                                }
                            }
                            item(key = "tambah-${group.name}") {
                                GroupPart(first = visible.isEmpty(), last = true) {
                                    TextAction(
                                        "Tambah item ${group.label.lowercase()}", { addTo = group },
                                        Modifier.padding(horizontal = Jarak.xs, vertical = Jarak.xs), icon = R.drawable.ic_add,
                                    )
                                }
                            }
                        }
                        if (ui.hasNotOwned) {
                            item(key = "belum-punya") {
                                GroupCard(Modifier.padding(top = Jarak.sm)) {
                                    SwitchRow("Tampilkan barang yang belum punya", ui.showNotOwned, viewModel::showNotOwned)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmReset) {
        ConfirmDialog(
            title = "Reset checklist?",
            text = "Semua centang dihapus. Itemnya tetap ada.",
            confirm = "Hapus centang",
            onConfirm = { viewModel.reset(); confirmReset = false },
            onDismiss = { confirmReset = false },
        )
    }
    addTo?.let { group ->
        AddItemDialog(
            group,
            onAdd = { name, required -> viewModel.add(group, name, required); addTo = null },
            onDismiss = { addTo = null },
        )
    }
}

@Composable
private fun ReadyHeader(ui: ChecklistUi) {
    StatusCard(
        nada = if (ui.ready) Nada.AMAN else Nada.NETRAL,
        title = when {
            ui.ready -> "Siap berangkat"
            ui.requiredTotal == 0 -> "Belum ada item wajib"
            else -> "Kurang ${ui.missing} item wajib"
        },
        modifier = Modifier.padding(horizontal = Jarak.m),
        icon = if (ui.ready) Nada.AMAN.icon else R.drawable.ic_fact_check,
    ) {
        if (!ui.ready && ui.requiredTotal > 0) {
            MarkaBar(ui.requiredDone, ui.requiredTotal, "${ui.requiredDone} dari ${ui.requiredTotal} item wajib beres")
        }
    }
}

@Composable
private fun ItemRow(item: ChecklistItem, onChange: (ChecklistItem) -> Unit, onDelete: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    var askDelete by remember { mutableStateOf(false) }
    if (askDelete) {
        ConfirmDialog(
            title = "Hapus ${item.name}?",
            text = "Item ini hilang dari checklist. Kalau cuma tidak dipakai kali ini, jadikan opsional saja.",
            confirm = "Hapus item",
            onConfirm = { askDelete = false; onDelete() },
            onDismiss = { askDelete = false },
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .toggleable(item.checked, enabled = !item.notOwned, role = Role.Checkbox) { onChange(item.copy(checked = it)) }
                .heightIn(min = 60.dp)
                .padding(start = Jarak.m, top = Jarak.s, bottom = Jarak.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Jarak.m),
        ) {
            KontrolNetral { Checkbox(checked = item.checked, onCheckedChange = null, enabled = !item.notOwned) }
            Column {
                Text(item.name, style = MaterialTheme.typography.bodyLarge)
                val status = listOfNotNull(
                    "Belum punya".takeIf { item.notOwned },
                    "Opsional".takeIf { !item.required },
                    item.note,
                ).joinToString(". ")
                if (status.isNotEmpty()) BodyText(status)
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    painterResource(R.drawable.ic_more_vert), contentDescription = "Atur ${item.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (item.required) "Jadikan opsional" else "Jadikan wajib") },
                    onClick = { onChange(item.copy(required = !item.required)); menuOpen = false },
                )
                DropdownMenuItem(
                    text = { Text(if (item.notOwned) "Sudah punya" else "Tandai belum punya") },
                    onClick = { onChange(item.copy(notOwned = !item.notOwned, checked = false)); menuOpen = false },
                )
                DropdownMenuItem(text = { Text("Hapus item") }, onClick = { askDelete = true; menuOpen = false })
            }
        }
    }
}

@Composable
private fun AddItemDialog(group: ChecklistGroup, onAdd: (String, Boolean) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var required by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah item ${group.label.lowercase()}", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
                KontrolNetral {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nama item") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                    )
                }
                SwitchRow("Wajib", required, { required = it }, detail = "Harus dicentang sebelum siap berangkat", sidePadding = 0.dp)
            }
        },
        confirmButton = { TextAction("Tambah", { onAdd(name, required) }, enabled = name.isNotBlank()) },
        dismissButton = { TextAction("Batal", onDismiss) },
    )
}
