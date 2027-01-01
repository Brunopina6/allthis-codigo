package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Rellena un hueco de una imagen con trozos de alrededor. Primero en muy pequeño, para decidir qué va dónde, y luego cada vez con más detalle;
 * al final iguala los tonos donde se juntan dos trozos parecidos. Todo cálculo propio: no reconoce lo que hay ni inventa nada que no esté ya en la foto.
 */
internal object HoleFill {
    /** Medio lado de cada trozo que se compara. */
    private const val R = 3
    /** Más pequeña no quedarían sitios de los que copiar. */
    private const val LEAST = 60
    /** Comparaciones por vuelta en la más pequeña; con más, se salta alguna. */
    private const val TRIES = 2_500_000L
    /** Cuánto cuesta copiar de otra altura o de otro lado: casi siempre el cielo está arriba y el suelo abajo. */
    private const val UP = 2500f
    private const val ASIDE = 300f
    /** Lo que se confía en lo ya rellenado, según lo dentro que esté. */
    private val trust = FloatArray(64) { max(0.02, 1.25.pow(-it)).toFloat() }
    private val STEPS = intArrayOf(-1, 0, 1, 0, 0, -1, 0, 1, -3, 0, 3, 0, 0, -3, 0, 3)

    private class Level(val w: Int, val h: Int, /** Rojo, verde y azul seguidos, de 0 a 255. */ val c: FloatArray, val hole: BooleanArray) {
        /** Pasos hasta lo que no es hueco. */
        val deep = IntArray(w * h) { if (hole[it]) 1_000_000 else 0 }.also { d ->
            for (i in d.indices) { if (d[i] == 0) continue; if (i % w > 0) d[i] = min(d[i], d[i - 1] + 1); if (i >= w) d[i] = min(d[i], d[i - w] + 1) }
            for (i in d.indices.reversed()) { if (d[i] == 0) continue; if (i % w < w - 1) d[i] = min(d[i], d[i + 1] + 1); if (i < w * (h - 1)) d[i] = min(d[i], d[i + w] + 1) } }
        val deepest = deep.max()
        /** Trozos que tocan el hueco, y centros de los que se pueden copiar: enteros y sin hueco. */
        val todo: IntArray; val good = BooleanArray(w * h); val from: IntArray
        init { val t = mutableListOf<Int>(); val f = mutableListOf<Int>(); val touched = BooleanArray(w * h)
            for (i in hole.indices) if (hole[i]) { val x = i % w; val y = i / w; for (b in max(0, y - R)..min(h - 1, y + R)) for (a in max(0, x - R)..min(w - 1, x + R)) touched[b * w + a] = true }
            for (i in hole.indices) if (touched[i]) t += i else { val x = i % w; val y = i / w; if (x >= R && y >= R && x < w - R && y < h - R) { good[i] = true; f += i } }
            todo = t.toIntArray(); from = f.toIntArray() }
        /** De dónde se copia cada trozo, o −1, y lo que se parecen. */
        val pick = IntArray(w * h) { -1 }; val cost = FloatArray(w * h)

        fun half(): Level { val nw = (w + 1) / 2; val nh = (h + 1) / 2; val o = FloatArray(nw * nh * 3); val m = BooleanArray(nw * nh)
            for (y in 0 until nh) for (x in 0 until nw) { var n = 0; val q = y * nw + x; for (j in 0..1) for (i in 0..1) { val p = min(h - 1, y * 2 + j) * w + min(w - 1, x * 2 + i); if (hole[p]) { m[q] = true; continue }; n++; for (k in 0..2) o[q * 3 + k] += c[p * 3 + k] }
                if (n > 0) for (k in 0..2) o[q * 3 + k] /= n.toFloat() }
            return Level(nw, nh, o, m) }

