package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Days
import com.allthis.ios.data.addErrandLog
import com.allthis.ios.data.ErrandCalc
import com.allthis.ios.data.Format
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.LotEnd
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Orders
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordBoard
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.moveRec
import com.allthis.ios.data.setNodeLocked
import com.allthis.ios.data.setRecordView
import com.allthis.ios.data.undo
import com.allthis.ios.data.undoLast
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tablero de Gestiones y Pedidos (25-dic). VoiceOver solo se comprueba en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TableroTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    private val nodoG = NodeLock.nodeOfKind("errand")!!
    private val nodoP = NodeLock.nodeOfKind("order")!!
    private fun tab(nodo: String, tipo: String) = RecordSpecs.byNode.getValue(nodo).kinds.indexOfFirst { it.kind == tipo }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-tablero").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    @After fun luego() { LocalFiles.failWrites = false; NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true }

    private fun g(id: String, estado: String = "Pendiente", hecha: Boolean = false, nota: String = "") = Rec(id, "errand", "Gestión $id", status = estado, note = nota, done = hecha, doneAt = if (hecha) "2026-12-01" else null)
    private fun p(id: String, estado: String = "Pedido", extra: Map<String, String> = emptyMap()) = Rec(id, "order", "Pedido $id", place = "Tienda", status = estado, extra = extra)
    private fun store(vararg r: Rec) = Store().apply { update { it.copy(records = r.toList(), animationsOn = false, hapticsOn = false) } }
    private val varias get() = arrayOf(g("a"), g("b", ""), g("i"), g("c", "Presentada"), g("d", "Resuelta"), g("e", "Rara"), g("f", "Pendiente", hecha = true), g("h", "Cancelada", hecha = true))
    private fun Store.r(id: String) = data.value.records.first { it.id == id }
    private val aviso get() = UndoCenter.notice.value?.text
    private fun Store.deshace() = undo(assertNotNull(UndoCenter.last))
    private val hoy get() = Format.today().toString()

    // ───────────── Datos ─────────────

    @Test fun losGruposTienenTodoUnaVez() {
        val l = varias.toList(); val gs = RecordBoard.groups("errand", l)
        assertEquals(listOf("Pendiente" to listOf("a", "b", "i"), "Presentada" to listOf("c"), "Resuelta" to listOf("d", "f"), "Cancelada" to listOf("h"), RecordBoard.OTHER to listOf("e")), gs.map { x -> x.status to x.items.map { it.id } })
        assertEquals(l.map { it.id }.sorted(), gs.flatMap { x -> x.items.map { it.id } }.sorted()); assertEquals(listOf("Resuelta", "Cancelada"), gs.filter { it.closed }.map { it.status })
        assertEquals(listOf(Orders.ORDERED, Orders.RETURNED, Orders.CANCELLED), RecordBoard.groups("order", listOf(p("x", Orders.CANCELLED), p("y", ""), p("z", Orders.RETURNED))).map { it.status })
        assertEquals(listOf(Orders.RETURNED, Orders.CANCELLED), RecordBoard.groups("order", Orders.statuses.map { p(it, it) }).filter { it.closed }.map { it.status }); assertTrue(RecordBoard.groups("errand", emptyList()).isEmpty())
        // Multas, regalos y los demás tipos: sin tablero.
        assertEquals(setOf("errand", "order"), RecordSpecs.allKinds.map { it.kind }.filter { RecordBoard.supports(it) }.toSet())
    }

    /** Mover da el mismo registro que cambiar el estado en su ficha, con su historial, su espera y sus plazos. */
    @Test fun moverEsComoEditar() {
        val pedido = p("p", Orders.SHIPPED, mapOf(Orders.BOUGHT to "2026-12-01", Orders.RETURN_DAYS to "14", Orders.WARRANTY_MONTHS to "36"))
        for ((r, a) in listOf(g("a") to "Presentada", g("a", "Esperando respuesta") to "Resuelta", g("a", "Rara") to "Pendiente", pedido to Orders.DELIVERED, pedido to Orders.RETURNED, p("p", Orders.RETURNED).copy(done = true) to Orders.SHIPPED)) {
            val ficha = store(r); ficha.saveRec(r.copy(status = a)); val s = store(r); assertEquals(LotEnd.DONE, s.moveRec(r.id, a).end); assertEquals(ficha.r(r.id), s.r(r.id), "$a"); assertEquals(a, RecordBoard.of(s.r(r.id)))
            assertEquals(s.data.value.records, Store().data.value.records); assertTrue(s.deshace()); assertEquals(r, s.r(r.id)); assertEquals("Vuelve a estar como antes.", aviso); assertNull(UndoCenter.last); assertEquals(listOf(r), Store().data.value.records)
        }
        val s = store(pedido, g("a")); s.moveRec("p", Orders.DELIVERED); assertEquals("«Pedido p» pasa a «Recibido». Fecha de entrega: hoy.", aviso); assertEquals(Days.plus(hoy, 14), s.r("p").date)
        s.moveRec("a", "Presentada"); assertEquals("«Gestión a» pasa a «Presentada». La espera cuenta desde hoy.", aviso); assertEquals(hoy, s.r("a").extra[ErrandCalc.SENT]); s.moveRec("a", "En trámite"); assertEquals("«Gestión a» pasa a «En trámite».", aviso)
        assertEquals(listOf("Estado: Pendiente → Presentada", "Estado: Presentada → En trámite"), s.r("a").entries.map { it.note })
    }

    /** Resuelta con el interruptor: al reabrirla deja de estarlo; a otro estado cerrado, no se toca. */
    @Test fun reabrirUnaResuelta() {
        val s = store(*varias); s.moveRec("f", "Pendiente"); assertFalse(s.r("f").done); assertNull(s.r("f").doneAt); assertEquals("Pendiente", RecordBoard.of(s.r("f"))); s.deshace(); assertEquals(varias.first { it.id == "f" }, s.r("f"))
        s.moveRec("f", "Cancelada"); assertTrue(s.r("f").done); assertEquals("Cancelada", RecordBoard.of(s.r("f")))
    }

    @Test fun loQueNoCambiaNada() {
        val s = store(*varias, Rec("m", "fine", "Multa", status = "Pendiente")); val antes = s.data.value
        assertEquals(LotEnd.NOTHING, s.moveRec("a", "Pendiente").end); assertEquals(LotEnd.NOTHING, s.moveRec("f", "Resuelta").end); assertEquals(LotEnd.NOTHING, s.moveRec("a", "Inventado").end); assertEquals(LotEnd.NOTHING, s.moveRec("m", "Pagada").end); assertEquals("Ya no está.", s.moveRec("no", "Pendiente").text)
        assertEquals(antes, s.data.value); assertNull(UndoCenter.last)
        LocalFiles.failWrites = true; assertEquals(LotEnd.NOT_SAVED, s.moveRec("a", "Presentada").end); assertEquals(antes, s.data.value); assertNull(UndoCenter.last); LocalFiles.failWrites = false
        s.moveRec("a", "Presentada"); LocalFiles.failWrites = true; assertFalse(s.deshace()); assertEquals("Presentada", s.r("a").status); assertNotNull(UndoCenter.last); LocalFiles.failWrites = false; assertTrue(s.deshace()); assertEquals(antes, s.data.value)
    }

    @Test fun deshacerNoPisaLoDeDespues() {
        val s = store(*varias); s.moveRec("a", "Presentada"); val u = assertNotNull(UndoCenter.last); s.saveRec(s.r("a").copy(note = "Llamar")); assertNull(UndoCenter.last); assertNull(UndoCenter.notice.value); assertFalse(s.undo(u)); assertEquals("Llamar", s.r("a").note); assertEquals("Presentada", s.r("a").status); assertEquals("Ha cambiado después y se queda como está.", aviso)
        s.moveRec("c", "Pendiente"); s.toggleRecDone("c"); assertNull(UndoCenter.last)
        // Guardar otra no retira el «Deshacer» de esta.
        s.moveRec("c", "Presentada"); s.saveRec(s.r("d").copy(note = "x")); assertNotNull(UndoCenter.last)
    }

    @Test fun laVistaSoloCambiaLaVista() {
        val s = store(*varias); val antes = s.data.value; s.setRecordView("errand", RecordBoard.BOARD); assertEquals(antes.copy(recordViews = mapOf("errand" to "tablero")), s.data.value); assertEquals("tablero", RecordBoard.view(Store().data.value.recordViews, "errand")); assertEquals("lista", RecordBoard.view(s.data.value.recordViews, "order"))
        s.setRecordView("fine", RecordBoard.BOARD); s.setRecordView("errand", RecordBoard.LIST); assertEquals(antes, s.data.value); assertEquals("lista", RecordBoard.view(mapOf("errand" to "otra", "fine" to "tablero"), "errand")); assertEquals("lista", RecordBoard.view(mapOf("fine" to "tablero"), "fine")); assertTrue(AppData().recordViews.isEmpty())
    }

    @Test fun protegidaNoSeDeshaceAlAgitar() {
        val s = store(*varias); s.moveRec("a", "Presentada"); assertFalse(s.undoLast(setOf(nodoG))); assertEquals("Presentada", s.r("a").status); assertTrue(s.undoLast(setOf(nodoP))); assertEquals("Pendiente", s.r("a").status)
    }

    // ───────────── Pantalla ─────────────

    private fun en(s: Store, w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, inicio: Screen = Screen.Records(nodoG, tab(nodoG, "errand")), prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.lista(tag: String) { onNodeWithTag("lista-registros").performScrollToNode(hasTestTag(tag)); waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.va(tag: String) { lista(tag); toca(tag) }
    private fun SkikoComposeUiTest.elige(estado: String) { onNodeWithTag("mover-$estado").performScrollTo().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pon(texto: String) { onAllNodesWithText(texto).onLast().performClick(); waitForIdle() }

    @Test fun moverYDeshacerDesdeLaPantalla() {
        val s = store(*varias); en(s, alto = 1600) {
            assertEquals(0, hay("estado-Pendiente")); pon("Tablero"); assertEquals("tablero", s.data.value.recordViews["errand"]); assertEquals(1, hay("cambiar-estado-a")); assertEquals(0, hay("cambiar-estado-d")); assertEquals(1, hay("estado-${RecordBoard.OTHER}"))
            va("cambiar-estado-a"); onNodeWithTag("mover-Pendiente").assertIsSelected(); assertEquals(Role.RadioButton, onNodeWithTag("mover-Resuelta").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Role)); elige("Presentada"); assertEquals("Presentada", s.r("a").status); assertEquals(0, hay("mover-Presentada"))
            assertEquals(1, hay("barra-deshacer")); toca("deshacer"); assertEquals(varias[0], s.r("a"))
            // El que ya tiene, o «Cancelar»: nada.
            va("cambiar-estado-a"); elige("Pendiente"); assertEquals(0, hay("mover-Presentada")); va("cambiar-estado-a"); pon("Cancelar"); assertEquals(0, hay("mover-Presentada")); assertEquals(varias[0], s.r("a"))
            // Si se borra con el cuadro abierto, se cierra.
            va("cambiar-estado-a"); s.deleteRec("a"); waitForIdle(); assertEquals(0, hay("mover-Presentada"))
            pon("Lista"); assertEquals(0, hay("estado-Pendiente")); assertTrue(s.data.value.recordViews.isEmpty())
        }
    }

    @Test fun plegarYVolverDeLaFicha() {
        val s = store(*varias); s.setRecordView("errand", RecordBoard.BOARD); en(s, alto = 1600) {
            fun dice(t: String) = onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
            assertEquals("Plegado", dice("estado-Resuelta")); assertEquals("Desplegado", dice("estado-Pendiente")); assertNotNull(onNodeWithTag("estado-Resuelta").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Heading))
            va("estado-Resuelta"); assertEquals(1, hay("cambiar-estado-d")); va("estado-Pendiente"); assertEquals(0, hay("cambiar-estado-a"))
            onAllNodesWithText("Gestión d").onLast().performClick(); waitForIdle(); assertEquals(0, hay("lista-registros")); onNodeWithContentDescription("Volver").performClick(); waitForIdle(); assertEquals("Desplegado", dice("estado-Resuelta")); assertEquals("Plegado", dice("estado-Pendiente"))
            assertEquals(listOf("Pendiente, 3 elementos"), onNodeWithTag("estado-Pendiente").fetchSemanticsNode().config[SemanticsProperties.ContentDescription]); assertEquals(listOf("Presentada, 1 elemento"), onNodeWithTag("estado-Presentada").fetchSemanticsNode().config[SemanticsProperties.ContentDescription])
            // Buscando, todo abierto y sin plegar.
            onAllNodesWithText("Buscar").onLast().performTextInput("Gestión a"); waitForIdle(); assertEquals(1, hay("cambiar-estado-a")); assertEquals(0, hay("estado-Resuelta")); assertNull(dice("estado-Pendiente"))
        }
    }

    /** Plegar es en el sitio: ni la lista vuelve arriba ni entra otra pantalla. */
    @Test fun plegarNoMueveLaLista() {
        val s = store(*((1..12).map { g("n$it") } + (1..3).map { g("r$it", "Resuelta") }).toTypedArray()); s.setRecordView("errand", RecordBoard.BOARD); s.update { it.copy(animationsOn = true) }; en(s, alto = 700) {
            fun y() = onNodeWithTag("estado-Resuelta").fetchSemanticsNode().positionInRoot.y
            lista("estado-Resuelta"); val antes = y(); assertTrue(antes > 0); toca("estado-Resuelta"); assertEquals(antes, y()); lista("cambiar-estado-r1"); assertEquals(1, hay("cambiar-estado-r1")); assertEquals(1, hay("lista-registros"))
        }
    }

    @Test fun apuntarEnElHistorialRetiraLaBarra() {
        val s = store(*varias); s.moveRec("a", "Presentada"); s.addErrandLog("b", hoy, "Otra"); assertNotNull(UndoCenter.last); s.addErrandLog("a", hoy, "He llamado"); assertNull(UndoCenter.last); assertNull(UndoCenter.notice.value)
    }

    @Test fun soloDondeToca() {
        en(store(p("x")), inicio = Screen.Records(nodoP, tab(nodoP, "order"))) { assertEquals(1, hay("vista-registros")) }
        en(store()) { assertEquals(0, hay("vista-registros")) }
        val multa = NodeLock.nodeOfKind("fine")!!; en(store(Rec("m", "fine", "Multa", status = "Pendiente")).apply { update { it.copy(recordViews = mapOf("fine" to "tablero")) } }, inicio = Screen.Records(multa, tab(multa, "fine"))) { assertEquals(0, hay("vista-registros") + hay("estado-Pendiente")) }
        // La barra sale en su sección y no en otra.
        val s = store(*varias); en(s, inicio = Screen.Records(nodoP, 0)) { s.moveRec("a", "Presentada"); waitForIdle(); assertEquals(0, hay("barra-deshacer")) }; en(s) { s.moveRec("a", "Resuelta"); waitForIdle(); assertEquals(1, hay("barra-deshacer")) }
    }

    /** En el grupo «Pendiente» la tarjeta no repite «Pendiente»; lo que avisa de otra cosa sí sale. */
    @Test fun noRepiteElEstado() {
        val s = store(g("a", nota = "Llamar al banco"), g("b").copy(date = "2020-01-01")); en(s) { assertTrue(onAllNodesWithText("Pendiente · Llamar al banco").fetchSemanticsNodes().isNotEmpty()); pon("Tablero"); assertEquals(1, onAllNodesWithText("Pendiente", useUnmergedTree = true).fetchSemanticsNodes().size); assertEquals(1, onAllNodesWithText("Llamar al banco", useUnmergedTree = true).fetchSemanticsNodes().size); assertEquals(1, onAllNodesWithText("Plazo hace", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size) }
    }

    @Test fun laBarraNoTapaYCabenConLetraGrande() {
        val s = store(*(1..8).map { g("n$it") }.toTypedArray()); s.setRecordView("errand", RecordBoard.BOARD); en(s, 320, 568, 2f) {
            s.moveRec("n1", "Presentada"); waitForIdle(); repeat(8) { onNodeWithTag("lista-registros").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 20_000f) }; waitForIdle() }
            val abajo = onAllNodesWithTag("cambiar-estado-n1").fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.maxOf { it.positionInRoot.y + it.size.height }; val barra = onNodeWithTag("barra-deshacer").fetchSemanticsNode().positionInRoot.y; assertTrue(abajo <= barra, "$abajo $barra")
            UndoCenter.dismiss(); waitForIdle(); toca("cambiar-estado-n1"); for (e in ErrandCalc.statuses) { onNodeWithTag("mover-$e").performScrollTo(); assertTrue(onNodeWithTag("mover-$e").fetchSemanticsNode().size.height >= 48, e) }
        }
    }

    @Test fun cabeYSeCaptura() {
        org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "tablero_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun ejemplo() = store(g("a", nota = "Llevar dos fotos").copy(title = "Renovar el pasaporte", date = Days.plus(hoy, 3)), g("b", "Presentada").copy(title = "Beca de comedor", place = "EXP-204"), g("c", "Esperando respuesta").copy(title = "Reclamación a la compañía de la luz por la factura de noviembre", extra = mapOf(ErrandCalc.PRIORITY to "Alta")), g("d", "Resuelta").copy(title = "Empadronamiento"), g("e", "Cancelada").copy(title = "Alta de gas")).apply { setRecordView("errand", RecordBoard.BOARD) }
        fun pedidos() = store(p("x", Orders.SHIPPED).copy(title = "Lámpara", amountCents = 3990), p("y", Orders.DELIVERED, mapOf(Orders.DELIVERED_ON to hoy)).copy(title = "Zapatillas", date = Days.plus(hoy, 14)), p("z", Orders.RETURNED).copy(title = "Funda")).apply { setRecordView("order", RecordBoard.BOARD) }
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (letra in listOf(1f, 1.5f, 2f)) { val n = "${w}_${(letra * 100).toInt()}"; UndoCenter.reset()
            en(ejemplo(), w, alto, letra, 2f) { foto("0gestiones_$n"); lista("cambiar-estado-a"); foto("1tarjeta_$n"); toca("cambiar-estado-a"); foto("2estado_$n"); elige("Presentada"); foto("3deshacer_$n") }
            en(pedidos(), w, alto, letra, 2f, Screen.Records(nodoP, tab(nodoP, "order"))) { foto("4pedidos_$n") } }
        for (tema in IosThemes.all) { UndoCenter.reset(); en(ejemplo().apply { update { it.copy(themeKey = tema.key) } }, px = 2f) { foto("tema_${tema.key}"); lista("cambiar-estado-a"); toca("cambiar-estado-a"); foto("tema_${tema.key}_estado") } }
    }
}
