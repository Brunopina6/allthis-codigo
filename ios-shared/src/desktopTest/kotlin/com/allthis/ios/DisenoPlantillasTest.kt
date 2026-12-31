package com.allthis.ios

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignCategory
import com.allthis.ios.data.DesignFavourites
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignSpot
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.DesignTones
import com.allthis.ios.data.Designs
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignImages
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Entrega D3: plantillas propias, huecos de foto con encuadre y textos que no invaden lo demás. */
class DisenoPlantillasTest {
    @get:Rule val rule = createComposeRule()
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-plantillas").toFile().path) }

    private fun medidor(): TextMeasurer { lateinit var m: TextMeasurer; rule.setContent { m = rememberTextMeasurer() }; rule.waitForIdle(); return m }
    private fun ImageBitmap.px() = IntArray(width * height).also { readPixels(it) }
    private val textos = { p: DesignPage -> p.items.filter { it.kind == DesignKind.TEXT } }
    /** Uno en curva ocupa solo su banda: se mira por trozos, y dentro de un sello puede ir otra cosa. */
    private fun trozos(i: DesignItem): List<DesignItem> { val a = com.allthis.ios.data.DesignArc.of(i) ?: return listOf(i); val n = (a.half * 2 * a.radius / (i.fontSize * 0.5f)).toInt().coerceAtLeast(2)
        return (0..n).map { k -> val (x, y) = a.at((k / n.toFloat() * 2 - 1) * a.half * a.radius); i.copy(x = i.x - a.w / 2 + x, y = i.y - a.h / 2 + y, w = i.fontSize, h = i.fontSize, bend = 0f) } }
    private fun choca(a: DesignItem, b: DesignItem) = trozos(a).any { x -> trozos(b).any { y -> juntos(x, y) } }
    private fun juntos(a: DesignItem, b: DesignItem) = abs(a.x - b.x) < (a.w + b.w) / 2 - 1 && abs(a.y - b.y) < (a.h + b.h) / 2 - 1

    @Test fun elCatalogoEstaEnteroYSeEncuentra() {
        val l = DesignTemplates.all; assertEquals(l.size, l.map { it.id }.toSet().size); assertEquals(l.size, l.map { it.name }.toSet().size)
        DesignCategory.entries.forEach { c -> assertTrue(l.count { it.category == c } >= 4, c.label) }
        l.forEach { t -> val p = t.page(); assertNull(Designs.sizeProblem(p.width, p.height)); assertTrue(textos(p).isNotEmpty(), t.id); assertEquals(t.count, t.pages().map { it.pid }.toSet().size); assertTrue(t.pages().all { it.width == p.width && it.height == p.height && it.items.isNotEmpty() }); assertTrue(Designs.palettes.any { it.first == t.palette }) }
        assertEquals(setOf("fiesta-peques", "cumple", "felicidades", "invita-arco"), DesignTemplates.find("CUMPLEAÑOS").map { it.id }.toSet()); assertEquals(listOf("cuatro"), DesignTemplates.find("cuadrícula", DesignCategory.COLLAGE).map { it.id }); assertTrue(DesignTemplates.find("xyzzy").isEmpty())
        assertEquals(setOf("boda", "enlace-flores"), DesignTemplates.find("invitación de boda").map { it.id }.toSet()); assertEquals(setOf("concierto", "noche-verano"), DesignTemplates.find("un cartel para el concierto").map { it.id }.toSet()); assertEquals(12, DesignTemplates.find("carteles").size); assertEquals(12, DesignTemplates.find("logos").size); assertTrue(DesignTemplates.find("postal").size >= 4); assertTrue(DesignTemplates.find("invitaciones").size >= 4 && DesignTemplates.find("viajes").isNotEmpty())
        assertEquals(l, DesignTemplates.find("  ")); assertEquals(5, DesignTemplates.get("mosaico")!!.photos)
    }