        /** Lo distinto que es el trozo de [p] del de [q]. Deja de mirar cuando ya pasa de [best]. */
        fun apart(p: Int, q: Int, best: Float): Float { val px = p % w; val py = p / w; var s = 0f; var n = 0f; val ey = (q / w - py) / h.toFloat(); val ex = (q % w - px) / w.toFloat(); val far = UP * ey * ey + ASIDE * ex * ex; if (far >= best) return Float.MAX_VALUE
            val stop = (best - far) * ((2 * R + 1) * (2 * R + 1))
            for (j in -R..R) { val y = py + j; if (y < 0 || y >= h) continue; val a0 = max(-R, -px); val a1 = min(R, w - 1 - px); var a = (y * w + px + a0) * 3; var b = (q + j * w + a0) * 3; var d = y * w + px + a0
                for (i in a0..a1) { val k = trust[min(63, deep[d++])]; val r = c[a] - c[b]; val g = c[a + 1] - c[b + 1]; val l = c[a + 2] - c[b + 2]; s += k * (r * r + g * g + l * l); n += k; a += 3; b += 3 }
                if (s > stop) return Float.MAX_VALUE }
            return s / n + far }
        private fun tries(p: Int, x: Int, y: Int) { if (x < 0 || y < 0 || x >= w || y >= h) return; val q = y * w + x; if (!good[q] || q == pick[p]) return; val d = apart(p, q, cost[p]); if (d < cost[p]) { cost[p] = d; pick[p] = q } }
        private fun measure() { for (p in todo) cost[p] = if (pick[p] < 0) Float.MAX_VALUE else apart(p, pick[p], Float.MAX_VALUE) }
        /** En todas partes. */
        fun seek(turn: Int, go: () -> Boolean) { measure(); val step = max(1L, todo.size.toLong() * from.size / TRIES).toInt(); for (p in todo) { if (!go()) return; var n = turn % step; while (n < from.size) { val q = from[n]; val d = apart(p, q, cost[p]); if (d < cost[p]) { cost[p] = d; pick[p] = q }; n += step } } }
        /** Donde miran los vecinos, y al lado. */
        fun follow(go: () -> Boolean) { measure(); for (k in 0..1) for (n in todo.indices) { if (n and 255 == 0 && !go()) return; val p = todo[if (k == 0) n else todo.size - 1 - n]; val px = p % w; val py = p / w
            var d = 0; while (d < STEPS.size) { val dx = STEPS[d]; val dy = STEPS[d + 1]; d += 2; val x = px + dx; val y = py + dy; if (x < 0 || y < 0 || x >= w || y >= h) continue; val o = pick[y * w + x]; if (o >= 0) tries(p, o % w - dx, o / w - dy) }
            val q = pick[p]; if (q >= 0) { d = 0; while (d < 8) { tries(p, q % w + STEPS[d], q / w + STEPS[d + 1]); d += 2 } } } }
        /** Cada punto del hueco, con lo que dicen los trozos que pasan por él. [sharp]: casi solo el suyo, para no emborronar. */
        fun vote(sharp: Boolean) { val l = FloatArray(todo.size) { cost[todo[it]] }.also { it.sort() }; val sig = max(4f, l[(l.size * 0.75f).toInt()].coerceAtMost(1e6f)) * (if (sharp) 0.15f else 1f); val o = FloatArray(w * h * 3); val n = FloatArray(w * h)
            for (p in todo) { val q = pick[p]; if (q < 0) continue; val px = p % w; val py = p / w; val t = trust[min(63, deep[p])] * exp(-cost[p] / (2 * sig)) + 1e-8f
                for (j in -R..R) for (i in -R..R) { val x = px + i; val y = py + j; if (x < 0 || y < 0 || x >= w || y >= h) continue; val a = y * w + x; if (!hole[a]) continue; val v = if (sharp) t * near[(j + R) * (2 * R + 1) + i + R] else t; val b = (q + j * w + i) * 3; o[a * 3] += v * c[b]; o[a * 3 + 1] += v * c[b + 1]; o[a * 3 + 2] += v * c[b + 2]; n[a] += v } }
            for (i in n.indices) if (hole[i] && n[i] > 0) for (k in 0..2) c[i * 3 + k] = o[i * 3 + k] / n[i] }
        /** Un degradado desde los bordes, para empezar. */
        fun soften() { val order = hole.indices.filter { hole[it] }.sortedBy { deep[it] }
            fun around(i: Int, all: Boolean) { val x = i % w; var n = 0; var r = 0f; var g = 0f; var b = 0f; fun add(j: Int) { if (!all && deep[j] >= deep[i]) return; n++; r += c[j * 3]; g += c[j * 3 + 1]; b += c[j * 3 + 2] }
                if (x > 0) add(i - 1); if (x < w - 1) add(i + 1); if (i >= w) add(i - w); if (i < w * (h - 1)) add(i + w); if (n > 0) { c[i * 3] = r / n; c[i * 3 + 1] = g / n; c[i * 3 + 2] = b / n } }
            order.forEach { around(it, false) }; repeat(200) { order.forEach { around(it, true) } } }
        /** Empieza con lo decidido en [o], la mitad de grande. */
        fun start(o: Level) { for (p in todo) { val x = p % w; val y = p / w; val q = o.pick[min(o.h - 1, y / 2) * o.w + min(o.w - 1, x / 2)]; if (q < 0) continue
                val n = (q / o.w * 2 + y % 2).coerceIn(R, h - R - 1) * w + (q % o.w * 2 + x % 2).coerceIn(R, w - R - 1); if (good[n]) pick[p] = n }
            for (i in hole.indices) if (hole[i]) { val q = (i / w / 2) * o.w + i % w / 2; for (k in 0..2) c[i * 3 + k] = o.c[q * 3 + k] }
            for (p in todo) cost[p] = 10f; vote(false) }

