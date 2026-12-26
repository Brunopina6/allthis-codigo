package com.allthis.ios

import javax.swing.SwingUtilities

/**
 * La prueba entera en el hilo de ventanas, como en el iPhone, donde todo lo de la pantalla va en uno solo.
 * Sin esto, Compose avisa de los cambios desde el hilo de ventanas mientras la prueba dibuja en otro: con el equipo cargado, una lista
 * se quedaba a veces con el dato de un instante antes (44 de 240 repeticiones; aquí, 0 de 240).
 * No vale para lo que espere a `SwingUtilities.invokeLater`: la prueba ocupa ese hilo.
 */
internal fun enUnHilo(prueba: () -> Unit) {
    if (SwingUtilities.isEventDispatchThread()) return prueba()
    var fallo: Throwable? = null
    SwingUtilities.invokeAndWait { runCatching(prueba).onFailure { fallo = it } }
    fallo?.let { throw it }
}
