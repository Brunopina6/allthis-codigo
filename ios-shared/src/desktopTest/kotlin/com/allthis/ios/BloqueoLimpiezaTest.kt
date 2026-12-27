package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Device
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Job
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.Movement
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.PhotoAccess
import com.allthis.ios.data.PhotoLibrary
import com.allthis.ios.data.PhotoMeta
import com.allthis.ios.data.PhotoScan
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ShiftType
import com.allthis.ios.data.Store
import com.allthis.ios.data.Trash
import com.allthis.ios.data.UndoCenter
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** CleanThis, Limpiar Fotos y Foto a realidad conservan lo elegido tras un bloqueo, sin confirmar nada solas ni enseñar secciones protegidas (27-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BloqueoLimpiezaTest {
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-limpieza").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; limpia()
    }
    @After fun luego() = limpia()
    private fun limpia() { Device.photo = null; Device.slowPhoto = null; Device.deleted.clear(); Ocr.answer = null; Ocr.hold = false; Ocr.release(); Ocr.calls.clear(); AppDisk.beforeRead = null; AppDisk.beforeList = null; Ocr.gap = null; LocalFiles.failWrites = false; PhotoLibrary.reset(); PhotoScan.reset() }

    private fun con(f: (AppData) -> AppData = { it }) = Store().also { s -> s.update { f(it.copy(animationsOn = false, hapticsOn = false, lockOn = true, lockAfterSeconds = 0)) } }
    private fun en(s: Store, donde: Screen, alto: Float = 9000f, prueba: SkikoComposeUiTest.() -> Unit) = enUnHilo {
        runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { s.data.value.lockedNodes.forEach(NodeLock::unlock); setContent { AllThisIosApp(s, donde) }; waitForIdle(); prueba() }
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }
    private fun SkikoComposeUiTest.marcado(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ToggleableState] == ToggleableState.On
    private fun SkikoComposeUiTest.elegido(t: String) = onAllNodes(isSelected() and hasText(t)).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.chip(t: String) { onNode(hasText(t) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(tag: String, t: String) { onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.hasta(que: String, si: () -> Boolean) { runCatching { waitUntil(timeoutMillis = 10_000) { si() } }.getOrElse { throw AssertionError("no llega: $que") }; waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.sale(entre: () -> Unit = {}) {
        Biometrics.succeed = false; runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(1, hay("bloqueo")); entre(); waitForIdle()
        Biometrics.succeed = true; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo"))
    }
    private fun foto(texto: String) { Device.photo = "tmp/foto.jpg"; Ocr.answer = { texto } }

    // ───────────── Foto a realidad ─────────────

    @Test fun fotoConservaLoElegido() {
        val s = con(); foto("SUPER EJEMPLO\n17/12/2026\nTOTAL 2,10")
        en(s, Screen.PhotoActions()) {
            toca("foto-galeria"); escribe("foto-titulo-a0", "Merienda"); escribe("foto-importe-a0", "3,")
            sale()
            assertEquals("Merienda", escrito("foto-titulo-a0")); assertEquals("3,", escrito("foto-importe-a0"), "tal como se estaba escribiendo")
            assertTrue("Parece" in texto("foto-parece"))
            escribe("foto-importe-a0", "3,50"); toca("foto-marcar-a0"); sale(); assertTrue(!marcado("foto-marcar-a0")); toca("foto-marcar-a0")
            toca("foto-organizar"); assertEquals(350, s.data.value.movements.single().cents)
            // Lo guardado sigue contándose como guardado: no se apunta dos veces, y se puede deshacer.
            sale(); assertEquals(1, hay("foto-guardado-a0")); assertTrue("Organizar todo (0)" in texto("foto-organizar")); assertTrue("Hecho" in texto("foto-resultado"))
            toca("foto-deshacer"); assertTrue(s.data.value.movements.isEmpty())
        }
    }

    /** Otra foto no hereda el importe a medio escribir de la anterior. */
    @Test fun otraFotoEmpiezaDeCero() {
        foto("SUPER EJEMPLO\n17/12/2026\nTOTAL 2,10")
        en(con(), Screen.PhotoActions()) {
            toca("foto-galeria"); escribe("foto-importe-a0", "9,99"); foto("BAR EJEMPLO\n17/12/2026\nTOTAL 4,20"); toca("foto-galeria"); assertEquals("4,20", escrito("foto-importe-a0"))
        }
    }

    @Test fun fotoLeyendoseMientrasSeBloquea() {
        foto("comprar leche, pan"); Ocr.hold = true
        en(con(), Screen.PhotoActions()) {
            toca("foto-galeria"); assertTrue("Leyendo" in texto("foto-mensaje"))
            sale { runOnIdle { Ocr.release() } }
            assertTrue("2 acciones" in texto("foto-cuantas")); assertEquals(0, hay("foto-mensaje")); assertEquals(1, Ocr.calls.size); assertTrue("tmp/foto.jpg" in Device.deleted)
        }
    }

    /** Leída ya de vuelta, con la pantalla a la vista: una clave dentro no impide ver lo que propone. */
    @Test fun leidaDespuesDeVolver() {
        foto("comprar sal, aceite\nhttps://ana:secreta@ejemplo.org/"); Ocr.hold = true
        en(con(), Screen.PhotoActions()) { toca("foto-galeria"); sale(); runOnIdle { Ocr.release() }; waitForIdle(); assertEquals(1, hay("foto-cuantas")) }
    }

    @Test fun laCompartidaSeLeeUnaVez() {
        Ocr.answer = { "comprar leche, pan" }
        en(con(), Screen.PhotoActions("Recibido/x.jpg")) { hasta("la lectura") { hay("foto-cuantas") == 1 }; sale(); assertEquals(1, Ocr.calls.size); assertEquals(1, hay("foto-cuantas")) }
        // Leyéndose y sin texto: tampoco se pide otra vez.
        Ocr.calls.clear(); Ocr.hold = true
        en(con(), Screen.PhotoActions("Recibido/y.jpg")) { sale(); assertEquals(1, Ocr.calls.size); Ocr.answer = { "" }; runOnIdle { Ocr.release() }; waitForIdle(); assertTrue("No se ha leído texto" in texto("foto-mensaje")); sale(); assertEquals(1, Ocr.calls.size) }
    }

    @Test fun conUnaClaveDentroNoSeGuarda() {
        val s = con(); foto("comprar leche, pan")
        en(s, Screen.PhotoActions()) {
            toca("foto-galeria"); toca("foto-organizar"); assertEquals(2, s.data.value.shopping.size)
            foto("comprar sal, aceite\nhttps://ana:secreta@ejemplo.org/"); toca("foto-galeria"); assertEquals(1, hay("foto-cuantas"))
            sale()
            assertEquals(0, hay("foto-accion")); assertEquals(0, dice("secreta")); assertTrue("había una clave" in texto("foto-mensaje"))
            toca("foto-deshacer"); assertTrue(s.data.value.shopping.isEmpty(), "lo de la foto anterior aún se puede deshacer")
        }
    }

    /** La clave llega leída con la pantalla ya tapada: tampoco se queda. */
    @Test fun conUnaClaveLeidaMientrasSeBloquea() {
        foto("comprar sal, aceite\nhttps://ana:secreta@ejemplo.org/"); Ocr.hold = true
        en(con(), Screen.PhotoActions()) { toca("foto-galeria"); sale { runOnIdle { Ocr.release() } }; assertEquals(0, hay("foto-accion")); assertTrue("había una clave" in texto("foto-mensaje")) }
    }

    /** Sin espacio al guardar y con la lista ya olvidada: «Volver a guardar» escribe de verdad antes de decir que está. */
    @Test fun sinEspacioYConClaveSeGuardaDeVerdad() {
        val s = con(); foto("comprar sal, aceite\nhttps://ana:secreta@ejemplo.org/")
        en(s, Screen.PhotoActions()) {
            toca("foto-galeria"); LocalFiles.failWrites = true; toca("foto-organizar"); assertTrue("no se ha podido guardar" in texto("foto-resultado"))
            sale(); assertTrue("Volver a guardar" in texto("foto-organizar")); toca("foto-organizar"); assertTrue("no se ha podido guardar" in texto("foto-resultado"), "sigue sin espacio")
            LocalFiles.failWrites = false; assertTrue(Store().data.value.shopping.isEmpty()); toca("foto-organizar"); assertEquals(2, Store().data.value.shopping.size); assertTrue("ya está guardado" in texto("foto-resultado"))
        }
    }

    /** El mismo gasto se apunta por otro lado con la foto ya leída: no se repite sin avisar, y si se insiste, sí. */
    @Test fun apuntadoPorOtroLadoMientrasTanto() {
        val s = con(); foto("SUPER EJEMPLO\n17/12/2026\nTOTAL 2,10")
        en(s, Screen.PhotoActions()) {
            toca("foto-galeria"); sale { runOnIdle { s.update { it.copy(movements = it.movements + Movement("m", 210, false, "Otros", "", "2026-12-17", 1)) } } }
            toca("foto-organizar"); assertEquals(1, s.data.value.movements.size); assertTrue("Sin marcar 1" in texto("foto-resultado") && "No he guardado nada" in texto("foto-resultado")); assertEquals(1, hay("foto-repetido")); assertTrue(!marcado("foto-marcar-a0"))
            toca("foto-marcar-a0"); toca("foto-organizar"); assertEquals(2, s.data.value.movements.size)
        }
    }

    /** Un aviso, un fallo y una lectura en marcha también siguen. */
    @Test fun fotoAvisosYFallos() {
        foto("SUPER EJEMPLO\n17/12/2026\nTOTAL 2,10"); Ocr.gap = { com.allthis.ios.data.OcrGap(3, listOf(2)) }
        en(con(), Screen.PhotoActions()) {
            toca("foto-galeria"); assertTrue("página 2" in texto("foto-mensaje")); escribe("foto-importe-a0", ""); toca("foto-organizar"); assertTrue("Reintentar" in texto("foto-organizar")); sale(); assertTrue("Reintentar" in texto("foto-organizar")); assertTrue("página 2" in texto("foto-mensaje"))
            Ocr.gap = null; Ocr.hold = true; toca("foto-galeria"); val n = Ocr.calls.size; sale(); toca("foto-galeria"); assertEquals(n, Ocr.calls.size, "ya se está leyendo una")
        }
    }

    /** Se sale de verdad y se vuelve: empieza de cero. Abrir otra encima, no. */
    @Test fun alSalirSeOlvida() {
        foto("comprar leche, pan")
        en(con(), Screen.Home) {
            fun enlace(u: String) { runOnIdle { assertTrue(com.allthis.ios.data.IncomingLinks.handle(u)) }; waitForIdle() }
            fun abre() { enlace("allthis://nuevo"); toca("rapido-foto") }
            abre(); toca("foto-galeria"); enlace("allthis://buscar"); assertEquals(0, hay("foto-cuantas")); vuelve(); assertEquals(1, hay("foto-cuantas")); vuelve(); abre(); assertEquals(1, hay("foto-galeria")); assertEquals(0, hay("foto-cuantas"))
        }
    }

    private val cuadrante = "CUADRANTE DICIEMBRE 2026\nNombre 21 22 23 24 25 26 27\nAna Ejemplo M M T L L N N\nPrueba Persona T T M M L L 07-15"
    private fun trabajo(d: AppData) = d.copy(jobs = listOf(Job("j", "Fábrica Uno"), Job("k", "Fábrica Dos")), shiftTypes = listOf(ShiftType("tm", "j", "Mañana Rara", 360, 840), ShiftType("tt", "j", "Tarde Rara", 840, 1320)), lockedNodes = listOf("work.main"))

    /** Con Trabajo otra vez protegido no se ve de qué empleo son los turnos, pero lo elegido se guarda igual. */
    @Test fun trabajoProtegidoTrasElBloqueo() {
        val s = con(::trabajo); foto(cuadrante)
        en(s, Screen.PhotoActions()) {
            toca("foto-galeria"); onAllNodesWithTag("foto-fila")[1].performSemanticsAction(SemanticsActions.OnClick); waitForIdle()
            assertEquals(1, hay("foto-empleo")); assertTrue(dice("Fábrica") > 0); val cuantas = texto("foto-cuantas")
            sale()
            assertEquals(cuantas, texto("foto-cuantas")); assertEquals(0, hay("foto-empleo")); assertEquals(0, dice("Fábrica")); for (h in listOf("14:00", "22:00", "840")) assertEquals(0, dice(h), h); assertEquals(0, hay("foto-hora-a0")); assertTrue(dice("Trabajo está protegido") > 0)
            toca("foto-organizar"); assertTrue(s.data.value.workShifts.isNotEmpty()); assertTrue(s.data.value.workShifts.all { it.jobId == "j" && (it.start == null && it.kind == "Libre" || it.start == 840 || it.start == 420 || it.start == 360) }, "con sus horas: ${s.data.value.workShifts}"); assertEquals(0, dice("14:00"))
            runOnIdle { NodeLock.unlock("work.main") }; waitForIdle(); assertEquals(0, dice("Trabajo está protegido")); assertTrue(dice("14:00") > 0)
        }
    }

    /** El empleo elegido y la fila siguen: cambiar uno no pierde el otro. Si el empleo desaparece, se dice y se elige otro. */
    @Test fun empleoYFilaTrasElBloqueo() {
        val s = con { trabajo(it).copy(lockedNodes = emptyList()) }; foto(cuadrante)
        en(s, Screen.PhotoActions()) {
            toca("foto-galeria"); onAllNodesWithTag("foto-fila")[1].performSemanticsAction(SemanticsActions.OnClick); waitForIdle(); val cuantas = texto("foto-cuantas"); assertTrue("14:00" in escrito("foto-hora-a0"))
            sale(); chip("Fábrica Dos"); assertEquals(cuantas, texto("foto-cuantas")); assertEquals(0, hay("foto-fila")); assertEquals("", escrito("foto-hora-a0")); sale(); assertEquals(1, elegido("Fábrica Dos"))
            runOnIdle { s.update { d -> d.copy(jobs = d.jobs.filter { it.id == "j" }) } }; waitForIdle(); assertEquals(1, hay("foto-empleo-falta")); chip("Fábrica Uno"); assertEquals(0, hay("foto-empleo-falta")); assertEquals("14:00", escrito("foto-hora-a0"))
            toca("foto-organizar"); assertTrue(s.data.value.workShifts.isNotEmpty() && s.data.value.workShifts.all { it.jobId == "j" })
        }
    }

    /** El empleo elegido vale para la foto siguiente, y la hoja sin leer se sigue diciendo al elegir la fila después de volver. */
    @Test fun otroCuadranteTrasElBloqueo() {
        val s = con { trabajo(it).copy(lockedNodes = emptyList()) }; foto(cuadrante); Ocr.gap = { com.allthis.ios.data.OcrGap(3, listOf(2)) }
        fun SkikoComposeUiTest.fila() { onAllNodesWithTag("foto-fila")[1].performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
        en(s, Screen.PhotoActions()) {
            toca("foto-galeria"); sale(); fila(); assertTrue("página 2" in texto("foto-mensaje"))
            chip("Fábrica Dos"); sale(); toca("foto-galeria"); fila(); assertEquals(1, elegido("Fábrica Dos"))
        }
    }

    /** Ni el aviso de repetido ni el de coincidencia dicen lo de una sección protegida. */
    @Test fun avisosDeSeccionesProtegidas() {
        val s = con { it.copy(movements = listOf(Movement("m", 210, false, "Otros", "", "2026-12-17", 1)), lockedNodes = listOf("finance.main")) }; foto("SUPER EJEMPLO\n17/12/2026\nTOTAL 2,10")
        en(s, Screen.PhotoActions()) { toca("foto-galeria"); assertTrue("Ya hay un gasto" in texto("foto-repetido")); sale(); assertTrue("protegida" in texto("foto-repetido")); assertEquals(0, dice("Ya hay un gasto")) }
        val a = com.allthis.ios.data.PhotoAction("a", com.allthis.ios.data.PhotoActionKind.EVENT, "Cena", "2026-12-20", "21:00"); val d = AppData(events = listOf(CountdownEvent("e", "Cumple de Ana", "2026-12-01", "2026-12-20", time = "21:00", familyKind = "cumple")))
        val c = com.allthis.ios.data.PhotoActions.check(a, d); assertTrue("Cumple de Ana" in c.conflict!!); assertTrue("Ana" !in com.allthis.ios.data.PhotoActions.cover(c, setOf("family.people")).conflict!!)
        val taller = com.allthis.ios.data.PhotoAction("a", com.allthis.ios.data.PhotoActionKind.EXPENSE, "Taller", "2026-12-20", note = "Coche Rojo", workshop = true); assertEquals("", com.allthis.ios.data.PhotoActions.cover(taller, setOf("garage.vehicles")).note)
    }

    @Test fun garajeProtegidoTrasElBloqueo() {
        val s = con { d -> d.copy(records = listOf(Rec("a", "vehicle", "Coche Rojo", place = "1234 BCD", number = 100_000.0), Rec("b", "vehicle", "Coche Azul", place = "5678 FGH", number = 1.0)), lockedNodes = listOf("garage.vehicles")) }
        foto("TALLER EJEMPLO S.L.\n15/12/2026\nMatrícula 1234 BCD\nCambio de aceite 45,00\nMano de obra 30,00\n120.350 km\nTOTAL 75,00")
        en(s, Screen.PhotoActions()) {
            toca("foto-galeria"); assertEquals(1, hay("foto-vehiculo-a0")); assertTrue(dice("Coche Rojo") > 0)
            sale(); assertEquals(0, hay("foto-vehiculo-a0")); assertEquals(0, dice("Coche")); assertEquals(1, hay("foto-vehiculo-oculto-a0"))
            toca("foto-organizar"); assertEquals(1, s.data.value.movements.size); assertTrue(s.data.value.movements.single().source.startsWith("vcost:a:"), "también en su vehículo")
            assertEquals(0, dice("Coche Rojo")); toca("foto-deshacer"); runOnIdle { NodeLock.unlock("garage.vehicles") }; waitForIdle(); assertEquals(1, elegido("Coche Rojo"), "sigue elegido"); assertEquals(1, elegido("Coche Rojo"))
        }
    }

    // ───────────── CleanThis ─────────────

    private fun pon(rel: String, t: Long, b: ByteArray = ByteArray(70_000) { (it % 13).toByte() }) = File(AppDisk.documents(), rel).apply { parentFile.mkdirs(); writeBytes(b); setLastModified(t) }
    private fun tres() { pon("Descargas/uno.jpg", 1_700_000_000_000); pon("Descargas/dos.jpg", 1_700_000_100_000); pon("Descargas/tres.jpg", 1_700_000_200_000) }
    private fun SkikoComposeUiTest.duplicados() { hasta("el análisis") { hay("grupo") > 0 }; chip("Duplicados"); toca("buscar-duplicados"); hasta("los duplicados") { hay("revisar-uno-a-uno") == 1 } }

    @Test fun limpiezaConservaLoElegido() {
        tres()
        en(con(), Screen.CleanThis) {
            duplicados(); assertTrue(marcado("marcar-dos.jpg") && marcado("marcar-tres.jpg") && !marcado("marcar-uno.jpg"))
            toca("marcar-dos.jpg"); assertTrue(!marcado("marcar-dos.jpg"))
            sale()
            assertEquals(1, elegido("Duplicados")); assertTrue(!marcado("marcar-dos.jpg"), "no se marca otra vez lo que se quitó"); assertTrue(marcado("marcar-tres.jpg")); assertEquals(1, hay("liberable-duplicados"))
            chip("Conservar: la más reciente"); sale(); assertTrue(!marcado("marcar-tres.jpg") && marcado("marcar-uno.jpg")); assertEquals(1, elegido("Conservar: la más reciente"))
            // La confirmación no espera detrás del bloqueo, y nada se ha movido.
            toca("mover-papelera"); assertEquals(1, hay("confirmar")); sale(); assertEquals(0, hay("confirmar")); assertTrue(Trash.entries().isEmpty())
            toca("revisar-uno-a-uno"); toca("revisar-papelera"); val va = texto("progreso-revision"); sale(); assertEquals(va, texto("progreso-revision"))
            toca("revisar-salir"); toca("mover-papelera"); toca("confirmar"); hasta("mover") { hay("mensaje-limpieza") == 1 }; assertEquals(2, Trash.entries().size)
            sale(); assertTrue("Movidos a la papelera: 2" in texto("mensaje-limpieza"))
            chip("Papelera"); toca("marcar-papelera-uno.jpg"); sale(); assertTrue(marcado("marcar-papelera-uno.jpg"))
            toca("borrar-definitivo"); assertEquals(1, hay("confirmar")); sale(); assertEquals(0, hay("confirmar")); assertEquals(2, Trash.entries().size)
            // Lo que ya no está en la papelera deja de contarse.
            sale { Trash.purge(Trash.entries().filter { it.rel.endsWith("uno.jpg") }.map { it.id }.toSet()) }; assertTrue("(0)" in texto("borrar-definitivo"))
            chip("Grandes"); chip("≥ 100 MB"); sale(); assertEquals(1, elegido("≥ 100 MB"))
        }
    }

    /** La copia que se iba a conservar desaparece con la pantalla tapada: no se tiran las que quedan. */
    @Test fun sinLaCopiaQueSeConserva() {
        tres()
        en(con(), Screen.CleanThis) {
            duplicados(); sale { File(AppDisk.documents(), "Descargas/uno.jpg").delete() }; toca("mover-papelera"); toca("confirmar"); hasta("el aviso") { hay("mensaje-limpieza") == 1 }
            assertTrue("sin mover: 2" in texto("mensaje-limpieza")); assertTrue(Trash.entries().isEmpty()); assertTrue(File(AppDisk.documents(), "Descargas/dos.jpg").exists())
        }
        // Si se marcan todas a propósito, se mueven.
        val g = listOf("a", "b").map { com.allthis.ios.data.CleanItem(it, com.allthis.ios.data.DiskArea.DOCS, it, 1, 1, com.allthis.ios.data.FileGroup.OTHER, null) }
        assertEquals(emptySet(), com.allthis.ios.data.CleanDupes.orphans(listOf(g), setOf("a", "b")) { true }); assertEquals(setOf("b"), com.allthis.ios.data.CleanDupes.orphans(listOf(g), setOf("b", "z")) { false })
    }

    /** Bloquear mientras se analiza: acaba, y no empieza otro a la vez. */
    @Test fun analizandoMientrasSeBloquea() {
        tres(); val sigue = CountDownLatch(1); val veces = java.util.concurrent.atomic.AtomicInteger(); val cual = AppDisk.caches().trimEnd('/'); AppDisk.beforeList = { if (it.trimEnd('/') == cual) { veces.incrementAndGet(); sigue.await(20, TimeUnit.SECONDS) } }
        en(con(), Screen.CleanThis) { hasta("que empiece") { veces.get() == 1 }; sale(); Thread.sleep(200); assertEquals(1, veces.get()); sigue.countDown(); hasta("el análisis") { hay("grupo") > 0 }; assertEquals(1, veces.get()); sale(); Thread.sleep(200); assertEquals(1, veces.get(), "al volver no se repite") }
    }

    /** La búsqueda sigue con la pantalla tapada y se corta al salir de ella. */
    @Test fun buscandoDuplicados() {
        tres(); val sigue = CountDownLatch(1); val leidos = java.util.concurrent.atomic.AtomicInteger()
        en(con(), Screen.CleanThis) {
            hasta("el análisis") { hay("grupo") > 0 }; chip("Duplicados"); AppDisk.beforeRead = { leidos.incrementAndGet(); sigue.await(20, TimeUnit.SECONDS) }
            toca("buscar-duplicados"); hasta("la lectura") { leidos.get() == 1 }; assertEquals(1, hay("progreso-duplicados"))
            sale { sigue.countDown() }; hasta("los duplicados") { hay("revisar-uno-a-uno") == 1 }; assertTrue(marcado("marcar-dos.jpg"))
        }
        val otra = CountDownLatch(1); leidos.set(0)
        en(con(), Screen.CleanThis) {
            hasta("el análisis") { hay("grupo") > 0 }; chip("Duplicados"); AppDisk.beforeRead = { leidos.incrementAndGet(); otra.await(20, TimeUnit.SECONDS) }
            toca("buscar-duplicados"); hasta("la lectura") { leidos.get() == 1 }
        }
        otra.countDown(); Thread.sleep(500); assertEquals(1, leidos.get(), "al salir no se sigue leyendo")
    }

    // ───────────── Limpiar Fotos ─────────────

    private fun fotos() {
        PhotoLibrary.access = PhotoAccess.FULL
        PhotoLibrary.library = listOf("a", "b", "c").mapIndexed { i, id -> PhotoMeta(id, created = 1_765_000_000_000 + i * 86_400_000L, bytes = 3_000_000, width = 4032, height = 3024) }; PhotoLibrary.hashes += mapOf("a" to "h", "b" to "h", "c" to "h")
    }

    @Test fun limpiarFotosConserva() {
        fotos()
        en(con(), Screen.CleanThis) {
            hasta("el análisis") { hay("analizar") == 1 }; toca("limpiar-fotos"); chip("Muy parecidas"); toca("fotos-analizar"); hasta("el resultado") { hay("fotos-borrar") == 1 }
            assertTrue(marcado("foto-b")); toca("foto-b"); sale()
            assertEquals(1, hay("fotos-resumen")); assertTrue(!marcado("foto-b"), "no se marca otra vez"); assertTrue(marcado("foto-c")); assertEquals(1, elegido("Muy parecidas"))
            toca("fotos-borrar"); assertEquals(1, hay("fotos-confirmar")); sale(); assertEquals(0, hay("fotos-confirmar")); assertTrue(PhotoLibrary.deleted.isEmpty())
            PhotoLibrary.deleteError = "iOS no ha dejado borrarlas."; toca("fotos-borrar"); toca("fotos-confirmar"); assertEquals(1, hay("fotos-album")); sale(); toca("fotos-album"); assertEquals(listOf("c"), PhotoLibrary.album); assertTrue(!marcado("foto-b"), "lo desmarcado sigue desmarcado al quitar otras")
            chip("Duplicados exactos (1)"); sale(); assertEquals(1, elegido("Duplicados exactos (1)"))
        }
    }
}
