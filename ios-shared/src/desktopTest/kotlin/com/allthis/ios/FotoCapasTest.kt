package com.allthis.ios

import com.allthis.ios.data.*
import com.allthis.ios.ui.marking
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** AllEdit, E4 (primera parte): textos, dibujos y formas dentro del proyecto de una foto. Aún no se dibujan ni se añaden desde la pantalla. */
class FotoCapasTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-capas").toFile().path) }

    private val base = PhotoLayers.page(1200, 900)
    private val capas = base.plus(Designs.text(base, "Verano").copy(x = 500f, y = 300f)).plus(Designs.shape(base, DesignShape.STAR).copy(x = 1500f, y = 1000f, rotation = 20f, color = 0xFFF4C430))
    private fun proyecto() = PhotoProjects.create(FotoFicticia.archivo(1200, 900), "Ficticia", 1_000).getOrThrow()
    private fun PhotoProject.con(e: PhotoEdit) = copy(history = history.push(e)).also { PhotoProjects.save(it).getOrThrow() }
    private fun texto(p: PhotoProject) = File(PhotoProjects.dir(p.id), PhotoProjects.FILE)
    private fun version(p: PhotoProject) = Regex("\"version\"\\s*:\\s*(\\d+)").find(texto(p).readText())!!.groupValues[1].toInt()

    @Test fun seGuardanYVuelvenIguales() {
        val p = proyecto().con(PhotoEdit(exposure = 0.3f, layers = capas)); assertEquals(3, version(p)); val q = PhotoProjects.load(p.id)
        assertNull(q.problem); assertEquals(p.history, q.project!!.history); assertEquals(capas, q.project!!.history.current.layers); assertNull(q.project!!.history.undo().current.layers)
        // Deshacer no quita la versión: rehacer las necesita.
        PhotoProjects.save(p.copy(history = p.history.undo())).getOrThrow(); assertEquals(3, version(p)); assertEquals(capas, PhotoProjects.load(p.id).project!!.history.redo().current.layers)
    }

    /** Una foto sin capas se escribe como siempre: la IPA anterior la sigue abriendo. */
    @Test fun sinCapasElArchivoNoCambia() {
        val p = proyecto().con(PhotoEdit(exposure = 0.3f)); assertEquals(1, version(p)); assertTrue("layers" !in texto(p).readText())
        val q = p.con(PhotoEdit(fx = PhotoFx(grain = 0.2f))); assertEquals(2, version(q)); assertTrue("layers" !in texto(q).readText())
        val vacia = proyecto().con(PhotoEdit(exposure = 0.1f, layers = base)); assertEquals(1, version(vacia)); assertNull(vacia.history.current.layers); assertTrue(PhotoEdit(layers = base).isOriginal)
    }

    @Test fun quienLasConservaYQuienNo() {
        val e = PhotoEdit(turns = 1, zoom = 2f, exposure = 0.4f, layers = capas); assertTrue(!e.isOriginal)
        assertEquals(capas, e.withoutShape().layers); assertEquals(capas, e.withoutColor().layers); assertEquals(capas, e.wearing(PhotoEdit(warmth = 0.5f)).layers); assertEquals(capas, e.turned(true).layers); assertEquals(capas, e.mirrored().layers)
        assertNull(e.look().layers); assertNull(e.marking().layers); assertNull(e.onlyShape().layers); assertNull(e.paint()!!.layers)
        assertNull(PhotoEdit().wearing(e).layers, "las capas de una foto no pasan a otra")
    }

    /** Un proyecto que pide algo imposible se enseña como dañado y no se toca. */
    @Test fun loQueNoCuadraNoSeToca() {
        val malas = listOf(capas.copy(items = capas.items + capas.items), capas.copy(width = 0), base.copy(items = listOf(DesignItem(1, DesignKind.IMAGE, 1f, 1f, 9f, 9f, file = "../fuera.jpg", fileW = 9, fileH = 9))),
            base.copy(items = List(PhotoLayers.LIMIT + 1) { capas.items[0].copy(id = it + 1) }))
        for ((n, m) in malas.withIndex()) { assertTrue(!PhotoLayers.safe(m), "$n"); val p = proyecto().con(PhotoEdit(layers = capas)); val bien = kotlinx.serialization.json.Json.encodeToString(DesignPage.serializer(), capas); val f = texto(p)
            fun dentro(d: DesignPage) = kotlinx.serialization.json.Json.encodeToString(kotlinx.serialization.serializer<String>(), kotlinx.serialization.json.Json.encodeToString(DesignPage.serializer(), d))
            assertTrue(dentro(capas) in f.readText(), bien); f.writeText(f.readText().replace(dentro(capas), dentro(m))); val antes = f.readText(); val r = PhotoProjects.load(p.id)
            assertNull(r.project, "$n"); assertTrue("dañado" in r.problem!!); assertEquals(antes, f.readText()) }
        val p = proyecto().con(PhotoEdit(layers = capas)); val f = texto(p); f.writeText(f.readText().replace("\"version\":3", "\"version\":4")); assertTrue("más nueva" in PhotoProjects.load(p.id).problem!!)
    }

    @Test fun alCambiarDeFormaQuedanDondeEstaban() {
        assertEquals(2048 to 1536, base.width to base.height); assertSame(capas, PhotoLayers.recast(capas, 4000, 3000)); assertSame(capas, PhotoLayers.recast(capas, 1599, 1200), "un píxel de redondeo no es otra forma")
        for ((w, h) in listOf(1000 to 1000, 900 to 1600, 1600 to 900, 5000 to 500)) { val n = PhotoLayers.recast(capas, w, h); val a = PhotoLayers.place(capas, w, h); val b = PhotoLayers.place(n, w, h)
            assertNotEquals(capas, n); assertEquals(capas.items.map { it.id }, n.items.map { it.id })
            capas.items.zip(n.items).forEach { (i, j) -> val cerca = maxOf(w, h) / 400f
                assertTrue(abs(a.left + i.x * a.k - b.left - j.x * b.k) < cerca && abs(a.top + i.y * a.k - b.top - j.y * b.k) < cerca, "$w×$h"); assertTrue(abs(i.w * a.k - j.w * b.k) < cerca); if (i.kind == DesignKind.TEXT) assertTrue(abs(i.fontSize * a.k - j.fontSize * b.k) < cerca); assertEquals(i.rotation, j.rotation) } }
    }

    /** Mientras no se dibujen, exportar lo dice en vez de dar una foto sin el texto. */
    @Test fun noSeExportaSinEllas() = runBlocking {
        val p = proyecto().con(PhotoEdit(layers = capas)); val r = PhotoExport.render(p, ExportSize.entries.first(), ExportQuality.entries.first()); assertNull(r.path); assertEquals(PhotoLayers.NOT_YET, r.error)
        assertTrue(File(AppDisk.temp()).walk().none { it.name.startsWith("AllThis-Ficticia") })
    }
}
