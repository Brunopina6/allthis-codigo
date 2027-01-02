package com.allthis.ios.data

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

// Plantillas de vídeo: los planos, lo que dura cada uno, cómo se pasa de uno a otro y los textos que lleva. Todo es propio y queda editable: al usar una
// se hace un montaje normal, con trozos, transiciones, efectos y capas. Ni música ni vídeos: los pone quien la usa.

enum class ReelSort(val label: String) { REEL("Reels"), STORY("Historias") }

/** Un hueco para un vídeo: [long] segundos, y cómo entra detrás del anterior, durante [blend]. */
class ReelShot(val long: Double, private val pass: PassKind? = null, private val way: PassWay = PassWay.LEFT, private val blend: Double = 0.4, val fx: VideoFx? = null) {
    val want: Long get() = (long * VideoTime.SECOND).roundToLong()
    val enters: VideoPass? get() = pass?.let { VideoPass(it, (blend * VideoTime.SECOND).roundToLong(), way).clamped() }
}

/** Cuándo se ven las capas [items]: en el plano [shot], [from] segundos después de haber entrado del todo y durante [long]; null, hasta que empiece a irse. */
class ReelCue internal constructor(internal val items: IntRange, val shot: Int, internal val from: Double, internal val long: Double?, internal val motion: VideoMotion?)

/** Donde se escribe una plantilla: cada [on] es una cosa que aparece, con las medidas de [Sheet]. */
internal class Reel(val t: DesignTones) {
    private val sheet = Sheet(W, H, t); val cues = mutableListOf<ReelCue>()
    fun on(shot: Int, enter: MotionKind? = MotionKind.FADE, from: Double = 0.0, long: Double? = null, leave: MotionKind? = MotionKind.FADE, loop: LoopKind? = null, draw: Sheet.() -> Unit) {
        val n = sheet.page().items.size; sheet.draw(); val all = sheet.page().items.size
        cues += ReelCue(n until all, shot, from, long, VideoMotion().entering(enter).leaving(leave).copy(loop = loop).clamped())
    }
    /** Lo de un mismo [on] va en un conjunto: se mueve y se coge a la vez. */
    fun page(): DesignPage = sheet.page().let { p -> p.copy(background = null, items = p.items.mapIndexed { i, x -> cues.indexOfFirst { i in it.items }.let { c -> if (cues[c].items.count() > 1) x.copy(group = c + 1) else x } }) }
    companion object { const val W = 1080; const val H = 1920 }
}

/** Una placa con letras que se leen encima de cualquier vídeo. */
private fun Sheet.plate(s: String, x: Float, y: Float, w: Float, h: Float, size: Float, c: Long, font: DesignFont = DesignFont.AVENIR, bold: Boolean = true, shape: DesignShape = DesignShape.ROUND) {
    shape(shape, x, y, w, h, c); text(s, x + 36, y + h * 0.1f, w - 72, h * 0.8f, size, t.on(c), font, bold)
}
/** Letras blancas sueltas, con sombra dura u otro borde oscuro. */
private fun Sheet.loud(s: String, x: Float, y: Float, w: Float, h: Float, size: Float, font: DesignFont = DesignFont.FUTURA, align: DesignAlign = DesignAlign.CENTER, look: DesignLook = DesignLook.OUTLINE, bold: Boolean = true) {
    text(s, x, y, w, h, size, 0xFFFFFFFF, font, bold, align = align, line = 1f); fx(look)
}

class VideoTemplate internal constructor(val id: String, val name: String, val sort: ReelSort, private val words: String, val palette: String, val shots: List<ReelShot>, private val draw: Reel.() -> Unit) {
    val tones: DesignTones get() = Designs.palettes.first { it.first == palette }.second.let(::DesignTones)
    /** Los textos y formas de todos los planos, en una página sin fondo. */
    fun page(t: DesignTones = tones): DesignPage = Reel(t).apply(draw).page()
    val cues: List<ReelCue> by lazy { Reel(tones).apply(draw).cues }
    internal val search by lazy { DesignTemplates.plain("$name ${sort.label} $words") }

