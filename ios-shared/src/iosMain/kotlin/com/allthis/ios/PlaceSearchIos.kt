package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreLocation.CLGeocoder
import platform.CoreLocation.CLPlacemark

/** Búsqueda de una dirección o zona escrita con `CLGeocoder` de Apple (gratis; necesita red). */
@OptIn(ExperimentalForeignApi::class)
actual object PlaceSearch {
    // Se guarda mientras responde: si se libera antes, iOS cancela la petición.
    private val pending = mutableSetOf<CLGeocoder>()

    actual fun find(text: String, onResult: (List<PlaceHit>?) -> Unit): () -> Unit {
        if (text.isBlank()) { onResult(emptyList()); return {} }
        val g = CLGeocoder()
        pending += g
        g.geocodeAddressString(text) { marks, error ->
            pending -= g
            if (error != null && marks.isNullOrEmpty()) { onResult(if (error.code == 8L) emptyList() else null); return@geocodeAddressString }
            onResult(marks.orEmpty().mapNotNull { m ->
                val p = m as? CLPlacemark ?: return@mapNotNull null
                val loc = p.location ?: return@mapNotNull null
                val (lat, lon) = loc.coordinate.useContents { latitude to longitude }
                val label = listOfNotNull(p.name, p.locality, p.administrativeArea).distinct().joinToString(", ")
                PlaceHit(label.ifBlank { text }, LatLon(lat, lon))
            })
        }
        // `cancelGeocode` (iOS 5+): si aún está pendiente, la corta y llama al bloque con error; si ya contestó, no hace nada.
        return { g.cancelGeocode() }
    }
}
