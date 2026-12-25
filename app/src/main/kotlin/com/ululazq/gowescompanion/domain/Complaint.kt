package com.ululazq.gowescompanion.domain

enum class Complaint(val label: String) {
    KRAM("Kram"),
    LEMAS("Lemas mendadak"),
    MUAL("Mual"),
    LUTUT("Lutut sakit"),
    PUNGGUNG("Punggung pegal"),
    TANGAN("Tangan kesemutan"),
    PUSING("Pusing"),
    ;

    companion object {
        fun encode(set: Set<Complaint>): String = set.sorted().joinToString(" ") { it.name }

        /** Nama yang tidak dikenal dilewati, misalnya dari CSV yang diubah manual. */
        fun decode(text: String): Set<Complaint> = text.split(' ').mapNotNull { name -> entries.find { it.name == name } }.toSet()
    }
}
