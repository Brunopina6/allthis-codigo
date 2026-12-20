package com.allthis.ios.data

/** En el ordenador no hay MapKit: las pruebas lo encienden y fijan la respuesta. */
actual object NativePlaces {
    var on = false
    actual val available get() = on
    var answer: suspend (LatLon, Int, Set<NearbyKind>) -> NativeReply = { _, _, _ -> NativeReply(null, NetFail.OTHER) }
    actual suspend fun search(c: LatLon, radiusM: Int, kinds: Set<NearbyKind>): NativeReply = answer(c, radiusM, kinds)
    fun reset() { on = false; answer = { _, _, _ -> NativeReply(null, NetFail.OTHER) } }
}
