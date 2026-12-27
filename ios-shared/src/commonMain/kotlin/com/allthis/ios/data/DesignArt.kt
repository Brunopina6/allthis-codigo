package com.allthis.ios.data

import com.allthis.ios.res.Res
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException

// Catálogo de dibujos del estudio de diseño (27-dic). De dónde sale cada colección y su licencia: docs/IOS_CATALOGO_CREATIVO.md y Licenses.kt.

/** [prefix]: la primera letra del identificador de sus dibujos. */
enum class ArtKind(val label: String, val prefix: Char, internal val file: String) { STICKER("Pegatinas", 'p', "pegatinas"), ICON("Iconos", 'i', "iconos"), DRAWING("Ilustraciones", 'd', "ilustraciones") }

/** Un trozo de un dibujo. [color] null: el que elija la persona. [d]: trazos relativos con números enteros (ver [ArtPath]). */
class ArtPart(val color: Long?, val evenOdd: Boolean, val d: String)

/** Un dibujo vectorial de [w] × [h]. Los trozos se leen la primera vez que se pinta: el catálogo entero son unos 900 KB de texto. */
class Art(val id: String, val name: String, val words: String, val group: String, val w: Int, val h: Int, private val raw: String) {
    val kind = ArtKind.entries.first { it.prefix == id[0] }
    val parts: List<ArtPart> by lazy {
        raw.split('\t').map { p -> val (c, d) = p.split(':'); val hex = c.trimEnd('!'); ArtPart(if (hex == "*") null else hex.toLong(16).let { if (hex.length == 6) 0xFF000000 or it else it }, c.endsWith('!'), d) }
    }
}

/** Trazos relativos: m (mover), l (recta), q y c (curvas) y z (cerrar), siempre con enteros. Es lo que escribe el conversor; no lee SVG cualquiera. */
object ArtPath {
    /** Cuántos números lleva cada orden. */
    private fun size(c: Char) = when (c) { 'm', 'l' -> 2; 'q' -> 4; 'c' -> 6; 'z' -> 0; else -> throw IllegalArgumentException("trazo $c") }

    /** Llama a [f] con cada orden y sus puntos, ya absolutos. */
    fun each(d: String, f: (Char, FloatArray) -> Unit) {
        var at = 0; var x = 0; var y = 0; var sx = 0; var sy = 0
        while (at < d.length) {
            val c = d[at++]; val n = size(c); val v = FloatArray(n); var lx = x; var ly = y
            for (k in 0 until n) {
                while (d[at] == ' ') at++
                val minus = d[at] == '-'; if (minus) at++
                var num = 0; while (at < d.length && d[at] in '0'..'9') num = num * 10 + (d[at++] - '0')
                if (minus) num = -num
                if (k % 2 == 0) { lx = x + num; v[k] = lx.toFloat() } else { ly = y + num; v[k] = ly.toFloat() }
            }
            if (c == 'z') { x = sx; y = sy } else { x = lx; y = ly; if (c == 'm') { sx = x; sy = y } }
            f(c, v)
        }
    }

    /** Los contornos como polígonos, para saber si un punto está dentro. */
    fun outlines(d: String): List<List<Pair<Float, Float>>> {
        val out = mutableListOf<MutableList<Pair<Float, Float>>>()
        each(d) { c, v ->
            if (c == 'm') out += mutableListOf(v[0] to v[1]) else if (c != 'z') {
                val l = out.last(); val (ax, ay) = l.last()
                when (c) {
                    'l' -> l += v[0] to v[1]
                    'q' -> for (n in 1..8) { val t = n / 8f; val u = 1 - t; l += u * u * ax + 2 * u * t * v[0] + t * t * v[2] to u * u * ay + 2 * u * t * v[1] + t * t * v[3] }
                    else -> for (n in 1..8) { val t = n / 8f; val u = 1 - t; val a = u * u * u; val b = 3 * u * u * t; val e = 3 * u * t * t; val g = t * t * t; l += a * ax + b * v[0] + e * v[2] + g * v[4] to a * ay + b * v[1] + e * v[3] + g * v[5] }
                }
            }
        }
        return out
    }

    /** ¿Está dentro? Cuenta las vueltas del contorno alrededor del punto, como al pintar. */
    fun inside(o: List<List<Pair<Float, Float>>>, x: Float, y: Float): Boolean {
        var turns = 0
        for (l in o) for (n in l.indices) {
            val (ax, ay) = l[n]; val (bx, by) = l[(n + 1) % l.size]
            if ((ay <= y) != (by <= y)) { val side = (bx - ax) * (y - ay) - (x - ax) * (by - ay); if (ay <= y && side > 0) turns++ else if (ay > y && side < 0) turns-- }
        }
        return turns != 0
    }
}

/** El catálogo. Va dentro de la app: no necesita internet. */
object ArtShelf {
    /** Null hasta que se lee. */
    var all by mutableStateOf<List<Art>?>(null); private set
    @Volatile private var byId = emptyMap<String, Art>()
    private val one = Mutex()
    /** Solo en las pruebas: que falle la lectura. */
    internal var broken = false

    fun find(id: String): Art? { all; return byId[id] }

    /** Lo lee una vez. False si no se puede. */
    suspend fun load(): Boolean = one.withLock {
        if (all != null) return@withLock true
        try {
            check(!broken)
            val l = withContext(Dispatchers.Default) { ArtKind.entries.flatMap { k -> parse(Res.readBytes("files/arte/${k.file}.txt").decodeToString()) } }
            byId = l.associateBy { it.id }; all = l; true
        } catch (e: CancellationException) { throw e } catch (e: Exception) { false }
    }

    internal fun forget() { all = null; byId = emptyMap() }

    /** Una línea por dibujo: identificador, nombre, otras palabras, medidas y trozos, separados por tabuladores. «#» abre un grupo. */
    internal fun parse(text: String): List<Art> {
        var group = ""; val out = mutableListOf<Art>()
        for (l in text.lineSequence()) {
            if (l.startsWith('#')) { group = l.drop(1); continue }
            if (l.isBlank()) continue
            val p = l.split('\t', limit = 5); val (w, h) = p[3].split(' ').map { it.toInt() }
            out += Art(p[0], p[1], p[2], group, w, h, p[4])
        }
        return out
    }

    /** Los de [kind] que tienen todas las palabras de [query], sin contar tildes ni mayúsculas. */
    fun search(kind: ArtKind, query: String, group: String? = null): List<Art> {
        val want = DesignTemplates.plain(query).split(' ').filter { it.isNotBlank() }
        return all.orEmpty().filter { a -> a.kind == kind && (group == null || a.group == group) && (want.isEmpty() || DesignTemplates.plain("${a.name} ${a.words} ${a.group}").let { t -> want.all { it in t } }) }
    }

    /** Un identificador bien escrito, esté o no en esta versión: un diseño de otra versión no se da por dañado. */
    fun valid(id: String) = Regex("[pid]-[a-z0-9-]{1,60}").matches(id)
}
