package com.allthis.ios.data

// Estudio de diseño: más postales, invitaciones y carteles propios, algunos con texto en curva. Mismas reglas que las demás plantillas:
// solo formas, textos y dibujos de «Elementos», y todo se lee con cualquier combinación de colores.

private const val A4W = 2480; private const val A4H = 3508; private const val PW = 1800; private const val PH = 1200
private val L = DesignAlign.LEFT
private val ROUND = DesignShape.ROUND; private val OVAL = DesignShape.ELLIPSE
private val FUT = DesignFont.FUTURA; private val GEO = DesignFont.GEORGIA; private val HAND = DesignFont.HAND; private val SCR = DesignFont.SCRIPT; private val MAR = DesignFont.MARKER; private val DID = DesignFont.DIDOT; private val COP = DesignFont.COPPERPLATE; private val TYP = DesignFont.TYPEWRITER; private val CHA = DesignFont.CHALK

internal val eventTemplates: List<DesignTemplate> = listOf(
    // Postales
    DesignTemplate("postal-saludos", "Saludos desde…", DesignCategory.CARD, PW, PH, "postal viaje vacaciones playa recuerdo ciudad foto", "Verano") {
        photo(0f, 0f, 1000f, h); shape(ROUND, 60f, 395f, 880f, 215f, t.paper); fx(DesignLook.SOFT); text("Saludos desde", 100f, 400f, 560f, 74f, 44f, t.ink, HAND, align = L); text("Nombre del sitio", 100f, 474f, 620f, 120f, 82f, t.vivid(t.paper), SCR, bold = true, align = L)
        circle(765f, 425f, 150f, t.ink); icon("i-airplane-tilt", 840f, 500f, 86f, 1500, 1500, t.on(t.ink))
    },
    DesignTemplate("postal-reverso", "Reverso de postal", DesignCategory.CARD, PW, PH, "postal escribir direccion sello detras carta mensaje", "Mar") {
        back(t.paper); rect(560f, 60f, 3f, h - 120f, t.ink); text("Querida familia:\naquí va lo que quieras contar. Con dos o tres frases basta.", 50f, 60f, 470f, 460f, 38f, t.ink, HAND, align = L, line = 1.4f); text("Un abrazo", 50f, 540f, 470f, 70f, 48f, t.ink, SCR, align = L)
        shape(ROUND, 800f, 50f, 150f, 185f, t.soft); icon("i-paper-plane-tilt", 875f, 142f, 95f, 1500, 1500, t.ink)
        listOf("Nombre", "Calle y número", "Código y ciudad", "País").forEachIndexed { n, s -> text(s, 610f, 300f + n * 75f, 335f, 55f, 34f, t.ink, align = L); rect(610f, 358f + n * 75f, 335f, 2f, t.ink) }
    },
    DesignTemplate("postal-navidad", "Felices fiestas", DesignCategory.CARD, PW, PH, "postal navidad invierno nieve arbol deseos familia", "Bosque") {
        back(t.ink, t.deep); motif(DesignMotif.STARS, t.soft, 0.35f, 0.3f); art("p-evergreen-tree", 40f, 235f, 280f, 1125, 1500); art("p-evergreen-tree", 745f, 330f, 210f, 1125, 1500); shape(OVAL, -150f, 560f, 1300f, 300f, t.paper); art("p-snowman", 640f, 415f, 150f, 1378, 1500)
        shape(ROUND, 300f, 60f, 430f, 330f, t.paper); fx(DesignLook.SOFT); text("Felices\nfiestas", 325f, 75f, 380f, 220f, 88f, t.ink, SCR, bold = true, line = 1.1f); text("y un año lleno de calma", 325f, 305f, 380f, 60f, 32f, t.ink, GEO, italic = true)
    },
    DesignTemplate("postal-amor", "Te quiero", DesignCategory.CARD, PW, PH, "postal san valentin amor pareja aniversario corazon", "Dulce") {
        back(t.soft); motif(DesignMotif.HEARTS, t.paper, 0.6f, 0.3f); shape(DesignShape.HEART, 235f, 100f, 530f, 503f, t.ink); fx(DesignLook.SOFT); val on = t.on(t.ink)
        text("Te quiero", 300f, 240f, 400f, 130f, 92f, on, SCR, bold = true); text("más que ayer", 360f, 375f, 280f, 60f, 38f, on, HAND)
    },
    // Invitaciones
    DesignTemplate("invita-arco", "Cumple con arco", DesignCategory.INVITATION, 1500, 2100, "cumpleanos fiesta adultos treinta cuarenta cincuenta aniversario elegante", "Tierra") {
        back(t.soft); shape(DesignShape.ARCH, 90f, 90f, 820f, 1310f, t.paper); bow("¡LO CELEBRAMOS!", 500f, 500f, 325f, 62f, t.ink, FUT, degrees = 160f, bold = true, spacing = 0.12f)
        text("40", 320f, 300f, 360f, 320f, 280f, t.vivid(t.paper), DID, bold = true); text("Nombre", 170f, 650f, 660f, 160f, 116f, t.ink, SCR); rect(420f, 830f, 160f, 5f, t.strong); text("Sábado 00 de mes", 170f, 865f, 660f, 75f, 54f, t.ink, FUT, bold = true); text("a las 21:00", 170f, 945f, 660f, 60f, 44f, t.ink, FUT); text("Lugar y dirección", 170f, 1030f, 660f, 60f, 42f, t.ink, FUT); text("Confirma antes del día 00", 170f, 1200f, 660f, 60f, 42f, t.ink, FUT, italic = true)
    },
    DesignTemplate("invita-barbacoa", "Barbacoa", DesignCategory.INVITATION, 1500, 2100, "comida amigos verano jardin parrilla merienda campo", "Verano") {
        back(t.paper); motif(DesignMotif.GINGHAM, t.mid, 0.45f, 0.5f); circle(110f, 90f, 780f, t.ink); val on = t.on(t.ink); bow("NOS VAMOS DE", 500f, 480f, 315f, 74f, on, MAR, degrees = 150f, bold = true, spacing = 0.05f); art("p-fire", 415f, 260f, 170f, 1125, 1500); text("Barbacoa", 175f, 500f, 650f, 150f, 124f, on, MAR, bold = true); art("p-hamburger", 420f, 670f, 160f, 1500, 1209)
        shape(ROUND, 80f, 920f, 840f, 400f, t.paper); fx(DesignLook.SOFT); text("Domingo 00, a las 14:00", 120f, 950f, 760f, 80f, 58f, t.ink, bold = true); text("En casa de Nombre", 120f, 1040f, 760f, 65f, 46f, t.ink); text("Trae algo de beber y ropa cómoda", 120f, 1120f, 760f, 60f, 42f, t.ink); text("Avisa si vienes: 000 000 000", 120f, 1220f, 760f, 60f, 42f, t.ink, bold = true)
    },
    DesignTemplate("invita-apertura", "Inauguración", DesignCategory.INVITATION, 1500, 2100, "apertura inaugurar local tienda estudio negocio brindis abrimos", "Elegante") {
        back(t.ink); val on = t.on(t.ink); frame(45f, 4f, t.vivid(t.ink)); text("ABRIMOS", 110f, 150f, 780f, 170f, 138f, on, DID, spacing = 0.12f); text("LAS PUERTAS", 110f, 325f, 780f, 90f, 66f, on, DID, spacing = 0.2f); icon("i-champagne", 500f, 610f, 290f, 1000, 1500, t.vivid(t.ink))
        text("Nombre del local", 110f, 810f, 780f, 130f, 92f, on, SCR); text("te invita a brindar", 110f, 945f, 780f, 60f, 44f, on, GEO, italic = true); rect(420f, 1035f, 160f, 4f, t.vivid(t.ink)); text("Viernes 00 · 19:30", 110f, 1070f, 780f, 75f, 54f, on, GEO, bold = true); text("Dirección", 110f, 1155f, 780f, 60f, 44f, on, GEO)
    },
    DesignTemplate("invita-comunion", "Primera comunión", DesignCategory.INVITATION, 1500, 2100, "ceremonia iglesia paloma celebracion religiosa confirmacion", "Mar") {
        back(t.paper); shape(OVAL, 100f, 70f, 800f, 800f, t.soft, alpha = 0.7f); bow("MI PRIMERA COMUNIÓN", 500f, 480f, 330f, 58f, t.ink, COP, degrees = 185f, bold = true, spacing = 0.08f); art("p-dove", 345f, 285f, 310f, 1500, 1500); text("Nombre", 200f, 620f, 600f, 160f, 116f, t.ink, SCR)
        text("Domingo 00 de mayo", 110f, 920f, 780f, 75f, 54f, t.ink, GEO, bold = true); text("a las 12:00, en la iglesia de…", 110f, 1000f, 780f, 65f, 44f, t.ink, GEO); rect(420f, 1090f, 160f, 4f, t.strong); text("Después comeremos en…", 110f, 1120f, 780f, 65f, 44f, t.ink, GEO, italic = true); text("Dirección", 110f, 1190f, 780f, 60f, 42f, t.ink, GEO)
    },
    // Carteles
    DesignTemplate("clases", "Clases particulares", DesignCategory.POSTER, A4W, A4H, "profesor academia ingles matematicas apoyo estudiar anuncio telefono recortar", "Bosque") {
        back(t.paper); shape(DesignShape.RECT, 0f, 0f, 1000f, 520f, t.ink); val on = t.on(t.ink); text("Clases\nparticulares", 70f, 80f, 600f, 330f, 100f, on, CHA, bold = true, align = L, line = 1.1f); icon("i-graduation-cap", 805f, 250f, 270f, 1500, 1313, t.vivid(t.ink))
        listOf("Matemáticas, física y química", "De primaria a bachillerato", "En persona o por vídeo").forEachIndexed { n, s -> icon("i-check-circle", 115f, 625f + n * 105f, 66f, 1500, 1500, t.strong); text(s, 175f, 590f + n * 105f, 755f, 70f, 50f, t.ink, align = L) }
        text("00 € la hora · Primera clase gratis", 70f, 930f, 860f, 75f, 50f, t.ink, bold = true)
        // Las tiras para recortar.
        rect(0f, 1050f, 1000f, 4f, t.ink); for (n in 0..4) { if (n > 0) rect(n * 200f - 2f, 1050f, 4f, h - 1050f, t.ink); text("Nombre\n000 00\n00 00", 32f + n * 200f - if (n == 4) 2f else 0f, 1095f, 138f, 200f, 32f, t.ink, line = 1.4f) }
    },
    DesignTemplate("rebajas", "Rebajas", DesignCategory.POSTER, A4W, A4H, "oferta tienda descuento liquidacion escaparate temporada", "Fiesta") {
        back(t.soft); motif(DesignMotif.RAYS, t.paper, 0.6f, 0.4f); shape(DesignShape.BURST, 60f, 250f, 880f, 880f, t.ink); val on = t.on(t.ink); text("Hasta", 330f, 430f, 340f, 90f, 72f, on, FUT); text("−50 %", 220f, 520f, 560f, 250f, 190f, on, FUT, bold = true); text("en toda la tienda", 270f, 780f, 460f, 80f, 52f, on, FUT)
        shape(ROUND, 60f, 60f, 880f, 190f, t.ink); text("REBAJAS", 100f, 75f, 800f, 160f, 138f, on, FUT, bold = true, spacing = 0.08f); shape(ROUND, 60f, 1170f, 880f, 180f, t.paper); text("Del 00 al 00 de mes", 100f, 1185f, 800f, 80f, 58f, t.ink, FUT, bold = true); text("Dirección de la tienda", 100f, 1268f, 800f, 62f, 44f, t.ink, FUT)
    },
    DesignTemplate("torneo", "Torneo", DesignCategory.POSTER, A4W, A4H, "futbol baloncesto deporte campeonato liga equipos partido inscripcion", "Noche") {
        back(t.ink, t.deep); val on = t.on(t.ink, t.deep); circle(130f, 120f, 740f, t.soft); circle(160f, 150f, 680f, t.ink); bow("GRAN TORNEO", 500f, 490f, 270f, 92f, t.on(t.ink), COP, degrees = 170f, bold = true, spacing = 0.06f); bow("TROFEO PARA EL EQUIPO GANADOR", 500f, 490f, 280f, 46f, t.on(t.ink), COP, degrees = 165f, up = false, spacing = 0.05f); art("p-soccer-ball", 350f, 340f, 300f, 1500, 1500)
        text("Fútbol sala", 60f, 905f, 880f, 140f, 112f, on, FUT, bold = true); text("Sábado 00 · Desde las 9:00", 60f, 1050f, 880f, 75f, 54f, on, FUT); text("Polideportivo municipal", 60f, 1130f, 880f, 65f, 46f, on, FUT); shape(ROUND, 160f, 1235f, 680f, 110f, t.soft); text("Inscribe a tu equipo: 000 000 000", 190f, 1250f, 620f, 80f, 42f, t.ink, bold = true)
    },
    DesignTemplate("aviso-vecinos", "Aviso a vecinos", DesignCategory.POSTER, A4W, A4H, "comunidad portal corte agua obras ascensor reunion junta escalera", "Mar") {
        back(t.paper); frame(40f, 12f, t.ink); shape(DesignShape.TRIANGLE, 390f, 110f, 220f, 200f, t.ink); text("!", 440f, 165f, 120f, 145f, 118f, t.on(t.ink), bold = true); text("AVISO", 110f, 335f, 780f, 170f, 142f, t.ink, FUT, bold = true, spacing = 0.12f); shape(ROUND, 110f, 530f, 780f, 130f, t.ink); text("El día 00, de 9:00 a 14:00", 140f, 548f, 720f, 90f, 56f, t.on(t.ink), bold = true)
        text("Habrá un corte de agua en todo el edificio por una reparación. Deja los grifos cerrados y guarda algo de agua.", 110f, 710f, 780f, 380f, 56f, t.ink, line = 1.35f); rect(110f, 1130f, 780f, 4f, t.ink); text("Perdona las molestias", 110f, 1160f, 780f, 65f, 48f, t.ink, TYP); text("La administración · 000 000 000", 110f, 1235f, 780f, 60f, 44f, t.ink, TYP)
    },
)
