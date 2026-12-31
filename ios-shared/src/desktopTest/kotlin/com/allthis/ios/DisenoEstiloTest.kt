package com.allthis.ios

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignFont
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignStyles
import com.allthis.ios.data.Designs
import com.allthis.ios.data.aligned
import com.allthis.ios.data.box
import com.allthis.ios.data.distributed
import com.allthis.ios.data.duplicated
import com.allthis.ios.data.grouped
import com.allthis.ios.data.isGroup
import com.allthis.ios.data.locked
import com.allthis.ios.data.transformed
import com.allthis.ios.data.ungrouped
import com.allthis.ios.data.usedColors
import com.allthis.ios.data.withGroup
import com.allthis.ios.data.without
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignFonts
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Entrega D2: letras, degradados, estilos guardados y trabajar con varios objetos. */
class DisenoEstiloTest {
    @get:Rule val rule = createComposeRule()
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-estilo").toFile().path) }

    private val hoja = DesignPage(1000, 800)
    private fun caja(x: Float, y: Float, w: Float = 100f, h: Float = 60f) = DesignItem(0, DesignKind.SHAPE, x, y, w, h, color = 0xFFCC2020)
    private val tres = hoja.plus(caja(100f, 100f)).plus(caja(300f, 180f, 200f)).plus(caja(800f, 400f, 60f, 200f))
    private val todos = setOf(1, 2, 3)

    @Test fun alinearYDistribuir() {
        assertEquals(listOf(100f, 150f, 80f), tres.aligned(todos, across = -1).items.map { it.x }); assertEquals(listOf(780f, 730f, 800f), tres.aligned(todos, across = 1).items.map { it.x })
        assertEquals(listOf(285f, 285f, 285f), tres.aligned(todos, down = 0).items.map { it.y })
        val d = tres.distributed(todos, true); val b = d.items.map { d.box(setOf(it.id))!! }
        assertEquals(b[1].left - b[0].right, b[2].left - b[1].right, 0.01f); assertEquals(100f, d.item(1)!!.x); assertEquals(800f, d.item(3)!!.x); assertEquals(tres.items.map { it.y }, d.items.map { it.y })
        assertEquals(tres, tres.distributed(setOf(1, 2), true), "con dos no hay nada que repartir")
    }

    @Test fun unGrupoSeMueveEnteroYSeCopiaAparte() {
        val g = tres.grouped(setOf(1, 3)); assertEquals(listOf(2, 1, 3), g.items.map { it.id }); assertEquals(setOf(1, 3), g.withGroup(1)); assertEquals(setOf(2), g.withGroup(2))
        val a = g.aligned(todos, across = -1); assertEquals(700f, a.item(3)!!.x - a.item(1)!!.x, 0.01f, "el grupo no se deshace al alinear")
        val (c, nuevos) = g.duplicated(setOf(1, 3)); assertEquals(2, nuevos.size); assertEquals(nuevos, c.withGroup(nuevos.first())); assertEquals(setOf(1, 3), c.withGroup(1))
        assertEquals(setOf(1), g.ungrouped(setOf(1, 3)).withGroup(1)); assertEquals(listOf(2), g.without(setOf(1, 3)).items.map { it.id })
    }

    @Test fun unGrupoDeUnoNoExisteYUnaParteSeAlinea() {
        val g = tres.grouped(todos)
        assertEquals(0, g.duplicated(setOf(2)).first.item(4)!!.group); assertEquals(setOf(1, 2, 3), g.duplicated(setOf(2)).first.withGroup(1))
        assertTrue(g.without(setOf(1, 2)).items.single().group == 0); assertTrue(tres.grouped(setOf(1, 2)).minus(1).items.none { it.group != 0 }); assertTrue(g.ungrouped(setOf(1, 2)).items.none { it.group != 0 })
        // Al llevarse uno a otro grupo, el que se queda solo sale del suyo.
        assertEquals(0, tres.grouped(setOf(1, 2)).grouped(setOf(2, 3)).item(1)!!.group)
        assertTrue(g.isGroup(todos)); assertTrue(!g.isGroup(setOf(1, 2))); assertEquals(150f, g.aligned(setOf(1, 2), across = -1).item(2)!!.x)
    }

    @Test fun enElLimiteSeParanTodos() {
        val p = DesignPage(16_000, 1_000).plus(caja(1_000f, 500f)).plus(caja(15_000f, 500f)); val ids = setOf(1, 2)
        fun hueco(q: DesignPage) = q.item(2)!!.x - q.item(1)!!.x
        val m = p.transformed(ids, 1f, 0f, 6_000f, 0f); assertEquals(20_000f, m.item(2)!!.x); assertEquals(14_000f, hueco(m)); assertEquals(-20_000f, p.transformed(ids, 1f, 0f, -90_000f, 0f).item(1)!!.x)
        val z = p.transformed(ids, 2f, 0f, 0f, 0f); assertEquals(28_000f, hueco(z), 1f); assertEquals(200f, z.item(1)!!.w)
        val e = p.transformed(ids, 10f, 0f, 0f, 0f); assertEquals(140f, hueco(e) / e.item(1)!!.w, 0.1f)
    }

