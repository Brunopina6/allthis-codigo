package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** El sonido entero, desde el segundo 0: [ch] canales mezclados muestra a muestra, a [rate] por segundo. */
class CaseSound(val rate: Int, val ch: Int, val px: ShortArray) {
    private val size get() = px.size / ch
    /** Lo fuerte que suena [hz] alrededor de [t], en dB respecto a un tono de prueba a volumen 1. [wide]: cuánto se escucha. */
    fun level(hz: Int, t: Long, wide: Double = 0.1, side: Int = 0): Double {
        val n = (wide * rate).roundToInt(); val from = (t / VideoTime.SECOND.toDouble() * rate).roundToInt() - n / 2; var re = 0.0; var im = 0.0; var sum = 0.0
        for (i in 0 until n) { val w = 0.5 - 0.5 * cos(2 * PI * (i + 0.5) / n); sum += w; val k = from + i; if (k !in 0 until size) continue; val v = px[k * ch + side] * w; val a = 2 * PI * hz * i / rate; re += v * cos(a); im += v * sin(a) }
        return 20 * log10(maxOf(2 * sqrt(re * re + im * im) / sum / LOUD, 1e-6))
    }
    /** Cuándo empieza ([up]) o deja de sonar [hz] cerca de [t]: al pasar por la mitad de [full] dB. Null si no ocurre a menos de 150 ms. */
    fun edge(hz: Int, t: Long, up: Boolean, full: Double = 0.0): Long? {
        val step = VideoTime.SECOND / 500; val half = full - 6.02; val l = (-75L..75L).map { t + it * step }
        val on = l.map { level(hz, it, 0.02) > half }; if (on.first() == up || on.last() != up) return null
        return l[on.indexOf(up)] - step / 2
    }
    /** La frecuencia más fuerte entre [a] y [b]. */
    fun pitch(a: Int, b: Int, t: Long): Int = (a..b).maxBy { level(it, t, 0.4) }
    val peak: Double get() = (px.maxOfOrNull { abs(it.toInt()) } ?: 0) / 32768.0
    companion object { /** Amplitud de los tonos de prueba: una quinta parte de lo que cabe. */ const val LOUD = 6554.0 }
}

/** Un fotograma visto: su hora, las cuatro esquinas, el número que lleva dibujado y la luz del fondo. */
class CaseFrame(val at: Long, val corners: String, val number: Int, val light: Int, /** El color de [COLS] × [ROWS] puntos repartidos, por filas. */ val dots: List<Int> = emptyList()) {
    val black get() = corners == "kkkk" && light < 30
    companion object {
        const val W = 320; const val H = 240; const val BITS = 8; const val COLS = 8; const val ROWS = 6
        private val palette = mapOf('R' to listOf(200, 40, 40), 'G' to listOf(40, 160, 40), 'B' to listOf(40, 40, 200), 'Y' to listOf(200, 200, 40), 'g' to listOf(110, 110, 110), 'k' to listOf(0, 0, 0), 'w' to listOf(250, 250, 250))
        /** Azul, verde, rojo y opacidad de cada píxel: fondo gris, [corners] y, en medio, el número [n] en ocho cuadros blancos o negros. */
        fun paint(corners: String, n: Int): ByteArray {
            val out = ByteArray(W * H * 4)
            for (y in 0 until H) for (x in 0 until W) {
                val c = color(corners, n, (x + 0.5) / W, (y + 0.5) / H); val (r, g, b) = c; val i = (y * W + x) * 4; out[i] = b.toByte(); out[i + 1] = g.toByte(); out[i + 2] = r.toByte(); out[i + 3] = -1
            }
            return out
        }
        /** Rojo, verde y azul de esa imagen en un punto, en partes del ancho y del alto. */
        fun color(corners: String, n: Int, fx: Double, fy: Double): List<Int> { val row = if (fy < 0.3) 0 else if (fy > 0.7) 2 else -1; val col = if (fx < 0.3) 0 else if (fx > 0.7) 1 else -1
            return palette.getValue(if (row >= 0 && col >= 0) corners[row + col] else if (fy in 0.42..0.58 && fx in 0.1..0.9) (if ((n shr ((fx - 0.1) * 10).toInt().coerceIn(0, BITS - 1)) and 1 == 1) 'w' else 'k') else 'g') }
        /** Lo mismo entre píxel y píxel, mezclando los cuatro de alrededor: así sale al ampliar la imagen. */
        fun blend(corners: String, n: Int, fx: Double, fy: Double): List<Int> { val x = fx * W - 0.5; val y = fy * H - 0.5; val i = floor(x); val j = floor(y); val s = x - i; val t = y - j
            fun px(a: Double, b: Double) = color(corners, n, (a.coerceIn(0.0, W - 1.0) + 0.5) / W, (b.coerceIn(0.0, H - 1.0) + 0.5) / H)
            val l = listOf(px(i, j), px(i + 1, j), px(i, j + 1), px(i + 1, j + 1))
            return List(3) { c -> ((l[0][c] * (1 - s) + l[1][c] * s) * (1 - t) + (l[2][c] * (1 - s) + l[3][c] * s) * t).roundToInt() } }
        /** Dónde se mira cada punto de [dots]. */
        fun spot(i: Int) = (i % COLS + 0.5) / COLS to (i / COLS + 0.5) / ROWS
        /** [pick]: rojo, verde y azul de un punto, en partes del ancho y del alto. */
        fun of(at: Long, pick: (Double, Double) -> List<Int>): CaseFrame {
            fun mark(x: Double, y: Double): Char { val c = pick(x, y); return palette.minBy { (_, p) -> p.zip(c).sumOf { (a, b) -> (a - b) * (a - b) } }.key }
            val n = (0 until BITS).sumOf { b -> if (pick(0.15 + b * 0.1, 0.5).sum() > 384) 1 shl b else 0 }
            return CaseFrame(at, "${mark(0.12, 0.12)}${mark(0.88, 0.12)}${mark(0.12, 0.88)}${mark(0.88, 0.88)}", n, pick(0.5, 0.8).sum() / 3, List(COLS * ROWS) { i -> val (x, y) = spot(i); val (r, g, b) = pick(x, y); (r shl 16) or (g shl 8) or b })
        }
    }
}

/** Una imagen PNG sin comprimir, hecha a mano: [bgra] son azul, verde, rojo y opacidad de cada píxel. Vale igual en el PC y en el iPhone. */
object CasePng {
    fun of(w: Int, h: Int, bgra: ByteArray): ByteArray {
        val out = mutableListOf<ByteArray>(); fun four(v: Int) = ByteArray(4) { (v ushr (24 - 8 * it)).toByte() }
        fun part(name: String, data: ByteArray) { val body = name.encodeToByteArray() + data; out += four(data.size); out += body; out += four(crc(body)) }
        val rows = ByteArray(h * (1 + w * 3)); for (y in 0 until h) for (x in 0 until w) for (c in 0..2) rows[y * (1 + w * 3) + 1 + x * 3 + c] = bgra[(y * w + x) * 4 + 2 - c]
        val blocks = (rows.size + 65_534) / 65_535; val z = ByteArray(2 + rows.size + 5 * blocks + 4); z[0] = 0x78; z[1] = 1; var at = 2; var i = 0; var s1 = 1; var s2 = 0
        while (i < rows.size) { val n = minOf(65_535, rows.size - i); z[at++] = if (i + n == rows.size) 1 else 0; for (v in listOf(n, n.inv())) { z[at++] = v.toByte(); z[at++] = (v shr 8).toByte() }; rows.copyInto(z, at, i, i + n); at += n; i += n }
        for (b in rows) { s1 = (s1 + (b.toInt() and 255)) % 65_521; s2 = (s2 + s1) % 65_521 }; four((s2 shl 16) or s1).copyInto(z, at)
        part("IHDR", four(w) + four(h) + byteArrayOf(8, 2, 0, 0, 0)); part("IDAT", z); part("IEND", ByteArray(0))
        val all = ByteArray(8 + out.sumOf { it.size }); byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10).copyInto(all); var k = 8; for (b in out) { b.copyInto(all, k); k += b.size }; return all
    }
    private val table = IntArray(256) { n -> var c = n; repeat(8) { c = if (c and 1 == 1) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 }; c }
    private fun crc(b: ByteArray): Int { var c = -1; for (x in b) c = table[(c xor x.toInt()) and 255] xor (c ushr 8); return c.inv() }
}

/** Lo que sale de un montaje, visto en la vista previa o leído del archivo. [sound] null: no lleva pista de sonido. */
class CaseTake(val duration: Long, val frames: List<CaseFrame>, val sound: CaseSound?)

/** Un vídeo ficticio. [hz] null: sin pista de sonido. [from] y [to]: entre qué segundos suena, si no es entero. */
class CaseFilm(val file: String, val corners: String, val hz: Int?, val seconds: Int = 2, val rate: Int = 48_000, val ch: Int = 2, val from: Double = 0.0, val to: Double = seconds.toDouble(), /** Solo por la izquierda. */ val left: Boolean = false, /** Dice sus colores (Rec. 709), como los vídeos del iPhone. */ val tagged: Boolean = false)

interface VideoLab {
    fun film(f: CaseFilm): VideoSource
    /** Un tono que empieza en el segundo [from] de su archivo. */
    fun wav(file: String, hz: Int, seconds: Int, from: Double = 0.0): VideoAudio
    /** El sonido que dice [l], sacado a un audio aparte por el mismo código que en la app, y cuánto más tarde empieza. */
    fun lift(l: VideoLift): Pair<VideoAudio, Long>
    /** Lo fuerte que suena, medido por el motor: [VideoEngine.levels]. */
    fun levels(a: VideoAudio): List<Float>?
    /** El archivo de [f] tal cual, sin pasar por el montaje. */
    fun source(f: CaseFilm): CaseTake
    /** La vista previa de los primeros y, sin volver a cargar, la de cada uno de los demás, que tienen los mismos cortes. */
    fun preview(plans: List<VideoPlan>): List<CaseTake>
    fun export(plan: VideoPlan): CaseTake
    /** El archivo con [page] encima y los subtítulos [said], dibujados por el mismo código que en la app. */
    fun exportOver(plan: VideoPlan, page: DesignPage, said: CaptionSheet? = null): CaseTake
    /** El color de la pantalla en un punto del archivo de [f], leído como al tocar su imagen en el editor. */
    fun picked(f: CaseFilm, t: Long, x: Float, y: Float): Long
    /** El número dibujado en el fotograma de [f] que da [VideoEngine.frameAt] en [t]; -1 si no da ninguno. */
    fun still(f: CaseFilm, t: Long): Int
    /** Guarda una foto donde [exportOver] busca las de su página. */
    fun photo(name: String, png: ByteArray)
    /** Falso si el sonido de la vista previa a otra velocidad no se puede leer aquí: entonces se dice, y solo se mira el del archivo. */
    val hearsSpeed: Boolean get() = true
}

/**
 * Montajes de varios trozos con sonido y música. Los ejecuta el iPhone simulado con AVFoundation; en el PC se pasan contra un motor ideal, para saber que
 * las cuentas de la prueba están bien y que un fallo se nota. No va en la IPA. Que se oiga por el altavoz no lo demuestra.
 */
class VideoCases(private val lab: VideoLab, private val say: (String) -> Unit) {
    private var bad = 0; private val s = VideoTime.SECOND
    private fun tell(ok: Boolean, what: String) { if (!ok) bad++; say((if (ok) "OK " else "FALLO ") + what) }
    private val a = CaseFilm("a.mov", "RGBY", 500); private val b = CaseFilm("b.mov", "RYBG", 800); private val c = CaseFilm("c.mov", "RYGB", 1300)
    private val mute = CaseFilm("mudo.mov", "RYBG", null); private val late = CaseFilm("tarde.mov", "RYBG", 800, from = 0.5, to = 1.5)
    private val mono = CaseFilm("mono.mov", "RGBY", 500, rate = 44_100, ch = 1); private val left = CaseFilm("izquierda.mov", "RYBG", 800, left = true); private val other = CaseFilm("cd.mov", "RYGB", 1300, rate = 44_100)
    private val brief = CaseFilm("corto.mov", "RYBG", 800, seconds = 1); private val shots = listOf(CaseFilm("plano-1.mov", "RGBY", 500, seconds = 1), CaseFilm("plano-2.mov", "RYGB", 1300, seconds = 1))
    private val all = (listOf(a, b, c, mute, late, mono, left, other, brief) + shots).associateBy { it.file }; private val made = mutableMapOf<String, VideoSource>()
    private val song = 2100; private val tones = listOf(500, 800, 1300)

    private fun Double.t() = (this * s).roundToLong()
    private fun Long.ms() = (this * 1000.0 / s).roundToInt()
    private fun Double.db() = "${(this * 10).roundToInt() / 10.0} dB"
    private fun near(x: Double, y: Double, by: Double) = abs(x - y) <= by
    private fun clip(id: Int, f: CaseFilm, from: Double, to: Double) = VideoClip(id, f.file, from.t(), to.t()).also { made.getOrPut(f.file) { lab.film(f) } }
    private fun plan(e: VideoEdit) = VideoPlan.of(e, made.values.toList())!!

    /** Lo que se ve: cada fotograma, del trozo que toca y con su número (exacto si no cambia la velocidad); ninguno negro. */
    private fun seen(name: String, p: VideoPlan, k: CaseTake, /** Las esquinas que tienen que verse en ese momento, si algo las tapa. */ over: (Long, String) -> String = { _, c -> c }) {
        val want = (p.duration.toDouble() / p.frame).roundToInt(); // A cámara lenta iOS no repite fotogramas: cada uno dura más. Entre dos seguidos no puede pasar más de lo que dura el del vídeo a esa velocidad.
        fun each(at: Long) = p.parts.lastOrNull { it.start <= at + 1 }?.let { maxOf(p.frame, (p.frame * (it.length.toDouble() / (it.to - it.from))).toLong()) } ?: p.frame
        val ends = k.frames.map { it.at } + p.duration; val hole = ends.zipWithNext { a, b -> (b - a) - each(a) }.maxOrNull() ?: 0; val least = p.parts.sumOf { minOf(it.length, it.to - it.from).toDouble() / p.frame }.roundToInt()
        tell(k.frames.size in least - 1..want + 1 && k.frames.firstOrNull()?.let { it.at <= p.frame / 2 } == true && hole <= p.frame / 2 && abs(k.duration - p.duration) <= p.frame, "$name: ${k.frames.size} fotogramas de $want${if (least < want) ", $least distintos," else ""} y ${k.duration.ms()} ms de ${p.duration.ms()}" + if (hole > p.frame / 2) "; falta imagen durante ${hole.ms()} ms" else "")
        val wrong = k.frames.mapNotNull { f ->
            val q = p.parts.lastOrNull { it.start <= f.at + 1 } ?: return@mapNotNull "${f.at.ms()} ms: fuera"; val v = (q.to - q.from).toDouble() / q.length; val n = ((q.from + (f.at - q.start) * v + 1) / p.frame).toInt(); val by = if (v == 1.0) 0 else if (v > 2) 2 else 1
            if (f.black) "${f.at.ms()} ms: negro" else if (f.corners != over(f.at, all.getValue(q.file).corners)) "${f.at.ms()} ms: ${f.corners} y no ${over(f.at, all.getValue(q.file).corners)}" else if (abs(f.number - n) > by) "${f.at.ms()} ms: fotograma ${f.number} y no $n" else null
        }
        tell(wrong.isEmpty(), "$name: cada fotograma en su sitio" + if (wrong.isEmpty()) "" else " (${wrong.size} mal: ${wrong.take(4)})")
    }

