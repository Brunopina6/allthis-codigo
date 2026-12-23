package com.allthis.ios.data

/** Escritorio: Vision no existe y no se ofrece; las pruebas dicen lo que encontraría. */
actual object PhotoFinder {
    var answer: ((String, Boolean) -> Pair<ZoneArea?, String?>)? = null
    var objects: ((String, () -> Boolean) -> Pair<PhotoThings?, String?>)? = null
    var corners: ((String) -> Pair<List<Float>?, String?>)? = null
    actual val available: Boolean get() = answer != null || objects != null || corners != null
    actual fun find(path: String, person: Boolean): Pair<ZoneArea?, String?> = answer?.invoke(path, person) ?: (null to "Solo se puede buscar en el iPhone.")
    actual fun things(path: String, go: () -> Boolean): Pair<PhotoThings?, String?> = objects?.invoke(path, go) ?: (null to "Solo se puede buscar en el iPhone.")
    actual fun sheet(path: String): Pair<List<Float>?, String?> = corners?.invoke(path) ?: (null to "Solo se puede buscar en el iPhone.")
}
