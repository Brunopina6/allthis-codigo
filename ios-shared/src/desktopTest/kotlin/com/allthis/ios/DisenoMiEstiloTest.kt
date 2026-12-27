package com.allthis.ios

import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignAlign
import com.allthis.ios.data.DesignFont
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignKit
import com.allthis.ios.data.DesignKitData
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignSpot
import com.allthis.ios.data.DesignTones
import com.allthis.ios.data.KitColors
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Entrega D5: «Mi estilo» en el disco y sus cuentas de color. */
class DisenoMiEstiloTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-estilo").toFile().path); DesignKit.load() }
    private val archivo get() = File(DesignProjects.root(), "mi-estilo/estilo.json")
    private fun kit() = DesignKit.load().getOrThrow()

    @Test fun seGuardaConSusTopes() {
        assertEquals(DesignKitData(), kit()); repeat(12) { assertNull(DesignKit.color(0xFF000000 + it)) }; assertTrue("12" in DesignKit.color(0xFFABCDEF)!!); assertNotNull(DesignKit.color(0xFF000003))
        assertNull(DesignKit.color(0xFFABCDEF, instead = 0xFF000003)); assertEquals(0xFFABCDEF, kit().colors[3], "en su mismo sitio"); assertNotNull(DesignKit.color(0xFFABCDEF, instead = 0xFF000004)); assertNull(DesignKit.color(0xFFABCDEF, instead = 0xFFABCDEF)); assertNull(DesignKit.removeColor(0xFFABCDEF)); assertEquals(11, kit().colors.size)
        assertNull(DesignKit.font(true, DesignFont.DIDOT)); assertEquals(DesignFont.DIDOT, kit().title); assertEquals(kit(), DesignKit.state.value.getOrThrow()); assertTrue(DesignProjects.list().isEmpty(), "no es un diseño")
        repeat(10) { assertNull(DesignKit.addLogo(DesignKit.bringLogo(FotoFicticia.archivo(20, 10)).getOrThrow())) }; val otro = DesignKit.bringLogo(FotoFicticia.archivo(20, 10)).getOrThrow(); assertTrue("10" in DesignKit.addLogo(otro)!!); assertTrue(!AppDisk.exists(DesignProjects.path(DesignKit.ID, otro.file)), "la copia que no entra no se queda")
    }

    @Test fun loIlegibleNoSePisa() {
        archivo.parentFile.mkdirs()
        for (malo in listOf("{roto", """{"logos":[{"file":"../../datos.json","width":1,"height":1}]}""", """{"logos":[{"file":"img-1.png","width":0,"height":1}]}""")) {
            archivo.writeText(malo); assertTrue(DesignKit.load().isFailure, malo); assertNotNull(DesignKit.color(0xFF123456)); assertNotNull(DesignKit.removeLogo("img-1.png")); assertNotNull(DesignKit.addLogo(DesignKit.bringLogo(FotoFicticia.archivo(20, 10)).getOrThrow())); assertEquals(malo, archivo.readText())
        }
    }

    @Test fun elLogoSeCopiaYEntraEnLaEsquina() {
        val l = DesignKit.bringLogo(FotoFicticia.archivo(200, 100)).getOrThrow(); DesignKit.addLogo(l); val p = DesignProjects.create("X", 1000, 800).getOrThrow(); val c = DesignProjects.addLogo(p.id, l).getOrThrow(); assertTrue(c.file != l.file)
        assertNull(DesignProjects.placeImage(p.id, c, DesignSpot(null, null, 0, logo = true))); DesignProjects.load(p.id).project!!.page.items.single().let { assertEquals(192f, it.w, 0.1f); assertEquals(96f, it.h, 0.1f); assertEquals(960f, it.x + it.w / 2, 0.1f); assertEquals(760f, it.y + it.h / 2, 0.1f) }
        DesignKit.removeLogo(l.file); assertTrue(AppDisk.exists(DesignProjects.path(p.id, c.file))); assertTrue(DesignProjects.addLogo(p.id, l).isFailure); assertTrue(DesignProjects.addLogo("d9-1", l).isFailure)
    }

    @Test fun losColoresSeRepartenPorClaridad() {
        for (l in listOf(listOf(0xFFEF6F6C), listOf(0xFFFFFFFF), listOf(0xFF000000), listOf(0xFF00FF00, 0xFFFF00FF))) KitColors.five(l).let { t -> assertEquals(5, t.size); assertEquals(t, t.sortedBy(DesignTones::light), "$l"); assertTrue(DesignTones.contrast(t[0], t[4]) >= 10) }
        val tonos = listOf(0xFF101010, 0xFF505050, 0xFF909090, 0xFFC0C0C0, 0xFFF8F8F8)
        KitColors.match(listOf(0xFFFFFFFF, 0xFF222222, 0xFFFEFEFE), tonos).let { assertEquals(3, it.values.toSet().size, "distintos siguen distintos"); assertEquals(0xFFF8F8F8, it[0xFFFFFFFF]) }
        assertEquals(tonos, KitColors.match(listOf(0xFF000000, 0xFF000001, 0xFF000002, 0xFF000003, 0xFF000004), tonos).toList().sortedBy { it.first }.map { it.second }); assertTrue(KitColors.match(List(30) { 0xFF000000 + it * 0x080808 }, tonos).values.all { it in tonos }); assertTrue(KitColors.match(emptyList(), tonos).isEmpty())
    }

    /** El fondo de un texto es lo que tiene debajo de verdad, no la caja de la forma más cercana. */
    @Test fun elFondoEsElQueHayDebajo() {
        fun texto(x: Float, y: Float, w: Float) = DesignItem(2, DesignKind.TEXT, x, y, w, 40f, color = 0xFF1A1A1A, text = "Hola", fontSize = 30f)
        val k = DesignKitData(listOf(0xFF7A1FA2, 0xFFF7D9FF))
        for (forma in DesignShape.entries) { val f = DesignItem(1, DesignKind.SHAPE, 500f, 500f, 800f, 800f, color = 0xFF1A1A1A, shape = forma)
            for ((x, y) in listOf(160f to 135f, 500f to 500f, 840f to 135f)) { val r = k.on(listOf(DesignPage(1000, 1000, 0xFFFFFFFF, listOf(f, texto(x, y, 60f))))).single(); val dentro = f.covers(x, y)
                // Las que llevan su contorno se comparan punto por punto con lo pintado en DisenoDibujosTest.
                if (forma.d == null) assertEquals(forma == DesignShape.RECT || forma == DesignShape.LINE || forma == DesignShape.ROUND || x == 500f, dentro, "$forma $x"); assertTrue(DesignTones.contrast(r.items[1].color, if (dentro) r.items[0].color else r.background!!) >= 4.5, "$forma $x") } }
        assertTrue(!DesignItem(1, DesignKind.SHAPE, 500f, 500f, 800f, 800f, shape = DesignShape.ROUND).covers(105f, 105f)); assertTrue(DesignItem(1, DesignKind.SHAPE, 500f, 500f, 800f, 800f, shape = DesignShape.STAR).covers(500f, 120f)); assertTrue(!DesignItem(1, DesignKind.SHAPE, 500f, 500f, 800f, 800f, shape = DesignShape.STAR).covers(250f, 250f))
        // Alineado a la izquierda en una caja ancha: las letras están en el borde, no en el centro.
        val r = k.on(listOf(DesignPage(1000, 1000, 0xFFFFFFFF, listOf(DesignItem(1, DesignKind.SHAPE, 700f, 500f, 500f, 200f, color = 0xFF1A1A1A), texto(500f, 500f, 900f).copy(align = DesignAlign.LEFT))))).single(); assertTrue(DesignTones.contrast(r.items[1].color, r.background!!) >= 4.5)
    }

    @Test fun unTituloEncogidoSigueSiendoTitulo() {
        val i = DesignItem(1, DesignKind.TEXT, 500f, 500f, 600f, 90f, text = "Largo", fontSize = 30f, room = 90f, roomFont = 90f); val k = DesignKitData(title = DesignFont.DIDOT, body = DesignFont.GEORGIA)
        assertEquals(listOf(DesignFont.DIDOT, DesignFont.GEORGIA), k.on(listOf(DesignPage(1000, 1000, null, listOf(i, i.copy(id = 2, room = 0f, roomFont = 0f))))).single().items.map { it.font })
    }

    @Test fun unDisenoHechoCambiaSinDejarDeLeerse() {
        fun texto(id: Int, y: Float, c: Long, s: Float) = DesignItem(id, DesignKind.TEXT, 500f, y, 600f, 100f, color = c, text = "T$id", fontSize = s)
        val foto = DesignItem(1, DesignKind.IMAGE, 500f, 100f, 1000f, 200f, file = "img-1.png", fileW = 10, fileH = 10)
        val p = DesignPage(1000, 1000, 0xFFFFFFFF, listOf(foto, texto(2, 100f, 0xFFFFFFFF, 100f), DesignItem(3, DesignKind.SHAPE, 500f, 500f, 800f, 200f, color = 0xFFFFD23F, color2 = 0xFFFFF4E0), texto(4, 500f, 0xFFEE4266, 30f), texto(5, 800f, 0xFFEE4266, 30f), texto(6, 900f, 0xFF123456, 90f).copy(locked = true)))
        val k = DesignKitData(listOf(0xFF7A1FA2, 0xFFF7D9FF), DesignFont.DIDOT, DesignFont.GEORGIA); val q = k.on(listOf(p, p.copy(pid = 1))); assertEquals(q[0].items, q[1].items); val r = q[0]
        assertEquals(foto, r.item(1)); assertEquals(p.item(6), r.item(6), "lo fijado no cambia"); assertEquals(listOf(DesignFont.DIDOT, DesignFont.GEORGIA, DesignFont.GEORGIA), listOf(2, 4, 5).map { r.item(it)!!.font })
        listOf(r.item(3)!!.color, r.item(3)!!.color2!!).forEach { assertTrue(DesignTones.contrast(r.item(4)!!.color, it) >= 4.5) }; assertTrue(DesignTones.contrast(r.item(5)!!.color, r.background!!) >= 4.5); assertEquals(p.items.map { it.copy(color = 0, color2 = null, font = DesignFont.SYSTEM) }, r.items.map { it.copy(color = 0, color2 = null, font = DesignFont.SYSTEM) }, "solo color y letra")
        // Al azar: todo texto que no va sobre una foto se lee, y ponerlo dos veces da lo mismo.
        val azar = java.util.Random(3); fun c() = 0xFF000000 or azar.nextInt(0x1000000).toLong()
        repeat(300) { n ->
            val d = DesignPage(1000, 1000, c(), listOf(DesignItem(1, DesignKind.SHAPE, 500f, 500f, 800f, 200f, color = c(), color2 = if (n % 2 == 0) c() else null), texto(2, 500f, c(), if (n % 3 == 0) 100f else 30f), texto(3, 900f, c(), 30f), texto(4, 560f, c(), 100f), texto(5, 120f, c(), 100f), texto(6, 220f, c(), 30f).copy(locked = true)), if (n % 4 == 0) c() else null)
            val kk = DesignKitData(List(1 + n % 6) { c() }); val e = kk.on(listOf(d)).single(); val f = e.item(1)!!; val chico = if (n % 3 == 0) 3.0 else 4.5
            listOfNotNull(f.color, f.color2).forEach { assertTrue(DesignTones.contrast(e.item(4)!!.color, it) >= 3.0, "caso $n, el otro"); assertTrue(DesignTones.contrast(e.item(2)!!.color, it) >= chico, "caso $n") }; listOfNotNull(e.background, e.background2).forEach { assertTrue(DesignTones.contrast(e.item(3)!!.color, it) >= 4.5, "caso $n, fondo") }
            fun lee(q: DesignPage) = listOfNotNull(q.background, q.background2).minOf { DesignTones.contrast(q.item(6)!!.color, it) }
            assertTrue(lee(e) >= minOf(4.5, lee(d)) - 0.01, "caso $n, el fijado: ${lee(d)} -> ${lee(e)}"); assertEquals(d.item(6), e.item(6))
            assertEquals(e, kk.on(listOf(e)).single(), "caso $n, dos veces")
        }
        assertEquals(q, k.on(q), "ponerlo dos veces no cambia nada más"); assertEquals(listOf(p), DesignKitData().on(listOf(p))); assertEquals(null, k.on(listOf(p.copy(background = null)))[0].background)
    }
}