    /** Lo que se oye: en cada trozo su tono a su volumen y ningún otro, con el cambio en el corte. [by]: margen de los cambios, en milisegundos. */
    private fun heard(name: String, p: VideoPlan, k: CaseTake, by: Int, loose: Double = 1.0) {
        val x = k.sound ?: return tell(false, "$name: no tiene sonido"); var off = 0
        for (q in p.parts) {
            val hz = all.getValue(q.file).hz; val mid = q.start + q.length / 2; val own = hz?.let { x.level(it, mid) }; val rest = tones.filter { it != hz }.maxOf { x.level(it, mid) }; val want = if (q.volume > 0f) 20 * log10(q.volume.toDouble()) else null
            if (own != null && want != null) x.level(hz, mid, side = 1).let { r -> tell(near(own, want, loose) && near(r, want, loose), "$name: ${q.file} suena a ${own.db()} y ${r.db()} (tiene que ser ${want.db()})") } else if (own != null) tell(own < -50, "$name: ${q.file}, en silencio, a ${own.db()}")
            tell(rest < -40, "$name: en ${q.file} no suena otro trozo (${rest.db()})")
        }
        p.parts.zipWithNext { q, r ->
            val hq = all.getValue(q.file).hz.takeIf { q.volume > 0f }; val hr = all.getValue(r.file).hz.takeIf { r.volume > 0f }; if (hq == hr) return@zipWithNext
            fun full(v: Float) = 20 * log10(v.toDouble())
            val out = hq?.let { x.edge(it, r.start, false, full(q.volume)) }; val into = hr?.let { x.edge(it, r.start, true, full(r.volume)) }
            val gaps = listOfNotNull(hq?.let { out?.minus(r.start) ?: Long.MAX_VALUE }, hr?.let { into?.minus(r.start) ?: Long.MAX_VALUE }); val ok = gaps.all { it != Long.MAX_VALUE && abs(it.ms()) <= by }; if (!ok) off++
            tell(ok, "$name: en el corte de ${r.start.ms()} ms, el sonido cambia a ${gaps.map { if (it == Long.MAX_VALUE) "ninguna parte" else "${it.ms()} ms" }}")
        }
    }

    private fun both(name: String, p: VideoPlan, check: (String, CaseTake, Int) -> Unit) { check("$name, vista previa", lab.preview(listOf(p)).single(), 20); check("$name, exportado", lab.export(p), 30) }

    /** Si aquí falla algo, no se puede juzgar el motor. */
    private fun control() {
        clip(1, a, 0.0, 2.0); val k = lab.source(a); val x = k.sound ?: return tell(false, "control: el vídeo de prueba no suena")
        tell(k.frames.size == 60 && k.frames.withIndex().all { (i, f) -> f.number == i && f.corners == a.corners }, "control: se leen los ${k.frames.size} fotogramas con su número")
        val own = x.level(500, s); val rest = listOf(800, 1300, song).maxOf { x.level(it, s) }; tell(near(own, 0.0, 0.5) && rest < -50, "control: su tono, a ${own.db()}; los demás, por debajo de ${rest.db()}")
        tell(x.pitch(400, 600, s) == 500, "control: la frecuencia se mide bien")
        fun heard(f: CaseFilm): CaseSound? { clip(1, f, 0.0, 2.0); return lab.source(f).sound.also { if (it == null) tell(false, "control: ${f.file} no suena") } }
        heard(late)?.let { y -> val l = listOf(y.edge(800, 0.5.t(), true)?.minus(0.5.t()), y.edge(800, 1.5.t(), false)?.minus(1.5.t())).map { it?.ms() }; tell(l.all { it != null && abs(it) <= 5 }, "control: ${late.file} suena de 0,5 a 1,5 s (a $l ms)") }
        heard(left)?.let { y -> val l = (0..1).map { y.level(800, s, side = it) }; tell(near(l[0], 0.0, 0.5) && l[1] < -50, "control: ${left.file} solo suena por la izquierda: ${l.map { it.db() }}") }
        heard(other)?.let { y -> val l = (0..1).map { y.level(1300, s, side = it) }; tell(l.all { near(it, 0.0, 0.5) } && abs(y.pitch(1200, 1400, s) - 1300) <= 2, "control: ${other.file}: ${l.map { it.db() }}") }
        heard(mono)?.let { y -> val l = (0..1).map { y.level(500, s, side = it) }; tell(l.all { it > -7 } && near(l[0], l[1], 0.5) && abs(y.pitch(400, 600, s) - 500) <= 2, "control: ${mono.file}: ${l.map { it.db() }}") }
    }

    private fun order() {
        val e = VideoEdit(listOf(clip(1, a, 0.5, 1.5), clip(2, b, 0.2, 1.0), clip(3, c, 1.0, 2.0)))
        both("orden", plan(e)) { n, k, by -> seen(n, plan(e), k); heard(n, plan(e), k, by) }; val m = plan(e.move(2, 0)); both("orden cambiado", m) { n, k, by -> seen(n, m, k); heard(n, m, k, by) }
    }

    /** Con algo a otra velocidad, el sonido de la vista previa solo se juzga si se puede leer. */
    private fun fast(name: String, q: VideoPlan, check: (String, CaseTake) -> Unit) { val n = "$name, vista previa"; val k = lab.preview(listOf(q)).single(); if (lab.hearsSpeed) check(n, k) else { seen(n, q, k); say("SIN PROBAR $n: su sonido, porque al leerlo entero iOS se adelanta y lo deja en silencio; hay que oírlo en un iPhone") }; check("$name, exportado", lab.export(q)) }

