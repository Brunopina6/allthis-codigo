package com.allthis.ios.data

// Estudio de diseño, entrega 5 del catálogo: plantillas propias con fondos, dibujos, formas y efectos. Los dibujos son los de «Elementos»
// (docs/IOS_CATALOGO_CREATIVO.md). Donde el fondo lleva motivo, el texto va sobre una placa: así se lee con cualquier combinación.

private const val A4W = 2480; private const val A4H = 3508
private val L = DesignAlign.LEFT
private val ROUND = DesignShape.ROUND; private val OVAL = DesignShape.ELLIPSE
private val FUT = DesignFont.FUTURA; private val GEO = DesignFont.GEORGIA; private val HAND = DesignFont.HAND; private val SCR = DesignFont.SCRIPT; private val MAR = DesignFont.MARKER

/** Foto con su papel blanco alrededor, como una instantánea. */
private fun Sheet.print(x: Float, y: Float, w: Float, h: Float, turn: Float) { rect(x, y, w, h, 0xFFFFFFFF, turn = turn); fx(DesignLook.SOFT); photo(x + w * 0.06f, y + w * 0.06f, w * 0.88f, h - w * 0.12f, turn = turn) }

internal val artTemplates: List<DesignTemplate> = listOf(
    DesignTemplate("noche-verano", "Noche de verano", DesignCategory.POSTER, A4W, A4H, "cine aire libre concierto terraza verbena estrellas fiesta", "Noche") {
        back(t.ink, t.deep); motif(DesignMotif.STARS, t.soft, 0.45f, 0.35f); shape(DesignShape.MOON, 640f, 90f, 230f, 245f, t.soft); fx(DesignLook.GLOW)
        shape(DesignShape.ARCH, 110f, 400f, 780f, 900f, t.paper); text("Noche\nde verano", 170f, 610f, 660f, 260f, 118f, t.ink, GEO, bold = true, line = 1.05f)
        rect(420f, 905f, 160f, 8f, t.strong); text("Día y hora", 180f, 945f, 640f, 70f, 50f, t.ink, bold = true); text("Lugar", 180f, 1030f, 640f, 60f, 42f, t.ink); text("Entrada libre", 180f, 1150f, 640f, 60f, 38f, t.ink, italic = true)
    },
    DesignTemplate("taller", "Taller creativo", DesignCategory.POSTER, A4W, A4H, "pintura manualidades curso clase arte dibujo ceramica infantil", "Verano") {
        back(t.paper); motif(DesignMotif.CONFETTI, t.strong, 0.45f, 0.45f); shape(DesignShape.BLOB1, 90f, 110f, 820f, 700f, t.soft); art("p-artist-palette", 230f, 200f, 540f, 1500, 1393); fx(DesignLook.STICKER)
        shape(ROUND, 70f, 830f, 860f, 500f, t.ink); val on = t.on(t.ink)
        text("Taller de pintura", 120f, 865f, 760f, 130f, 92f, on, MAR, bold = true); text("No hace falta saber. Trae ganas de mancharte.", 140f, 1010f, 720f, 110f, 42f, on, line = 1.2f); text("Día · Hora · Lugar", 140f, 1150f, 720f, 60f, 44f, on, bold = true); text("Apúntate en el 600 000 000", 140f, 1225f, 720f, 60f, 38f, on)
    },
    DesignTemplate("carrera", "Carrera popular", DesignCategory.POSTER, A4W, A4H, "correr deporte maraton solidaria atletismo running dorsal", "Mar") {
        back(t.soft); motif(DesignMotif.RAYS, t.paper, 0.55f, 0.5f); art("d-running", 90f, 330f, 820f, 1500, 993, t.strong, t.ink)
        rect(0f, 0f, 1000f, 290f, t.ink); text("CARRERA POPULAR", 60f, 50f, 880f, 120f, 86f, t.on(t.ink), FUT, bold = true); text("5 y 10 kilómetros", 60f, 180f, 880f, 70f, 48f, t.on(t.ink))
        rect(0f, 940f, 1000f, 474f, t.paper); text("Domingo 00", 60f, 975f, 880f, 130f, 104f, t.ink, FUT, bold = true); text("Salida a las 10:00, en la plaza", 60f, 1115f, 880f, 65f, 44f, t.ink); shape(ROUND, 200f, 1215f, 600f, 110f, t.ink); text("Recoge tu dorsal", 230f, 1230f, 540f, 80f, 50f, t.on(t.ink), bold = true)
    },
    DesignTemplate("mercado", "Mercado de comida", DesignCategory.POSTER, A4W, A4H, "gastronomia feria tapas puestos comer cocina calle foodtruck", "Fiesta") {
        back(t.paper); motif(DesignMotif.GINGHAM, t.mid, 0.4f, 0.55f); shape(DesignShape.SCALLOP, 120f, 330f, 760f, 760f, t.ink); val on = t.on(t.ink)
        text("Mercado", 230f, 520f, 540f, 120f, 104f, on, MAR, bold = true); text("de comida", 240f, 645f, 520f, 90f, 72f, on, MAR); text("Día · De 12 a 22 h", 250f, 770f, 500f, 60f, 40f, on); text("Lugar", 280f, 840f, 440f, 56f, 38f, on)
        listOf(Triple("p-pizza", 1331 to 1500, 60f to 60f), Triple("p-taco", 1500 to 1063, 380f to 95f), Triple("p-soft-ice-cream", 1103 to 1500, 740f to 55f), Triple("p-hamburger", 1500 to 1209, 60f to 1130f), Triple("p-french-fries", 1381 to 1500, 395f to 1125f), Triple("p-tropical-drink", 910 to 1500, 745f to 1110f))
            .forEach { (id, m, at) -> val w = 235f * minOf(1f, m.first / m.second.toFloat() * 1.0f + 0.05f); art(id, at.first, at.second, w, m.first, m.second); fx(DesignLook.STICKER) }
    },
    DesignTemplate("bienvenida", "Bienvenida al bebé", DesignCategory.INVITATION, 1500, 2100, "nacimiento bautizo recien nacido baby shower oso nubes", "Dulce") {
        back(t.soft, t.paper); for ((x, y, w) in listOf(Triple(40f, 70f, 260f), Triple(700f, 40f, 250f), Triple(60f, 430f, 190f), Triple(770f, 420f, 180f))) shape(DesignShape.CLOUD, x, y, w, w * 0.62f, t.paper, alpha = 0.9f)
        art("p-teddy-bear", 285f, 130f, 430f, 1494, 1500); fx(DesignLook.SOFT)
        shape(ROUND, 90f, 640f, 820f, 660f, t.paper); fx(DesignLook.SOFT); text("¡Ya está aquí!", 140f, 690f, 720f, 90f, 60f, t.ink, HAND); text("Nombre", 140f, 785f, 720f, 185f, 118f, t.vivid(t.paper), SCR); text("Ven a conocer al bebé", 140f, 985f, 720f, 60f, 42f, t.ink); text("Día y hora", 140f, 1080f, 720f, 60f, 46f, t.ink, bold = true); text("Dirección", 140f, 1150f, 720f, 60f, 40f, t.ink)
    },
    DesignTemplate("fiesta-peques", "Fiesta de peques", DesignCategory.INVITATION, 1500, 2100, "cumpleanos infantil globos tarta confeti regalos ninos", "Fiesta") {
        back(t.soft); motif(DesignMotif.CONFETTI, t.ink, 0.5f, 0.5f)
        art("p-balloon", 60f, 60f, 230f, 1075, 1500, turn = -10f); fx(DesignLook.STICKER); art("p-birthday-cake", 320f, 110f, 360f, 1500, 1499); fx(DesignLook.STICKER); art("p-wrapped-gift", 720f, 100f, 230f, 1393, 1500, turn = 8f); fx(DesignLook.STICKER)
        shape(ROUND, 80f, 520f, 840f, 780f, t.paper); fx(DesignLook.HARD); text("¡Nombre cumple", 130f, 565f, 740f, 100f, 74f, t.ink, MAR, bold = true); text("7", 330f, 670f, 340f, 270f, 250f, t.vivid(t.paper), MAR, bold = true); text("y quiere que vengas!", 130f, 950f, 740f, 80f, 58f, t.ink, MAR); text("Día · Hora · Dirección", 130f, 1070f, 740f, 60f, 44f, t.ink, bold = true); text("Avisa si vienes: 600 000 000", 130f, 1155f, 740f, 60f, 40f, t.ink)
    },
    DesignTemplate("enlace-flores", "Boda con flores", DesignCategory.INVITATION, 1500, 2100, "matrimonio enlace casamos novios ramo romantica", "Dulce") {
        back(t.paper); motif(DesignMotif.PAPER, t.mid, 0.25f, 0.7f); shape(OVAL, 120f, 110f, 760f, 1000f, t.soft, alpha = 0.55f); shape(OVAL, 150f, 145f, 700f, 930f, 0xFFFFFFFF); fx(DesignLook.SOFT); val on = t.ink
        text("NOS CASAMOS", 270f, 330f, 460f, 60f, 38f, on, spacing = 0.2f); text("Nombre\ny Nombre", 210f, 420f, 580f, 290f, 118f, t.vivid(0xFFFFFFFF), SCR, line = 1.1f); rect(440f, 745f, 120f, 4f, on); text("24 de mayo", 260f, 780f, 480f, 70f, 50f, on, GEO); text("a las 12:30", 300f, 855f, 400f, 56f, 38f, on, GEO, italic = true)
        art("p-bouquet", 390f, 985f, 220f, 1500, 1498); shape(DesignShape.LEAF, 255f, 1075f, 150f, 80f, t.mid, turn = 12f); shape(DesignShape.LEAF, 595f, 1075f, 150f, 80f, t.mid, turn = -12f)
        shape(ROUND, 130f, 1230f, 740f, 110f, t.ink); text("Lugar de la celebración", 160f, 1250f, 680f, 70f, 42f, t.on(t.ink), GEO)
    },
    DesignTemplate("animo", "Mucho ánimo", DesignCategory.CARD, 1004, 650, "apoyo cuidate mejorate abrazo girasol amistad", "Verano") {
        back(t.paper); shape(DesignShape.BLOB2, -90f, 340f, 500f, 400f, t.soft); shape(DesignShape.BLOB3, 700f, -120f, 420f, 340f, t.soft); art("p-sunflower", 90f, 130f, 320f, 1182, 1500); fx(DesignLook.SOFT)
        text("Mucho\nánimo", 470f, 190f, 470f, 220f, 98f, t.ink, HAND, bold = true, align = L, line = 1.05f); text("Aquí me tienes para lo que haga falta", 470f, 430f, 470f, 90f, 34f, t.ink, align = L)
    },
    DesignTemplate("visita-motivo", "Visita con motivo", DesignCategory.CARD, 1004, 650, "contacto trabajo negocio tienda artesania profesional", "Bosque") {
        back(t.paper); shape(DesignShape.RECT, 0f, 0f, 340f, h, t.ink); for (n in 0..4) for (m in 0..2) shape(DesignShape.LEAF, 32f + m * 98f, 30f + n * 122f, 82f, 96f, if ((n + m) % 2 == 0) t.mid else t.soft, turn = if ((n + m) % 2 == 0) 0f else 90f)
        text("Tu nombre", 390f, 130f, 560f, 90f, 66f, t.ink, GEO, bold = true, align = L); text("A qué te dedicas", 390f, 225f, 560f, 56f, 34f, t.ink, GEO, italic = true, align = L); rect(390f, 310f, 120f, 6f, t.strong); text("Teléfono", 390f, 350f, 560f, 46f, 30f, t.ink, align = L); text("Correo", 390f, 402f, 560f, 46f, 30f, t.ink, align = L); text("Dirección o página", 390f, 454f, 560f, 46f, 30f, t.ink, align = L)
    },
    DesignTemplate("vale", "Vale regalo", DesignCategory.CARD, 1004, 650, "bono cheque tarjeta regalar descuento tienda sorpresa", "Fiesta") {
        back(t.soft); motif(DesignMotif.DIAGONAL, t.paper, 0.45f, 0.3f); shape(DesignShape.TICKET, 50f, 90f, 900f, 467f, t.ink); fx(DesignLook.SOFT); val on = t.on(t.ink)
        art("p-wrapped-gift", 225f, 215f, 200f, 1393, 1500); text("VALE POR", 455f, 150f, 330f, 60f, 38f, on, FUT, spacing = 0.15f); text("un regalo", 450f, 220f, 340f, 100f, 70f, on, SCR); text("Para: nombre", 455f, 345f, 330f, 50f, 32f, on); text("De: nombre", 455f, 400f, 330f, 50f, 32f, on)
    },
    DesignTemplate("oferta", "Oferta de la semana", DesignCategory.POST, 1080, 1080, "rebajas descuento tienda venta promocion precio", "Fiesta") {
        back(t.soft); motif(DesignMotif.RAYS, t.paper, 0.6f, 0.6f); shape(DesignShape.BURST, 170f, 90f, 660f, 660f, t.ink); fx(DesignLook.SOFT); val on = t.on(t.ink)
        text("SOLO", 380f, 230f, 240f, 60f, 44f, on, FUT, spacing = 0.15f); text("−30 %", 270f, 300f, 460f, 170f, 132f, on, FUT, bold = true); text("esta semana", 320f, 490f, 360f, 60f, 42f, on)
        rect(0f, 800f, 1000f, 200f, t.paper); text("Qué está de oferta", 60f, 820f, 880f, 80f, 58f, t.ink, bold = true); text("Dónde y hasta cuándo", 60f, 905f, 880f, 56f, 36f, t.ink)
    },
    DesignTemplate("cita-dibujo", "Frase con dibujo", DesignCategory.POST, 1080, 1080, "lectura libro reflexion inspiracion pensamiento leer", "Tierra") {
        back(t.paper); motif(DesignMotif.LINEN, t.mid, 0.3f, 0.6f); shape(DesignShape.BLOB1, 380f, 380f, 600f, 560f, t.soft); art("d-reading-side", 380f, 490f, 560f, 1500, 928, t.strong, t.ink)
        shape(ROUND, 60f, 60f, 880f, 310f, 0xFFFFFFFF); fx(DesignLook.SOFT); text("Escribe aquí una frase que se quede", 110f, 90f, 780f, 190f, 68f, t.ink, GEO, italic = true, align = L, line = 1.15f); text("Quién la dijo", 110f, 290f, 780f, 50f, 34f, t.ink, align = L)
    },
    DesignTemplate("menu-dia", "Menú del día", DesignCategory.POST, 1080, 1080, "restaurante bar comida carta platos cocina precio", "Bosque") {
        back(t.ink); motif(DesignMotif.GRAIN, t.soft, 0.18f, 0.5f); val on = t.on(t.ink); shape(ROUND, 60f, 60f, 880f, 880f, t.ink); text("Menú del día", 110f, 100f, 560f, 110f, 80f, on, SCR, align = L); art("p-fork-and-knife-with-plate", 700f, 90f, 200f, 1500, 1233)
        listOf("Primero", "Segundo", "Postre").forEachIndexed { n, s -> val y = 270f + n * 170f; rect(110f, y, 780f, 3f, t.soft); text(s, 110f, y + 18f, 780f, 52f, 34f, on, FUT, bold = true, align = L, spacing = 0.06f); text("Escribe el plato", 110f, y + 76f, 780f, 64f, 46f, on, align = L) }
        shape(ROUND, 560f, 800f, 330f, 100f, t.paper); text("00,00 €", 580f, 815f, 290f, 70f, 54f, t.ink, bold = true); text("Pan y bebida", 110f, 815f, 420f, 60f, 36f, on, align = L)
    },
    DesignTemplate("mascota", "Mi mascota", DesignCategory.POST, 1080, 1080, "perro gato animal adopcion huellas amor peludo", "Dulce") {
        back(t.soft); motif(DesignMotif.HEARTS, t.paper, 0.6f, 0.35f); shape(DesignShape.HEART, 185f, 45f, 630f, 598f, t.paper); fx(DesignLook.SOFT); photo(222f, 80f, 556f, 528f, DesignShape.HEART)
        art("p-paw-prints", 70f, 560f, 150f, 1500, 1359, turn = -15f); art("p-paw-prints", 790f, 90f, 130f, 1500, 1359, turn = 20f)
        shape(DesignShape.RIBBON, 60f, 690f, 880f, 170f, t.ink); text("Nombre", 210f, 710f, 580f, 130f, 96f, t.on(t.ink), MAR, bold = true); shape(ROUND, 160f, 885f, 680f, 80f, t.paper); text("Manda en casa desde 2020", 180f, 895f, 640f, 60f, 36f, t.ink)
    },
    DesignTemplate("faltan-dias", "Faltan pocos días", DesignCategory.STORY, 1080, 1920, "cuenta atras evento viaje espera calendario estreno", "Mar") {
        back(t.ink, t.deep); motif(DesignMotif.RINGS, t.strong, 0.35f, 0.55f); circle(130f, 430f, 740f, t.paper); fx(DesignLook.FLOAT); text("Faltan", 250f, 545f, 500f, 80f, 58f, t.ink); text("10", 220f, 630f, 560f, 330f, 300f, t.vivid(t.paper), FUT, bold = true); text("días", 250f, 975f, 500f, 80f, 58f, t.ink)
        art("p-hourglass-done", 420f, 175f, 160f, 1071, 1500); shape(ROUND, 100f, 1290f, 800f, 240f, t.paper); text("Para qué", 140f, 1310f, 720f, 110f, 76f, t.ink, bold = true); text("Día y lugar", 140f, 1430f, 720f, 66f, 44f, t.ink)
    },
    DesignTemplate("esto-aquello", "¿Esto o aquello?", DesignCategory.STORY, 1080, 1920, "encuesta juego votar elegir pregunta seguidores", "Verano") {
        back(t.soft); rect(0f, 889f, 1000f, 889f, t.ink); motif(DesignMotif.DOTS, t.paper, 0.45f, 0.4f)
        shape(ROUND, 90f, 130f, 820f, 150f, t.paper); text("¿Esto o aquello?", 120f, 150f, 760f, 110f, 78f, t.ink, MAR, bold = true)
        art("p-hot-beverage", 330f, 350f, 330f, 1444, 1500); fx(DesignLook.STICKER); shape(ROUND, 280f, 715f, 440f, 90f, t.paper); text("Café", 300f, 723f, 400f, 74f, 54f, t.ink, bold = true); circle(420f, 809f, 160f, t.paper); fx(DesignLook.SOFT); text("o", 440f, 829f, 120f, 120f, 70f, t.ink, HAND, bold = true)
        art("p-bubble-tea", 325f, 1015f, 350f, 1071, 1500); fx(DesignLook.STICKER); shape(ROUND, 280f, 1535f, 440f, 90f, t.paper); text("Té", 300f, 1543f, 400f, 74f, 54f, t.ink, bold = true)
    },
    DesignTemplate("diario-viaje", "Diario de viaje", DesignCategory.STORY, 1080, 1920, "vacaciones fotos playa ciudad avion escapada recuerdo", "Tierra") {
        back(t.soft); motif(DesignMotif.PAPER, t.mid, 0.5f, 0.7f); print(90f, 330f, 620f, 640f, -5f); print(330f, 880f, 580f, 560f, 4f)
        art("p-airplane", 700f, 380f, 210f, 1500, 1500, turn = 12f); fx(DesignLook.STICKER); art("p-round-pushpin", 130f, 1090f, 130f, 852, 1500); fx(DesignLook.STICKER)
        shape(ROUND, 70f, 110f, 860f, 170f, t.ink); text("Ciudad, país", 110f, 130f, 780f, 130f, 88f, t.on(t.ink), SCR); shape(ROUND, 70f, 1510f, 860f, 130f, t.paper); text("Lo mejor del día, en una línea", 100f, 1535f, 800f, 80f, 42f, t.ink, HAND, bold = true)
    },
    DesignTemplate("recuerdos", "Recuerdos", DesignCategory.COLLAGE, 1080, 1080, "album fotos amistad familia instantanea corcho", "Tierra") {
        back(t.mid); motif(DesignMotif.PAPER, t.ink, 0.5f, 0.6f); print(50f, 60f, 400f, 400f, -6f); print(530f, 50f, 400f, 400f, 5f); print(70f, 480f, 380f, 380f, 4f); print(540f, 470f, 390f, 390f, -4f)
        art("p-pushpin", 225f, 35f, 80f, 1494, 1500); art("p-pushpin", 700f, 25f, 80f, 1494, 1500); art("p-pushpin", 245f, 450f, 80f, 1494, 1500); art("p-pushpin", 700f, 440f, 80f, 1494, 1500)
        shape(ROUND, 250f, 875f, 500f, 90f, t.paper); text("Aquel verano", 270f, 885f, 460f, 70f, 50f, t.ink, HAND, bold = true)
    },
    DesignTemplate("fotos-formas", "Fotos con formas", DesignCategory.COLLAGE, 1080, 1350, "album corazon arco nube original marcos moderno", "Dulce") {
        back(t.paper); circle(560f, 330f, 520f, t.soft, alpha = 0.6f); photo(60f, 60f, 420f, 560f, DesignShape.ARCH); photo(530f, 60f, 410f, 390f, DesignShape.HEART); photo(520f, 490f, 430f, 430f, DesignShape.SCALLOP); photo(60f, 660f, 420f, 420f, DesignShape.FLOWER)
        shape(DesignShape.SPARK, 480f, 440f, 70f, 70f, t.strong); shape(DesignShape.SPARK, 890f, 930f, 60f, 60f, t.mid); shape(ROUND, 520f, 1000f, 430f, 150f, t.ink); text("Tú y yo", 550f, 1015f, 370f, 120f, 84f, t.on(t.ink), SCR)
    },
    DesignTemplate("idea", "Presentar una idea", DesignCategory.SLIDES, 1920, 1080, "diapositivas proyecto equipo propuesta startup emprender ilustrada", "Mar", listOf(
        { back(t.paper); shape(DesignShape.BLOB1, 520f, 60f, 460f, 440f, t.soft); art("d-sitting-reading", 560f, 125f, 390f, 1500, 1188, t.strong, t.ink); text("El problema", 60f, 90f, 440f, 80f, 54f, t.ink, bold = true, align = L); text("Cuéntalo como se lo contarías a alguien en la cola del pan: qué pasa, a quién y cada cuánto.", 60f, 195f, 430f, 230f, 28f, t.ink, align = L, line = 1.35f, top = true) },
        { back(t.paper); text("Cómo funciona", 60f, 50f, 880f, 74f, 48f, t.ink, bold = true)
            listOf("p-light-bulb" to (931 to 1500), "p-puzzle-piece" to (1500 to 1500), "p-rocket" to (1500 to 1479)).forEachIndexed { n, (id, m) -> val x = 60f + n * 305f; shape(ROUND, x, 150f, 270f, 350f, 0xFFFFFFFF); fx(DesignLook.SOFT); val w = 110f * minOf(1f, m.first / m.second.toFloat()); art(id, x + 135f - w / 2, 175f, w, m.first, m.second); text("${n + 1}. Un paso", x + 20f, 305f, 230f, 50f, 30f, t.ink, bold = true); text("Qué hace la persona aquí", x + 20f, 365f, 230f, 100f, 24f, t.ink, line = 1.25f, top = true) } },
        { back(t.ink, t.deep, 0f); val on = t.on(t.ink, t.deep); text("Lo que pedimos", 60f, 90f, 480f, 80f, 50f, on, bold = true, align = L); text("Una petición concreta: tiempo, dinero o ayuda, y para cuándo.", 60f, 190f, 480f, 150f, 30f, on, align = L, line = 1.3f, top = true); text("Nombre · Teléfono · Correo", 60f, 430f, 480f, 50f, 24f, on, align = L); circle(590f, 90f, 380f, t.paper); art("d-levitate", 620f, 190f, 320f, 1500, 827, t.strong, t.ink) },
    )) {
        back(t.soft); motif(DesignMotif.BLOBS, t.paper, 0.6f, 0.5f); shape(ROUND, 60f, 110f, 490f, 340f, t.ink); val on = t.on(t.ink); text("Mi idea", 95f, 145f, 420f, 110f, 80f, on, bold = true, align = L); text("Qué es, en una sola frase", 95f, 265f, 420f, 90f, 32f, on, align = L, top = true); text("Nombre · Fecha", 95f, 380f, 420f, 44f, 22f, on, align = L); circle(585f, 95f, 370f, t.paper); art("d-unboxing", 620f, 165f, 300f, 1500, 1171, t.strong, t.ink)
    },
    DesignTemplate("diploma", "Diploma", DesignCategory.DOCUMENT, A4H, A4W, "certificado premio reconocimiento curso colegio logro", "Elegante") {
        back(t.paper); motif(DesignMotif.PAPER, t.soft, 0.4f, 0.8f); frame(35f, 8f, t.ink); frame(52f, 2f, t.strong); shape(ROUND, 80f, 80f, 840f, 547f, t.paper)
        text("DIPLOMA", 150f, 100f, 700f, 90f, 68f, t.ink, GEO, bold = true, spacing = 0.2f); text("se entrega a", 200f, 198f, 600f, 44f, 26f, t.ink, GEO, italic = true); text("Nombre y apellido", 130f, 250f, 740f, 110f, 74f, t.vivid(t.paper), SCR); rect(250f, 365f, 500f, 2f, t.ink); text("por haber conseguido algo que merece quedar escrito", 170f, 380f, 660f, 80f, 26f, t.ink, GEO, line = 1.25f)
        art("p-trophy", 450f, 480f, 100f, 1235, 1500); rect(130f, 575f, 250f, 2f, t.ink); text("Fecha", 130f, 582f, 250f, 38f, 20f, t.ink); rect(620f, 575f, 250f, 2f, t.ink); text("Firma", 620f, 582f, 250f, 38f, 20f, t.ink)
    },
    DesignTemplate("semana", "Semana a la vista", DesignCategory.DOCUMENT, A4W, A4H, "planificador horario agenda organizar tareas imprimir calendario", "Dulce") {
        back(t.soft); motif(DesignMotif.DOTS, t.paper, 0.6f, 0.25f); shape(ROUND, 60f, 60f, 880f, 150f, t.ink); text("Mi semana", 100f, 75f, 560f, 120f, 84f, t.on(t.ink), SCR, align = L); text("Del 00 al 00", 660f, 105f, 240f, 60f, 32f, t.on(t.ink))
        listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Fin de semana").forEachIndexed { n, s -> val x = 60f + (n % 2) * 450f; val y = 240f + (n / 2) * 285f; shape(ROUND, x, y, 430f, 265f, t.paper); text(s, x + 25f, y + 16f, 380f, 50f, 34f, t.ink, bold = true, align = L); for (k in 0..2) { shape(DesignShape.FRAME, x + 25f, y + 92f + k * 55f, 26f, 26f, t.ink); rect(x + 65f, y + 116f + k * 55f, 335f, 2f, t.ink, alpha = 0.45f) } }
        shape(ROUND, 60f, 1100f, 880f, 250f, t.paper); text("No se me puede olvidar", 90f, 1118f, 820f, 50f, 34f, t.ink, bold = true, align = L); for (k in 0..2) rect(90f, 1220f + k * 45f, 820f, 2f, t.ink, alpha = 0.45f)
    },
)
