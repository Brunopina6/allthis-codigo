package com.allthis.ios.data

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

// Estudio de diseño, entrega D3: plantillas propias. Están dibujadas aquí con textos, formas y huecos de foto; no hay imágenes ni
// recursos de otros. Cualquiera se puede pedir con cualquiera de las combinaciones de Designs.palettes.

enum class DesignCategory(val label: String) { POSTER("Cartel"), INVITATION("Invitación"), CARD("Tarjeta"), POST("Publicación"), STORY("Historia"), COLLAGE("Collage"), SLIDES("Presentación"), DOCUMENT("Documento"), LOGO("Logo") }

/** Los cinco colores de una combinación, repartidos por lo claros que son. Con eso el texto se lee en todas. */
class DesignTones(colors: List<Long>) {
    private val sorted = colors.sortedBy(::light)
    val ink = sorted.first(); val strong = sorted[1]; val mid = sorted[2]; val soft = sorted[3]; val paper = sorted.last()
    /** Un poco más vivo que [ink], para fondos oscuros con degradado. */
    val deep = 0xFF000000 or listOf(16, 8, 0).sumOf { s -> (((ink shr s) and 255) * 7 + ((strong shr s) and 255) * 3) / 10 shl s }
    /** Color para escribir encima de [back] (y de [other], si es un degradado). */
    fun on(back: Long, other: Long = back): Long = if (minOf(contrast(paper, back), contrast(paper, other)) >= minOf(contrast(ink, back), contrast(ink, other))) paper else ink
    /** El más vivo que se lee bien en grande sobre [back]. */
    fun vivid(back: Long): Long = listOf(strong, mid, soft).firstOrNull { contrast(it, back) >= 3.2 } ?: on(back)

