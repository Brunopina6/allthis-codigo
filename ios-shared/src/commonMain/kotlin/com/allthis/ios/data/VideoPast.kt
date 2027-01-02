package com.allthis.ios.data

// Fotomontaje, bloque M5 en Vídeo: el historial de una capa de encima. Además de cómo era ([ItemPast]), cuándo se veía y cómo se movía.

/** El tiempo que tenía una capa: [old], como se guardó; [now], en los trozos de ahora, o null si el suyo ya no está. */
class LayerTime(val old: VideoSpan, val now: VideoSpan?)

/** [states]: los pasos del proyecto, del más viejo al de ahora. [sheet]: las capas de ahora, con la forma del vídeo. */
class VideoPast(private val states: List<VideoEdit>, private val sheet: DesignPage) {
    private val past = ItemPast(states.mapIndexed { k, e -> if (k == states.lastIndex) sheet else e.layers?.page }, alike = ::alike)
    private val edit get() = states.last()

    /** El tiempo [s] del paso [j], como ha ido quedando hasta el [k] al cambiar los trozos, igual que el de las demás capas. */
    private fun led(s: VideoSpan, j: Int, k: Int): VideoSpan? {
        if (s.clip == VideoSpan.WHOLE) return s; var x = s
        for (n in j + 1..k) { val was = states[n - 1].clips; val now = states[n].clips; if (was == now) continue
            val c = was.firstOrNull { it.id == x.clip }; val d = now.firstOrNull { it.id == x.clip }
            // Cambiar un vídeo por otro tiene su propia cuenta.
            x = if (c != null && d != null && c.file != d.file) ClipSwap(c, d).span(x) else states[n].rehook(was)(x) ?: return null }
        return x
    }
    private fun VideoEdit.sameTime(a: VideoSpan, b: VideoSpan) = startOf(a) == startOf(b) && endOf(a) == endOf(b)

    /** La [id] del paso [k] es la [was] del [j], recuperada: también se ve a la vez y se mueve igual. Si su trozo ya no estaba, dura lo mismo. */
    private fun alike(j: Int, was: Int, k: Int, id: Int): Boolean { val a = states[j].layers?.span(was) ?: return true; val b = states[k].layers?.span(id) ?: return true; val l = led(a, j, k)
        return if (l == null) a.length == b.length && a.motion == b.motion else states[k].sameTime(l, b) && l.motion == b.motion }

    /** Lo que cambió de tiempo o de animación en el paso [k]. Mover o partir un trozo no es un cambio de la capa. */
    private fun timed(k: Int, was: Int, id: Int): List<String> {
        val a = states[k - 1].layers?.span(was) ?: return emptyList(); val b = states[k].layers?.span(id) ?: return emptyList()
        val l = led(a, k - 1, k); val moved = l == null || !states[k].sameTime(l, b); val p = (l ?: a).motion ?: VideoMotion(); val q = b.motion ?: VideoMotion()
        // Al adelantar el principio, los puntos se corren para seguir en su imagen: eso no es tocarlos.
        fun keys(m: VideoMotion) = if (moved) m.keys.map { it.copy(at = 0) } else m.keys
        return listOfNotNull(TIME.takeIf { moved }, MOTION.takeIf { p.copy(keys = emptyList()) != q.copy(keys = emptyList()) }, KEYS.takeIf { keys(p) != keys(q) })
    }

    /** En un conjunto, el tiempo y la animación son de todas a la vez: volver una atrás no los cambia, así que tampoco salen. */
    fun together(id: Int) = (sheet.item(id)?.group ?: 0) != 0
    /** Los pasos de la capa [id], el último primero. */
    fun of(id: Int): List<ItemStep> = past.of(id, if (together(id)) null else ::timed)
    /** Las quitadas, la última primero. */
    fun gone(): List<GoneItem> = past.gone()
    fun time(s: ItemStep): LayerTime? = time(s.step, s.id)
    fun time(g: GoneItem): LayerTime? = time(g.step, g.item.id)
    private fun time(step: Int, id: Int) = states.getOrNull(step)?.layers?.span(id)?.let { LayerTime(it, led(it, step, states.lastIndex)) }

    /** Volver a [s] dejaría la capa [id] igual que está. */
    fun same(id: Int, s: ItemStep): Boolean { val i = sheet.item(id) ?: return false; if (ItemPast.changes(s.item, i).isNotEmpty()) return false; if (together(id)) return true
        val a = time(s) ?: return true; val b = edit.layers?.span(id) ?: return true; return (a.now ?: a.old).motion == b.motion && (a.now == null || edit.sameTime(a.now, b)) }
    /** De cuándo a cuándo se vería, con los trozos de ahora. Null si el suyo ya no está o si va en un conjunto. */
    fun range(id: Int, s: ItemStep): Pair<Long, Long>? = if (together(id)) null else time(s)?.now?.let { edit.startOf(it) to edit.endOf(it) }

    fun range(g: GoneItem): Pair<Long, Long>? = time(g)?.now?.let { edit.startOf(it) to edit.endOf(it) }
    /** El trozo en el que se veía entonces ya no está. */
    fun adrift(id: Int, s: ItemStep) = !together(id) && time(s)?.let { it.now == null } == true

    companion object { const val TIME = "Cuándo se ve"; const val MOTION = "Animación"; const val KEYS = "Puntos" }
}

private fun VideoEdit.respan(id: Int, f: (VideoSpan) -> VideoSpan): VideoEdit { val l = layers ?: return this; return copy(layers = VideoLayers.clean(l.page, l.spans.map { if (it.item == id) f(it).copy(item = id) else it })) }

/** La capa [id] de [sheet], como era en [then], y con su tiempo y su animación de entonces. Si su trozo ya no está, se queda donde está ahora. */
fun VideoEdit.backLayer(sheet: DesignPage, id: Int, then: DesignItem, time: LayerTime?): VideoEdit {
    val e = paged(sheet.edit(id) { it.back(then) }, 0); return if (time == null || (sheet.item(id)?.group ?: 0) != 0) e else e.respan(id) { time.now ?: it.copy(motion = time.old.motion) }
}
/** Vuelve a poner una quitada, cuando se veía; si su trozo ya no está, desde [at] y durante lo mismo. Devuelve también su número. Null si no cabe. */
fun VideoEdit.bringLayer(sheet: DesignPage, g: GoneItem, time: LayerTime?, at: Long): Pair<VideoEdit, Int>? {
    if (sheet.items.size >= VideoLayers.LIMIT) return null; val (clip, from) = hook(at) ?: return null
    val p = sheet.bring(g); val id = p.items.firstOrNull { sheet.item(it.id) == null }?.id ?: return null
    return paged(p, at).let { e -> if (time == null) e else e.respan(id) { time.now ?: time.old.copy(clip = clip, at = from) } } to id
}
