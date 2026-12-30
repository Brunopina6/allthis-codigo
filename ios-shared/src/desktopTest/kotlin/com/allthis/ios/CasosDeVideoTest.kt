package com.allthis.ios

import com.allthis.ios.data.PassKind
import com.allthis.ios.data.shots
import com.allthis.ios.data.runs
import com.allthis.ios.data.step
import com.allthis.ios.data.LoopKind
import com.allthis.ios.data.MotionKind
import com.allthis.ios.data.CaseFilm
import com.allthis.ios.data.CaseFrame
import com.allthis.ios.data.CaseSound
import com.allthis.ios.data.CaseTake
import com.allthis.ios.data.TopMix
import com.allthis.ios.data.VideoAudio
import com.allthis.ios.data.VideoCases
import com.allthis.ios.data.VideoLab
import com.allthis.ios.data.VideoPlan
import com.allthis.ios.data.VideoSource
import com.allthis.ios.data.VideoTime
import org.junit.Test
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Las cuentas de VideoCases.kt contra un motor ideal que hace justo lo que dice el plan: bien, no puede haber fallos; con un defecto a propósito, tiene que
 * notarse. No dice nada de AVFoundation: eso lo prueba el iPhone simulado.
 */
class CasosDeVideoTest {
    private enum class Flaw { NONE, /** Las capas, sin animar; enteras aunque fueran por letras; con el giro al revés. */ MOVE_NONE, MOVE_WHOLE, MOVE_BACK, /** Solo una de las dos medias hojas de letras. */ MOVE_HALF, /** No es un defecto: «Mosaico» y «Colores separados» contados en píxeles enteros, como Core Image. */ LIKE_IOS, /** Sin efecto; con el efecto parado. */ FX_NONE, FX_STILL, /** Sin transición; hacia el lado contrario; con el sonido sin cruzar. */ PASS_NONE, PASS_BACK, PASS_LOUD, /** Los cuadros, con una esquina en el centro en vez de centrados. */ DOTS_CORNER, /** Lo de encima, un fotograma tarde; del revés; tapando sin dejar ver. */ OVER_LATE, OVER_FLIPPED, OVER_SOLID, /** Un vídeo de encima: un fotograma tarde; que no sale; sin espejo ni giro; tapando del todo; callado; siempre desde el principio de su archivo. */ TOP_LATE, TOP_GONE, TOP_STRAIGHT, TOP_SOLID, TOP_MUTE, TOP_START, /** Sin mezclar; sin marco; con las esquinas rectas. */ TOP_PLAIN, TOP_BARE, TOP_SQUARE, SWAPPED, LATE, SLIDES, NO_RAMP, BLACK, OLD_MIX, PITCH, LEAK, LONG_MUSIC, SHIFTED, REPEATS, NO_RIGHT, /** Sin quitar los saltos de volumen, como en 52439141952. */ GLIDES, /** Y se pierde el sonido de lo acelerado. */ MUTE_FAST, HOLES, /** El sonido añadido, siempre desde el principio de su archivo o del vídeo. */ FROM_ZERO, START_ZERO, /** Sin volver a empezar. */ ONCE, /** Cada vuelta, desde el principio aunque venga de un corte. */ NO_SKIP, /** Un hueco de 15 ms donde empieza cada uno. */ GAP }
    private class Ideal(val flaw: Flaw) : VideoLab {
        private val s = VideoTime.SECOND.toDouble(); private val films = mutableMapOf<String, CaseFilm>(); private val songs = mutableMapOf<String, Pair<Int, Double>>()
        override fun film(f: CaseFilm): VideoSource { films[f.file] = f; return VideoSource(f.file, CaseFrame.W, CaseFrame.H, f.seconds * VideoTime.SECOND, 30f, f.hz != null) }
        override fun levels(a: VideoAudio) = (0 until a.duration / (VideoTime.SECOND / 20)).map { if ((it + 0.5) / 20 >= songs.getValue(a.file).second) -17f else -100f }
        override fun wav(file: String, hz: Int, seconds: Int, from: Double): VideoAudio { songs[file] = hz to from; return VideoAudio(file, seconds * VideoTime.SECOND) }
        private fun picture(at: Long, corners: String, n: Int, plus: Int = 0): CaseFrame { val px = CaseFrame.paint(corners, n); return CaseFrame.of(at) { x, y -> val i = ((y * CaseFrame.H).toInt() * CaseFrame.W + (x * CaseFrame.W).toInt()) * 4; (2 downTo 0).map { minOf(255, (px[i + it].toInt() and 255) + plus) } } }
        override fun source(f: CaseFilm) = CaseTake(f.seconds * VideoTime.SECOND, (0 until f.seconds * 30).map { picture(it * VideoTime.SECOND / 30, f.corners, it) }, sound(f.seconds.toDouble()) { t, side -> if (t in f.from..f.to && (side == 0 || !f.left)) wave(f.hz!!, t) else 0.0 })
        private fun wave(hz: Int, t: Double) = CaseSound.LOUD * sin(2 * PI * hz * t)
        private fun sound(long: Double, f: (Double, Int) -> Double): CaseSound { val n = (long * 48_000).roundToInt(); return CaseSound(48_000, 2, ShortArray(n * 2) { f(it / 2 / 48_000.0, it % 2).roundToInt().coerceIn(-32768, 32767).toShort() }) }
        private fun gain(q: VideoPlan.Part, t: Double, plan: VideoPlan?): Double { if (flaw == Flaw.NO_RAMP || flaw == Flaw.PASS_LOUD) return q.volume.toDouble(); if (plan?.crossed == true) return volume(listOf(q.start to q.ramps), q.start / s + t)
            return volume((plan?.parts ?: listOf(q)).filter { films.getValue(it.file).hz != null }.map { it.start to it.ramps }, q.start / s + t) }
        /** Como lo hizo iOS en 52439141952: un tramo que empieza justo donde acaba otro sigue desde el valor del anterior, diga lo que diga. */
        private fun volume(l: List<Pair<Long, List<VideoPlan.Ramp>>>, t: Double): Double { val r = if (flaw == Flaw.GLIDES) l.flatMap { (at, x) -> x.map { it.copy(at = at + it.at) } } else joined.getOrPut(l) { VideoPlan.joined(l) }
            val i = r.indexOfLast { it.at / s <= t }.coerceAtLeast(0); val z = r[i]; val was = r.getOrNull(i - 1)?.takeIf { it.at + it.length == z.at }; val a = was?.b ?: z.a; return a + (z.b - a) * ((t - z.at / s) / (z.length / s)).coerceIn(0.0, 1.0) }
        private val joined = mutableMapOf<List<Pair<Long, List<VideoPlan.Ramp>>>, List<VideoPlan.Ramp>>()
        /** [f] con los vídeos de encima. */
        private fun topped(p: VideoPlan, f: CaseFrame): CaseFrame { val t = f.at - if (flaw == Flaw.TOP_LATE) p.frame else 0; val on = p.tops.filter { t + 1 >= it.part.start && t + 1 < it.part.start + it.part.length }; if (on.isEmpty() || flaw == Flaw.TOP_GONE) return f
            val q = p.parts.last { it.start <= f.at + 1 }; val under = CaseFrame.paint(films.getValue(q.file).corners, f.number); fun dot(px: ByteArray, x: Double, y: Double) = ((y * CaseFrame.H).toInt() * CaseFrame.W + (x * CaseFrame.W).toInt()).let { i -> (2 downTo 0).map { px[i * 4 + it].toInt() and 255 } }
            val drawn = on.map { o -> val v = (o.part.to - o.part.from).toDouble() / o.part.length; o to CaseFrame.paint(films.getValue(o.part.file).corners, (((if (flaw == Flaw.TOP_START) 0 else o.part.from) + (t - o.part.start) * v) / p.frame + 1e-6).toInt()) }
            return CaseFrame.of(f.at) { x, y -> drawn.fold(dot(under, x, y)) { was, (o, px) -> val r = o.part; val g = if (flaw == Flaw.TOP_STRAIGHT) 0.0 else -o.angle * PI / 180; val dx = x * p.width - r.x - r.w / 2; val dy = y * p.height - r.y - r.h / 2
                var u = (dx * kotlin.math.cos(g) - dy * sin(g)) / r.w + 0.5; val w = (dx * sin(g) + dy * kotlin.math.cos(g)) / r.h + 0.5; if (r.flip && flaw != Flaw.TOP_STRAIGHT) u = 1 - u
                // Dentro de un rectángulo de esquinas redondas, [by] más adentro.
                fun inside(by: Float): Boolean { val rad = (if (flaw == Flaw.TOP_SQUARE) 0f else o.corner - by).coerceAtLeast(0f); val hx = r.w / 2 - by - rad; val hy = r.h / 2 - by - rad; val ax = maxOf(0.0, kotlin.math.abs((u - 0.5) * r.w) - hx); val ay = maxOf(0.0, kotlin.math.abs((w - 0.5) * r.h) - hy); return if (rad == 0f) ax == 0.0 && ay == 0.0 else ax * ax + ay * ay < rad * rad }
                if (u < 0 || u >= 1 || w < 0 || w >= 1 || !inside(0f)) was else { val a = if (flaw == Flaw.TOP_SOLID) 1f else o.alpha; val top = if (flaw == Flaw.TOP_BARE || inside(o.border)) dot(px, u, w) else listOf(16, 8, 0).map { (o.ink shr it).toInt() and 255 }; top.zip(was).map { (n, b) -> (mix(o.mix, n / 255.0, b / 255.0) * 255 * a + b * (1 - a)).roundToInt() } } } } }
        /** Las mezclas, como las define la norma del PDF: [s] encima de [b]. */
        private fun mix(m: TopMix, s: Double, b: Double) = when (if (flaw == Flaw.TOP_PLAIN) TopMix.NORMAL else m) { TopMix.NORMAL -> s; TopMix.MULTIPLY -> s * b; TopMix.SCREEN -> s + b - s * b; TopMix.OVERLAY -> if (b <= 0.5) 2 * s * b else 1 - 2 * (1 - s) * (1 - b); TopMix.DARKEN -> minOf(s, b); TopMix.LIGHTEN -> maxOf(s, b); TopMix.DIFFERENCE -> kotlin.math.abs(s - b)
            TopMix.SOFT -> if (s <= 0.5) b - (1 - 2 * s) * b * (1 - b) else b + (2 * s - 1) * ((if (b <= 0.25) ((16 * b - 12) * b + 4) * b else kotlin.math.sqrt(b)) - b) }
        private val sheets = mutableMapOf<List<Any>, com.allthis.ios.data.FxMap.Sheet>()
        /** El trozo [r] en [at], con su efecto. */
        private fun worn(p: VideoPlan, r: VideoPlan.Part, at: Long): (Float, Float) -> Int { val n = ((r.from + (at - r.start) * ((r.to - r.from).toDouble() / r.length)) / p.frame + 1e-6).toInt(); val raw = { u: Float, w: Float -> CaseFrame.color(films.getValue(r.file).corners, n, u.toDouble(), w.toDouble()).let { (c, d, e) -> (c shl 16) or (d shl 8) or e } }
            val x = r.fx; if (x == null || flaw == Flaw.FX_NONE) return raw; return com.allthis.ios.data.FxPaint(x.step(if (flaw == Flaw.FX_STILL) 0 else at, p.width / p.height.toFloat()), p.width, p.height, { o, s -> sheets.getOrPut(listOf(o, s, p.width, p.height)) { com.allthis.ios.data.FxMap.film(o, s, p.width, p.height) } }, raw)::at }
        private fun effected(p: VideoPlan, f: CaseFrame): CaseFrame { val r = p.parts.last { it.start <= f.at + 1 }; if (r.fx == null || flaw == Flaw.FX_NONE) return f; if (flaw == Flaw.LIKE_IOS) likeIos(p, r, f)?.let { return it }; val k = worn(p, r, f.at)
            return CaseFrame.of(f.at) { u, v -> val c = k(((u * p.width).toInt() + 0.5f) / p.width, ((v * p.height).toInt() + 0.5f) / p.height); listOf(16, 8, 0).map { (c shr it) and 255 } } }
        /** Cada color se corre píxeles enteros, y cada cuadro toma el color de su centro, entre los cuatro píxeles que lo rodean. */
        private fun likeIos(p: VideoPlan, r: VideoPlan.Part, f: CaseFrame): CaseFrame? { val w = CaseFrame.W; val h = CaseFrame.H; val x = r.fx!!.step(f.at, w / h.toFloat()); val px = CaseFrame.paint(films.getValue(r.file).corners, f.number)
            fun raw(i: Int, j: Int, c: Int) = px[(j.coerceIn(0, h - 1) * w + i.coerceIn(0, w - 1)) * 4 + 2 - c].toInt() and 255
            return when (r.fx!!.kind) {
                com.allthis.ios.data.FxKind.SPLIT -> { val by = (x.split * w).roundToInt(); CaseFrame.of(f.at) { u, v -> List(3) { c -> raw((u * w).toInt() + (c - 1) * by, (v * h).toInt(), c) } } }
                com.allthis.ios.data.FxKind.PIXELS -> { val d = x.dots.toDouble() * w; fun mid(at: Double, all: Int) = kotlin.math.floor((at - all / 2.0) / d + 0.5) * d + all / 2.0
                    CaseFrame.of(f.at) { u, v -> val a = mid((u * w).toInt() + 0.5, w) - 0.5; val b = mid((v * h).toInt() + 0.5, h) - 0.5; val i = kotlin.math.floor(a).toInt(); val j = kotlin.math.floor(b).toInt(); val s = a - i; val t = b - j
                        List(3) { c -> ((raw(i, j, c) * (1 - s) + raw(i + 1, j, c) * s) * (1 - t) + (raw(i, j + 1, c) * (1 - s) + raw(i + 1, j + 1, c) * s) * t).roundToInt() } } }
                else -> null } }
        private fun crossed(p: VideoPlan, f: CaseFrame): CaseFrame { val i = p.parts.indexOfLast { it.start <= f.at + 1 }; val r = p.parts[i]; val v = r.pass; if (flaw == Flaw.PASS_NONE || v == null || f.at + 1 >= r.start + v.length) return effected(p, f); val a = p.width / p.height.toFloat()
            val old = worn(p, p.parts[i - 1], f.at); val new = worn(p, r, f.at); val back = flaw == Flaw.PASS_BACK; val k = com.allthis.ios.data.PassPaint(v.step(((f.at - r.start + p.frame / 2) / v.length.toDouble()).toFloat(), a), a, if (back) { u, w -> old(1 - u, 1 - w) } else old, if (back) { u, w -> new(1 - u, 1 - w) } else new)
            if (flaw == Flaw.DOTS_CORNER) { val z = v.step(((f.at - r.start + p.frame / 2) / v.length.toDouble()).toFloat(), a); val d = z.dots.toDouble(); if (d >= 0.002) { val bare = com.allthis.ios.data.PassPaint(com.allthis.ios.data.PassStep(z.under, z.over, z.fresh), a, old, new)
                fun mid(x: Double, d: Double) = (0.5 + (kotlin.math.floor((x - 0.5) / d) + 0.5) * d).coerceIn(0.0, 1.0).toFloat()
                return CaseFrame.of(f.at) { x, y -> val c = bare.at(mid(x, d), mid(y, d * a)); listOf(16, 8, 0).map { (c shr it) and 255 } } } }
            return CaseFrame.of(f.at) { x, y -> val c = if (back) k.at(1 - x.toFloat(), 1 - y.toFloat()) else k.at(x.toFloat(), y.toFloat()); listOf(16, 8, 0).map { (c shr it) and 255 } } }
        private fun render(p: VideoPlan, mix: VideoPlan = p): CaseTake {
            val parts = if (flaw == Flaw.SWAPPED && p.parts.size > 2) p.parts.reversed().let { l -> var at = 0L; l.map { q -> q.copy(start = at).also { at += q.length } } } else p.parts
            val frames = (0 until (p.duration.toDouble() / p.frame).roundToInt()).map { k -> val at = k * p.frame; val q = parts.last { it.start <= at + 1 }; val v = (q.to - q.from).toDouble() / q.length
                if (flaw == Flaw.BLACK && q.start > 0 && at - q.start < p.frame) picture(at, "kkkk", 0, 0).let { CaseFrame(at, "kkkk", 0, 0) } else picture(at, films.getValue(q.file).corners, ((q.from + (at - q.start) * v) / p.frame + 1e-6).toInt().let { n -> if (flaw == Flaw.SHIFTED) n + 1 else if (flaw == Flaw.REPEATS) n / 2 * 2 else n }, if (q.color != null) 30 else 0) }
                // Como iOS: a cámara lenta, cada fotograma una sola vez.
                .map { f -> topped(p, if (p.crossed) crossed(p, f) else effected(p, f)) }.let { l -> l.filterIndexed { i, f -> val q = p.parts.last { it.start <= f.at + 1 }; (!q.sped || q.to - q.from > q.length || i == 0 || f.at - q.start < p.frame / 2 || l[i - 1].number != f.number) && !(flaw == Flaw.HOLES && i % 30 == 20) } }
            val any = (parts + p.tops.map { it.part }).any { films.getValue(it.file).hz != null } || p.heard.isNotEmpty(); if (!any) return CaseTake(p.duration, frames, null)
            // Con el sonido corrido, un trozo mudo no guarda su sitio.
            val starts = if (flaw != Flaw.SLIDES) parts.map { it.start / s } else { var at = 0.0; parts.map { q -> at.also { if (films.getValue(q.file).hz != null) at += q.length / s } } }
            return CaseTake(p.duration, frames, sound(p.duration / s) { t0, side -> val t = if (flaw == Flaw.LATE) t0 - 0.06 else t0; var v = 0.0
                parts.forEachIndexed { i, q -> val f = films.getValue(q.file); val hz = f.hz ?: return@forEachIndexed; val into = t - starts[i]; if (into < 0 || into >= q.length / s) return@forEachIndexed; val k = (q.to - q.from).toDouble() / q.length; val src = q.from / s + into * k
                    if (flaw == Flaw.MUTE_FAST && k > 1) return@forEachIndexed; if (src in f.from..f.to && (side == 0 || !f.left || flaw == Flaw.LEAK)) v += gain(mix.parts.firstOrNull { it.start == q.start } ?: q, into, mix) * wave(if (flaw == Flaw.PITCH) (hz * k).roundToInt() else hz, t) }
                if (flaw != Flaw.TOP_MUTE) mix.tops.forEach { o -> val q = o.part; val hz = films.getValue(q.file).hz; val into = t - q.start / s; if (hz != null && into >= 0 && into < q.length / s) v += wave(hz, t) * volume(listOf(q.start to q.ramps), t) }
                mix.heard.forEach { h -> val into = t - if (flaw == Flaw.START_ZERO) 0.0 else h.start / s; val (hz, from) = songs.getValue(h.file); val lap = (if (flaw == Flaw.ONCE) h.laps.take(1) else if (flaw == Flaw.NO_SKIP) h.copy(skip = 0).laps else h.laps).lastOrNull { (it.at - h.start) / s <= into } ?: return@forEach; val src = lap.from / s + into - (lap.at - h.start) / s; if (flaw == Flaw.ONCE && src > h.to / s) return@forEach; if (src - (if (flaw == Flaw.FROM_ZERO) h.from / s else 0.0) < from) return@forEach; if (flaw == Flaw.GAP && into < 0.015) return@forEach; val end = if (flaw == Flaw.LONG_MUSIC) 99.0 else h.length / s; if (into in 0.0..end) v += wave(hz, t) * volume(listOf(h.start to h.ramps), h.start / s + into) }
                if (flaw == Flaw.NO_RIGHT && side == 1) 0.0 else v })
        }
        override fun preview(plans: List<VideoPlan>) = plans.map { render(it, if (flaw == Flaw.OLD_MIX) plans[0] else it) }
        override fun export(plan: VideoPlan) = render(plan)
        override fun photo(name: String, png: ByteArray) { java.io.File(com.allthis.ios.data.PhotoProjects.dir("prueba")).mkdirs(); java.io.File(com.allthis.ios.data.PhotoProjects.path("prueba", name)).writeBytes(png) }
        /** Las piezas sueltas, colocadas punto a punto: la cuenta que hace Core Image, hecha al revés. */
        private fun animated(p: VideoPlan, k: CaseTake, draw: com.allthis.ios.data.VideoDraw): CaseTake {
            val shots = p.shots; val still = mutableMapOf<List<Int>, com.allthis.ios.data.VideoStamp>(); val pieces = mutableMapOf<Pair<Int, com.allthis.ios.data.MovePart?>, com.allthis.ios.data.VideoPiece>()
            fun dot(s: com.allthis.ios.data.VideoStamp, x: Int, y: Int) = if (x - s.x !in 0 until s.w || y - s.y !in 0 until s.h) null else ((y - s.y) * s.w + x - s.x).let { i -> IntArray(4) { s.px[i * 4 + it].toInt() and 255 } }
            fun undo(q: com.allthis.ios.data.LayerPose, cx: Double, cy: Double, k: Double, x: Double, y: Double): Pair<Double, Double> { val g = -q.angle * PI / 180 * (if (flaw == Flaw.MOVE_BACK) -1 else 1); val dx = x - cx - q.dx * k; val dy = y - cy - q.dy * k; return cx + (dx * kotlin.math.cos(g) - dy * sin(g)) / q.sx to cy + (dx * sin(g) + dy * kotlin.math.cos(g)) / q.sy }
            fun turn(by: Double, cx: Double, cy: Double, x: Double, y: Double) = (cx + (x - cx) * kotlin.math.cos(by) - (y - cy) * sin(by)) to (cy + (x - cx) * sin(by) + (y - cy) * kotlin.math.cos(by))
            return CaseTake(k.duration, k.frames.map { f -> val t = f.at; val r = p.parts.last { it.start <= t + 1 }; val shot = shots.last { it.start <= t + 1 }
                CaseFrame.of(t) { u, v -> var c = CaseFrame.color(films.getValue(r.file).corners, f.number, u, v).map { it.toDouble() }; val x = u * p.width; val y = v * p.height
                    fun lay(d: IntArray?, a: Float = 1f) { if (d != null) c = c.mapIndexed { n, was -> d[2 - n] * a + was * (1 - d[3] * a / 255) } }
                    for (q in shot.runs) { val o = p.over.first { it.id == q.ids[0] }; val step = if (q.moving && flaw != Flaw.MOVE_NONE) o.step(t, p.frame) else null
                        if (step == null) lay(dot(still.getOrPut(q.ids) { draw(q.ids, p.width, p.height)!! }, x.toInt(), y.toInt())) else { val by = if (flaw == Flaw.MOVE_WHOLE) null else step.by; val z = pieces.getOrPut(o.id to by) { draw.loose(o.id, p.width, p.height, by)!! }; val m = o.move!!; val at = p.width / m.w.toDouble(); val g = z.angle * PI / 180
                            val (x1, y1) = undo(step.whole, (m.box.left + m.box.right) / 2 * at, (m.box.top + m.box.bottom) / 2 * at, at, x, y); val (x2, y2) = turn(-g, z.x.toDouble(), z.y.toDouble(), x1, y1)
                            for (b in step.bits(z.cuts, z.halfW, z.halfH)) { val bx = z.x + (b.cut?.x ?: 0f).toDouble(); val by2 = z.y + (b.cut?.y ?: 0f).toDouble(); val (x3, y3) = undo(b.pose, bx, by2, 1.0, x2, y2); val cut = b.cut; if (cut != null && !(x3 >= z.x + cut.left && x3 < z.x + cut.right && y3 >= z.y + cut.top && y3 < z.y + cut.bottom)) continue
                                val (x4, y4) = turn(g, z.x.toDouble(), z.y.toDouble(), x3, y3); lay(dot(z.stamps[com.allthis.ios.data.VideoPiece.sheet(cut).let { n -> if (flaw == Flaw.MOVE_HALF) 0 else n }], kotlin.math.floor(x4 / z.scale).toInt(), kotlin.math.floor(y4 / z.scale).toInt()), step.whole.alpha * b.pose.alpha) } } }
                    c.map { it.roundToInt().coerceIn(0, 255) } } }, k.sound) }
        override fun exportOver(plan: VideoPlan, page: com.allthis.ios.data.DesignPage, said: com.allthis.ios.data.CaptionSheet?): CaseTake {
            val draw = kotlinx.coroutines.runBlocking { com.allthis.ios.ui.VideoLayerInk(androidx.compose.ui.text.font.createFontFamilyResolver()).ready("prueba", page, plan.width, plan.height, plan.shots.map { it.ids }.distinct(), said, plan.shots.map { it.moving }) }.first!!; val k = render(plan); if (plan.over.any { it.move != null }) return animated(plan, k, draw); val l = plan.shots; val got = mutableMapOf<List<Int>, com.allthis.ios.data.VideoStamp>()
            return CaseTake(k.duration, k.frames.map { f -> val at = f.at - if (flaw == Flaw.OVER_LATE) plan.frame else 0; val q = plan.parts.last { it.start <= f.at + 1 }; val s = got.getOrPut(l.last { it.start <= maxOf(0, at) + 1 }.ids) { draw(l.last { it.start <= maxOf(0, at) + 1 }.ids, plan.width, plan.height)!! }
                val under = CaseFrame.paint(films.getValue(q.file).corners, f.number); fun old(x: Double, y: Double) = ((y * CaseFrame.H).toInt() * CaseFrame.W + (x * CaseFrame.W).toInt()).let { i -> (2 downTo 0).map { under[i * 4 + it].toInt() and 255 } }
                val plus = f.light - CaseFrame.of(f.at, ::old).light
                CaseFrame.of(f.at) { x, y -> val px = (x * CaseFrame.W).toInt(); val py = (y * CaseFrame.H).toInt(); val was = old(x, y).map { minOf(255, it + plus) }
                    val sx = px - s.x; val sy = (if (flaw == Flaw.OVER_FLIPPED) CaseFrame.H - 1 - py else py) - s.y; if (sx !in 0 until s.w || sy !in 0 until s.h) was else { val o = (sy * s.w + sx) * 4; val a = if (flaw == Flaw.OVER_SOLID && s.px[o + 3].toInt() != 0) 255 else s.px[o + 3].toInt() and 255; was.mapIndexed { c, v -> minOf(255, (s.px[o + 2 - c].toInt() and 255) + v * (255 - a) / 255) } } } }, k.sound)
        }
    }

