package com.allthis.ios.data

// Estudio de diseño: logos propios y «Crear un logo». Son plantillas normales, hechas con formas, iconos de «Elementos» y textos: cada
// pieza se cambia luego en el editor. Lo que hay que rellenar se reconoce por su texto de muestra ([DesignLogos]).

private const val NAME = "Tu marca"; private const val NAME_UP = "TU MARCA"; private const val MOTTO = "Tu lema"; private const val MOTTO_UP = "TU LEMA"; private const val BOTH = "TM"; private const val ONE = "T"
private val FUT = DesignFont.FUTURA; private val GEO = DesignFont.GEORGIA; private val DID = DesignFont.DIDOT; private val SCR = DesignFont.SCRIPT; private val COP = DesignFont.COPPERPLATE; private val HEL = DesignFont.HELVETICA; private val MAR = DesignFont.MARKER; private val BAS = DesignFont.BASKERVILLE

/** Un icono cuadrado, centrado en ([cx], [cy]). */
internal fun Sheet.icon(id: String, cx: Float, cy: Float, side: Float, aw: Int, ah: Int, c: Long) { val k = side / maxOf(aw, ah); art(id, cx - aw * k / 2, cy - ah * k / 2, aw * k, aw, ah, c) }

internal val logoTemplates: List<DesignTemplate> = listOf(
    DesignTemplate("logo-sello", "Sello redondo", DesignCategory.LOGO, 2000, 2000, "marca negocio cafe artesano circulo insignia estampa", "Tierra") {
        circle(40f, 40f, 920f, t.ink); circle(62f, 62f, 876f, t.paper); circle(78f, 78f, 844f, t.ink); circle(262f, 262f, 476f, t.paper); val on = t.on(t.ink)
        bow(NAME_UP, 500f, 500f, 330f, 112f, on, COP, degrees = 165f, bold = true, spacing = 0.06f); bow(MOTTO_UP, 500f, 500f, 330f, 66f, on, COP, degrees = 125f, up = false, spacing = 0.1f)
        shape(DesignShape.SPARK, 143f, 473f, 54f, 54f, on); shape(DesignShape.SPARK, 803f, 473f, 54f, 54f, on); icon("i-coffee", 500f, 500f, 290f, 1500, 1393, t.ink)
    },
    DesignTemplate("logo-arco", "Nombre en arco", DesignCategory.LOGO, 2000, 2000, "marca negocio curva icono moderno tienda", "Bosque") {
        back(t.paper); bow(NAME, 500f, 610f, 390f, 142f, t.ink, FUT, degrees = 170f, bold = true); icon("i-leaf", 500f, 585f, 400f, 1438, 1500, t.vivid(t.paper)); text(MOTTO, 150f, 845f, 700f, 80f, 56f, t.ink, FUT, spacing = 0.12f)
    },
    DesignTemplate("logo-monograma", "Monograma", DesignCategory.LOGO, 2000, 2000, "marca iniciales letras elegante moda abogados joyeria", "Elegante") {
        back(t.ink); val on = t.on(t.ink); shape(DesignShape.FRAME, 270f, 130f, 460f, 460f, t.vivid(t.ink), turn = 45f); text(BOTH, 300f, 235f, 400f, 250f, 200f, on, DID); text(NAME_UP, 80f, 730f, 840f, 110f, 80f, on, DID, spacing = 0.22f); text(MOTTO, 150f, 850f, 700f, 70f, 46f, on, DID, italic = true)
    },
    DesignTemplate("logo-horizontal", "Icono y nombre", DesignCategory.LOGO, 2000, 800, "marca empresa tecnologia app web alargado moderno", "Mar") {
        back(t.paper); shape(DesignShape.ROUND, 40f, 80f, 240f, 240f, t.strong, t.ink, 45f); icon("i-rocket-launch", 160f, 200f, 150f, 1500, 1500, t.on(t.strong, t.ink)); text(NAME, 320f, 90f, 640f, 140f, 112f, t.ink, HEL, bold = true, align = DesignAlign.LEFT, spacing = -0.02f); text(MOTTO, 324f, 240f, 630f, 65f, 44f, t.ink, HEL, align = DesignAlign.LEFT)
    },
    DesignTemplate("logo-cinta", "Cinta", DesignCategory.LOGO, 2000, 2000, "marca panaderia pasteleria restaurante tradicional galleta", "Dulce") {
        back(t.paper); shape(DesignShape.SCALLOP, 130f, 60f, 740f, 740f, t.soft); icon("i-chef-hat", 500f, 250f, 230f, 1500, 1339, t.ink); shape(DesignShape.RIBBON, 30f, 410f, 940f, 210f, t.ink); text(NAME, 165f, 435f, 670f, 160f, 118f, t.on(t.ink), GEO, bold = true)
        bow(MOTTO_UP, 500f, 430f, 285f, 56f, t.ink, GEO, degrees = 95f, up = false, bold = true, spacing = 0.12f)
    },
    DesignTemplate("logo-firma", "Firma", DesignCategory.LOGO, 2000, 1000, "marca caligrafia nombre foto boda belleza estetica manuscrito", "Dulce") {
        back(t.paper); text(NAME, 60f, 80f, 880f, 250f, 190f, t.vivid(t.paper), SCR); rect(330f, 345f, 340f, 5f, t.ink); text(MOTTO_UP, 150f, 370f, 700f, 70f, 42f, t.ink, BAS, spacing = 0.3f)
    },
    DesignTemplate("logo-hexagono", "Hexágono", DesignCategory.LOGO, 2000, 2000, "marca taller mecanico obra reformas industria tecnico", "Verano") {
        back(t.paper); shape(DesignShape.HEXAGON, 40f, 100f, 920f, 800f, t.ink); shape(DesignShape.HEXAGON, 70f, 126f, 860f, 748f, t.vivid(t.ink)); shape(DesignShape.HEXAGON, 82f, 136f, 836f, 728f, t.ink); val on = t.on(t.ink)
        icon("i-wrench", 500f, 310f, 230f, 1500, 1500, on); text(NAME_UP, 170f, 460f, 660f, 150f, 118f, on, FUT, bold = true); rect(400f, 630f, 200f, 8f, on); text(MOTTO, 260f, 660f, 480f, 75f, 52f, on, FUT)
    },
    DesignTemplate("logo-palabra", "Solo el nombre", DesignCategory.LOGO, 2000, 800, "marca minimalista letras punto sencillo estudio", "Fiesta") {
        back(t.paper); text(NAME, 60f, 75f, 760f, 200f, 160f, t.ink, FUT, bold = true, align = DesignAlign.RIGHT, spacing = -0.03f); circle(840f, 170f, 74f, t.vivid(t.paper)); text(MOTTO, 60f, 285f, 755f, 65f, 44f, t.ink, FUT, align = DesignAlign.RIGHT)
    },
    DesignTemplate("logo-inicial", "Inicial en círculo", DesignCategory.LOGO, 2000, 2000, "marca letra perfil redes canal avatar", "Fiesta") {
        back(t.paper); circle(230f, 80f, 540f, t.ink, t.deep); circle(640f, 90f, 130f, t.vivid(t.paper)); text(ONE, 330f, 150f, 340f, 400f, 320f, t.on(t.ink, t.deep), HEL, bold = true); text(NAME, 60f, 660f, 880f, 150f, 116f, t.ink, HEL, bold = true); text(MOTTO, 150f, 820f, 700f, 75f, 50f, t.ink, HEL)
    },
    DesignTemplate("logo-sol", "Sol retro", DesignCategory.LOGO, 2000, 2000, "marca surf playa verano musica viaje ochenta", "Verano") {
        back(t.ink); shape(DesignShape.HALF, 230f, 90f, 540f, 270f, t.soft, t.mid)
        // El sol se va deshaciendo en el agua: cada franja, del ancho que tiene el círculo a esa altura.
        listOf(375f to 34f, 430f to 28f, 480f to 22f, 525f to 16f, 565f to 10f).forEach { (y, g) -> val d = y + g / 2 - 360f; val half = kotlin.math.sqrt(270f * 270f - d * d); rect(500f - half, y, half * 2, g, t.mid) }
        text(NAME, 60f, 650f, 880f, 170f, 136f, t.on(t.ink), MAR, bold = true); text(MOTTO_UP, 120f, 830f, 760f, 75f, 48f, t.on(t.ink), FUT, spacing = 0.25f)
    },
    DesignTemplate("logo-escudo", "Escudo", DesignCategory.LOGO, 2000, 2000, "marca club deporte equipo colegio asociacion pena", "Bosque") {
        back(t.paper); shape(DesignShape.ARCH, 130f, 50f, 740f, 900f, t.ink, turn = 180f); shape(DesignShape.ARCH, 154f, 74f, 692f, 850f, t.soft, turn = 180f); shape(DesignShape.ARCH, 168f, 88f, 664f, 820f, t.ink, turn = 180f); val on = t.on(t.ink)
        text(NAME_UP, 200f, 120f, 600f, 150f, 104f, on, COP, bold = true); rect(230f, 285f, 540f, 6f, on); icon("i-mountains", 500f, 490f, 340f, 1500, 1055, on); text(MOTTO, 300f, 680f, 400f, 75f, 52f, on, COP); shape(DesignShape.STAR, 465f, 790f, 70f, 70f, on)
    },
    DesignTemplate("logo-mosaico", "Mosaico de formas", DesignCategory.LOGO, 2000, 2000, "marca geometrico arte diseno infantil bauhaus colores", "Fiesta") {
        back(t.paper); shape(DesignShape.QUARTER, 280f, 90f, 210f, 210f, t.strong, turn = -90f); circle(510f, 90f, 210f, t.mid); shape(DesignShape.LEAF, 280f, 320f, 210f, 210f, t.soft); shape(DesignShape.QUARTER, 510f, 320f, 210f, 210f, t.ink)
        text(NAME, 60f, 600f, 880f, 180f, 140f, t.ink, FUT, bold = true); text(MOTTO, 150f, 800f, 700f, 80f, 54f, t.ink, FUT)
    },
)

