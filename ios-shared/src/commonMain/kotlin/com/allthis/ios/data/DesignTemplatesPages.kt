package com.allthis.ios.data

// Estudio de diseño, entrega D4: plantillas propias de varias páginas. Las presentaciones miden 1920 × 1080 (alto 562 en las medidas de
// la hoja) y los documentos son A4 a 300 píxeles por pulgada (alto 1414; una letra de 20 son 12 puntos impresos).

private const val SW = 1920; private const val SH = 1080
private const val A4W = 2480; private const val A4H = 3508
private val L = DesignAlign.LEFT; private val C = DesignAlign.CENTER
private val ROUND = DesignShape.ROUND; private val OVAL = DesignShape.ELLIPSE

/** Título de una diapositiva, con su raya. */
private fun Sheet.head(s: String, font: DesignFont = DesignFont.AVENIR) { rect(60f, 58f, 46f, 7f, t.strong); text(s, 60f, 76f, 880f, 62f, 40f, t.ink, font, bold = true, align = L) }

/** Lista de puntos: cada uno es un texto suelto, para poder quitarlo o moverlo. */
private fun Sheet.points(x: Float, y: Float, w: Float, step: Float, size: Float, vararg s: String) = s.forEachIndexed { n, it -> circle(x, y + n * step + step * 0.32f, 12f, t.strong); text(it, x + 32f, y + n * step, w - 32f, step * 0.86f, size, t.ink, align = L) }

/** Encabezado de una hoja de documento. */
private fun Sheet.top(s: String) { text(s, 90f, 62f, 820f, 32f, 19f, t.ink, align = L); rect(90f, 100f, 820f, 2f, t.strong) }
private fun Sheet.section(s: String, y: Float) = text(s, 90f, y, 820f, 46f, 30f, t.ink, bold = true, align = L)
private fun Sheet.body(s: String, y: Float, h: Float, x: Float = 90f, w: Float = 820f) = text(s, x, y, w, h, 20f, t.ink, align = L, line = 1.4f, top = true)

private const val FILLER = "Escribe aquí este apartado. Una idea por párrafo y frases cortas: quien lo lea lo agradecerá."

