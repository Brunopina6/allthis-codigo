package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import com.allthis.ios.data.LightBelow
import com.allthis.ios.data.LightMatch
import com.allthis.ios.data.LightPick
import com.allthis.ios.data.lightBelow
import com.allthis.ios.data.top
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.VideoEngine
import com.allthis.ios.data.VideoProjects
import com.allthis.ios.data.PhotoColor
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.ToneMap
import com.allthis.ios.data.maybeClear
import com.allthis.ios.data.PhotoFx
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoRenders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/** Cómo se dice con qué se compara. */
internal enum class LightWith(val it: String, val busy: String, val like: String, val lost: String, val empty: String) {
    PHOTO("la foto de debajo", "Comparando las dos fotos…", "a la de debajo", "una de las dos fotos no se puede leer ahora", "Una de las dos fotos es casi toda transparente"),
    VIDEO("el vídeo de debajo", "Comparando con el vídeo…", "a la del vídeo de debajo", "la foto o el vídeo no se pueden leer ahora", "La foto es casi toda transparente"),
    /** Hasta abrir las fotos no se sabe si dejan ver el vídeo. */
    ANY("lo de debajo", "Comparando…", "a la de lo de debajo", "lo de debajo no se puede leer ahora", "La foto es casi toda transparente"),
}
/** Lo encontrado: la luz, o null si ya se parecen. [note]: con qué se ha comparado, si no es evidente. */
internal class LightFound(val light: ItemLight?, val with: LightWith, val note: String = "")
/** Quien propone la luz de una foto según lo que tiene debajo. */
internal class LightMatcher(val with: LightWith, val find: suspend (DesignItem) -> Result<LightFound>)
internal val LightPick.with get() = if (from is LightBelow.Photo) LightWith.PHOTO else LightWith.VIDEO
/** Para cuando se toca algo antes de que acabe. */
internal fun <T> lightNo(t: String) = Result.failure<T>(IllegalStateException(t))
internal const val LIGHT_NONE = "Aquí no se ve nada debajo con qué comparar. No ha cambiado nada."
internal const val LIGHT_MOVED = "Has cambiado algo mientras se comparaba, así que no se ha puesto. Púlsalo otra vez si la quieres."

private const val SIDE = 240
/** En pequeño: un PNG se abre entero, y para el color general sobran píxeles. */
private fun ImageBitmap.look(/** La luz con la que se ve. */ light: ItemLight? = null): LightMatch.Look? {
    val k = minOf(1f, SIDE / maxOf(width, height).toFloat()); val w = maxOf(1, (width * k).roundToInt()); val h = maxOf(1, (height * k).roundToInt())
    val s = ImageBitmap(w, h); Canvas(s).drawImageRect(this, dstSize = IntSize(w, h), paint = Paint().apply { filterQuality = FilterQuality.Medium })
    return LightMatch.look(IntArray(w * h).also { s.readPixels(it); if (light != null) lit(it, light) }).also { s.release() }
}

