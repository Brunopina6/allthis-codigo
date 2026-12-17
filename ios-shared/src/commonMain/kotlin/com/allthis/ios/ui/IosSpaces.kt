package com.allthis.ios.ui

import com.allthis.ios.Screen

/**
 * Espacio de Inicio que solo existe en el iPhone (no está en el árbol de módulos compartido con Android, que no cambia).
 * [styleId]: nodo cuyo icono y colores toma la ficha.
 */
data class IosSpace(val id: String, val label: String, val styleId: String, val screen: Screen)

object IosSpaces {
    val all: List<IosSpace> = listOf(
        IosSpace("ios.nearby", "A mi alrededor", "auto.places", Screen.Nearby),
    )
}
