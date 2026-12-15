package com.allthis.ios.data

/**
 * Cambia por espacios normales los que no se distinguen a la vista: iOS escribe «1,30 €» con un espacio duro (U+00A0) y hay bancos que
 * usan el estrecho (U+202F). Quita también los de ancho cero. Los saltos de línea se quedan. Siempre con códigos: escritos tal cual,
 * un editor los convirtió en espacios normales y los importes de Atajos dejaron de leerse.
 */
internal fun String.plainSpaces(): String {
    val out = StringBuilder(length)
    for (ch in this) when (ch) {
        '\u200B', '\u2060', '\uFEFF' -> Unit
        '\t', '\u00A0', '\u202F', '\u205F', '\u3000', in '\u2000'..'\u200A' -> out.append(' ')
        else -> out.append(ch)
    }
    return out.toString()
}
