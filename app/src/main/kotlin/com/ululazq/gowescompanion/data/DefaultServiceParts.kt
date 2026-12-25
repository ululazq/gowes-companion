package com.ululazq.gowescompanion.data

/** Angka awal yang umum dipakai. User mengubahnya sesuai sepeda dan jalurnya. */
object DefaultServiceParts {
    val items = listOf(
        ServicePart(name = "Lumasi rantai", intervalKm = 200),
        ServicePart(name = "Cek kampas rem", intervalKm = 500),
        ServicePart(name = "Servis sepeda", intervalKm = 2000),
        ServicePart(name = "Ganti rantai", intervalKm = 3000),
        ServicePart(name = "Ganti ban", intervalKm = 4000),
    )
}