/** «Crear un logo»: los mismos diseños con el nombre, el lema y el icono de la persona. */
object DesignLogos {
    const val MAX_NAME = 60; const val MAX_MOTTO = 70
    /** Para empezar a elegir; con «Más iconos» salen todos. */
    val icons = "i-coffee i-chef-hat i-fork-knife i-bread i-wine i-leaf i-flower-lotus i-paw-print i-scissors i-hair-dryer i-camera i-music-notes i-palette i-wrench i-hammer i-house i-car i-bicycle i-barbell i-mountains i-sun i-heart i-star i-lightning i-rocket-launch i-book-open i-graduation-cap i-stethoscope i-shopping-bag i-storefront".split(' ')

    /** «Pan de la Abuela» → PA. Con una sola palabra, su primera letra. */
    fun initials(name: String): String { val l = name.split(' ', '-', '.', '&', '\n').filter { w -> w.firstOrNull()?.isLetterOrDigit() == true }
        val main = l.filterIndexed { n, w -> n == 0 || w.lowercase() !in SMALL }; return main.take(2).joinToString("") { it.take(1) }.uppercase() }
    private val SMALL = setOf("de", "del", "la", "las", "el", "los", "y", "e", "a", "al", "en")

    /** La página [p] de un logo con lo suyo. Sin [name] se queda la muestra; sin [motto], ese texto se quita. [clear]: sin fondo, para ponerlo encima de otra cosa. */
    fun fill(p: DesignPage, name: String, motto: String, icon: Art?, clear: Boolean): DesignPage {
        // Lo claro que iba sobre un fondo oscuro no se vería sobre blanco: toma el color de ese fondo.
        val dark = p.background?.takeIf { clear && Designs.dark(it) }
        fun seen(i: DesignItem): DesignItem { val (x, y) = DesignArc.of(i)?.let { a -> val (_, up) = a.at(0f); i.x to i.y - i.h / 2 + up } ?: (i.x to i.y)
            return if (dark == null || i.kind != DesignKind.TEXT || DesignTones.contrast(i.color, KitColors.WHITE) >= 3 || p.items.any { it.id != i.id && it.kind == DesignKind.SHAPE && it.covers(x, y) }) i else i.copy(color = dark) }
        val n = Designs.cut(name.trim(), MAX_NAME); val m = Designs.cut(motto.trim(), MAX_MOTTO); val letters = initials(n).ifEmpty { Designs.cut(n, 2) }
        return p.copy(background = if (clear) null else p.background, background2 = if (clear) null else p.background2, back = if (clear) null else p.back, items = p.items.mapNotNull { i -> when {
            i.kind == DesignKind.TEXT -> when (i.text) {
                NAME -> if (n.isEmpty()) i else i.copy(text = n); NAME_UP -> if (n.isEmpty()) i else i.copy(text = n.uppercase())
                BOTH -> if (n.isEmpty()) i else i.copy(text = letters); ONE -> if (n.isEmpty()) i else i.copy(text = Designs.cut(letters, if (letters.firstOrNull()?.isHighSurrogate() == true) 2 else 1))
                MOTTO -> if (m.isEmpty()) null else i.copy(text = m); MOTTO_UP -> if (m.isEmpty()) null else i.copy(text = m.uppercase())
                else -> i }
            icon != null && i.art?.startsWith(ArtKind.ICON.prefix) == true -> Designs.swap(i, icon)
            else -> i }?.let(::seen) })
    }
}
