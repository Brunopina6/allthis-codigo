package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.allthis.core.common.modules.NodeIds
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignAlign
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignProject
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.Designs
import com.allthis.ios.data.Device
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.Store
import com.allthis.ios.data.box
import com.allthis.ios.ui.DesignFrame
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Recorridos del estudio de diseño en pantalla: crear, tocar el lienzo, controles, capas, fotos, guardar, exportar y fallar. */
class DisenoPantallaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-disenoui").toFile().path)
        PhotoEngine.failWith = null; AppDisk.fakeSpace = null; MediaSave.saved.clear(); MediaSave.refuse = null; MediaSave.room = null; Device.photo = null; Device.shared = null
    }
    @After fun despues() { PhotoPicker.cancel(); PhotoPicker.hold = false; PhotoExporter.states.value.keys.forEach(PhotoExporter::forget); PhotoEngine.failWith = null; MediaSave.refuse = null; Device.photo = null }

    private var pantalla by mutableStateOf<Screen>(Screen.Designs)
    private var letra by mutableStateOf(1f)
    private var medida by mutableStateOf(DpSize(390.dp, 740.dp))
    private fun abre(s: Screen) {
        pantalla = s; val store = Store()
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, letra)) { Box(Modifier.requiredSize(medida)) { EnHiloInterfaz { androidx.compose.runtime.key(pantalla) { AllThisIosApp(store, pantalla) } } } }
        }
        rule.waitForIdle()
    }
    private fun espera(tag: String) = try { rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) {
        val seen = rule.onAllNodes(SemanticsMatcher("todo") { true }).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) ?: it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
        throw AssertionError("No aparece $tag; se ve: $seen", e)
    }
    private fun toca(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun tocaPanel(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    /** El panel se desplaza en los dos sentidos: primero arriba del todo y luego de lado hasta la herramienta. */
    private fun herramienta(tag: String) { rule.onNodeWithTag("diseno-elegido").performScrollTo(); tocaPanel(tag) }
    /** Lo mismo en Añadir: las formas son lo último, así que primero hasta abajo, con el dedo, y luego de lado. */
    private fun forma(f: String) { rule.onNodeWithTag("diseno-elementos-formas").performScrollTo(); rule.onNodeWithTag("diseno-panel").performTouchInput { swipeUp() }; rule.waitForIdle(); tocaPanel("diseno-forma-$f") }
    private fun pon(tag: String, v: Float) { rule.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; rule.waitForIdle() }
    private fun hay(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private val forma = DesignItem(0, DesignKind.SHAPE, 300f, 300f, 240f, 160f, color = 0xFFCC2020)
    private fun con(vararg i: DesignItem): DesignProject { val p = DesignProjects.create("Prueba", 1000, 1000, 1000).getOrThrow(); return p.copy(history = p.history.push(i.fold(p.page) { a, b -> a.plus(b) })).also { DesignProjects.save(it).getOrThrow() } }
    private fun disco(p: DesignProject) = DesignProjects.load(p.id).project!!
    private fun objeto(p: DesignProject, id: Int = 1) = disco(p).page.item(id)!!
    private fun abreDiseno(p: DesignProject) { abre(Screen.Design(p.id)); espera("diseno-lienzo") }

    private fun marco(p: DesignProject): DesignFrame { val s = rule.onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; return DesignFrame(p.page, Size(s.width.toFloat(), s.height.toFloat()), with(rule.density) { 14.dp.toPx() }) }
    private fun gesto(puntos: List<Offset>) { rule.onNodeWithTag("diseno-lienzo").performTouchInput { down(puntos[0]); puntos.drop(1).forEach { advanceEventTime(16); moveTo(it) }; up() }; rule.waitForIdle() }
    private fun arrastra(p: DesignProject, x0: Float, y0: Float, x1: Float, y1: Float) { val f = marco(p); val a = f.toScreen(x0, y0); val b = f.toScreen(x1, y1); gesto(listOf(a, a + (b - a) * 0.3f, a + (b - a) * 0.7f, b)) }
    private fun pulsa(p: DesignProject, x: Float, y: Float) { val f = marco(p); rule.onNodeWithTag("diseno-lienzo").performTouchInput { click(f.toScreen(x, y)) }; rule.waitForIdle() }

    @Test fun crearEscribirMoverSalirYSeguir() {
        abre(Screen.Designs); espera("diseno-vacio")
        toca("diseno-crear"); toca("diseno-tamano-1"); toca("diseno-crear-ok"); espera("diseno-lienzo")
        val p = DesignProjects.list().single().project!!; assertEquals(1080 to 1350, p.page.width to p.page.height); assertEquals("Publicación vertical", p.name)
        rule.onNodeWithTag("diseno-deshacer").assertIsNotEnabled()
        toca("diseno-anadir-texto"); rule.onNodeWithTag("diseno-escribir-ok").assertIsNotEnabled()
        rule.onNodeWithTag("diseno-escribir").performTextInput("Fiesta de verano"); toca("diseno-escribir-ok")
        val t = objeto(p); assertEquals("Fiesta de verano", t.text); assertTrue(t.h > t.fontSize)
        rule.onNodeWithTag("diseno-elegido").assertTextContains("Texto: Fiesta de verano")
        val pasos = disco(p).history.states.size
        arrastra(p, t.x, t.y, t.x + 13f, 250f)
        objeto(p).let { assertEquals(540f, it.x, 0.01f, "se pega al centro"); assertEquals(250f, it.y, 8f) }
        assertEquals(pasos + 1, disco(p).history.states.size, "un gesto, un paso")
        toca("diseno-deshacer"); assertEquals(t.y, objeto(p).y); toca("diseno-rehacer"); assertEquals(250f, objeto(p).y, 8f)
        toca("diseno-deshacer"); toca("diseno-volver"); espera("diseno-proyecto-${p.id}")
        toca("diseno-proyecto-${p.id}"); espera("diseno-lienzo"); toca("diseno-rehacer"); assertEquals(250f, objeto(p).y, 8f)
    }

    @Test fun elegirSoltarYVolverATocarUnTexto() {
        val p = con(forma, Designs.text(con().page, "Hola").copy(x = 500f, y = 800f)); abreDiseno(p)
        pulsa(p, 300f, 300f); rule.onNodeWithTag("diseno-elegido").assertTextContains("Rectángulo")
        pulsa(p, 900f, 100f); espera("diseno-nada-elegido")
        val antes = disco(p); arrastra(p, 900f, 100f, 700f, 200f); assertEquals(antes, disco(p), "arrastrar en vacío no cambia nada")
        pulsa(p, 500f, 800f); assertTrue(!hay("diseno-escribir")); pulsa(p, 500f, 800f); espera("diseno-escribir")
        rule.onNodeWithTag("diseno-escribir").performTextReplacement("Adiós"); toca("diseno-escribir-ok"); assertEquals("Adiós", objeto(p, 2).text)
        assertEquals(1, disco(p).page.items.count { it.kind == DesignKind.TEXT })
    }

    /** Con la foto de fondo elegida, un toque elige lo de encima; arrastrar sigue moviendo lo elegido. */
    @Test fun seEligeLoQueEstaEncimaDeLoElegido() {
        val p = con(forma.copy(x = 500f, y = 500f, w = 900f, h = 900f), forma.copy(x = 500f, y = 500f, w = 200f, h = 200f, color = 0xFF2020CC)); abreDiseno(p)
        pulsa(p, 100f, 500f); rule.onNodeWithTag("diseno-elegido").assertTextContains("1 de 2", substring = true)
        arrastra(p, 500f, 500f, 500f, 640f); assertEquals(640f, objeto(p).y, 12f); assertEquals(500f, objeto(p, 2).y)
        pulsa(p, 500f, 500f); rule.onNodeWithTag("diseno-elegido").assertTextContains("2 de 2", substring = true)
    }

    /** El bloqueo de la app cierra la pantalla: lo que se estaba escribiendo sigue al volver. */
    @Test fun loQueSeEstabaEscribiendoNoSePierde() {
        val p = con(Designs.text(con().page, "Hola")); abreDiseno(p); toca("diseno-anadir-texto"); rule.onNodeWithTag("diseno-escribir").performTextInput("Texto a medias")
        pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Design(p.id); espera("diseno-escribir")
        rule.onNodeWithTag("diseno-escribir").assertTextContains("Texto a medias"); toca("diseno-escribir-ok"); assertEquals("Texto a medias", objeto(p, 2).text)
        pulsa(p, 500f, 500f); if (!hay("diseno-escribir")) pulsa(p, 500f, 500f); espera("diseno-escribir")
        rule.onNodeWithTag("diseno-escribir").performTextReplacement("Cambiado"); pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Design(p.id); espera("diseno-escribir")
        val n = disco(p).page.items.size; toca("diseno-escribir-ok"); assertEquals(n, disco(p).page.items.size, "cambia el que era, no añade otro"); assertTrue(disco(p).page.items.any { it.text == "Cambiado" })
        pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Design(p.id); espera("diseno-lienzo"); assertTrue(!hay("diseno-escribir"), "ya usado, no vuelve a salir")
    }

    /** Un valor fuera de lo normal no hace que el deslizador se suelte a mitad del arrastre. */
    @Test fun elDeslizadorAguantaElArrastreConValoresGrandes() {
        val p = con(forma.copy(x = 1600f, w = 1300f)); abreDiseno(p); toca("editor-grupo-capas"); toca("diseno-capa-1"); toca("editor-grupo-objeto"); herramienta("diseno-h-place")
        val pasos = disco(p).history.states.size
        rule.onNodeWithTag("diseno-x").performScrollTo().performTouchInput { down(Offset(width * 0.95f, centerY)) }; for (n in 1..10) { rule.onNodeWithTag("diseno-x").performTouchInput { advanceEventTime(16); moveTo(Offset(width * (0.95f - n * 0.07f), centerY)) }; rule.waitForIdle() }; rule.onNodeWithTag("diseno-x").performTouchInput { up() }; rule.waitForIdle()
        assertTrue(objeto(p).x < 700f, "sigue al dedo hasta el final: ${objeto(p).x}"); assertEquals(pasos + 1, disco(p).history.states.size, "un arrastre, un paso")
    }

    @Test fun losTiradoresYLosDosDedos() {
        val p = con(forma); abreDiseno(p); pulsa(p, 300f, 300f)
        val out = with(rule.density) { 12.dp.toPx() }
        fun f() = marco(p)
        fun centro() = objeto(p).let { f().toScreen(it.x, it.y) }
        val h = f().sizeHandle(objeto(p), out); val c = centro()
        gesto(listOf(h, h + (h - c) * 0.5f, h + (h - c)))
        objeto(p).let { assertEquals(480f, it.w, 6f, "el doble de lejos, el doble de grande"); assertEquals(1.5f, it.w / it.h, 0.01f); assertEquals(300f, it.x) }
        val g = f().turnHandle(objeto(p), out); val r = g - centro()
        gesto(listOf(g, centro() + Offset(-r.y * 0.5f, r.y * 0.9f), centro() + Offset(-r.y, 0f)))
        assertEquals(90f, objeto(p).rotation, 0.01f, "de abajo a la izquierda es un cuarto de vuelta")
        toca("diseno-deshacer"); herramienta("diseno-h-size"); repeat(2) { tocaPanel("diseno-giro-mas") }; assertEquals(2f, objeto(p).rotation)
        val antes = objeto(p); val m = centro()
        rule.onNodeWithTag("diseno-lienzo").performTouchInput {
            down(0, m + Offset(-20f, 0f)); down(1, m + Offset(20f, 0f))
            for (n in 1..5) { advanceEventTime(16); updatePointerTo(0, m + Offset(-20f - n * 4, 0f)); updatePointerTo(1, m + Offset(20f + n * 4, 0f)); move() }
            up(0); up(1)
        }
        rule.waitForIdle()
        objeto(p).let { assertEquals(antes.w * 2, it.w, 8f); assertEquals(2f, it.rotation, 0.01f, "ampliar no endereza"); assertEquals(antes.x, it.x, 12f) }
    }

    @Test fun losControlesHacenLoMismoSinGestos() {
        val p = con(forma); abreDiseno(p); toca("editor-grupo-capas"); toca("diseno-capa-1"); toca("editor-grupo-objeto")
        toca("diseno-h-size"); pon("diseno-ancho", 500f); assertEquals(500f, objeto(p).w); tocaPanel("diseno-ancho-mas"); assertEquals(501f, objeto(p).w); assertEquals(160f, objeto(p).h)
        tocaPanel("diseno-giro-menos"); assertEquals(-1f, objeto(p).rotation); pon("diseno-giro", -179f); rule.onNodeWithTag("diseno-giro-menos").assertIsNotEnabled(); assertEquals(-179f, objeto(p).rotation); tocaPanel("diseno-giro-quitar"); assertEquals(0f, objeto(p).rotation)
        herramienta("diseno-h-place"); tocaPanel("diseno-pegar-2"); assertEquals(1000f - 501f / 2, objeto(p).x); tocaPanel("diseno-pegar-4"); assertEquals(500f, objeto(p).y); tocaPanel("diseno-x-menos"); assertEquals(1000f - 501f / 2 - 1, objeto(p).x)
        herramienta("diseno-h-opacity"); pon("diseno-opacidad", 0.5f); assertEquals(0.5f, objeto(p).opacity)
        herramienta("diseno-h-color"); tocaPanel("diseno-color-azul"); assertEquals(0xFF2F6FDE, objeto(p).color)
        tocaPanel("diseno-color-otro"); rule.onNodeWithTag("diseno-color-codigo").performTextClearance(); rule.onNodeWithTag("diseno-color-codigo").performTextInput("#12"); rule.onNodeWithTag("diseno-color-codigo-ok").assertIsNotEnabled()
        rule.onNodeWithTag("diseno-color-codigo").performTextInput("3456"); toca("diseno-color-codigo-ok"); assertEquals(0xFF123456, objeto(p).color)
        herramienta("diseno-h-content"); tocaPanel("diseno-cambiar-star"); assertEquals("Estrella", objeto(p).shape.label)
        toca("editor-grupo-fondo"); tocaPanel("diseno-fondo-transparente"); assertNull(disco(p).page.background); rule.onNodeWithTag("diseno-fondo-nombre").assertTextContains("Transparente")
    }

    @Test fun elTextoCambiaDeLetraYSuCajaSeAjusta() {
        val p = con(Designs.text(con().page, "Una frase bastante larga para que ocupe dos líneas")); abreDiseno(p); pulsa(p, 500f, 500f)
        tocaPanel("diseno-cursiva"); tocaPanel("diseno-negrita"); tocaPanel("diseno-alinear-left"); objeto(p).let { assertTrue(it.italic && !it.bold); assertEquals(DesignAlign.LEFT, it.align) }
        herramienta("diseno-h-size"); val h = objeto(p).h; pon("diseno-letra", 160f); assertTrue(objeto(p).h > h * 1.8f, "${objeto(p).h}"); val h2 = objeto(p).h; pon("diseno-ancho", 300f); assertTrue(objeto(p).h > h2)
    }

    @Test fun capasDuplicarFijarYQuitar() {
        val p = con(forma, forma.copy(x = 700f, color = 0xFF2020CC)); abreDiseno(p); pulsa(p, 300f, 300f)
        toca("diseno-duplicar"); assertEquals(listOf(1, 3, 2), disco(p).page.items.map { it.id }); toca("diseno-bloquear"); assertTrue(objeto(p, 3).locked)
        rule.onNodeWithTag("diseno-quitar").assertIsNotEnabled(); espera("diseno-fijado")
        val antes = objeto(p, 3); arrastra(p, antes.x + 110, antes.y + 70, 600f, 900f); assertEquals(antes, objeto(p, 3), "fijado no se mueve")
        toca("editor-grupo-capas"); tocaPanel("diseno-subir-1"); assertEquals(listOf(3, 1, 2), disco(p).page.items.map { it.id }); tocaPanel("diseno-bajar-2"); assertEquals(listOf(3, 2, 1), disco(p).page.items.map { it.id })
        tocaPanel("diseno-candado-3"); assertTrue(!objeto(p, 3).locked)
        tocaPanel("diseno-capa-3"); toca("editor-grupo-objeto"); toca("diseno-quitar"); assertNull(disco(p).page.item(3)); espera("diseno-nada-elegido"); toca("diseno-deshacer"); assertEquals(3, disco(p).page.items.size)
    }

    @Test fun laFotoElegidaLlegaConElEditorAbiertoOCerrado() {
        val p = con(); Device.photo = FotoFicticia.archivo(); abreDiseno(p)
        toca("diseno-anadir-foto"); rule.waitUntil(15_000) { disco(p).page.items.size == 1 }
        objeto(p).let { assertEquals(400 to 300, it.fileW to it.fileH); assertEquals(500f, it.x) }; espera("diseno-elegido")
        // La app se bloquea (o se sale) mientras la foto baja de iCloud.
        Device.photo = FotoFicticia.archivo(600, 300); PhotoPicker.hold = true; toca("editor-grupo-anadir"); toca("diseno-anadir-foto"); espera("diseno-cancelar-foto")
        pantalla = Screen.PhotoEditor; rule.waitForIdle(); rule.runOnIdle { PhotoPicker.deliver() }
        rule.waitUntil(15_000) { disco(p).page.items.size == 2 }; assertEquals(600, objeto(p, 2).fileW)
        pantalla = Screen.Design(p.id); espera("diseno-lienzo"); assertEquals(2, disco(p).page.items.size)
        // Un fallo se dice y no cambia nada; cancelar no dice nada.
        toca("diseno-anadir-foto"); rule.runOnIdle { PhotoPicker.deliver("No se ha podido traer esa foto.") }; espera("diseno-mensaje"); assertEquals(2, disco(p).page.items.size)
        toca("diseno-anadir-foto"); toca("diseno-cancelar-foto"); assertTrue(!hay("diseno-mensaje")); assertNull(DesignShelf.state.value.adding)
    }

    @Test fun exportarSaleIgualQueElLienzoYSeRecuperaDeUnFallo() {
        val p = con(forma, forma.copy(x = 700f, y = 700f, rotation = 30f, color = 0xFF2020CC)); abreDiseno(p); toca("editor-grupo-exportar")
        MediaSave.refuse = "Sin permiso para guardar en Fotos."; tocaPanel("diseno-a-fotos"); espera("editor-exportar-fallo"); MediaSave.refuse = null
        tocaPanel("editor-exportar-reintentar"); espera("editor-exportada"); rule.onNodeWithTag("editor-exportada").assertTextContains("1000 × 1000", substring = true)
        val out = ImageIO.read(ByteArrayInputStream(MediaSave.saved.single().first)); assertEquals(1000, out.width)
        val shot = rule.onNodeWithTag("diseno-lienzo").captureToImage(); val map = IntArray(shot.width * shot.height).also { shot.readPixels(it) }; val f = marco(p)
        for ((x, y) in listOf(300f to 300f, 700f to 700f, 100f to 900f, 200f to 240f, 780f to 740f)) {
            val s = f.toScreen(x, y); val a = map[s.y.toInt() * shot.width + s.x.toInt()]; val b = out.getRGB(x.toInt(), y.toInt())
            for (sh in listOf(0, 8, 16)) assertTrue(abs((a shr sh and 255) - (b shr sh and 255)) < 4, "en $x,$y: ${a.toUInt().toString(16)} y ${b.toUInt().toString(16)}")
        }
        tocaPanel("diseno-formato-pdf"); assertTrue(!hay("diseno-a-fotos")); rule.onNodeWithTag("diseno-nota").performScrollTo().assertTextContains("8,5 × 8,5 cm", substring = true)
        tocaPanel("diseno-compartir"); rule.waitUntil(15_000) { Device.shared != null }; assertTrue(Device.shared!!.endsWith(".pdf"))
        // Tras cambiar algo, «Guardado» ya no se enseña: no incluiría lo nuevo.
        toca("editor-grupo-capas"); assertTrue(hay("editor-resultado")); tocaPanel("diseno-candado-1"); assertTrue(!hay("editor-resultado"))
    }

    /** Lo cambiado mientras se exporta no va en el archivo, y se dice. */
    @Test fun cambiarMientrasSeExportaSeAvisa() {
        val p = con(); val img = DesignProjects.addImage(p.id, FotoFicticia.archivo()).getOrThrow(); assertNull(DesignProjects.placeImage(p.id, img)); abreDiseno(p); espera("diseno-lienzo"); rule.waitForIdle()
        toca("editor-grupo-exportar"); val puerta = java.util.concurrent.CountDownLatch(1); PhotoEngine.written = { if ("AllThis-" in it) puerta.await(20, java.util.concurrent.TimeUnit.SECONDS) }
        try { tocaPanel("diseno-a-fotos"); espera("editor-exportando"); toca("editor-grupo-anadir"); forma("rect"); assertTrue(PhotoExporter.busy, "se ha cambiado mientras se exportaba") } finally { puerta.countDown(); PhotoEngine.written = {} }
        espera("editor-resultado"); rule.onNodeWithTag("editor-resultado").assertTextContains("No lleva los cambios", substring = true); assertEquals(1, MediaSave.saved.size)
    }

    @Test fun siNoSePuedeGuardarNoSePierde() {
        val p = con(forma); abreDiseno(p)
        val tmp = File(DesignProjects.path(p.id, DesignProjects.FILE) + ".tmp").apply { mkdirs(); File(this, "x").writeText("x") }
        forma("ellipse"); espera("editor-sin-guardar"); assertEquals(1, disco(p).page.items.size)
        toca("diseno-volver"); espera("diseno-salir-reintentar"); toca("diseno-salir-reintentar"); assertTrue(hay("diseno-lienzo"), "sigue aquí")
        // La pantalla se cierra sola: al volver está lo que no se guardó.
        pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Design(p.id); espera("diseno-lienzo"); espera("editor-sin-guardar")
        tmp.deleteRecursively(); toca("editor-guardar-otra-vez"); assertEquals(2, disco(p).page.items.size); assertTrue(!hay("editor-sin-guardar"))
    }

    @Test fun faltaUnaImagenYSeDice() {
        val p0 = con(); val img = DesignProjects.addImage(p0.id, FotoFicticia.archivo()).getOrThrow(); assertNull(DesignProjects.placeImage(p0.id, img)); val f = File(DesignProjects.path(p0.id, img.file)); val copia = f.readBytes(); f.delete()
        abreDiseno(p0); espera("diseno-falta-imagen"); toca("editor-grupo-exportar"); tocaPanel("diseno-a-fotos"); espera("editor-exportar-fallo"); assertTrue(MediaSave.saved.isEmpty())
        f.writeBytes(copia); rule.onNode(androidx.compose.ui.test.hasText("Reintentar") and androidx.compose.ui.test.hasAnySibling(androidx.compose.ui.test.hasTestTag("diseno-falta-imagen"))).performClick()
        rule.waitUntil(15_000) { !hay("diseno-falta-imagen") }
    }

    @Test fun listaNombreBorradoDanadoYMedidaPropia() {
        val p = con(forma); val malo = con(); File(DesignProjects.path(malo.id, DesignProjects.FILE)).writeText("{roto")
        abre(Screen.Designs); espera("diseno-proyecto-${p.id}"); espera("diseno-proyecto-${malo.id}")
        rule.onNodeWithTag("diseno-renombrar-${p.id}").performScrollTo().performClick(); rule.onNodeWithTag("diseno-nombre").performTextReplacement("Cumple"); toca("diseno-nombre-ok"); assertEquals("Cumple", disco(p).name)
        rule.waitUntil(15_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Cumple")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("diseno-borrar-${p.id}").performScrollTo().performClick(); assertTrue(DesignProjects.list().size == 2, "antes de confirmar no se borra"); toca("diseno-borrar-si")
        rule.waitUntil(15_000) { DesignProjects.list().size == 1 }; assertEquals("{roto", File(DesignProjects.path(malo.id, DesignProjects.FILE)).readText())
        toca("diseno-crear"); tocaPanel("diseno-tamano-propio"); toca("diseno-crear-ok"); espera("diseno-tamano-problema")
        rule.onNodeWithTag("diseno-propio-ancho").performScrollTo().performTextInput("5000"); rule.onNodeWithTag("diseno-propio-alto").performScrollTo().performTextInput("5000"); toca("diseno-crear-ok"); espera("diseno-tamano-problema")
        rule.onNodeWithTag("diseno-propio-alto").performScrollTo().performTextReplacement("300"); toca("diseno-crear-ok"); espera("diseno-lienzo")
        assertEquals(5000 to 300, DesignProjects.list().mapNotNull { it.project }.single().page.let { it.width to it.height })
        pantalla = Screen.Design(malo.id); espera("diseno-problema"); pantalla = Screen.Design("no-existe"); espera("diseno-problema")
    }

    @Test fun cabeEn320Y430ConLetraGrande() {
        val p = con(forma, Designs.text(con().page, "Un texto")); abreDiseno(p); val bad = mutableListOf<String>()
        for ((w, h) in listOf(320 to 548, 430 to 760)) for (l in listOf(1f, 1.5f, 2f)) {
            medida = DpSize(w.dp, h.dp); letra = l; rule.waitForIdle(); var alto = -1
            listOf("anadir", "objeto", "capas", "fondo", "exportar").forEach { g ->
                toca("editor-grupo-$g"); if (g == "capas") tocaPanel("diseno-capa-1")
                val s = rule.onNodeWithTag("diseno-lienzo").fetchSemanticsNode().size; val dp = with(rule.density) { minOf(s.width, s.height).toDp() }
                if (dp < 150.dp) bad += "$w/$l/$g: el lienzo mide $dp"; if (alto >= 0 && s.height != alto) bad += "$w/$l/$g: el lienzo cambia de alto"; alto = s.height
                listOf("diseno-volver", "diseno-deshacer", "diseno-rehacer", "editor-grupo-exportar").forEach { t -> runCatching { rule.onNodeWithTag(t).assertIsDisplayed() }.onFailure { bad += "$w/$l/$g: $t no se ve" } }
            }
            toca("editor-grupo-objeto"); herramienta("diseno-h-size"); listOf("diseno-ancho-menos", "diseno-ancho-mas", "diseno-giro-mas", "diseno-varios").forEach { t ->
                rule.onNodeWithTag(t).let { n -> if (t == "diseno-varios") n else n.performScrollTo() }.fetchSemanticsNode().boundsInRoot.let { b -> if (with(rule.density) { minOf(b.width, b.height).toDp() } < 43.5.dp) bad += "$w/$l: $t mide $b" } }
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n"))
    }

    private val fila = arrayOf(forma.copy(x = 150f, y = 200f, w = 100f, h = 100f), forma.copy(x = 400f, y = 260f, w = 200f, h = 100f), forma.copy(x = 850f, y = 500f, w = 100f, h = 200f))

    /** Elegir varios tocando, alinearlos, repartirlos y agruparlos; un toque de dedo mueve el grupo entero. */
    @Test fun variosSeAlineanSeRepartenYSeAgrupan() {
        val p = con(*fila); abreDiseno(p); toca("diseno-varios"); pulsa(p, 150f, 200f); pulsa(p, 400f, 260f); pulsa(p, 850f, 500f)
        rule.onNodeWithTag("diseno-elegidos").assertTextContains("3 elegidos"); pulsa(p, 400f, 260f); rule.onNodeWithTag("diseno-elegidos").assertTextContains("2 elegidos"); assertTrue(!hay("diseno-repartir-ancho")); pulsa(p, 400f, 260f)
        val pasos = disco(p).history.states.size
        tocaPanel("diseno-alinear-3"); assertEquals(listOf(200f, 200f, 250f), disco(p).page.items.map { it.y }); rule.onNodeWithText("Repartir con el mismo hueco").performScrollTo(); rule.onNodeWithTag("diseno-panel").performTouchInput { swipeUp(centerY, centerY - 120f) }; toca("diseno-repartir-ancho"); assertEquals(500f, objeto(p, 2).x, 0.1f)
        disco(p).page.items.let { (a, b, c) -> assertEquals(b.x - b.w / 2 - (a.x + a.w / 2), c.x - c.w / 2 - (b.x + b.w / 2), 0.1f) }; assertEquals(pasos + 2, disco(p).history.states.size)
        rule.onNodeWithTag("diseno-elegidos").performScrollTo(); tocaPanel("diseno-agrupar"); rule.onNodeWithTag("diseno-elegidos").assertTextContains("Grupo de 3")
        toca("diseno-varios"); pulsa(p, 500f, 950f); espera("diseno-nada-elegido")
        val antes = disco(p).page.items; arrastra(p, antes[0].x, antes[0].y, antes[0].x + 37f, antes[0].y + 300f)
        disco(p).page.items.zip(antes).forEach { (d, a) -> assertEquals(d.x - antes[0].x, a.x - antes[0].x + (disco(p).page.items[0].x - antes[0].x), 0.1f); assertTrue(d.y > a.y + 250f) }
        // Un segundo toque entra en el grupo y elige solo ese objeto.
        disco(p).page.items[0].let { pulsa(p, it.x, it.y) }; espera("diseno-elegido"); toca("diseno-grupo-entero"); espera("diseno-elegidos"); tocaPanel("diseno-desagrupar"); rule.onNodeWithTag("diseno-elegidos").assertTextContains("3 elegidos"); toca("diseno-deshacer")
        toca("editor-grupo-capas"); assertEquals("En un grupo", rule.onNodeWithTag("diseno-capa-1").fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }

    @Test fun variosSeDuplicanSeFijanYSeQuitan() {
        val p = con(*fila); abreDiseno(p); toca("diseno-varios"); toca("editor-grupo-capas"); tocaPanel("diseno-capa-1"); tocaPanel("diseno-capa-2"); toca("editor-grupo-objeto")
        toca("diseno-varios-duplicar"); assertEquals(listOf(1, 2, 4, 5, 3), disco(p).page.items.map { it.id }); toca("diseno-varios-fijar"); assertTrue(objeto(p, 4).locked && objeto(p, 5).locked && !objeto(p, 1).locked); espera("diseno-varios-fijado")
        val antes = disco(p).page; arrastra(p, objeto(p, 4).x + 30, objeto(p, 4).y + 30, 500f, 900f); assertEquals(antes, disco(p).page)
        toca("diseno-varios-fijar"); toca("diseno-varios-quitar"); assertEquals(listOf(1, 2, 3), disco(p).page.items.map { it.id }); toca("diseno-deshacer"); assertEquals(5, disco(p).page.items.size)
    }

    /** Lo mismo sin gestos, con medidas exactas (también con VoiceOver), y sin mezclar los colores de cada uno. */
    @Test fun unGrupoSeColocaConControlesYCadaUnoConservaSuColor() {
        val p = con(fila[0].copy(group = 1), fila[1].copy(color = 0xFF20CC20, group = 1), fila[2]); abreDiseno(p); pulsa(p, 150f, 200f); rule.onNodeWithTag("diseno-elegidos").assertTextContains("Grupo de 2")
        fun baja(tag: String) { rule.onNodeWithTag("diseno-elegidos").performScrollTo(); tocaPanel(tag) }
        fun caja() = disco(p).page.box(setOf(1, 2))!!
        val pasos = disco(p).history.states.size
        pon("diseno-varios-x", 500f); assertEquals(500f, caja().x, 0.1f); assertEquals(250f, objeto(p, 2).x - objeto(p, 1).x, 0.1f); tocaPanel("diseno-varios-y-mas"); assertEquals(231f, caja().y, 0.1f); assertEquals(pasos + 2, disco(p).history.states.size)
        rule.onNodeWithText("En el lienzo").performScrollTo(); toca("diseno-varios-pegar-0"); assertEquals(0f, caja().left, 0.1f)
        baja("diseno-varios-size"); pon("diseno-varios-ancho", 800f); assertEquals(800f, caja().w, 1f); assertEquals(200f, objeto(p, 1).w, 1f); tocaPanel("diseno-varios-giro-mas-15"); assertEquals(15f, objeto(p, 1).rotation); assertEquals(15f, objeto(p, 2).rotation); assertEquals(0f, objeto(p, 3).rotation)
        baja("diseno-varios-color"); tocaPanel("diseno-color-degradado"); assertEquals(0xFF20CC20, objeto(p, 2).color); assertTrue(objeto(p, 1).color2 != null && objeto(p, 2).color2 != null); tocaPanel("diseno-color-blanco"); assertEquals(listOf(0xFFCC2020, 0xFF20CC20), listOf(objeto(p, 1).color, objeto(p, 2).color)); assertEquals(0xFFFFFFFF, objeto(p, 2).color2)
        tocaPanel("diseno-color-degradado"); assertEquals(0xFF20CC20, objeto(p, 2).color); assertNull(objeto(p, 2).color2)
        baja("diseno-varios-style"); rule.onNodeWithTag("diseno-estilo-vacio").assertTextContains("elige un solo objeto", substring = true)
        // Solo una parte del grupo: no se llama grupo.
        toca("editor-grupo-capas"); tocaPanel("diseno-capa-1"); toca("diseno-varios"); tocaPanel("diseno-capa-3"); toca("editor-grupo-objeto"); rule.onNodeWithTag("diseno-elegidos").assertTextContains("2 elegidos")
    }

    @Test fun variosSeAmplianDesdeElTirador() {
        val p = con(*fila); abreDiseno(p); toca("diseno-varios"); pulsa(p, 150f, 200f); pulsa(p, 400f, 260f)
        val b = p.page.box(setOf(1, 2))!!; val f = marco(p); val out = with(rule.density) { 12.dp.toPx() }; val c = f.toScreen(b.x, b.y); val h = f.sizeHandle(DesignItem(0, DesignKind.SHAPE, b.x, b.y, b.w, b.h), out)
        gesto(listOf(h, h + (h - c) * 0.25f, h + (h - c) * 0.5f)); assertEquals(150f, objeto(p, 1).w, 3f); assertEquals(300f, objeto(p, 2).w, 6f); assertEquals(b.x, disco(p).page.box(setOf(1, 2))!!.x, 1f); assertEquals(100f, objeto(p, 3).w)
    }

    @Test fun letraSeparacionDegradadoYEstiloGuardado() {
        val p = con(Designs.text(con().page, "Hola"), forma); abreDiseno(p); pulsa(p, 500f, 500f)
        herramienta("diseno-h-font"); tocaPanel("diseno-letra-georgia"); assertEquals(com.allthis.ios.data.DesignFont.GEORGIA, objeto(p).font); pon("diseno-separacion", 0.2f); assertEquals(0.2f, objeto(p).spacing); pon("diseno-lineas", 2f); assertEquals(2f, objeto(p).line); tocaPanel("diseno-lineas-normal"); assertEquals(0f, objeto(p).line)
        herramienta("diseno-h-color"); tocaPanel("diseno-color-degradado"); assertTrue(objeto(p).color2 != null); tocaPanel("diseno-color-azul"); assertEquals(0xFF2F6FDE, objeto(p).color2); val primero = objeto(p).color
        tocaPanel("diseno-color-uno"); tocaPanel("diseno-color-paleta-mar"); tocaPanel("diseno-color-#f2c879"); assertEquals(0xFFF2C879, objeto(p).color); assertTrue(primero != objeto(p).color); pon("diseno-color-direccion", 90f); assertEquals(90f, objeto(p).gradient)
        herramienta("diseno-h-style"); tocaPanel("diseno-estilo-guardar"); rule.onNodeWithTag("diseno-estilo-nombre").performTextInput("Título"); toca("diseno-estilo-nombre-ok"); espera("diseno-estilo-1")
        // En otro diseño y sobre una forma: toma el color, no la letra.
        val q = con(forma, Designs.text(con().page, "Otro")); pantalla = Screen.Design(q.id); espera("diseno-lienzo"); pulsa(q, 300f, 300f); herramienta("diseno-h-style"); tocaPanel("diseno-estilo-1"); assertEquals(0xFF2F6FDE, objeto(q).color2)
        pulsa(q, 500f, 500f); herramienta("diseno-h-style"); tocaPanel("diseno-estilo-1"); objeto(q, 2).let { assertEquals("Otro", it.text); assertEquals(com.allthis.ios.data.DesignFont.GEORGIA, it.font) }
        tocaPanel("diseno-estilo-borrar-1"); assertTrue(hay("diseno-estilo-1"), "antes de confirmar no se borra"); toca("diseno-estilo-borrar-si"); espera("diseno-estilo-vacio"); assertEquals(0xFF2F6FDE, objeto(q).color2, "lo que lo usaba no cambia")
        toca("editor-grupo-fondo"); tocaPanel("diseno-fondo-degradado"); assertTrue(disco(q).page.background2 != null); tocaPanel("diseno-fondo-uno"); tocaPanel("diseno-fondo-transparente"); assertNull(disco(q).page.background2)
    }

    /** Entrega D3: buscar una plantilla, marcarla, elegir colores, rellenarla sin buscar nada en el lienzo y duplicarla. */
    @Test fun unaPlantillaSeRellenaYSeDuplica() {
        abre(Screen.Designs); espera("diseno-vacio"); toca("diseno-plantillas"); espera("plantillas-buscar"); tocaPanel("plantillas-favoritas"); espera("plantillas-vacio"); tocaPanel("plantillas-todas")
        rule.onNodeWithTag("plantillas-buscar").performTextInput("mascota"); espera("plantilla-se-busca"); assertTrue(!hay("plantilla-boda")); toca("plantilla-favorita-se-busca"); tocaPanel("plantillas-favoritas"); espera("plantilla-se-busca")
        toca("plantilla-se-busca"); espera("plantilla-vista"); assertTrue(DesignProjects.list().isEmpty(), "mirar no crea nada"); tocaPanel("plantilla-color-mar"); toca("plantilla-usar"); espera("diseno-lienzo")
        val p = DesignProjects.list().single().project!!; assertEquals("Se busca", p.name); val hueco = p.page.items.single { it.empty }; val nombre = p.page.items.first { it.text == "Nombre" }; assertEquals(0xFF1D3F66, nombre.color)
        rule.onNodeWithTag("diseno-deshacer").assertIsNotEnabled()
        tocaPanel("diseno-rellenar-${nombre.id}"); rule.onNodeWithTag("diseno-escribir").performTextReplacement("Se llama Tomás y contesta a su nombre"); toca("diseno-escribir-ok"); objeto(p, nombre.id).let { assertTrue(it.fontSize < nombre.fontSize && it.h <= it.room + 1); assertEquals(nombre.y, it.y) }
        toca("editor-grupo-exportar"); rule.onNodeWithTag("diseno-nota").performScrollTo().assertTextContains("un hueco sin foto", substring = true)
        Device.photo = FotoFicticia.archivo(600, 300); toca("editor-grupo-objeto"); pulsa(p, 40f, 3000f)
        disco(p).page.item(hueco.id)!!.let { pulsa(p, it.x, it.y); espera("diseno-cambiar-foto"); pulsa(p, it.x, it.y) }; rule.waitUntil(15_000) { !objeto(p, hueco.id).empty }
        objeto(p, hueco.id).let { assertEquals(600, it.fileW); assertEquals(listOf(hueco.x, hueco.y, hueco.w, hueco.h), listOf(it.x, it.y, it.w, it.h)) }; assertEquals(p.page.items.size, disco(p).page.items.size)
        toca("editor-grupo-exportar"); assertTrue(!hay("diseno-nota")); toca("editor-grupo-objeto")
        tocaPanel("diseno-marco-ellipse"); assertEquals(DesignShape.ELLIPSE, objeto(p, hueco.id).shape); rule.onNodeWithTag("diseno-foto-y").assertIsNotEnabled(); pon("diseno-foto-x", -1f); assertEquals(-1f, objeto(p, hueco.id).panX); pon("diseno-foto-zoom", 2f); assertEquals(2f, objeto(p, hueco.id).zoom); rule.onNodeWithTag("diseno-foto-y").assertIsEnabled()
        // Otra foto en el mismo marco: conserva la forma y vuelve a centrarse.
        Device.photo = FotoFicticia.archivo(300, 500); rule.onNodeWithTag("diseno-elegido").performScrollTo(); tocaPanel("diseno-cambiar-foto"); rule.waitUntil(15_000) { objeto(p, hueco.id).fileW == 300 }; objeto(p, hueco.id).let { assertEquals(DesignShape.ELLIPSE, it.shape); assertEquals(1f, it.zoom); assertEquals(0f, it.panX); assertEquals(hueco.w, it.w) }
        herramienta("diseno-h-size"); pon("diseno-marco-h", 900f); objeto(p, hueco.id).let { assertEquals(900f, it.h, 1f); assertEquals(hueco.w, it.w) }
        pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Designs; espera("diseno-copiar-${p.id}"); rule.onNodeWithTag("diseno-copiar-${p.id}").performScrollTo().performClick(); rule.waitUntil(15_000) { DesignProjects.list().size == 2 }; assertEquals(1, DesignProjects.list().map { it.project!!.page }.toSet().size)
    }

    /** Desde la lista se rellena todo seguido; la foto en camino se ve y se cancela, y arrastrar mientras llega no la pierde. */
    @Test fun lasFotosDeLaListaVanSeguidas() {
        val t = com.allthis.ios.data.DesignTemplates.get("cuatro")!!; val p = DesignProjects.create(t.name, t.page()).getOrThrow(); val h = p.page.items.filter { it.empty }.map { it.id }; abreDiseno(p)
        Device.photo = FotoFicticia.archivo(); tocaPanel("diseno-rellenar-${h[0]}"); rule.waitUntil(15_000) { !objeto(p, h[0]).empty }; espera("diseno-nada-elegido")
        PhotoPicker.hold = true; Device.photo = FotoFicticia.archivo(600, 300); tocaPanel("diseno-rellenar-${h[1]}"); espera("diseno-llegando"); toca("diseno-llegando-cancelar"); assertTrue(!hay("diseno-llegando")); assertTrue(objeto(p, h[1]).empty)
        tocaPanel("diseno-rellenar-${h[1]}"); espera("diseno-llegando"); val f = marco(p); val o = objeto(p, h[3]); val a = f.toScreen(o.x + 100, o.y + 100)
        rule.onNodeWithTag("diseno-lienzo").performTouchInput { down(a); moveTo(a + Offset(-30f, -30f)) }; rule.runOnIdle { PhotoPicker.deliver() }
        rule.waitUntil(15_000) { DesignShelf.state.value.adding == null }; assertTrue(objeto(p, h[1]).empty, "espera a que se suelte")
        rule.onNodeWithTag("diseno-lienzo").performTouchInput { moveTo(a + Offset(-60f, -60f)); up() }; rule.waitForIdle(); assertEquals(600, objeto(p, h[1]).fileW); assertTrue(objeto(p, h[3]).x < o.x - 20)
        rule.onNodeWithTag("diseno-ver-lista").performScrollTo().performClick(); espera("diseno-nada-elegido")
    }

    /** Duplicar incluye lo que quedó sin guardar; si sigue sin caber, lo dice y no copia. */
    @Test fun duplicarIncluyeLoQueNoSeGuardo() {
        val p = con(forma); val q = p.copy(history = p.history.push(p.page.plus(forma.copy(x = 700f)))); DesignProjects.keepUnsaved(q)
        val tmp = File(DesignProjects.path(p.id, DesignProjects.FILE) + ".tmp").apply { mkdirs(); File(this, "x").writeText("x") }
        abre(Screen.Designs); espera("diseno-copiar-${p.id}"); rule.onNodeWithTag("diseno-copiar-${p.id}").performScrollTo().performClick(); espera("diseno-lista-aviso"); assertEquals(1, DesignProjects.list().size); tmp.deleteRecursively()
        rule.onNodeWithTag("diseno-copiar-${p.id}").performScrollTo().performClick(); rule.waitUntil(15_000) { DesignProjects.list().let { l -> l.size == 2 && l.all { it.project != null } } }; DesignProjects.list().forEach { assertEquals(2, it.project!!.page.items.size) }
        rule.waitForIdle(); rule.onNodeWithTag("diseno-lista-aviso").assertTextContains("Copia creada", substring = true)
    }

    @Test fun elTextoEncajaSoloSiSePide() {
        val p = con(Designs.text(con().page, "Hola")); abreDiseno(p); pulsa(p, 500f, 500f); val f = objeto(p).fontSize
        tocaPanel("diseno-encajar"); assertTrue(objeto(p).room > 0); toca("diseno-cambiar-texto"); rule.onNodeWithTag("diseno-escribir").performTextReplacement("Hola a todo el mundo que ha venido esta tarde a la plaza"); toca("diseno-escribir-ok"); assertTrue(objeto(p).fontSize < f && objeto(p).h <= objeto(p).room + 1)
        // Poner la letra a mano manda sobre el ajuste.
        herramienta("diseno-h-size"); pon("diseno-letra", 90f); objeto(p).let { assertEquals(90f, it.fontSize); assertEquals(0f, it.room); assertTrue(it.h > 200) }
    }

    @Test fun saleEnHerramientasYEnElBuscador() {
        assertEquals(Screen.Designs, IosAvailability.ready[OwnNodes.DESIGN]); assertTrue(OwnNodes.children(NodeIds.AREA_TOOLS).any { it.id == OwnNodes.DESIGN })
        listOf("diseño", "cartel", "invitación").forEach { q -> assertEquals("nodo:${OwnNodes.DESIGN}", GoTo.search(q, IosAvailability.ready.keys, emptyList()).first().key, q) }
        // Plantillas, varias páginas y vídeo aún no existen: no se anuncian.
        val t = OwnNodes.functionsOf(OwnNodes.byId(OwnNodes.DESIGN)!!).joinToString(" ").lowercase(); listOf("plantilla", "página", "vídeo").forEach { assertTrue(it !in t, it) }
    }

    private val textoDe = { p: DesignProject, n: Int, s: String -> Designs.text(p.page, s).copy(y = 200f + n) }
    private fun hoja(n: Int) { rule.onNodeWithTag("diseno-paginas-lista").performScrollTo(); toca("diseno-pagina-$n") }
    private fun paginas(p: DesignProject) = disco(p).pages.map { l -> l.items.firstOrNull()?.text.orEmpty() }
    private fun escribe(s: String) { toca("diseno-anadir-texto"); rule.onNodeWithTag("diseno-escribir").performTextInput(s); toca("diseno-escribir-ok") }

    /** D4: añadir, escribir en cada una, ordenar, quitar y deshacer desde el panel de páginas. */
    @Test fun variasPaginasSeAnadenSeOrdenanYSeQuitan() {
        val p = con(textoDe(con(), 0, "Uno")); abreDiseno(p); toca("diseno-paginas"); rule.onNodeWithTag("diseno-pagina-actual").assertTextContains("Página 1 de 1"); assertTrue(!hay("diseno-pagina-quitar"))
        tocaPanel("diseno-pagina-anadir"); rule.onNodeWithTag("diseno-pagina-actual").assertTextContains("Página 2 de 2"); toca("editor-grupo-anadir"); escribe("Dos"); assertEquals(listOf("Uno", "Dos"), paginas(p))
        toca("diseno-paginas"); tocaPanel("diseno-pagina-duplicar"); assertEquals(listOf("Uno", "Dos", "Dos"), paginas(p)); toca("editor-grupo-anadir"); escribe("Tres"); assertEquals(listOf(1, 1, 2), disco(p).pages.map { it.items.size })
        toca("diseno-paginas"); tocaPanel("diseno-pagina-antes"); tocaPanel("diseno-pagina-antes"); rule.onNodeWithTag("diseno-pagina-antes").assertIsNotEnabled(); assertEquals(listOf(2, 1, 1), disco(p).pages.map { it.items.size }); rule.onNodeWithTag("diseno-pagina-aviso").assertTextContains("página 1", substring = true)
        hoja(1); assertEquals(3, disco(p).pages.size); tocaPanel("diseno-pagina-quitar"); assertEquals(listOf("Dos", "Dos"), paginas(p)); rule.onNodeWithTag("diseno-pagina-aviso").assertTextContains("Deshacer", substring = true)
        // Deshacer algo de otra página la enseña.
        toca("diseno-deshacer"); assertEquals(listOf("Dos", "Uno", "Dos"), paginas(p)); rule.onNodeWithTag("diseno-pagina-actual").assertTextContains("Página 2 de 3"); hoja(0); toca("diseno-deshacer"); toca("diseno-deshacer"); hoja(0)
        toca("diseno-deshacer"); rule.onNodeWithTag("diseno-pagina-actual").assertTextContains("Página 3 de 3"); assertEquals(listOf(1, 1, 1), disco(p).pages.map { it.items.size })
        // Salir y volver sigue en la que se veía.
        hoja(1); pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Design(p.id); espera("diseno-lienzo"); toca("diseno-paginas"); rule.onNodeWithTag("diseno-pagina-actual").assertTextContains("Página 2 de 3")
        pantalla = Screen.Designs; espera("diseno-proyecto-${p.id}"); rule.onNodeWithText("3 páginas", substring = true).assertExists()
    }

    /** La foto y el texto a medias van a la página donde se pidieron, aunque se esté viendo otra. */
    @Test fun loQueLlegaTardeVaASuPagina() {
        val p = con(textoDe(con(), 0, "Uno")); Device.photo = FotoFicticia.archivo(); abreDiseno(p); toca("diseno-paginas"); tocaPanel("diseno-pagina-anadir")
        PhotoPicker.hold = true; toca("editor-grupo-anadir"); toca("diseno-anadir-foto"); toca("diseno-paginas"); hoja(0); rule.runOnIdle { PhotoPicker.deliver() }
        rule.waitUntil(15_000) { disco(p).pages[1].items.size == 1 }; assertEquals(1, disco(p).pages[0].items.size); espera("diseno-mensaje"); rule.onNodeWithTag("diseno-mensaje").assertTextContains("página 2", substring = true); rule.onNodeWithTag("diseno-pagina-actual").assertTextContains("Página 1 de 2")
        hoja(1); toca("editor-grupo-anadir"); toca("diseno-anadir-texto"); rule.onNodeWithTag("diseno-escribir").performTextInput("A medias"); pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Design(p.id); espera("diseno-escribir"); toca("diseno-escribir-ok"); assertEquals(listOf(1, 2), disco(p).pages.map { it.items.size })
    }

    /** Un dedo que sigue en el lienzo al cambiar de página no pinta una encima de la otra. */
    @Test fun cambiarDePaginaDuranteUnArrastreNoMezcla() {
        val p0 = con(forma); val p = p0.copy(history = p0.history.insert(0, p0.page.copy(items = emptyList()))).also { DesignProjects.save(it) }; abreDiseno(p); toca("diseno-paginas"); hoja(0); val f = marco(p); val a = f.toScreen(300f, 300f)
        rule.onNodeWithTag("diseno-lienzo").performTouchInput { down(a); advanceEventTime(16); moveTo(a + Offset(40f, 0f)) }; rule.waitForIdle(); listOf("diseno-paginas", "diseno-pagina-1").forEach { t -> rule.onNodeWithTag(t).performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle() }
        rule.onNodeWithTag("diseno-lienzo").performTouchInput { advanceEventTime(16); moveTo(a + Offset(80f, 0f)); up() }; rule.waitForIdle(); assertEquals(listOf(1, 0), disco(p).pages.map { it.items.size }); assertTrue(disco(p).page.items[0].x > 300f, "lo arrastrado antes de cambiar se queda")
    }

    @Test fun exportarTodasOSoloEsta() {
        val p0 = con(forma); val p = p0.copy(history = p0.history.insert(0, p0.page).insert(1, p0.page)).also { DesignProjects.save(it) }; abreDiseno(p); toca("editor-grupo-exportar"); toca("diseno-exportar-todas"); rule.onNodeWithTag("diseno-medidas").assertTextContains("3 páginas de", substring = true)
        // Falla en la tercera: se dice cuántas han llegado y se puede repetir.
        MediaSave.room = 2; tocaPanel("diseno-a-fotos"); espera("editor-exportar-fallo"); assertEquals(2, MediaSave.saved.size); rule.onNodeWithText("Las 2 primeras de 3", substring = true).assertExists(); MediaSave.room = null; MediaSave.saved.clear()
        tocaPanel("editor-exportar-reintentar"); espera("editor-exportada"); assertEquals(3, MediaSave.saved.size); rule.onNodeWithTag("editor-exportada").assertTextContains("3 páginas", substring = true)
        Device.sharedMany = emptyList(); tocaPanel("diseno-compartir"); rule.waitUntil(15_000) { Device.sharedMany.size == 3 }; assertTrue(Device.sharedMany.all { File(it).exists() }); MediaSave.saved.clear()
        tocaPanel("diseno-exportar-esta"); tocaPanel("diseno-a-fotos"); rule.waitUntil(15_000) { MediaSave.saved.size == 1 }; assertTrue(Device.sharedMany.none { File(it).exists() }, "lo compartido antes se ha quitado")
        tocaPanel("diseno-formato-pdf"); tocaPanel("diseno-exportar-todas"); tocaPanel("diseno-compartir"); rule.waitUntil(15_000) { Device.shared?.endsWith(".pdf") == true }; assertTrue("/Count 3" in String(File(Device.shared!!).readBytes(), Charsets.ISO_8859_1))
    }

    /** De una plantilla de varias páginas a un PDF, rellenando página a página. */
    @Test fun unaPresentacionEnteraDesdeLaPlantilla() {
        abre(Screen.DesignTemplates); rule.onNodeWithTag("plantillas-buscar").performTextInput("propuesta"); rule.waitForIdle(); toca("plantilla-propuesta"); rule.onNodeWithTag("plantilla-pagina").assertTextContains("1 de 5"); repeat(4) { toca("plantilla-pagina-siguiente") }; rule.onNodeWithTag("plantilla-pagina").assertTextContains("5 de 5"); toca("plantilla-usar"); espera("diseno-lienzo")
        val p = DesignProjects.list().single().project!!; assertEquals(5, p.pages.size); val t = p.page.items.first { it.text.startsWith("Nombre de la") }; tocaPanel("diseno-rellenar-${t.id}"); rule.onNodeWithTag("diseno-escribir").performTextReplacement("Huerto en la azotea"); toca("diseno-escribir-ok"); assertEquals("Huerto en la azotea", disco(p).page.item(t.id)!!.text)
        if (hay("diseno-ver-lista")) tocaPanel("diseno-ver-lista"); tocaPanel("diseno-pagina-siguiente"); toca("diseno-paginas"); rule.onNodeWithTag("diseno-pagina-actual").assertTextContains("Página 2 de 5")
        toca("editor-grupo-fondo"); tocaPanel("diseno-fondo-todas"); assertEquals(1, disco(p).pages.map { it.background }.toSet().size); toca("diseno-deshacer"); assertTrue(disco(p).pages.map { it.background }.toSet().size > 1)
    }

    @Test fun lasPaginasCabenEn320Y430ConLetraGrande() {
        val p0 = con(forma); var h = p0.history; repeat(11) { h = h.insert(it, p0.page) }; val p = p0.copy(history = h).also { DesignProjects.save(it) }; abreDiseno(p); toca("diseno-paginas"); val bad = mutableListOf<String>()
        for ((w, alto) in listOf(320 to 548, 430 to 760)) for (l in listOf(1f, 1.3f, 1.5f, 2f)) {
            medida = DpSize(w.dp, alto.dp); letra = l; rule.waitForIdle(); val lado = with(rule.density) { w.dp.toPx() }; val x0 = rule.onNodeWithTag("diseno-panel").fetchSemanticsNode().boundsInRoot.left
            listOf("diseno-volver", "diseno-paginas", "diseno-varios", "diseno-deshacer", "diseno-rehacer").forEach { t -> val n = rule.onNodeWithTag(t).fetchSemanticsNode(); val ancho = with(rule.density) { n.size.width.toDp() }; if (ancho < 47.5.dp) bad += "$w/$l: $t mide $ancho"; if (n.positionInRoot.x + n.size.width > x0 + lado + 1) bad += "$w/$l: $t se sale" }
            // Un botón más estrecho que su sitio natural corta su nombre.
            rule.onNodeWithTag("diseno-rehacer").fetchSemanticsNode().size.width.let { r -> val d = rule.onNodeWithTag("diseno-deshacer").fetchSemanticsNode().size.width; if (r < d * 0.85f) bad += "$w/$l: Rehacer sale cortado ($r de $d)" }
            listOf("diseno-pagina-anadir", "diseno-pagina-duplicar", "diseno-pagina-antes", "diseno-pagina-despues", "diseno-pagina-quitar").forEach { t -> rule.onNodeWithTag(t).performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot.let { b -> if (with(rule.density) { minOf(b.width, b.height).toDp() } < 43.5.dp) bad += "$w/$l: $t mide $b" } }
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n"))
    }

    /** Los avisos dejan de verse cuando ya no son ciertos, y cambiar de página al deshacer se dice. */
    @Test fun losAvisosDePaginasNoMienten() {
        val p = con(textoDe(con(), 0, "Uno")); Device.photo = FotoFicticia.archivo(); abreDiseno(p); toca("diseno-paginas"); tocaPanel("diseno-pagina-anadir"); tocaPanel("diseno-pagina-anadir"); hoja(0)
        PhotoPicker.hold = true; toca("editor-grupo-anadir"); toca("diseno-anadir-foto"); toca("diseno-paginas"); hoja(2); tocaPanel("diseno-pagina-quitar"); assertTrue(hay("diseno-pagina-aviso"))
        rule.runOnIdle { PhotoPicker.deliver() }; rule.waitUntil(15_000) { disco(p).pages[0].items.size == 2 }; rule.waitForIdle(); assertTrue(!hay("diseno-pagina-aviso"), "Deshacer ya no trae la página"); assertTrue(hay("diseno-mensaje"))
        toca("editor-grupo-anadir"); toca("diseno-deshacer"); assertEquals(1, disco(p).pages[0].items.size); rule.onNodeWithTag("diseno-mensaje").assertTextContains("Ahora se ve la página 1.")
        escribe("Otro"); assertTrue(!hay("diseno-mensaje"))
        // El fondo de todas se deshace sin salir de la que se ve; los colores de las demás se ofrecen.
        toca("diseno-paginas"); hoja(0); toca("editor-grupo-fondo"); val azul = 0xFF3A7BD5; val q = disco(p); pantalla = Screen.PhotoEditor; rule.waitForIdle(); DesignProjects.save(q.copy(history = q.history.push(q.pages[0].copy(background = azul), 0))); pantalla = Screen.Design(p.id); espera("diseno-lienzo")
        toca("editor-grupo-fondo"); tocaPanel("diseno-fondo-todas"); toca("diseno-paginas"); hoja(1); assertEquals(azul, disco(p).pages[1].background); toca("diseno-deshacer"); rule.onNodeWithTag("diseno-pagina-actual").assertTextContains("Página 2 de 2"); assertEquals(0xFFFFFFFF, disco(p).pages[1].background)
    }

    /** Al seguir con la página siguiente, su lista empieza por el principio. */
    @Test fun seguirConLaSiguienteEmpiezaArriba() {
        val t = com.allthis.ios.data.DesignTemplates.get("curriculum")!!; val p = DesignProjects.create(t.name, t.pages()).getOrThrow(); abreDiseno(p); tocaPanel("diseno-pagina-siguiente"); rule.onNodeWithText("Cambiar textos y fotos").assertIsDisplayed()
    }

    /** Borrar el diseño mientras se guardan sus páginas para el resto; cambiar otra página no da por viejo lo exportado. */
    @Test fun borrarParaElGuardadoYOtraPaginaNoCuenta() {
        val p0 = con(forma); val p = p0.copy(history = p0.history.insert(0, p0.page).insert(1, p0.page)).also { DesignProjects.save(it) }; val fs = arrayOfNulls<androidx.compose.ui.text.font.FontFamily.Resolver>(1); rule.setContent { fs[0] = androidx.compose.ui.platform.LocalFontFamilyResolver.current }; rule.waitForIdle()
        fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
        MediaSave.onSave = { if (MediaSave.saved.size == 1) PhotoExporter.forget(p.id) }
        ui { com.allthis.ios.ui.DesignExport.start(p, com.allthis.ios.ui.DesignExportRequest(all = true), fs[0]!!, HiloInterfaz) }; rule.waitUntil(15_000) { MediaSave.saved.isNotEmpty() }; Thread.sleep(600); MediaSave.onSave = {}
        assertEquals(1, MediaSave.saved.size); assertNull(PhotoExporter.states.value[p.id]); assertTrue(AppDisk.list(AppDisk.temp()).none { "compartir-diseno" in it.path }); MediaSave.saved.clear()
        fun exporta(cambia: Set<Int>): String { ui { com.allthis.ios.ui.DesignExport.start(p, com.allthis.ios.ui.DesignExportRequest(page = 0), fs[0]!!, HiloInterfaz); PhotoExporter.edited(p.id, cambia) }; rule.waitUntil(15_000) { PhotoExporter.states.value[p.id] is com.allthis.ios.data.ExportState.Done }; return (PhotoExporter.states.value[p.id] as com.allthis.ios.data.ExportState.Done).text }
        assertTrue("No lleva" !in exporta(setOf(1))); assertTrue("No lleva" in exporta(setOf(0)))
    }

    /** D5: se crea el estilo una vez y vale en la plantilla, en los colores, en las letras y con el logo. */
    @Test fun miEstiloSeCreaYSeUsa() {
        val kit = { com.allthis.ios.data.DesignKit.load().getOrThrow() }; Device.photo = FotoFicticia.archivo(200, 100)
        abre(Screen.Designs); tocaPanel("diseno-mi-estilo"); espera("mi-estilo-color-anadir"); assertTrue(!hay("mi-estilo-muestra"))
        toca("mi-estilo-color-anadir"); rule.onNodeWithTag("mi-estilo-color-ok").assertIsNotEnabled(); rule.onNodeWithTag("mi-estilo-codigo").performTextReplacement("#7A1FA2"); toca("mi-estilo-color-ok"); assertEquals(listOf(0xFF7A1FA2), kit().colors); assertTrue(hay("mi-estilo-muestra"))
        // Repetido: se dice en el propio cuadro y no se cierra.
        tocaPanel("mi-estilo-color-anadir"); rule.onNodeWithTag("mi-estilo-codigo").performTextReplacement("7a1fa2"); toca("mi-estilo-color-ok"); rule.onNodeWithText("Ese color ya está.").assertExists(); toca("mi-estilo-propuesto-crema"); toca("mi-estilo-color-ok"); assertEquals(2, kit().colors.size)
        tocaPanel("mi-estilo-color-FAF1DD"); toca("mi-estilo-color-quitar"); assertEquals(1, kit().colors.size)
        tocaPanel("mi-estilo-titulo-georgia"); assertEquals(com.allthis.ios.data.DesignFont.GEORGIA, kit().title); tocaPanel("mi-estilo-logo-anadir"); rule.waitUntil(15_000) { kit().logos.size == 1 }; espera("mi-estilo-logo-0")
        pantalla = Screen.DesignTemplates; espera("plantillas-buscar"); rule.onNodeWithTag("plantillas-buscar").performTextInput("propuesta"); rule.waitForIdle(); toca("plantilla-propuesta"); tocaPanel("plantilla-color-mi-estilo"); toca("plantilla-usar"); espera("diseno-lienzo")
        val p = DesignProjects.list().single().project!!; assertTrue(p.pages.flatMap { l -> l.items.map { it.color } }.contains(0xFF7A1FA2)); assertTrue(p.page.items.any { it.font == com.allthis.ios.data.DesignFont.GEORGIA })
        toca("editor-grupo-anadir"); val n = p.page.items.size; tocaPanel("diseno-anadir-logo-0"); rule.waitUntil(15_000) { disco(p).page.items.size == n + 1 }; disco(p).page.items.last().let { assertEquals(2f, it.w / it.h, 0.01f); assertTrue(it.w < 300f && it.x > 1500f && it.y > 850f); assertTrue(AppDisk.exists(DesignProjects.path(p.id, it.file!!))) }
        // El logo del diseño es suyo: quitar el del estilo no lo toca.
        pantalla = Screen.DesignKit; espera("mi-estilo-logo-0"); tocaPanel("mi-estilo-logo-quitar-0"); toca("mi-estilo-logo-quitar-si"); assertTrue(kit().logos.isEmpty()); rule.waitUntil(15_000) { AppDisk.list(DesignProjects.root() + "/mi-estilo").none { it.path.endsWith(".jpg") } }; assertTrue(AppDisk.exists(DesignProjects.path(p.id, disco(p).page.items.last().file!!)))
    }

    @Test fun ponerMiEstiloEnUnDisenoHecho() {
        com.allthis.ios.data.DesignKit.color(0xFF0B5D3B); val p = con(forma.copy(x = 500f, y = 300f, w = 900f, h = 300f), Designs.text(con().page, "Encima").copy(y = 300f, color = 0xFFFFFFFF, fontSize = 40f)); abreDiseno(p)
        toca("editor-grupo-objeto"); tocaPanel("diseno-poner-estilo"); val q = disco(p); assertTrue(q.page != p.page); q.page.items.let { (f, t) -> assertTrue(com.allthis.ios.data.DesignTones.contrast(f.color, t.color) >= 4.5) }; assertTrue(hay("diseno-mensaje"))
        tocaPanel("diseno-poner-estilo"); assertEquals(q.page, disco(p).page, "ya lo lleva"); rule.onNodeWithTag("diseno-mensaje").assertTextContains("nada que cambiar", substring = true); toca("diseno-deshacer"); assertEquals(p.page, disco(p).page)
        // Un color del diseño se guarda desde el editor y sale en su grupo.
        pulsa(p, 500f, 420f); herramienta("diseno-h-color"); tocaPanel("diseno-color-guardar"); assertEquals(listOf(0xFF0B5D3B, 0xFFCC2020), com.allthis.ios.data.DesignKit.load().getOrThrow().colors); assertTrue(!hay("diseno-color-guardar")); tocaPanel("diseno-color-paleta-mi-estilo"); tocaPanel("diseno-color-#0b5d3b"); assertEquals(0xFF0B5D3B, objeto(p).color)
    }

    @Test fun miEstiloIlegibleNoSePisa() {
        val f = File(DesignProjects.root(), "mi-estilo/estilo.json"); f.parentFile.mkdirs(); f.writeText("{roto"); abre(Screen.DesignKit); espera("mi-estilo-problema"); assertTrue(!hay("mi-estilo-color-anadir")); toca("mi-estilo-releer"); assertEquals("{roto", f.readText())
        f.writeText("{}"); toca("mi-estilo-releer"); espera("mi-estilo-color-anadir")
    }

    @Test fun miEstiloCabeEn320Y430ConLetraGrande() {
        val k = com.allthis.ios.data.DesignKit; Designs.palettes.take(3).flatMap { it.second }.distinct().take(12).forEach { k.color(it) }; repeat(3) { k.addLogo(k.bringLogo(FotoFicticia.archivo(200, 100)).getOrThrow()) }; abre(Screen.DesignKit); val bad = mutableListOf<String>()
        for ((w, h) in listOf(320 to 548, 430 to 760)) for (l in listOf(1f, 1.5f, 2f)) { medida = DpSize(w.dp, h.dp); letra = l; rule.waitForIdle()
            listOf("mi-estilo-color-14505C", "mi-estilo-titulo-ninguna", "mi-estilo-texto-ninguna", "mi-estilo-logo-quitar-2", "mi-estilo-logo-anadir").forEach { t -> if ("ninguna" in t) rule.onNodeWithText(if ("titulo" in t) "Letra del resto" else "Tus letras").performScrollTo(); rule.onNodeWithTag(t).performScrollTo().assertIsDisplayed().fetchSemanticsNode().let { n -> with(rule.density) { if (minOf(n.size.width, n.size.height).toDp() < 43.5.dp || n.size.width.toDp() > w.dp) bad += "$w/$l: $t mide ${n.size}" } } } }
        // El cuadro de un color también se recorre entero.
        medida = DpSize(320.dp, 548.dp); letra = 2f; rule.waitForIdle(); tocaPanel("mi-estilo-color-14505C"); rule.onNodeWithTag("mi-estilo-color-quitar").performScrollTo().assertIsDisplayed(); toca("mi-estilo-color-quitar"); assertEquals(11, k.load().getOrThrow().colors.size)
        assertTrue(bad.isEmpty(), bad.joinToString("\n"))
    }

    /** El aviso de un logo que no entró no se queda para después. */
    @Test fun elAvisoDeUnLogoNoSeQueda() {
        Device.photo = File(FotoFicticia.archivo(20, 10)).also { it.writeText("no es una foto") }.path; abre(Screen.DesignKit); tocaPanel("mi-estilo-logo-anadir"); rule.waitUntil(15_000) { hay("mi-estilo-problema") }
        tocaPanel("mi-estilo-titulo-georgia"); assertTrue(!hay("mi-estilo-problema"))
    }

    /** Quitar un logo mientras se copia a un diseño: la copia pedida antes sale bien. */
    @Test fun quitarUnLogoNoEstropeaLaCopiaPedida() {
        val k = com.allthis.ios.data.DesignKit; k.addLogo(k.bringLogo(FotoFicticia.archivo(200, 100)).getOrThrow()); val l = k.load().getOrThrow().logos.single(); val p = con(); val suelta = kotlinx.coroutines.CompletableDeferred<Unit>(); val s = com.allthis.ios.data.DesignShelf; val ui = kotlinx.coroutines.Dispatchers.Unconfined
        val cola = Thread { kotlinx.coroutines.runBlocking { com.allthis.ios.data.PhotoRenders.one { suelta.await() } } }.also { it.start() }; Thread.sleep(300)
        s.logo(p.id, l, com.allthis.ios.data.DesignSpot(null, null, 0, logo = true), ui); assertEquals(null, s.removeLogo(l, ui)); assertTrue(k.load().getOrThrow().logos.isEmpty()); suelta.complete(Unit); cola.join()
        rule.waitUntil(15_000) { s.state.value.adding == null && !AppDisk.exists(DesignProjects.path(k.ID, l.file)) }; assertTrue(AppDisk.exists(DesignProjects.path(p.id, disco(p).page.items.last().file!!)))
    }

    @Test fun traerUnaLetraYUsarla() {
        val k = { com.allthis.ios.data.DesignKit.load().getOrThrow() }; val picker = com.allthis.ios.data.LetterPicker
        // Dos variantes y un archivo que no vale: entra lo bueno y se dice lo que no.
        picker.picked = listOf(LetraFicticia.archivo("Mía"), LetraFicticia.archivo("Mía", 700), File.createTempFile("nota", ".ttf").apply { writeText("hola") }.path); abre(Screen.DesignKit); tocaPanel("letra-traer"); espera("mi-estilo-letra-0"); espera("letra-aviso"); assertTrue(!hay("mi-estilo-problema"))
        rule.onNodeWithTag("letra-aviso").assertTextContains(".ttf u .otf", substring = true); assertEquals(listOf(400, 700), k().letters.single().faces.map { it.weight }); rule.onNodeWithText("Mía · Normal, negrita").assertExists(); picker.picked.forEach { assertTrue(!File(it).exists(), "no quedan temporales") }
        tocaPanel("mi-estilo-titulo-propia-0"); assertEquals("Mía", k().titleOwn); assertTrue(hay("mi-estilo-muestra")); tocaPanel("mi-estilo-titulo-georgia"); assertEquals(null, k().titleOwn)
        // El aviso no sigue en otro sitio.
        assertTrue(hay("letra-aviso"))
        // En el editor: se elige, se cambia por una del sistema y se vuelve atrás.
        val p = con(Designs.text(con().page, "Hola")); pantalla = Screen.Design(p.id); espera("diseno-lienzo"); objeto(p).let { pulsa(p, it.x, it.y) }; herramienta("diseno-h-font"); assertTrue(!hay("letra-aviso")); val alto = objeto(p).h; tocaPanel("diseno-letra-propia-0"); objeto(p).let { assertEquals("Mía", it.own!!.name); assertTrue(it.h != alto) }
        assertEquals(2, AppDisk.list(DesignProjects.dir(p.id)).count { "/letra-" in it.path.replace('\\', '/') }); tocaPanel("diseno-letra-georgia"); assertEquals(null, objeto(p).own); toca("diseno-deshacer"); assertEquals("Mía", objeto(p).own!!.name)
        // Quitarla de Mi estilo no la quita del diseño, que la sigue ofreciendo.
        pantalla = Screen.DesignKit; espera("mi-estilo-letra-0"); tocaPanel("mi-estilo-letra-quitar-0"); toca("mi-estilo-letra-quitar-si"); assertTrue(k().letters.isEmpty()); pantalla = Screen.Design(p.id); espera("diseno-lienzo"); objeto(p).let { pulsa(p, it.x, it.y) }; herramienta("diseno-h-font"); assertTrue(hay("diseno-letra-propia-0")); assertTrue(!hay("diseno-letra-falta"))
        // Desde el propio editor también se trae; cancelar no dice nada.
        picker.picked = emptyList(); tocaPanel("letra-traer"); assertTrue(!hay("letra-aviso")); picker.picked = listOf(LetraFicticia.archivo("Otra")); tocaPanel("letra-traer"); rule.waitUntil(15_000) { k().letters.size == 1 }; espera("diseno-letra-propia-1")
    }

    @Test fun lasLetrasPropiasCabenConLetraGrande() {
        LetraFicticia.enMiEstilo("Una letra con un nombre muy largo de ver"); abre(Screen.DesignKit)
        for ((w, h) in listOf(320 to 548, 430 to 760)) for (l in listOf(1f, 2f)) { medida = DpSize(w.dp, h.dp); letra = l; rule.waitForIdle()
            for (t in listOf("mi-estilo-letra-0", "mi-estilo-letra-quitar-0", "letra-traer")) rule.onNodeWithTag(t).performScrollTo().assertIsDisplayed().fetchSemanticsNode().let { n -> with(rule.density) { assertTrue(n.size.width.toDp() in 60.dp..w.dp && n.size.height.toDp() >= 40.dp, "$w/$l $t ${n.size}") } } }
    }

    private fun adaptado() { rule.waitForIdle(); rule.waitUntil(15_000) { rule.onAllNodesWithTag("formato-copia").fetchSemanticsNodes().single().config.getOrNull(SemanticsProperties.Disabled) == null }; rule.waitForIdle() }

    @Test fun adaptarAOtroTamano() {
        val p0 = DesignProjects.create("Fiesta", DesignTemplates.get("propuesta")!!.pages()).getOrThrow(); val img = DesignProjects.addImage(p0.id, FotoFicticia.archivo(200, 100)).getOrThrow(); val p = p0.copy(history = p0.history.push(p0.page.plus(DesignItem(0, DesignKind.IMAGE, 300f, 300f, 200f, 100f).with(img)), 0)); DesignProjects.save(p).getOrThrow()
        abreDiseno(p); toca("diseno-paginas"); tocaPanel("diseno-adaptar"); espera("formato-despues"); assertTrue(!hay("formato-tamano-3"), "el que ya tiene no se ofrece"); assertEquals(p, disco(p), "mirar no cambia nada")
        tocaPanel("formato-tamano-2"); adaptado(); rule.onNodeWithTag("formato-despues").assertExists(); toca("formato-pagina-siguiente"); rule.onNodeWithTag("formato-pagina").assertTextContains("2 de", substring = true)
        // Medida propia: se dice lo que falta y no deja aceptar.
        rule.onNodeWithText("Pasar a").performScrollTo(); tocaPanel("formato-tamano-propio"); rule.onNodeWithTag("formato-problema").assertExists(); rule.onNodeWithTag("formato-copia").assertIsNotEnabled(); rule.onNodeWithTag("formato-aqui").assertIsNotEnabled()
        rule.onNodeWithTag("formato-ancho").performTextInput("1920"); rule.onNodeWithTag("formato-alto").performTextInput("1080"); rule.onNodeWithText("El diseño ya mide eso.").assertExists(); rule.onNodeWithText("Pasar a").performScrollTo(); tocaPanel("formato-tamano-2")
        // Una copia: el original no cambia y se abre la nueva.
        adaptado(); tocaPanel("formato-copia"); rule.waitUntil(15_000) { DesignProjects.list().size == 2 }; espera("diseno-lienzo"); val c = DesignProjects.list().map { it.project!! }.single { it.id != p.id }
        assertEquals("Fiesta (Historia)", c.name); assertTrue(c.pages.size == p.pages.size && c.pages.all { it.width == 1080 && it.height == 1920 }); assertTrue(AppDisk.exists(DesignProjects.path(c.id, img.file))); assertEquals(p, disco(p)); rule.waitUntil(15_000) { rule.onNodeWithTag("diseno-lienzo").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single().contains("1080 por 1920") }
        // Aquí mismo, con deshacer.
        toca("diseno-paginas"); tocaPanel("diseno-adaptar"); espera("formato-despues"); tocaPanel("formato-whole"); adaptado(); tocaPanel("formato-aqui"); espera("diseno-lienzo"); assertTrue(disco(c).pages.all { it.width == 1080 && it.height == 1080 }); assertTrue(hay("diseno-mensaje")); toca("diseno-deshacer"); assertEquals(c.pages, disco(c).pages)
    }

    @Test fun adaptarDesdeLaLista() {
        val p = con(forma); abre(Screen.Designs); espera("diseno-otro-tamano-${p.id}"); tocaPanel("diseno-otro-tamano-${p.id}"); espera("formato-despues"); assertEquals(p, disco(p)); adaptado(); tocaPanel("formato-aqui"); espera("diseno-lienzo"); assertEquals(1080, disco(p).page.width)
    }

    /** Llevar lo elegido a otra página: se ve allí, elegido, y se deshace de una vez. */
    @Test fun llevarAOtraPagina() {
        val p = con(forma, forma.copy(x = 700f)); abreDiseno(p); toca("editor-grupo-capas"); tocaPanel("diseno-capa-1"); toca("editor-grupo-objeto"); tocaPanel("diseno-llevar"); toca("diseno-llevar-cancelar"); assertEquals(p, disco(p))
        tocaPanel("diseno-llevar"); tocaPanel("diseno-llevar-nueva"); disco(p).let { d -> assertEquals(listOf(1, 1), d.pages.map { it.items.size }); assertEquals(300f, d.pages[1].items.single().x) }
        rule.onNodeWithTag("diseno-elegido").assertTextContains("Rectángulo"); rule.onNodeWithTag("diseno-mensaje").assertTextContains("página 2", substring = true)
        // De vuelta, como copia.
        tocaPanel("diseno-llevar"); toca("diseno-llevar-copiar"); tocaPanel("diseno-pagina-0"); assertEquals(listOf(2, 1), disco(p).pages.map { it.items.size }); toca("diseno-deshacer"); toca("diseno-deshacer"); assertEquals(p.pages, disco(p).pages)
        // Fijado: solo se copia, y se dice.
        toca("editor-grupo-capas"); tocaPanel("diseno-candado-1"); tocaPanel("diseno-capa-1"); toca("editor-grupo-objeto"); tocaPanel("diseno-llevar"); assertTrue(hay("diseno-llevar-fijado") && !hay("diseno-llevar-mover")); tocaPanel("diseno-llevar-nueva"); assertEquals(listOf(2, 1), disco(p).pages.map { it.items.size }); assertTrue(objeto(p, 1).locked)
    }

    /** En una ventana del tamaño del teléfono: los diálogos ocupan la ventana entera, no la caja de las otras pruebas. */
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun llevarCabeConLetraGrande() {
        val pages = DesignTemplates.get("propuesta")!!.pages()
        for ((w, h) in listOf(320 to 548, 430 to 760)) for (l in listOf(1f, 1.5f, 2f)) for (fijado in listOf(false, true)) androidx.compose.ui.test.runSkikoComposeUiTest(Size(w.toFloat(), h.toFloat()), Density(1f, l)) {
            var va: Pair<Int?, Boolean>? = null
            setContent { com.allthis.core.designsystem.theme.AllThisTheme { com.allthis.ios.ui.CarryDialog("x", pages, 0, 1, fijado, {}) { n, c -> va = n to c } } }
            for (t in listOfNotNull("diseno-llevar-mover".takeIf { !fijado }, "diseno-llevar-copiar".takeIf { !fijado }, "diseno-pagina-1", "diseno-llevar-nueva")) { if (t == "diseno-pagina-1") onNodeWithTag("diseno-llevar-lista").performScrollTo(); val n = onNodeWithTag(t).performScrollTo().assertIsDisplayed().fetchSemanticsNode(); val r = n.boundsInRoot; assertTrue(n.size.height >= 43.5f && r.left >= 0 && r.right <= w && r.height >= 43f, "$w/$l $t $r") }
            onNodeWithTag("diseno-llevar-cancelar").assertIsDisplayed(); onNodeWithTag("diseno-llevar-nueva").performClick(); assertEquals(null to fijado, va)
        }
    }

    /** Desde la lista: tras la copia se vuelve a la lista; tras cambiar el diseño se está en el editor, también si la app se bloquea. */
    @Test fun adaptarVuelveDondeSePidio() {
        val p = con(forma); fun pide() { espera("diseno-otro-tamano-${p.id}"); tocaPanel("diseno-otro-tamano-${p.id}"); espera("formato-despues"); adaptado() }
        abre(Screen.Designs); pide(); tocaPanel("formato-copia"); espera("diseno-lienzo"); toca("diseno-volver"); espera("diseno-otro-tamano-${p.id}"); assertEquals(2, DesignProjects.list().size)
        // El bloqueo quita la pantalla: al volver sigue la vista previa.
        pide(); tocaPanel("formato-tamano-propio"); rule.onNodeWithTag("formato-ancho").performTextInput("3000"); rule.onNodeWithTag("formato-alto").performTextInput("2000"); tocaPanel("formato-whole")
        pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Design(p.id); espera("formato-despues"); assertTrue(hay("formato-ancho"), "sigue lo elegido"); adaptado(); tocaPanel("formato-aqui"); espera("diseno-lienzo"); assertEquals(3000 to 2000, disco(p).page.let { it.width to it.height }); assertEquals(480f, objeto(p).w, 0.5f)
        pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Design(p.id); espera("diseno-lienzo"); assertTrue(!hay("formato-despues"))
        toca("diseno-paginas"); tocaPanel("diseno-adaptar"); espera("formato-despues"); rule.onNodeWithContentDescription("Volver").performClick(); espera("diseno-lienzo")
        // Salir de la vista previa por donde sea la olvida: abrir el diseño lleva al editor.
        toca("diseno-volver"); pantalla = Screen.Designs; pide(); pantalla = Screen.PhotoEditor; rule.waitForIdle(); pantalla = Screen.Designs; espera("diseno-proyecto-${p.id}"); toca("diseno-proyecto-${p.id}"); espera("diseno-lienzo")
    }

    /** Sin sitio en el disco, la vista previa lo dice y deja elegir qué hacer. */
    @Test fun adaptarSinPoderGuardarDejaSalir() {
        val p = con(forma); val q = p.copy(history = p.history.push(p.page.plus(forma.copy(x = 700f)))); DesignProjects.keepUnsaved(q)
        val tmp = File(DesignProjects.path(p.id, DesignProjects.FILE) + ".tmp").apply { mkdirs(); File(this, "x").writeText("x") }
        abre(Screen.Designs); espera("diseno-otro-tamano-${p.id}"); tocaPanel("diseno-otro-tamano-${p.id}"); espera("formato-despues"); assertTrue(hay("editor-sin-guardar"))
        rule.onNodeWithContentDescription("Volver").performClick(); espera("diseno-salir-reintentar"); tmp.deleteRecursively(); toca("diseno-salir-reintentar"); espera("diseno-proyecto-${p.id}"); assertEquals(2, disco(p).page.items.size)
    }

    /** La copia tarda: si ya se está en otra cosa no se quita de delante, y si la app se bloqueó queda dicho. */
    @Test fun laCopiaQueTardaNoInterrumpe() {
        val p = con(forma); abreDiseno(p)
        fun conCola(n: Int, durante: () -> Unit) { val suelta = kotlinx.coroutines.CompletableDeferred<Unit>(); val cola = Thread { kotlinx.coroutines.runBlocking { com.allthis.ios.data.PhotoRenders.one { suelta.await() } } }.also { it.start() }; Thread.sleep(300)
            try { toca("diseno-paginas"); tocaPanel("diseno-adaptar"); espera("formato-despues"); adaptado(); tocaPanel("formato-copia"); durante() } finally { suelta.complete(Unit) }; cola.join(); rule.waitUntil(15_000) { DesignProjects.list().size == n && DesignShelf.state.value.copying.isEmpty() }; rule.waitForIdle() }
        conCola(2) { rule.onNodeWithContentDescription("Volver").performClick(); espera("diseno-lienzo"); toca("editor-grupo-anadir"); toca("diseno-anadir-texto"); rule.onNodeWithTag("diseno-escribir").performTextInput("A medias") }
        rule.onNodeWithTag("diseno-escribir").assertTextContains("A medias"); toca("diseno-escribir-ok"); assertEquals(2, disco(p).page.items.size)
        conCola(3) { pantalla = Screen.PhotoEditor; rule.waitForIdle() }
        pantalla = Screen.Design(p.id); espera("formato-despues"); rule.onNodeWithTag("formato-fallo").performScrollTo().assertTextContains("Copia creada", substring = true); rule.onNodeWithContentDescription("Volver").performClick(); espera("diseno-lienzo")
        // Se ha salido a la lista: se dice allí, una sola vez, y no se abre nada.
        conCola(4) { rule.onNodeWithContentDescription("Volver").performClick(); espera("diseno-lienzo"); toca("diseno-volver"); pantalla = Screen.Designs; espera("diseno-otro-tamano-${p.id}") }
        espera("diseno-lista-aviso"); assertEquals(1, rule.onAllNodesWithText("Copia creada", substring = true).fetchSemanticsNodes().size); assertTrue(!hay("diseno-lienzo"))
    }

    /** Al crecer el diseño, la escala elegida para exportar baja a una que quepa. */
    @Test fun laEscalaSeAjustaALaMedidaNueva() {
        val p = con(forma); abreDiseno(p); toca("editor-grupo-exportar"); rule.onNodeWithText("200 %").performScrollTo().performClick(); rule.onNodeWithTag("diseno-medidas").assertTextContains("2000 × 2000", substring = true); MediaSave.refuse = "No se ha podido guardar."; tocaPanel("diseno-a-fotos"); espera("editor-exportar-reintentar"); MediaSave.refuse = null
        toca("diseno-paginas"); tocaPanel("diseno-adaptar"); espera("formato-despues"); tocaPanel("formato-tamano-propio"); rule.onNodeWithTag("formato-ancho").performTextInput("2480"); rule.onNodeWithTag("formato-alto").performTextInput("3508"); adaptado(); tocaPanel("formato-aqui"); espera("diseno-lienzo")
        toca("editor-grupo-exportar"); rule.onNodeWithTag("diseno-medidas").performScrollTo().assertTextContains("2480 × 3508", substring = true); tocaPanel("editor-exportar-reintentar"); espera("editor-exportada"); assertEquals(1, MediaSave.saved.size)
    }

    @Test fun adaptarCabeConLetraGrande() {
        val p = DesignProjects.create("X", DesignTemplates.get("propuesta")!!.pages()).getOrThrow(); abreDiseno(p); toca("diseno-paginas"); tocaPanel("diseno-adaptar"); espera("formato-despues")
        for ((w, h) in listOf(320 to 548, 430 to 760)) for (l in listOf(1f, 2f)) { medida = DpSize(w.dp, h.dp); letra = l; rule.waitForIdle()
            for (t in listOf("formato-despues", "formato-pagina-siguiente", "formato-copia", "formato-aqui")) rule.onNodeWithTag(t).performScrollTo().assertIsDisplayed().fetchSemanticsNode().let { n -> with(rule.density) { assertTrue(n.size.width.toDp() in 44.dp..w.dp && n.size.height.toDp() >= 43.5.dp, "$w/$l $t ${n.size}") } } }
    }
}
