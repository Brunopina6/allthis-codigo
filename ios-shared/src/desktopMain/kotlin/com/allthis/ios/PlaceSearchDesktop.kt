package com.allthis.ios.data

/** En el ordenador (pruebas): sin red; las pruebas fijan [answer] (null = sin conexión). */
actual object PlaceSearch {
    var answer: (String) -> List<PlaceHit>? = { emptyList() }
    /** Si está puesta, la respuesta llega cuando la prueba quiera (respuestas tardías). */
    var later: ((String, (List<PlaceHit>?) -> Unit) -> Unit)? = null

    /** Cuántas peticiones se han cancelado (las pruebas lo miran). */
    var cancelled = 0

    actual fun find(text: String, onResult: (List<PlaceHit>?) -> Unit): () -> Unit {
        var done = false
        val cancel = { if (!done) { done = true; cancelled++ } }
        later?.let { it(text) { r -> done = true; onResult(r) }; return cancel }
        done = true
        onResult(answer(text))
        return cancel
    }
}
