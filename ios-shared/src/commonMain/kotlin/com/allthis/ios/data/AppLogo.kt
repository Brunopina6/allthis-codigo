package com.allthis.ios.data

/**
 * Logos de AllThis (Bruno, 17-dic): el 1 por defecto y el 2 opcional. Son dos cosas distintas:
 *  - el logo de dentro de la app (cabecera de Inicio), que se guarda en [AppData.logo] y no depende del tema;
 *  - el icono del sistema (pantalla de inicio del iPhone), que solo iOS puede cambiar y que avisa con su propio mensaje.
 */
object AppLogo {
    const val MAIN = 1
    const val ALT = 2
    val all = listOf(MAIN, ALT)

    /** Nombre del icono alternativo en el catálogo (project.yml: ASSETCATALOG_COMPILER_ALTERNATE_APPICON_NAMES). null = el principal. */
    const val ALT_ICON_NAME = "AppIconLogo2"

    /** Un valor guardado desconocido (una versión futura, un archivo tocado) se ve como el logo 1, sin cambiar lo guardado. */
    fun normalized(stored: Int): Int = if (stored in all) stored else MAIN

    fun label(logo: Int): String = if (normalized(logo) == ALT) "Logo 2 · cristal irisado" else "Logo 1 · principal"

    fun iconNameOf(logo: Int): String? = if (normalized(logo) == ALT) ALT_ICON_NAME else null

    /** Qué logo enseña ahora el icono del sistema, a partir del nombre que da iOS (null = el principal). */
    fun logoOfIcon(name: String?): Int = if (name == ALT_ICON_NAME) ALT else MAIN
}

/** Resultado de pedir a iOS que cambie el icono. */
sealed interface IconChange {
    data object Done : IconChange
    /** Este sistema no permite iconos alternativos (o no es un iPhone). */
    data object Unsupported : IconChange
    data class Failed(val reason: String) : IconChange
}

/** Icono del sistema: UIApplication en el iPhone; en el ordenador (pruebas) no hay icono que cambiar. */
expect object AppIconSystem {
    fun supported(): Boolean

    /** Nombre del icono alternativo activo, o null si está el principal. */
    fun current(): String?

    /** Cambia el icono (null = el principal). iOS enseña su propio aviso; [done] llega en el hilo principal. */
    fun set(name: String?, done: (IconChange) -> Unit)
}
