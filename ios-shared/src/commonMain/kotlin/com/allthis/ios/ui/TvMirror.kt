package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.adb.MirrorMode
import com.allthis.ios.adb.MirrorSession
import com.allthis.ios.adb.ScrcpyControl.Touch
import com.allthis.ios.adb.TvMirror
import com.allthis.ios.adb.VideoFeed

/** ¿Se puede ver vídeo aquí? En el iPhone, sí; en el ordenador de pruebas no hay descodificador. */
internal expect val canShowVideo: Boolean

/** Dibuja el vídeo que llega a [feed]. Los toques los recoge quien la pone, no ella. */
@Composable
internal expect fun TvVideo(feed: VideoFeed, modifier: Modifier)

@Composable
private fun Nota(text: String, modifier: Modifier = Modifier, color: Color = AllThisColors.InkSoft) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier.padding(top = 4.dp))

/** «En directo»: la pantalla del TV en el iPhone, tocándola. El ratón está en el mando. Se apaga al cambiar de pestaña, desconectar o salir. */
@Composable
internal fun MirrorTab(m: TvMirror) {
    val s by m.state.collectOnUi()
    AllThisCard(Modifier.fillMaxWidth().testTag("directo")) {
        Text("Pantalla en directo", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AllThisColors.Ink)
        s.error?.let { Nota(it, Modifier.testTag("directo-error"), AllThisColors.Danger) }
        when {
            s.mode != MirrorMode.Screen -> {
                Nota("Se copia en el TV un programa libre, scrcpy, que se borra solo. No se instala nada. La imagen va por tu Wi-Fi, no se guarda y no lleva sonido. Las películas y la TV de pago pueden salir en negro.")
                Nota("Sin probar todavía en un televisor real. Puede que el TV te pida permiso otra vez.")
                PrimaryButton("Ver la pantalla", { m.start(MirrorMode.Screen) }, Modifier.padding(top = 8.dp).testTag("directo-ver"))
            }
            !s.live -> {
                Nota((s.status ?: "Preparando") + "…", Modifier.testTag("directo-estado"), AllThisColors.Ink)
                SubtleButton("Cancelar", m::stop, Modifier.testTag("directo-parar"))
            }
            else -> s.session?.let { ses ->
                Nota("Toca o arrastra sobre la imagen, como si fuera la pantalla del TV. Para moverte por los menús va mejor el mando.")
                val w = s.width.coerceAtLeast(1); val h = s.height.coerceAtLeast(1)
                Box(
                    Modifier.padding(top = 8.dp).fillMaxWidth().aspectRatio(w.toFloat() / h).clip(RoundedCornerShape(12.dp)).background(Color.Black).testTag("directo-imagen")
                        .semantics { contentDescription = "Pantalla del televisor en directo" },
                ) {
                    if (canShowVideo) key(ses) { TvVideo(ses.feed, Modifier.fillMaxSize()) } else Text("Vídeo $w × $h", color = Color.White, modifier = Modifier.align(Alignment.Center))
                    // Encima del vídeo: los toques son de Compose y no mueven la lista.
                    Box(Modifier.fillMaxSize().pointerInput(ses) { tvTouches(ses) })
                }
                SubtleButton("Parar", m::stop, Modifier.testTag("directo-parar"))
            }
        }
    }
}

/** Un dedo sobre la imagen, tal cual. Siempre termina soltando, también si el gesto se interrumpe. */
private suspend fun PointerInputScope.tvTouches(m: MirrorSession) = awaitEachGesture {
    val down = awaitFirstDown()
    down.consume()
    var at = down.position
    fun send(a: Touch) = m.touch(a, at.x / size.width.coerceAtLeast(1), at.y / size.height.coerceAtLeast(1))
    send(Touch.Down)
    try {
        while (true) {
            val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            c.consume()
            if (!c.pressed) break
            if (c.position != at) { at = c.position; send(Touch.Move) }
        }
    } finally { send(Touch.Up) }
}
