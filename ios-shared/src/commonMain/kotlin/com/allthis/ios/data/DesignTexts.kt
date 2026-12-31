package com.allthis.ios.data

// Estudio de diseño: textos ya compuestos (titulares, ofertas, citas…) hechos con textos y formas normales. Al ponerlos quedan
// agrupados, y cada palabra, letra y color se cambia como en cualquier otro objeto.

enum class TextGroup(val label: String) { TITLE("Titulares"), OFFER("Ofertas"), QUOTE("Citas"), DATE("Fechas"), TAG("Etiquetas"), LIST("Listas y datos"), PARTY("Celebraciones") }

/** Escrito en una hoja de 1000 × [height]. [draw] recibe los colores que se leen sobre el fondo del diseño. */
class DesignText internal constructor(val id: String, val name: String, val group: TextGroup, val height: Float, private val draw: Sheet.(Ground) -> Unit) {
    /** El fondo de [p], con su degradado y su motivo, y solo esta composición, para enseñarla. */
    fun sample(p: DesignPage, t: DesignTones) = p.copy(width = SHOW_W, height = SHOW_H, items = items(p, t).map { it.copy(x = it.x + (SHOW_W - 1000) / 2, y = it.y + (SHOW_H - height) / 2) })

    private fun items(p: DesignPage, t: DesignTones) = Sheet(1000, height.toInt(), t).also { it.draw(Ground.of(p, t)) }.page().items

    /** Lista para poner en [p]: centrada, en proporción al lienzo y como un grupo. */
    fun on(p: DesignPage, t: DesignTones): List<DesignItem> {
        val k = minOf(p.width * 0.8f / 1000, p.height * 0.7f / height); val l = items(p, t)
        // Cada medida por su cuenta: una raya fina que llegue al grosor mínimo no puede crecer también de largo.
        return l.map { i -> i.copy(x = p.width / 2f + (i.x - 500) * k, y = p.height / 2f + (i.y - height / 2) * k, w = maxOf(i.w * k, Designs.MIN_ITEM), h = maxOf(i.h * k, Designs.MIN_ITEM),
            fontSize = i.fontSize * k, room = i.room * k, roomFont = i.roomFont * k, bend = i.bend * k, group = if (l.size > 1) 1 else 0) }
    }

    companion object { const val SHOW_W = 1134; const val SHOW_H = 840 }
}

/** Los colores que se leen sobre los del fondo: [ink] para todo y [pop], más vivo, para lo grande. */
internal class Ground(private val t: DesignTones, private val plain: List<Long>, private val marks: List<Long>) {
    private fun least(c: Long, on: List<Long> = plain + marks) = on.minOfOrNull { DesignTones.contrast(c, it) } ?: 21.0
    /** Primero, que se lea sobre el fondo; de los que valen, el que más se lea también sobre el dibujo. Si este es muy marcado, puede no haber ninguno perfecto. */
    val ink = (listOf(t.paper, t.ink).filter { least(it, plain) >= 3 }.maxByOrNull { least(it) }?.takeIf { least(it) >= 3 }
        ?: listOf(t.paper, t.ink, KitColors.WHITE, KitColors.BLACK).let { l -> l.filter { least(it, plain) >= 3 }.maxByOrNull { least(it) } ?: l.maxBy { least(it, plain) } })
    val pop = listOf(t.strong, t.mid, t.soft).firstOrNull { least(it, plain) >= 3.2 && least(it, marks) >= 2 } ?: ink

    /** Color para una placa: [c] o, si se confunde con el fondo, otro de la combinación que destaque y en el que se pueda escribir. Nunca [not]. */
    fun plate(c: Long, not: Long? = null): Long {
        val l = listOf(c, t.strong, t.mid, t.soft, t.paper, t.ink).filter { it != not && (it == c || DesignTones.contrast(t.on(it), it) >= 3) }
        return l.firstOrNull { least(it) >= 1.2 } ?: l.maxByOrNull { least(it) } ?: c
    }