        /** Iguala los tonos sin tocar los dibujos: entre dos puntos seguidos se busca el salto que hay en el sitio del que se copió. Si no se parecen nada, es un borde y se deja. */
        fun join(go: () -> Boolean) { val id = hole.indices.filter { hole[it] && pick[it] >= 0 }.toIntArray(); val was = c.copyOf(); val goal = FloatArray(id.size * 3); val tie = FloatArray(id.size * 4); val sum = FloatArray(id.size); val to = intArrayOf(1, -1, w, -w); val g = FloatArray(3)
            for (k in id.indices) { val i = id[k]; val x = i % w; val y = i / w; for (d in 0..3) { if (d == 0 && x == w - 1 || d == 1 && x == 0 || d == 2 && y == h - 1 || d == 3 && y == 0) continue; val j = i + to[d]; val p = pick[i]; val q = if (hole[j]) pick[j] else -1; var off = 0f
                for (n in 0..2) { val a = was[p * 3 + n] - was[(p + to[d]) * 3 + n]; val b = if (q >= 0) was[(q - to[d]) * 3 + n] - was[q * 3 + n] else a; g[n] = (a + b) / 2; val e = was[i * 3 + n] - was[j * 3 + n] - g[n]; off += e * e }
                val u = exp(-off / (3 * EVEN * EVEN)); tie[k * 4 + d] = u; sum[k] += u; for (n in 0..2) goal[k * 3 + n] += u * g[n] } }
            val over = (2 / (1 + PI / (2.0 * deepest + 2))).toFloat()
            for (t in 0 until (deepest * 4).coerceIn(30, 400)) { if (!go()) return; var most = 0f
                for (z in id.indices) { val k = if (t % 2 == 0) z else id.size - 1 - z; val i = id[k]; for (n in 0..2) { var v = goal[k * 3 + n] + STAY * was[i * 3 + n]; for (d in 0..3) { val u = tie[k * 4 + d]; if (u > 0) v += u * c[(i + to[d]) * 3 + n] }; val m = over * (v / (sum[k] + STAY) - c[i * 3 + n]); c[i * 3 + n] += m; if (abs(m) > most) most = abs(m) } }
                if (most < 0.1f) break }
        }
    }
    private val near = FloatArray((2 * R + 1) * (2 * R + 1)) { val i = it % (2 * R + 1) - R; val j = it / (2 * R + 1) - R; exp(-(i * i + j * j) / 1.5f) }
    /** Hasta qué diferencia de tono se iguala. */
    private const val EVEN = 18f
    private const val STAY = 0.001f

    /** [px], 0xAARRGGBB sin transparencias, con lo marcado en [hole] relleno. Null si no hay de dónde copiar o si [go] dice que se deje. */
    fun fill(px: IntArray, w: Int, h: Int, hole: BooleanArray, go: () -> Boolean = { true }): IntArray? = if (hole.none { it }) px.copyOf() else solve(px, w, h, hole, go)?.px