    /**
     * El montaje con [sources], en ese orden, y las capas de [page]. Con menos vídeos que huecos se repiten, cada vez por otro momento. De cada uno se coge la parte
     * de en medio; si dura menos que su hueco, entero, y lo que lleva encima se encoge con él.
     */
    fun edit(sources: List<VideoSource>, page: DesignPage = page()): VideoEdit {
        if (sources.isEmpty()) return VideoEdit()
        val clips = shots.mapIndexed { i, x -> val s = sources[i % sources.size]; val times = (shots.size - 1 - i % sources.size) / sources.size + 1
            val long = min(max(VideoClip.LEAST, (x.want + s.frame / 2) / s.frame * s.frame), s.duration); val from = ((s.duration - long) * ((i / sources.size + 1.0) / (times + 1))).toLong() / s.frame * s.frame
            VideoClip(i + 1, s.file, from, from + long, fill = true, pass = x.enters.takeIf { i > 0 }, fx = x.fx?.clamped(), fadeOut = if (i == shots.lastIndex) min(VideoTime.SECOND / 2, long / 3) else 0) }
        val e = VideoEdit(clips, SHAPE); val ids = page.items.map { it.id }
        return e.copy(layers = VideoLayers.clean(page, cues.flatMap { c -> e.span(c).let { s -> c.items.mapNotNull { n -> ids.getOrNull(n)?.let { s.copy(item = it) } } } }))
    }
    private fun VideoEdit.span(q: ReelCue): VideoSpan { val c = clips[q.shot]; val k = (c.length / shots[q.shot].want.toDouble()).coerceAtMost(1.0)
        fun part(s: Double) = (s * k * VideoTime.SECOND).roundToLong()
        // Ni antes de que el plano haya entrado del todo ni cuando ya está saliendo.
        val end = c.length - (laps.getOrNull(q.shot + 1) ?: 0); val a = (laps[q.shot] + part(q.from)).coerceIn(0, max(0, end - VideoClip.LEAST))
        return VideoSpan(0, c.id, c.from + a, max(VideoClip.LEAST, min(end - a, q.long?.let(::part) ?: (end - a))), q.motion) }

    /** Como queda con vídeos que duran justo lo que su hueco: para enseñarla antes de elegir ninguno. */
    val samples: List<VideoSource> by lazy { shots.mapIndexed { i, x -> VideoSource("video-muestra-$i.mov", Reel.W, Reel.H, x.want) } }
    val duration: Long by lazy { edit(samples).duration }

