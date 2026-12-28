package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runSkikoComposeUiTest
import com.allthis.ios.data.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AllEdit, E1 (parte sin pantalla): la lista común de fotos, vídeos y diseños, y el bloqueo de los tres editores. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AllEditListaTest {
    private lateinit var raiz: File
    @Before fun antes() {
        raiz = kotlin.io.path.createTempDirectory("allthis-alledit").toFile(); System.setProperty("allthis.ios.dir", raiz.path)
        VideoEngine.fake = VideoFicticio(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    @After fun luego() { VideoEngine.fake = null; NodeLock.lockAll(); Biometrics.available = null; Biometrics.succeed = true }

    private fun foto(n: String, t: Long) = PhotoProjects.create(FotoFicticia.archivo(), n, t).getOrThrow().id
    private fun video(n: String, t: Long) = VideoProjects.create(listOf(VideoFicticio.archivo(75.0)), n, t).first.getOrThrow().id
    private fun diseno(n: String, t: Long) = DesignProjects.create(n, 1080, 1350, t).getOrThrow().id
    private fun todos() = Studio.merge(StudioKind.entries.map(Studio::list))
    private fun huella() = raiz.walkTopDown().filter { it.isFile }.associate { it.relativeTo(raiz).path to (Digests.fileSha256(it.path.replace('\\', '/')) to it.lastModified()) }

    @Test fun juntosPorFechaYSinTocarNada() {
        val f1 = foto("Foto 1", 1_000); val v1 = video("Vídeo 1", 2_000); val d1 = diseno("Diseño 1", 3_000); val f2 = foto("Foto 2", 4_000); val v2 = video("Vídeo 2", 5_000); val d2 = diseno("Diseño 2", 6_000)
        val roto = foto("Se rompe", 4_500); File(PhotoProjects.dir(roto), "proyecto.json").writeText("{ esto no es un proyecto")
        val antes = huella(); assertTrue(antes.size >= 14)
        val l = todos()
        assertEquals(listOf(d2, v2, roto, f2, d1, v1, f1), l.map { it.id }, "el dañado va por la fecha de su identificador, no al final")
        assertEquals(antes, huella(), "listar no cambia ningún archivo")
        val x = l.first { it.id == roto }; assertNull(x.name); assertTrue(!x.problem.isNullOrBlank()); assertEquals(4_500, x.changed)
        assertEquals(StudioItem(StudioKind.VIDEO, v1, "Vídeo 1", 2_000, "1:15", null), l.first { it.id == v1 })
        assertEquals("1080 × 1350", l.first { it.id == d1 }.detail); assertNull(l.first { it.id == f1 }.detail)
    }

    @Test fun vacioYMismaFecha() {
        assertEquals(emptyList(), todos()); val d = diseno("D", 9_000); val v = video("V", 9_000); val f = foto("F", 9_000)
        assertEquals(listOf(v, f, d), todos().map { it.id }); assertEquals(0, Studio.born("d-1")); assertEquals(0, Studio.born("")); assertEquals(1766000000000, Studio.born("p1766000000000-0042"))
    }

    @Test fun lasFechasSeDicenComoSiempre() {
        fun ms(s: String) = Time.millis(kotlinx.datetime.LocalDateTime.parse(s))
        val ahora = ms("2026-01-01T10:00:00")
        assertEquals("Hoy, 9:05", Studio.date(ms("2026-01-01T09:05:00"), ahora)); assertEquals("Ayer, 23:59", Studio.date(ms("2025-12-31T23:59:00"), ahora))
        assertEquals("24 dic 2025", Studio.date(ms("2025-12-24T12:00:00"), ahora)); assertEquals("24 dic", Studio.date(ms("2025-12-24T12:00:00"), ms("2025-12-28T10:00:00"))); assertNull(Studio.date(0, ahora))
    }

    /** Con la sección protegida, ninguna entrada enseña un proyecto sin Face ID; sin protegerla, todo se abre como siempre. */
    @Test fun protegidaPideFaceIdEnTodasLasEntradas() {
        val f = foto("Privada", 1_000); val v = video("Privado", 2_000); val d = diseno("Secreto", 3_000)
        val casos = listOf(Screen.PhotoEditor to "editor-proyecto-$f", Screen.PhotoProject(f) to "editor-volver", Screen.VideoEditor to "video-proyecto-$v", Screen.VideoProject(v) to "editor-volver",
            Screen.Designs to "diseno-proyecto-$d", Screen.Design(d) to "diseno-volver", Screen.DesignTemplates to null, Screen.PhotoTemplates(f) to null, Screen.DesignKit to null)
        Biometrics.succeed = false
        for ((s, tag) in casos) { assertEquals(listOf(OwnNodes.ALLEDIT), screenNodes(s))
            for (cerrada in listOf(true, false)) enUnHilo { runSkikoComposeUiTest(Size(390f, 844f)) {
                val store = Store().apply { update { it.copy(animationsOn = false, lockedNodes = if (cerrada) listOf(OwnNodes.ALLEDIT) else emptyList()) } }
                setContent { AllThisIosApp(store, s) }; waitForIdle()
                if (tag != null) { if (!cerrada) waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() } else assertEquals(0, onAllNodesWithTag(tag).fetchSemanticsNodes().size, "$s") }
                if (cerrada) for (n in listOf("Privada", "Privado", "Secreto")) assertEquals(0, onAllNodesWithText(n, substring = true).fetchSemanticsNodes().size, "$s enseña $n")
            } }
        }
    }

    /** Solo mide en este ordenador; en un iPhone puede tardar más. */
    @Test fun conMuchosProyectos() {
        repeat(50) { foto("F$it", 1_000L + it); video("V$it", 2_000L + it) }
        repeat(50) { n -> val p = DesignProjects.create("D$n", DesignTemplates.all[n % DesignTemplates.all.size].page()).getOrThrow(); var h = p.history
            repeat(40) { k -> h = h.push(h.current.copy(background = 0xFF000000 + k + 1)) }; DesignProjects.save(p.copy(history = h)) }
        assertEquals(150, todos().size); val t = System.nanoTime(); todos(); val ms = (System.nanoTime() - t) / 1_000_000
        println("AllEdit: 150 proyectos en $ms ms"); assertTrue(ms < 5_000, "$ms ms")
    }
}
