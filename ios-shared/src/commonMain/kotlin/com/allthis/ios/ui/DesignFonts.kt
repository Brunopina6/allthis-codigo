package com.allthis.ios.ui

import androidx.compose.ui.text.font.FontFamily
import com.allthis.ios.data.DesignFace
import com.allthis.ios.data.DesignFont
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignLetter
import com.allthis.ios.data.DesignLetters

/** La primera letra de [names] que tiene este aparato, o null. No se incluye ninguna en la app: son las del sistema. */
internal expect fun systemFamily(names: List<String>): FontFamily?

/** La letra propia [l], con las variantes que se puedan leer; null si ninguna. */
internal expect fun ownFamily(l: DesignLetter): FontFamily?

/** Letras del estudio que existen aquí. Se buscan una vez y siempre en el hilo de la interfaz. */
internal object DesignFonts {
    private val found = mutableMapOf<DesignFont, FontFamily?>()
    fun family(f: DesignFont): FontFamily? = if (f == DesignFont.SYSTEM) FontFamily.Default else found.getOrPut(f) { systemFamily(f.families) }
    private val mine = mutableMapOf<List<DesignFace>, FontFamily>()
    private var asOf = 0
    fun family(l: DesignLetter): FontFamily? = DesignLetters.erased.let { if (it != asOf) { asOf = it; mine.clear() }; mine[l.faces] } ?: ownFamily(l)?.also { mine[l.faces] = it }
    /** La de un texto. Si falta el archivo de la suya, la del sistema: el panel de letras lo dice. */
    fun family(i: DesignItem): FontFamily = i.own?.let(::family) ?: family(i.font) ?: FontFamily.Default
    fun available(): List<DesignFont> = DesignFont.entries.filter { family(it) != null }
}