    /** En las 8 combinaciones: todo dentro de la hoja, sin textos encimados y con contraste (3 en letra grande, 4,5 en la pequeña). */
    @Test fun todasSeLeenEnTodosLosColores() {
        val m = medidor(); revisa(m, Designs.palettes.map { (nombre, _) -> nombre to { t: com.allthis.ios.data.DesignTemplate -> t.pages(nombre) } })
    }

    /** Con «Mi estilo», sean cuales sean los colores: uno solo, todos claros, todos oscuros, muy vivos o al azar. */
    @Test fun conMiEstiloTambienSeLeen() {
        val azar = java.util.Random(7); fun c() = 0xFF000000 or (azar.nextInt(0x1000000).toLong())
        val juegos = listOf(listOf(0xFFEF6F6C), listOf(0xFFFFFFFF), listOf(0xFF000000), listOf(0xFFFFFF00), listOf(0xFF0000FF), listOf(0xFF808080), listOf(0xFFF9C6D3, 0xFFFAF1DD, 0xFFE2E2E2), listOf(0xFF111111, 0xFF1B2F55, 0xFF6D1B2E), listOf(0xFFFF0000, 0xFF00FF00, 0xFF0000FF)) + List(12) { n -> List(1 + n % 7) { c() } }
        revisa(medidor(), juegos.map { l -> l.joinToString { Designs.hex(it) } to { t: com.allthis.ios.data.DesignTemplate -> com.allthis.ios.data.DesignKitData(l).on(t) } })
    }

    private fun revisa(m: TextMeasurer, juegos: List<Pair<String, (com.allthis.ios.data.DesignTemplate) -> List<DesignPage>>>) {
        val malas = mutableListOf<String>()
        for (t in DesignTemplates.all) for ((nombre, paginas) in juegos) for (hoja in paginas(t)) {
            val p = DesignDraw.fitted(hoja, m); val donde = "${t.id}/$nombre/${hoja.pid + 1}"; val margen = minOf(p.width, p.height) * 0.03f
            // Un documento se lee en papel: 18 de cada 1000 del ancho son 10,7 puntos en un A4.
            val minima = if (t.category == DesignCategory.DOCUMENT) 0.0179f else 0.03f
            textos(p).forEach { i ->
                if (i.x - i.w / 2 < margen || i.x + i.w / 2 > p.width - margen || i.y - i.h / 2 < margen || i.y + i.h / 2 > p.height - margen) malas += "$donde: «${i.text}» se sale"
                if (i.fontSize < i.roomFont * 0.8f) malas += "$donde: «${i.text}» no cabe a su tamaño"
                if (i.fontSize < minOf(p.width, p.height) * minima) malas += "$donde: «${i.text}» es muy pequeña"
                textos(p).filter { it.id > i.id && choca(i, it) }.forEach { malas += "$donde: «${i.text}» pisa «${it.text}»" }
                // Lo que tiene debajo: la última figura que lo contiene entero o, si no hay, el fondo.
                val medio = trozos(i).let { l -> l[l.size / 2] }
                val debajo = p.items.takeWhile { it.id != i.id }.filter { it.kind != DesignKind.TEXT }.lastOrNull { if (it.art == null && it.shape.d != null && it.kind == DesignKind.SHAPE) it.covers(medio.x, medio.y) else it.hits(medio.x, medio.y) && abs(medio.y - it.y) < it.h / 2 }
                if (debajo?.empty == true) malas += "$donde: «${i.text}» va sobre una foto, sin fondo propio"
                val fondos = if (debajo == null) listOfNotNull(p.background, p.background2) else listOfNotNull(debajo.color, debajo.color2)
                val grande = i.fontSize >= minOf(p.width, p.height) * (if (i.bold) 0.045f else 0.06f)
                fondos.forEach { f -> val c = DesignTones.contrast(i.color, f); if (c < (if (grande) 3.0 else 4.5)) malas += "$donde: «${i.text}» contraste ${"%.1f".format(c)}" }
            }
        }
        assertTrue(malas.isEmpty(), "${malas.size}:\n" + malas.joinToString("\n"))
    }

