package com.allthis.ios.data

/** En el ordenador (pruebas y capturas) no hay icono del sistema: se dice que no se puede, sin simular el cambio. */
actual object AppIconSystem {
    actual fun supported(): Boolean = false

    actual fun current(): String? = null

    actual fun set(name: String?, done: (IconChange) -> Unit) = done(IconChange.Unsupported)
}