    companion object {
        /** Lo que puede haber debajo: los colores del fondo y, si lleva motivo, cómo quedan con él encima. */
        fun of(p: DesignPage, t: DesignTones): Ground { val l = listOfNotNull(p.background ?: KitColors.WHITE, p.background2); val b = p.back?.sane()?.takeIf { it.amount > 0 }
            // Los que llevan figuras de varios tonos: el entero, el medio y el flojo.
            val tones = if (b != null && (b.motif.random || b.motif == DesignMotif.GINGHAM)) listOf(1.0, 0.62, 0.34) else listOf(1.0)
            return Ground(t, l, if (b == null) emptyList() else l.flatMap { c -> tones.map { KitColors.mix(c, b.color, b.amount * it) } }) }
    }
}

object DesignTexts {
    private val L = DesignAlign.LEFT; private val R = DesignAlign.RIGHT
    private val FUT = DesignFont.FUTURA; private val DID = DesignFont.DIDOT; private val SCR = DesignFont.SCRIPT; private val GEO = DesignFont.GEORGIA
    private val MAR = DesignFont.MARKER; private val HAND = DesignFont.HAND; private val TYPE = DesignFont.TYPEWRITER; private val COP = DesignFont.COPPERPLATE

    val all: List<DesignText> = listOf(
        DesignText("titular", "Titular y subtítulo", TextGroup.TITLE, 330f) { g -> text("TU TITULAR", 0f, 0f, 1000f, 190f, 160f, g.ink, FUT, bold = true); rect(400f, 208f, 200f, 10f, g.pop); text("Una línea que lo explica", 50f, 240f, 900f, 80f, 52f, g.ink) },
        DesignText("dos-voces", "Dos letras distintas", TextGroup.TITLE, 400f) { g -> text("muy", 60f, 0f, 420f, 170f, 130f, g.pop, SCR, align = L); text("ESPECIAL", 0f, 150f, 1000f, 210f, 180f, g.ink, FUT, bold = true, spacing = 0.04f) },
        DesignText("bloque", "En un bloque", TextGroup.TITLE, 320f) { g -> val b = g.plate(t.ink); rect(0f, 0f, 1000f, 320f, b); text("NOVEDAD", 50f, 30f, 900f, 170f, 140f, t.on(b), FUT, bold = true, spacing = 0.08f); text("Lo que tienes que saber", 60f, 210f, 880f, 75f, 48f, t.on(b)) },
        DesignText("escalera", "En escalera", TextGroup.TITLE, 470f) { g -> text("Paso", 0f, 0f, 700f, 160f, 130f, g.ink, bold = true, align = L); text("a paso", 160f, 145f, 700f, 160f, 130f, g.pop, bold = true, align = L); text("se llega", 320f, 290f, 680f, 160f, 130f, g.ink, bold = true, align = L) },
        DesignText("revista", "De revista", TextGroup.TITLE, 480f) { g -> rect(0f, 0f, 1000f, 4f, g.ink); text("NÚMERO 1  ·  TEMA", 0f, 20f, 1000f, 55f, 34f, g.ink, spacing = 0.2f); text("Una historia\nque contar", 0f, 95f, 1000f, 310f, 140f, g.ink, DID, line = 1.05f); rect(0f, 430f, 1000f, 4f, g.ink) },
        DesignText("subrayado", "Subrayado", TextGroup.TITLE, 260f) { g -> val b = g.plate(t.soft); rect(10f, 40f, 980f, 180f, b, turn = -1.5f); text("Lo importante", 50f, 40f, 900f, 180f, 116f, t.on(b), bold = true) },
        DesignText("descuento", "Descuento", TextGroup.OFFER, 700f) { g -> val b = g.plate(t.strong); shape(DesignShape.BURST, 150f, 0f, 700f, 700f, b); text("HASTA", 300f, 190f, 400f, 70f, 50f, t.on(b), FUT, bold = true, spacing = 0.1f); text("−30 %", 230f, 255f, 540f, 190f, 160f, t.on(b), FUT, bold = true); text("esta semana", 290f, 450f, 420f, 60f, 42f, t.on(b)) },
        DesignText("precio", "Precio", TextGroup.OFFER, 330f) { g -> val b = g.plate(t.ink); shape(DesignShape.TICKET, 0f, 0f, 1000f, 330f, b); text("Solo", 200f, 40f, 600f, 65f, 46f, t.on(b)); text("00,00 €", 200f, 100f, 600f, 170f, 140f, t.on(b), FUT, bold = true) },
        DesignText("dos-por-uno", "Dos por uno", TextGroup.OFFER, 420f) { g -> val b = g.plate(t.strong); circle(0f, 10f, 400f, b); text("2×1", 30f, 100f, 340f, 210f, 150f, t.on(b), FUT, bold = true); text("Llévate dos", 440f, 80f, 560f, 120f, 92f, g.ink, bold = true, align = L); text("y paga uno. Escribe aquí las condiciones.", 440f, 205f, 560f, 150f, 48f, g.ink, align = L, top = true) },
        DesignText("ultimos", "Últimos días", TextGroup.OFFER, 330f) { g -> val b = g.plate(t.strong); shape(DesignShape.RIBBON, 0f, 0f, 1000f, 190f, b); text("ÚLTIMOS DÍAS", 150f, 30f, 700f, 130f, 92f, t.on(b), FUT, bold = true); text("Hasta el día 00", 100f, 220f, 800f, 90f, 62f, g.ink) },
        DesignText("gratis", "Gratis", TextGroup.OFFER, 560f) { g -> val b = g.plate(t.mid); shape(DesignShape.SCALLOP, 220f, 0f, 560f, 560f, b); text("Entrada", 300f, 150f, 400f, 75f, 54f, t.on(b)); text("GRATIS", 270f, 220f, 460f, 140f, 110f, t.on(b), FUT, bold = true) },
        DesignText("cita", "Cita con comillas", TextGroup.QUOTE, 520f) { g -> text("“", 0f, 0f, 260f, 260f, 260f, g.pop, GEO, bold = true, align = L); text("Escribe aquí la frase que quieres destacar", 60f, 170f, 880f, 240f, 84f, g.ink, GEO, italic = true, line = 1.2f); text("Quién lo dijo", 60f, 430f, 880f, 65f, 44f, g.ink) },
        DesignText("cita-barra", "Cita con barra", TextGroup.QUOTE, 330f) { g -> rect(0f, 0f, 16f, 330f, g.pop); text("Una idea corta que se lee de un vistazo", 60f, 0f, 940f, 230f, 90f, g.ink, bold = true, align = L, line = 1.15f, top = true); text("Nombre y apellido", 60f, 250f, 940f, 70f, 46f, g.ink, align = L) },
        DesignText("bocadillo", "Bocadillo", TextGroup.QUOTE, 640f) { g -> val b = g.plate(t.soft); shape(DesignShape.BUBBLE, 0f, 0f, 1000f, 640f, b); text("«Volvería\nsin dudarlo»", 90f, 70f, 820f, 280f, 108f, t.on(b), HAND, bold = true, line = 1.1f); text("Una opinión", 90f, 365f, 820f, 70f, 46f, t.on(b)) },
        DesignText("maquina", "A máquina", TextGroup.QUOTE, 340f) { _ -> rect(0f, 0f, 1000f, 340f, t.paper); frame340(t.ink); text("Nota: escribe aquí lo que no se puede olvidar.", 70f, 60f, 860f, 220f, 66f, t.ink, TYPE, align = L, line = 1.25f) },
        DesignText("fecha", "Día, mes y hora", TextGroup.DATE, 340f) { g -> text("Sábado", 0f, 130f, 320f, 80f, 58f, g.ink, align = R); rect(350f, 40f, 5f, 260f, g.pop); text("MAYO", 380f, 10f, 240f, 70f, 48f, g.pop, FUT, bold = true, spacing = 0.1f); text("24", 380f, 75f, 240f, 190f, 170f, g.ink, FUT, bold = true); text("2027", 380f, 265f, 240f, 65f, 46f, g.ink); rect(645f, 40f, 5f, 260f, g.pop); text("19:30", 680f, 130f, 320f, 80f, 58f, g.ink, align = L) },
        DesignText("calendario", "Hoja de calendario", TextGroup.DATE, 520f) { g -> val a = g.plate(t.strong); val b = g.plate(t.paper, a); shape(DesignShape.ROUND, 250f, 0f, 500f, 520f, b); shape(DesignShape.ROUND, 250f, 0f, 500f, 150f, a); rect(250f, 75f, 500f, 80f, a); text("MAYO", 280f, 35f, 440f, 90f, 66f, t.on(a), FUT, bold = true, spacing = 0.12f); text("24", 280f, 165f, 440f, 240f, 210f, t.on(b), FUT, bold = true); text("sábado", 280f, 410f, 440f, 75f, 52f, t.on(b)) },
        DesignText("cuando-donde", "Cuándo y dónde", TextGroup.DATE, 340f) { g -> text("CUÁNDO", 0f, 0f, 470f, 60f, 40f, g.pop, FUT, bold = true, align = L, spacing = 0.12f); text("Día y hora", 0f, 65f, 470f, 170f, 64f, g.ink, align = L, top = true); rect(498f, 0f, 4f, 340f, g.ink, alpha = 0.4f); text("DÓNDE", 540f, 0f, 460f, 60f, 40f, g.pop, FUT, bold = true, align = L, spacing = 0.12f); text("Lugar y dirección", 540f, 65f, 460f, 170f, 64f, g.ink, align = L, top = true) },
        DesignText("cuenta-atras", "Cuánto falta", TextGroup.DATE, 400f) { g -> text("Faltan", 0f, 0f, 1000f, 85f, 62f, g.ink); text("10", 250f, 80f, 500f, 220f, 200f, g.pop, FUT, bold = true); text("días", 0f, 300f, 1000f, 85f, 62f, g.ink) },
        DesignText("pildora", "Etiqueta redonda", TextGroup.TAG, 190f) { g -> val b = g.plate(t.strong); shape(DesignShape.ROUND, 100f, 0f, 800f, 190f, b); text("Nuevo", 140f, 30f, 720f, 130f, 94f, t.on(b), bold = true) },
        DesignText("cinta", "Cinta", TextGroup.TAG, 200f) { g -> val b = g.plate(t.mid); shape(DesignShape.RIBBON, 0f, 0f, 1000f, 200f, b); text("Hecho a mano", 150f, 30f, 700f, 140f, 92f, t.on(b), COP, bold = true) },
        DesignText("sello", "Sello", TextGroup.TAG, 620f) { g -> val b = g.plate(t.ink); shape(DesignShape.SCALLOP, 190f, 0f, 620f, 620f, b); circle(255f, 65f, 490f, t.on(b)); circle(265f, 75f, 470f, b); text("CALIDAD", 300f, 175f, 400f, 75f, 52f, t.on(b), COP, spacing = 0.1f); text("100 %", 290f, 245f, 420f, 140f, 112f, t.on(b), FUT, bold = true); text("casera", 300f, 385f, 400f, 80f, 56f, t.on(b), SCR) },
        DesignText("usuario", "Nombre de usuario", TextGroup.TAG, 150f) { g -> val b = g.plate(t.paper); shape(DesignShape.ROUND, 60f, 0f, 880f, 150f, b); circle(80f, 20f, 110f, listOf(t.mid, t.strong).first { it != b }); text("@tu_nombre", 220f, 25f, 690f, 100f, 70f, t.on(b), bold = true, align = L) },
        DesignText("pasos", "Tres pasos", TextGroup.LIST, 560f) { g -> val b = g.plate(t.strong); for (n in 0..2) { val y = n * 200f; circle(0f, y, 150f, b); text("${n + 1}", 15f, y + 20f, 120f, 110f, 84f, t.on(b), FUT, bold = true); text(listOf("Lo primero", "Después", "Y para acabar")[n], 200f, y + 30f, 800f, 90f, 66f, g.ink, bold = true, align = L) } },
        DesignText("lista", "Lista con marcas", TextGroup.LIST, 520f) { g -> text("Para llevar", 0f, 0f, 1000f, 110f, 84f, g.ink, bold = true, align = L); for (n in 0..2) { val y = 150f + n * 125f; shape(DesignShape.ROUND, 0f, y, 80f, 80f, g.pop); text(listOf("Una cosa", "Otra cosa", "Y una más")[n], 120f, y - 5f, 880f, 90f, 62f, g.ink, align = L) } },
        DesignText("dato", "Un dato grande", TextGroup.LIST, 420f) { g -> text("85 %", 0f, 0f, 1000f, 260f, 230f, g.pop, FUT, bold = true); text("Explica en una frase qué significa este número", 100f, 270f, 800f, 140f, 52f, g.ink, line = 1.15f) },
        DesignText("tres-datos", "Tres datos", TextGroup.LIST, 250f) { g -> for (n in 0..2) { val x = n * 340f; text(listOf("12", "340", "5")[n], x, 0f, 320f, 150f, 130f, g.pop, FUT, bold = true); text(listOf("años", "personas", "ciudades")[n], x, 155f, 320f, 75f, 48f, g.ink) } },
        DesignText("contacto", "Datos de contacto", TextGroup.LIST, 330f) { g -> text("Tu nombre", 0f, 0f, 1000f, 120f, 92f, g.ink, bold = true, align = L); rect(0f, 130f, 260f, 8f, g.pop); text("Teléfono\nCorreo o página", 0f, 160f, 1000f, 160f, 54f, g.ink, align = L, line = 1.3f) },
        DesignText("felicidades", "Felicidades", TextGroup.PARTY, 400f) { g -> text("¡Muchas", 0f, 0f, 1000f, 130f, 72f, g.ink, HAND); text("felicidades!", 0f, 110f, 1000f, 220f, 170f, g.pop, MAR, bold = true); shape(DesignShape.WAVE, 250f, 345f, 500f, 45f, g.ink) },
        DesignText("nos-casamos", "Nos casamos", TextGroup.PARTY, 520f) { g -> text("NOS CASAMOS", 0f, 0f, 1000f, 70f, 46f, g.ink, DID, spacing = 0.25f); text("Nombre y Nombre", 0f, 90f, 1000f, 260f, 108f, g.pop, SCR); shape(DesignShape.HEART, 465f, 380f, 70f, 71f, g.pop); rect(200f, 412f, 230f, 4f, g.ink); rect(570f, 412f, 230f, 4f, g.ink); text("24 de mayo", 0f, 455f, 1000f, 60f, 42f, g.ink, DID) },
        DesignText("numero-cumple", "Número de cumpleaños", TextGroup.PARTY, 620f) { g -> val b = g.plate(t.mid); shape(DesignShape.BLOB1, 220f, 0f, 560f, 480f, b); text("7", 300f, 60f, 400f, 360f, 320f, t.on(b), MAR, bold = true); text("¡Cumplo años!", 0f, 480f, 1000f, 140f, 78f, g.ink, HAND, bold = true) },
        DesignText("gracias", "Gracias", TextGroup.PARTY, 380f) { g -> text("Gracias", 0f, 0f, 1000f, 270f, 168f, g.pop, SCR); text("por estar siempre", 0f, 280f, 1000f, 85f, 58f, g.ink, GEO, italic = true) },
    )

    private fun Sheet.frame340(c: Long) { rect(20f, 20f, 960f, 5f, c); rect(20f, 315f, 960f, 5f, c); rect(20f, 25f, 5f, 290f, c); rect(975f, 25f, 5f, 290f, c) }

    /** Los colores del propio diseño; un diseño casi sin color empieza con una combinación hecha. */
    fun tones(used: List<Long>): DesignTones? = used.distinct().takeIf { it.size >= 3 }?.let { DesignTones(KitColors.five(it.take(5))) }
}
