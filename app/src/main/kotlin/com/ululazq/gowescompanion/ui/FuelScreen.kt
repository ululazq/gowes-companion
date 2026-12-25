package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ululazq.gowescompanion.domain.CarbNeed
import com.ululazq.gowescompanion.domain.CarbStatus
import com.ululazq.gowescompanion.domain.Food
import com.ululazq.gowescompanion.ui.theme.Jarak

@Composable
fun FuelScreen(viewModel: PlanViewModel) {
    val state by viewModel.ui.collectAsStateWithLifecycle()
    AppScaffold("Bekal") { padding ->
        LoadableContent(state, padding) { plan ->
            var addedList by remember { mutableStateOf<Map<Food, Int>?>(null) }
            ScreenColumn(padding) {
                PlanFields(plan.form, viewModel::edit)
                val need = plan.need
                if (need == null) {
                    BodyText("Isi durasi atau jarak dulu. Totalnya maksimal 12 jam.")
                } else {
                    NeedSummary(plan, need)
                    SectionTitle("Belanja di Indomaret")
                    ShoppingList(plan, onChange = { food, delta -> viewModel.changeQuantity(plan, food, delta) })
                    PrimaryButton("Masukkan ke checklist", { viewModel.addToChecklist(plan) { addedList = plan.shopping } })
                    if (addedList == plan.shopping) {
                        BodyText(
                            "Sudah masuk ke checklist, bagian Bekal.",
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    SectionTitle("Cara makannya")
                    Text(
                        "Sarapan ringan sebelum berangkat. Makan pertama di menit ke-30, lalu tiap 30 menit. Jangan tunggu lapar.",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun NeedSummary(plan: PlanUi, need: CarbNeed) {
    val colors = MaterialTheme.colorScheme
    val status = need.statusOf(plan.totalGram)
    Column(verticalArrangement = Arrangement.spacedBy(Jarak.s), modifier = Modifier.padding(top = Jarak.s)) {
        Text("${need.minGram}-${need.maxGram} g karbo", style = MaterialTheme.typography.displaySmall)
        BodyText("Untuk ${formatMinutes(need.durationMin)}, 40-60 g per jam. Makan ${need.mealCount} kali, satu item tiap 30 menit.")
        val enoughItems = plan.mealItems >= need.mealCount
        MarkaBar(
            plan.mealItems.coerceAtMost(need.mealCount), need.mealCount,
            "Bekal cukup untuk ${plan.mealItems.coerceAtMost(need.mealCount)} dari ${need.mealCount} kali makan",
        )
        val good = status != CarbStatus.KURANG && enoughItems
        Surface(
            Modifier.fillMaxWidth(),
            color = if (good) colors.tertiaryContainer else colors.errorContainer,
            contentColor = if (good) colors.onTertiaryContainer else colors.onErrorContainer,
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(
                when {
                    status == CarbStatus.KURANG -> "Bekal ${plan.totalGram} g. Kurang ${need.minGram - plan.totalGram} g."
                    !enoughItems -> "Bekal ${plan.totalGram} g, tapi kurang ${need.mealCount - plan.mealItems} item makanan."
                    status == CarbStatus.LEBIH -> "Bekal ${plan.totalGram} g. Cukup, ada cadangan."
                    else -> "Bekal ${plan.totalGram} g. Cukup."
                },
                Modifier.padding(Jarak.m),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun ShoppingList(plan: PlanUi, onChange: (Food, Int) -> Unit) {
    Column {
        plan.shopping.entries.forEachIndexed { index, (food, qty) ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            StepperRow(
                title = food.label,
                value = qty.toString(),
                name = food.label,
                onMinus = { onChange(food, -1) },
                onPlus = { onChange(food, 1) },
                detail = if (food.carbGram > 0) "Sekitar ${food.carbGram} g per buah" else null,
                canMinus = qty > 0,
                canPlus = qty < 20,
                modifier = Modifier.padding(vertical = Jarak.xs),
            )
        }
    }
}
