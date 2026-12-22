package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Estudio de diseño, entrega D1 (plan en docs/IOS_EDITOR_MULTIMEDIA_PLAN.md). Aquí solo hay datos y cuentas: qué hay en el lienzo y
// cómo cambia. Lo dibuja ui/DesignDraw.kt, el mismo código para la pantalla y para exportar.

@Serializable enum class DesignKind { TEXT, IMAGE, SHAPE }
@Serializable enum class DesignShape(val label: String) { RECT("Rectángulo"), ROUND("Redondeado"), ELLIPSE("Elipse"), TRIANGLE("Triángulo"), STAR("Estrella"), LINE("Línea") }
@Serializable enum class DesignAlign(val label: String) { LEFT("Izquierda"), CENTER("Centro"), RIGHT("Derecha") }

/** Un objeto del lienzo. [x], [y] son su centro; todas las medidas, en píxeles del diseño; los colores, ARGB. */
@Serializable
data class DesignItem(
    val id: Int, val kind: DesignKind, val x: Float, val y: Float, val w: Float, val h: Float,
    val rotation: Float = 0f, val opacity: Float = 1f, val locked: Boolean = false, val color: Long = 0xFF222222,
    val text: String = "", val fontSize: Float = 64f, val bold: Boolean = false, val italic: Boolean = false, val align: DesignAlign = DesignAlign.CENTER,
    val shape: DesignShape = DesignShape.RECT,
    /** Archivo de la imagen dentro de la carpeta del diseño (copia exacta) y sus medidas. */
    val file: String? = null, val fileW: Int = 0, val fileH: Int = 0,
) {
    /** Medio ancho y medio alto del rectángulo recto que lo contiene ya girado. */
    fun halfBounds(): Pair<Float, Float> {
        val r = rotation * PI / 180; val c = abs(cos(r)); val s = abs(sin(r))
        return ((w * c + h * s) / 2).toFloat() to ((w * s + h * c) / 2).toFloat()
    }

    /** ¿Está el punto dentro? Con [slop] de margen, para acertar con el dedo en algo pequeño. */
    fun hits(px: Float, py: Float, slop: Float = 0f): Boolean {
        val r = -rotation * PI / 180; val dx = px - x; val dy = py - y
        val lx = dx * cos(r) - dy * sin(r); val ly = dx * sin(r) + dy * cos(r)
        return abs(lx) <= w / 2 + slop && abs(ly) <= h / 2 + slop
    }
}

/** El lienzo. [background] null = transparente. La lista va de atrás hacia delante. */
@Serializable
data class DesignPage(val width: Int, val height: Int, val background: Long? = 0xFFFFFFFF, val items: List<DesignItem> = emptyList()) {
    fun item(id: Int?) = items.firstOrNull { it.id == id }
    private fun nextId() = (items.maxOfOrNull { it.id } ?: 0) + 1

    fun plus(i: DesignItem): DesignPage = copy(items = items + i.copy(id = nextId()))
    /** Cambia un objeto. Uno bloqueado solo se puede desbloquear. */
    fun edit(id: Int, f: (DesignItem) -> DesignItem): DesignPage = copy(items = items.map { if (it.id != id) it else if (it.locked) it.copy(locked = f(it).locked) else Designs.sane(f(it).copy(id = id)) })
    fun minus(id: Int): DesignPage = if (item(id)?.locked == true) this else copy(items = items.filter { it.id != id })
    fun duplicate(id: Int): DesignPage = item(id)?.let { i ->
        val d = minOf(width, height) * 0.04f
        val at = items.indexOf(i)
        copy(items = items.take(at + 1) + i.copy(id = nextId(), x = i.x + d, y = i.y + d, locked = false) + items.drop(at + 1))
    } ?: this

