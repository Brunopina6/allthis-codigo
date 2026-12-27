package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.RecordBoard
import com.allthis.ios.data.RecordSpecs
import com.allthis.ios.data.RecordTable
import com.allthis.ios.data.Store
import com.allthis.ios.data.TableOrder
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.setRecordView
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tabla de solo lectura sobre los registros de siempre (27-dic). VoiceOver solo se comprueba en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TablaTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-tabla").toFile().path); UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    @After fun luego() { NodeLock.lockAll(); UndoCenter.reset() }

    private val hoy = kotlinx.datetime.LocalDate(2026, 12, 27)
    private fun spec(k: String) = RecordSpecs.allKinds.first { it.kind == k }
    private val nodo = NodeLock.nodeOfKind("subscription")!!
    private val lista = listOf(
        Rec("a", "subscription", "Música", amountCents = 1_099, date = "2027-01-20"), Rec("b", "subscription", "agua", amountCents = 250, date = "2027-01-05"), Rec("c", "subscription", "Árbol", date = "2026-12-30"),
        Rec("d", "subscription", "Zeta con un nombre muy largo de verdad", amountCents = 10_000), Rec("e", "subscription", "Nube", amountCents = 299, date = "2027-02-01"))
    private fun con(l: List<Rec> = lista, tema: String = "sage") = Store().apply { update { it.copy(records = l, animationsOn = false, hapticsOn = false, themeKey = tema) } }
    private fun ids(col: String, abajo: Boolean = false, l: List<Rec> = lista, k: String = "subscription") = RecordTable.sorted(l, RecordTable.columns(spec(k), l, hoy), TableOrder(col, abajo)).joinToString("") { it.id }

    // ───────────── Datos ─────────────

    @Test fun soloColumnasConAlgo() {
        val c = RecordTable.columns(spec("subscription"), lista, hoy); assertEquals(RecordTable.NAME, c.first().id); assertTrue(c.any { it.id == "importe" } && c.any { it.id == "fecha" }); assertTrue(c.none { it.id == "etiquetas" || it.id == "persona" }); assertEquals(c.size, c.map { it.id }.distinct().size)
        assertEquals(Format.money(1_099), c.first { it.id == "importe" }.cell(lista[0])); assertEquals("", c.first { it.id == "importe" }.cell(lista[2])); assertEquals(Format.date("2027-01-20"), c.first { it.id == "fecha" }.cell(lista[0]))
        assertEquals(listOf(RecordTable.NAME), RecordTable.columns(spec("subscription"), listOf(Rec("x", "subscription", "Sola")), hoy).map { it.id })
        // Ningún tipo se rompe, ni vacío ni con datos raros traídos de fuera.
        for (s in RecordSpecs.allKinds) { val r = Rec("r", s.kind, "", date = "mal", endDate = "peor", number = 1.5, extra = s.fields.filter { it.key.isNotEmpty() }.associate { it.key to "raro" }); val cs = RecordTable.columns(s, listOf(r), hoy); assertTrue(cs.all { it.label.isNotBlank() }, s.kind); cs.forEach { x -> RecordTable.sorted(listOf(r, r.copy(id = "q")), cs, TableOrder(x.id)) }; assertTrue(RecordTable.spoken(r, cs).isNotBlank()) }
    }

    /** El dinero por su valor y no por sus letras, las tildes en su sitio y lo vacío al final en los dos sentidos. */
    @Test fun ordena() {
        assertEquals("beadc", ids("importe")); assertEquals("daebc", ids("importe", true)); assertEquals("cbaed", ids("fecha")); assertEquals("eabcd", ids("fecha", true)); assertEquals("bcaed", ids(RecordTable.NAME)); assertEquals("abcde", ids("no-existe"))
        assertEquals(lista, RecordTable.sorted(lista, RecordTable.columns(spec("subscription"), lista, hoy), null))
        // Otra columna de texto con tildes y mayúsculas, y una fecha mal escrita, que cuenta como vacía.
        val l = listOf(Rec("a", "order", "A", place = "Zara", date = "2027-01-02"), Rec("b", "order", "B", place = "Óptica", date = "0 mal"), Rec("c", "order", "C", place = "librería", date = "2027-01-01")); assertEquals("cba", ids("lugar", l = l, k = "order")); assertEquals("cab", ids("fecha", l = l, k = "order"))
        assertEquals(TableOrder("x"), RecordTable.next(null, "x")); assertEquals(TableOrder("x", true), RecordTable.next(TableOrder("x"), "x")); assertNull(RecordTable.next(TableOrder("x", true), "x")); assertEquals(TableOrder("y"), RecordTable.next(TableOrder("x", true), "y"))
    }

    /** El estado es el mismo que dice el tablero. */
    @Test fun estadoComoEnElTablero() {
        val l = listOf(Rec("a", "errand", "A", status = "Pendiente", done = true), Rec("b", "errand", "B", status = "Rara"), Rec("c", "errand", "C")); val e = RecordTable.columns(spec("errand"), l, hoy).first { it.id == "estado" }
        assertEquals(listOf("Resuelta", "Rara", "Pendiente"), l.map(e.cell))
    }

    private fun celda(id: String, r: Rec) = RecordTable.columns(spec(r.kind), listOf(r), hoy).firstOrNull { it.id == id }?.cell(r)

    /** Lo que la tarjeta calcula sale igual en la tabla. */
    @Test fun diceLoMismoQueLaTarjeta() {
        val s = Rec("s", "subscription", "Música", status = "Mes", date = "2026-01-05", amountCents = 999); assertEquals(Format.date("2027-01-05"), celda("fecha", s)); assertNull(celda("fecha", s.copy(done = true))); assertEquals(spec("subscription").badge(s, hoy)!!.text, celda("ahora", s))
        val viejas = listOf(s.copy(id = "a", date = "2026-01-05"), s.copy(id = "b", date = "2026-12-28")); assertEquals("ba", ids("fecha", l = viejas))
        assertEquals("40", celda("numero", Rec("d", "drive", "Ruta", extra = mapOf(com.allthis.ios.data.DriveKm.KEY_ODO_START to "1000", com.allthis.ios.data.DriveKm.KEY_ODO_END to "1040"))))
        val i = Rec("i", "inventory", "Nevera", endDate = "2020-01-01", extra = mapOf(com.allthis.ios.data.InventoryMore.BOUGHT to "2026-01-10", com.allthis.ios.data.InventoryMore.WARRANTY_MONTHS to "36")); assertEquals(Format.date("2029-01-10"), celda("fin", i)); assertEquals(Format.date("2020-01-01"), celda("fin", i.copy(extra = emptyMap())))
        assertEquals("500 g", celda("numero", Rec("p", "pantry", "Arroz", number = 500.0, unit = "g"))); assertEquals("5 libros", celda("numero", Rec("g", "goal", "Leer", number = 5.0, unit = "libros")))
        val deuda = Rec("x", "debt", "Cena", person = "Ana", amountCents = 5_000, entries = listOf(com.allthis.ios.data.RecEntry("2026-12-01", 2_000))); assertEquals(Format.money(3_000), celda("queda", deuda)); assertNull(celda("queda", deuda.copy(entries = emptyList())))
        assertNull(RecordTable.columns(spec("errand"), listOf(Rec("e", "errand", "E", done = true)), hoy).firstOrNull { it.id == "hecho" }, "el estado ya lo dice")
        assertEquals("Racha: 1 día", celda("ahora", Rec("h", "habit", "Andar", history = listOf(hoy.toString()))))
    }

    @Test fun ordenaPorUrgenciaYPorCantidad() {
        val l = listOf(Rec("a", "pantry", "Arroz", number = 2.0, unit = "kg", endDate = "2027-06-01"), Rec("b", "pantry", "Harina", number = 500.0, unit = "g", endDate = "2026-12-29"), Rec("c", "pantry", "Leche", number = 1.0, unit = "L", endDate = "2026-12-25"))
        assertEquals("cba", ids("ahora", l = l, k = "pantry")); assertEquals("bca", ids("numero", l = l, k = "pantry"))
    }

    /** Los turnos se apuntan por días: el día va delante, no bajo «Nota corta». */
    @Test fun porDias() {
        val l = listOf(Rec("a", "shift", "", date = "2027-01-10"), Rec("b", "shift", "Refuerzo", date = "2026-12-27"), Rec("c", "shift", "", date = "2027-01-03")); val c = RecordTable.columns(spec("shift"), l, hoy)
        assertEquals("Día", c.first().label); assertEquals(1, c.count { it.label == "Día" }); assertEquals("bca", ids(RecordTable.NAME, l = l, k = "shift")); assertEquals(listOf("", "Refuerzo", ""), l.map(c.first { it.label == "Nota corta" }.cell)); assertTrue(RecordTable.spoken(l[1], c).startsWith(Format.date("2026-12-27")))
    }

    @Test fun horasNumerosEIconos() {
        val h = com.allthis.ios.data.Appointments.TIME; val l = listOf(Rec("a", "appointment", "Piso 10", extra = mapOf(h to "10:00")), Rec("b", "appointment", "Piso 2", extra = mapOf(h to "9:30")), Rec("c", "appointment", "🎁", extra = mapOf(h to "09:45")))
        assertEquals("bca", ids("x-$h", l = l, k = "appointment")); assertEquals("ba", ids(RecordTable.NAME, l = l.take(2), k = "appointment")); assertTrue(ids(RecordTable.NAME, true, l, "appointment") != ids(RecordTable.NAME, false, l, "appointment").let { it.take(2).reversed() + it.last() }, "un icono también es un nombre")
        val k = com.allthis.ios.data.DriveKm.KEY_ODO_END; assertEquals("ab", ids("x-$k", true, l = listOf(Rec("a", "drive", "A", extra = mapOf(k to "12345,6")), Rec("b", "drive", "B", extra = mapOf(k to "900"))), k = "drive"))
        assertTrue(RecordSpecs.allKinds.all { sp -> RecordTable.columns(sp, listOf(Rec("r", sp.kind, "A", date = "2026-12-01", extra = sp.fields.filter { it.key.isNotEmpty() }.associate { it.key to "1" })), hoy).none { "p. ej" in it.label || "mm)" in it.label.lowercase() || "si no" in it.label || "opcional" in it.label } })
    }

    @Test fun cuandoSeOfreceYQueSeGuarda() {
        assertTrue(!RecordTable.offered("subscription", 4, false) && RecordTable.offered("subscription", 5, false) && RecordTable.offered("subscription", 1, true) && !RecordTable.offered("subscription", 0, true) && RecordTable.offered("errand", 1, false) && !RecordTable.offered("cycleday", 50, true))
        val s = con(); val antes = s.data.value; s.setRecordView("subscription", RecordTable.TABLE); assertEquals(antes.copy(recordViews = mapOf("subscription" to "tabla")), s.data.value); assertEquals("tabla", RecordBoard.view(Store().data.value.recordViews, "subscription"))
        s.setRecordView("subscription", RecordBoard.LIST); assertEquals(antes, s.data.value); s.setRecordView("cycleday", RecordTable.TABLE); assertEquals(antes, s.data.value); assertEquals("lista", RecordBoard.view(mapOf("cycleday" to "tabla"), "cycleday"))
    }

    // ───────────── Pantalla ─────────────

    private fun en(s: Store, w: Float = 390f, letra: Float = 1f, tipo: String = "subscription", alto: Float = 1600f, prueba: SkikoComposeUiTest.() -> Unit) = enUnHilo {
        val n = NodeLock.nodeOfKind(tipo)!!; runSkikoComposeUiTest(Size(w, alto), Density(1f, letra)) { setContent { AllThisIosApp(s, Screen.Records(n, RecordSpecs.byNode.getValue(n).kinds.indexOfFirst { it.kind == tipo })) }; waitForIdle(); prueba() }
    }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.chip(t: String) { onNode(hasText(t) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); waitForIdle() }
    private fun SkikoComposeUiTest.filas() = lista.map { it.id }.filter { hay("tabla-fila-$it") == 1 }.sortedBy { onNodeWithTag("tabla-fila-$it").fetchSemanticsNode().boundsInRoot.top }.joinToString("")
    private fun SkikoComposeUiTest.dicho(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].joinToString()

    @Test fun verOrdenarYAbrir() {
        val s = con(); val antes = s.data.value.records
        en(s) {
            assertEquals(0, hay("tabla-titulos")); chip("Tabla"); assertEquals("tabla", s.data.value.recordViews["subscription"]); assertEquals(5, filas().length)
            toca("tabla-orden-importe"); assertEquals("beadc", filas()); assertEquals("De menor a mayor", onNodeWithTag("tabla-orden-importe").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)); toca("tabla-orden-importe"); assertEquals("daebc", filas())
            assertTrue(dicho("tabla-fila-a").startsWith("Música. ") && Format.money(1_099) in dicho("tabla-fila-a"), dicho("tabla-fila-a")); assertTrue(onNodeWithTag("tabla-fila-a").fetchSemanticsNode().boundsInRoot.height >= 48f)
            // Abrir la ficha y volver: misma tabla, mismo orden, y nada ha cambiado.
            toca("tabla-fila-b"); assertEquals(0, hay("tabla-titulos")); onNodeWithContentDescription("Volver").performClick(); waitForIdle(); assertEquals("daebc", filas()); assertEquals(antes, s.data.value.records)
            onNode(hasSetTextAction()).performTextReplacement("nub"); waitForIdle(); assertEquals("e", filas()); onNode(hasSetTextAction()).performTextReplacement("nada de nada"); waitForIdle(); assertEquals(0, hay("tabla-titulos"))
            onNode(hasSetTextAction()).performTextReplacement(""); waitForIdle(); chip("Lista"); assertEquals(0, hay("tabla-titulos")); assertTrue(s.data.value.recordViews.isEmpty())
        }
    }

    /** Todas las filas y los títulos se deslizan a la vez, y el nombre no se mueve. */
    @Test fun seDeslizanJuntas() {
        val s = con(lista.map { it.copy(kind = "order", place = "Tienda", status = "Pedido", extra = mapOf(com.allthis.ios.data.Orders.BOUGHT to "2026-12-01")) }).apply { setRecordView("order", RecordTable.TABLE) }
        en(s, 320f, tipo = "order") {
            fun x(col: String) = onNodeWithTag("tabla-orden-$col").fetchSemanticsNode().positionInRoot.x
            val nombre = x(RecordTable.NAME); val estado = x("estado"); val barras = onAllNodes(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNodes().filter { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }.map { it.config[SemanticsProperties.HorizontalScrollAxisRange] }
            assertTrue(barras.size >= 6, "${barras.size}"); onNodeWithTag("tabla-fila-a").fetchSemanticsNode(); onAllNodes(androidx.compose.ui.test.hasScrollAction()).fetchSemanticsNodes().last { it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null }.config[SemanticsActions.ScrollBy].action!!(80f, 0f); waitForIdle(); mainClock.advanceTimeBy(1_000); waitForIdle()
            assertEquals(nombre, x(RecordTable.NAME)); assertTrue(x("estado") < estado - 40f, "${x("estado")} $estado")
        }
    }

    @Test fun conLaSeccionProtegidaNoSale() {
        val s = con().apply { setRecordView("subscription", RecordTable.TABLE); update { it.copy(lockedNodes = listOf(nodo)) } }; Biometrics.succeed = false
        en(s) { assertEquals(0, hay("tabla-titulos")); assertEquals("", filas()) }
    }

    @Test fun capturas() {
        if (System.getenv("SIN_CAPTURAS") != null) return
        fun foto(n: String, tema: String, w: Float, letra: Float, tipo: String = "order") {
            val l = if (tipo == "order") listOf(Rec("a", "order", "Zapatillas de ejemplo", place = "Tienda Ficticia", status = "Enviado", amountCents = 5_995, date = "2027-01-20"), Rec("b", "order", "Libro", place = "Librería", status = "Pedido", amountCents = 1_250), Rec("c", "order", "Lámpara", status = "Devuelto", amountCents = 23_000, date = "2026-12-30", done = true)) else lista
            en(con(l, tema).apply { setRecordView(tipo, RecordTable.TABLE) }, w, letra, tipo, 800f) { if (hay("tabla-titulos") == 0) { onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[0].performScrollToNode(androidx.compose.ui.test.hasTestTag("tabla-titulos")); waitForIdle() }; toca("tabla-orden-importe"); File(out, "tabla_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        }
        for (w in listOf(320f, 430f)) for (l in listOf(1f, 1.5f, 2f)) foto("${w.toInt()}_${(l * 100).toInt()}", "sage", w, l)
        for (t in IosThemes.all) foto("tema_${t.key}", t.key, 390f, 1f, "subscription")
    }
}