    /** Cambiar los textos por otros mucho más largos no pisa nada ni parte palabras. */
    @Test fun unTextoLargoNoRompeLaPlantilla() {
        val m = medidor()
        DesignTemplates.all.forEach { t ->
            for (p in t.pages()) { val largo = DesignDraw.fitted(p.copy(items = p.items.map { if (it.kind == DesignKind.TEXT) it.copy(text = it.text.trim().let { s -> "$s extraordinariamente $s" }) else it }), m)
            textos(largo).forEach { i -> val ocupa = if (i.bend != 0f) DesignDraw.length(i, m) else i.h; assertTrue(ocupa <= i.room + 1, "${t.id}: «${i.text}» ocupa $ocupa de ${i.room}"); textos(largo).filter { it.id > i.id }.forEach { assertTrue(!choca(i, it), "${t.id}: «${i.text}» pisa «${it.text}»") } } }
        }
        // Al volver a un texto corto, la letra recupera su tamaño. Sin sitio fijo, la caja crece.
        val i = DesignItem(1, DesignKind.TEXT, 300f, 300f, 400f, 100f, text = "Hola", fontSize = 60f, room = 100f, roomFont = 60f)
        val largo = DesignDraw.fitted(i.copy(text = "Hola a todas las personas que han venido hoy hasta aquí"), m); assertTrue(largo.fontSize < 40f && largo.h <= 101f); assertEquals(60f, DesignDraw.fitted(largo.copy(text = "Hola"), m).fontSize)
        assertTrue(DesignDraw.fitted(i.copy(text = "Otorrinolaringólogo", w = 200f), m).let { it.fontSize < 30f && it.h < 60f }, "una palabra larga baja la letra en vez de partirse")
        // Un párrafo bajo un título crece hacia abajo, también girado.
        i.copy(top = true, room = 0f).let { a -> val b = DesignDraw.fitted(a.copy(text = "Hola\na\ntodas\nlas personas"), m); assertTrue(b.h > a.h); assertEquals(a.y - a.h / 2, b.y - b.h / 2, 0.1f); assertEquals(a.x, b.x)
            val g = a.copy(rotation = 90f); val c = DesignDraw.fitted(g.copy(text = "Hola\na\ntodas\nlas personas"), m); assertEquals(g.x + g.h / 2, c.x + c.h / 2, 0.1f); assertEquals(g.y, c.y, 0.1f) }
        Designs.scaled(i, 2f).let { assertEquals(200f, it.room); assertEquals(120f, it.roomFont) }
    }

    @Test fun laFotoLlenaElMarcoYSeEncuadra() {
        val m = medidor()
        // Foto de 400 × 200, roja a la izquierda y azul a la derecha, en un marco cuadrado.
        val foto = ImageBitmap(400, 200).also { b -> val c = androidx.compose.ui.graphics.Canvas(b); val pt = androidx.compose.ui.graphics.Paint(); pt.color = androidx.compose.ui.graphics.Color.Red; c.drawRect(0f, 0f, 200f, 200f, pt); pt.color = androidx.compose.ui.graphics.Color.Blue; c.drawRect(200f, 0f, 400f, 200f, pt) }
        val hueco = DesignItem(1, DesignKind.IMAGE, 50f, 50f, 100f, 100f); assertTrue(hueco.empty); val i = hueco.with(DesignImage("img-1.png", 400, 200))
        fun pinta(d: DesignItem) = DesignDraw.bitmap(DesignPage(100, 100, null, listOf(d)), 100, 100, false, { foto }, m).px()
        fun rojo(c: Int) = (c shr 16 and 255) > 200
        fun azul(c: Int) = (c and 255) > 200
        pinta(i).let { assertTrue(rojo(it[50 * 100 + 5]) && azul(it[50 * 100 + 95])); assertEquals(255, it[0] ushr 24) }
        pinta(i.copy(panX = -1f)).let { assertTrue(rojo(it[50 * 100 + 5]) && rojo(it[50 * 100 + 95])) }; pinta(i.copy(panX = 1f)).let { assertTrue(azul(it[50 * 100 + 5])) }
        pinta(i.copy(shape = DesignShape.ELLIPSE)).let { assertEquals(0, it[0] ushr 24, "la esquina queda fuera del óvalo"); assertEquals(255, it[50 * 100 + 50] ushr 24) }
        assertTrue(pinta(hueco).all { it == 0 }, "un hueco vacío no sale en el archivo")
        // Para no verse borrosa se abre con lo que se recorta contado.
        val p = DesignPage(100, 100, null, listOf(i)); assertEquals(200, DesignImages.sides(p, 1f).values.single()); assertEquals(400, DesignImages.sides(p.copy(items = listOf(i.copy(zoom = 2f))), 1f).values.single())
        Designs.sane(i.copy(zoom = Float.NaN, panX = 9f)).let { assertEquals(1f, it.zoom); assertEquals(1f, it.panX) }
    }

