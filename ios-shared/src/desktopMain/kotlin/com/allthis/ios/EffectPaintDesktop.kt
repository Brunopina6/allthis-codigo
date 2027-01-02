package com.allthis.ios.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asComposeColorFilter
import androidx.compose.ui.graphics.asSkiaColorFilter
import androidx.compose.ui.graphics.toArgb
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageFilter

internal actual fun blurPaint(sigma: Float) = Paint().apply { asFrameworkPaint().imageFilter = ImageFilter.makeBlur(sigma, sigma, FilterTileMode.DECAL) }

internal actual fun shadowPaint(dx: Float, dy: Float, sigma: Float, color: Color) = Paint().apply { asFrameworkPaint().imageFilter = ImageFilter.makeDropShadowOnly(dx, dy, sigma, sigma, color.toArgb()) }

private val same = ByteArray(256) { it.toByte() }
internal actual fun ColorFilter.thenLines(red: ByteArray, green: ByteArray, blue: ByteArray) = org.jetbrains.skia.ColorFilter.makeComposed(org.jetbrains.skia.ColorFilter.makeTableARGB(same, red, green, blue), asSkiaColorFilter()).asComposeColorFilter()
