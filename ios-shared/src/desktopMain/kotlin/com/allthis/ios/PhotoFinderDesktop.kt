package com.allthis.ios.data

/** Escritorio: Vision no existe y no se ofrece; las pruebas dicen lo que encontraría. */
actual object PhotoFinder {
    var answer: ((String, Boolean) -> Pair<ZoneArea?, String?>)? = null
    actual val available: Boolean get() = answer != null
    actual fun find(path: String, person: Boolean): Pair<ZoneArea?, String?> = answer?.invoke(path, person) ?: (null to "Solo se puede buscar en el iPhone.")
}