/** Los colores de [px] con la luz [l], por las mismas cuentas que el dibujo. La transparencia no cambia. */
private fun lit(px: IntArray, l: ItemLight) { val m = l.matrix(); val t = ToneMap.of(l.edit()); val o = FloatArray(3)
    for (i in px.indices) { val c = px[i]; val (r, g, b) = PhotoColor.apply(m, (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f); o[0] = r.coerceIn(0f, 1f); o[1] = g.coerceIn(0f, 1f); o[2] = b.coerceIn(0f, 1f)
        if (t != null) t.apply(o[0], o[1], o[2], o); fun n(v: Float) = (v.coerceIn(0f, 1f) * 255).roundToInt()
        px[i] = (c ushr 24 shl 24) or (n(o[0]) shl 16) or (n(o[1]) shl 8) or n(o[2]) } }

/** De [l], los archivos que dejan ver lo de detrás. Los que no se pueden abrir, no: si se eligen, se dirá. */
internal suspend fun clearOnes(id: String, l: List<DesignItem>): Set<String> = if (l.isEmpty()) emptySet() else PhotoRenders.one {
    l.filter { i -> DesignImages.load(id, i.image!!, SIDE, "-luz")?.let { b -> val px = IntArray(b.width * b.height); b.readPixels(px); b.release(); px.count { it ushr 24 < 250 } > px.size / 50 } == true }.map { it.file!! }.toSet() }

/** La luz que se propone para [i], puesta encima de [p] tal como está en [e]. Dentro, null si ya se parecen; fallo si alguna de las dos no se puede leer. */
internal suspend fun lightFor(p: PhotoProject, e: PhotoEdit, i: DesignItem): Result<ItemLight?> {
    // Sin marco ni texturas, que no son la luz de la foto.
    return compared(p.id, i, LightWith.PHOTO) { out -> if (PhotoProjects.renderSmall(p, e.copy(layers = null, fx = PhotoFx()), SIDE, 1f, out) == null) PhotoProjects.bytesOf(out)?.decodeToImageBitmap() else null }
}

/** Lo mismo en un diseño o en un vídeo, con lo que se ha elegido de debajo. */
internal suspend fun lightFrom(id: String, pick: LightPick, i: DesignItem): Result<ItemLight?> = when (val f = pick.from) {
    is LightBelow.Photo -> compared(id, i, LightWith.PHOTO, f.item.light) { DesignImages.load(id, f.item.image!!.copy(cut = null), SIDE, "-luz") }
    is LightBelow.Clip -> {
        // Fuera del turno de los dibujos: sacar un fotograma puede tardar.
        val shot = withContext(Dispatchers.Default) { try { VideoEngine.frameAt(VideoProjects.dir(id) + "/" + f.clip.file, f.at, SIDE) { isActive } } catch (x: CancellationException) { throw x } catch (_: Exception) { null } }
        compared(id, i, LightWith.VIDEO) { out -> val raw = AppDisk.caches() + "/luz-$id.jpg"
            try { if (shot != null && AppDisk.writeBytes(raw, shot) && PhotoEngine.size(raw)?.let { (w, h) -> PhotoEngine.render(raw, PhotoGeometry.plan(w, h, f.clip.color ?: PhotoEdit(), SIDE), 1f, out) == null } == true) PhotoProjects.bytesOf(out)?.decodeToImageBitmap() else null } finally { AppDisk.delete(raw) } }
    }
}

/** [under] abre lo de debajo, con su transparencia, y puede usar ese archivo temporal; null si no se puede. [light]: la que lleva puesta. */
private suspend fun compared(id: String, i: DesignItem, with: LightWith, light: ItemLight? = null, under: (String) -> ImageBitmap?): Result<ItemLight?> {
    fun no(t: String = "No se ha podido comparar: ${with.lost}. No ha cambiado nada.") = Result.failure<ItemLight?>(IllegalStateException(t))
    return PhotoRenders.one {
        val out = AppDisk.caches() + "/luz-$id.png"
        try {
            val low = (under(out) ?: return@one no()).let { b -> b.look(light).also { b.release() } }
            // La foto entera, sin su recorte.
            val top = (DesignImages.load(id, DesignImage(i.file!!, i.fileW, i.fileH), SIDE, "-luz") ?: return@one no()).let { b -> b.look().also { b.release() } }
            if (low == null || top == null) no("${with.empty} y no hay con qué comparar. No ha cambiado nada.") else Result.success(LightMatch.match(top, low))
        } catch (x: CancellationException) { throw x } catch (x: Exception) { no() } finally { AppDisk.delete(out) }
    }
}

/** Con qué se iguala en un vídeo la foto [i], si hay algo debajo. Con el vídeo en marcha se queda como estaba: la cuenta de verdad se hace al pulsar. */
@Composable
internal fun rememberVideoLight(desk: VideoDesk, i: DesignItem, chosen: () -> Set<Int>): LightMatcher? {
    val last = remember(desk, i.id) { longArrayOf(-1) }; if (!desk.playing || last[0] < 0) last[0] = desk.spotted
    val edit = desk.project.edit; val with = remember(edit, i.id, last[0]) { val doubt = desk.sheet.maybeClear(i.id).map { it.file!! }.toSet(); val a = desk.below(i.id, last[0])?.with; val b = if (doubt.isEmpty()) a else desk.below(i.id, last[0], doubt)?.with; if (a == null || b == null || a == b) a ?: b else LightWith.ANY } ?: return null
    val now by rememberUpdatedState(chosen)
    return remember(desk, i.id, with) { LightMatcher(with) { x -> desk.pause(); desk.settle(); desk.match(x) { now() } } }
}
private fun VideoDesk.below(id: Int, t: Long, clear: Set<String> = emptySet()): LightPick? = plan?.let { project.edit.lightBelow(id, sheet, it, project.sources, t, clear) }
private suspend fun VideoDesk.match(x: DesignItem, chosen: () -> Set<Int>): Result<LightFound> {
    val h = project.history; val t = spotted; fun moved() = busy || project.history != h || spotted != t || playing || chosen() != setOf(x.id)
    val clear = clearOnes(id, sheet.maybeClear(x.id)); if (moved()) return lightNo(LIGHT_MOVED)
    val p = below(x.id, t, clear) ?: return lightNo(LIGHT_NONE); val from = p.from
    val note = listOfNotNull(when { p.alone -> null; from is LightBelow.Photo -> sheet.titles()[from.item.id]?.let { "Comparada con «$it»." }; from is LightBelow.Clip && from.top -> edit.top(from.clip.id)?.let { "Comparada con «${nameOf(it)}»." }; else -> "Comparada con el vídeo principal." }, "Comparada con lo que hay debajo cuando aparece.".takeIf { p.late }).joinToString(" ")
    val r = lightFrom(id, p, x); return if (moved()) lightNo(LIGHT_MOVED) else r.map { LightFound(it, p.with, note) }
}