    /** Un emoji conserva sus colores aunque el texto lleve degradado; las letras, no. */
    @Test fun elDegradadoNoTapaLosEmojis() {
        assertEquals(listOf(2, 5), DesignDraw.emojis("a \uD83C\uDF82 \u2764\uFE0F")); assertEquals(emptyList(), DesignDraw.emojis("Año 2026 \u2764 \uD835\uDC00")); assertEquals(listOf(0), DesignDraw.emojis("\u2B50"))
        val m = medidor()
        fun pinta(texto: String, c2: Long?) = DesignPage(400, 200, items = listOf(DesignDraw.fitted(DesignItem(1, DesignKind.TEXT, 200f, 100f, 400f, 100f, text = texto, fontSize = 100f, color = 0xFF0000FF, color2 = c2), m))).let { DesignDraw.bitmap(it, 400, 200, true, { null }, m) }.px()
        // Rojo sin azul: no sale de un degradado de azul a azul claro.
        fun rojos(l: IntArray) = l.count { (it shr 16 and 255) > 180 && (it and 255) < 110 }
        val liso = rojos(pinta("\uD83C\uDF82\uD83C\uDF4E", null)); assertTrue(liso > 200, "la prueba necesita emojis en color: $liso"); assertEquals(liso.toFloat(), rojos(pinta("\uD83C\uDF82\uD83C\uDF4E", 0xFF00AAFF)).toFloat(), liso * 0.05f)
        assertEquals(0, rojos(pinta("Hola", 0xFF00AAFF)))
    }

    @Test fun ampliarYGirarVariosConservaLaComposicion() {
        val p = tres.transformed(todos, 2f, 0f, 0f, 0f); val a = tres.box(todos)!!; val b = p.box(todos)!!
        assertEquals(a.w * 2, b.w, 0.1f); assertEquals(a.x, b.x, 0.1f); assertEquals(a.y, b.y, 0.1f)
        val q = tres.transformed(setOf(1, 2), 1f, 90f, 0f, 0f); assertEquals(90f, q.item(1)!!.rotation); assertEquals(tres.item(2)!!.x - tres.item(1)!!.x, q.item(2)!!.y - q.item(1)!!.y, 0.1f)
        // Al llegar uno al mínimo, los demás dejan de encoger: la proporción entre ellos se mantiene.
        val m = tres.transformed(todos, 0.001f, 0f, 0f, 0f); assertEquals(2f, m.item(2)!!.w / m.item(1)!!.w, 0.01f); assertTrue(m.items.minOf { minOf(it.w, it.h) } >= Designs.MIN_ITEM - 0.01f)
    }

    @Test fun siUnoEstaFijadoNoSeMueveNinguno() {
        val f = tres.locked(setOf(2), true)
        assertEquals(f, f.aligned(todos, across = 0)); assertEquals(f, f.distributed(todos, true)); assertEquals(f, f.transformed(todos, 2f, 10f, 5f, 5f)); assertEquals(f, f.without(todos)); assertEquals(f, f.grouped(todos))
        assertEquals(tres, f.locked(todos, false))
    }

    private fun medidor(): TextMeasurer { lateinit var m: TextMeasurer; rule.setContent { m = rememberTextMeasurer() }; rule.waitForIdle(); return m }
    private fun ImageBitmap.px(): IntArray = IntArray(width * height).also { readPixels(it) }

    @Test fun losDegradadosVanDeBordeABordeEnTextoFormaYFondo() {
        val m = medidor(); val h = DesignPage(200, 100, 0xFFFF0000, background2 = 0xFF0000FF, gradient = 0f)
        val f = DesignDraw.bitmap(h, 200, 100, true, { null }, m).px(); assertTrue((f[50 * 200] shr 16 and 255) > 250); assertTrue((f[50 * 200 + 199] and 255) > 250); assertEquals(f[0], f[99 * 200], "a 0° no cambia de arriba abajo")
        val s = DesignDraw.bitmap(DesignPage(200, 100, null).plus(DesignItem(0, DesignKind.SHAPE, 100f, 50f, 200f, 100f, color = 0xFFFF0000, color2 = 0xFF0000FF, gradient = 90f, opacity = 0.5f)), 200, 100, false, { null }, m).px()
        assertTrue((s[100] shr 16 and 255) > 245 && (s[99 * 200 + 100] and 255) > 245); assertTrue((s[100] ushr 24) in 126..129)
        val t = DesignDraw.bitmap(DesignPage(400, 100, null).plus(DesignItem(0, DesignKind.TEXT, 200f, 50f, 400f, 100f, text = "MMMMMMMM", fontSize = 60f, bold = true, color = 0xFFFF0000, color2 = 0xFF0000FF)), 400, 100, false, { null }, m).px()
        val tinta = t.indices.filter { t[it] ushr 24 == 255 }; val izq = t[tinta.minBy { it % 400 }]; val der = t[tinta.maxBy { it % 400 }]
        assertTrue((izq shr 16 and 255) > (izq and 255) && (der and 255) > (der shr 16 and 255), "las letras van del rojo al azul"); assertEquals(0, t[0], "fuera de las letras no se pinta nada")
    }

