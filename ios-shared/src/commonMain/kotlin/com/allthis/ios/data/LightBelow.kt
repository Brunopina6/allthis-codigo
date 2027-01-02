package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// Fotomontaje: con qué se compara una foto para igualar su luz, en un diseño y en un vídeo.

/** Algo que se ve debajo de una foto. [box]: dónde está; [solid]: tapa del todo lo que tiene detrás; [from]: null, tapa pero no sirve para comparar. */
internal class LightBelow(val box: DesignItem, val solid: Boolean, val from: From?) {
    sealed interface From
    /** Una foto, con su propia luz. */
    class Photo(val item: DesignItem) : From
    /** El fotograma [at] del archivo de un trozo, con el color del trozo. [top]: es un vídeo puesto encima. */
    class Clip(val clip: VideoClip, val at: Long, val top: Boolean) : From
    fun hits(x: Float, y: Float) = if (from == null) box.covers(x, y) else box.hits(x, y)
}

/** Lo elegido entre lo que hay debajo. [alone]: no había otra cosa; [late]: en la marca la foto no se ve, y se ha mirado cuando aparece. */
internal class LightPick(val from: LightBelow.From, val alone: Boolean, val late: Boolean = false)

/** Puntos por lado que se miran en la foto de encima. */
private const val GRID = 9
/** Con menos opacidad, no cuenta. */
private const val FAINT = 0.05f

/** De lo que hay debajo ([below], de atrás hacia delante), con qué se compara [i]: lo que tapa del todo y se ve al menos en media foto; si nada llega, lo que más se vea. Fuera de la hoja no cuenta. */
private fun DesignPage.choose(i: DesignItem, below: List<LightBelow>, late: Boolean = false): LightPick? {
    val r = i.rotation * PI / 180; val c = cos(r); val s = sin(r); val seen = IntArray(below.size); var dots = 0
    for (n in 0 until GRID * GRID) { val dx = ((n % GRID + 0.5) / GRID - 0.5) * i.w; val dy = ((n / GRID + 0.5) / GRID - 0.5) * i.h; val x = (i.x + dx * c - dy * s).toFloat(); val y = (i.y + dx * s + dy * c).toFloat()
        if (x < 0 || y < 0 || x > width || y > height) continue
        dots++; for (k in below.indices.reversed()) if (below[k].hits(x, y)) { seen[k]++; if (below[k].solid) break } }
    val good = below.indices.reversed().filter { seen[it] > 0 && below[it].from != null }
    // maxBy se queda con el primero de los iguales: el de más adelante. Entre uno que deja ver lo de detrás y otro que no, el que no.
    val best = good.filter { below[it].solid }.maxByOrNull { seen[it] }?.takeIf { seen[it] * 2 >= dots } ?: good.sortedByDescending { below[it].solid }.maxByOrNull { seen[it] } ?: return null
    return LightPick(below[best].from!!, good.size == 1, late)
}

/** Lo que hay en la hoja detrás de [id] y puede verse o tapar. [clear]: archivos de foto que dejan ver lo de detrás. */
private fun DesignPage.under(id: Int, clear: Set<String>) = items.takeWhile { it.id != id }.mapNotNull { i -> val full = i.opacity > 0.9f && i.mix == TopMix.NORMAL
    if (i.empty || i.opacity <= FAINT) null else if (i.kind == DesignKind.IMAGE) LightBelow(i, full && i.cut == null && i.file !in clear, LightBelow.Photo(i))
    else if (i.kind == DesignKind.SHAPE && full && i.soft == 0f && i.color ushr 24 == 255L && (i.color2 ?: i.color) ushr 24 == 255L) LightBelow(i, true, null) else null }

/** Las fotos detrás de [id] que pueden ser transparentes: hay que abrirlas para saberlo. */
internal fun DesignPage.maybeClear(id: Int): List<DesignItem> = items.takeWhile { it.id != id }.filter { it.kind == DesignKind.IMAGE && it.cut == null && it.opacity > FAINT && it.file?.let(DesignProjects::opensWhole) == true }.distinctBy { it.file }

/** La foto que tiene debajo la foto [id]; null si no hay ninguna. */
internal fun DesignPage.lightBelow(id: Int, clear: Set<String> = emptySet()): LightPick? = item(id)?.let { choose(it, under(id, clear)) }

/** El trozo que más se ve en [t] y cuánto lleva: hasta la mitad de una transición, el que sale. */
private fun VideoEdit.mostly(t: Long): Pair<Int, Long>? = at(t)?.let { (n, into) -> if (n > 0 && into < laps[n] / 2) n - 1 to t - starts[n - 1] else n to into }

/** Lo que tiene debajo la foto [id] en [mark], o en cuanto aparece si ahí no se ve: el trozo, un vídeo de encima u otra foto. [page]: las capas a la medida de [plan]. */
internal fun VideoEdit.lightBelow(id: Int, page: DesignPage, plan: VideoPlan, sources: List<VideoSource>, mark: Long, clear: Set<String> = emptySet()): LightPick? {
    val all = over(plan.frame, page); val own = all.firstOrNull { it.id == id } ?: return null
    val t = if (mark in own.start until own.start + own.length) mark else own.start; val on = all.filter { t in it.start until it.start + it.length }.associateBy { it.id }
    // Lo que va por puntos, donde está en ese momento; lo que ahí no se ve, fuera.
    val p = units.fold(page.copy(items = page.items.filter { it.id in on })) { q, u -> val o = on[u.id]; val keys = o?.move?.motion?.keys.orEmpty(); if (o == null || keys.isEmpty()) q else (keys.keyOn(t - o.start, plan.frame) ?: keys.keyAt(t - o.start))?.let { k -> q.posed(u.ids, k).let { z -> if (k.alpha > FAINT) z else z.copy(items = z.items.filter { it.id !in u.ids || it.id == id }) } } ?: q }
    val k = page.width / plan.width.toFloat(); fun source(c: VideoClip) = sources.firstOrNull { it.file == c.file }
    fun shot(c: VideoClip, s: VideoSource, into: Long, top: Boolean) = LightBelow.Clip(c, (c.source(into).coerceIn(c.from, max(c.from, c.to - 1)) / s.frame * s.frame).coerceIn(0, max(0, s.duration - 1)), top)
    val base = mostly(t)?.let { (n, into) -> val c = clips[n]; source(c)?.let { s -> val b = VideoPlan.of(VideoEdit(listOf(c.copy(fx = null, pass = null))), listOf(s), like = plan)!!.parts[0]
        LightBelow(DesignItem(0, DesignKind.SHAPE, (b.x + b.w / 2) * k, (b.y + b.h / 2) * k, b.w * k, b.h * k), true, shot(c, s, into, false)) } }
    // Con un color quitado no sirve: la tela verde mandaría sobre la persona.
    val above = tops.mapNotNull { v -> val (a, b) = framed(startOf(v), endOf(v), plan.frame); val s = source(v.clip); if (s == null || t !in a until b || v.alpha <= FAINT || v.hole != null) null else { val (w, h) = v.box(s, plan.width, plan.height)
        LightBelow(DesignItem(0, DesignKind.SHAPE, v.x * page.width, v.y * page.height, w * k, h * k, v.angle), v.alpha > 0.9f && v.mix == TopMix.NORMAL && v.mask == null, shot(v.clip, s, t - startOf(v), true)) } }
    return p.item(id)?.let { p.choose(it, listOfNotNull(base) + above + p.under(id, clear), t != mark) }
}
