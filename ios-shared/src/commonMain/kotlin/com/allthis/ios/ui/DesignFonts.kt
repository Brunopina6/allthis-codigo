package com.allthis.ios.ui

import androidx.compose.ui.text.font.FontFamily
import com.allthis.ios.data.DesignFont

/** La primera letra de [names] que tiene este aparato, o null. No se incluye ninguna en la app: son las del sistema. */
internal expect fun systemFamily(names: List<String>): FontFamily?

/** Letras del estudio que existen aquí. Se buscan una vez y siempre en el hilo de la interfaz. */
internal object DesignFonts {
    private val found = mutableMapOf<DesignFont, FontFamily?>()
    fun family(f: DesignFont): FontFamily? = if (f == DesignFont.SYSTEM) FontFamily.Default else found.getOrPut(f) { systemFamily(f.families) }
    fun available(): List<DesignFont> = DesignFont.entries.filter { family(it) != null }
}