    companion object {
        const val SHAPE = "9:16"
        fun find(query: String, sort: ReelSort? = null): List<VideoTemplate> { val q = DesignTemplates.terms(query); return all.filter { t -> (sort == null || t.sort == sort) && q.all { it in t.search } } }
        fun get(id: String) = all.firstOrNull { it.id == id }

        /** Un paisaje inventado en el sitio del vídeo [n]: se ve dónde va cada uno sin hacer pasar un dibujo por un vídeo. */
        internal fun scene(n: Int, t: DesignTones): DesignPage = Sheet(Reel.W, Reel.H, t).apply {
            val skies = listOf(t.strong to t.mid, t.mid to t.soft, t.ink to t.strong, t.soft to t.mid); val (a, b) = skies[n % skies.size]; back(a, b)
            val x = listOf(640f, 130f, 420f, 700f, 250f)[n % 5]; circle(x, 380f + n % 3 * 110f, 220f, t.paper, alpha = 0.55f)
            shape(DesignShape.ELLIPSE, -350f + n % 4 * 90f, 1180f, 1100f, 900f, t.strong, alpha = 0.75f); shape(DesignShape.ELLIPSE, 280f - n % 3 * 120f, 1330f, 1200f, 900f, t.ink, alpha = 0.7f)
        }.page()

        private fun shot(long: Double, pass: PassKind? = null, way: PassWay = PassWay.LEFT, blend: Double = 0.4, fx: FxKind? = null, much: Float = VideoFx.AMOUNT, grain: Float = 0f, vignette: Float = 0f) = ReelShot(long, pass, way, blend, VideoFx(fx, much, grain = grain, vignette = vignette).clamped())
        private val L = DesignAlign.LEFT; private val OVAL = DesignShape.ELLIPSE; private val RECT = DesignShape.RECT

        val all: List<VideoTemplate> = listOf(
            VideoTemplate("viaje", "Diario de viaje", ReelSort.REEL, "viajar vacaciones ciudad playa escapada recuerdo vlog", "Mar", listOf(shot(3.0), shot(2.8, PassKind.PUSH), shot(2.8, PassKind.PUSH), shot(2.8, PassKind.PUSH, PassWay.UP), shot(3.0, PassKind.ZOOM))) {
                on(0, MotionKind.LETTERS) { loud("Nombre\ndel viaje", 70f, 560f, 860f, 360f, 150f) }
                on(0, MotionKind.RISE, 0.7) { plate("Mes y año", 300f, 960f, 400f, 100f, 46f, t.paper) }
                on(1, MotionKind.LEFT) { plate("Primera parada", 70f, 1230f, 620f, 120f, 54f, t.ink) }
                on(2, MotionKind.LEFT) { plate("Lo que más me gustó", 70f, 1230f, 760f, 120f, 54f, t.ink) }
                on(3, MotionKind.LEFT) { plate("Lo que comimos", 70f, 1230f, 620f, 120f, 54f, t.ink) }
                on(4, MotionKind.GROW) { loud("¿Volverías?", 70f, 640f, 860f, 220f, 140f) }
            },
            VideoTemplate("receta", "Receta paso a paso", ReelSort.REEL, "cocina comida plato ingredientes postre cocinar", "Verano", listOf(shot(3.0), shot(3.2, PassKind.WIPE), shot(3.2, PassKind.WIPE), shot(3.2, PassKind.WIPE), shot(2.6, PassKind.CIRCLE))) {
                on(0, MotionKind.DROP) { plate("Nombre\nde la receta", 90f, 500f, 820f, 360f, 120f, t.paper, DesignFont.MARKER) }
                on(0, MotionKind.RISE, 0.6) { plate("4 personas · 30 minutos", 170f, 890f, 660f, 100f, 42f, t.ink) }
                listOf("Primer paso, en una línea", "Segundo paso", "Tercer paso").forEachIndexed { i, s ->
                    on(i + 1, MotionKind.POP) { circle(70f, 1080f, 170f, t.strong); text("${i + 1}", 80f, 1095f, 150f, 140f, 110f, t.on(t.strong), DesignFont.FUTURA, true) }
                    on(i + 1, MotionKind.RISE, 0.25) { plate(s, 70f, 1275f, 860f, 130f, 50f, t.paper) }
                }
                on(4, MotionKind.POP, loop = LoopKind.PULSE) { loud("¡Listo!", 70f, 620f, 860f, 260f, 210f, DesignFont.MARKER) }
            },
            VideoTemplate("antes-despues", "Antes y después", ReelSort.REEL, "cambio reforma transformacion comparar resultado limpieza pelo", "Elegante", listOf(shot(3.2), shot(4.2, PassKind.WIPE, PassWay.RIGHT, 0.8))) {
                on(0, MotionKind.DROP) { plate("ANTES", 300f, 260f, 400f, 130f, 68f, t.ink, DesignFont.FUTURA, shape = RECT) }
                on(1, MotionKind.DROP) { plate("DESPUÉS", 260f, 260f, 480f, 130f, 68f, t.paper, DesignFont.FUTURA, shape = RECT) }
                on(1, MotionKind.WORDS, 0.9) { loud("Qué ha cambiado, en una frase", 90f, 1130f, 820f, 240f, 78f) }
            },
            VideoTemplate("novedad", "Novedad en la tienda", ReelSort.REEL, "producto venta negocio lanzamiento anuncio promocion nuevo", "Fiesta", listOf(shot(2.2), shot(2.6, PassKind.SPIN), shot(2.8, PassKind.COVER, PassWay.UP), shot(3.2, PassKind.DOORS))) {
                on(0, MotionKind.POP, loop = LoopKind.PULSE) { shape(DesignShape.STAR, 190f, 480f, 620f, 620f, t.strong); text("NUEVO", 300f, 700f, 400f, 180f, 104f, t.on(t.strong), DesignFont.FUTURA, true) }
                on(1, MotionKind.LINES) { loud("Nombre\ndel producto", 70f, 1020f, 860f, 340f, 138f) }
                on(2, MotionKind.LEFT) { plate("Lo mejor que tiene", 70f, 1090f, 700f, 120f, 54f, t.paper) }
                on(2, MotionKind.LEFT, 0.4) { plate("Otro detalle", 70f, 1235f, 540f, 120f, 54f, t.paper) }
                on(3, MotionKind.GROW) { plate("Precio", 250f, 600f, 500f, 220f, 130f, t.soft, DesignFont.FUTURA) }
                on(3, MotionKind.RISE, 0.5) { plate("Dónde encontrarlo", 130f, 860f, 740f, 120f, 54f, t.ink) }
            },
            VideoTemplate("cumple-video", "Feliz cumpleaños", ReelSort.REEL, "cumple fiesta felicitar felicitacion amigo familia confeti", "Fiesta", listOf(shot(3.2, fx = FxKind.CONFETTI), shot(2.6, PassKind.CIRCLE), shot(2.6, PassKind.CIRCLE), shot(3.4, PassKind.CIRCLE, fx = FxKind.CONFETTI))) {
                on(0, MotionKind.TUMBLE) { loud("¡Feliz\ncumpleaños!", 60f, 520f, 880f, 400f, 156f, DesignFont.MARKER) }
                on(1, MotionKind.POP, loop = LoopKind.SWING) { plate("Nombre", 200f, 1120f, 600f, 190f, 116f, t.strong, DesignFont.MARKER) }
                on(2, MotionKind.RISE) { plate("Un recuerdo juntos", 130f, 1220f, 740f, 120f, 54f, t.paper) }
                on(3, MotionKind.LINES) { loud("Que cumplas\nmuchos más", 70f, 560f, 860f, 320f, 126f, DesignFont.MARKER) }
                on(3, MotionKind.FADE, 0.9) { plate("De parte de…", 290f, 920f, 420f, 100f, 46f, t.ink) }
            },
            VideoTemplate("tres-consejos", "Tres consejos", ReelSort.REEL, "trucos tutorial explicar aprender lista ideas educativo", "Noche", listOf(shot(2.8), shot(4.0, PassKind.COVER), shot(4.0, PassKind.COVER), shot(4.0, PassKind.COVER), shot(3.0, PassKind.BLACK, blend = 0.5))) {
                on(0, MotionKind.TYPE) { loud("3 consejos\npara…", 70f, 560f, 860f, 360f, 150f, align = L) }
                listOf("Primer consejo" to "Explícalo en una o dos líneas cortas", "Segundo consejo" to "Con un ejemplo se entiende mejor", "Tercer consejo" to "Deja el más útil para el final").forEachIndexed { i, (a, b) ->
                    on(i + 1, MotionKind.DROP) { shape(OVAL, 70f, 270f, 150f, 150f, t.strong); text("${i + 1}", 80f, 285f, 130f, 120f, 92f, t.on(t.strong), DesignFont.FUTURA, true); plate(a, 245f, 285f, 640f, 120f, 58f, t.ink) }
                    on(i + 1, MotionKind.RISE, 0.5) { plate(b, 70f, 1130f, 860f, 230f, 58f, t.paper, bold = false) }
                }
                on(4, MotionKind.WORDS) { loud("Guárdalo para cuando lo necesites", 90f, 640f, 820f, 340f, 92f) }
            },
            VideoTemplate("un-dia", "Un día conmigo", ReelSort.REEL, "vlog rutina diario trabajo horas jornada", "Tierra", listOf(shot(2.6, grain = 0.2f), shot(2.6, grain = 0.2f), shot(2.6, grain = 0.2f), shot(2.6, grain = 0.2f), shot(2.8, PassKind.BLACK, blend = 0.5, grain = 0.2f))) {
                on(0, MotionKind.WORDS) { loud("Un día\nconmigo", 70f, 580f, 860f, 340f, 160f, DesignFont.DIDOT) }
                listOf("08:00" to "Empieza el día", "13:30" to "A media jornada", "19:00" to "Por fin en casa").forEachIndexed { i, (h, s) ->
                    on(i + 1, MotionKind.TYPE, long = null) { loud(h, 70f, 1080f, 600f, 150f, 130f, align = L) }
                    on(i + 1, MotionKind.FADE, 0.4) { plate(s, 70f, 1255f, 600f, 110f, 48f, t.paper, bold = false) }
                }
                on(4, MotionKind.FADE) { loud("Hasta mañana", 70f, 660f, 860f, 200f, 120f, DesignFont.DIDOT) }
            },
            VideoTemplate("entreno", "Entrenamiento", ReelSort.REEL, "deporte gimnasio ejercicio correr fuerza rutina gym", "Verano", listOf(shot(1.8), shot(2.4, PassKind.WHIP, blend = 0.3), shot(2.4, PassKind.WHIP, blend = 0.3), shot(2.4, PassKind.WHIP, blend = 0.3), shot(2.4, PassKind.WHIP, blend = 0.3), shot(2.6, PassKind.WHIP, PassWay.UP, 0.3))) {
                on(0, MotionKind.GROW) { loud("DÍA 1", 60f, 600f, 880f, 300f, 240f, look = DesignLook.HARD) }
                listOf("Sentadillas" to "3 × 12", "Flexiones" to "3 × 10", "Plancha" to "3 × 40 s", "Zancadas" to "3 × 12").forEachIndexed { i, (a, b) ->
                    on(i + 1, MotionKind.LEFT) { plate(a, 70f, 1060f, 640f, 140f, 72f, t.ink, DesignFont.FUTURA, shape = RECT); plate(b, 70f, 1200f, 420f, 120f, 62f, t.soft, DesignFont.FUTURA, shape = RECT) }
                }
                on(5, MotionKind.POP) { loud("¡Hecho!", 60f, 600f, 880f, 260f, 200f, look = DesignLook.HARD) }
            },
            VideoTemplate("se-vende-video", "Se vende", ReelSort.REEL, "venta piso casa coche moto alquiler anuncio segunda mano", "Bosque", listOf(shot(2.4), shot(2.8, PassKind.BLINDS), shot(2.8, PassKind.BLINDS), shot(3.6, PassKind.BLINDS))) {
                on(0, MotionKind.GROW) { plate("SE VENDE", 100f, 620f, 800f, 230f, 150f, t.strong, DesignFont.FUTURA, shape = RECT) }
                on(1, MotionKind.RISE) { plate("Qué es y de qué año", 70f, 1220f, 800f, 130f, 56f, t.paper) }
                on(2, MotionKind.RISE) { plate("Estado y lo que incluye", 70f, 1220f, 800f, 130f, 56f, t.paper) }
                on(3, MotionKind.POP) { plate("Precio", 250f, 560f, 500f, 210f, 126f, t.soft, DesignFont.FUTURA) }
                on(3, MotionKind.RISE, 0.5) { plate("Cómo contactar", 150f, 810f, 700f, 120f, 56f, t.ink) }
            },
            VideoTemplate("recuerdos", "Recuerdos", ReelSort.REEL, "amor pareja familia boda aniversario nostalgia lento romantico", "Dulce", listOf(shot(4.0, fx = FxKind.DREAM, much = 0.5f), shot(3.4, PassKind.DISSOLVE, blend = 0.9), shot(3.4, PassKind.DISSOLVE, blend = 0.9), shot(4.0, PassKind.DISSOLVE, blend = 0.9, fx = FxKind.DREAM, much = 0.5f))) {
                on(0, MotionKind.FADE, 0.3) { loud("Nuestros\nrecuerdos", 60f, 580f, 880f, 380f, 170f, DesignFont.SCRIPT, look = DesignLook.OUTLINE, bold = false) }
                on(1, MotionKind.FADE) { plate("Dónde y cuándo", 200f, 1230f, 600f, 110f, 48f, t.paper, DesignFont.DIDOT, false) }
                on(2, MotionKind.FADE) { plate("Con quién", 250f, 1230f, 500f, 110f, 48f, t.paper, DesignFont.DIDOT, false) }
                on(3, MotionKind.FADE, 0.3) { loud("Por muchos más", 60f, 640f, 880f, 240f, 150f, DesignFont.SCRIPT, bold = false) }
            },
            VideoTemplate("top-tres", "Mis tres favoritos", ReelSort.REEL, "top lista ranking clasificacion mejores cuenta atras libros series", "Noche", listOf(shot(2.4), shot(2.8, PassKind.DOORS, PassWay.UP), shot(2.8, PassKind.DOORS, PassWay.UP), shot(3.4, PassKind.DOORS, PassWay.UP, fx = FxKind.SPARKLE, much = 0.6f))) {
                on(0, MotionKind.LETTERS) { loud("Mis tres\nfavoritos", 70f, 580f, 860f, 340f, 156f) }
                listOf("3" to "El tercero", "2" to "El segundo", "1" to "Y el primero es…").forEachIndexed { i, (n, s) ->
                    on(i + 1, MotionKind.POP) { loud(n, 300f, 260f, 400f, 360f, 360f, look = DesignLook.HARD) }
                    on(i + 1, MotionKind.RISE, 0.4) { plate(s, 130f, 1180f, 740f, 150f, 66f, if (n == "1") t.mid else t.ink) }
                }
            },
            VideoTemplate("cita", "Fecha y lugar", ReelSort.STORY, "evento invitacion fiesta concierto quedada inauguracion plan", "Noche", listOf(shot(8.0, vignette = 0.5f))) {
                on(0, MotionKind.LINES, 0.2) { loud("Nombre\ndel evento", 60f, 470f, 880f, 360f, 156f) }
                on(0, MotionKind.LEFT, 1.6) { plate("Día y hora", 200f, 900f, 600f, 130f, 70f, t.mid) }
                on(0, MotionKind.RIGHT, 2.6) { plate("Lugar", 200f, 1060f, 600f, 130f, 70f, t.paper) }
                on(0, MotionKind.FADE, 3.8) { plate("¿Te vienes?", 290f, 1240f, 420f, 110f, 50f, t.ink) }
            },
            VideoTemplate("frase", "Una frase", ReelSort.STORY, "cita pensamiento motivacion poema reflexion texto", "Elegante", listOf(shot(7.0, grain = 0.25f, vignette = 0.6f))) {
                on(0, MotionKind.WORDS, 0.3) { loud("Escribe aquí una frase que quieras recordar", 90f, 560f, 820f, 480f, 104f, DesignFont.DIDOT, bold = false) }
                on(0, MotionKind.FADE, 2.4) { plate("Quién lo dijo", 300f, 1090f, 400f, 96f, 42f, t.paper, DesignFont.DIDOT, false) }
            },
            VideoTemplate("esto-o-eso", "¿Esto o eso?", ReelSort.STORY, "pregunta elegir votar encuesta opinion opciones seguidores", "Fiesta", listOf(shot(3.6), shot(3.6, PassKind.PUSH, blend = 0.5), shot(3.0, PassKind.ZOOM))) {
                on(0, MotionKind.DROP) { plate("¿Esto…", 250f, 270f, 500f, 160f, 88f, t.strong, DesignFont.MARKER) }
                on(0, MotionKind.RISE, 0.6) { plate("Opción A", 200f, 1210f, 600f, 140f, 70f, t.paper) }
                on(1, MotionKind.DROP) { plate("…o eso?", 250f, 270f, 500f, 160f, 88f, t.mid, DesignFont.MARKER) }
                on(1, MotionKind.RISE, 0.6) { plate("Opción B", 200f, 1210f, 600f, 140f, 70f, t.paper) }
                on(2, MotionKind.POP, loop = LoopKind.FLOAT) { loud("Cuéntamelo", 60f, 660f, 880f, 220f, 150f, DesignFont.MARKER) }
            },
        )
    }
}