    @Test fun conUnMotorIdealNoHayFallos() { val l = mutableListOf<String>(); val n = VideoCases(Ideal(Flaw.NONE)) { l += it }.run(); assertEquals(0, n, l.filter { it.startsWith("FALLO") }.joinToString("\n")); assertTrue(l.count { it.startsWith("OK ") } > 120, "${l.size}") }
    /** En 52791275812 estos dos salieron mal en el iPhone simulado, y la cuenta de la prueba era la que no valía. Contando como iOS tienen que salir bien. */
    @Test fun losEfectosContadosEnPixelesEnteros() { val l = mutableListOf<String>(); val n = VideoCases(Ideal(Flaw.LIKE_IOS)) { l += it }.run { it == "efectos" }; l.filter { "Mosaico" in it || "Colores separados" in it }.forEach { println(it) }; assertEquals(0, n, l.filter { it.startsWith("FALLO") }.joinToString("\n")) }
    /** Con los saltos de volumen salen aquí los mismos números que dio el iPhone simulado en 52439141952. Por qué iOS lo hace ahí y no con dos tramos sueltos (52462704818), no se sabe. */
    @Test fun losSaltosDeVolumenFallanIgualQueEnIOS() { val l = mutableListOf<String>(); VideoCases(Ideal(Flaw.GLIDES)) { l += it }.run()
        for (x in listOf("volumen por trozos, exportado: b.mov suena a -2.5 dB", "volumen por trozos, exportado: c.mov, en silencio, a -12.0 dB", "volumen por trozos, exportado: a.mov suena a -6.0 dB", "volumen por trozos, exportado: en el corte de 3000 ms, el sonido cambia a [ninguna parte]", "velocidad y volumen, exportado: b.mov suena a -2.5 dB", "subida y bajada, exportado: el siguiente, entero (-6.0 dB)", "dividido en la subida, exportado: el siguiente, entero (-6.0 dB)")) assertTrue(l.any { it.startsWith("FALLO $x") }, "$x\n" + l.filter { it.startsWith("FALLO") }.joinToString("\n")) }
    /** Cada defecto se nota, y donde toca. */
    @Test fun cadaDefectoSeNota() { for ((f, where) in listOf(*(MotionKind.entries.map { it.label } + LoopKind.SPIN.label + LoopKind.BLINK.label).map { Flaw.MOVE_NONE to "animaciones, exportado: $it" }.toTypedArray(), *listOf("Máquina de escribir", "Palabra a palabra", "Letra a letra", "Letras que caen", "Línea a línea").map { Flaw.MOVE_WHOLE to "animaciones, exportado: $it" }.toTypedArray(), Flaw.MOVE_BACK to "animaciones, exportado: Giro", Flaw.MOVE_HALF to "animaciones, exportado: Ola sin contorno", *listOf("Luz cálida", "Sueño", "Niebla", "Papel", "Lienzo", "Televisor", "Colores separados", "Mosaico", "Fogonazos", "Espejo", "Tres iguales", "Bordes oscuros").map { Flaw.FX_NONE to "efectos, vista previa: $it" }.toTypedArray(), Flaw.FX_NONE to "efectos, vista previa: el grano", *listOf(Flaw.FX_NONE, Flaw.PASS_NONE).flatMap { x -> listOf("Espejo a Luz cálida", "Luz cálida a Tres iguales", "Tres iguales a Televisor", "Televisor a Niebla", "Niebla a Lienzo", "Lienzo a Sueño").map { x to "efecto y transición, vista previa: de $it" } }.toTypedArray(), Flaw.FX_STILL to "efectos, vista previa: Fogonazos", *PassKind.entries.map { Flaw.PASS_NONE to "transiciones, vista previa: ${it.label}" }.toTypedArray(), /* Como salió en el iPhone simulado (52752996704): el 47 %. */ Flaw.DOTS_CORNER to "transiciones, vista previa: Píxeles: en 15 fotogramas, coincide el 47 %", Flaw.PASS_BACK to "transiciones, vista previa: Cortina", Flaw.PASS_BACK to "transiciones, vista previa: Empujar", Flaw.PASS_LOUD to "transiciones", Flaw.NO_RAMP to "transiciones", Flaw.OVER_LATE to "subtítulos", Flaw.OVER_FLIPPED to "subtítulos", Flaw.OVER_LATE to "foto encima", Flaw.OVER_FLIPPED to "foto encima", Flaw.OVER_LATE to "encima", Flaw.OVER_FLIPPED to "encima", Flaw.OVER_SOLID to "encima", Flaw.TOP_LATE to "vídeo encima", Flaw.TOP_GONE to "vídeo encima", Flaw.TOP_STRAIGHT to "vídeo encima", Flaw.TOP_SOLID to "vídeo encima", Flaw.TOP_MUTE to "vídeo encima", Flaw.TOP_START to "vídeo encima que lo tapa", Flaw.TOP_PLAIN to "mezcla y marco", Flaw.TOP_BARE to "mezcla y marco, a 0", Flaw.TOP_SQUARE to "mezcla y marco, a 180", Flaw.SWAPPED to "orden", Flaw.LATE to "orden", Flaw.SLIDES to "mudo en medio", Flaw.NO_RAMP to "subida y bajada", Flaw.BLACK to "orden", Flaw.OLD_MIX to "volumen por trozos", Flaw.PITCH to "velocidad", Flaw.LEAK to "sonidos distintos", Flaw.LONG_MUSIC to "música corta", Flaw.SHIFTED to "orden", Flaw.REPEATS to "orden", Flaw.NO_RIGHT to "sonidos distintos", Flaw.GLIDES to "volumen por trozos", Flaw.MUTE_FAST to "velocidad", Flaw.HOLES to "orden", Flaw.FROM_ZERO to "varios sonidos", Flaw.START_ZERO to "varios sonidos", Flaw.GAP to "sonido dividido", Flaw.ONCE to "repetido", Flaw.NO_SKIP to "repetido y dividido")) {
        val l = mutableListOf<String>(); val step = if (where.startsWith("sonido dividido")) "varios sonidos" else listOf("animaciones", "efectos", "efecto y transición", "transiciones", "subtítulos", "encima", "foto encima", "vídeo encima", "mezcla y marco", "orden", "mudo", "subida y bajada", "volumen", "velocidad", "sonidos distintos", "música", "varios sonidos", "repetido").single { where.startsWith(it) }
        assertTrue(VideoCases(Ideal(f)) { l += it }.run { it == step } > 0, "$f no se nota"); assertTrue(l.any { it.startsWith("FALLO $where") }, "$f: " + l.filter { it.startsWith("FALLO") }.take(4)) } }
}