    @Test fun laFotoVaASuHuecoYDuplicarCopiaLosArchivos() {
        val t = DesignTemplates.get("cuatro")!!; val p = DesignProjects.create(t.name, t.page()).getOrThrow(); assertEquals(p, DesignProjects.load(p.id).project, "los huecos se guardan y se abren"); assertTrue(!p.history.canUndo)
        val hueco = p.page.items.first { it.empty }; val img = DesignProjects.addImage(p.id, FotoFicticia.archivo(600, 300)).getOrThrow()
        assertNull(DesignProjects.placeImage(p.id, img, DesignSpot(hueco.id, null))); val q = DesignProjects.load(p.id).project!!; q.page.item(hueco.id)!!.let { assertEquals(img.file, it.file); assertEquals(hueco.w, it.w); assertEquals(hueco.h, it.h) }; assertEquals(p.page.items.size, q.page.items.size)
        // Si el hueco ya no está o está fijado, la foto entra como objeto nuevo.
        assertEquals(q.page.items.size + 1, q.page.photo(img, DesignSpot(999, null)).items.size); assertEquals(q.page.items.size + 1, q.page.edit(hueco.id) { it.copy(locked = true) }.photo(img, DesignSpot(hueco.id, img.file)).items.size)
        assertEquals(q.page.items.size + 1, q.page.photo(img, DesignSpot(hueco.id, null)).items.size, "el mismo número con otra foto ya no es el hueco")
        val c = DesignProjects.duplicate(q).getOrThrow(); assertEquals("Cuatro fotos (copia)", c.name); assertEquals(q.page, c.page); assertTrue(DesignProjects.delete(p.id)); assertTrue(AppDisk.exists(DesignProjects.path(c.id, img.file)))
        AppDisk.delete(DesignProjects.path(c.id, img.file)); val antes = DesignProjects.list().size; assertNotNull(DesignProjects.duplicate(c).exceptionOrNull()); assertEquals(antes, DesignProjects.list().size, "una copia a medias no se queda"); assertTrue(File(DesignProjects.root()).walk().none { it.isFile && "copia-a-medias" in it.path })
    }

    @Test fun lasFavoritasNoSePierden() {
        assertEquals(emptySet(), DesignFavourites.load().getOrThrow()); DesignFavourites.toggle("boda"); DesignFavourites.toggle("receta"); assertEquals(setOf("receta"), DesignFavourites.toggle("boda").getOrThrow()); assertEquals(setOf("receta"), DesignFavourites.load().getOrThrow())
        val f = File(DesignProjects.root(), "favoritas.json"); f.writeText("[roto"); assertTrue(DesignFavourites.load().isFailure); assertTrue(DesignFavourites.toggle("boda").isFailure); assertEquals("[roto", f.readText()); assertTrue(DesignProjects.list().isEmpty())
    }
}