/** El trozo [c] ha pasado a ser [d], de otro archivo: lo que va con él, en el mismo momento; si ahora dura menos, se encoge lo que cae en él. Lo que sigue sobre los de detrás dura allí lo mismo. */
internal class ClipSwap(private val c: VideoClip, private val d: VideoClip) {
    private val n = d.to - d.from; val k = n / (c.to - c.from).toDouble(); private val shorter = (d.length / c.length.toDouble()).coerceAtMost(1.0)
    fun at(t: Long) = d.from + ((t - c.from) * k).roundToLong().coerceIn(0, max(0, n - 1))
    /** Del tiempo contado desde que aparece algo puesto en [at] al de ahora. */
    private fun warp(at: Long, t: Long): Long { if (shorter == 1.0) return t; val mine = min(t.toDouble(), max(0.0, (c.to - at) / c.speed.toDouble())); return (mine * shorter + (t - mine)).roundToLong() }
    fun long(at: Long, l: Long) = if (l == VideoSpan.ENDLESS) l else max(VideoClip.LEAST, warp(at, l))
    fun span(s: VideoSpan) = s.copy(at = at(s.at), length = long(s.at, s.length), motion = s.motion?.let { m -> m.copy(keys = m.keys.map { q -> q.copy(at = warp(s.at, q.at)) }) })
}

