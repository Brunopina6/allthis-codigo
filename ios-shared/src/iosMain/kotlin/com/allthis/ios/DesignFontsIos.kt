package com.allthis.ios.ui

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.platform.SystemFont
import com.allthis.ios.data.DesignLetter
import com.allthis.ios.data.DesignLetters
import com.allthis.ios.data.letterMissing
import org.jetbrains.skia.FontMgr

// SystemFont está marcada como experimental en Compose 1.9.3: revisar al subir de versión.
@OptIn(ExperimentalTextApi::class)
internal actual fun systemFamily(names: List<String>): FontFamily? = names.firstOrNull { n -> FontMgr.default.matchFamily(n).let { s -> try { s.count() > 0 } finally { s.close() } } }?.let { n ->
    FontFamily(listOf(FontWeight.Normal, FontWeight.Bold).flatMap { w -> listOf(FontStyle.Normal, FontStyle.Italic).map { SystemFont(n, w, it) } })
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
internal actual fun ownFamily(l: DesignLetter): FontFamily? = l.faces.flatMap { f ->
    // Uno que no se abre haría fallar el dibujo entero: se comprueba antes.
    val b = DesignLetters.bytes(f.file)?.takeIf { letterMissing(it, "") != null } ?: return@flatMap emptyList()
    val s = if (f.italic) FontStyle.Italic else FontStyle.Normal
    if (f.axis) listOf(400, 700).map { w -> Font("${f.file}-$w", b, FontWeight(w), s, FontVariation.Settings(FontVariation.weight(w))) } else listOf(Font(f.file, b, FontWeight(f.weight.coerceIn(1, 1000)), s))
}.takeIf { it.isNotEmpty() }?.let { FontFamily(it) }