    private fun speed() {
        val e = VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, b, 0.0, 2.0), clip(3, c, 0.0, 1.0), clip(4, a, 0.0, 1.0))).speed(1, 2f).speed(2, 0.5f); val p = plan(e)
        fast("velocidad", p) { n, k -> seen(n, p, k); heard(n, p, k, 50, 3.0)
            k.sound?.let { x -> val up = x.level(1600, 1.5.t()); val down = x.level(650, 3.0.t()); tell(up < -20 && down < -20, "$n: rápido no suena agudo (${up.db()}) ni lento, grave (${down.db()})")
                val back = x.edge(500, 4 * s, true)?.minus(4 * s)?.ms(); tell(back != null && abs(back) <= 30, "$n: el error no se acumula: el último entra a $back ms") } }
        // El fallo de iOS era una carrera: una vez bien no basta.
        for (i in 2..4) heard("velocidad, exportado otra vez ($i)", p, lab.export(p), 50, 3.0)
        val far = plan(VideoEdit(listOf(clip(1, a, 0.0, 2.0), clip(2, b, 0.0, 0.5), clip(3, c, 0.0, 1.0))).speed(0, 4f).speed(1, 0.25f)); fast("velocidad extrema", far) { n, k -> seen(n, far, k); heard(n, far, k, 60, 3.0) }
        val slow = plan(VideoEdit(listOf(clip(1, late, 0.0, 2.0), clip(2, c, 0.0, 1.0))).speed(0, 2f)); fast("velocidad, sonido que entra tarde", slow) { n, k -> seen(n, slow, k); val x = k.sound
            val l = listOf(x?.edge(800, 0.25.t(), true)?.minus(0.25.t()), x?.edge(800, 0.75.t(), false)?.minus(0.75.t()), x?.edge(1300, s, true)?.minus(s)).map { it?.ms() }; tell(l.all { it != null && abs(it) <= 50 }, "$n: entra, acaba y sigue el siguiente a $l ms de lo suyo") }
        val odd = plan(VideoEdit(listOf(clip(1, mono, 0.0, 2.0), clip(2, other, 0.0, 1.0))).speed(0, 2f).speed(1, 0.5f)); fast("velocidad, sonidos distintos", odd) { n, k -> val x = k.sound ?: return@fast tell(false, "$n: no tiene sonido")
            listOf(Triple(mono, 0.5, -7.0), Triple(other, 2.0, -3.0)).forEach { (f, at, least) -> val l = (0..1).map { x.level(f.hz!!, at.t(), side = it) }; val hz = x.pitch(f.hz!! - 100, f.hz + 100, at.t()); tell(l.all { it > least - 1 && it < 3 } && near(l[0], l[1], 1.0) && abs(hz - f.hz) <= 5, "$n: ${f.file}, por los dos lados (${l.map { it.db() }}) y con su tono ($hz Hz)") } }
        val mixed = plan(e.dress(1) { it.copy(volume = 0.5f) }.dress(2) { it.copy(volume = 0f) }); fast("velocidad y volumen", mixed) { n, k -> heard(n, mixed, k, 50, 3.0) }
        val dip = plan(VideoEdit(listOf(clip(1, a, 0.0, 2.0), clip(2, c, 0.0, 1.0))).speed(0, 0.5f).dress(0) { it.copy(fadeIn = 2 * s, fadeOut = s) })
        fast("velocidad y fundidos", dip) { n, k -> val x = k.sound; val l = listOf(1.0, 2.5, 3.5).map { x?.level(500, it.t()) ?: -120.0 }; tell(near(l[0], -6.0, 2.0) && near(l[1], 0.0, 2.0) && near(l[2], -6.0, 2.0), "$n: ${l.map { it.db() }} (tiene que ser [-6.0 dB, 0.0 dB, -6.0 dB])") }
    }

    private fun gaps() {
        val m = plan(VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, mute, 0.0, 1.0), clip(3, c, 0.0, 1.0)))); both("mudo en medio", m) { n, k, by -> seen(n, m, k); heard(n, m, k, by) }
        val f = plan(VideoEdit(listOf(clip(1, mute, 0.0, 1.0), clip(2, a, 0.0, 1.0)))); both("mudo al principio", f) { n, k, by -> seen(n, f, k); heard(n, f, k, by) }
        val l = plan(VideoEdit(listOf(clip(1, late, 0.0, 2.0), clip(2, c, 0.0, 1.0)))); both("sonido que entra tarde", l) { n, k, by -> seen(n, l, k)
            val x = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val into = x.edge(800, 0.5.t(), true)?.minus(0.5.t())?.ms(); val out = x.edge(800, 1.5.t(), false)?.minus(1.5.t())?.ms(); val next = x.edge(1300, 2 * s, true)?.minus(2 * s)?.ms()
            tell(listOf(into, out, next).all { it != null && abs(it) <= by }, "$n: entra a $into ms, acaba a $out ms y el siguiente empieza a $next ms de lo suyo") }
        val q = plan(VideoEdit(listOf(clip(1, mute, 0.0, 1.0)))); val k = lab.export(q); seen("todo mudo", q, k); tell(k.sound == null, "todo mudo: el archivo no lleva pista de sonido")
    }

    private fun formats() {
        val l = listOf(mono, left, other); val alone = l.map { f -> lab.preview(listOf(plan(VideoEdit(listOf(clip(1, f, 0.0, 1.0)))))).single().sound }
        val p = plan(VideoEdit(l.mapIndexed { i, f -> clip(i + 1, f, 0.0, 1.0) }))
        both("sonidos distintos", p) { n, k, by -> seen(n, p, k); val x = k.sound ?: return@both tell(false, "$n: no tiene sonido")
            l.forEachIndexed { i, f -> val at = i * s + s / 2; val now = (0..1).map { x.level(f.hz!!, at, side = it) }; val was = (0..1).map { alone[i]?.level(f.hz!!, s / 2, side = it) ?: 99.0 }
                tell(now.zip(was).all { (y, z) -> if (z < -40) y < -40 else near(y, z, 1.0) }, "$n: ${f.file} suena como solo: ${now.map { it.db() }} y ${was.map { it.db() }}"); val hz = x.pitch(f.hz!! - 100, f.hz + 100, at); tell(abs(hz - f.hz) <= 5, "$n: ${f.file} conserva su tono: $hz Hz de ${f.hz}")
                if (i > 0) { val e = x.edge(f.hz, i * s, true, now[0])?.minus(i * s)?.ms(); tell(e != null && abs(e) <= by, "$n: ${f.file} entra a $e ms del corte") } }
            // Y sin compararlo con lo que salió antes del mismo motor: cada lado tiene que oírse.
            fun side(i: Int, k: Int) = x.level(l[i].hz!!, i * s + s / 2, side = k)
            tell(side(1, 1) < -40 && near(side(1, 0), 0.0, 1.0), "$n: lo que va solo por la izquierda se queda ahí"); tell(near(side(2, 0), 0.0, 1.0) && near(side(2, 1), 0.0, 1.0), "$n: ${l[2].file} suena por los dos lados")
            tell(side(0, 0) > -7 && near(side(0, 0), side(0, 1), 0.5), "$n: ${l[0].file}, de un solo canal, suena igual por los dos lados") }
    }

    private fun volume() {
        val e = VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, b, 0.0, 1.0), clip(3, c, 0.0, 1.0), clip(4, a, 1.0, 2.0))); val full = plan(e); val some = plan(e.dress(1) { it.copy(volume = 0.5f) }.dress(2) { it.copy(volume = 0f) })
        tell(full.sameCuts(some), "volumen: cambiarlo no obliga a preparar el vídeo otra vez"); val (x, y, z) = lab.preview(listOf(full, some, full)); heard("volumen entero, vista previa", full, x, 20); heard("volumen por trozos, vista previa", some, y, 20); heard("volumen entero otra vez, vista previa", full, z, 20)
        val out = lab.export(some); heard("volumen por trozos, exportado", some, out, 30)
        // Lo que tarda cada salto: si algo falla, distingue un cambio lento de un trozo entero deslizándose.
        for ((n, k) in listOf("vista previa" to y, "exportado" to out)) k.sound?.let { h -> for ((hz, cut, v) in listOf(Triple(800, 1L, "a la mitad"), Triple(1300, 2L, "a nada"), Triple(500, 3L, "de nada a entero"))) say("DATO volumen por trozos, $n, corte de $cut s, $v: " + listOf(10, 20, 30, 50, 100, 200).joinToString { "a $it ms ${h.level(hz, cut * s + it * s / 1000, 0.02).db()}" }) }
        // Igual de fuerte de punta a punta: que no vaya deslizándose.
        for ((n, k) in listOf("vista previa" to y, "exportado" to out)) k.sound?.let { h -> val l = listOf(Triple(800, 1.05, 0.5), Triple(800, 1.95, 0.5), Triple(500, 3.05, 1.0), Triple(500, 3.9, 1.0)).map { (hz, t, v) -> h.level(hz, t.t(), 0.04) to 20 * log10(v) }; tell(l.all { near(it.first, it.second, 1.0) }, "volumen por trozos, $n: igual al empezar que al acabar cada trozo: ${l.map { it.first.db() }}") }
    }

    private fun ramps() {
        val e = VideoEdit(listOf(clip(1, a, 0.0, 2.0), clip(2, b, 0.0, 1.0))).dress(0) { it.copy(fadeIn = s, fadeOut = s / 2) }; val p = plan(e); val cut = plan(e.split(s / 2) { p.frame }!!)
        tell(cut.parts.size == 3, "subida y bajada: se divide dentro de la subida"); val spots = listOf(0.25, 0.5, 0.75, 1.25, 1.625, 1.75, 1.875).map { it.t() }; val want = listOf(0.25, 0.5, 0.75, 1.0, 0.75, 0.5, 0.25).map { 20 * log10(it) }
        fun at(n: String, k: CaseTake): List<Double> { val x = k.sound ?: return emptyList<Double>().also { tell(false, "$n: no tiene sonido") }; val l = spots.map { x.level(500, it, 0.05) }; tell(l.zip(want).all { (y, w) -> near(y, w, 1.5) }, "$n: ${l.map { it.db() }} (tiene que ser ${want.map { it.db() }})"); val r = x.level(800, 2 * s + s / 2); tell(near(r, 0.0, 1.0), "$n: el siguiente, entero (${r.db()})"); return l }
        val whole = mutableListOf<List<Double>>(); both("subida y bajada", p) { n, k, _ -> seen(n, p, k); whole += at(n, k) }; var i = 0
        both("dividido en la subida", cut) { n, k, _ -> val l = at(n, k); val was = whole[i++]; tell(l.size == was.size && l.zip(was).all { (y, z) -> near(y, z, 1.0) }, "$n: suena igual que sin dividir") }
    }

    private fun music() {
        val long = lab.wav("musica.wav", song, 6); val short = lab.wav("corta.wav", song, 1); val base = VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, mute, 0.0, 1.0), clip(3, c, 0.0, 1.0)))
        val e = base.sound(long, 0.5f).let { it.hear(it.sounds[0].id) { m -> m.copy(fadeIn = s / 2, fadeOut = s) } }; val p = plan(e); val low = plan(e.hear(e.sounds[0].id) { it.copy(volume = 0.25f) })
        fun check(n: String, q: VideoPlan, k: CaseTake, vol: Double, by: Int) { seen(n, q, k); heard(n, q, k, by); val x = k.sound ?: return
            val at = listOf(0.25 to 0.5, 1.5 to 1.0, 2.25 to 0.75, 2.5 to 0.5, 2.75 to 0.25).map { (t, v) -> x.level(song, t.t(), 0.05) to 20 * log10(v * vol) }; tell(at.all { (y, w) -> near(y, w, 1.5) }, "$n: la música, a ${at.map { it.first.db() }} (tiene que ser ${at.map { it.second.db() }})")
            val end = x.level(song, 3 * s - s / 50, 0.03); tell(end < 20 * log10(vol) - 20, "$n: al final ya casi no se oye (${end.db()})"); tell(x.peak < 0.95, "$n: no se satura (${(x.peak * 100).roundToInt()} %)") }
        val (x, y) = lab.preview(listOf(p, low)); check("música, vista previa", p, x, 0.5, 20); check("música más baja, vista previa", low, y, 0.25, 20); check("música, exportado", p, lab.export(p), 0.5, 30)
        val q = plan(base.sound(short, 1f)); both("música corta", q) { n, k, by -> val z = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val out = z.edge(song, s, false)?.minus(s)?.ms(); val after = z.level(song, 1.2.t()); tell(out != null && abs(out) <= by && after < -50, "$n: acaba a $out ms de lo suyo y después no suena (${after.db()})"); seen(n, q, k) }
        val o = plan(VideoEdit(listOf(clip(1, mute, 0.0, 2.0))).sound(long, 1f)); both("solo música", o) { n, k, _ -> val l = k.sound?.level(song, s); tell(l != null && near(l, 0.0, 1.0), "$n: suena a ${l?.db()}"); seen(n, o, k) }
    }

    /** Cada uno por su cuenta: movidos, recortados, divididos y a la vez. */
    private fun several() {
        val x = lab.wav("tarde-1.wav", 2100, 6, 1.0); val y = lab.wav("otro.wav", 3100, 2); val base = VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, mute, 0.0, 1.0), clip(3, c, 0.0, 1.0)))
        val e = base.sound(x, 0.5f).trimSound(1, true, 1.25.t(), x.duration).placeSound(1, 0.5.t()).sound(y, 0.4f, s).trimSound(2, false, 2.5.t(), y.duration).splitSound(2, 1.5.t())!!.hear(3) { it.copy(volume = 0.2f) }; val p = plan(e)
        both("varios sonidos", p) { n, k, by -> seen(n, p, k); heard(n, p, k, by); val z = k.sound ?: return@both
            val l = listOf(z.edge(2100, 0.5.t(), true, -6.02)?.minus(0.5.t()), z.edge(3100, s, true, -7.96)?.minus(s), z.edge(3100, 2.5.t(), false, -13.98)?.minus(2.5.t())).map { it?.ms() }; tell(l.all { it != null && abs(it) <= by }, "$n: entran y salen a $l ms de su sitio")
            val v = listOf(2100 to 0.75, 2100 to 2.75, 3100 to 1.25, 3100 to 2.0).map { (hz, t) -> z.level(hz, t.t()) }; tell(v.zip(listOf(-6.02, -6.02, -7.96, -13.98)).all { (o, w) -> near(o, w, 1.0) }, "$n: cada uno a su volumen: ${v.map { it.db() }}") }
        val f = base.sound(x, 1f).trimSound(1, true, 1.25.t(), x.duration).placeSound(1, 0.5.t()).hear(1) { it.copy(fadeIn = s, fadeOut = s) }; val cut = plan(f.splitSound(1, s)!!.splitSound(2, 2.25.t())!!)
        both("sonido dividido en la subida y en la bajada", cut) { n, k, _ -> val z = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val at = listOf(0.75 to 0.25, 1.25 to 0.75, 1.75 to 1.0, 2.15 to 0.85, 2.5 to 0.5, 2.75 to 0.25); val v = at.map { (t, _) -> z.level(2100, t.t(), 0.05) }
            tell(v.zip(at).all { (o, w) -> near(o, 20 * log10(w.second), 1.5) }, "$n: ${v.map { it.db() }} (tiene que ser ${at.map { (20 * log10(it.second)).db() }})")
            // Donde se cortó no puede quedar un hueco, ni de unas centésimas.
            for ((t, w) in listOf(1.0 to 0.5, 2.25 to 0.75)) { val u = (-2..2).map { z.level(2100, (t + it / 100.0).t(), 0.02) }; tell(u.all { near(it, 20 * log10(w), 3.0) }, "$n: sin hueco en el corte de $t s: ${u.map { it.db() }}") } }
        val hz = List(VideoSound.MOST) { 2100 + 500 * it }; val crowd = plan(hz.foldIndexed(base) { i, q, h -> q.sound(lab.wav("grupo-$i.wav", h, 4), 0.2f) }); both("todos los que caben, a la vez", crowd) { n, k, by -> heard(n, crowd, k, by); val z = k.sound ?: return@both; val v = hz.map { z.level(it, 1.5.t()) }; tell(v.all { near(it, -13.98, 1.0) } && z.peak < 0.95, "$n: ${v.map { it.db() }}, sin saturarse (${(z.peak * 100).roundToInt()} %)") }
    }

    /** Un tono con un cuarto de segundo callado delante: se oye dónde vuelve a empezar. */
    private fun repeated() {
        val y = lab.wav("vuelta.wav", 2100, 1, 0.25); val base = VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, mute, 0.0, 1.0), clip(3, c, 0.0, 1.0)))
        fun check(n: String, k: CaseTake, by: Int, turns: List<Pair<Double, Boolean>>, on: List<Double>, off: List<Double>) { val z = k.sound ?: return tell(false, "$n: no tiene sonido")
            val l = turns.map { (t, up) -> z.edge(2100, t.t(), up, -6.02)?.minus(t.t())?.ms() }; tell(l.all { it != null && abs(it) <= by }, "$n: cada vuelta entra y acaba a $l ms de su sitio")
            val v = on.map { z.level(2100, it.t()) }; val w = off.map { z.level(2100, it.t(), 0.05) }; tell(v.all { near(it, -6.02, 1.0) } && w.all { it < -40 }, "$n: suena a ${v.map { it.db() }} y calla a ${w.map { it.db() }}") }
        val p = plan(base.sound(y, 0.5f).loopSound(1, true)); both("repetido", p) { n, k, by -> seen(n, p, k); heard(n, p, k, by); check(n, k, by, listOf(0.25 to true, 1.0 to false, 1.25 to true, 2.0 to false, 2.25 to true), listOf(0.6, 1.6, 2.6), listOf(0.1, 1.1, 2.1)) }
        // Dividido a media vuelta y acabado antes que el vídeo.
        val q = plan(base.sound(y, 0.5f, s / 2).loopSound(1, true).splitSound(1, 1.2.t())!!.trimSound(2, false, 2.9.t(), y.duration)); both("repetido y dividido", q) { n, k, by -> check(n, k, by, listOf(0.75 to true, 1.5 to false, 1.75 to true, 2.5 to false, 2.75 to true), listOf(1.0, 1.35, 2.1), listOf(0.6, 1.6, 2.6, 2.95)); val z = k.sound ?: return@both; val u = (-2..2).map { z.level(2100, (1.2 + it / 100.0).t(), 0.02) }; tell(u.all { near(it, -6.02, 3.0) }, "$n: sin hueco donde se dividió: ${u.map { it.db() }}") }
        // Un tono entero que casa consigo mismo: entre vuelta y vuelta no puede callarse.
        val r = plan(base.sound(lab.wav("llena.wav", 2100, 1), 0.5f).loopSound(1, true)); both("repetido sin silencios", r) { n, k, _ -> val z = k.sound ?: return@both tell(false, "$n: no tiene sonido"); for (t in 1..2) { val u = (-2..2).map { z.level(2100, (t + it / 100.0).t(), 0.02) }; tell(u.all { near(it, -6.02, 3.0) }, "$n: sin hueco al volver a empezar en $t s: ${u.map { it.db() }}") } }
    }

    /** La voz es un tono que empieza en el segundo 1 de su archivo: ahí baja lo demás, y después vuelve. */
    private fun ducked() {
        val raw = lab.wav("voz.wav", 3100, 2, 1.0); val db = lab.levels(raw); if (db == null) return tell(false, "bajar al hablar: no se puede medir la voz"); val talk = Ducking.talk(db); val voice = raw.copy(talk = talk)
        tell(talk.size == 1 && abs((talk[0].from - s).ms()) <= 60 && abs((talk[0].to - 2 * s).ms()) <= 60, "bajar al hablar: se oye la voz de ${talk.map { "${it.from.ms()} a ${it.to.ms()}" }} ms (tiene que ser de 1000 a 2000)")
        val base = VideoEdit(listOf(clip(1, a, 0.0, 1.5), clip(2, b, 0.0, 1.5))).sound(lab.wav("fondo.wav", song, 6), 0.5f).sound(voice, 0.8f, voice = true).copy(duck = 0.25f); val p = VideoPlan.of(base, made.values.toList(), audios = listOf(voice))!!; val whole = VideoPlan.of(base.copy(duck = null), made.values.toList(), audios = listOf(voice))!!
        tell(p.sameCuts(whole), "bajar al hablar: ponerlo no obliga a preparar el vídeo otra vez")
        fun check(n: String, q: VideoPlan, k: CaseTake, low: Double) { seen(n, q, k); val z = k.sound ?: return tell(false, "$n: no tiene sonido"); val db = { v: Double -> 20 * log10(v) }
            val at = listOf(Triple(song, 0.5, 0.5), Triple(song, 1.25, 0.5 * low), Triple(song, 1.75, 0.5 * low), Triple(song, 2.8, 0.5), Triple(500, 0.5, 1.0), Triple(500, 1.25, low), Triple(800, 1.75, low), Triple(800, 2.8, 1.0), Triple(3100, 1.5, 0.8)); val v = at.map { (hz, t, _) -> z.level(hz, t.t()) }
            tell(v.zip(at).all { (o, w) -> near(o, db(w.third), 1.0) }, "$n: ${v.map { it.db() }} (tiene que ser ${at.map { db(it.third).db() }})"); tell(z.peak < 0.95, "$n: no se satura (${(z.peak * 100).roundToInt()} %)") }
        val (x, y) = lab.preview(listOf(whole, p)); check("sin bajar al hablar, vista previa", whole, x, 1.0); check("bajar al hablar, vista previa", p, y, 0.25); check("bajar al hablar, exportado", p, lab.export(p), 0.25)
    }

    private fun color() {
        val e = VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, b, 0.0, 1.0), clip(3, c, 0.0, 1.0))); val bare = plan(e); val some = plan(e.dress(1) { it.copy(color = PhotoEdit(exposure = 0.3f)) })
        val shots = lab.preview(listOf(bare, some, bare)) + lab.export(bare) + lab.export(some); val (x, y, z) = shots
        fun check(n: String, was: CaseTake, k: CaseTake) { seen(n, some, k); heard(n, some, k, 30); val by = k.frames.associateBy { it.at / some.frame }; val l = was.frames.mapNotNull { o -> by[o.at / some.frame]?.let { o to it } }; tell(l.size == was.frames.size && l.size == k.frames.size, "$n: los mismos fotogramas con y sin color"); val mid = l.filter { it.first.at + 1 >= s && it.first.at + 1 < 2 * s }; val rest = l - mid.toSet()
            tell(mid.isNotEmpty() && mid.all { (o, m) -> m.light >= o.light + 4 }, "$n: el color, en todo el trozo del medio y desde el corte"); tell(rest.isNotEmpty() && rest.all { (o, m) -> abs(m.light - o.light) <= 6 }, "$n: los otros dos, sin cambios") }
        check("color en medio, vista previa", x, y); check("color en medio, exportado", shots[3], shots[4]); seen("sin color, vista previa", bare, x); seen("color quitado, vista previa", bare, z); tell(x.frames.size == z.frames.size && x.frames.zip(z.frames).all { (o, m) -> abs(o.light - m.light) <= 2 }, "color en medio: al quitarlo queda como estaba")
    }

    /** Lo que va encima: en su sitio, del derecho, a su hora (también a caballo de un corte y sobre un trozo con color y a otra velocidad) y con su transparencia; el vídeo de debajo no cambia. */
    private fun layered() {
        val w = CaseFrame.W; val h = CaseFrame.H; val base = PhotoLayers.page(w, h); val k = base.width / w.toFloat()
        fun box(id: Int, x: Double, y: Double, wide: Double, tall: Double, color: Long, opacity: Float = 1f) = DesignItem(id, DesignKind.SHAPE, (x * w * k).toFloat(), (y * h * k).toFloat(), (wide * w * k).toFloat(), (tall * h * k).toFloat(), color = color, opacity = opacity)
        // Azul arriba a la izquierda a mitad de vídeo, rojo abajo a la derecha todo el rato y, abajo en medio, blanco a medias al final.
        val blue = box(1, 0.15, 0.15, 0.3, 0.3, 0xFF0000FF); val red = box(2, 0.85, 0.85, 0.3, 0.3, 0xFFFF0000); val pale = box(3, 0.5, 0.8, 0.2, 0.12, 0xFFFFFFFF, 0.5f)
        val clips = listOf(clip(1, a, 0.0, 1.0), clip(2, b, 0.0, 2.0).copy(speed = 2f, color = PhotoEdit(exposure = 0.2f)), clip(3, c, 0.0, 1.0))
        val e = VideoEdit(clips).paged(base.copy(items = listOf(blue)), s / 2).paged(base.copy(items = listOf(blue, red)), 0).wholeLayer(2).paged(base.copy(items = listOf(blue, red, pale)), 2 * s + s / 2).trimLayer(1, false, s + s / 2)
        val p = plan(e); val out = lab.exportOver(p, e.layers!!.page); val bare = lab.export(plan(VideoEdit(clips)))
        seen("encima", p, out) { t, was -> (if (t + 1 >= s / 2 && t + 1 < s + s / 2) 'B' else was[0]) + was.substring(1, 3) + 'R' }
        tell(out.frames.size == bare.frames.size, "encima: los mismos fotogramas que sin nada (${out.frames.size} y ${bare.frames.size})")
        val pairs = out.frames.zip(bare.frames); val (late, early) = pairs.partition { it.first.at + 1 >= 2 * s + s / 2 }
        tell(early.isNotEmpty() && early.all { (x, y) -> abs(x.light - y.light) <= 6 }, "encima: donde no hay nada, el vídeo no cambia (hasta ${early.maxOfOrNull { (x, y) -> abs(x.light - y.light) }})")
        tell(late.isNotEmpty() && late.all { (x, y) -> abs(x.light - (y.light + 255) / 2) <= 8 }, "encima: el blanco a medias deja ver lo de debajo (${late.firstOrNull()?.let { "${it.second.light} pasa a ${it.first.light}" }})")
        heard("encima", p, out, 30)
    }

    /** Los subtítulos: abajo, justo mientras les toca (también a caballo de un corte y uno detrás de otro), y sin nada más encima. Su fondo claro sube la luz de abajo en medio. */
    private fun captioned() {
        val clips = listOf(clip(1, a, 0.0, 1.0), clip(2, b, 0.0, 1.0), clip(3, c, 0.0, 1.0)); val text = "l        l"
        val e = VideoEdit(clips).withCues(listOf(SubtitleCue(s / 2, s + s / 2, text), SubtitleCue(s + s / 2, 2 * s, text))).first.styleCaptions(CaptionStyle(size = CaptionStyle.BIG, ink = 0xFF000000))
        val p = plan(e); val out = lab.exportOver(p, e.sheet(p), e.captionSheet); val bare = lab.export(p.copy(over = emptyList())); seen("subtítulos", p, out)
        val (on, off) = out.frames.zip(bare.frames).partition { it.first.at + 1 >= s / 2 && it.first.at + 1 < 2 * s }
        tell(out.frames.size == bare.frames.size && on.size in 44..46, "subtítulos: ${out.frames.size} fotogramas, y se ven en ${on.size} de 45")
        tell(on.isNotEmpty() && on.all { (x, y) -> x.light - y.light > 50 }, "subtítulos: su fondo se ve abajo todo su rato (la luz pasa de ${on.firstOrNull()?.second?.light} a ${on.minOfOrNull { it.first.light }} como poco)")
        tell(off.isNotEmpty() && off.all { (x, y) -> abs(x.light - y.light) <= 6 }, "subtítulos: fuera de su rato no hay nada (hasta ${off.maxOfOrNull { (x, y) -> abs(x.light - y.light) }})")
        heard("subtítulos", p, out, 30)
    }

    /** Las transiciones: mientras dura cada una, los dos trozos a la vez como dice su descripción; fuera, cada fotograma en su sitio; y el sonido, cruzándose. */
    private fun crossing() {
        fun chain(l: List<VideoPass>): VideoPlan { val e = VideoEdit((0..l.size).map { i -> val f = if (i % 2 == 0) a else b; val at = i % 5 / 10.0; clip(i + 1, f, at, at + 1.2) }); return plan(l.foldIndexed(e) { i, x, v -> x.passed(i + 1, v) }) }
        val half = s / 2; val first = PassKind.entries.map { VideoPass(it, half) }; val rest = PassKind.entries.flatMap { k -> k.ways.drop(1).map { VideoPass(k, half, it) } }
        for ((name, l) in listOf("transiciones" to first, "transiciones, hacia los demás lados" to rest)) { val p = chain(l); both(name, p) { n, k, _ ->
            val want = (p.duration.toDouble() / p.frame).roundToInt(); tell(k.frames.size in want - 1..want + 1 && abs(k.duration - p.duration) <= p.frame, "$n: ${k.frames.size} fotogramas de $want y ${k.duration.ms()} ms de ${p.duration.ms()}")
            val wrong = k.frames.filter { f -> val q = p.parts.last { it.start <= f.at + 1 }; f.at + 1 >= q.start + (q.pass?.length ?: 0) && (f.corners != all.getValue(q.file).corners || f.number != ((q.from + f.at - q.start + 1) / p.frame).toInt()) }
            tell(wrong.isEmpty(), "$n: entre una y otra, cada fotograma en su sitio" + if (wrong.isEmpty()) "" else " (${wrong.size} mal: ${wrong.take(3).map { "${it.at.ms()} ms ${it.corners} ${it.number}" }})")
            p.parts.zipWithNext { q, r -> val v = r.pass ?: return@zipWithNext; val seen = k.frames.filter { it.at + 1 >= r.start && it.at + 1 < r.start + v.length }; val aspect = p.width / p.height.toFloat()
                fun of(x: VideoPlan.Part, at: Long): (Float, Float) -> Int { val num = ((x.from + at - x.start + 1) / p.frame).toInt(); return { u, w -> CaseFrame.color(all.getValue(x.file).corners, num, u.toDouble(), w.toDouble()).let { (c, d, e) -> (c shl 16) or (d shl 8) or e } } }
                fun close(c: Int, w: Int) = listOf(16, 8, 0).all { abs(((c shr it) and 255) - ((w shr it) and 255)) <= 45 }
                // Solo cuentan los puntos que no serían así con uno de los dos trozos a secas: el fondo, igual en los dos, no dice nada.
                val hit = IntArray(2); val told = IntArray(2); for (f in seen) { val left = of(q, f.at); val right = of(r, f.at); val k2 = PassPaint(v.step(((f.at - r.start + p.frame / 2) / v.length.toDouble()).toFloat(), aspect), aspect, left, right)
                    f.dots.forEachIndexed { i, c -> val (x, y) = CaseFrame.spot(i).let { (x, y) -> x.toFloat() to y.toFloat() }; val w = k2.at(x, y); val ok = close(c, w); listOf(left, right).forEachIndexed { m, o -> if (!close(o(x, y), w)) { told[m]++; if (ok) hit[m]++ } } } }
                // En los bordes que se mueven y en lo desenfocado no puede coincidir todo.
                val least = if (v.kind in listOf(PassKind.BLUR, PassKind.WHIP, PassKind.SPIN, PassKind.PIXELS, PassKind.GLITCH)) 60 else 80; val part = List(2) { hit[it] * 100 / told[it].coerceAtLeast(1) }
                tell(seen.size in 14..16 && told.all { it >= 20 } && part.all { it >= least }, "$n: ${v.kind.label}${if (v.kind.ways.isEmpty()) "" else ", " + v.way.label.lowercase()}: en ${seen.size} fotogramas, coincide el ${part[0]} % de los ${told[0]} puntos que ya no son del primero y el ${part[1]} % de los ${told[1]} que aún no son del segundo") }
            val x = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val mid = p.parts.drop(1).map { it.start + half / 2 }; val pairs = mid.map { x.level(500, it, 0.06) to x.level(800, it, 0.06) }; tell(pairs.all { (y, z) -> near(y, -6.02, 1.5) && near(z, -6.02, 1.5) }, "$n: a mitad de cada una suenan los dos a medias (de ${pairs.minOf { minOf(it.first, it.second) }.db()} a ${pairs.maxOf { maxOf(it.first, it.second) }.db()})")
            val solo = p.parts.mapIndexed { i, q -> val t = q.start + (q.pass?.length ?: 0) + s / 10; val own = all.getValue(q.file).hz!!; x.level(own, t, 0.08) to x.level(if (own == 500) 800 else 500, t, 0.08) }; tell(solo.all { near(it.first, 0.0, 1.0) && it.second < -30 }, "$n: y entre una y otra, solo el suyo (${solo.minOf { it.first }.db()} como poco; el otro, ${solo.maxOf { it.second }.db()})") } }
        // Con uno acelerado, sin sonido uno, y un vídeo encima justo en la transición.
        val e = VideoEdit(listOf(clip(1, a, 0.0, 1.5), clip(2, b, 0.0, 2.0), clip(3, mute, 0.0, 1.0)), tops = listOf(VideoTop(clip(1, c, 0.0, 1.0).copy(volume = 0f), 1, s, 0.26f, 0.26f, 0.4f))).speed(1, 2f).passed(1, VideoPass(PassKind.DISSOLVE, half)).passed(2, VideoPass(PassKind.PUSH, s / 4)); val p = plan(e); val k = lab.export(p); val n = "transiciones con velocidad y un vídeo encima, exportado"
        tell(abs(k.duration - p.duration) <= p.frame && p.duration == 2 * s + 3 * s / 4, "$n: ${k.duration.ms()} ms de ${p.duration.ms()}"); tell(k.frames.filter { it.at + 1 in s + s / 10..2 * s - s / 10 }.let { l -> l.isNotEmpty() && l.all { it.corners[0] == 'R' && it.corners[1] != 'G' || it.at < s + half } }, "$n: el de encima se ve también durante la transición")
        val x = k.sound; val l = listOf(x?.level(500, s / 2), x?.level(800, 1.65.t()), x?.level(500, 2 * s), x?.level(800, 2.5.t())).map { it ?: 99.0 }; tell(near(l[0], 0.0, 1.0) && near(l[1], 0.0, 3.0) && l[2] < -40 && l[3] < -40, "$n: cada uno suena en su rato: ${l.map { it.db() }}")
    }

    /** Los efectos: uno por trozo, y lo que sale tiene que ser lo que dice su descripción en ese momento. */
    private fun effects() { val kinds = FxKind.entries; val e = VideoEdit(kinds.mapIndexed { i, k -> val at = i % 5 / 5.0; clip(i + 1, a, at, at + 0.4).copy(fx = VideoFx(k, /* Con toda la fuerza, el centro de unos cuadros cae justo en el filo del dibujo de prueba y no se sabe qué color toca (52791275812). */ if (k == FxKind.PIXELS) 0.7f else 1f, /* Para que en su rato caiga uno. */ pace = if (k == FxKind.FLASH) 0.95f else /* Que lata justo al empezar su trozo, y despacio, para que se note en más fotogramas. */ if (k == FxKind.PULSE) (i * 0.4 * 1.4).let { ceil(it * VideoFx.SLOW) / it + 1e-4 }.toFloat() else 1f)) } + listOf(VideoFx(vignette = 1f), VideoFx(grain = 1f), null).mapIndexed { i, x -> clip(kinds.size + i + 1, a, 0.0, 0.4).copy(fx = x) }); val p = plan(e)
        val names = kinds.map { it.label } + listOf("Bordes oscuros", "Grano", "Sin efecto")
        both("efectos", p) { n, k, _ -> val want = (p.duration.toDouble() / p.frame).roundToInt(); tell(k.frames.size in want - 1..want + 1, "$n: ${k.frames.size} fotogramas de $want"); val sheets = mutableMapOf<Pair<PhotoOverlay, Int>, FxMap.Sheet>()
            fun close(c: Int, w: Int) = listOf(16, 8, 0).all { abs(((c shr it) and 255) - ((w shr it) and 255)) <= 45 }
            p.parts.forEachIndexed { i, q -> val seen = k.frames.filter { it.at + 1 >= q.start && it.at + 1 < q.start + q.length }; var all = 0; var good = 0; var told = 0; var hit = 0; val greys = mutableListOf<Int>()
                for (f in seen) { val num = ((q.from + f.at - q.start + 1) / p.frame).toInt(); /* Moverla uno o dos píxeles deja los puntos en el filo, con el color a medias (52833121970). */ val slides = q.fx?.kind.let { it == FxKind.PULSE || it == FxKind.SHAKE }; val img: (Float, Float) -> Int = { u, w -> (if (slides) CaseFrame.blend(a.corners, num, u.toDouble(), w.toDouble()) else CaseFrame.color(a.corners, num, u.toDouble(), w.toDouble())).let { (c, d, b) -> (c shl 16) or (d shl 8) or b } }
                    val x = FxPaint((q.fx ?: VideoFx()).copy(grain = 0f).step(f.at, p.width / p.height.toFloat()), p.width, p.height, { o, s -> sheets.getOrPut(o to s) { FxMap.film(o, s, p.width, p.height) } }, img)
                    /* Lo que se lee es un píxel: se compara con su centro, no con su esquina. */ f.dots.forEachIndexed { d, c -> val (u, v) = CaseFrame.spot(d).let { (u, v) -> (((u * p.width).toInt() + 0.5f) / p.width) to (((v * p.height).toInt() + 0.5f) / p.height) }; val w = x.at(u, v); val plain = img(u, v); val ok = close(c, w); all++; if (ok) good++; if (!close(plain, w)) { told++; if (ok) hit++ }; if (CaseFrame.color(a.corners, 0, u.toDouble(), v.toDouble()) == CaseFrame.color(a.corners, 0, 0.5, 0.35)) greys += (c shr 8) and 255 } }
                val mean = greys.average(); val spread = kotlin.math.sqrt(greys.sumOf { (it - mean) * (it - mean) } / greys.size.coerceAtLeast(1))
                // Los bordes que se mueven, los puntos finos y lo desenfocado no coinciden todos.
                val part = good * 100 / all.coerceAtLeast(1); val mine = hit * 100 / told.coerceAtLeast(1)
                tell(seen.size in 11..13 && part >= 85 && (told < 24 || mine >= 65), "$n: ${names[i]}: en ${seen.size} fotogramas, coincide el $part % de los puntos" + if (told < 24) "; cambia pocos ($told)" else ", y el $mine % de los $told que cambia")
                if (names[i] == "Grano") tell(spread > 4, "$n: el grano se ve (el gris varía ${(spread * 10).roundToInt() / 10.0})"); if (i == p.parts.lastIndex) tell(spread < 3, "$n: sin efecto, el gris es liso (varía ${(spread * 10).roundToInt() / 10.0})") } }
    }

    /** Una foto encima: la que lo tapa todo se ve entera, del derecho y con sus grises, justo mientras le toca; la pequeña, en su sitio, sin tocar lo demás. */
    /** Todas las animaciones, una detrás de otra, sobre algo quieto y debajo de algo quieto. Lo exportado tiene que ser lo que dibuja la pantalla, y no lo mismo parado. */
    private fun animated() {
        val each = s * 4 / 5; val ways = MotionKind.entries.map { VideoMotion(it, s * 2 / 5, it, s * 2 / 5) } + LoopKind.entries.map { VideoMotion(loop = it, pace = 1.5f) } +
            // Por puntos: corrida, ampliada, girada y a medio ver, con cada manera de ir de uno a otro.
            KeyPace.entries.map { VideoMotion(keys = listOf(VideoKey(0, -0.3f, 0.1f, 0.5f, -40f, pace = it), VideoKey(s * 2 / 5, 0.1f, -0.1f, 1.6f, 25f, 0.8f, it), VideoKey(s * 7 / 10, 0.25f, 0.2f, 0.8f, 90f))) } +
            // Sin contorno, las letras van en dos medias hojas; y la cortina, con la ola detrás.
            listOf(VideoMotion(MotionKind.TUMBLE, s * 2 / 5, MotionKind.TUMBLE, s * 2 / 5), VideoMotion(loop = LoopKind.WAVE, pace = 1.5f), VideoMotion(MotionKind.WIPE, s * 2 / 5, MotionKind.WIPE, s * 2 / 5, LoopKind.WAVE)); val plain = ways.size - 3; val base = PhotoLayers.page(CaseFrame.W, CaseFrame.H); val w = base.width.toFloat(); val h = base.height.toFloat()
        val back = DesignItem(1, DesignKind.SHAPE, w * 0.5f, h * 0.9f, w, h * 0.2f, color = 0xFF206080); val front = DesignItem(2, DesignKind.SHAPE, w * 0.5f, h * 0.1f, w, h * 0.2f, color = 0xFFFFFFFF, opacity = 0.5f)
        // Letras muy gordas, para que caigan puntos dentro; las formas, giradas también.
        fun item(i: Int): DesignItem { val turn = listOf(0f, 14f, -9f)[i % 3]; return if (i % 4 == 1 && i < plain && ways[i].let { it.enter?.part == null && it.loop?.part == null }) DesignItem(i + 3, DesignKind.SHAPE, w / 2, h / 2, w * 0.6f, h * 0.5f, rotation = turn, color = 0xFFE04020, shape = DesignShape.ROUND)
            else CaseInk.fitted(DesignItem(i + 3, DesignKind.TEXT, w / 2, h / 2, w * 0.95f, 100f, rotation = turn, color = 0xFF2030D0, edge = if (i < plain) 0.1f else 0f, edgeColor = 0xFF2030D0, text = "MM MM\nMM MM", fontSize = h * 0.29f, bold = true)) }
        var e = VideoEdit((0..(ways.size * each / (2 * s)).toInt()).map { clip(it + 1, a, 0.0, 2.0) }).paged(base.copy(items = listOf(back)), 0).wholeLayer(1); var items = listOf(back)
        ways.forEachIndexed { i, m -> items = items + item(i); e = e.paged(base.copy(items = items), i * each).trimLayer(i + 3, false, (i + 1) * each).animateLayer(i + 3) { m } }
        e = e.paged(base.copy(items = items + front), 0).wholeLayer(2); val p = plan(e); val page = e.layers!!.page; val k = lab.exportOver(p, page); val ink = CaseInk(page, p); val n = "animaciones, exportado"
        val want = (p.duration.toDouble() / p.frame).roundToInt(); tell(k.frames.size in want - 1..want + 1, "$n: ${k.frames.size} fotogramas de $want"); fun close(c: Int, v: Int) = listOf(16, 8, 0).all { abs(((c shr it) and 255) - ((v shr it) and 255)) <= 45 }
        ways.forEachIndexed { i, m -> var every = 0; var good = 0; var told = 0; var hit = 0; val seen = k.frames.filter { it.at + 1 >= i * each && it.at + 1 < (i + 1) * each }
            for (f in seen) { val t = (f.at + p.frame / 2) / p.frame * p.frame; val q = p.parts.last { it.start <= t }; val num = ((q.from + t - q.start) / p.frame).toInt(); val under = f.dots.indices.map { d -> val (x, y) = CaseFrame.spot(d); CaseFrame.color(a.corners, num, x, y).let { (r, g, b) -> (r shl 16) or (g shl 8) or b } }
                val live = ink.dots(t, under); val still = ink.dots(t, under, true); f.dots.forEachIndexed { d, c -> val ok = close(c, live[d]); every++; if (ok) good++; if (!close(live[d], still[d])) { told++; if (ok) hit++ } } }
            val part = good * 100 / every.coerceAtLeast(1); val mine = hit * 100 / told.coerceAtLeast(1); val small = m.loop != null && m.loop != LoopKind.SPIN && m.loop != LoopKind.BLINK
            tell(seen.size in 23..25 && part >= 92 && (if (small) told < 10 || mine >= 60 else told >= 40 && mine >= 75), "$n: ${listOfNotNull(m.enter?.label, m.loop?.label, m.keys.firstOrNull()?.let { "Puntos, " + it.pace.label.lowercase() }).joinToString(" y ")}${if (i < plain) "" else " sin contorno"}: en ${seen.size} fotogramas, coincide el $part % de los puntos y el $mine % de los $told que cambia moverse") }
    }
    /** Cada trozo con su efecto y, entre uno y otro, una transición: en ella los dos siguen con el suyo. El montaje es el que queda después de guardarlo y volver a abrirlo. */
    private fun dressed() {
        val fx = listOf(VideoFx(FxKind.MIRROR), VideoFx(FxKind.LEAK, 1f), VideoFx(FxKind.TRIO, vignette = 1f), VideoFx(FxKind.SCAN, 1f), VideoFx(FxKind.FOG, 1f), VideoFx(FxKind.CANVAS, 1f), VideoFx(FxKind.DREAM, 1f))
        val ways = listOf(VideoPass(PassKind.PUSH, s / 2), VideoPass(PassKind.DISSOLVE, s / 2), VideoPass(PassKind.WIPE, s / 2, PassWay.UP), VideoPass(PassKind.CIRCLE, s / 2), VideoPass(PassKind.COVER, s / 2, PassWay.RIGHT), VideoPass(PassKind.BLACK, s / 2))
        val made = ways.foldIndexed(VideoEdit(fx.mapIndexed { i, x -> val at = i % 5 / 10.0; clip(i + 1, if (i % 2 == 0) a else b, at, at + 1.2).copy(fx = x) })) { i, x, v -> x.passed(i + 1, v) }
        val e = kotlinx.serialization.json.Json.run { decodeFromString(VideoEdit.serializer(), encodeToString(VideoEdit.serializer(), made)) }; val p = plan(e); tell(e == made && p == plan(made) && p.parts.all { it.fx != null } && p.parts.drop(1).all { it.pass?.length == s / 2 }, "efecto y transición: guardado y vuelto a abrir, el montaje es el mismo")
        val sheets = mutableMapOf<Pair<PhotoOverlay, Int>, FxMap.Sheet>(); val aspect = p.width / p.height.toFloat(); fun close(c: Int, w: Int) = listOf(16, 8, 0).all { abs(((c shr it) and 255) - ((w shr it) and 255)) <= 45 }
        fun raw(q: VideoPlan.Part, at: Long): (Float, Float) -> Int { val num = ((q.from + at - q.start + 1) / p.frame).toInt(); return { u, w -> CaseFrame.color(all.getValue(q.file).corners, num, u.toDouble(), w.toDouble()).let { (c, d, x) -> (c shl 16) or (d shl 8) or x } } }
        fun worn(q: VideoPlan.Part, at: Long): (Float, Float) -> Int = FxPaint(q.fx!!.step(at, aspect), p.width, p.height, { o, n -> sheets.getOrPut(o to n) { FxMap.film(o, n, p.width, p.height) } }, raw(q, at))::at
        both("efecto y transición", p) { n, k, _ -> val want = (p.duration.toDouble() / p.frame).roundToInt(); tell(k.frames.size in want - 1..want + 1 && abs(k.duration - p.duration) <= p.frame, "$n: ${k.frames.size} fotogramas de $want y ${k.duration.ms()} ms de ${p.duration.ms()}")
            p.parts.zipWithNext { q, r -> val v = r.pass!!; val seen = k.frames.filter { it.at + 1 >= r.start && it.at + 1 < r.start + v.length }; var good = 0; var every = 0; var hit = 0; var told = 0
                fun mix(f: CaseFrame, of: (VideoPlan.Part, Long) -> (Float, Float) -> Int) = PassPaint(v.step(((f.at - r.start + p.frame / 2) / v.length.toDouble()).toFloat(), aspect), aspect, of(q, f.at), of(r, f.at))
                // Los que serían distintos sin los efectos dicen si siguen puestos durante la transición.
                for (f in seen) { val x = mix(f, ::worn); val bare = mix(f, ::raw); f.dots.forEachIndexed { i, c -> val (u, w) = CaseFrame.spot(i).let { (u, w) -> u.toFloat() to w.toFloat() }; val y = x.at(u, w); val ok = close(c, y); every++; if (ok) good++; if (!close(bare.at(u, w), y)) { told++; if (ok) hit++ } } }
                val part = good * 100 / every.coerceAtLeast(1); val mine = hit * 100 / told.coerceAtLeast(1)
                tell(seen.size in 14..16 && part >= 80 && told >= 20 && mine >= 65, "$n: de ${q.fx!!.kind!!.label} a ${r.fx!!.kind!!.label}, ${v.kind.label.lowercase()}: en ${seen.size} fotogramas, coincide el $part % de los puntos y el $mine % de los $told que cambian los efectos") } }
    }
    private fun pictured() {
        val w = CaseFrame.W; val h = CaseFrame.H; val base = PhotoLayers.page(w, h); lab.photo("fondo-1-1.png", CasePng.of(w, h, CaseFrame.paint("YBGR", 77)))
        fun put(id: Int, x: Float, y: Float, size: Float) = Designs.image(base, "fondo-1-1.png", w, h).copy(id = id, x = base.width * x, y = base.height * y, w = base.width * size, h = base.height * size)
        // La pequeña enseña su esquina de abajo a la derecha, roja, donde se mira la del vídeo, amarilla.
        val clips = listOf(clip(1, a, 0.0, 2.0), clip(2, a, 0.0, 1.0)); val whole = put(1, 0.5f, 0.5f, 1f); val small = put(2, 0.74f, 0.74f, 0.4f)
        val e = VideoEdit(clips).paged(base.copy(items = listOf(whole)), s / 2).trimLayer(1, false, s + s / 2).paged(base.copy(items = listOf(whole, small)), 2 * s)
        val p = plan(e); val out = lab.exportOver(p, e.layers!!.page); val (on, off) = out.frames.partition { it.at + 1 >= s / 2 && it.at + 1 < s + s / 2 }
        tell(out.frames.size in 89..91 && on.size in 29..31, "foto encima: ${out.frames.size} fotogramas, y se ve en ${on.size} de 30")
        tell(on.isNotEmpty() && on.all { it.corners == "YBGR" && it.number == 77 }, "foto encima: entera y del derecho (${on.map { "${it.corners} ${it.number}" }.distinct().take(3)})")
        // Una foto y un vídeo no guardan igual la misma luz: (110 / 255) en sRGB es 0,156, y eso en un vídeo es 0,156 ^ (1 / 1,961) = 99 / 255.
        tell(on.isNotEmpty() && on.all { abs(it.light - 99) <= 5 }, "foto encima: su gris 110 pasa al 99 del vídeo, que se ve igual (${on.minOfOrNull { it.light }} a ${on.maxOfOrNull { it.light }})")
        val wrong = off.filter { it.corners != (if (it.at + 1 >= 2 * s) "RGBR" else a.corners) || abs(it.light - 110) > 6 }
        tell(off.isNotEmpty() && wrong.isEmpty(), "foto encima: fuera de su rato no está, y la pequeña no toca lo demás" + if (wrong.isEmpty()) "" else " (${wrong.take(3).map { "${it.at.ms()} ms: ${it.corners} ${it.light}" }})")
        heard("foto encima", p, out, 30)
    }

    /** Vídeos encima: dos a la vez, uno en espejo y otro del revés, cada uno en su esquina, a su hora y con su sonido; uno a medias; y uno que lo tapa todo, para leer su número de fotograma. */
    private fun above() {
        fun top(c: VideoClip, on: Int, at: Double, x: Double, y: Double, size: Double = 0.4) = VideoTop(c, on, at.t(), x.toFloat(), y.toFloat(), size.toFloat())
        // La esquina de cada uno cae donde se mira la del vídeo.
        val clips = listOf(clip(1, a, 0.0, 1.0), clip(2, mute, 0.0, 1.0), clip(3, a, 0.0, 1.0)); val one = top(clip(1, c, 0.0, 1.0).copy(flip = true), 1, 0.5, 0.26, 0.26); val two = top(clip(2, b, 0.5, 1.5).copy(volume = 0.5f), 2, 0.0, 0.74, 0.74).copy(angle = 180f)
        val pale = top(clip(3, c, 1.0, 1.5).copy(volume = 0f, flip = true), 3, 0.5, 0.64, 0.94).copy(alpha = 0.5f)
        val e = VideoEdit(clips, tops = listOf(one, two, pale)); val p = plan(e); val bare = plan(VideoEdit(clips)); fun on(t: Long, x: Double, y: Double) = t + 1 >= x.t() && t + 1 < y.t()
        val same = listOf(lab.preview(listOf(bare)).single(), lab.export(bare)); var i = 0
        both("vídeo encima", p) { n, k, by ->
            seen(n, p, k) { t, was -> (if (on(t, 0.5, 1.5)) 'Y' else was[0]) + was.substring(1, 3) + if (on(t, 1.0, 2.0)) 'R' else was[3] }
            val was = same[i++]; val pairs = k.frames.zip(was.frames); val (late, early) = pairs.partition { it.first.at + 1 >= 2.5.t() }
            tell(k.frames.size == was.frames.size && early.all { (x, y) -> abs(x.light - y.light) <= 6 }, "$n: donde no hay nada, el vídeo no cambia (hasta ${early.maxOfOrNull { (x, y) -> abs(x.light - y.light) }})")
            tell(late.isNotEmpty() && late.all { (x, y) -> abs(x.light - (y.light + 440 / 3) / 2) <= 8 }, "$n: el que va a medias deja ver lo de debajo (${late.firstOrNull()?.let { "${it.second.light} pasa a ${it.first.light}" }})")
            val x = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val l = listOf(Triple(500, 0.25, 0.0), Triple(500, 0.75, 0.0), Triple(1300, 0.75, 0.0), Triple(1300, 1.25, 0.0), Triple(800, 1.25, -6.02), Triple(800, 1.75, -6.02), Triple(500, 2.5, 0.0)).map { (hz, t, w) -> x.level(hz, t.t()) to w }
            tell(l.all { near(it.first, it.second, 1.0) }, "$n: cada uno a su volumen: ${l.map { it.first.db() }} (tiene que ser ${l.map { it.second.db() }})"); val off = listOf(1300 to 0.25, 800 to 0.75, 500 to 1.5, 1300 to 1.75, 800 to 2.5, 1300 to 2.75).map { (hz, t) -> x.level(hz, t.t()) }; tell(off.all { it < -40 }, "$n: y callado donde no está: ${off.map { it.db() }}")
            val cuts = listOf(x.edge(1300, 0.5.t(), true)?.minus(0.5.t()), x.edge(1300, 1.5.t(), false)?.minus(1.5.t()), x.edge(800, s, true, -6.02)?.minus(s), x.edge(800, 2 * s, false, -6.02)?.minus(2 * s)).map { it?.ms() }; tell(cuts.all { it != null && abs(it) <= by }, "$n: su sonido entra y sale a $cuts ms de su sitio")
        }
        // Amarillo sobre gris: tapando del todo se vería mucho más claro.
        for (v in listOf(1f, 2f)) { val q = plan(VideoEdit(listOf(clip(1, a, 0.0, 2.0).copy(volume = 0f)), tops = listOf(top(clip(1, b, 0.2, 0.2 + v * 0.8).copy(speed = v), 1, 0.5, 0.5, 0.5, 1.0))))
            val name = "vídeo encima que lo tapa, a ${v.toInt()}×"; fun look(n: String, k: CaseTake) { val wrong = k.frames.filter { f -> val m = on(f.at, 0.5, 1.3); val at = if (m) 6 + ((f.at - 0.5.t() + 1) / q.frame * v).toInt() else (f.at / q.frame.toDouble() + 0.01).toInt(); f.corners != (if (m) b else a).corners || abs(f.number - at) > (if (m && v > 1f) 1 else 0) }; tell(k.frames.size in 59..61 && wrong.isEmpty(), "$n: ${k.frames.size} fotogramas, cada uno el suyo" + if (wrong.isEmpty()) "" else " (${wrong.size} mal: ${wrong.take(4).map { "${it.at.ms()} ms ${it.corners} ${it.number}" }})") }
            look("$name, vista previa", lab.preview(listOf(q)).single()); val k = lab.export(q); look("$name, exportado", k)
            val x = k.sound; val l = listOf(x?.level(800, 0.9.t()), x?.level(800, 0.25.t()), x?.level(800, 1.6.t())).map { it ?: 0.0 }; val into = x?.edge(800, 0.5.t(), true)?.minus(0.5.t())?.ms(); tell(near(l[0], 0.0, 3.0) && l[1] < -40 && l[2] < -40 && into != null && abs(into) <= 50, "$name, exportado: suena solo mientras está (${l.map { it.db() }}) y entra a $into ms") }
        // Moverlo no obliga a preparar el vídeo otra vez.
        val moved = plan(e.setTop(1) { it.copy(x = 0.5f, y = 0.2f) }); tell(p.sameCuts(moved), "vídeo encima: moverlo no obliga a preparar el vídeo otra vez"); val (_, z) = lab.preview(listOf(p, moved)); seen("vídeo encima movido, vista previa", moved, z) { t, was -> was.substring(0, 3) + if (on(t, 1.0, 2.0)) 'R' else was[3] }
    }

    /** Cómo se mezcla un vídeo con lo de debajo, y su marco con las esquinas redondas, derecho y girado. Se mira el amarillo (200, 200, 40) sobre el gris (110): los números salen de las fórmulas de cada mezcla en la norma del PDF. */
    private fun mixing() {
        val want = listOf(TopMix.NORMAL to 146.7, TopMix.MULTIPLY to 63.3, TopMix.SCREEN to 193.4, TopMix.OVERLAY to 126.5, TopMix.SOFT to 117.5, TopMix.DARKEN to 86.7, TopMix.LIGHTEN to 170.0, TopMix.DIFFERENCE to 83.3)
        fun one(i: Int, m: TopMix, alpha: Float) = VideoTop(clip(i + 1, c, 0.0, 0.2).copy(volume = 0f, flip = true), 1, (i * 0.2).t(), 0.64f, 0.94f, 0.4f, alpha = alpha, mix = m)
        // El último, multiplicado y además a medias.
        val under = clip(1, a, 0.0, 2.0); val p = plan(VideoEdit(listOf(under), tops = want.mapIndexed { i, (m, _) -> one(i, m, 1f) } + one(want.size, TopMix.MULTIPLY, 0.5f))); val all = want.map { it.first.label to it.second } + ("Multiplicar, a medias" to 86.6)
        for ((n, k) in listOf("mezcla y marco, vista previa" to lab.preview(listOf(p)).single(), "mezcla y marco, exportado" to lab.export(p))) { seen(n, p, k)
            all.forEachIndexed { i, (m, v) -> val l = k.frames.filter { it.at + 1 >= (i * 0.2).t() && it.at + 1 < (i * 0.2 + 0.2).t() }.map { it.light }; tell(l.isNotEmpty() && l.all { abs(it - v) <= 5 }, "$n: $m da ${l.minOrNull()} a ${l.maxOrNull()} (tiene que ser ${v.roundToInt()})") }
            val rest = k.frames.filter { it.at + 1 >= 1.8.t() }; tell(rest.isNotEmpty() && rest.all { abs(it.light - 110) <= 5 }, "$n: y sin nada encima, el gris de siempre") }
        // Casi todo tapado por uno muy redondo: en las esquinas se ve el de debajo y, donde se mira la luz, el marco.
        for ((turn, y) in listOf(0f to 0.45f, 180f to 0.45f)) { val f = VideoTop(clip(1, b, 0.0, 1.0).copy(volume = 0f), 1, 0, 0.5f, y, 0.9f, angle = turn, border = VideoTop.THICK, ink = 0xFFFFC878, corner = 1f); val e = VideoEdit(listOf(clip(1, a, 0.0, 1.0))); val bare = plan(e.copy(tops = listOf(f.copy(border = 0f)))); val q = plan(e.copy(tops = listOf(f)))
            val n = "mezcla y marco, a ${turn.roundToInt()} grados"; for ((how, l) in listOf("vista previa" to lab.preview(listOf(q, bare)), "exportado" to listOf(lab.export(q), lab.export(bare)))) { val (k, z) = l
                tell(k.frames.size in 29..31 && k.frames.all { it.corners == a.corners }, "$n, $how: por las esquinas redondas se ve el de debajo (${k.frames.map { it.corners }.distinct()})"); tell(k.frames.all { abs(it.light - 192) <= 5 }, "$n, $how: el marco, de su color (${k.frames.minOfOrNull { it.light }} a ${k.frames.maxOfOrNull { it.light }}, tiene que ser 192)")
                tell(z.frames.size in 29..31 && z.frames.all { it.corners == a.corners && abs(it.light - 110) <= 5 }, "$n, $how: sin marco, solo las esquinas") } }
    }

    /** A un vídeo de encima, que lo tapa todo, se le quita el verde de una esquina: ahí se ve el de debajo, y lo demás queda igual. Derecho, girado y con marco; quitando un gris; y con un filtro a la vez. */
    private fun keyed() {
        fun screen(v: Int) = (0..255).first { VideoTone.table[it] >= v }.toLong()
        fun color(l: List<Int>) = 0xFF000000 or (screen(l[0]) shl 16) or (screen(l[1]) shl 8) or screen(l[2])
        val dull = CaseFrame.color(b.corners, 0, 0.5, 0.2); val leaf = CaseFrame.color(b.corners, 0, 0.9, 0.9); val green = VideoHole(color(leaf), 0.4f, 0.1f, 0f); val grey = VideoHole(color(dull), 0.2f, 0f)
        // El color que se toca en su imagen es el de la pantalla: pasado a los de un vídeo, tiene que ser el que se grabó. Si iOS lo diera ya pasado, quedaría unos diez más bajo.
        val told = CaseFilm("con-etiqueta.mov", b.corners, null, tagged = true); clip(8, told, 0.0, 2.0)
        for ((n, x, y) in listOf(Triple("verde", 0.9, 0.9), Triple("gris", 0.5, 0.2))) { val l = CaseFrame.color(b.corners, 0, x, y); val c = lab.picked(told, s / 2, x.toFloat(), y.toFloat()); val got = listOf(16, 8, 0).map { VideoTone.table[((c shr it) and 255).toInt()] }; tell(got.zip(l).all { (g, w) -> abs(g - w) <= 6 }, "quitar un color, tocarlo: el $n se lee como $got, y es $l") }
        // Uno sin etiqueta: iOS puede suponer otros colores para la imagen que para el vídeo. Se apunta, no se juzga.
        say("DATO quitar un color, tocarlo en un vídeo que no dice sus colores: el verde se lee como ${lab.picked(b, s / 2, 0.9f, 0.9f).let { c -> listOf(16, 8, 0).map { VideoTone.table[((c shr it) and 255).toInt()] } }}, y es ${CaseFrame.color(b.corners, 0, 0.9, 0.9)}")
        fun one(h: VideoHole?, turn: Float = 0f, edge: Float = 0f, dye: PhotoEdit? = null) = VideoTop(clip(2, b, 0.0, 0.5).copy(volume = 0f, color = dye), 1, 0, 0.5f, 0.5f, 1f, turn, border = edge, ink = 0xFFFFFFFF, hole = h)
        // Debajo, dos vídeos multiplicados: su gris es otro, y si no se quitara nada se notaría en todos los puntos.
        val dyed = PhotoEdit(exposure = 0.3f); val under = clip(1, a, 0.0, 0.5); val dark = VideoTop(clip(1, c, 0.0, 0.5).copy(volume = 0f), 1, 0, 0.5f, 0.5f, 1f, mix = TopMix.MULTIPLY)
        for ((what, o) in listOf("verde" to one(green), "verde, del revés" to one(green, 180f), "verde, con marco" to one(green, 0f, VideoTop.THICK), "gris" to one(grey), "verde y con más brillo" to one(green, dye = dyed))) { val p = plan(VideoEdit(listOf(under), tops = listOf(dark, o))); val map = HoleMap(o.hole!!, o.clip.color); val out = FloatArray(4)
            for ((how, k) in listOf("vista previa" to lab.preview(listOf(p)).single(), "exportado" to lab.export(p))) { var every = 0; var good = 0; var open = 0; var shut = 0; var edge = 0; var white = 0
                for (f in k.frames) { val n = ((f.at + p.frame / 2) / p.frame).toInt(); f.dots.forEachIndexed { d, c0 -> val (x, y) = CaseFrame.spot(d); val turned = o.angle != 0f; val u = if (turned) 1 - x else x; val v = if (turned) 1 - y else y; val seen = listOf(16, 8, 0).map { (c0 shr it) and 255 }
                    // Pegado al canto del marco, no se mira: la compresión mezcla.
                    val deep = minOf(minOf(x, 1 - x) * CaseFrame.W, minOf(y, 1 - y) * CaseFrame.H) - o.border * CaseFrame.H
                    if (o.border > 0f && abs(deep) < 10) return@forEachIndexed; if (o.border > 0f && deep < 0) { edge++; if (seen.all { it > 225 }) white++; return@forEachIndexed }
                    val low = CaseFrame.color(a.corners, n, x, y).zip(CaseFrame.color(c.corners, n, x, y)) { q, w -> q * w / 255 }; val top = CaseFrame.color(b.corners, n, u, v); map.at(top[0] / 255f, top[1] / 255f, top[2] / 255f, out); val want = low.mapIndexed { i, q -> (out[i] * 255 * out[3] + q * (1 - out[3])).roundToInt() }
                    // Solo cuenta como quitado donde lo de debajo es distinto.
                    val apart = low.indices.any { abs(low[it] - out[it] * 255) > 50 }; every++; if (seen.zip(want).all { (q, w) -> abs(q - w) <= 30 }) { good++; if (apart && out[3] < 0.05f) open++; if (out[3] > 0.95f) shut++ } } }
                tell(k.frames.size in 14..16 && good * 100 >= every * 92 && open >= (if (o.border > 0f) 10 else 30) && shut > 30, "quitar un color, $how: $what: coincide el ${good * 100 / every.coerceAtLeast(1)} % de $every puntos, $open de lo que se quita y $shut de lo que se queda")
                if (o.border > 0f) tell(edge > 100 && white * 100 >= edge * 95, "quitar un color, $how: $what: el marco sigue entero ($white de $edge puntos)") } }
    }

    /** Un vídeo de encima, que lo tapa todo, visto por una forma: dentro se ve él y fuera el de debajo, o al revés. Con borde suave, con marco que sigue la forma y quitándole a la vez un color. */
    private fun masked() {
        val under = clip(1, a, 0.0, 0.5); val dark = VideoTop(clip(1, c, 0.0, 0.5).copy(volume = 0f), 1, 0, 0.5f, 0.5f, 1f, mix = TopMix.MULTIPLY); val ink = 0xFFFFC878; val leaf = CaseFrame.color(b.corners, 0, 0.9, 0.9)
        fun screen(v: Int) = (0..255).first { VideoTone.table[it] >= v }.toLong()
        val green = VideoHole(0xFF000000 or (screen(leaf[0]) shl 16) or (screen(leaf[1]) shl 8) or screen(leaf[2]), 0.4f, 0.1f, 0f)
        fun one(m: VideoMask, turn: Float = 0f, edge: Float = 0f, h: VideoHole? = null) = VideoTop(clip(2, b, 0.0, 0.5).copy(volume = 0f), 1, 0, 0.5f, 0.5f, 1f, turn, border = edge, ink = ink, hole = h, mask = m)
        val heart = VideoMask(MaskShape.HEART, 0.42f, 0.4f, 0.9f, 1.3f, 20f); val oval = VideoMask(MaskShape.CIRCLE, 0.4f, 0.55f, 0.7f, 1.6f, 20f)
        for ((what, o) in listOf("círculo" to one(VideoMask(MaskShape.CIRCLE, 0.4f, 0.42f, 0.9f)), "rectángulo" to one(VideoMask(MaskShape.BOX, 0.55f, 0.4f, 0.6f, 1.5f, 25f)), "franja por fuera" to one(VideoMask(MaskShape.BAND, 0.4f, 0.55f, 0.4f, angle = -35f, out = true)), "mitad con borde suave" to one(VideoMask(MaskShape.HALF, 0.5f, 0.6f, angle = 15f, soft = 1f)),
            "corazón" to one(heart), "corazón, del revés" to one(heart, 180f), "estrella" to one(VideoMask(MaskShape.STAR, 0.55f, 0.45f, 1.2f, 1.2f, 10f)), "corazón con marco" to one(heart.copy(size = 1.1f), 0f, VideoTop.THICK), "mitad suave con marco fino" to one(VideoMask(MaskShape.HALF, 0.5f, 0.6f, angle = 15f, soft = 1f), 0f, 0.03f), "círculo quitando el verde" to one(VideoMask(MaskShape.CIRCLE, 0.7f, 0.7f, 1f, 1.4f), h = green),
            // Más pequeño, fuera del centro, girado, en espejo, medio transparente y mezclado: nada de eso mueve la máscara de sitio.
            "óvalo en uno pequeño y girado" to one(oval, 25f).let { it.copy(x = 0.58f, y = 0.45f, size = 0.75f, clip = it.clip.copy(flip = true)) }, "óvalo medio transparente" to one(oval.copy(y = 0.2f)).copy(alpha = 0.45f), "óvalo con trama y esquinas" to one(oval.copy(size = 1f, out = true)).copy(mix = TopMix.SCREEN, corner = 0.5f))) {
            // Sobre casi negro, la trama sale igual que sin mezclar: esa va directamente sobre el de abajo.
            val bare = o.mix == TopMix.SCREEN; val p = plan(VideoEdit(listOf(under), tops = if (bare) listOf(o) else listOf(dark, o))); val t = p.tops.last(); val map = MaskKey.of(o.mask!!, t.part.w, t.part.h, t.border, t.corner).map; val hole = o.hole?.let { HoleMap(it) }; val out = FloatArray(4); val px = 1f / CaseFrame.H; val small = o.size < 1f
            fun on(u: Double, v: Double) = u > 0 && u < 1 && v > 0 && v < 1
            fun own(u: Double, v: Double) = if (on(u, v)) map.at(u.toFloat(), v.toFloat(), px, true) else 0f
            fun rim(u: Double, v: Double) = if (on(u, v)) map.rim(u.toFloat(), v.toFloat(), px) else 0f
            val turn = -t.angle * PI / 180
            for ((how, k) in listOf("vista previa" to lab.preview(listOf(p)).single(), "exportado" to lab.export(p))) { var every = 0; var good = 0; var inside = 0; var outside = 0; var edged = 0
                for (f in k.frames) { val n = ((f.at + p.frame / 2) / p.frame).toInt(); f.dots.forEachIndexed { d, c0 -> val (x, y) = CaseFrame.spot(d); val seen = listOf(16, 8, 0).map { (c0 shr it) and 255 }
                    val dx = x * p.width - t.part.x - t.part.w / 2; val dy = y * p.height - t.part.y - t.part.h / 2; val u = (dx * kotlin.math.cos(turn) - dy * kotlin.math.sin(turn)) / t.part.w + 0.5; val v = (dx * kotlin.math.sin(turn) + dy * kotlin.math.cos(turn)) / t.part.h + 0.5
                    val mine = own(u, v); val edge = rim(u, v); fun pic(u: Double, v: Double) = if (on(u, v)) CaseFrame.color(b.corners, n, if (o.clip.flip) 1 - u else u, v) else null
                    // Pegado a un borde duro, de la máscara o de su dibujo, no se mira: la compresión mezcla.
                    if (listOf(-0.03 to 0.0, 0.03 to 0.0, 0.0 to -0.03, 0.0 to 0.03).any { (i, j) -> abs(own(u + i, v + j) - mine) > 0.15f || abs(rim(u + i, v + j) - edge) > 0.15f || small && pic(u + i, v + j) != pic(u, v) }) return@forEachIndexed
                    val low = CaseFrame.color(a.corners, n, x, y).zip(CaseFrame.color(c.corners, n, x, y)) { q, w -> if (bare) q else q * w / 255 }; val top = pic(u, v) ?: low; var left = 1f; val raw = if (hole == null) top.map { it.toFloat() } else { hole.at(top[0] / 255f, top[1] / 255f, top[2] / 255f, out); left = out[3]; out.take(3).map { it * 255 } }
                    val cover = mine * left + edge; val want = low.indices.map { i -> if (cover <= 0f) low[i] else { val q = (raw[i] * mine * left + ((ink shr (16 - 8 * i)) and 255).toInt() * edge) / cover; val r = if (o.mix == TopMix.SCREEN) q + low[i] - q * low[i] / 255 else q; (r * cover * o.alpha + low[i] * (1 - cover * o.alpha)).roundToInt() } }
                    every++; if (seen.zip(want).all { (q, w) -> abs(q - w) <= 30 }) { good++; val apart = low.indices.any { abs(low[it] - raw[it]) > 50 }; if ((apart || pic(u, v) == null) && cover < 0.05f) outside++; if (apart && mine * left > 0.95f) inside++; if (edge > 0.95f) edged++ } } }
                tell(k.frames.size in 14..16 && good * 100 >= every * 95 && inside > (if (small) 14 else 30) && outside > 30 && (o.border < VideoTop.THICK || edged > 10), "máscaras, $how: $what: coincide el ${good * 100 / every.coerceAtLeast(1)} % de $every puntos, $inside de dentro, $outside de fuera" + if (o.border > 0f) " y $edged del marco" else "") } }
    }

    /** Separado de su trozo, cada sonido se oye igual que antes y a la misma hora: recortado, con el sonido que entra tarde y a otra velocidad. Y el de otro vídeo, entero y por su lado. */
    private fun lifted() {
        val was = VideoEdit(listOf(clip(1, a, 0.5, 1.5).copy(volume = 0.5f), clip(2, late, 0.0, 2.0), clip(3, c, 0.0, 1.0))).speed(2, 2f); var e = was
        for (i in 1..3) { val l = e.liftOf(i, false, made.values.toList())!!; val (au, lead) = lab.lift(l); e = e.apart(l.copy(lead = lead), au, made.values.toList()) ?: return tell(false, "sonido separado: no se puede poner el del trozo $i (dura ${au.duration.ms()} ms y empieza a ${lead.ms()})") }
        tell(e.clips.all { it.volume == 0f } && e.sounds.size == 3, "sonido separado: los trozos se quedan callados"); val p = plan(e)
        both("sonido separado", p) { n, k, by -> seen(n, p, k); val x = k.sound ?: return@both tell(false, "$n: no tiene sonido")
            val l = listOf(x.level(500, s / 2), x.level(800, 2 * s), x.level(1300, 3.25.t())); tell(near(l[0], -6.02, 1.0) && near(l[1], 0.0, 1.0) && near(l[2], 0.0, 3.0), "$n: suenan a ${l.map { it.db() }} (tiene que ser [-6.0 dB, 0.0 dB, 0.0 dB])")
            val off = listOf(x.level(800, 1.25.t()), x.level(800, 2.75.t()), x.level(500, 2 * s), x.level(1300, 2 * s)); tell(off.all { it < -40 }, "$n: y nada fuera de su sitio: ${off.map { it.db() }}")
            val at = listOf(x.edge(500, s, false, -6.02)?.minus(s), x.edge(800, 1.5.t(), true)?.minus(1.5.t()), x.edge(800, 2.5.t(), false)?.minus(2.5.t()), x.edge(1300, 3 * s, true)?.minus(3 * s)).map { it?.ms() }; tell(at.take(3).all { it != null && abs(it) <= by } && at[3].let { it != null && abs(it) <= 50 }, "$n: empiezan y acaban a $at ms de lo suyo") }
        // Movido, suena en otro sitio y el vídeo sigue igual.
        val m = plan(e.placeSound(1, 1.25.t())); both("sonido separado y movido", m) { n, k, by -> seen(n, m, k); val x = k.sound; val at = x?.edge(500, 1.25.t(), true, -6.02)?.minus(1.25.t())?.ms(); tell(at != null && abs(at) <= by && x.level(500, s / 2) < -40, "$n: empieza a $at ms de su sitio nuevo") }
        // Con subida, bajada, transición y un vídeo encima: momento a momento, lo mismo que sin separar. El segundo entra medio segundo tarde y acaba medio antes, con las dos rampas a medias.
        val mixed = VideoEdit(listOf(clip(1, a, 0.0, 2.0).copy(fadeIn = s), clip(2, late, 0.0, 2.0).copy(fadeIn = s, fadeOut = s), clip(3, a, 0.0, 2.0))).passed(2, VideoPass(PassKind.DISSOLVE, s)).let { it.copy(tops = listOf(VideoTop(clip(1, c, 0.0, 1.0).copy(fadeOut = s / 2), 2, 0))) }; var o = mixed
        for ((i, top) in listOf(1 to false, 2 to false, 3 to false, 1 to true)) { val l = o.liftOf(i, top, made.values.toList())!!; val (au, lead) = lab.lift(l); o = o.apart(l.copy(lead = lead), au, made.values.toList()) ?: return tell(false, "sonido separado con fundidos: no se puede poner el $i") }
        val before = plan(mixed); val after = plan(o); val (u, v) = lab.export(before).sound to lab.export(after).sound; if (u == null || v == null) return tell(false, "sonido separado con fundidos: no tiene sonido")
        for (hz in tones) { val l = (2..48).map { (it / 10.0).t() }.filter { it < before.duration - s / 10 }.map { t -> Triple(t.ms(), u.level(hz, t, 0.05), v.level(hz, t, 0.05)) }; val wrong = l.filter { (_, x, y) -> maxOf(x, y) > -20 && !near(x, y, 1.5) }; val on = l.count { it.second > -20 }
            tell(wrong.isEmpty() && on >= 5, "sonido separado con fundidos: $hz Hz suena igual que sin separar en $on momentos" + if (wrong.isEmpty()) "" else " (mal: ${wrong.take(4).map { (t, x, y) -> "$t ms, ${x.db()} y ${y.db()}" }})") }
        for ((n, x) in listOf("sin separar" to u, "separado" to v)) { val l = x.level(500, 3 * s, 0.05); tell(l < -20, "sonido separado con fundidos, $n: al empezar callado no se oye un golpe (500 Hz a ${l.db()})") }
        for (f in listOf(left, mono)) { clip(9, f, 0.0, 2.0); val (au, lead) = lab.lift(VideoLift(f.file, 0, 2 * s)); tell(lead == 0L && abs(au.duration - 2 * s) <= s / 20, "sonido de otro vídeo: ${f.file} dura ${au.duration.ms()} ms"); val q = plan(VideoEdit(listOf(clip(1, mute, 0.0, 2.0))).sound(au, 1f)); val hz = f.hz!!; val raw = lab.source(f).sound
            both("sonido de otro vídeo", q) { n, k, _ -> val x = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val l = (0..1).map { x.level(hz, s, side = it) }; val w = (0..1).map { raw?.level(hz, s, side = it) ?: 99.0 }; tell(l.zip(w).all { (y, z) -> near(y, z, 1.0) || y < -40 && z < -40 }, "$n: ${f.file} suena por cada lado a ${l.map { it.db() }}, como en su vídeo (${w.map { it.db() }})") } }
    }

    /** Puntos de volumen: en un trozo, en uno al doble de velocidad con un fundido a la vez, y en un audio añadido. Suena a lo que dice cada punto, y a medias entre dos. */
    private fun levelled() {
        fun l(vararg p: Pair<Double, Float>) = p.map { (t, v) -> VideoLevel(t.t(), v) }
        val song2 = lab.wav("niveles.wav", song, 4)
        val e = VideoEdit(listOf(clip(1, a, 0.0, 2.0).copy(levels = l(0.5 to 1f, 1.0 to 0.25f, 1.5 to 1f)), clip(2, b, 0.0, 2.0).copy(speed = 2f, fadeIn = s, levels = l(0.0 to 1f, 2.0 to 0.5f)))).sound(song2, 0.5f).hear(1) { it.copy(levels = l(1.0 to 1f, 2.0 to 0.1f)) }; val p = plan(e)
        val want = listOf(Triple(500, 0.25, 1.0), Triple(500, 0.75, 0.625), Triple(500, 1.25, 0.625), Triple(500, 1.75, 1.0), Triple(800, 2.25, 0.25 * 0.875), Triple(800, 2.5, 0.5 * 0.75), Triple(800, 2.75, 0.75 * 0.625), Triple(song, 0.5, 0.5), Triple(song, 1.5, 0.275), Triple(song, 2.5, 0.05))
        both("puntos de volumen", p) { n, k, _ -> seen(n, p, k); val x = k.sound ?: return@both tell(false, "$n: no tiene sonido")
            if (!lab.hearsSpeed && n.endsWith("vista previa")) say("SIN PROBAR $n: el sonido del trozo al doble de velocidad; hay que oírlo en un iPhone")
            for ((hz, l) in want.filter { it.first != 800 || lab.hearsSpeed || !n.endsWith("vista previa") }.groupBy { it.first }) { val got = l.map { x.level(hz, it.second.t(), 0.05) }; val w = l.map { 20 * log10(it.third) }; tell(got.zip(w).all { (g, q) -> near(g, q, if (hz == 800) 3.0 else 1.0) }, "$n: $hz Hz suena a ${got.map { it.db() }} (tiene que ser ${w.map { it.db() }})") } }
        // Sin nada más que cambie el volumen, también cuentan. Y en un vídeo de encima.
        val alone = plan(VideoEdit(listOf(clip(1, a, 0.0, 2.0).copy(levels = l(0.5 to 1f, 1.5 to 0f))))); both("puntos de volumen, solos", alone) { n, k, _ -> val x = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val g = listOf(0.25, 1.0, 1.8).map { x.level(500, it.t(), 0.05) }; tell(near(g[0], 0.0, 1.0) && near(g[1], -6.02, 1.0) && g[2] < -40, "$n: 500 Hz suena a ${g.map { it.db() }} (tiene que ser 0 dB, -6 dB y nada)") }
        val over = plan(VideoEdit(listOf(clip(1, a, 0.0, 2.0).copy(volume = 0f)), tops = listOf(VideoTop(clip(1, c, 0.0, 1.0).copy(levels = l(0.0 to 1f, 1.0 to 0f)), 1, s / 2)))); both("puntos de volumen, encima", over) { n, k, _ -> val x = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val g = listOf(0.75, 1.0, 1.25).map { x.level(1300, it.t(), 0.05) }; val w = listOf(0.75, 0.5, 0.25).map { 20 * log10(it) }; tell(g.zip(w).all { (q, z) -> near(q, z, 1.0) }, "$n: 1300 Hz suena a ${g.map { it.db() }} (tiene que ser ${w.map { it.db() }})") }
    }

    /** Ecualizador: en dos trozos seguidos de la misma pista, cada uno con el suyo; en uno al doble de velocidad, en un audio y en un vídeo de encima. Cada tono suena a lo que dice la fórmula, y al que no lleva nada no le llega el del vecino. */
    private fun toned() {
        val song2 = lab.wav("tono.wav", song, 5); val cut = VideoEq(mid = -12f, warm = -6f); val up = VideoEq(low = 6f, warm = 4f)
        val e = VideoEdit(listOf(clip(1, a, 0.0, 1.0).copy(tone = cut), clip(2, a, 1.0, 2.0), clip(3, a, 0.0, 1.0).copy(tone = up))).sound(song2, 0.5f).hear(1) { it.copy(tone = VideoEq(high = 9f, clear = 9f, warm = 6f)) }; val p = plan(e)
        fun of(t: VideoEq?, hz: Int) = if (t == null) 0.0 else ToneFilter.gain(t, hz.toDouble())
        both("ecualizador", p) { n, k, _ -> seen(n, p, k); val x = k.sound ?: return@both tell(false, "$n: no tiene sonido")
            val g = listOf(0.5, 1.5, 2.5).map { x.level(500, it.t(), 0.2) }; val w = listOf(cut, null, up).map { of(it, 500) }; tell(g.zip(w).all { (q, z) -> near(q, z, 1.0) }, "$n: 500 Hz suena a ${g.map { it.db() }} (tiene que ser ${w.map { it.db() }})")
            val m = listOf(0.5, 2.5).map { x.level(song, it.t(), 0.2) }; val y = of(VideoEq(high = 9f, clear = 9f, warm = 6f), song) - 6.02; tell(m.all { near(it, y, 1.0) }, "$n: el audio, $song Hz, suena a ${m.map { it.db() }} (tiene que ser ${y.db()})") }
        val quick = plan(VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, b, 0.0, 2.0).copy(speed = 2f, tone = cut)))); fast("ecualizador, al doble de velocidad", quick) { n, k -> val v = k.sound?.level(800, 1.5.t(), 0.2) ?: -120.0; tell(near(v, of(cut, 800), 3.0), "$n: 800 Hz suena a ${v.db()} (tiene que ser ${of(cut, 800).db()})") }
        // Dividido y con el mismo tono, en el corte suena como en medio.
        val whole = VideoEdit(listOf(clip(1, a, 0.0, 1.0).copy(tone = cut), clip(2, a, 1.0, 2.0).copy(tone = cut))).sound(song2, 0.5f).hear(1) { it.copy(tone = cut) }.splitSound(1, s)!!; val split = plan(whole)
        both("ecualizador, dividido", split) { n, k, _ -> val x = k.sound ?: return@both tell(false, "$n: no tiene sonido"); for ((hz, w) in listOf(500 to of(cut, 500), song to of(cut, song) - 6.02)) { val g = listOf(0.5.t(), s, 1.5.t()).map { x.level(hz, it, 0.03) }; tell(g.all { near(it, w, 1.0) }, "$n: $hz Hz, antes, en el corte y después, suena a ${g.map { it.db() }} (tiene que ser ${w.db()})") } }
        // Un canal, y otra cantidad de muestras por segundo: lo que cambia al ponerlo, también sin volver a preparar la vista.
        val bare = VideoEdit(listOf(clip(1, mono, 0.0, 1.0), clip(2, other, 0.0, 1.0))); val on = plan(bare.copy(clips = bare.clips.map { it.copy(tone = cut) })); val off = plan(bare)
        for ((n, k) in listOf("ecualizador, sonidos distintos, vista previa" to lab.preview(listOf(off, on)), "ecualizador, sonidos distintos, exportado" to listOf(lab.export(off), lab.export(on)))) { val (x, y) = k.map { it.sound }; if (x == null || y == null) { tell(false, "$n: no tiene sonido"); continue }
            for ((f, t) in listOf(mono to 0.5, other to 1.5)) { val d = y.level(f.hz!!, t.t(), 0.2) - x.level(f.hz, t.t(), 0.2); tell(near(d, of(cut, f.hz), 1.0), "$n: ${f.file} cambia ${d.db()} (tiene que ser ${of(cut, f.hz).db()})") } }
        // Aquí iOS se quedó una vez esperando para siempre al exportar (52902505402): se repite, porque no pasaba siempre.
        val again = List(5) { lab.export(on).sound?.let { x -> listOf(mono to 0.5, other to 1.5).map { (f, t) -> x.level(f.hz!!, t.t(), 0.2) } } }; tell(again.all { l -> l != null && l.zip(again[0]!!).all { (q, z) -> z > -60 && near(q, z, 0.5) } }, "ecualizador, sonidos distintos: cinco veces más, siempre acaba y suenan los dos (${again.map { l -> l?.map { it.db() } }})")
        val over = plan(VideoEdit(listOf(clip(1, a, 0.0, 2.0).copy(volume = 0f)), tops = listOf(VideoTop(clip(1, c, 0.0, 1.0).copy(tone = cut), 1, s / 2)))); both("ecualizador, encima", over) { n, k, _ -> val x = k.sound ?: return@both tell(false, "$n: no tiene sonido"); val q = x.level(1300, s, 0.2); tell(near(q, of(cut, 1300), 1.0), "$n: 1300 Hz suena a ${q.db()} (tiene que ser ${of(cut, 1300).db()})") }
    }

    /** Para reencuadrar se mira el fotograma justo: uno de al lado puede ser ya de otro plano. También el último, y a media duración de uno. */
    private fun stills() { for ((f, l) in listOf(a to listOf(0, 1, 7, 29, 30, 44, 58, 59), mute to listOf(0, 31, 59))) { made.getOrPut(f.file) { lab.film(f) }; val seen = l.map { lab.still(f, it * s / 30) }; tell(seen == l, "fotograma exacto, ${f.file}: se piden $l y salen $seen") }; val mid = lab.still(a, 20 * s / 30 + s / 60); tell(mid == 20, "fotograma exacto, a medias del 20: sale $mid") }
    /** Reencuadrado a otro formato: cada punto, el de su vídeo según lo que se puso en el centro, contado aquí aparte; y negro donde no llega. */
    private fun reframed() {
        val e = VideoEdit(listOf(clip(1, a, 0.0, 0.5), clip(2, b, 0.5, 1.0), clip(3, c, 0.0, 0.5).copy(flip = true), clip(4, a, 1.0, 1.5)))
        val how = listOf(ReframeShot(a.file, true, 1f, 0.3f, 0.35f), ReframeShot(b.file, true, 1.5f, 0.62f, 0.6f), ReframeShot(c.file, true, 1f, 0.35f, 0.65f), ReframeShot(a.file, false))
        for (shape in listOf("9:16", "1:1", "16:9")) { val p = plan(how.foldIndexed(VideoReframe(shape)) { i, r, q -> r.with(e.clips[i], q) }.onto(e, made.values.toList())); val w = p.width; val h = p.height
            tell(abs(w / h.toDouble() - shape.split(':').let { it[0].toDouble() / it[1].toDouble() }) < 0.02, "reencuadrar a $shape: mide $w por $h")
            /** Lo que toca ver en un punto del trozo [i], fotograma [n]. */
            fun want(i: Int, n: Int, x: Double, y: Double): List<Int> { val q = how[i]; val zx = w / CaseFrame.W.toDouble(); val zy = h / CaseFrame.H.toDouble(); val z = (if (q.fill) maxOf(zx, zy) else minOf(zx, zy)) * q.zoom
                fun on(room: Int, side: Int, at: Double, u: Float): Double { val size = side * z; val low = if (size > room) (room / 2.0 - u * size).coerceIn(room - size, 0.0) else (room - size) / 2; return (at * room - low) / size }
                val u = on(w, CaseFrame.W, x, q.u); val v = on(h, CaseFrame.H, y, q.v); return if (u < 0 || u >= 1 || v < 0 || v >= 1) listOf(0, 0, 0) else CaseFrame.color(all.getValue(q.file).corners, n, if (i == 2) 1 - u else u, v) }
            both("reencuadrar a $shape", p) { name, k, _ -> val every = IntArray(how.size); val good = IntArray(how.size)
                for (f in k.frames) { val i = p.parts.indexOfLast { it.start <= f.at + 1 }; val n = ((p.parts[i].from + f.at - p.parts[i].start + p.frame / 2) / p.frame).toInt()
                    f.dots.forEachIndexed { d, c0 -> val (x, y) = CaseFrame.spot(d); val own = want(i, n, x, y)
                        // Pegado a un borde del dibujo no se mira: la compresión mezcla.
                        if (listOf(-0.03 to 0.0, 0.03 to 0.0, 0.0 to -0.03, 0.0 to 0.03).any { (dx, dy) -> want(i, n, x + dx, y + dy) != own }) return@forEachIndexed
                        every[i]++; if (own.zip(listOf(16, 8, 0)).all { (o, s0) -> abs(o - ((c0 shr s0) and 255)) <= 30 }) good[i]++ } }
                tell(k.frames.size in 59..61, "$name: ${k.frames.size} fotogramas de 60"); how.indices.forEach { i -> tell(every[i] > 150 && good[i] * 100 >= every[i] * 95, "$name: trozo ${i + 1}: coincide el ${good[i] * 100 / every[i].coerceAtLeast(1)} % de ${every[i]} puntos") } } }
    }

    /** Un vídeo por otro: con sonido de otra clase, sin sonido y más corto. Los demás siguen en su sitio. */
    private fun swapped() {
        fun get(f: CaseFilm) = made.getOrPut(f.file) { lab.film(f) }
        val e = VideoEdit(listOf(clip(1, a, 0.0, 1.0), clip(2, c, 0.0, 2.0), clip(3, a, 1.0, 2.0)))
        for ((what, f) in listOf("de otra clase" to left, "sin sonido" to mute, "más corto" to brief)) { val p = plan(e.swapped(2, get(f))!!); val n0 = "cambiar vídeo, $what"; val long = if (f == brief) 3 else 4
            tell(p.parts[1].file == f.file && p.duration == long * s, "$n0: dura ${p.duration.ms()} ms de ${long * 1000}")
            both(n0, p) { n, k, by -> seen(n, p, k); if (f != left) heard(n, p, k, by) else { val x = k.sound; val l = listOf(x?.level(800, 2 * s), x?.level(800, 2 * s, side = 1), x?.level(1300, 2 * s), x?.level(500, s / 2), x?.level(500, 3 * s + s / 2)).map { it ?: -120.0 }
                tell(near(l[0], 0.0, 1.0) && l[1] < -40 && l[2] < -40 && near(l[3], 0.0, 1.0) && near(l[4], 0.0, 1.0), "$n: suena el nuevo y no el de antes: ${l.map { it.db() }}") } } }
    }

    /**
     * Las plantillas enteras, con vídeos inventados de un segundo, así que los planos y lo de encima se encogen: con los suyos, cada una tarda más de dos minutos en el
     * simulador (53202895159). Salen con su duración, y los textos y formas, encima y a su hora, como en la vista previa. Se mira uno de cada tres fotogramas, y todos en las más cortas, que enseñan muy poca letra.
     */
    private fun templated() {
        val l = shots.map { f -> made.getOrPut(f.file) { lab.film(f) } }; fun close(c: Int, v: Int) = listOf(16, 8, 0).all { abs(((c shr it) and 255) - ((v shr it) and 255)) <= 45 }
        // Si ningún punto cae en sus letras, se bajan hasta donde caigan más: sin eso no se comprobaría nada. Las letras del iPhone son otras, así que la altura se busca cada vez.
        val grey = List(CaseFrame.COLS * CaseFrame.ROWS) { 0x6E6E6E }; fun moved(t: VideoTemplate, by: Int) = t.page().let { q -> q.copy(items = q.items.map { it.copy(y = it.y + by) }) }
        fun each(p: VideoPlan) = if (p.duration <= 40 * p.frame) 1 else 3
        fun covers(p: VideoPlan, page: DesignPage): Int { val ink = CaseInk(page, p); val e = each(p); return (0 until p.duration / (e * p.frame)).sumOf { i -> ink.dots((i * e + e / 2) * p.frame, grey).count { !close(it, 0x6E6E6E) } } }
        for (t in VideoTemplate.all) { val t0 = Store.now(); fun told(y: Int) = moved(t, y).let { q -> covers(VideoPlan.of(t.edit(l, q), l)!!, q) }
            val by = if (told(0) * each(VideoPlan.of(t.edit(l, t.page()), l)!!) >= 45) 0 else (0..400 step 20).map { it to told(it) }.also { say("DATO plantilla ${t.name}: puntos tapados según se baja lo de encima: ${it.joinToString { (y, c) -> "$y: $c" }}") }.maxBy { it.second }.first
            if (by > 0) say("DATO plantilla ${t.name}: lo de encima, $by puntos más abajo para poder mirarlo")
            val page = moved(t, by); val p = VideoPlan.of(t.edit(l, page), l)!!; val k = lab.exportOver(p, page); val bare = lab.export(p.copy(over = emptyList())); val n = "plantilla ${t.name}"; val want = (p.duration.toDouble() / p.frame).roundToInt()
            tell(k.frames.size in want - 1..want + 1 && k.frames.size == bare.frames.size && abs(k.duration - p.duration) <= p.frame && p.height > p.width, "$n: ${k.frames.size} fotogramas de $want, a ${p.width} por ${p.height}")
            val t1 = Store.now(); val ink = CaseInk(page, p); var every = 0; var good = 0; var told = 0; var hit = 0
            for ((f, b) in k.frames.zip(bare.frames).filterIndexed { i, _ -> i % each(p) == each(p) / 2 }) { val live = ink.dots((f.at + p.frame / 2) / p.frame * p.frame, b.dots); f.dots.forEachIndexed { d, c0 -> val ok = close(c0, live[d]); every++; if (ok) good++; if (!close(live[d], b.dots[d])) { told++; if (ok) hit++ } } }
            tell(good * 100 >= every * 90 && told * each(p) >= 30 && hit * 100 >= told * 70, "$n: coincide el ${good * 100 / every.coerceAtLeast(1)} % de $every puntos y el ${hit * 100 / told.coerceAtLeast(1)} % de los $told que tapa lo de encima"); tell((k.sound?.peak ?: 0.0) > 0.05, "$n: suena"); say("DATO $n: ${t1 - t0} ms en sacar los dos archivos y ${Store.now() - t1} ms en mirarlos") }
    }
    /** Devuelve cuántos fallos hay. [only]: qué pasos, además del control. */
    fun run(only: (String) -> Boolean = { true }): Int {
        val steps = listOf("control" to ::control, "fotograma exacto" to ::stills, "orden" to ::order, "mudo" to ::gaps, "volumen" to ::volume, "velocidad" to ::speed, "sonidos distintos" to ::formats, "subida y bajada" to ::ramps, "música" to ::music, "varios sonidos" to ::several, "repetido" to ::repeated, "bajar al hablar" to ::ducked, "color" to ::color, "encima" to ::layered, "foto encima" to ::pictured, "subtítulos" to ::captioned, "vídeo encima" to ::above, "mezcla y marco" to ::mixing, "quitar un color" to ::keyed, "máscaras" to ::masked, "sonido separado" to ::lifted, "puntos de volumen" to ::levelled, "ecualizador" to ::toned, "reencuadrar" to ::reframed, "cambiar vídeo" to ::swapped, "plantillas" to ::templated, "transiciones" to ::crossing, "efectos" to ::effects, "efecto y transición" to ::dressed, "animaciones" to ::animated)
        for ((name, f) in steps.filter { it.first == "control" || only(it.first) }) { val start = Store.now(); try { f() } catch (e: Throwable) { tell(false, "$name se ha parado: ${e::class.simpleName} ${e.message}") }; say("DATO $name: ${Store.now() - start} ms"); if (name == "control" && bad > 0) { say("FALLO el control no vale: lo demás no se prueba"); return bad } }
        return bad
    }
}