    companion object {
        internal fun light(c: Long): Double {
            fun f(s: Int): Double { val v = ((c shr s) and 255) / 255.0; return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * f(16) + 0.7152 * f(8) + 0.0722 * f(0)
        }
        /** Contraste de WCAG, de 1 a 21. */
        fun contrast(a: Long, b: Long): Double { val x = light(a); val y = light(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    }
}

/** [more]: las demás páginas, si son varias. Las plantillas se escriben en esas medidas y se amplían a su tamaño real. */
class DesignTemplate internal constructor(val id: String, val name: String, val category: DesignCategory, val width: Int, val height: Int, private val words: String, val palette: String, private val more: List<Sheet.() -> Unit> = emptyList(), private val draw: Sheet.() -> Unit) {
    private fun tones(palette: String) = DesignTones(Designs.palettes.first { it.first == palette }.second)
    /** La primera. */
    fun page(palette: String = this.palette): DesignPage = pages(palette).first()
    fun pages(palette: String = this.palette): List<DesignPage> = pages(tones(palette))
    fun pages(t: DesignTones): List<DesignPage> = (listOf(draw) + more).mapIndexed { n, d -> Sheet(width, height, t).apply(d).page().copy(pid = n) }
    val count: Int get() = more.size + 1
    val photos: Int by lazy { pages().sumOf { p -> p.items.count { it.empty } } }
    internal val search by lazy { DesignTemplates.plain("$name ${category.label} $words") }
}

/** Hoja donde se dibuja una plantilla: x, y son la esquina de cada cosa, con un ancho de 1000. */
internal class Sheet(private val width: Int, private val height: Int, val t: DesignTones) {
    private val k = width / 1000f
    val h = height / k
    private var page = DesignPage(width, height, t.paper)

    fun back(a: Long, b: Long? = null, angle: Float = 90f) { page = page.copy(background = a, background2 = b, gradient = angle) }
    private fun put(i: DesignItem) { page = page.plus(Designs.sane(i.copy(x = (i.x + i.w / 2) * k, y = (i.y + i.h / 2) * k, w = i.w * k, h = i.h * k))) }

    fun shape(s: DesignShape, x: Float, y: Float, w: Float, h: Float, c: Long, c2: Long? = null, angle: Float = 90f, turn: Float = 0f, alpha: Float = 1f) =
        put(DesignItem(0, DesignKind.SHAPE, x, y, w, h, rotation = turn, opacity = alpha, color = c, shape = s, color2 = c2, gradient = angle))
    fun rect(x: Float, y: Float, w: Float, h: Float, c: Long, c2: Long? = null, turn: Float = 0f, alpha: Float = 1f) = shape(DesignShape.RECT, x, y, w, h, c, c2, turn = turn, alpha = alpha)
    fun circle(x: Float, y: Float, d: Float, c: Long, c2: Long? = null, alpha: Float = 1f) = shape(DesignShape.ELLIPSE, x, y, d, d, c, c2, alpha = alpha)
    /** Marco: cuatro líneas de grosor [g]. */
    fun frame(m: Float, g: Float, c: Long) { rect(m, m, 1000 - 2 * m, g, c); rect(m, h - m - g, 1000 - 2 * m, g, c); rect(m, m + g, g, h - 2 * m - 2 * g, c); rect(1000 - m - g, m + g, g, h - 2 * m - 2 * g, c) }
    fun photo(x: Float, y: Float, w: Float, h: Float, s: DesignShape = DesignShape.RECT, turn: Float = 0f) = put(DesignItem(0, DesignKind.IMAGE, x, y, w, h, rotation = turn, shape = s))
    /** Texto que se queda dentro de [w]×[h]: si se escribe más, baja la letra. */
    fun text(s: String, x: Float, y: Float, w: Float, h: Float, size: Float, c: Long, font: DesignFont = DesignFont.AVENIR, bold: Boolean = false, italic: Boolean = false, align: DesignAlign = DesignAlign.CENTER, spacing: Float = 0f, line: Float = 0f, turn: Float = 0f, top: Boolean = false) =
        put(DesignItem(0, DesignKind.TEXT, x, y, w, h, rotation = turn, color = c, text = s, fontSize = size * k, bold = bold, italic = italic, align = align, font = font, spacing = spacing, line = line, room = h * k, roomFont = size * k, top = top))
    /** Texto en curva sobre un círculo de centro ([cx], [cy]): [r], el radio a media altura de las letras; [degrees], cuánto puede ocupar. Con [up], por arriba. */
    fun bow(s: String, cx: Float, cy: Float, r: Float, size: Float, c: Long, font: DesignFont = DesignFont.AVENIR, degrees: Float = 180f, up: Boolean = true, bold: Boolean = false, spacing: Float = 0f) {
        // El largo aún no se sabe: al medirlo se ajusta la caja, y la línea de las letras se queda donde está.
        val a = DesignArc.of(if (up) r else -r, s.length * size * 0.6f, size); val far = r + a.band
        put(DesignItem(0, DesignKind.TEXT, cx - a.w / 2, if (up) cy - far else cy + far - a.h, a.w, a.h, color = c, text = s, fontSize = size * k, bold = bold, font = font, spacing = spacing, room = (r * degrees * PI / 180).toFloat() * k, roomFont = size * k, bend = (if (up) r else -r) * k))
    }
    /** Dibujo de «Elementos» con [w] de ancho; [aw] × [ah], sus medidas en el catálogo. [ink]: las líneas de una ilustración. */
    fun art(id: String, x: Float, y: Float, w: Float, aw: Int, ah: Int, c: Long = 0xFF222222, ink: Long? = null, turn: Float = 0f) =
        put(DesignItem(0, DesignKind.SHAPE, x, y, w, w * ah / aw, rotation = turn, color = c, art = id, ink = ink))
    /** Motivo sobre el color del fondo; se pone después de [back]. */
    fun motif(m: DesignMotif, c: Long, amount: Float, size: Float) { page = page.copy(back = DesignBack(m, c, amount, size)) }
    /** Efecto para lo último que se ha puesto. */
    fun fx(l: DesignLook) { page = page.copy(items = page.items.dropLast(1) + l.on(page.items.last())) }
    fun page() = page
}

object DesignTemplates {
    private val from = "áàäâéèëêíìïîóòöôúùüûñç"; private val to = "aaaaeeeeiiiioooouuuunc"
    internal fun plain(s: String) = s.lowercase().map { c -> from.indexOf(c).let { if (it < 0) c else to[it] } }.joinToString("")

    /** Palabras que no dicen nada de la plantilla. */
    private val small = "a al con de del el en la las los mi mis o para por que un una uno unos unas y plantilla plantillas".split(' ').toSet()

    /** Lo que se busca con [query], sin plurales ni palabras vacías. */
    internal fun terms(query: String): List<String> = plain(query).split(' ', ',', '.').filter { it.isNotBlank() && it !in small }.map { if (it.length > 4) it.removeSuffix("s").removeSuffix("e") else it }
    /** Las que tienen todas las palabras de [query], en singular o en plural y en el orden del catálogo. */
    fun find(query: String, category: DesignCategory? = null): List<DesignTemplate> {
        val q = terms(query)
        return all.filter { t -> (category == null || t.category == category) && q.all { it in t.search } }
    }
    fun get(id: String) = all.firstOrNull { it.id == id }

    private const val A4W = 2480; private const val A4H = 3508
    private val L = DesignAlign.LEFT; private val R = DesignAlign.RIGHT
    private val ROUND = DesignShape.ROUND; private val OVAL = DesignShape.ELLIPSE

    val all: List<DesignTemplate> = artTemplates + listOf(
        DesignTemplate("concierto", "Concierto", DesignCategory.POSTER, A4W, A4H, "musica directo grupo fiesta noche evento", "Noche") {
            back(t.ink); val on = t.on(t.ink)
            circle(150f, 250f, 700f, t.strong, t.mid); circle(290f, 390f, 420f, t.ink); circle(420f, 520f, 160f, t.vivid(t.ink))
            text("EN DIRECTO", 90f, 100f, 820f, 80f, 46f, on, DesignFont.FUTURA, spacing = 0.3f)
            text("Nombre\ndel grupo", 60f, 980f, 880f, 230f, 112f, on, DesignFont.FUTURA, bold = true, line = 1f)
            text("Día · Hora · Lugar", 90f, 1235f, 820f, 60f, 40f, on)
        },
        DesignTemplate("se-vende", "Se vende", DesignCategory.POSTER, A4W, A4H, "venta piso casa coche alquiler anuncio alquila", "Mar") {
            photo(0f, 0f, 1000f, 700f); rect(0f, 700f, 1000f, 190f, t.ink)
            text("SE VENDE", 60f, 715f, 880f, 160f, 130f, t.on(t.ink), DesignFont.FUTURA, bold = true, spacing = 0.06f)
            text("Qué vendes, en una línea", 80f, 930f, 840f, 80f, 52f, t.ink, bold = true)
            text("Detalle importante\nOtro detalle\nEstado y precio", 80f, 1030f, 840f, 170f, 40f, t.ink)
            shape(ROUND, 200f, 1240f, 600f, 110f, t.strong); text("Tu teléfono", 230f, 1255f, 540f, 80f, 54f, t.on(t.strong), bold = true)
        },
        DesignTemplate("barrio", "Fiesta del barrio", DesignCategory.POSTER, A4W, A4H, "mercadillo feria verbena evento vecinos pueblo", "Verano") {
            shape(DesignShape.TRIANGLE, 0f, 0f, 200f, 150f, t.strong, turn = 180f); shape(DesignShape.TRIANGLE, 200f, 0f, 200f, 150f, t.mid, turn = 180f); shape(DesignShape.TRIANGLE, 400f, 0f, 200f, 150f, t.soft, turn = 180f)
            shape(DesignShape.TRIANGLE, 600f, 0f, 200f, 150f, t.strong, turn = 180f); shape(DesignShape.TRIANGLE, 800f, 0f, 200f, 150f, t.mid, turn = 180f)
            text("Fiesta\ndel barrio", 60f, 220f, 880f, 330f, 158f, t.ink, DesignFont.MARKER, bold = true, line = 1f)
            photo(110f, 600f, 780f, 430f, ROUND)
            text("Música, comida y juegos para todos", 90f, 1060f, 820f, 60f, 42f, t.ink)
            rect(0f, 1160f, 1000f, 255f, t.ink); text("Día y hora", 60f, 1195f, 880f, 90f, 68f, t.on(t.ink), bold = true); text("Plaza o calle", 60f, 1290f, 880f, 65f, 44f, t.on(t.ink))
        },
        DesignTemplate("se-busca", "Se busca", DesignCategory.POSTER, A4W, A4H, "mascota perro gato perdido desaparecido animal", "Fiesta") {
            rect(0f, 0f, 1000f, 230f, t.strong); text("SE BUSCA", 50f, 35f, 900f, 165f, 150f, t.on(t.strong), DesignFont.FUTURA, bold = true)
            photo(120f, 280f, 760f, 640f); text("Nombre", 60f, 940f, 880f, 120f, 92f, t.ink, bold = true)
            text("Cómo es, qué llevaba puesto y dónde se perdió", 90f, 1065f, 820f, 120f, 42f, t.ink)
            rect(0f, 1215f, 1000f, 200f, t.ink); text("Llama al 000 000 000", 60f, 1255f, 880f, 115f, 74f, t.on(t.ink), bold = true)
        },
        DesignTemplate("boda", "Boda", DesignCategory.INVITATION, 1500, 2100, "matrimonio enlace casamos novios elegante", "Elegante") {
            frame(50f, 4f, t.mid); frame(68f, 2f, t.mid)
            text("Nos casamos", 150f, 190f, 700f, 70f, 42f, t.ink, DesignFont.DIDOT, spacing = 0.18f)
            text("Nombre", 110f, 330f, 780f, 190f, 140f, t.ink, DesignFont.SCRIPT); text("y", 400f, 520f, 200f, 90f, 66f, t.vivid(t.paper), DesignFont.DIDOT, italic = true); text("Nombre", 110f, 610f, 780f, 190f, 140f, t.ink, DesignFont.SCRIPT)
            rect(400f, 860f, 200f, 3f, t.mid)
            text("Día, mes y año", 130f, 910f, 740f, 70f, 46f, t.ink, DesignFont.DIDOT); text("Hora y lugar", 130f, 990f, 740f, 60f, 38f, t.ink, DesignFont.DIDOT)
            text("Confirma tu asistencia", 130f, 1180f, 740f, 55f, 32f, t.ink, DesignFont.DIDOT, italic = true)
        },
        DesignTemplate("cumple", "Cumpleaños", DesignCategory.INVITATION, 1500, 2100, "fiesta infantil anos globos confeti cumple", "Fiesta") {
            circle(90f, 110f, 150f, t.strong); circle(230f, 60f, 110f, t.soft); circle(700f, 70f, 190f, t.mid); circle(610f, 180f, 90f, t.strong); circle(860f, 250f, 80f, t.soft); circle(60f, 300f, 70f, t.mid)
            text("¡Mi\ncumpleaños!", 60f, 400f, 880f, 300f, 142f, t.vivid(t.paper), DesignFont.CHALK, bold = true, line = 1f)
            text("Te espero para celebrarlo", 100f, 720f, 800f, 70f, 46f, t.ink, DesignFont.CHALK)
            shape(ROUND, 130f, 840f, 740f, 300f, t.ink); text("Día y hora", 170f, 880f, 660f, 100f, 68f, t.on(t.ink), bold = true); text("Lugar", 170f, 1000f, 660f, 80f, 48f, t.on(t.ink))
            circle(90f, 1220f, 100f, t.soft); circle(230f, 1270f, 60f, t.strong); circle(690f, 1250f, 80f, t.mid); circle(820f, 1200f, 120f, t.strong)
        },
        DesignTemplate("cena", "Cena en casa", DesignCategory.INVITATION, 1500, 2100, "comida amigos navidad nochevieja reunion familia", "Noche") {
            back(t.ink, t.deep); val on = t.on(t.ink, t.deep)
            rect(90f, 90f, 5f, 1220f, on)
            text("Cena\nen casa", 150f, 150f, 760f, 380f, 172f, on, DesignFont.BASKERVILLE, align = L, line = 1f)
            text("Buena mesa, buena compañía y sobremesa larga.", 150f, 580f, 700f, 170f, 48f, on, DesignFont.BASKERVILLE, italic = true, align = L)
            text("Día y hora", 150f, 960f, 760f, 90f, 60f, on, bold = true, align = L); text("Dirección", 150f, 1060f, 760f, 70f, 44f, on, align = L); text("Avisa si vienes", 150f, 1210f, 760f, 60f, 36f, on, align = L)
        },
        DesignTemplate("invita-foto", "Invitación con foto", DesignCategory.INVITATION, 1500, 2100, "bautizo comunion bebe aniversario graduacion", "Dulce") {
            rect(0f, 0f, 1000f, 560f, t.soft); circle(205f, 135f, 590f, t.paper); photo(230f, 160f, 540f, 540f, OVAL)
            text("Celébralo con nosotros", 100f, 770f, 800f, 65f, 40f, t.ink, spacing = 0.06f)
            text("Nombre", 80f, 850f, 840f, 190f, 144f, t.vivid(t.paper), DesignFont.SCRIPT, bold = true)
            text("Día, hora y lugar", 100f, 1080f, 800f, 80f, 48f, t.ink, bold = true); text("Una nota para tus invitados", 100f, 1180f, 800f, 70f, 36f, t.ink)
        },
        DesignTemplate("visita", "Tarjeta de visita", DesignCategory.CARD, 1004, 650, "contacto trabajo negocio profesional empresa", "Mar") {
            rect(0f, 0f, 330f, 650f, t.ink, t.strong); circle(75f, 235f, 180f, t.paper); text("AB", 85f, 270f, 160f, 110f, 80f, t.ink, DesignFont.FUTURA, bold = true)
            text("Nombre y apellidos", 380f, 130f, 570f, 80f, 56f, t.ink, bold = true, align = L); text("A qué te dedicas", 380f, 215f, 570f, 55f, 36f, t.ink, align = L)
            rect(380f, 300f, 90f, 6f, t.strong)
            text("Teléfono", 380f, 350f, 570f, 50f, 33f, t.ink, align = L); text("Correo", 380f, 410f, 570f, 50f, 33f, t.ink, align = L); text("Dirección o web", 380f, 470f, 570f, 50f, 33f, t.ink, align = L)
        },
        DesignTemplate("visita-foto", "Visita con foto", DesignCategory.CARD, 1004, 650, "contacto trabajo profesional retrato empresa", "Bosque") {
            photo(0f, 0f, 400f, 648f); rect(400f, 0f, 14f, 648f, t.strong)
            text("Nombre", 460f, 120f, 500f, 100f, 76f, t.ink, DesignFont.GEORGIA, bold = true, align = L); text("A qué te dedicas", 460f, 225f, 500f, 60f, 36f, t.ink, DesignFont.GEORGIA, italic = true, align = L)
            text("Teléfono\nCorreo\nDirección o web", 460f, 370f, 500f, 170f, 36f, t.ink, align = L)
        },
        DesignTemplate("gracias", "Gracias", DesignCategory.CARD, 1004, 650, "agradecimiento detalle regalo pedido", "Tierra") {
            back(t.soft); frame(40f, 4f, t.ink); val on = t.on(t.soft)
            text("Gracias", 90f, 150f, 820f, 230f, 172f, on, DesignFont.SCRIPT); text("Escribe aquí tu mensaje, corto y tuyo.", 130f, 400f, 740f, 110f, 40f, on, DesignFont.GEORGIA, italic = true)
        },
        DesignTemplate("felicidades", "Felicidades", DesignCategory.CARD, 1004, 650, "felicitacion cumpleanos postal deseo navidad", "Verano") {
            back(t.soft, t.paper, 45f); val on = t.on(t.soft, t.paper)
            shape(DesignShape.STAR, 60f, 50f, 130f, 130f, t.strong, turn = -12f); shape(DesignShape.STAR, 820f, 440f, 120f, 120f, t.strong, turn = 14f); shape(DesignShape.STAR, 840f, 90f, 70f, 70f, t.mid); shape(DesignShape.STAR, 90f, 500f, 60f, 60f, t.mid)
            text("¡Felicidades!", 60f, 200f, 880f, 180f, 138f, on, DesignFont.MARKER, bold = true); text("Que cumplas muchos más", 180f, 400f, 620f, 65f, 42f, on, bold = true)
        },
        DesignTemplate("frase", "Frase", DesignCategory.POST, 1080, 1350, "cita texto motivacion pensamiento libro", "Tierra") {
            text("“", 80f, 40f, 260f, 340f, 300f, t.vivid(t.paper), DesignFont.GEORGIA, bold = true, align = L, line = 1f)
            text("Escribe aquí una frase que merezca ocupar toda la hoja.", 90f, 385f, 820f, 500f, 88f, t.ink, DesignFont.GEORGIA, align = L, line = 1.25f)
            rect(90f, 940f, 140f, 8f, t.strong); text("Quién lo dijo", 90f, 980f, 820f, 70f, 44f, t.ink, align = L)
        },
        DesignTemplate("novedad", "Novedad", DesignCategory.POST, 1080, 1350, "oferta anuncio tienda producto lanzamiento descuento negocio", "Fiesta") {
            back(t.soft); circle(520f, 700f, 760f, t.strong); photo(110f, 420f, 780f, 560f, ROUND); val on = t.on(t.soft)
            text("NOVEDAD", 90f, 90f, 820f, 70f, 46f, on, DesignFont.FUTURA, spacing = 0.3f); text("Lo que presentas", 60f, 180f, 880f, 200f, 104f, on, bold = true, line = 1f)
            shape(ROUND, 110f, 1040f, 780f, 130f, t.ink); text("Dónde encontrarlo", 140f, 1060f, 720f, 90f, 52f, t.on(t.ink), bold = true)
        },
        DesignTemplate("foto-titulo", "Foto con título", DesignCategory.POST, 1080, 1350, "viaje recuerdo portada blog imagen", "Bosque") {
            photo(60f, 60f, 880f, 830f); text("Un título para tu foto", 60f, 925f, 880f, 130f, 88f, t.ink, DesignFont.BASKERVILLE, bold = true, align = L); text("Lugar, fecha o lo que quieras contar", 60f, 1075f, 880f, 90f, 40f, t.ink, align = L)
        },
        DesignTemplate("tres-pasos", "Tres pasos", DesignCategory.POST, 1080, 1350, "consejos lista instrucciones tutorial como guia", "Mar") {
            text("Cómo hacerlo en tres pasos", 80f, 80f, 840f, 230f, 94f, t.ink, bold = true, align = L, line = 1.05f)
            listOf("Primer paso, claro y corto" to t.ink, "Segundo paso, claro y corto" to t.strong, "Tercer paso, claro y corto" to t.ink).forEachIndexed { n, (s, c) ->
                val y = 370f + n * 270f; shape(ROUND, 80f, y, 840f, 230f, c); circle(120f, y + 45f, 140f, t.paper); text("${n + 1}", 130f, y + 60f, 120f, 110f, 86f, t.ink, DesignFont.FUTURA, bold = true)
                text(s, 300f, y + 35f, 580f, 160f, 50f, t.on(c), bold = true, align = L)
            }
        },
        DesignTemplate("buenos-dias", "Buenos días", DesignCategory.STORY, 1080, 1920, "saludo manana sol desayuno", "Verano") {
            back(t.soft, t.paper); circle(200f, 330f, 600f, t.strong, t.soft); text("Buenos\ndías", 60f, 935f, 880f, 430f, 186f, t.ink, DesignFont.SCRIPT, bold = true, line = 1f)
            text("¿Qué plan tienes hoy?", 90f, 1370f, 820f, 80f, 50f, t.ink)
        },
        DesignTemplate("historia-foto", "Foto a toda página", DesignCategory.STORY, 1080, 1920, "viaje recuerdo portada retrato imagen", "Noche") {
            photo(0f, 0f, 1000f, h); rect(0f, 1130f, 1000f, 340f, t.ink, alpha = 0.88f)
            text("Tu título", 70f, 1160f, 860f, 150f, 120f, t.on(t.ink), bold = true, align = L); text("Cuenta algo en una línea", 70f, 1330f, 860f, 90f, 46f, t.on(t.ink), align = L)
        },
        DesignTemplate("muy-pronto", "Muy pronto", DesignCategory.STORY, 1080, 1920, "aviso apertura estreno anuncio lanzamiento fecha", "Dulce") {
            back(t.ink); val on = t.on(t.ink); val v = t.vivid(t.ink)
            rect(110f, 380f, 780f, 14f, v); rect(110f, 1330f, 780f, 14f, v)
            text("MUY\nPRONTO", 60f, 440f, 880f, 470f, 216f, on, DesignFont.FUTURA, bold = true, line = 1f)
            text("Qué va a pasar", 90f, 950f, 820f, 90f, 60f, on); shape(ROUND, 250f, 1110f, 500f, 140f, v); text("Fecha", 280f, 1130f, 440f, 100f, 70f, t.on(v), bold = true)
        },
        DesignTemplate("receta", "Receta", DesignCategory.STORY, 1080, 1920, "cocina comida plato ingredientes", "Tierra") {
            photo(0f, 0f, 1000f, 680f); rect(0f, 680f, 1000f, 14f, t.strong); text("Nombre del plato", 80f, 715f, 840f, 125f, 92f, t.ink, DesignFont.GEORGIA, bold = true)
            text("Tiempo · Raciones", 110f, 840f, 780f, 60f, 40f, t.ink); rect(400f, 925f, 200f, 5f, t.strong)
            text("Ingrediente y cantidad\nIngrediente y cantidad\nIngrediente y cantidad\nIngrediente y cantidad", 130f, 965f, 740f, 280f, 46f, t.ink, align = L, line = 1.4f); text("El truco que no se cuenta", 130f, 1290f, 740f, 100f, 42f, t.ink, DesignFont.GEORGIA, italic = true, align = L)
        },
        DesignTemplate("cuatro", "Cuatro fotos", DesignCategory.COLLAGE, 1080, 1080, "cuadricula recuerdos familia viaje", "Elegante") {
            photo(30f, 30f, 460f, 460f); photo(510f, 30f, 460f, 460f); photo(30f, 510f, 460f, 460f); photo(510f, 510f, 460f, 460f)
            circle(340f, 340f, 320f, t.paper); text("Título", 375f, 410f, 250f, 110f, 74f, t.ink, DesignFont.DIDOT, bold = true); text("Fecha", 400f, 525f, 200f, 55f, 34f, t.ink)
        },
        DesignTemplate("instantaneas", "Instantáneas", DesignCategory.COLLAGE, 1080, 1350, "polaroid recuerdos amigos viaje vacaciones", "Mar") {
            back(t.soft)
            listOf(Triple(70f, 60f, -5f), Triple(490f, 190f, 6f), Triple(180f, 610f, 3f)).forEach { (x, y, a) ->
                // La foto gira alrededor del centro de su cartulina, no del suyo.
                val r = a * PI / 180; val up = -30f; rect(x, y, 440f, 500f, t.paper, turn = a)
                photo(x + 25f - (up * sin(r)).toFloat(), y + 55f + (up * cos(r)).toFloat(), 390f, 390f, turn = a)
            }
            text("Escribe tu recuerdo", 80f, 1120f, 840f, 90f, 54f, t.on(t.soft), DesignFont.HAND, bold = true)
        },
        DesignTemplate("tira", "Tira de tres", DesignCategory.COLLAGE, 1080, 1920, "fotomaton historia vertical", "Noche") {
            back(t.ink); photo(110f, 90f, 780f, 470f, ROUND); photo(110f, 590f, 780f, 470f, ROUND); photo(110f, 1090f, 780f, 470f, ROUND)
            text("Tres momentos", 90f, 1590f, 820f, 110f, 74f, t.on(t.ink), DesignFont.HAND, bold = true)
        },
        DesignTemplate("mosaico", "Mosaico", DesignCategory.COLLAGE, 1080, 1350, "cinco fotos viaje album resumen mes", "Bosque") {
            photo(30f, 30f, 610f, 560f); photo(660f, 30f, 310f, 270f); photo(660f, 320f, 310f, 270f); photo(30f, 820f, 460f, 400f); photo(510f, 820f, 460f, 400f)
            text("Resumen del mes", 40f, 615f, 920f, 110f, 88f, t.ink, DesignFont.BASKERVILLE, bold = true); text("Un detalle que recordar", 40f, 730f, 920f, 60f, 38f, t.ink)
        },
    ) + pagedTemplates + eventTemplates + logoTemplates
}

/** Plantillas marcadas, en Documentos/disenos/favoritas.json. Como los estilos: lo que no se puede leer no se pisa. */
object DesignFavourites {
    private const val PROBLEM = "No se pueden leer tus favoritas ahora. No se ha borrado nada."
    private val json = kotlinx.serialization.json.Json
    private fun path() = DesignProjects.root() + "/favoritas.json"
    fun load(): Result<Set<String>> {
        if (!AppDisk.exists(path())) return Result.success(emptySet())
        return AppDisk.readText(path())?.let { t -> runCatching { json.decodeFromString<Set<String>>(t) }.getOrNull() }?.let { Result.success(it) } ?: Result.failure(IllegalStateException(PROBLEM))
    }
    fun toggle(id: String): Result<Set<String>> {
        val now = load().getOrElse { return Result.failure(it) }; val next = if (id in now) now - id else now + id
        return if (AppDisk.writeText(path(), json.encodeToString(next))) Result.success(next) else Result.failure(IllegalStateException("No se ha podido guardar la favorita (¿falta espacio?)."))
    }
}
