package com.allthis.ios.data

/** En el ordenador (pruebas): sin red; las pruebas fijan [answer] (null = sin conexión). */
actual object PlaceSearch {
    var answer: (String) -> List<PlaceHit>? = { emptyList() }
    /** Si está puesta, la respuesta llega cuando la prueba quiera (respuestas tardías). */
    var later: ((String, (List<PlaceHit>?) -> Unit) -> Unit)? = null

    actual fun find(text: String, onResult: (List<PlaceHit>?) -> Unit) { later?.let { it(text, onResult); return }; onResult(answer(text)) }
}