    /** Lo relleno en [px], y de dónde ha salido cada punto. */
    class Solved internal constructor(val px: IntArray, private val w: Int, private val h: Int, private val pick: IntArray, /** Lo que se ha cambiado de tono respecto a lo copiado. */ private val shift: FloatArray) {
        /**
         * Lo mismo en [big], el mismo trozo de la foto con más detalle ([bw] × [bh]): se copia de los mismos sitios, pero de [big], y con los mismos tonos. El punto x de [big] cae en el x·[ax] + [bx] de aquí; igual en vertical.
         * [hole]: lo que se rellena allí. Donde se juntan dos trozos pasa de uno a otro poco a poco. Null si [go] dice que se deje.
         */
        fun sharper(big: IntArray, bw: Int, bh: Int, hole: BooleanArray, ax: Double, bx: Double, ay: Double, by: Double, go: () -> Boolean): IntArray? { val o = big.copyOf(); val s = FloatArray(3)
            for (y in 0 until bh) { if (!go()) return null; val v = ((y + 0.5) * ay + by - 0.5).coerceIn(0.0, h - 1.0); val y0 = v.toInt(); val fy = (v - y0).toFloat()
                for (x in 0 until bw) { val i = y * bw + x; if (!hole[i]) continue; val u = ((x + 0.5) * ax + bx - 0.5).coerceIn(0.0, w - 1.0); val x0 = u.toInt(); val fx = (u - x0).toFloat(); s.fill(0f); var all = 0f
                    for (n in 0..3) { val cx = min(w - 1, x0 + n % 2); val cy = min(h - 1, y0 + n / 2); val t = (if (n % 2 == 0) 1 - fx else fx) * (if (n / 2 == 0) 1 - fy else fy); val c = cy * w + cx; val p = pick[c]; if (t <= 0 || p < 0) continue
                        val q = big[(y + ((p / w - cy) / ay).roundToInt()).coerceIn(0, bh - 1) * bw + (x + ((p % w - cx) / ax).roundToInt()).coerceIn(0, bw - 1)]
                        s[0] += t * ((q shr 16 and 255) + shift[c * 3]); s[1] += t * ((q shr 8 and 255) + shift[c * 3 + 1]); s[2] += t * ((q and 255) + shift[c * 3 + 2]); all += t }
                    if (all > 0) o[i] = (0xFF shl 24) or ((s[0] / all).roundToInt().coerceIn(0, 255) shl 16) or ((s[1] / all).roundToInt().coerceIn(0, 255) shl 8) or (s[2] / all).roundToInt().coerceIn(0, 255) } }
            return o }
    }

    fun solve(px: IntArray, w: Int, h: Int, hole: BooleanArray, go: () -> Boolean = { true }): Solved? {
        val all = mutableListOf(Level(w, h, FloatArray(w * h * 3) { val p = px[it / 3]; (p shr (16 - it % 3 * 8) and 255).toFloat() }, hole))
        while (all.last().let { it.deepest > 3 && min(it.w, it.h) >= LEAST }) { if (!go()) return null; val n = all.last().half(); if (n.from.size < 200) break; all += n }
        if (all.last().from.isEmpty()) return null
        for (n in all.indices.reversed()) { val l = all[n]
            if (n == all.lastIndex) { l.soften(); repeat(12) { l.seek(it, go); if (!go()) return null; l.vote(false) } }
            else { l.start(all.removeAt(n + 1)); repeat(if (n == 0) 3 else if (n == 1) 4 else 8) { l.follow(go); if (!go()) return null; l.vote(false) } } }
        val l = all[0]; l.follow(go); if (!go()) return null; l.vote(true); l.join(go); if (!go()) return null
        fun v(i: Int) = l.c[i].roundToInt().coerceIn(0, 255)
        val done = IntArray(w * h) { i -> if (!hole[i]) px[i] else (0xFF shl 24) or (v(i * 3) shl 16) or (v(i * 3 + 1) shl 8) or v(i * 3 + 2) }
        val shift = FloatArray(w * h * 3); val pick = IntArray(w * h) { if (hole[it]) l.pick[it] else -1 }; for (i in pick.indices) if (pick[i] >= 0) for (n in 0..2) shift[i * 3 + n] = l.c[i * 3 + n] - l.c[pick[i] * 3 + n]
        return Solved(done, w, h, pick, shift)
    }
}
