package com.allthis.ios.data

/** Escritorio: Vision no existe; las pruebas dicen lo que vería. */
actual object ProductVision {
    var answer: ((String) -> ProductLook)? = null
    actual fun look(path: String, onResult: (ProductLook) -> Unit) = onResult(answer?.invoke(path) ?: ProductLook(null, emptyList()))
}
