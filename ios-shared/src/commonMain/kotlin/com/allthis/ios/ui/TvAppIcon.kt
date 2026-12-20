package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.allthis.ios.adb.AppIcon
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap

@OptIn(ExperimentalResourceApi::class)
private fun bitmap(b: ByteArray?): ImageBitmap? = b?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() }

/** Icono de una aplicación del TV. Sin descripción: el nombre va al lado. Si la imagen no se puede abrir, no ocupa sitio. */
@Composable
internal fun TvAppIcon(icon: AppIcon, modifier: Modifier = Modifier) {
    val front = remember(icon) { bitmap(icon.image) } ?: return
    val back = remember(icon) { bitmap(icon.back) }
    val shape = RoundedCornerShape(10.dp)
    if (!icon.layered) { Image(front, null, modifier.height(44.dp).widthIn(max = 80.dp).clip(shape), contentScale = ContentScale.Fit); return }
    // Las capas miden 108 y Android solo enseña las 72 del centro.
    Box(modifier.size(44.dp).clip(shape).background(icon.color?.let { Color(it) } ?: Color.Transparent)) {
        back?.let { Image(it, null, Modifier.fillMaxSize().scale(1.5f)) }
        Image(front, null, Modifier.fillMaxSize().scale(1.5f))
    }
}
