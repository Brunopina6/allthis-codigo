package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.max

// Fotomontaje, bloque M5: el historial de una sola capa. No se guarda nada nuevo: sale de los pasos que ya tiene el proyecto, hasta donde está
// «Deshacer». Volver una capa atrás es un paso más, así que también se deshace.

/** Una capa después de un paso: qué se hizo y cómo quedó, con las medidas de la página de ahora. [step] e [id]: el paso en el que seguía así y el número que tenía. */
class ItemStep(val what: String, val item: DesignItem, val step: Int = 0, val id: Int = item.id)
/** Una capa que se quitó y en qué puesto estaba. [step]: el último paso en el que estaba. */
class GoneItem(val item: DesignItem, val at: Int, val step: Int = 0)

/**
 * El pasado de una página. [pages]: cómo era en cada paso del proyecto, del más viejo al de ahora; null si entonces no había. [adapts]: si cambia de medidas es
 * porque se adaptó, con sus propias reglas ([DesignAdapt]), y no porque se recortó la foto de debajo. [others]: las demás páginas en cada paso.
 */
class ItemPast(private val pages: List<DesignPage?>, private val adapts: Boolean = false, private val others: List<List<DesignPage>> = emptyList(),
    /** Además de verse igual, la del paso y el número primeros es la que vuelve en los segundos. */ private val alike: (Int, Int, Int, Int) -> Boolean = { _, _, _, _ -> true }) {
    private val items = pages.map { p -> p?.items.orEmpty().associateBy { it.id } }
    /** Un objeto de un paso: cuál es el paso y cuál el número. */
    private data class Spot(val step: Int, val id: Int)
    /** Las que se quitaron y siguen quitadas, la última al final, y de dónde viene cada una que volvió a aparecer. Cada una que vuelve gasta una sola quitada. */
    private val lost: List<Spot>; private val from: Map<Spot, Spot>

    init {
        val pool = mutableListOf<Spot>(); val came = mutableMapOf<Spot, Spot>()
        for (k in 1..pages.lastIndex) {
            // Los números se reutilizan al quitar: el mismo con otra clase de cosa no es la misma capa.
            items[k].values.filter { items[k - 1][it.id]?.kind != it.kind }.forEach { i -> pool.lastOrNull { s -> val o = items[s.step].getValue(s.id); o.kind == i.kind && changes(o.led(s.step, k), i).isEmpty() && alike(s.step, s.id, k, i.id) }?.let { came[Spot(k, i.id)] = it; pool -= it } }
            items[k - 1].values.filter { items[k][it.id]?.kind != it.kind && !it.empty && !carried(k, it) }.forEach { pool += Spot(k - 1, it.id) }
        }
        lost = pool; from = came
    }

    /** En el paso [k] apareció igual en otra página: se llevó, no se quitó. */
    private fun carried(k: Int, i: DesignItem): Boolean { val was = others.getOrNull(k - 1) ?: return false
        return others[k].any { p -> val w = was.firstOrNull { it.pid == p.pid }; w !== p && p.items.any { it.kind == i.kind && w?.item(it.id)?.kind != it.kind && (changes(i, it) - setOf(SIZE, PLACE)).isEmpty() } } }

    /** Este objeto del paso [j] como se vería en el [k]: pasa por cada forma que ha tenido la página, igual que han pasado las demás capas ([PhotoLayers.recast]). */
    private fun DesignItem.led(j: Int, k: Int): DesignItem { var i = this; var p = pages[j]!!; for (n in j + 1..k) { val q = pages[n] ?: continue; if (q.alters(p)) { val at = PhotoLayers.place(p, q.width, q.height); i = Designs.scaled(i, at.k).let { it.copy(x = at.left + i.x * at.k, y = at.top + i.y * at.k) } }; p = q }; return i }

    /** Los pasos de la capa [id], el último primero. [more]: qué más cambió en un paso, aparte de cómo es; recibe el paso y su número antes y después. */
    fun of(id: Int, more: ((Int, Int, Int) -> List<String>)? = null): List<ItemStep> {
        val end = pages.lastIndex; var cur = items.lastOrNull()?.get(id) ?: return emptyList(); val out = mutableListOf<ItemStep>(); var at = end; var name = id
        /** Lo que le hizo cada adaptación del diseño, de la más vieja a la última. */
        val fits = mutableListOf<Fitting>(); fun fitted(o: DesignItem, j: Int, c: DesignItem, k: Int) { if (adapts && pages[k]!!.alters(pages[j]!!)) fits.add(0, Fitting(o, c, pages[j]!!, pages[k]!!)) }
        fun shown(i: DesignItem, j: Int) = if (adapts) fits.fold(i) { x, f -> f.on(x) } else i.led(j, end)
        /** Cómo se ve tras el último paso distinto. */
        var seen = cur; var mark = Spot(at, name)
        while (true) {
            val old = if (at > 0) items[at - 1][name]?.takeIf { it.kind == cur.kind } else null
            if (old != null) { var w = changes(old.led(at - 1, at), cur); if (adapts && pages[at]!!.alters(pages[at - 1]!!)) w = w - setOf(SIZE, PLACE); if (more != null) w = w + more(at, name, name); fitted(old, at - 1, cur, at)
                at--; cur = old; if (w.isNotEmpty()) { out += ItemStep(w.joinToString(", "), seen, mark.step, mark.id); seen = shown(old, at); mark = Spot(at, name) }; continue }
            // Antes no estaba. Si es una que se quitó y se recuperó, su historial sigue donde se quedó.
            val back = from[Spot(at, name)]; out += ItemStep(if (at == 0) OLDEST else if (back != null) BROUGHT else ADDED, seen, mark.step, mark.id); if (back == null) return out
            val gone = items[back.step].getValue(back.id); fitted(gone, back.step, cur, at); at = back.step; name = back.id; cur = gone; seen = shown(cur, at); mark = back
        }
    }

    /** Una adaptación del diseño, vista en una capa: cómo era justo antes ([old], en [a]) y cómo quedó ([new], en [b]). */
    private class Fitting(val old: DesignItem, val new: DesignItem, val a: DesignPage, val b: DesignPage) {
        /** Lo mismo, hecho a la capa como era antes todavía: entonces podía medir otra cosa o estar en otro sitio. */
        fun on(i: DesignItem): DesignItem { var kw = new.w / old.w; var kh = new.h / old.h; val k = new.fontSize / old.fontSize
            // Con otra foto, forma o recorte, estirarla como a la de ahora la deformaría.
            if (i.kind != DesignKind.TEXT && (i.shape != old.shape || i.art != old.art || i.trace != old.trace || i.code != old.code || i.photoFile != old.photoFile || i.cut != old.cut)) { kw = minOf(kw, kh); kh = kw }
            val p = i.copy(x = new.x + (i.x - old.x) * b.width / a.width, y = new.y + (i.y - old.y) * b.height / a.height, w = i.w * kw, h = i.h * kh)
            return if (i.kind != DesignKind.TEXT) p else p.copy(fontSize = i.fontSize * k, roomFont = i.roomFont * k, bend = i.bend * k, room = i.room * (if (i.bent) kw else kh)) }
    }

    /** Las que ya no están, la última que se quitó primero. Si después se adaptó el diseño, entran encajadas en la medida nueva. */
    fun gone(): List<GoneItem> = if (pages.lastOrNull() == null) emptyList() else lost.asReversed().take(GONE).map { s -> val i = items[s.step].getValue(s.id); GoneItem(i.led(s.step, pages.lastIndex), pages[s.step]!!.items.indexOf(i), s.step) }

    companion object {
        const val ADDED = "Al añadirla"; const val OLDEST = "Lo más antiguo guardado"; const val BROUGHT = "Recuperada"; private const val SIZE = "Tamaño"; private const val PLACE = "Posición"
        /** Las quitadas que se ofrecen. */
        const val GONE = 12
        private fun DesignPage.alters(p: DesignPage) = abs(width - p.width) > 1 || abs(height - p.height) > 1

        /** Qué ha cambiado de [a] a [b], con los nombres de las herramientas. Fijar y agrupar no cuentan: no cambian cómo se ve. */
        internal fun changes(a: DesignItem, b: DesignItem): List<String> {
            fun far(x: Float, y: Float) = abs(x - y) > max(0.05f, max(abs(x), abs(y)) * 0.0002f)
            val photo = a.photoFile != b.photoFile; val cut = !photo && a.cut != b.cut; val words = a.text != b.text; val curve = abs(a.bend - b.bend) > max(0.5f, abs(a.bend) * 0.001f)
            val letter = a.font != b.font || a.own != b.own || a.bold != b.bold || a.italic != b.italic || a.align != b.align || a.spacing != b.spacing || a.line != b.line
            // Escribir, cambiar la letra o recortar ya cambian el tamaño por su cuenta.
            val size = !photo && !cut && !(a.kind == DesignKind.TEXT && (words || letter || curve)) && (far(a.w, b.w) || far(a.h, b.h)) || far(a.fontSize, b.fontSize) && !words && !curve
            return listOfNotNull(
                (if (a.empty) "Foto puesta" else if (b.empty) "Foto quitada" else "Otra foto").takeIf { photo },
                (if (a.cut == null) "Recorte" else if (b.cut == null) "Sin recorte" else "Recorte corregido").takeIf { cut }, (if (a.mend == null) "Retoques" else if (b.mend == null) "Sin retoques" else "Retoques corregidos").takeIf { !photo && a.mend != b.mend },
                "Texto".takeIf { words }, "Letra".takeIf { letter }, "Curva".takeIf { curve }, "Palabras".takeIf { !words && a.runs != b.runs },
                "Otro dibujo".takeIf { a.art != b.art }, "Código".takeIf { a.code != b.code }, "Trazo".takeIf { a.trace != b.trace }, (if (a.kind == DesignKind.IMAGE) "Marco" else "Forma").takeIf { a.shape != b.shape },
                "Encuadre".takeIf { !photo && !cut && (a.zoom != b.zoom || a.panX != b.panX || a.panY != b.panY) }, "Color".takeIf { a.color != b.color || a.color2 != b.color2 || a.gradient != b.gradient || a.ink != b.ink },
                SIZE.takeIf { size }, "Giro".takeIf { far(a.rotation, b.rotation) }, PLACE.takeIf { !cut && (far(a.x, b.x) || far(a.y, b.y)) }, "Espejo".takeIf { a.mirror != b.mirror },
                "Luz y color".takeIf { a.light != b.light }, "Perspectiva".takeIf { a.tilt != b.tilt }, "Efectos".takeIf { a.shadow != b.shadow || a.edge != b.edge || a.edgeColor != b.edgeColor || a.soft != b.soft },
                "Suelo".takeIf { !photo && a.floor != b.floor }, "Opacidad".takeIf { a.opacity != b.opacity }, "Mezcla".takeIf { a.mix != b.mix },
            )
        }
    }
}

/** Como estaba en [then]. Su número, su conjunto y si está fijada son los de ahora. */
fun DesignItem.back(then: DesignItem) = then.copy(id = id, group = group, locked = locked)

/** Vuelve a poner una quitada, en su puesto si todavía existe. */
fun DesignPage.bring(g: GoneItem): DesignPage = plus(g.item.copy(group = 0, locked = false)).let { p -> p.copy(items = p.items.dropLast(1).toMutableList().apply { add(g.at.coerceIn(0, size), p.items.last()) }) }
