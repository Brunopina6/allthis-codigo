package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Dp
import com.allthis.ios.data.CaptionBack
import com.allthis.ios.data.CaptionPlace
import com.allthis.ios.data.CaptionStyle
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShape
import kotlin.math.min

/** Un subtítulo, dibujado con lo mismo que un texto de Diseño: así la vista previa y el archivo son iguales. */
internal object CaptionInk {
    /** El número del fondo, para que no coincida con el de ningún texto. */
    private const val BOX = 500_000_000
    /** Lo que ocupa a lo ancho, y a lo alto como mucho, en partes del vídeo. Con más texto, la letra baja. */
    private const val WIDE = 0.88f; private const val TALL = 0.45f
    /** Del borde del vídeo. */
    private const val MARGIN = 0.05f

    /** Lo que hay que dibujar para decir [text], de atrás hacia delante, ya medido. [id]: el de [captionLayer]. En el hilo de la interfaz. */
    fun items(id: Int, text: String, s: CaptionStyle, p: DesignPage, m: TextMeasurer): List<DesignItem> {
        val w = p.width.toFloat(); val h = p.height.toFloat(); val font = s.size * min(w, h); val dark = light(s.ink) < 0.4f; val under = if (dark) 0xFFFFFFFF else 0xFF000000
        val t = DesignDraw.fitted(DesignItem(id, DesignKind.TEXT, w / 2, h / 2, w * WIDE, font, color = s.ink, text = text, fontSize = font, bold = s.bold, room = h * TALL, roomFont = font, edge = if (s.back == CaptionBack.EDGE) 0.07f else 0f, edgeColor = under), m)
        val pad = t.fontSize * 0.25f; val half = t.h / 2 + pad
        val put = t.copy(y = when (s.place) { CaptionPlace.BOTTOM -> h * (1 - MARGIN) - half; CaptionPlace.MIDDLE -> h / 2; CaptionPlace.TOP -> h * MARGIN + half })
        val b = if (s.back == CaptionBack.BOX) DesignDraw.letters(put, m) else null
        return listOfNotNull(b?.let { DesignItem(id + BOX, DesignKind.SHAPE, (it.left + it.right) / 2, put.y, min(w, it.right - it.left + 4 * pad), 2 * half, opacity = 0.62f, color = under, shape = DesignShape.ROUND) }, put)
    }
    /** De 0 a 1, lo claro que se ve un color. */
    private fun light(c: Long) = (((c shr 16) and 255) * 0.299f + ((c shr 8) and 255) * 0.587f + (c and 255) * 0.114f) / 255f
}

/** El subtítulo que toca ahora, sobre el vídeo. No se toca: se cambia en su lista. */
@Composable
internal fun VideoCaptionLine(desk: VideoDesk, measurer: TextMeasurer, margin: Dp, modifier: Modifier) {
    val s = desk.said ?: return; val style = desk.edit.captions?.style ?: return; val sheet = desk.sheet; val w = sheet.width; val h = sheet.height
    val page = remember(s.id, s.text, style, w, h, measurer) { DesignPage(w, h, null).let { p -> p.copy(items = CaptionInk.items(1, s.text, style, p, measurer)) } }
    DesignOver(page, { null }, margin, measurer, modifier.semantics { contentDescription = "Subtítulo: ${s.text}" }.testTag("video-subtitulo"))
}
