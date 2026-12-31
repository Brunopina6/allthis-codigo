package com.allthis.ios

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import com.allthis.ios.data.ArtShelf
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.Designs
import com.allthis.ios.data.artTemplates
import com.allthis.ios.ui.DesignDraw
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Entrega 5 del catálogo: plantillas con fondos, dibujos, formas y efectos. Leerse, no pisarse y caber lo comprueba DisenoPlantillasTest con todas. */
class DisenoPlantillasArteTest {
    @get:Rule val rule = createComposeRule()
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-plantillas-arte").toFile().path); runBlocking { assertTrue(ArtShelf.load()) } }

    @Test fun losDibujosExistenYNoSeDeforman() {
        val mal = mutableListOf<String>()
        for (t in artTemplates + com.allthis.ios.data.eventTemplates + com.allthis.ios.data.logoTemplates) for (p in t.pages()) for (i in p.items) { val id = i.art ?: continue; val a = ArtShelf.find(id)
            if (a == null) mal += "${t.id}: no existe $id" else if (abs(i.w / i.h / (a.w / a.h.toFloat()) - 1) > 0.01f) mal += "${t.id}: $id mide ${a.w} ${a.h}" }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
        // Todas usan de verdad algo del catálogo nuevo.
        for (t in artTemplates) assertTrue(t.pages().any { p -> p.back != null || p.items.any { it.art != null || it.shadow != null || it.edge > 0 || it.shape.d != null } }, t.id)
    }

    /** Sobre un motivo o un dibujo, un texto suelto podría no leerse: debajo tiene que haber una placa lisa que lo contenga. */
    @Test fun elTextoNoVaSueltoSobreUnMotivoNiUnDibujo() {
        lateinit var m: TextMeasurer; rule.setContent { m = rememberTextMeasurer() }; rule.waitForIdle()
        val mal = mutableListOf<String>()
        for (t in artTemplates + com.allthis.ios.data.eventTemplates) for (p in t.pages().map { DesignDraw.fitted(it, m) }) p.items.forEachIndexed { n, i -> if (i.kind == DesignKind.TEXT) {
            // Uno en curva: solo por donde van sus letras, y eso lo mira DisenoPlantillasTest.
            if (i.bend != 0f) return@forEachIndexed
            val debajo = p.items.take(n).filter { it.kind != DesignKind.TEXT && it.hits(i.x, i.y) }.lastOrNull()
            if (debajo == null && p.back != null) mal += "${t.id}: «${i.text}» sobre el motivo"
            // La caja del texto, entera: las cuatro esquinas dentro de su placa.
            if (debajo != null && debajo.art == null && p.back != null) { val a = i.rotation * kotlin.math.PI / 180
                val fuera = listOf(-1, 1).any { sx -> listOf(-1, 1).any { sy -> val dx = sx * i.w / 2; val dy = sy * i.h / 2
                    !debajo.hits((i.x + dx * kotlin.math.cos(a) - dy * kotlin.math.sin(a)).toFloat(), (i.y + dx * kotlin.math.sin(a) + dy * kotlin.math.cos(a)).toFloat(), 1f) } }
                if (fuera) mal += "${t.id}: «${i.text}» se sale de su placa" }
            if (debajo?.art != null) mal += "${t.id}: «${i.text}» sobre ${debajo.art}"
            p.items.drop(n + 1).firstOrNull { it.kind != DesignKind.TEXT && it.hits(i.x, i.y) }?.let { mal += "${t.id}: «${i.text}» tapado" }
        } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }

    @Test fun seGuardanYSeAbrenIguales() {
        lateinit var m: TextMeasurer; rule.setContent { m = rememberTextMeasurer() }; rule.waitForIdle()
        for (t in artTemplates) { val hojas = t.pages().map { DesignDraw.fitted(it, m) }; val p = DesignProjects.create(t.name, hojas).getOrThrow(); val q = DesignProjects.load(p.id).project!!
            assertEquals(p, q, t.id); assertEquals(hojas.map { h -> h.items.map { Designs.sane(it) } }, hojas.map { it.items }, "${t.id}: abrirla no la cambia") }
        assertEquals(DesignTemplates.all.size, DesignTemplates.all.map { it.id }.toSet().size)
        if (System.getenv("SIN_CAPTURAS") != null) return
        val dir = File("build/capturas-plantillas").apply { mkdirs() }
        for (t in artTemplates) for ((k, colores) in listOf(t.palette, if (t.palette == "Noche") "Bosque" else "Noche").withIndex()) t.pages(colores).forEach { hoja -> val p = DesignDraw.fitted(hoja, m); val e = 460f / maxOf(p.width, p.height)
            val b = DesignDraw.bitmap(p, (p.width * e).toInt(), (p.height * e).toInt(), false, { null }, m); File(dir, "${t.id}_${p.pid}_$k.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(b.asSkiaBitmap()).encodeToData()!!.bytes) }
    }
}
