package com.allthis.ios

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.allthis.core.common.modules.NodeIds
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Device
import com.allthis.ios.data.GoTo
import com.allthis.ios.data.MediaSave
import com.allthis.ios.data.OwnNodes
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoExporter
import com.allthis.ios.data.PhotoPicker
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.Store
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Recorridos del editor en pantalla: abrir, editar, deshacer, salir, volver, exportar, cancelar y fallar. */
class EditorFotoPantallaTest {
    @get:Rule val rule = createComposeRule()

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-editorui").toFile().path)
        PhotoEngine.failWith = null; AppDisk.fakeSpace = null; MediaSave.saved.clear(); MediaSave.refuse = null; Device.photo = null; Device.shared = null
    }
    private fun olvida() = PhotoExporter.states.value.keys.forEach(PhotoExporter::forget)
    @After fun despues() { PhotoEngine.wait = {}; PhotoPicker.hold = false; olvida(); PhotoEngine.failWith = null; MediaSave.refuse = null; Device.photo = null }

    private fun abre(s: Screen, size: DpSize = DpSize(390.dp, 740.dp), font: Float = 1f) {
        val store = Store()
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, font)) { Box(Modifier.requiredSize(size)) { EnHiloInterfaz { AllThisIosApp(store, s) } } }
        }
    }
    private fun nuevo(): PhotoProject = PhotoProjects.create(FotoFicticia.archivo(), "Playa ficticia", 1000).getOrThrow()
    private fun disco(p: PhotoProject) = PhotoProjects.load(p.id).project!!
    private fun espera(tag: String) = try { rule.waitUntil(15_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() } } catch (e: Throwable) {
        val seen = rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("todo") { true }).fetchSemanticsNodes().mapNotNull { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.TestTag) ?: it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString() }
        throw AssertionError("No aparece $tag; se ve: $seen", e)
    }
    private fun toca(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun tocaPanel(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun pon(tag: String, v: Float) { rule.onNodeWithTag(tag).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(v) }; rule.waitForIdle() }

    @Test fun elegirFotoEditarDeshacerSalirYSeguirDondeEstaba() {
        Device.photo = FotoFicticia.archivo()
        abre(Screen.PhotoEditor)
        espera("editor-vacio")
        toca("editor-elegir")
        espera("editor-vista")
        val p = PhotoProjects.list().single().project!!
        rule.onNodeWithTag("editor-deshacer").assertIsNotEnabled()
        rule.onNodeWithTag("editor-antes").assertIsNotEnabled()
        rule.irAFoto("color"); pon("editor-color", 1f)
        assertEquals(1f, disco(p).history.current.exposure)
        rule.irAFoto("editar"); tocaPanel("editor-turn"); tocaPanel("editor-girar-derecha")
        assertEquals(1, disco(p).history.current.turns)
        toca("editor-deshacer")
        assertEquals(0, disco(p).history.current.turns); assertEquals(1f, disco(p).history.current.exposure)
        rule.onNodeWithTag("editor-rehacer").assertIsEnabled()
        // Volver a la lista: el proyecto está, y al abrirlo sigue pudiéndose rehacer.
        toca("editor-volver"); espera("editor-proyecto-${p.id}")
        toca("editor-proyecto-${p.id}"); espera("editor-vista")
        rule.onNodeWithTag("editor-rehacer").assertIsEnabled()
        toca("editor-rehacer")
        assertEquals(1, disco(p).history.current.turns); assertTrue(PhotoProjects.intact(p))
    }

    /** La vista previa enseña de verdad lo editado: girada, pasa de apaisada a vertical; «Antes» vuelve a la original sin cambiar nada. */
    @Test fun laVistaPreviaSigueALaEdicionYAntesEnsenaLaOriginal() {
        val p = nuevo()
        abre(Screen.PhotoProject(p.id)); espera("editor-vista")
        fun apaisada() = rule.onNodeWithTag("editor-vista").fetchSemanticsNode().size.let { it.width > it.height }
        assertTrue(apaisada()); rule.irAFoto("editar")
        tocaPanel("editor-turn"); tocaPanel("editor-girar-derecha")
        rule.waitUntil(15_000) { !apaisada() }
        toca("editor-antes"); rule.waitUntil(15_000) { apaisada() }
        rule.onNodeWithText("Original").assertExists()
        assertEquals(1, disco(p).history.current.turns, "mirar el antes no deshace")
        toca("editor-antes"); rule.waitUntil(15_000) { !apaisada() }
    }

    @Test fun arrastrarLaFotoMueveElRecorteYEsUnSoloPaso() {
        val p = nuevo()
        abre(Screen.PhotoProject(p.id)); espera("editor-vista")
        rule.irAFoto("editar"); pon("editor-zoom", 2f)
        val pasos = disco(p).history.states.size
        rule.onNodeWithTag("editor-vista").performTouchInput { swipe(center, center + Offset(width * 0.2f, 0f), 200) }
        rule.waitForIdle()
        val h = disco(p).history
        assertEquals(pasos + 1, h.states.size, "un gesto, un paso")
        assertTrue(h.current.cx < 0.45f, "la foto sigue al dedo: ${h.current.cx}")
        assertEquals(0.5f, h.current.cy, 0.02f)
        // Fuera de «Recortar» no se mueve nada.
        rule.irAFoto("color")
        rule.onNodeWithTag("editor-vista").performTouchInput { swipe(center, center + Offset(width * 0.2f, 0f), 200) }
        rule.waitForIdle(); assertEquals(h, disco(p).history)
    }

    @Test fun filtroConIntensidadYRestablecer() {
        val p = nuevo()
        abre(Screen.PhotoProject(p.id)); espera("editor-vista")
        rule.irAFoto("efectos")
        rule.onNodeWithTag("editor-intensidad-valor").assertTextContains("Elige un filtro")
        tocaPanel("editor-filtro-byn"); pon("editor-intensidad", 0.4f)
        assertEquals("byn" to 0.4f, disco(p).history.current.let { it.filter to it.amount })
        rule.irAFoto("color"); tocaPanel("editor-contrast"); pon("editor-color", -0.5f)
        rule.onNodeWithText("Contraste −50").assertExists()
        tocaPanel("editor-restablecer-color")
        assertEquals("byn" to 0f, disco(p).history.current.let { it.filter to it.contrast })
        rule.irAFoto("efectos"); tocaPanel("editor-filtro-ninguno")
        assertTrue(disco(p).history.current.isOriginal)
    }

    @Test fun exportarAFotosDaElResultadoYApuntaLaExportacion() {
        val p = nuevo()
        abre(Screen.PhotoProject(p.id)); espera("editor-vista")
        rule.irAFoto("editar"); tocaPanel("editor-proporcion-1:1")
        rule.irAFoto("exportar")
        rule.onNodeWithTag("editor-medidas").performScrollTo().assertTextContains("300 × 300", substring = true)
        tocaPanel("editor-a-fotos"); espera("editor-exportada")
        val (bytes, video) = MediaSave.saved.single()
        assertFalse(video)
        assertEquals(300 to 300, ImageIO.read(bytes.inputStream()).let { it.width to it.height })
        assertEquals("Fotos", disco(p).exports.single().where)
        assertTrue(AppDisk.list(AppDisk.temp()).none { "AllThis-" in it.path }, "la copia temporal se borra")
        assertTrue(PhotoProjects.intact(p))
        tocaPanel("editor-compartir"); rule.waitUntil(15_000) { Device.shared != null }
        assertTrue(File(Device.shared!!).length() > 0)
    }

    /** Con capas (AllEdit), el archivo que llega a Fotos las lleva. */
    @Test fun exportarLlevaLasCapas() {
        val verde = com.allthis.ios.data.PhotoLayers.page(4, 3).let { b -> b.plus(com.allthis.ios.data.Designs.shape(b, com.allthis.ios.data.DesignShape.RECT).copy(x = 1024f, y = 768f, w = 900f, h = 700f, color = 0xFF00FF00)) }
        val p = nuevo().let { q -> q.copy(history = q.history.push(com.allthis.ios.data.PhotoEdit(layers = verde))) }.also { PhotoProjects.save(it).getOrThrow() }
        abre(Screen.PhotoProject(p.id)); espera("editor-vista"); rule.irAFoto("exportar"); tocaPanel("editor-a-fotos"); espera("editor-exportada")
        val c = ImageIO.read(MediaSave.saved.single().first.inputStream()).let { it.getRGB(it.width / 2, it.height / 2) }
        assertTrue(((c shr 8) and 255) > 240 && ((c shr 16) and 255) < 25 && (c and 255) < 25, Integer.toHexString(c))
    }

    @Test fun siFallaSeDiceYReintentarTermina() {
        val p = nuevo()
        abre(Screen.PhotoProject(p.id)); espera("editor-vista")
        rule.irAFoto("exportar")
        MediaSave.refuse = "Sin permiso para guardar en Fotos."
        tocaPanel("editor-a-fotos"); espera("editor-exportar-fallo")
        rule.onNodeWithTag("editor-exportar-fallo").assertTextContains("Sin permiso", substring = true)
        assertTrue(disco(p).exports.isEmpty())
        MediaSave.refuse = null
        tocaPanel("editor-exportar-reintentar"); espera("editor-exportada")
        assertEquals(1, MediaSave.saved.size)
    }

    @Test fun cancelarMientrasPreparaNoGuardaNada() {
        val p = nuevo()
        val puerta = java.util.concurrent.CountDownLatch(1)
        abre(Screen.PhotoProject(p.id)); espera("editor-vista"); rule.irAFoto("exportar")
        PhotoEngine.wait = { out -> if ("AllThis-" in out) puerta.await(10, java.util.concurrent.TimeUnit.SECONDS) }
        try {
            tocaPanel("editor-a-fotos"); espera("editor-cancelar")
            rule.onNodeWithTag("editor-a-fotos").assertIsNotEnabled()
            tocaPanel("editor-cancelar"); espera("editor-exportar-fallo")
        } finally { puerta.countDown(); PhotoEngine.wait = {} }
        Thread.sleep(600); rule.waitForIdle()
        assertTrue(MediaSave.saved.isEmpty()); assertTrue(AppDisk.list(AppDisk.temp()).none { "AllThis-" in it.path })
        rule.onNodeWithTag("editor-exportar-fallo").assertTextContains("cancelada", substring = true)
    }

    /** Cancelar y repetir: nunca dos dibujos a la vez, y se repite lo mismo que se pidió (compartir, a 1080), no guardar en Fotos. */
    @Test fun reintentarTrasCancelarEsperaYRepiteLoPedido() {
        val p = PhotoProjects.create(FotoFicticia.archivo(1600, 1200), "Grande ficticia", 1000).getOrThrow()
        val puerta = java.util.concurrent.CountDownLatch(1); val salidas = java.util.Collections.synchronizedList(mutableListOf<String>())
        abre(Screen.PhotoProject(p.id)); espera("editor-vista"); rule.irAFoto("exportar")
        rule.onNodeWithText("Para enviar · 1080").performScrollTo().performClick(); rule.waitForIdle()
        PhotoEngine.wait = { out -> salidas += out; if ("AllThis-" in out) puerta.await(10, java.util.concurrent.TimeUnit.SECONDS) }
        tocaPanel("editor-compartir"); espera("editor-cancelar"); rule.waitUntil(15_000) { salidas.size == 1 }
        tocaPanel("editor-cancelar"); espera("editor-exportar-reintentar")
        rule.irAFoto("color"); rule.irAFoto("exportar")
        tocaPanel("editor-exportar-reintentar"); espera("editor-cancelar")
        Thread.sleep(400); assertEquals(1, salidas.size, "el segundo espera a que acabe el primero")
        puerta.countDown()
        rule.waitUntil(15_000) { Device.shared != null }
        assertEquals(1080, ImageIO.read(File(Device.shared!!)).width); assertTrue(MediaSave.saved.isEmpty(), "nadie pidió guardarla en Fotos")
        assertEquals(1, AppDisk.list(AppDisk.temp()).count { "AllThis-" in it.path }, "la cancelada no deja rastro")
    }

    /** Salir mientras prepara no la corta: termina, se apunta y se dice en la lista. */
    @Test fun salirDuranteLaExportacionNoLaPierde() {
        val p = nuevo(); val puerta = java.util.concurrent.CountDownLatch(1)
        abre(Screen.PhotoEditor); espera("editor-proyecto-${p.id}"); toca("editor-proyecto-${p.id}"); espera("editor-vista"); rule.irAFoto("exportar")
        PhotoEngine.wait = { out -> if ("AllThis-" in out) puerta.await(10, java.util.concurrent.TimeUnit.SECONDS) }
        tocaPanel("editor-a-fotos"); espera("editor-cancelar")
        toca("editor-volver"); espera("editor-exportacion")
        puerta.countDown()
        rule.waitUntil(15_000) { disco(p).exports.size == 1 }
        rule.waitUntil(15_000) { runCatching { rule.onNodeWithTag("editor-exportacion").assertTextContains("Guardada en Fotos", substring = true) }.isSuccess }
        assertEquals(1, MediaSave.saved.size); assertTrue(AppDisk.list(AppDisk.temp()).none { "AllThis-" in it.path })
    }

    /** El bloqueo de la app quita la pantalla sin pasar por «Volver»: lo que el disco no admitió sigue ahí, y no se comparte sin verla. */
    @Test fun siLaPantallaSeCierraSolaNoSePierdeNada() {
        val p = nuevo(); var visible by mutableStateOf(true)
        rule.setContent { Box(Modifier.requiredSize(390.dp, 740.dp)) { EnHiloInterfaz { com.allthis.core.designsystem.theme.AllThisTheme { if (visible) com.allthis.ios.ui.PhotoEditorScreen(p.id) {} } } } }
        espera("editor-vista")
        val f = File(PhotoProjects.dir(p.id), PhotoProjects.FILE); val texto = f.readText()
        f.delete(); File(f, "x").apply { parentFile.mkdirs(); writeText("x") }
        rule.irAFoto("editar"); tocaPanel("editor-turn"); tocaPanel("editor-espejo"); espera("editor-sin-guardar")
        rule.runOnIdle { visible = false }; rule.waitForIdle()
        rule.runOnIdle { visible = true }; espera("editor-sin-guardar")
        f.deleteRecursively(); f.writeText(texto)
        toca("editor-guardar-otra-vez"); assertTrue(disco(p).history.current.flip)
        // Compartir: si al terminar no se ve el editor, espera a que vuelva.
        val puerta = java.util.concurrent.CountDownLatch(1); PhotoEngine.wait = { out -> if ("AllThis-" in out) puerta.await(10, java.util.concurrent.TimeUnit.SECONDS) }
        rule.irAFoto("exportar"); tocaPanel("editor-compartir"); espera("editor-cancelar")
        rule.runOnIdle { visible = false }; puerta.countDown()
        rule.waitUntil(15_000) { PhotoExporter.states.value[p.id] is com.allthis.ios.data.ExportState.Ready }
        rule.waitForIdle(); assertEquals(null, Device.shared)
        rule.runOnIdle { visible = true }; rule.waitUntil(15_000) { Device.shared != null }
    }

    /** Con el recorte a tamaño completo no hay nada que mover: el control lo dice y no apunta pasos vacíos. */
    @Test fun moverElRecorteSoloCuandoHayMargen() {
        val p = nuevo(); abre(Screen.PhotoProject(p.id)); espera("editor-vista"); rule.irAFoto("editar")
        rule.onNodeWithTag("editor-cx-valor").performScrollTo().assertTextContains("Sin margen")
        rule.onNodeWithTag("editor-cx").assertIsNotEnabled()
        tocaPanel("editor-proporcion-1:1")
        rule.onNodeWithTag("editor-cx").performScrollTo().assertIsEnabled(); rule.onNodeWithTag("editor-cy").assertIsNotEnabled()
        pon("editor-zoom", 2f); rule.onNodeWithTag("editor-cy").performScrollTo().assertIsEnabled()
    }

    /** Lo pedido en la lista sigue aunque se cierre: el borrado confirmado y la foto elegida con la app bloqueada. */
    @Test fun borrarYCrearSiguenSiSeCierraLaLista() {
        val p = nuevo(); var visible by mutableStateOf(true); val abiertos = mutableListOf<String>()
        rule.setContent { Box(Modifier.requiredSize(390.dp, 740.dp)) { EnHiloInterfaz { com.allthis.core.designsystem.theme.AllThisTheme { if (visible) com.allthis.ios.ui.PhotoEditorHomeScreen({ abiertos += it }) {} } } } }
        espera("editor-proyecto-${p.id}")
        val puerta = java.util.concurrent.CountDownLatch(1); val dentro = java.util.concurrent.CountDownLatch(1)
        PhotoEngine.wait = { dentro.countDown(); puerta.await(10, java.util.concurrent.TimeUnit.SECONDS) }
        val dibujo = Thread { kotlinx.coroutines.runBlocking { com.allthis.ios.data.PhotoRenders.one { PhotoProjects.renderThumb(p.copy(updatedAt = 5)) } } }.apply { start() }
        dentro.await()
        tocaPanel("editor-borrar-${p.id}"); toca("editor-borrar-si"); espera("editor-vacio")
        // Y una foto elegida cuya lista ya no está cuando llega.
        Device.photo = FotoFicticia.archivo(); toca("editor-elegir")
        rule.runOnIdle { visible = false }; rule.waitForIdle()
        puerta.countDown(); dibujo.join()
        rule.waitUntil(15_000) { com.allthis.ios.data.PhotoShelf.state.value.let { !it.creating && it.deleting.isEmpty() } }
        assertFalse(File(PhotoProjects.dir(p.id)).exists()); assertEquals(null, PhotoProjects.list().single().problem)
        assertTrue(PhotoProjects.save(p).isFailure); assertFalse(File(PhotoProjects.dir(p.id)).exists(), "un guardado tardío no resucita lo borrado")
        rule.runOnIdle { visible = true }; espera("editor-proyecto-${PhotoProjects.list().single().id}")
        assertTrue(abiertos.isEmpty(), "no se abre sola más tarde")
    }

    /** El resultado se ve con otro grupo abierto, deja de decirse al seguir editando, y «Al 100 %» no engaña. */
    @Test fun elResultadoSeVeEnOtroGrupoYSeQuitaAlEditar() {
        val p = nuevo(); val puerta = java.util.concurrent.CountDownLatch(1)
        abre(Screen.PhotoProject(p.id)); espera("editor-vista"); rule.irAFoto("exportar")
        PhotoEngine.wait = { out -> if ("AllThis-" in out) puerta.await(10, java.util.concurrent.TimeUnit.SECONDS) }
        MediaSave.refuse = "Sin permiso para guardar en Fotos."
        tocaPanel("editor-a-fotos"); espera("editor-cancelar"); rule.irAFoto("color"); tocaPanel("editor-contrast"); puerta.countDown()
        espera("editor-resultado"); rule.onNodeWithTag("editor-resultado").assertTextContains("Sin permiso", substring = true)
        MediaSave.refuse = null; toca("editor-resultado-ver"); tocaPanel("editor-exportar-reintentar"); espera("editor-exportada")
        rule.irAFoto("color"); rule.onNodeWithTag("editor-resultado").assertExists()
        pon("editor-color", 0.5f)
        assertEquals(0.5f, disco(p).history.current.contrast, "sigue en Contraste al volver")
        assertTrue(rule.onAllNodesWithTag("editor-resultado").fetchSemanticsNodes().isEmpty(), "«guardada» no puede referirse a lo nuevo")
        rule.irAFoto("efectos"); tocaPanel("editor-filtro-byn"); pon("editor-intensidad", 0.3f)
        rule.onNodeWithTag("editor-intensidad-quitar").assertTextContains("Al 100 %"); toca("editor-intensidad-quitar")
        assertEquals("byn" to 1f, disco(p).history.current.let { it.filter to it.amount })
    }

    /** Exportar otro proyecto no tira lo que este tenía listo para compartir, y lo ya compartido no se acumula. */
    @Test fun loListoDeUnProyectoSobreviveAOtraExportacion() {
        val a = nuevo(); val b = PhotoProjects.create(FotoFicticia.archivo(), "Otra ficticia", 2000).getOrThrow()
        fun listo(p: PhotoProject) = PhotoExporter.states.value[p.id] as? com.allthis.ios.data.ExportState.Ready
        fun temporales() = AppDisk.list(AppDisk.temp()).count { "AllThis-" in it.path }
        val r = com.allthis.ios.data.ExportRequest(toPhotos = false)
        fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
        ui { PhotoExporter.start(a, r, HiloInterfaz) }; rule.waitUntil(15_000) { listo(a) != null }
        ui { PhotoExporter.start(b, r, HiloInterfaz) }; rule.waitUntil(15_000) { listo(b) != null }
        assertTrue(File(listo(a)!!.paths.first()).exists()); assertEquals(2, temporales())
        ui { PhotoExporter.shared(listo(a)!!); PhotoExporter.start(a, r, HiloInterfaz) }; rule.waitUntil(15_000) { listo(a) != null }
        assertEquals(2, temporales(), "lo compartido antes se ha quitado")
    }

    /** Una foto de iCloud tarda: se dice, se puede cancelar, y si falla se explica. */
    @Test fun traerLaFotoAvisaSeCancelaYExplicaElFallo() {
        Device.photo = FotoFicticia.archivo(); PhotoPicker.hold = true
        abre(Screen.PhotoEditor); espera("editor-vacio")
        toca("editor-elegir"); rule.onNodeWithText("Trayendo la foto…").assertExists(); rule.onNodeWithTag("editor-elegir").assertIsNotEnabled()
        toca("editor-cancelar-foto"); rule.onNodeWithTag("editor-elegir").assertIsEnabled(); assertTrue(PhotoProjects.list().isEmpty())
        toca("editor-elegir"); rule.runOnIdle { PhotoPicker.deliver("No se ha podido traer esa foto. Si está en iCloud, hace falta conexión.") }
        rule.onNodeWithTag("editor-mensaje").assertTextContains("iCloud", substring = true)
        toca("editor-elegir"); rule.runOnIdle { PhotoPicker.deliver() }; espera("editor-vista")
        assertEquals(1, PhotoProjects.list().size)
    }

    /** Si el disco no deja guardar, se dice, no se pierde lo hecho y no se sale sin avisar. */
    @Test fun sinPoderGuardarAvisaYNoSaleSinPreguntar() {
        val p = nuevo()
        abre(Screen.PhotoEditor); espera("editor-proyecto-${p.id}"); toca("editor-proyecto-${p.id}"); espera("editor-vista")
        // Una carpeta en el sitio del archivo: ninguna escritura puede cambiarla.
        val f = File(PhotoProjects.dir(p.id), PhotoProjects.FILE); val texto = f.readText()
        f.delete(); File(f, "x").apply { parentFile.mkdirs(); writeText("x") }
        rule.irAFoto("editar"); tocaPanel("editor-turn"); tocaPanel("editor-espejo")
        espera("editor-sin-guardar")
        toca("editor-volver"); espera("editor-salir-sin-guardar")
        f.deleteRecursively(); f.writeText(texto)
        // Salir sin guardar descarta de verdad: al volver a entrar está lo guardado.
        toca("editor-salir-sin-guardar"); espera("editor-proyecto-${p.id}"); toca("editor-proyecto-${p.id}"); espera("editor-vista")
        assertFalse(disco(p).history.current.flip); rule.onNodeWithTag("editor-deshacer").assertIsNotEnabled()
        f.delete(); File(f, "x").apply { parentFile.mkdirs(); writeText("x") }
        rule.irAFoto("editar"); tocaPanel("editor-turn"); tocaPanel("editor-espejo"); espera("editor-sin-guardar"); toca("editor-volver"); espera("editor-salir-reintentar")
        f.deleteRecursively(); f.writeText(texto)
        toca("editor-salir-reintentar"); espera("editor-proyecto-${p.id}")
        assertTrue(disco(p).history.current.flip, "al arreglarse el disco se guarda lo que había")
    }

    @Test fun proyectoDanadoYProyectoQueNoExiste() {
        val p = nuevo(); File(PhotoProjects.dir(p.id), PhotoProjects.FILE).writeText("roto")
        abre(Screen.PhotoEditor); espera("editor-proyecto-${p.id}"); toca("editor-proyecto-${p.id}")
        rule.onNodeWithTag("editor-problema").assertExists()
        assertEquals("roto", File(PhotoProjects.dir(p.id), PhotoProjects.FILE).readText())
    }

    @Test fun borrarPideConfirmacion() {
        val p = nuevo()
        abre(Screen.PhotoEditor); espera("editor-proyecto-${p.id}")
        tocaPanel("editor-borrar-${p.id}"); rule.onNodeWithText("Cancelar").performClick(); rule.waitForIdle()
        assertNotNull(PhotoProjects.load(p.id).project)
        tocaPanel("editor-borrar-${p.id}"); toca("editor-borrar-si"); espera("editor-vacio")
        assertTrue(PhotoProjects.list().isEmpty())
    }

    /** Todo a mano en pantallas pequeñas, con letra al 200 % y tumbado: la foto conserva sitio y nada queda tapado. */
    @Test fun cabeEnPantallasPequeniasConLetraGrande() {
        val p = nuevo()
        var size by mutableStateOf(DpSize(320.dp, 568.dp)); var font by mutableStateOf(1f)
        val store = Store()
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density * minOf(1f, 760f / size.height.value), font)) { Box(Modifier.requiredSize(size)) { EnHiloInterfaz { AllThisIosApp(store, Screen.PhotoProject(p.id)) } } }
        }
        espera("editor-vista")
        val bad = mutableListOf<String>()
        listOf(DpSize(320.dp, 568.dp), DpSize(430.dp, 932.dp), DpSize(568.dp, 320.dp)).forEach { s ->
            listOf(1f, 1.5f, 2f).forEach { f ->
                rule.runOnIdle { size = s; font = f }; rule.waitForIdle()
                val here = "${s.width}×${s.height} letra $f"
                listOf("editar", "color", "efectos", "exportar").forEach { g ->
                    rule.irAFoto(g)
                    val v = with(rule.density) { rule.onNodeWithTag("editor-vista").fetchSemanticsNode().boundsInRoot.let { it.width.toDp() to it.height.toDp() } }
                    if (v.first < 120.dp || v.second < 90.dp) bad += "$here/$g: la vista previa mide $v"
                    listOf("editor-volver", "editor-deshacer", "editor-antes", "editor-grupo-exportar").forEach { t -> runCatching { rule.onNodeWithTag(t).assertIsDisplayed() }.onFailure { bad += "$here/$g: $t no se ve" } }
                }
            }
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n"))
    }

    @Test fun saleEnHerramientasYEnElBuscadorSinLlenarElInicio() {
        assertEquals(Screen.PhotoEditor, IosAvailability.ready[OwnNodes.EDITOR])
        assertTrue(OwnNodes.children(NodeIds.AREA_TOOLS).any { it.id == OwnNodes.EDITOR })
        listOf("editar foto", "recortar", "filtros").forEach { q -> assertEquals("nodo:${OwnNodes.EDITOR}", GoTo.search(q, IosAvailability.ready.keys, emptyList()).first().key, q) }
        // Solo se anuncia lo que hay: nada de vídeo, audio ni texto hasta que existan.
        val text = OwnNodes.functionsOf(OwnNodes.byId(OwnNodes.EDITOR)!!).joinToString(" ").lowercase()
        listOf("vídeo", "audio", "texto").forEach { assertFalse(it in text, it) }
    }
}
