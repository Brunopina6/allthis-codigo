package com.allthis.ios.data

/** En el ordenador (pruebas): sin red; las pruebas fijan [answer] (null = sin conexión). */
actual object PlaceSearch {
    var answer: (String) -> List<PlaceHit>? = { emptyList() }

    actual fun find(text: String, onResult: (List<PlaceHit>?) -> Unit) = onResult(answer(text))
}
