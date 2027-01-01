package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M5: el historial de cada capa y recuperar las quitadas. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class HistorialCapaTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/historial" } ?: "build/capturas-historial").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-historial").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null }

    private val caja = DesignItem(1, DesignKind.SHAPE, 200f, 200f, 100f, 80f)
    private val texto = DesignItem(2, DesignKind.TEXT, 500f, 500f, 300f, 80f, text = "Hola")
    private val foto = DesignItem(3, DesignKind.IMAGE, 300f, 600f, 200f, 200f, file = "a.png", fileW = 100, fileH = 100)
    private fun hoja(vararg i: DesignItem, w: Int = 1000, h: Int = 1000) = DesignPage(w, h, items = i.toList())
    private fun que(l: List<ItemStep>) = l.map { it.what }

    /** Solo salen sus cambios, del último al primero, y cada uno lleva cómo quedó. */
    @Test fun soloSusPasos() { val p = listOf(hoja(), hoja(caja), hoja(caja, texto), hoja(caja.copy(color = 5), texto), hoja(caja.copy(color = 5), texto.copy(text = "Adiós")), hoja(caja.copy(color = 5, x = 300f), texto.copy(text = "Adiós")), hoja(caja.copy(color = 5, x = 300f, locked = true, group = 4), texto.copy(text = "Adiós")))
        val c = ItemPast(p).of(1); assertEquals(listOf("Posición", "Color", ItemPast.ADDED), que(c)); assertEquals(listOf(300f to 5L, 200f to 5L, 200f to caja.color), c.map { it.item.x to it.item.color }); assertEquals(listOf("Texto", ItemPast.ADDED), que(ItemPast(p).of(2))); assertEquals("Hola", ItemPast(p).of(2).last().item.text)
        assertEquals(listOf(ItemPast.OLDEST), que(ItemPast(listOf(hoja(caja))).of(1))); assertEquals(emptyList(), ItemPast(p).of(9)); assertEquals(emptyList(), ItemPast(emptyList()).of(1))
        // Su número, su conjunto y si está fijada no vuelven atrás.
        val v = p.last().items[0].back(c[1].item); assertEquals(200f, v.x); assertEquals(4, v.group); assertTrue(v.locked); assertEquals(1, v.id) }

    @Test fun cadaCosaConSuNombre() { fun n(a: DesignItem, f: DesignItem.() -> DesignItem) = ItemPast.changes(a, a.f()).joinToString(", ")
        assertEquals("", n(caja) { this }); assertEquals("", n(caja) { copy(x = x + 0.01f, group = 3, locked = true) }); assertEquals("Posición", n(caja) { copy(y = y + 1) }); assertEquals("Tamaño", n(caja) { copy(w = 120f) }); assertEquals("Giro", n(caja) { copy(rotation = 9f) }); assertEquals("Forma", n(caja) { copy(shape = DesignShape.STAR) }); assertEquals("Marco", n(foto) { copy(shape = DesignShape.STAR) })
        assertEquals("Color, Opacidad", n(caja) { copy(color = 1, opacity = 0.5f) }); assertEquals("Mezcla", n(caja) { copy(mix = TopMix.MULTIPLY) }); assertEquals("Efectos", n(caja) { copy(soft = 0.1f) }); assertEquals("Espejo", n(caja) { copy(mirror = true) }); assertEquals("Trazo", n(caja) { copy(trace = com.allthis.ios.data.DesignTrace(listOf("m0 0l5 5"), 2, 10, 10)) })
        // Escribir o cambiar la letra ya cambia la caja: no se dice dos veces. Hacerlo más grande, sí.
        assertEquals("Texto", n(texto) { copy(text = "Otra", h = 160f) }); assertEquals("Letra", n(texto) { copy(bold = true, h = 90f) }); assertEquals("Tamaño", n(texto) { copy(w = 600f, h = 160f, fontSize = 128f) }); assertEquals("Curva", n(texto) { copy(bend = 400f, w = 310f) })
        assertEquals("Otra foto", n(foto) { with(DesignImage("b.png", 50, 50)).copy(w = 220f) }); assertEquals("Foto puesta", ItemPast.changes(foto.copy(file = null), foto).joinToString()); assertEquals("Recorte", n(foto) { copy(cut = "c", x = 320f, w = 100f) }); assertEquals("Recorte corregido", ItemPast.changes(foto.copy(cut = "c"), foto.copy(cut = "d")).joinToString()); assertEquals("Sin recorte", ItemPast.changes(foto.copy(cut = "c"), foto).joinToString())
        assertEquals("Luz y color", n(foto) { copy(light = ItemLight(0.5f)) }); assertEquals("Perspectiva", n(foto) { copy(tilt = ItemTilt(20f)) }); assertEquals("Suelo", n(foto) { copy(floor = ItemFloor(shade = 0.5f)) }); assertEquals("Encuadre", n(foto) { copy(zoom = 2f) }) }

    /** Un número reutilizado no mezcla dos capas, y una recuperada sigue con su historial. */
    @Test fun quitadasYRecuperadas() { val azul = caja.copy(color = 5); val p = listOf(hoja(caja, texto), hoja(azul, texto), hoja(texto), hoja(texto, foto.copy(id = 1))); assertEquals(listOf(ItemPast.ADDED), que(ItemPast(p).of(1))); val g = ItemPast(p).gone(); assertEquals(1, g.size); assertEquals(azul, g[0].item); assertEquals(0, g[0].at)
        val ya = p.last().bring(g[0]); assertEquals(listOf(3, 2, 1), ya.items.map { it.id }); val q = p + ya; assertEquals(emptyList(), ItemPast(q).gone()); val n = ya.items[0].id; assertEquals(listOf(ItemPast.BROUGHT, "Color", ItemPast.OLDEST), que(ItemPast(q).of(n))); assertEquals(caja.color, ItemPast(q).of(n).last().item.color)
        // Quitada otra vez, se ofrece una sola vez. Lo deshecho no cuenta: aquí solo llega hasta ahora.
        assertEquals(1, ItemPast(q + p.last()).gone().size); assertEquals(emptyList(), ItemPast(listOf(hoja(foto.copy(file = null)), hoja())).gone()); assertEquals(listOf(2, 1), ItemPast(listOf(hoja(caja, texto), hoja(caja), hoja())).gone().map { it.item.id }.reversed())
        assertEquals(ItemPast.GONE, ItemPast(listOf(hoja(*Array(20) { caja.copy(id = it + 1, x = it * 10f) }), hoja())).gone().size); assertEquals(1, ItemPast(listOf(hoja(caja), null)).gone().size + ItemPast(listOf(hoja(caja), hoja())).gone().size) }

    /** Si la foto se recorta de otra forma no es un cambio de la capa, y el paso viejo vuelve sobre el mismo sitio. */
    @Test fun conOtraForma() { val a = PhotoLayers.page(1600, 1200).let { it.copy(items = listOf(caja, texto)) }; val a2 = a.copy(items = listOf(caja.copy(color = 5), texto)); val b = PhotoLayers.recast(a2, 1000, 1000); val l = ItemPast(listOf(a, a2, a2, b)).of(1); assertEquals(listOf("Color", ItemPast.OLDEST), que(l)); val debe = PhotoLayers.recast(a, 1000, 1000).items[0]; assertEquals(debe.x, l[1].item.x, 0.01f); assertEquals(debe.w, l[1].item.w, 0.01f); assertEquals(caja.color, l[1].item.color); val g = ItemPast(listOf(a, b.copy(items = b.items.drop(1)))).gone(); assertEquals(debe.y, g.single().item.y, 0.01f) }

    /** De una forma a otra y vuelta: las capas ya no miden lo de antes, y la que vuelve mide como ellas. */
    @Test fun idaYVuelta() { val a = PhotoLayers.page(1600, 1200).let { it.copy(items = listOf(caja, texto)) }; val a2 = a.copy(items = listOf(caja.copy(color = 5), texto)); val b = PhotoLayers.recast(a2, 1000, 1000); val b2 = b.copy(items = listOf(b.items[0], b.items[1].copy(opacity = 0.5f))); val c = PhotoLayers.recast(b2, 1600, 1200); assertTrue(c.items[0].w < caja.w * 0.9f)
        val l = ItemPast(listOf(a, a2, b2, c)).of(1); assertEquals(listOf("Color", ItemPast.OLDEST), que(l)); assertEquals(c.items[0].w, l[1].item.w, 0.01f); assertEquals(c.items[0].x, l[1].item.x, 0.01f)
        val sin = b2.copy(items = b2.items.drop(1)); val fin = PhotoLayers.recast(sin, 1600, 1200); val g = ItemPast(listOf(a, a2, sin, fin)).gone().single(); assertEquals(c.items[0].w, g.item.w, 0.01f); val ya = fin.bring(g); assertEquals(emptyList(), ItemPast(listOf(a, a2, sin, ya)).gone()); assertEquals(listOf(ItemPast.BROUGHT, "Color", ItemPast.OLDEST), que(ItemPast(listOf(a, a2, sin, ya)).of(ya.items[0].id))) }

    /** Adaptar el diseño a otra medida no es un cambio de la capa, y volver a un color de antes no la descoloca. */
    @Test fun diseñoAdaptado() { var h = DesignHistory(listOf(hoja(caja))); h = h.push(hoja(caja.copy(color = 7))); h = h.push(hoja(caja.copy(color = 7, x = 250f, y = 500f, h = 300f), h = 2000)); h = h.push(h.current.edit(1) { it.copy(opacity = 0.5f) }); val l = h.past(h.current.pid).of(1); assertEquals(listOf("Opacidad", "Color", ItemPast.OLDEST), que(l)); l[2].item.let { assertEquals(listOf(250f, 500f, 300f), listOf(it.x, it.y, it.h)); assertEquals(caja.color, it.color); assertEquals(1f, it.opacity) } }

    /** Lo de antes de adaptar era otra cosa: vuelve adaptado igual, sin deformarse ni quedarse con lo de ahora. */
    @Test fun adaptadoYDeOtraForma() { fun ultimo(vararg l: DesignPage) = ItemPast(l.toList(), adapts = true).of(l.last().items[0].id).last().item
        val larga = caja.copy(shape = DesignShape.LINE, w = 400f, h = 20f)
        val e = caja.copy(shape = DesignShape.STAR, w = 300f, h = 300f); val linea = ultimo(hoja(larga), hoja(e), hoja(e.copy(x = 200f, y = 400f, w = 450f, h = 450f), h = 2000)); assertEquals(DesignShape.LINE, linea.shape); assertEquals(20f, linea.w / linea.h, 0.01f); assertEquals(600f, linea.w, 0.1f)
        val c = texto.copy(bend = 400f); val recto = ultimo(hoja(texto), hoja(c), hoja(c.copy(bend = 800f, fontSize = c.fontSize * 2, w = 600f), h = 2000)); assertEquals(0f, recto.bend); assertEquals(texto.fontSize * 2, recto.fontSize, 0.01f); assertEquals(600f, recto.w, 0.01f)
        val m = caja.copy(x = 700f); val sitio = ultimo(hoja(caja), hoja(m), hoja(m.copy(x = 1400f), w = 2000)); assertEquals(400f, sitio.x, 0.01f)
        // Dos adaptaciones seguidas, las dos.
        val dos = ultimo(hoja(caja), hoja(caja.copy(color = 3)), hoja(caja.copy(color = 3, x = 400f, w = 200f), w = 2000), hoja(caja.copy(color = 3, x = 400f, y = 600f, w = 200f, h = 240f), w = 2000, h = 3000)); assertEquals(listOf(400f, 600f, 200f, 240f), listOf(dos.x, dos.y, dos.w, dos.h)); assertEquals(caja.color, dos.color)
        // Quitada antes: entra encajada, entera y centrada, y sigue con su historial.
        val p = listOf(hoja(caja, texto), hoja(caja.copy(color = 3), texto), hoja(texto), hoja(texto.copy(y = 1000f), h = 2000)); val g = ItemPast(p, adapts = true).gone().single(); assertEquals(listOf(200f, 700f, 100f), listOf(g.item.x, g.item.y, g.item.w)); val ya = p + p.last().bring(g); val h = ItemPast(ya, adapts = true).of(ya.last().items[0].id); assertEquals(listOf(ItemPast.BROUGHT, "Color", ItemPast.OLDEST), que(h)); assertEquals(listOf(200f, 700f), h.last().item.let { listOf(it.x, it.y) }) }

    /** Llevarla a otra página no es quitarla; copiarla y quitarla después, sí. */
    @Test fun llevadaAOtraPagina() { var h = DesignHistory(listOf(hoja(caja, texto))); val p0 = h.pages[0].pid; h = h.insert(0, hoja()); val ida = h.carry(setOf(1), 0, 1, copy = false).first; assertEquals(emptyList(), ida.past(p0).gone()); val doble = h.carry(setOf(1), 0, 1, copy = true).first.let { it.push(it.pages[0].minus(1), 0) }; assertEquals(1, doble.past(p0).gone().size)
        // Aunque ya hubiera otra página igual.
        val igual = DesignHistory(listOf(hoja(caja, texto))).let { it.insert(0, it.pages[0]) }; val nueva = igual.carry(setOf(1), 0, null, copy = false).first; assertEquals(3, nueva.pages.size); assertEquals(emptyList(), nueva.past(igual.pages[0].pid).gone()) }

    /** Muchas páginas y muchas quitadas de una vez. */
    @Test fun muchasPaginas() { var h = DesignHistory(listOf(hoja(*Array(100) { caja.copy(id = it + 1, x = it * 9f) }))); val p = h.pages[0].pid; repeat(40) { h = h.insert(0, h.pages[0]) }; h = h.push(h.pages[0].copy(items = emptyList()), 0); val t = System.nanoTime(); assertEquals(ItemPast.GONE, h.past(p).gone().size); val ms = (System.nanoTime() - t) / 1e6; println("HISTORIAL paginas $ms ms"); assertTrue(ms < 500, "$ms") }

    /** Dos iguales quitadas son dos: recuperar una no esconde la otra. */
    @Test fun dosIguales() { val p = listOf(hoja(caja, caja.copy(id = 2), texto.copy(id = 3)), hoja(texto.copy(id = 3))); assertEquals(2, ItemPast(p).gone().size); val una = p + p.last().bring(ItemPast(p).gone()[0]); assertEquals(1, ItemPast(una).gone().size); assertEquals(0, ItemPast(una + una.last().bring(ItemPast(una).gone()[0])).gone().size) }

    /** En un diseño de varias páginas, cada una lleva la suya. */
    @Test fun variasPaginas() { var h = DesignHistory(listOf(hoja(caja))); h = h.push(hoja(caja.copy(color = 7))); h = h.insert(0, hoja(caja)); h = h.push(h.pages[1].copy(items = listOf(caja.copy(x = 400f))), 1); val (p0, p1) = h.pages.map { it.pid }; assertEquals(listOf("Color", ItemPast.OLDEST), que(h.past(p0).of(1))); assertEquals(listOf("Posición", ItemPast.ADDED), que(h.past(p1).of(1))); assertEquals(listOf(ItemPast.ADDED), que(h.undo().past(p1).of(1))) }

    /** Cien pasos con cien capas: se mira al abrir el panel, no puede notarse. */
    @Test fun cienPorCien() { var p = hoja(*Array(100) { caja.copy(id = it + 1, x = it * 9f) }); val l = List(100) { n -> p = p.copy(items = p.items.map { if (it.id == n + 1) it.copy(color = n.toLong()) else it }); p }; val t = System.nanoTime(); assertEquals(2, ItemPast(l).of(50).size); ItemPast(l + hoja()).gone(); val x = List(100) { n -> if (n % 2 == 0) p else hoja(p.items[n]) }; ItemPast(x).of(50); ItemPast(x).gone(); val ms = (System.nanoTime() - t) / 1e6; println("HISTORIAL $ms ms"); assertTrue(ms < 500, "$ms") }

    // ---- la pantalla

    private fun en(s: Screen, w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "emerald", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, s) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.toca(t: String) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(t: String, v: Float) { val n = onNodeWithTag(t); runCatching { n.performScrollTo() }; n.performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; waitForIdle() }
    private fun SkikoComposeUiTest.oye(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()

    private fun archivo(im: BufferedImage) = File(AppDisk.temp(), "f-${System.nanoTime()}.png").also { it.parentFile.mkdirs(); ImageIO.write(im, "png", it) }.path.replace('\\', '/')
    private fun tarde() = BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.paint = java.awt.GradientPaint(0f, 0f, Color(0x3D4E8A), 0f, 620f, Color(0xF7B267)); g.fillRect(0, 0, 1200, 900); g.color = Color(0x2C5F6E); g.fillRect(0, 640, 1200, 260); g.dispose() }
    private fun barca() = BufferedImage(600, 400, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.color = Color(0xBFD9E4); g.fillRect(0, 0, 600, 400); g.color = Color(0xF2F2EA); g.fillPolygon(intArrayOf(290, 290, 470), intArrayOf(40, 260, 260), 3); g.color = Color(0xB5452F); g.fillPolygon(intArrayOf(120, 500, 430, 180), intArrayOf(275, 275, 350, 350), 4); g.dispose() }
    private fun montaje(): PhotoProject { val p = PhotoProjects.create(archivo(tarde()), "Tarde", 1000).getOrThrow(); val b = PhotoProjects.bringBack(p.id, archivo(barca())).getOrThrow(); val h = PhotoLayers.page(1200, 900); val i = Designs.image(h, b.file, b.w, b.h).copy(id = 1); val t = texto.copy(x = 1000f, y = 300f, w = 700f, h = 130f, fontSize = 110f, text = "Verano", color = 0xFFFFFFFF)
        return p.copy(history = p.history.push(PhotoEdit(layers = h.copy(items = listOf(i, t))))).also { PhotoProjects.save(it).getOrThrow() } }
    private fun foto(id: String) = PhotoProjects.load(id).also { assertNull(it.problem) }.project!!.history

    /** Volver una capa atrás deja la otra con lo último que se le hizo; se deshace de una vez. */
    @Test fun enFotos() { val p = montaje(); fun l(n: Int) = foto(p.id).current.layers!!.item(n)!!
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-past"); assertTrue(hay("diseno-pasado-que") && !hay("diseno-pasado-0")); toca("editor-listo"); toca("diseno-h-light"); pon("diseno-luz-exposure", -1f); toca("editor-listo"); toca("diseno-h-opacity"); pon("diseno-opacidad", 0.5f); toca("editor-listo"); toca("editor-atras")
            irACapas(); toca("editor-capa-2"); toca("diseno-h-opacity"); pon("diseno-opacidad", 0.7f); toca("editor-listo"); toca("editor-atras"); irACapas(); toca("editor-capa-1"); toca("diseno-h-past")
            assertEquals("Paso 3 de 3: Opacidad. Así está ahora", oye("diseno-pasado-0")); assertEquals("Paso 2 de 3: Luz y color. Volver aquí", oye("diseno-pasado-1")); val n = foto(p.id).at; toca("diseno-pasado-2"); assertEquals(n + 1, foto(p.id).at); assertNull(l(1).light); assertEquals(1f, l(1).opacity); assertEquals(0.7f, l(2).opacity, 0.01f)
            toca("editor-deshacer"); assertEquals(0.5f, l(1).opacity, 0.01f); assertEquals(-1f, l(1).light!!.exposure) } }

    /** Quitar una capa, seguir trabajando y recuperarla sin perder lo demás. */
    @Test fun recuperarEnFotos() { val p = montaje(); fun capas() = foto(p.id).current.layers?.items.orEmpty()
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-quitar"); irACapas(); toca("editor-capa-2"); toca("diseno-h-opacity"); pon("diseno-opacidad", 0.7f); toca("editor-listo"); toca("editor-atras"); irAFoto("capas"); assertEquals("Recuperar Imagen", oye("diseno-quitada-0")); toca("diseno-quitada-0")
            assertEquals(listOf(DesignKind.IMAGE, DesignKind.TEXT), capas().map { it.kind }); assertEquals(0.7f, capas()[1].opacity, 0.01f); assertTrue(!hay("diseno-quitada-0")); toca("editor-deshacer"); assertEquals(1, capas().size); assertTrue(hay("diseno-quitada-0")); toca("editor-listo")
            // También cuando no queda ninguna.
            irACapas(); toca("editor-capa-2"); toca("diseno-quitar"); assertTrue(capas().isEmpty()); irAFoto("capas"); assertTrue(hay("diseno-quitada-1")); toca("diseno-quitada-0"); assertEquals(DesignKind.TEXT, capas().single().kind)
            // El aviso se queda solo mientras es cierto.
            assertTrue(hay("diseno-quitadas-hecho")); toca("diseno-candado-${capas().single().id}"); assertTrue(!hay("diseno-quitadas-hecho")) } }

    @Test fun enDiseno() { val d = DesignProjects.create("Cartel", hoja(caja, texto)).getOrThrow(); 
        fun h() = DesignProjects.load(d.id).project!!.history
        fun l(n: Int) = h().current.item(n)!!
        en(Screen.Design(d.id)) { espera("diseno-lienzo"); toca("editor-grupo-capas"); toca("diseno-capa-1"); toca("editor-grupo-objeto"); toca("diseno-h-opacity"); pon("diseno-opacidad", 0.5f); toca("diseno-h-past"); assertTrue("Opacidad" in oye("diseno-pasado-0")); toca("diseno-pasado-1"); assertEquals(1f, l(1).opacity); toca("diseno-deshacer"); assertEquals(0.5f, l(1).opacity, 0.01f); toca("diseno-quitar"); assertEquals(1, h().current.items.size)
            toca("editor-grupo-capas"); toca("diseno-quitada-0"); assertEquals(0.5f, h().current.items[0].opacity, 0.01f); assertEquals(2, h().current.items.size); assertTrue(hay("diseno-quitadas-hecho")) } }

    /** Un paso igual que el de ahora se ve, pero no es un botón; volver lo dice, y deshacer quita ese aviso. Una fijada no tiene herramientas. */
    @Test fun igualQueAhora() { val p = montaje(); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-opacity"); pon("diseno-opacidad", 0.5f); pon("diseno-opacidad", 1f); toca("editor-listo"); toca("diseno-h-past"); assertTrue("Igual que ahora" in oye("diseno-pasado-2")); onNodeWithTag("diseno-pasado-2").assertHasNoClickAction(); onNodeWithTag("diseno-pasado-1").assertHasClickAction(); fun dice() = onNodeWithTag("diseno-pasado-que").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
        toca("diseno-pasado-1"); assertTrue("Hecho" in dice()); toca("editor-deshacer"); assertTrue("Toca un paso" in dice())
        // Otro cambio deja los mismos pasos que entonces, pero ya no es lo de antes.
        toca("editor-listo"); toca("diseno-h-opacity"); pon("diseno-opacidad", 0.3f); toca("editor-listo"); toca("diseno-h-past"); assertTrue("Toca un paso" in dice()); toca("editor-listo"); toca("diseno-bloquear"); assertTrue(!hay("diseno-h-past")) } }

    /** La foto que ya se cambió por otra sigue guardada, y al volver se ve. */
    @Test fun volverALaFotoDeAntes() { val p = montaje(); val b = PhotoProjects.bringBack(p.id, archivo(tarde())).getOrThrow(); val q = p.copy(history = p.history.push(p.history.current.let { e -> e.copy(layers = e.layers!!.edit(1) { it.with(DesignImage(b.file, b.w, b.h)) }) })); PhotoProjects.save(q).getOrThrow(); val vieja = p.history.current.layers!!.item(1)!!.file
        en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-past"); assertTrue("Otra foto" in oye("diseno-pasado-0")); toca("diseno-pasado-1"); assertEquals(vieja, foto(p.id).current.layers!!.item(1)!!.file); assertTrue(File(PhotoProjects.path(p.id, vieja!!)).exists()); assertTrue(!hay("diseno-falta-imagen")) } }

    /** Con cien capas no cabe otra: se dice y no se ofrece. */
    @Test fun sinSitio() { val p = montaje(); val e = p.history.current; val h = e.layers!!; val lleno = h.copy(items = listOf(h.items[0]) + List(PhotoLayers.LIMIT - 1) { caja.copy(id = it + 10, x = 100f + it * 10) }); PhotoProjects.save(p.copy(history = p.history.push(e.copy(layers = lleno)))).getOrThrow(); en(Screen.PhotoProject(p.id)) { espera("editor-vista"); irAFoto("capas"); onNodeWithTag("diseno-quitadas-que").assertTextContains("No caben más", substring = true); assertTrue(!hay("diseno-quitada-0")) } }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.saca(n: String) { Thread.sleep(900); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot())[0].captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        for ((w, alto, letra, tema) in listOf(listOf(320, 568, 1f, "emerald"), listOf(430, 932, 1f, "obsidian"), listOf(320, 568, 2f, "sage"), listOf(430, 932, 2f, "emerald"))) { val n = "${w}_${((letra as Float) * 100).toInt()}"; val p = montaje()
            en(Screen.PhotoProject(p.id), w as Int, alto as Int, letra, tema as String, 2f) { espera("editor-vista"); irACapas(); toca("editor-capa-1"); toca("diseno-h-light"); pon("diseno-luz-warmth", 0.8f); toca("editor-listo"); toca("diseno-h-size"); pon("diseno-giro", 12f); toca("editor-listo"); toca("diseno-h-opacity"); pon("diseno-opacidad", 0.6f); toca("editor-listo"); toca("diseno-h-past"); saca("${n}_1_historial"); toca("diseno-pasado-2"); saca("${n}_2_vuelta"); toca("editor-listo"); toca("diseno-quitar"); irAFoto("capas"); onNodeWithTag("diseno-quitada-0").performScrollTo(); saca("${n}_3_quitadas") } } }
}