internal val pagedTemplates: List<DesignTemplate> = listOf(
    DesignTemplate("propuesta", "Propuesta", DesignCategory.SLIDES, SW, SH, "diapositivas proyecto negocio cliente plan presupuesto trabajo idea", "Mar", listOf(
        { head("El problema"); points(60f, 180f, 480f, 105f, 26f, "Qué está pasando hoy", "A quién le afecta y cuánto", "Por qué merece la pena arreglarlo"); photo(590f, 170f, 350f, 330f, ROUND) },
        { head("Lo que proponemos")
            listOf("Primero" to t.ink, "Después" to t.soft, "Al final" to t.ink).forEachIndexed { n, (s, c) -> val x = 60f + n * 300f; shape(ROUND, x, 180f, 280f, 300f, c); text(s, x + 24f, 205f, 232f, 50f, 32f, t.on(c), bold = true, align = L); text("Qué se hace en esta parte y qué queda terminado.", x + 24f, 275f, 232f, 170f, 23f, t.on(c), align = L, top = true) } },
        { head("Plazos y coste"); rect(60f, 290f, 880f, 6f, t.strong)
            listOf("Semana 1", "Semana 3", "Semana 6").forEachIndexed { n, s -> val x = 60f + n * 300f; circle(x + 128f, 281f, 24f, t.ink); text(s, x, 215f, 280f, 50f, 28f, t.ink, bold = true); text("Qué se entrega", x, 325f, 280f, 45f, 23f, t.ink) }
            text("Coste total: escribe la cifra", 60f, 425f, 880f, 60f, 34f, t.ink, bold = true) },
        { back(t.ink); val on = t.on(t.ink); text("¿Empezamos?", 60f, 170f, 880f, 120f, 84f, on, bold = true, align = L); text("Tu nombre · Teléfono · Correo", 60f, 320f, 880f, 50f, 28f, on, align = L) },
    )) {
        back(t.ink, t.deep, 0f); val on = t.on(t.ink, t.deep); photo(600f, 0f, 400f, h)
        text("Nombre de la propuesta", 60f, 150f, 500f, 170f, 62f, on, bold = true, align = L, line = 1.05f); text("Para quién es, en una línea", 60f, 345f, 500f, 45f, 26f, on, align = L); text("Fecha", 60f, 455f, 500f, 40f, 22f, on, align = L)
    },
    DesignTemplate("clase", "Trabajo de clase", DesignCategory.SLIDES, SW, SH, "diapositivas colegio instituto universidad exposicion estudio escuela tema", "Verano", listOf(
        { head("De qué voy a hablar", DesignFont.GEORGIA); listOf("Qué es", "Cómo empezó", "Por qué importa", "Lo que he aprendido").forEachIndexed { n, s -> val y = 170f + n * 88f; circle(60f, y, 62f, t.ink); text("${n + 1}", 66f, y + 8f, 50f, 46f, 32f, t.on(t.ink), DesignFont.GEORGIA, bold = true); text(s, 150f, y + 6f, 790f, 50f, 32f, t.ink, align = L) } },
        { photo(0f, 0f, 460f, h); text("Qué es", 510f, 70f, 430f, 70f, 46f, t.ink, DesignFont.GEORGIA, bold = true, align = L); text("Explícalo con tus palabras, como se lo contarías a alguien que no sabe nada del tema.", 510f, 165f, 430f, 230f, 28f, t.ink, align = L, line = 1.3f, top = true); text("De dónde sale la imagen", 510f, 470f, 430f, 36f, 18f, t.ink, italic = true, align = L) },
        { back(t.soft); val on = t.on(t.soft); text("Un dato que sorprende", 60f, 80f, 880f, 50f, 30f, on); text("000", 60f, 150f, 880f, 220f, 190f, on, DesignFont.GEORGIA, bold = true); text("Qué significa ese número y de dónde sale", 110f, 400f, 780f, 60f, 28f, on) },
        { head("Lo que he aprendido", DesignFont.GEORGIA); points(60f, 180f, 880f, 82f, 28f, "Primera conclusión", "Segunda conclusión", "Una pregunta que me queda"); text("Fuentes: libros y páginas que he usado", 60f, 470f, 880f, 40f, 20f, t.ink, italic = true, align = L) },
    )) {
        back(t.paper); circle(680f, -140f, 520f, t.soft); circle(820f, 330f, 300f, t.mid)
        text("Título del trabajo", 60f, 160f, 600f, 180f, 74f, t.ink, DesignFont.GEORGIA, bold = true, align = L, line = 1.05f); text("Tu nombre · Curso · Asignatura", 60f, 370f, 600f, 45f, 26f, t.ink, align = L)
    },
    DesignTemplate("viaje", "Fotos de un viaje", DesignCategory.SLIDES, SW, SH, "diapositivas album recuerdos vacaciones familia imagenes fotos", "Bosque", listOf(
        { photo(30f, 30f, 610f, 502f); photo(660f, 30f, 310f, 241f); photo(660f, 291f, 310f, 241f) },
        { photo(60f, 60f, 420f, 442f, ROUND); text("Un día para recordar", 530f, 130f, 410f, 130f, 48f, t.ink, DesignFont.BASKERVILLE, bold = true, align = L, line = 1.05f); text("Dónde fue, quién estaba y qué pasó.", 530f, 290f, 410f, 130f, 27f, t.ink, DesignFont.BASKERVILLE, align = L, line = 1.3f, top = true) },
        { listOf(30f, 350f, 670f).forEach { photo(it, 30f, 300f, 400f) }; text("Lo que comimos, lo que vimos y lo que reímos", 60f, 455f, 880f, 60f, 30f, t.ink, DesignFont.BASKERVILLE, italic = true) },
        { back(t.ink); val on = t.on(t.ink); photo(330f, 60f, 340f, 340f, OVAL); text("Hasta la próxima", 60f, 425f, 880f, 90f, 54f, on, DesignFont.SCRIPT, bold = true) },
    )) {
        photo(0f, 0f, 1000f, h); rect(0f, 370f, 1000f, h - 370f, t.ink, alpha = 0.9f)
        text("Lugar", 60f, 382f, 880f, 100f, 74f, t.on(t.ink), DesignFont.BASKERVILLE, bold = true, align = L); text("Mes y año", 60f, 484f, 880f, 42f, 26f, t.on(t.ink), align = L)
    },
    DesignTemplate("avance", "Cómo va el proyecto", DesignCategory.SLIDES, SW, SH, "diapositivas reunion equipo resultados seguimiento estado resumen semana trabajo", "Elegante", listOf(
        { head("En tres cifras"); listOf("Hecho", "En marcha", "Pendiente").forEachIndexed { n, s -> val x = 60f + n * 300f; rect(x, 190f, 280f, 260f, t.soft); text("00", x + 15f, 215f, 250f, 130f, 100f, t.on(t.soft), DesignFont.FUTURA, bold = true); text(s, x + 15f, 365f, 250f, 50f, 28f, t.on(t.soft)) } },
        { head("Hecho y siguiente"); rect(499f, 175f, 2f, 320f, t.strong); text("Hecho", 60f, 170f, 410f, 45f, 28f, t.ink, bold = true, align = L); points(60f, 230f, 410f, 82f, 24f, "Tarea terminada", "Tarea terminada", "Tarea terminada"); text("Siguiente", 540f, 170f, 400f, 45f, 28f, t.ink, bold = true, align = L); points(540f, 230f, 400f, 82f, 24f, "Tarea y quién la lleva", "Tarea y quién la lleva", "Tarea y quién la lleva") },
        { head("Lo que hay que decidir"); shape(ROUND, 60f, 180f, 880f, 180f, t.ink); text("Escribe la pregunta, para que se pueda contestar con sí o no", 100f, 205f, 800f, 130f, 36f, t.on(t.ink), bold = true); text("Antes de qué fecha y quién decide", 60f, 395f, 880f, 60f, 26f, t.ink) },
    )) {
        rect(0f, 0f, 24f, h, t.strong); text("Nombre del proyecto", 90f, 150f, 820f, 170f, 78f, t.ink, bold = true, align = L, line = 1.05f); text("Cómo va, a día de hoy", 90f, 345f, 820f, 50f, 30f, t.ink, align = L); text("Fecha y equipo", 90f, 460f, 820f, 40f, 22f, t.ink, align = L)
    },

    DesignTemplate("informe", "Informe", DesignCategory.DOCUMENT, A4W, A4H, "a4 memoria trabajo estudio escrito dossier texto hojas", "Mar", listOf(
        { top("Título del informe"); section("Resumen", 150f); body(FILLER, 205f, 150f); section("Punto de partida", 400f); body(FILLER, 455f, 150f); photo(90f, 650f, 820f, 440f); text("Qué se ve en la imagen", 90f, 1102f, 820f, 32f, 18f, t.ink, italic = true, align = L); body(FILLER, 1160f, 160f) },
        { top("Título del informe"); section("Qué se ha encontrado", 150f)
            listOf("Primer resultado", "Segundo resultado", "Tercer resultado").forEachIndexed { n, s -> val y = 230f + n * 230f; rect(90f, y, 8f, 190f, t.strong); text(s, 125f, y, 785f, 40f, 25f, t.ink, bold = true, align = L); body(FILLER, y + 50f, 135f, 125f, 785f) }
            section("Conclusión", 960f); body(FILLER, 1015f, 150f) },
    )) {
        rect(0f, 0f, 1000f, 520f, t.ink, t.strong); photo(90f, 420f, 820f, 480f); text("Título del informe", 90f, 940f, 820f, 170f, 74f, t.ink, bold = true, align = L, line = 1.05f)
        text("De qué trata, en una o dos líneas", 90f, 1125f, 820f, 60f, 28f, t.ink, align = L); text("Autoría · Fecha", 90f, 1290f, 820f, 40f, 22f, t.ink, align = L)
    },
    DesignTemplate("curriculum", "Currículum", DesignCategory.DOCUMENT, A4W, A4H, "a4 cv trabajo empleo experiencia estudios vitae", "Bosque", listOf(
        { top("Nombre y apellidos"); section("Más experiencia", 150f)
            listOf(210f, 400f, 590f).forEach { y -> text("Puesto · Empresa", 90f, y, 820f, 36f, 23f, t.ink, bold = true, align = L); text("De cuándo a cuándo", 90f, y + 38f, 820f, 32f, 18f, t.ink, italic = true, align = L); body("Qué hacías y qué conseguiste.", y + 76f, 80f) }
            section("Cursos", 800f); body("Curso · Centro · Año\nCurso · Centro · Año", 855f, 90f); section("Otros datos", 990f); body("Carné de conducir, disponibilidad, voluntariado…", 1045f, 90f) },
    )) {
        rect(0f, 0f, 330f, h, t.ink); val on = t.on(t.ink); photo(65f, 80f, 200f, 200f, OVAL)
        text("Contacto", 40f, 330f, 250f, 40f, 25f, on, bold = true, align = L); text("Teléfono\nCorreo\nCiudad", 40f, 378f, 250f, 130f, 19f, on, align = L, line = 1.5f, top = true)
        text("Idiomas", 40f, 560f, 250f, 40f, 25f, on, bold = true, align = L); text("Idioma · Nivel\nIdioma · Nivel", 40f, 608f, 250f, 90f, 19f, on, align = L, line = 1.5f, top = true)
        text("Sé hacer", 40f, 750f, 250f, 40f, 25f, on, bold = true, align = L); text("Una habilidad\nOtra habilidad\nUn programa", 40f, 798f, 250f, 130f, 19f, on, align = L, line = 1.5f, top = true)
        text("Nombre\ny apellidos", 385f, 80f, 560f, 150f, 60f, t.ink, bold = true, align = L, line = 1.05f); text("A qué te dedicas", 385f, 240f, 560f, 42f, 26f, t.ink, align = L)
        text("Experiencia", 385f, 330f, 560f, 46f, 30f, t.ink, bold = true, align = L); rect(385f, 382f, 560f, 3f, t.strong)
        listOf(405f, 610f).forEach { y -> text("Puesto · Empresa", 385f, y, 560f, 36f, 23f, t.ink, bold = true, align = L); text("De cuándo a cuándo", 385f, y + 38f, 560f, 32f, 18f, t.ink, italic = true, align = L); body("Qué hacías y qué conseguiste, con un dato concreto.", y + 76f, 95f, 385f, 560f) }
        text("Estudios", 385f, 830f, 560f, 46f, 30f, t.ink, bold = true, align = L); rect(385f, 882f, 560f, 3f, t.strong)
        listOf(905f, 1010f).forEach { y -> text("Título · Centro", 385f, y, 560f, 36f, 23f, t.ink, bold = true, align = L); text("Año", 385f, y + 38f, 560f, 32f, 18f, t.ink, italic = true, align = L) }
    },
    DesignTemplate("acta", "Acta de reunión", DesignCategory.DOCUMENT, A4W, A4H, "a4 comunidad vecinos asociacion acuerdos junta notas trabajo", "Elegante", listOf(
        { top("Acta de la reunión"); section("Tareas", 150f)
            rect(90f, 215f, 820f, 50f, t.ink); text("Qué", 110f, 222f, 400f, 36f, 21f, t.on(t.ink), bold = true, align = L); text("Quién", 530f, 222f, 180f, 36f, 21f, t.on(t.ink), bold = true, align = L); text("Cuándo", 730f, 222f, 165f, 36f, 21f, t.on(t.ink), bold = true, align = L)
            repeat(6) { n -> val y = 275f + n * 70f; text("Tarea", 110f, y + 12f, 400f, 38f, 20f, t.ink, align = L); text("Nombre", 530f, y + 12f, 180f, 38f, 20f, t.ink, align = L); text("Fecha", 730f, y + 12f, 165f, 38f, 20f, t.ink, align = L); rect(90f, y + 62f, 820f, 2f, t.soft) }
            section("Próxima reunión", 760f); body("Día, hora y lugar", 815f, 50f); text("Firma", 90f, 1120f, 380f, 36f, 20f, t.ink); rect(90f, 1110f, 380f, 2f, t.ink); text("Firma", 530f, 1120f, 380f, 36f, 20f, t.ink); rect(530f, 1110f, 380f, 2f, t.ink) },
    )) {
        text("Acta de la reunión", 90f, 90f, 820f, 90f, 58f, t.ink, bold = true, align = L); rect(90f, 190f, 160f, 6f, t.strong)
        rect(90f, 235f, 820f, 190f, t.soft); text("Fecha y hora:\nLugar:\nAsisten:", 120f, 255f, 760f, 150f, 23f, t.on(t.soft), align = L, line = 1.6f)
        section("De qué se ha hablado", 480f); listOf(545f, 725f, 905f).forEachIndexed { n, y -> text("${n + 1}. Asunto", 90f, y, 820f, 40f, 24f, t.ink, bold = true, align = L); body("Qué se dijo, sin adornos.", y + 46f, 105f) }
        section("Acuerdos", 1100f); body("Qué se ha decidido y con qué votos.", 1155f, 130f)
    },
    DesignTemplate("guia-casa", "Guía de la casa", DesignCategory.DOCUMENT, A4W, A4H, "a4 invitados huespedes alquiler normas wifi instrucciones apartamento", "Tierra", listOf(
        { top("Guía de la casa"); section("Para empezar", 150f)
            listOf("Wifi" to "Red y contraseña", "Llaves" to "Cuál abre cada puerta", "Agua caliente" to "Cómo se enciende", "Basura" to "Dónde y a qué hora").forEachIndexed { n, (a, b) -> val x = 90f + (n % 2) * 420f; val y = 220f + (n / 2) * 230f; val c = if (n % 3 == 0) t.ink else t.soft; shape(ROUND, x, y, 400f, 210f, c); text(a, x + 30f, y + 30f, 340f, 50f, 32f, t.on(c), bold = true, align = L); text(b, x + 30f, y + 95f, 340f, 85f, 22f, t.on(c), align = L, top = true) }
            section("Por favor", 730f); points(90f, 795f, 820f, 62f, 21f, "Silencio a partir de esta hora", "Dónde se puede fumar", "Qué dejar hecho al salir"); section("Si pasa algo", 1030f); body("Nuestro teléfono\nEmergencias: 112", 1085f, 100f) },
        { top("Guía de la casa"); section("Cerca de aquí", 150f); listOf("Para comer", "Para comprar", "Para pasear").forEachIndexed { n, s -> val y = 225f + n * 350f; photo(90f, y, 320f, 300f, ROUND); text(s, 445f, y + 10f, 465f, 46f, 29f, t.ink, bold = true, align = L); body("Nombre del sitio, cómo llegar y por qué nos gusta.", y + 70f, 150f, 445f, 465f) } },
    )) {
        photo(0f, 0f, 1000f, 830f); rect(0f, 830f, 1000f, 16f, t.strong); text("Bienvenida a casa", 90f, 900f, 820f, 150f, 92f, t.ink, DesignFont.GEORGIA, bold = true); text("Todo lo que necesitas saber para estar a gusto", 90f, 1070f, 820f, 60f, 29f, t.ink, DesignFont.GEORGIA, italic = true); text("Dirección", 90f, 1240f, 820f, 45f, 25f, t.ink)
    },
)
