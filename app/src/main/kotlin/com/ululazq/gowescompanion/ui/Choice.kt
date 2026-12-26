package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ululazq.gowescompanion.ui.theme.Jarak

/** Satu pilihan dari beberapa, lebarnya dibagi rata. [spoken] dibacakan TalkBack kalau teksnya hanya angka. */
@Composable
fun <T> ChoiceRow(
    options: List<T>,
    selected: T?,
    text: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    perRow: Int = options.size,
    spoken: ((T) -> String)? = null,
) {
    FlowRow(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(Jarak.s),
        verticalArrangement = Arrangement.spacedBy(Jarak.s),
        maxItemsInEachRow = perRow,
    ) {
        options.forEach { option ->
            ChoiceBox(
                text(option),
                option == selected,
                Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .selectable(option == selected, role = Role.RadioButton) { onSelect(option) }
                    .then(if (spoken == null) Modifier else Modifier.semantics { contentDescription = spoken(option) }),
                // Lebarnya sudah dibagi rata, jadi ruangnya untuk teks supaya angka 10 tidak patah di huruf besar
                sidePadding = Jarak.xs,
            )
        }
    }
}

/** Boleh memilih lebih dari satu. Lebarnya mengikuti teks. */
@Composable
fun <T> MultiChoice(options: List<T>, selected: Set<T>, text: (T) -> String, onChange: (Set<T>) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Jarak.s),
        verticalArrangement = Arrangement.spacedBy(Jarak.s),
    ) {
        options.forEach { option ->
            val on = option in selected
            ChoiceBox(
                text(option),
                on,
                Modifier
                    .clip(MaterialTheme.shapes.medium)
                    .toggleable(on, role = Role.Checkbox) { onChange(if (it) selected + option else selected - option) },
            )
        }
    }
}

/** Yang terpilih warnanya dibalik, jadi tetap terbaca tanpa membedakan rona. */
@Composable
private fun ChoiceBox(text: String, selected: Boolean, modifier: Modifier, sidePadding: Dp = Jarak.m) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.onSurface else colors.surface,
        contentColor = if (selected) colors.surface else colors.onSurface,
        border = BorderStroke(1.dp, if (selected) colors.onSurface else colors.onSurfaceVariant),
    ) {
        Box(Modifier.heightIn(min = 52.dp).padding(horizontal = sidePadding, vertical = Jarak.s), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
    }
}
