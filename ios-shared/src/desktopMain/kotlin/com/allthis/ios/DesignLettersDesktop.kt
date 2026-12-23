package com.allthis.ios.data

import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr

internal actual fun letterMissing(bytes: ByteArray, text: String): String? {
    val d = Data.makeFromBytes(bytes)
    val t = try { FontMgr.default.makeFromData(d) } catch (e: Exception) { null } finally { d.close() } ?: return null
    return try { if (t.glyphsCount == 0) null else text.filter { t.getUTF32Glyph(it.code) == 0.toShort() } } finally { t.close() }
}

internal actual object LetterPicker {
    /** Lo que «elige» la persona en las pruebas. */
    var picked: List<String> = emptyList()
    actual fun pick(onPicked: (List<String>) -> Unit) = onPicked(picked)
}