/**
 * El trozo [id] pasa a ser de [s]: dura lo mismo, si llega, y conserva cómo entra, su efecto, su color y lo que va enganchado a él. El encuadre vuelve a empezar,
 * y los puntos de volumen se quitan: eran del sonido de antes. Con [was], el vídeo que había, cambiar el primero deja la forma que había o, si no está en la lista, la que más se le parece. Null si ya no está o no cabe nada de [s].
 */
fun VideoEdit.swapped(id: Int, s: VideoSource, was: VideoSource? = null): VideoEdit? {
    val c = clips.getOrNull(index(id)) ?: return null; if (s.duration < VideoClip.LEAST) return null
    val old = c.to - c.from; val n = min(old, s.duration); val from = (s.duration - n) / 2 / s.frame * s.frame; val speed = min(c.speed, (n / VideoClip.LEAST.toDouble()).toFloat())
    val d = c.copy(file = s.file, from = from, to = from + n, speed = speed, levels = emptyList(), slope = null, turns = 0, flip = false, zoom = 1f, cx = 0.5f, cy = 0.5f).clamped()
    val w = ClipSwap(c, d); val k = w.k; fun at(t: Long) = w.at(t)
    fun long(at: Long, l: Long) = w.long(at, l)
    /** Los recortados con su trozo siguen sin verse; del que asoma por delante queda lo que se veía. */
    fun line(x: VideoCaption): VideoCaption { if (x.clip != id) return x; if (x.at >= c.to) return x.copy(at = d.to + ((x.at - c.to) * k).roundToLong()); if (x.at >= c.from) return x.copy(at = at(x.at), length = long(x.at, x.length))
        val seen = x.length - ((c.from - x.at) / c.speed.toDouble()).roundToLong(); if (seen >= SLACK) return x.copy(at = from, length = long(c.from, seen))
        // Con sitio para lo mínimo que dura uno. Si por delante de este vídeo no lo hay, se guarda detrás de su final, donde tampoco se ve: no se pierde lo escrito.
        val before = min(from - ((c.from - x.at) * k).roundToLong(), from - (VideoClip.LEAST * d.speed.toDouble()).roundToLong() - 1)
        return if (before >= 0) x.copy(at = before, length = min(x.length, ((from - before) / d.speed.toDouble()).toLong())) else x.copy(at = max(d.to, s.duration)) }

    val form = if (shape != null || was == null || clips.size < 2 || clips[0].id != id) shape else kept(if (c.turns % 2 == 1) was.height / was.width.toDouble() else was.width / was.height.toDouble(), s.width / s.height.toDouble())
    return copy(clips = clips.map { if (it.id == id) d else it }, shape = form, tops = tops.map { if (it.on == id) it.copy(at = at(it.at)) else it },
        layers = layers?.let { l -> VideoLayers.clean(l.page, l.spans.map { if (it.clip == id) w.span(it) else it }) },
        captions = captions?.let { l -> VideoCaptions.clean(l.lines.map(::line), l.style) })
}
/** La forma de la lista que más se parece a [was], tumbada o de pie como ella; null, la del primero, si [now] ya es igual. */
private fun kept(was: Double, now: Double): String? { if (abs(now / was - 1) < 0.01) return null
    return VideoEdit.SHAPES.map { f -> f to f.split(':').let { it[0].toDouble() / it[1].toDouble() } }.filter { (_, r) -> if (abs(was - 1) < 0.01) r == 1.0 else (r - 1) * (was - 1) > 0 }.minByOrNull { (_, r) -> abs(ln(r / was)) }?.first }

/** Lo que conviene saber después de cambiar [this] por [s]. Null si todo sigue como estaba. */
internal fun VideoClip.swapNote(s: VideoSource): String? = listOfNotNull("El vídeo nuevo es más corto, así que el trozo dura menos.".takeIf { s.duration < to - from },
    "El encuadre vuelve a empezar.".takeIf { copy(fill = false).framed }, "Se han quitado sus puntos de volumen.".takeIf { levels.isNotEmpty() }, "Sigue sin sonido, como estaba.".takeIf { volume == 0f }).joinToString(" ").ifEmpty { null }