    /** Un puesto hacia delante (+1) o hacia atrás (−1); con [all], hasta el final. */
    fun order(id: Int, up: Boolean, all: Boolean = false): DesignPage {
        val from = items.indexOfFirst { it.id == id }; if (from < 0 || items[from].locked) return this
        val to = if (all) (if (up) items.lastIndex else 0) else (from + if (up) 1 else -1).coerceIn(0, items.lastIndex)
        return if (to == from) this else copy(items = items.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** El de más adelante bajo el dedo. Los bloqueados también se eligen (para poder desbloquearlos) si no hay otro. */
    fun at(px: Float, py: Float, slop: Float = 0f): DesignItem? =
        items.lastOrNull { !it.locked && it.hits(px, py) } ?: items.lastOrNull { !it.locked && it.hits(px, py, slop) } ?: items.lastOrNull { it.hits(px, py) }
}

/** Sitio donde se queda un objeto al moverlo y las guías que hay que pintar. */
data class DesignSnap(val x: Float, val y: Float, val guideX: Float? = null, val guideY: Float? = null)

/** Deshacer y rehacer, como en las fotos: cada paso es la página entera (los objetos no llevan píxeles). */
@Serializable
data class DesignHistory(val states: List<DesignPage>, val index: Int = 0) {
    val current: DesignPage get() = states[index]
    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index < states.lastIndex
    fun push(p: DesignPage): DesignHistory = if (p == current) this else (states.take(index + 1) + p).takeLast(MAX).let { DesignHistory(it, it.lastIndex) }
    fun undo() = if (canUndo) copy(index = index - 1) else this
    fun redo() = if (canRedo) copy(index = index + 1) else this
    companion object { const val MAX = 100 }
}

data class DesignSize(val label: String, val width: Int, val height: Int)

object Designs {
    const val MIN_SIDE = 64
    /** Más grande no se deja hasta medir la memoria en el iPhone (16 MP son 64 MB al exportar). */
    const val MAX_PIXELS = 16_000_000L
    const val MIN_ITEM = 8f

    val sizes = listOf(
        DesignSize("Publicación cuadrada", 1080, 1080), DesignSize("Publicación vertical", 1080, 1350), DesignSize("Historia", 1080, 1920),
        DesignSize("Presentación", 1920, 1080), DesignSize("Invitación 5 × 7 pulgadas", 1500, 2100), DesignSize("Tarjeta 85 × 55 mm", 1004, 650),
        DesignSize("Cartel A4", 2480, 3508),
    )

    /** Motivo por el que no vale ese tamaño, o null. */
    fun sizeProblem(w: Int?, h: Int?): String? = when {
        w == null || h == null -> "Escribe el ancho y el alto en píxeles."
        w < MIN_SIDE || h < MIN_SIDE -> "Cada lado tiene que medir al menos $MIN_SIDE píxeles."
        w.toLong() * h > MAX_PIXELS -> "Es demasiado grande. Por ahora, hasta ${MAX_PIXELS / 1_000_000} millones de píxeles (por ejemplo, 4000 × 4000)."
        else -> null
    }

    private fun ok(v: Float, or: Float) = if (v.isNaN() || v.isInfinite()) or else v

    /** Límites de cada objeto: un proyecto dañado o un gesto brusco no pueden pedir algo imposible de dibujar. */
    fun sane(i: DesignItem): DesignItem = i.copy(
        x = ok(i.x, 0f).coerceIn(-20_000f, 20_000f), y = ok(i.y, 0f).coerceIn(-20_000f, 20_000f),
        w = ok(i.w, 100f).coerceIn(MIN_ITEM, 20_000f), h = ok(i.h, 100f).coerceIn(MIN_ITEM, 20_000f),
        rotation = angle(ok(i.rotation, 0f)), opacity = ok(i.opacity, 1f).coerceIn(0f, 1f), fontSize = ok(i.fontSize, 64f).coerceIn(6f, 2_000f), text = i.text.take(2_000),
    )

    /** Entre −180 y 180. */
    fun angle(a: Float): Float { val r = ((a % 360) + 360) % 360; return if (r > 180) r - 360 else r }

    /** Al girar con los dedos, se queda recto cerca de cada 45°. */
    fun snapAngle(a: Float, tolerance: Float = 3f): Float { val near = kotlin.math.round(a / 45f) * 45f; return angle(if (abs(a - near) <= tolerance) near else a) }

    /**
     * Ajuste al mover [id] a [x], [y]: bordes y centro del lienzo y de los demás objetos. [tolerance] en píxeles del diseño (la pantalla
     * la calcula para que sean siempre los mismos puntos bajo el dedo).
     */
    fun snap(p: DesignPage, id: Int, x: Float, y: Float, tolerance: Float): DesignSnap {
        val me = p.item(id) ?: return DesignSnap(x, y)
        val (hw, hh) = me.halfBounds()
        val others = p.items.filter { it.id != id }
        fun best(at: Float, half: Float, lines: List<Float>): Pair<Float, Float?> {
            var move = Float.MAX_VALUE; var line: Float? = null
            for (l in lines) for (edge in floatArrayOf(0f, -half, half)) { val d = l - (at + edge); if (abs(d) <= tolerance && abs(d) < abs(move)) { move = d; line = l } }
            return if (line == null) at to null else (at + move) to line
        }
        val (sx, gx) = best(x, hw, listOf(p.width / 2f, 0f, p.width.toFloat()) + others.flatMap { val b = it.halfBounds().first; listOf(it.x, it.x - b, it.x + b) })
        val (sy, gy) = best(y, hh, listOf(p.height / 2f, 0f, p.height.toFloat()) + others.flatMap { val b = it.halfBounds().second; listOf(it.y, it.y - b, it.y + b) })
        return DesignSnap(sx, sy, gx, gy)
    }

    /** Objeto nuevo en el centro, con un tamaño proporcionado al lienzo. */
    fun text(p: DesignPage, text: String): DesignItem { val f = minOf(p.width, p.height) * 0.08f; return DesignItem(0, DesignKind.TEXT, p.width / 2f, p.height / 2f, p.width * 0.8f, f * 1.4f, text = text, fontSize = f, bold = true) }
    fun shape(p: DesignPage, s: DesignShape): DesignItem { val m = minOf(p.width, p.height) * 0.35f; return DesignItem(0, DesignKind.SHAPE, p.width / 2f, p.height / 2f, if (s == DesignShape.LINE) m * 1.6f else m, if (s == DesignShape.LINE) m * 0.03f + MIN_ITEM else m, shape = s, color = 0xFF3F6E46) }
    fun image(p: DesignPage, file: String, w: Int, h: Int): DesignItem {
        val k = minOf(p.width * 0.7f / w, p.height * 0.7f / h)
        return DesignItem(0, DesignKind.IMAGE, p.width / 2f, p.height / 2f, w * k, h * k, file = file, fileW = w, fileH = h)
    }
}