    @Test fun laLetraLaSeparacionYLasLineasCambianElTexto() {
        val m = medidor(); val base = DesignItem(0, DesignKind.TEXT, 200f, 100f, 400f, 100f, text = "Hola a todos", fontSize = 40f)
        fun ancho(i: DesignItem) = DesignDraw.layout(i, m).getLineRight(0) - DesignDraw.layout(i, m).getLineLeft(0)
        assertTrue(ancho(base.copy(spacing = 0.2f)) > ancho(base) + 60f)
        val dos = base.copy(text = "Hola\nHola"); assertTrue(DesignDraw.fitted(dos.copy(line = 2f), m).h > DesignDraw.fitted(dos, m).h * 1.15f)
        val otras = DesignFonts.available(); assertTrue(DesignFont.SYSTEM in otras && otras.size > 2, "$otras")
        otras.filter { it != DesignFont.SYSTEM }.forEach { assertNotEquals(ancho(base), ancho(base.copy(font = it)), "$it se dibuja con la del sistema") }
        // Una que no está aquí: se dibuja con la del sistema y no falla.
        DesignFont.entries.filter { it !in otras }.forEach { assertEquals(ancho(base), ancho(base.copy(font = it))) }
        assertNull(com.allthis.ios.ui.systemFamily(listOf("Letra que no existe")))
    }

    @Test fun losEstilosSeGuardanSeAplicanYNoSePierden() {
        val t = Designs.text(hoja, "Hola").copy(color = 0xFF112233, color2 = 0xFF445566, font = DesignFont.GEORGIA, spacing = 0.1f, italic = true)
        val e = DesignStyles.add("Títulos", t).getOrThrow().single(); assertEquals(listOf(e), DesignStyles.load().getOrThrow())
        val otro = Designs.text(hoja, "Otro"); e.on(otro).let { assertEquals("Otro", it.text); assertEquals(otro.fontSize, it.fontSize); assertEquals(DesignFont.GEORGIA, it.font); assertEquals(0xFF445566, it.color2) }
        e.on(caja(1f, 1f)).let { assertEquals(0xFF112233, it.color); assertEquals(100f, it.w); assertEquals(DesignFont.SYSTEM, it.font) }
        // El estilo de una forma no le cambia la letra a un texto.
        assertEquals(DesignFont.GEORGIA, DesignStyles.add("Forma", caja(1f, 1f)).getOrThrow().last().on(t).font)
        assertEquals(1, DesignStyles.remove(e.id).getOrThrow().size); assertTrue(DesignProjects.list().isEmpty(), "el archivo de estilos no es un diseño")
        val f = File(DesignProjects.root(), "estilos.json"); f.writeText("[{roto"); assertTrue(DesignStyles.load().isFailure); assertTrue(DesignStyles.add("x", t).isFailure); assertEquals("[{roto", f.readText())
    }

    @Test fun losDisenosDeD1SeAbrenYLosMasNuevosNoSeTocan() {
        val p = DesignProjects.create("Viejo", 1000, 800, 1).getOrThrow(); val f = File(DesignProjects.path(p.id, DesignProjects.FILE))
        val d1 = """{"id":"${p.id}","name":"Viejo","createdAt":1,"updatedAt":1,"history":{"states":[{"width":1000,"height":800,"items":[{"id":1,"kind":"TEXT","x":10.0,"y":10.0,"w":50.0,"h":20.0,"text":"Hola"}]}]},"version":1}"""
        f.writeText(d1); val e = DesignProjects.load(p.id).project!!; assertEquals("Hola", e.page.items.single().text); assertEquals(DesignFont.SYSTEM, e.page.items.single().font)
        DesignProjects.save(e).getOrThrow(); assertTrue("\"version\":7" in f.readText())
        f.writeText(d1.replace("\"version\":1", "\"version\":9").replace("TEXT", "HOLOGRAMA")); assertTrue("más nueva" in DesignProjects.load(p.id).problem!!)
        f.writeText(d1.replace("TEXT", "HOLOGRAMA")); assertTrue("dañado" in DesignProjects.load(p.id).problem!!)
    }

    @Test fun losColoresDelDiseno() {
        assertEquals(listOf(0xFFCC2020, 0xFFFFFFFF), tres.usedColors()); assertTrue(Designs.palettes.all { it.second.size == 5 }); assertNotNull(AppDisk.documents())
    }
}
