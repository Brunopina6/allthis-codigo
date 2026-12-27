package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.Designs
import com.allthis.ios.data.Store
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

/** Capturas del estudio de diseño con una invitación inventada. Salen en `build/capturas-diseno` (fuera de git), para mirarlas a ojo. */
class CapturasDisenoTest {
    private val out = File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-diseno").apply { mkdirs() }
    private lateinit var id: String

    @Before fun datos() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-cap-diseno").toFile().path)
        val p = DesignProjects.create("Invitación de ejemplo", 1080, 1350, 1000).getOrThrow(); id = p.id
        val foto = DesignProjects.addImage(id, FotoFicticia.archivo(800, 600)).getOrThrow(); val base = p.page.copy(background = 0xFFFAF1DD)
        val page = base.plus(Designs.image(base, foto.file, 800, 600).copy(y = 420f, w = 840f, h = 630f))
            .plus(DesignItem(0, DesignKind.SHAPE, 880f, 180f, 260f, 260f, rotation = 12f, shape = DesignShape.STAR, color = 0xFFF4C430))
            .plus(Designs.text(base, "Fiesta de verano").copy(y = 900f, h = 130f, fontSize = 104f, w = 980f, color = 0xFF1B2F55))
            .plus(Designs.text(base, "Sábado a las 19:00\nEjemplo inventado").copy(y = 1080f, h = 140f, fontSize = 52f, bold = false))
        DesignProjects.save(p.copy(history = p.history.push(page))); DesignProjects.create("Tarjeta en blanco", 1004, 650, 2000)
    }

    /** [toques]: puntos (en pt) que se tocan antes de la captura. */
    @OptIn(ExperimentalComposeUiApi::class)
    private fun captura(nombre: String, tema: String, w: Int, h: Int, letra: Float, pantalla: Screen, toques: List<Offset> = emptyList()) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        val scene = ImageComposeScene(w * 2, h * 2, Density(2f, letra)) { AllThisIosApp(store, pantalla) }
        var t = 0L
        fun corre(ms: Int) { repeat(ms / 50) { t += 50_000_000; scene.render(t).close(); Thread.sleep(20) } }
        corre(900)
        toques.forEach { val p = it * 2f; scene.sendPointerEvent(PointerEventType.Press, p); corre(50); scene.sendPointerEvent(PointerEventType.Release, p); corre(500) }
        val f = File(out, "$nombre.png"); f.writeBytes(scene.render(t + 50_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close()
        assertTrue(f.length() > 8_000, "captura vacía: $nombre")
    }

    /** El diálogo de llevar a otra página, solo, en una ventana del tamaño del teléfono. */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun llevarAOtraPagina() {
        val pages = com.allthis.ios.data.DesignTemplates.get("propuesta")!!.pages(); val antes = com.allthis.core.designsystem.theme.ThemeState.current
        fun una(nombre: String, tema: String, w: Int, h: Int, letra: Float) {
            com.allthis.core.designsystem.theme.ThemeState.current = IosThemes.byKey(tema)
            val scene = ImageComposeScene(w * 2, h * 2, Density(2f, letra)) { com.allthis.core.designsystem.theme.AllThisTheme { com.allthis.ios.ui.CarryDialog(id, pages, 0, 1, false, {}) { _, _ -> } } }
            repeat(20) { scene.render(it * 50_000_000L).close(); Thread.sleep(20) }; File(out, "$nombre.png").writeBytes(scene.render(1_100_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close()
        }
        try { for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) una("llevar_${w}_letra${(l * 100).toInt()}", "sage", w, h, l); IosThemes.all.forEach { una("llevar_tema_${it.key}", it.key, 390, 600, 1f) } } finally { com.allthis.core.designsystem.theme.ThemeState.current = antes }
    }

    private val grupos = listOf("anadir", "objeto", "capas", "fondo", "exportar")
    private fun grupo(w: Int, h: Int, n: Int) = Offset(8 + (w - 16) * (n + 0.5f) / 5, h - 26f)

    @Test fun porTamanoYLetra() {
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 1.5f, 2f).forEach { l ->
            val fin = "${w}_letra${(l * 100).toInt()}"
            grupos.forEachIndexed { i, g -> captura("${g}_$fin", "sage", w, h, l, Screen.Design(id), listOf(Offset(w / 2f, h * 0.27f), grupo(w, h, i))) }
            captura("inicio_$fin", "sage", w, h, l, Screen.Designs)
        } }
        captura("crear", "sage", 390, 844, 1f, Screen.Designs, listOf(Offset(195f, 95f))); captura("crear_200", "sage", 320, 568, 2f, Screen.Designs, listOf(Offset(160f, 110f)))
        captura("tumbado", "sage", 844, 390, 1f, Screen.Design(id), listOf(Offset(211f, 150f)))
    }

    /** Entrega D2: letra, color con degradado y varios elegidos. */
    @Test fun letrasColoresYVarios() {
        val p = DesignProjects.load(id).project!!; val t = p.page.items.first { it.kind == DesignKind.TEXT }
        val page = p.page.copy(background2 = 0xFFF9C6D3).edit(t.id) { it.copy(font = com.allthis.ios.data.DesignFont.GEORGIA, color = 0xFFEE4266, color2 = 0xFF540D6E, spacing = 0.04f) }
        DesignProjects.save(p.copy(history = p.history.push(page)))
        com.allthis.ios.data.DesignStyles.add("Título de fiesta", page.item(t.id)!!)
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 2f).forEach { l ->
            val fin = "${w}_letra${(l * 100).toInt()}"; val y = if (h == 568) 212f else 385f; val panel = if (h == 568) (if (l == 1f) 390f else 398f) else (if (l == 1f) 640f else 648f)
            val fuera = Offset(w / 2f, y); val chip = Offset(if (l == 1f) 130f else 190f, panel)
            captura("letra_$fin", "sage", w, h, l, Screen.Design(id), listOf(fuera, chip))
            captura("varios_$fin", "sage", w, h, l, Screen.Design(id), listOf(Offset(w - (if (l == 1f) 150f else 140f), 28f), fuera, Offset(w / 2f, h * 0.27f)))
            captura("fondo2_$fin", "sage", w, h, l, Screen.Design(id), listOf(grupo(w, h, 3)))
        } }
    }

    /** Entrega D3: el catálogo entero, una plantilla en todos sus colores y la pantalla. */
    @Test fun plantillas() {
        lateinit var m: androidx.compose.ui.text.TextMeasurer
        val s = ImageComposeScene(10, 10, Density(1f)) { m = androidx.compose.ui.text.rememberTextMeasurer() }; s.render().close()
        fun hoja(p: com.allthis.ios.data.DesignPage, f: String) { val h = 700; val b = com.allthis.ios.ui.DesignDraw.fitted(p, m); val w = h * p.width / p.height
            val out2 = androidx.compose.ui.graphics.ImageBitmap(w, h); val c = androidx.compose.ui.graphics.Canvas(out2)
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr, c, androidx.compose.ui.geometry.Size(w.toFloat(), h.toFloat())) { with(com.allthis.ios.ui.DesignDraw) { page(b, { null }, m, androidx.compose.ui.graphics.Color.Gray) } }
            File(out, "$f.png").writeBytes(com.allthis.ios.ui.encodeImage(out2, true, 100)!!) }
        com.allthis.ios.data.DesignTemplates.all.forEach { t -> t.pages().forEach { hoja(it, "plantilla_${t.id}" + (if (t.count > 1) "_${it.pid + 1}" else "")) } }
        Designs.palettes.forEach { (n, _) -> listOf("concierto", "cumple", "novedad").forEach { t -> hoja(com.allthis.ios.data.DesignTemplates.get(t)!!.page(n), "color_${t}_$n") } }
        s.close()
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 2f).forEach { l ->
            val fin = "${w}_letra${(l * 100).toInt()}"
            captura("plantillas_$fin", "sage", w, h, l, Screen.DesignTemplates); captura("vista_$fin", "sage", w, h, l, Screen.DesignTemplates, listOf(Offset(w * 0.25f, if (l == 1f) 330f else 400f)))
        } }
        val t = com.allthis.ios.data.DesignTemplates.get("se-busca")!!; val p = DesignProjects.create(t.name, com.allthis.ios.ui.DesignDraw.fitted(t.page(), m)).getOrThrow()
        val q = DesignProjects.create("Con foto", p.page).getOrThrow(); DesignProjects.placeImage(q.id, DesignProjects.addImage(q.id, FotoFicticia.archivo(800, 600)).getOrThrow(), com.allthis.ios.data.DesignSpot(p.page.items.first { it.empty }.id, null))
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 2f).forEach { l ->
            val fin = "${w}_letra${(l * 100).toInt()}"
            captura("rellenar_$fin", "sage", w, h, l, Screen.Design(p.id)); captura("marco_$fin", "sage", w, h, l, Screen.Design(q.id), listOf(Offset(w / 2f, h * 0.24f)))
        } }
        IosThemes.all.forEach { captura("plantillas_tema_${it.key}", it.key, 390, 844, 1f, Screen.DesignTemplates) }
    }

    @Test fun enTodosLosTemas() = IosThemes.all.forEach { captura("tema_${it.key}", it.key, 390, 844, 1f, Screen.Design(id), listOf(Offset(195f, 230f))) }

    /** Entrega D4: el panel de páginas, la vista previa de una plantilla de varias y exportarlas. */
    @Test fun paginas() {
        lateinit var m: androidx.compose.ui.text.TextMeasurer
        val s = ImageComposeScene(10, 10, Density(1f)) { m = androidx.compose.ui.text.rememberTextMeasurer() }; s.render().close()
        val p = DesignProjects.create("Propuesta de ejemplo", com.allthis.ios.data.DesignTemplates.get("propuesta")!!.pages().map { com.allthis.ios.ui.DesignDraw.fitted(it, m) }).getOrThrow(); s.close()
        val i = DesignProjects.create("Informe de ejemplo", com.allthis.ios.data.DesignTemplates.get("informe")!!.pages()).getOrThrow()
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 1.3f, 2f).forEach { l ->
            // El botón de páginas es el segundo por la izquierda de los cinco de arriba.
            val fin = "${w}_letra${(l * 100).toInt()}"; val boton = Offset(w - (when (l) { 1f -> 215f; 1.3f -> 250f; else -> 190f }), 28f)
            captura("paginas_$fin", "sage", w, h, l, Screen.Design(p.id), listOf(boton)); captura("paginas_a4_$fin", "sage", w, h, l, Screen.Design(i.id), listOf(boton))
            captura("exportar_todas_$fin", "sage", w, h, l, Screen.Design(p.id), listOf(grupo(w, h, 4)))
        } }
        IosThemes.all.forEach { captura("paginas_tema_${it.key}", it.key, 390, 844, 1f, Screen.Design(p.id), listOf(Offset(175f, 28f))) }
        captura("inicio_paginas", "sage", 390, 844, 1f, Screen.Designs); captura("paginas_tumbado", "sage", 844, 390, 1f, Screen.Design(p.id), listOf(Offset(629f, 28f)))
    }

    /** Entrega D5: «Mi estilo», una plantilla con él y un diseño antes y después. */
    @Test fun miEstilo() {
        val k = com.allthis.ios.data.DesignKit
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 2f).forEach { l -> captura("estilo_vacio_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, Screen.DesignKit) } }
        listOf(0xFF7A1FA2, 0xFFF4C430, 0xFF1B2F55, 0xFFFAF1DD).forEach { k.color(it) }; k.font(true, com.allthis.ios.data.DesignFont.GEORGIA); repeat(2) { k.addLogo(k.bringLogo(FotoFicticia.archivo(300, 200)).getOrThrow()) }; LetraFicticia.enMiEstilo("Manuscrita"); k.font(true, null, LetraFicticia.enMiEstilo("Manuscrita", 700))
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 2f).forEach { l ->
            val fin = "${w}_letra${(l * 100).toInt()}"
            captura("estilo_$fin", "sage", w, h, l, Screen.DesignKit); captura("estilo_plantilla_$fin", "sage", w, h, l, Screen.DesignTemplates, listOf(Offset(w * 0.25f, if (l == 1f) 330f else 400f), Offset(if (l == 1f) 170f else 240f, h - 100f)))
            captura("estilo_anadir_$fin", "sage", w, h, l, Screen.Design(id), listOf(grupo(w, h, 0)))
        } }
        IosThemes.all.forEach { captura("estilo_tema_${it.key}", it.key, 390, 844, 1f, Screen.DesignKit) }
        val d = DesignProjects.load(id).project!!; val otro = DesignProjects.create("Con mi estilo", k.load().getOrThrow().on(d.pages).map { p -> p.copy(items = p.items.filter { it.file == null }) }).getOrThrow(); captura("estilo_despues", "sage", 390, 844, 1f, Screen.Design(otro.id)); captura("estilo_inicio", "sage", 390, 844, 1f, Screen.Designs)
    }

    /** Entrega D6: adaptar a otro tamaño. */
    @Test fun adaptar() {
        val d = DesignProjects.create("Tres pasos", com.allthis.ios.data.DesignTemplates.get("tres-pasos")!!.pages()).getOrThrow(); val v = DesignProjects.create("Propuesta", com.allthis.ios.data.DesignTemplates.get("acta")!!.pages()).getOrThrow()
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 2f).forEach { l -> for (p in listOf(d, v)) { com.allthis.ios.data.DesignShelf.look(p.id, com.allthis.ios.data.DesignShelf.Look.LIST); captura("adaptar_${p.name.take(4)}_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, Screen.Design(p.id)) } } }
        IosThemes.all.forEach { captura("adaptar_tema_${it.key}", it.key, 390, 844, 1f, Screen.Design(d.id)) }
    }

    /** Catálogo creativo, entrega 1: el selector, los paneles y un ejemplo con todo. */
    @Test fun dibujos() {
        val shelf = com.allthis.ios.data.ArtShelf; kotlinx.coroutines.runBlocking { assertTrue(shelf.load()) }
        fun arte(id: String) = Designs.art(DesignProjects.load(this.id).project!!.page, shelf.find(id)!!)
        fun uno(k: com.allthis.ios.data.ArtKind, q: String) = arte(shelf.search(k, q).first().id)
        val peg = com.allthis.ios.data.ArtKind.STICKER; val ico = com.allthis.ios.data.ArtKind.ICON; val dib = com.allthis.ios.data.ArtKind.DRAWING
        fun DesignItem.en(x: Float, y: Float, lado: Float) = (lado / maxOf(w, h)).let { copy(x = x, y = y, w = w * it, h = h * it) }
        fun forma(s: com.allthis.ios.data.DesignShape, x: Float, y: Float, w: Float, h: Float, c: Long, c2: Long? = null) = DesignItem(0, DesignKind.SHAPE, x, y, w, h, shape = s, color = c, color2 = c2)
        val s = com.allthis.ios.data.DesignShape.entries.associateBy { it.name }
        val hoja = listOf(forma(s["BLOB1"]!!, 300f, 330f, 760f, 700f, 0xFFFFD9C7), forma(s["BURST"]!!, 880f, 210f, 260f, 260f, 0xFFF4C430), uno(dib, "").en(540f, 560f, 720f),
            uno(peg, "tarta").en(190f, 980f, 190f), uno(peg, "globo").en(900f, 900f, 230f), uno(peg, "corazon").en(180f, 200f, 150f), uno(ico, "flecha").en(880f, 210f, 120f), forma(s["RIBBON"]!!, 540f, 1200f, 860f, 150f, 0xFFEE4266, 0xFF7A1FA2),
            DesignItem(0, DesignKind.TEXT, 540f, 1200f, 640f, 80f, text = "Ejemplo inventado", fontSize = 60f, color = 0xFFFFFFFF, bold = true)).fold(DesignProjects.load(id).project!!.page.copy(background = 0xFFFFF8EE, items = emptyList())) { p, i -> p.plus(i) }
        val p = DesignProjects.create("Ejemplo", listOf(hoja)).getOrThrow()
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 1.5f, 2f).forEach { l ->
            val fin = "${w}_letra${(l * 100).toInt()}"
            captura("dibujos_anadir_$fin", "sage", w, h, l, Screen.Design(p.id), listOf(grupo(w, h, 0))); captura("dibujos_panel_$fin", "sage", w, h, l, Screen.Design(p.id), listOf(Offset(w / 2f, h * 0.27f)))
        } }
        val antes = com.allthis.core.designsystem.theme.ThemeState.current
        fun una(nombre: String, tema: String, w: Int, h: Int, letra: Float, k: com.allthis.ios.data.ArtKind?) {
            com.allthis.core.designsystem.theme.ThemeState.current = IosThemes.byKey(tema)
            val scene = ImageComposeScene(w * 2, h * 2, Density(2f, letra)) { com.allthis.core.designsystem.theme.AllThisTheme { androidx.compose.material3.Surface(color = com.allthis.core.designsystem.theme.AllThisColors.Background) { com.allthis.ios.ui.DesignArtScreen("Elementos", k, {}, {}) {} } } }
            repeat(20) { scene.render(it * 50_000_000L).close(); Thread.sleep(20) }; File(out, "$nombre.png").writeBytes(scene.render(1_100_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close()
        }
        try {
            for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) (listOf(null) + com.allthis.ios.data.ArtKind.entries).forEach { una("elementos_${it?.label ?: "Formas"}_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, it) }
            IosThemes.all.forEach { una("elementos_tema_${it.key}", it.key, 390, 844, 1f, ico) }
        } finally { com.allthis.core.designsystem.theme.ThemeState.current = antes }
    }

    /** Entrega 2: todos los aspectos en una hoja y el panel de efectos. */
    @Test fun efectos() {
        val shelf = com.allthis.ios.data.ArtShelf; kotlinx.coroutines.runBlocking { assertTrue(shelf.load()) }; val looks = com.allthis.ios.data.DesignLook.entries
        val foto = DesignProjects.addImage(id, FotoFicticia.archivo(800, 600)).getOrThrow(); val peg = shelf.search(com.allthis.ios.data.ArtKind.STICKER, "tarta").first()
        val base = DesignProjects.load(id).project!!.page.copy(background = 0xFFE8EEF7, items = emptyList())
        val hoja = looks.foldIndexed(base) { n, p, l -> val y = 90f + n * 165f
            p.plus(l.on(DesignItem(0, DesignKind.TEXT, 230f, y, 380f, 90f, text = l.label.substringBefore(' '), fontSize = 66f, bold = true, color = 0xFF7A1FA2)))
                .plus(l.on(DesignItem(0, DesignKind.SHAPE, 540f, y, 110f, 104f, shape = com.allthis.ios.data.DesignShape.HEART, color = 0xFFEE4266)))
                .plus(l.on(Designs.art(p, peg)).let { val k = 115f / it.h; it.copy(x = 720f, y = y, w = it.w * k, h = it.h * k) }).plus(l.on(Designs.image(p, foto.file, 800, 600)).copy(x = 930f, y = y, w = 150f, h = 112f)) }
        val p = DesignProjects.load(id).project!!; DesignProjects.save(p.copy(history = p.history.push(hoja))).getOrThrow()
        captura("efectos_hoja", "sage", 844, 1300, 1f, Screen.Design(id), listOf(grupo(844, 1300, 4)))
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 2f).forEach { l ->

            captura("efectos_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, Screen.Design(id), listOf(Offset(w / 2f, h * 0.27f))) } }
    }
}
