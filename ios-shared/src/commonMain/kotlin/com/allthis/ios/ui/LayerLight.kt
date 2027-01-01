package com.allthis.ios.ui

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.unit.IntSize
import org.jetbrains.compose.resources.decodeToImageBitmap
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.ItemLight
import com.allthis.ios.data.LightMatch
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoFx
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

private const val SIDE = 240
/** En pequeño: un PNG se abre entero, y para el color general sobran píxeles. */
private fun ImageBitmap.look(): LightMatch.Look? {
    val k = minOf(1f, SIDE / maxOf(width, height).toFloat()); val w = maxOf(1, (width * k).roundToInt()); val h = maxOf(1, (height * k).roundToInt())
    val s = ImageBitmap(w, h); Canvas(s).drawImageRect(this, dstSize = IntSize(w, h), paint = Paint().apply { filterQuality = FilterQuality.Medium })
    return LightMatch.look(IntArray(w * h).also { s.readPixels(it) }).also { s.release() }
}

/** La luz que se propone para [i], puesta encima de [p] tal como está en [e]. Dentro, null si ya se parecen; fallo si alguna de las dos no se puede leer. */
internal suspend fun lightFor(p: PhotoProject, e: PhotoEdit, i: DesignItem): Result<ItemLight?> {
    fun no(t: String = "No se ha podido comparar: una de las dos fotos no se puede leer ahora. No ha cambiado nada.") = Result.failure<ItemLight?>(IllegalStateException(t))
    return PhotoRenders.one {
        // En PNG: lo transparente no es blanco. Sin marco ni texturas, que no son la luz de la foto.
        val out = AppDisk.caches() + "/luz-${p.id}.png"
        try {
            val under = ((if (PhotoProjects.renderSmall(p, e.copy(layers = null, fx = PhotoFx()), SIDE, 1f, out) != null) null else PhotoProjects.bytesOf(out))?.decodeToImageBitmap() ?: return@one no()).let { b -> b.look().also { b.release() } }
            // La foto entera, sin su recorte.
            val top = (DesignImages.load(p.id, DesignImage(i.file!!, i.fileW, i.fileH), SIDE, "-luz") ?: return@one no()).let { b -> b.look().also { b.release() } }
            if (under == null || top == null) no("Una de las dos fotos es casi toda transparente y no hay con qué comparar. No ha cambiado nada.") else Result.success(LightMatch.match(top, under))
        } catch (x: CancellationException) { throw x } catch (x: Exception) { no() } finally { AppDisk.delete(out) }
    }
}
