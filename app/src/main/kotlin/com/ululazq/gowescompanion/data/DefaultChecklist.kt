package com.ululazq.gowescompanion.data

import com.ululazq.gowescompanion.data.ChecklistGroup.BADAN
import com.ululazq.gowescompanion.data.ChecklistGroup.BEKAL
import com.ululazq.gowescompanion.data.ChecklistGroup.DARURAT
import com.ululazq.gowescompanion.data.ChecklistGroup.SEPEDA
import com.ululazq.gowescompanion.data.ChecklistGroup.TAS

object DefaultChecklist {
    val items = listOf(
        ChecklistItem(category = BADAN, name = "Sarapan ringan"),
        ChecklistItem(category = BADAN, name = "Sunscreen", required = false),
        ChecklistItem(category = BADAN, name = "Jersey lengan panjang + bib panjang"),
        ChecklistItem(category = BADAN, name = "Sepatu/cleat", note = "Bukan sandal"),
        ChecklistItem(category = BADAN, name = "Helm"),
        ChecklistItem(category = SEPEDA, name = "Ban dicek"),
        ChecklistItem(category = SEPEDA, name = "Rantai dilumasi", required = false),
        ChecklistItem(category = SEPEDA, name = "Lampu belakang nyala + baterai", note = "Harus nyala sebelum matahari terbit"),
        ChecklistItem(category = SEPEDA, name = "Lampu depan", note = "Selama belum punya, tunggu terang dulu", notOwned = true),
        ChecklistItem(category = BEKAL, name = "2 bidon penuh"),
        ChecklistItem(category = BEKAL, name = "Bekal karbo sesuai kalkulator"),
        ChecklistItem(category = BEKAL, name = "Isotonik", required = false),
        ChecklistItem(category = BEKAL, name = "Uang/e-money"),
        ChecklistItem(category = TAS, name = "Handlebar bag: makanan"),
        ChecklistItem(category = TAS, name = "Frame bag: tools + jas hujan"),
        ChecklistItem(category = TAS, name = "Toptube: HP"),
        ChecklistItem(category = DARURAT, name = "Ban dalam cadangan"),
        ChecklistItem(category = DARURAT, name = "Pompa mini"),
        ChecklistItem(category = DARURAT, name = "Multitool"),
        ChecklistItem(category = DARURAT, name = "Jas hujan", required = false),
    )
}
