package com.allthis.ios.ui

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.SystemFont
import org.jetbrains.skia.FontMgr

// SystemFont está marcada como experimental en Compose 1.9.3: revisar al subir de versión.
@OptIn(ExperimentalTextApi::class)
internal actual fun systemFamily(names: List<String>): FontFamily? = names.firstOrNull { n -> FontMgr.default.matchFamily(n).let { s -> try { s.count() > 0 } finally { s.close() } } }?.let { n ->
    FontFamily(listOf(FontWeight.Normal, FontWeight.Bold).flatMap { w -> listOf(FontStyle.Normal, FontStyle.Italic).map { SystemFont(n, w, it) } })
}
