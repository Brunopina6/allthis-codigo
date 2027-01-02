package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Device
import com.allthis.ios.data.Format
import com.allthis.ios.data.Job
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.PhotoActionKind
import com.allthis.ios.data.PhotoActions
import com.allthis.ios.data.PhotoMore
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.WorkShift
import com.allthis.ios.data.applyPhotoActions
import com.allthis.ios.data.undoPhotoBatch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** «Foto a realidad», segunda parte: factura del taller al coche, tique a la despensa, recetas, y compartir los días libres. Datos ficticios. */
class FotoMasTest {
    @get:Rule val rule = createComposeRule()
    private val now = LocalDateTime(2026, 12, 18, 9, 0)
    private val factura = "TALLER EJEMPLO S.L.\n15/12/2026\nMatrícula 1234 BCD\nCambio de aceite 45,00\nMano de obra 30,00\n120.350 km\nTOTAL 75,00"
    private val tique = "SUPER EJEMPLO\n17/12/2026\nLECHE 1,20\nPAN 0,90\nTOTAL 2,10"
    private val receta = "Tortilla de prueba\n4 personas · 35 min\nIngredientes:\n- 6 huevos\n- 500 g de patatas\nPreparación:\nPelar las patatas.\nCuajar los huevos."
    private fun coche(id: String, placa: String, km: Double? = 100_000.0) = Rec(id, "vehicle", "Coche $id", place = placa, number = km)
    private fun tienda(vararg r: Rec) = Store().also { s -> s.update { it.copy(records = r.toList()) } }

    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-foto2").toFile().path); Device.deleted.clear() }
    @After fun despues() { Device.photo = null; Ocr.answer = null; BackupFiles.sharedText = null }

    // ---------- Taller ----------

    @Test fun laFacturaVaAlCocheDeLaMatriculaYSeDeshaceEntera() {
        val s = tienda(coche("a", "9999-ZZZ"), coche("b", "1234 bcd"))
        val antes = s.data.value.records
        val r = PhotoActions.read(factura, now, s.data.value)
        assertEquals("b", r.actions.single().vehicleId); assertEquals(120_350.0, r.actions.single().km)
        val p = s.applyPhotoActions(r.actions)
        val b = s.data.value.records.single { it.id == "b" }
        assertEquals(120_350.0, b.number); assertEquals(7_500L, b.entries.single().cents); assertEquals("2026-12-15", b.entries.single().date); assertTrue("Reparación" in b.entries.single().note)
        assertEquals(1, s.data.value.movements.size, "un solo gasto en Finanzas")
        // Reintentar no repite, y deshacer deja el coche y sus kilómetros como estaban.
        assertEquals(0, s.applyPhotoActions(r.actions, p.done).batch.created.size); assertEquals(1, s.data.value.records.single { it.id == "b" }.entries.size)
        assertEquals(1 to 0, s.undoPhotoBatch(p.batch)); assertEquals(antes, s.data.value.records); assertTrue(s.data.value.movements.isEmpty())
    }

    @Test fun deshacerNoPisaLosKilometrosPuestosDespues() {
        val s = tienda(coche("b", "1234BCD")); val p = s.applyPhotoActions(PhotoActions.read(factura, now, s.data.value).actions)
        s.update { d -> d.copy(records = d.records.map { it.copy(number = 121_000.0) }) }
        s.undoPhotoBatch(p.batch)
        assertEquals(121_000.0, s.data.value.records.single().number); assertTrue(s.data.value.records.single().entries.isEmpty())
    }

    @Test fun conDudaNoSeEligeCoche() {
        // Otra matrícula: no se adjudica al único coche que hay, y se dice.
        val otra = PhotoActions.read(factura, now, tienda(coche("a", "9999ZZZ")).data.value)
        assertNull(otra.actions.single().vehicleId); assertTrue("1234BCD" in otra.note, otra.note)
        // Sin matrícula en el papel: con un coche se propone; con dos, se pregunta.
        val sin = factura.replace("Matrícula 1234 BCD\n", "")
        assertEquals("a", PhotoActions.read(sin, now, tienda(coche("a", "9999ZZZ")).data.value).actions.single().vehicleId)
        assertNull(PhotoActions.read(sin, now, tienda(coche("a", "9999ZZZ"), coche("b", "1234BCD")).data.value).actions.single().vehicleId)
        // Un tique del súper nunca va al coche.
        assertNull(PhotoActions.read(tique, now, tienda(coche("a", "")).data.value).actions.single().let { it.vehicleId ?: it.km })
    }

    /** Revisión de Codex: el único coche, sin matrícula guardada, se quedaba con la factura de cualquier otro. */
    @Test fun conMatriculaEnElPapelNuncaSeSuponeElUnicoCoche() {
        fun leer(linea: String, placa: String) = PhotoActions.read(factura.replace("Matrícula 1234 BCD", linea), now, tienda(coche("a", placa)).data.value)
        // Actual, antigua, extranjera, y una que no se lee: con el coche sin matrícula o con otra, elige la persona.
        for (linea in listOf("Matrícula 1234 BCD", "1234-BCD", "M-1234-AB", "VI 1234 K", "M-123456", "Matrícula: AB-123-CD", "Placa WXY 98", "MATRICULA: ????", "Kennzeichen B MW 1234")) for (placa in listOf("", "9999ZZZ")) {
            val r = leer(linea, placa)
            assertNull(r.actions.single().vehicleId, "«$linea» con «$placa»"); assertTrue("elige el vehículo" in r.note, "$linea: ${r.note}")
        }
        // Si coincide, sí, también antigua o extranjera y escrita de otra manera.
        for ((linea, placa) in listOf("1234-BCD" to "1234bcd", "Matrícula M 1234 AB" to "M-1234-AB", "Matrícula: AB-123-CD" to "ab 123 cd", "Kennzeichen B MW 1234" to "B-MW1234"))
            assertEquals("a", leer(linea, placa).actions.single().vehicleId, "$linea y $placa")
        // Un trozo de otro número no es la matrícula.
        assertNull(leer("Matrícula 1234 BCDF", "234BCD").actions.single().vehicleId)
        // Dos coches con la misma: tampoco se elige solo.
        assertNull(PhotoActions.read(factura, now, tienda(coche("a", "1234BCD"), coche("b", "1234 BCD")).data.value).actions.single().vehicleId)
        // Guardar sin elegir: solo el gasto, el coche no se toca.
        val s = tienda(coche("a", "")); s.applyPhotoActions(PhotoActions.read(factura, now, s.data.value).actions)
        assertEquals(1, s.data.value.movements.size); assertEquals(coche("a", ""), s.data.value.records.single())
    }

    @Test fun siElCocheYaNoExisteNoSeApuntaAMedias() {
        val s = tienda(coche("b", "1234BCD")); val a = PhotoActions.read(factura, now, s.data.value).actions
        s.update { it.copy(records = emptyList()) }
        val p = s.applyPhotoActions(a)
        assertTrue("ya no existe" in p.failed.values.single()); assertTrue(s.data.value.movements.isEmpty())
    }

    // ---------- Despensa ----------

    @Test fun losProductosSalenSinMarcarYSoloEntranLosElegidos() {
        val s = tienda(Rec("p", "pantry", "Pan"))
        val gasto = PhotoActions.read(tique, now, s.data.value).actions.single()
        val l = PhotoMore.pantry(gasto, s.data.value)
        assertEquals(2, l.size); assertTrue(l.none { it.checked } && l.all { it.date == null }, "ni se marca ni se inventa la caducidad")
        assertTrue("despensa" in l.single { it.title.equals("pan", true) }.duplicate!!)
        val leche = l.single { it.title.equals("leche", true) }.copy(checked = true, detail = "Nevera", date = "2026-12-27")
        val p = s.applyPhotoActions(listOf(leche) + l.filter { it.id != leche.id })
        val r = s.data.value.records.single { it.id != "p" }
        assertEquals(listOf<Any?>("pantry", "Nevera", "2026-12-27", 1.0), listOf(r.kind, r.status, r.endDate, r.number))
        assertEquals(1 to 0, s.undoPhotoBatch(p.batch)); assertEquals(listOf("p"), s.data.value.records.map { it.id })
    }

    // ---------- Recetas ----------

    @Test fun laRecetaSeparaIngredientesYPasos() {
        val s = Store(); val a = PhotoActions.read(receta, now, s.data.value).also { assertEquals("Receta", it.looksLike) }.actions
        val p = s.applyPhotoActions(a); val r = s.data.value.records.single()
        assertEquals("Tortilla de prueba", r.title); assertEquals("6 huevos\n500 g de patatas", r.place); assertEquals("Pelar las patatas.\nCuajar los huevos.", r.note)
        assertEquals(4.0, r.number); assertEquals(35.0, r.target)
        assertNotNull(PhotoActions.read(receta, now, s.data.value).actions.single().duplicate)
        s.undoPhotoBatch(p.batch); assertTrue(s.data.value.records.isEmpty())
        // La etiqueta de un producto no es una receta.
        assertTrue(PhotoActions.read("Galletas\nIngredientes: harina, azúcar\nConservar en lugar seco", now, s.data.value).actions.none { it.kind == PhotoActionKind.RECIPE })
    }

    // ---------- En pantalla ----------

    private fun abrir(s: Store, screen: Screen, ancho: Int = 320, letra: Float = 1.5f) = rule.setContent {
        CompositionLocalProvider(LocalDensity provides Density(1f, letra)) { Box(Modifier.testTag("raiz").requiredSize(ancho.dp, 700.dp)) { AllThisIosApp(s, screen) } }
    }
    private fun ir(tag: String) = rule.onNodeWithTag("foto-lista").performScrollToNode(hasTestTag(tag)).let { rule.onNodeWithTag(tag) }
    private fun foto(n: String) {
        val dir = System.getProperty("allthis.capturas.dir") ?: return
        File(dir).mkdirs(); File(dir, "fotomas-$n.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(rule.onNodeWithTag("raiz").captureToImage().asSkiaBitmap()).encodeToData()!!.bytes)
    }
    /**
     * Se pulsa en el hilo que pinta, como en el iPhone. [performClick] lo hace aquí en otro: si la lista se pinta entre «Leyendo…» y el resultado, Compose 1.9.3 pierde el
     * segundo aviso y se queda con lo viejo (visto también en una lista mínima, sin nada de AllThis).
     */
    private fun leer(texto: String) { Device.photo = "tmp/f.jpg"; Ocr.answer = { texto }; val pulsar = ir("foto-galeria").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!; rule.runOnUiThread { pulsar() }; rule.waitForIdle() }

    @Test fun elImporteSeEscribeConComaSinBorrarse() {
        val s = Store(); abrir(s, Screen.PhotoActions()); leer(tique)
        ir("foto-importe-a0").performTextClearance()
        for (c in "12,50") { rule.onNodeWithTag("foto-importe-a0").performTextInput(c.toString()); rule.waitForIdle() }
        rule.onNodeWithTag("foto-importe-a0").assertTextContains("12,50")
        ir("foto-organizar").performClick(); rule.waitForIdle()
        assertEquals(1_250L, s.data.value.movements.single().cents)
    }

    @Test fun laHojaQueNoSeLeeSeDice() {
        val s = Store(); abrir(s, Screen.PhotoActions()); Ocr.gap = { com.allthis.ios.data.OcrGap(2, listOf(2)) }
        try { leer(tique); ir("foto-mensaje").assertTextContains("No se ha podido leer la página 2."); leer(""); ir("foto-mensaje").assertTextContains("No se ha podido leer la página 2. No se ha leído texto en la foto.") } finally { Ocr.gap = null }
        leer(tique); rule.onNodeWithTag("foto-mensaje").assertDoesNotExist()
    }

    @Test fun otraFotoNoArrastraElImporteAnterior() {
        val s = Store(); abrir(s, Screen.PhotoActions()); leer(tique); leer(tique.replace("2,10", "3,40"))
        ir("foto-importe-a0").assertTextContains("3,40")
    }

    @Test fun delTiqueALaDespensa() {
        val s = Store(); abrir(s, Screen.PhotoActions()); leer(tique)
        ir("foto-despensa").performClick(); rule.waitForIdle()
        ir("foto-marcar-a0-d0").performClick(); rule.waitForIdle(); ir("foto-donde-a0-d0"); foto("despensa")
        ir("foto-organizar").assertTextContains("Organizar todo (2)").performClick(); rule.waitForIdle()
        assertEquals("pantry", s.data.value.records.single().kind); assertEquals(1, s.data.value.movements.size)
    }

    @Test fun elegirOtroCoche() {
        val s = tienda(coche("a", "9999ZZZ"), coche("b", "1234BCD")); abrir(s, Screen.PhotoActions()); leer(factura)
        ir("foto-vehiculo-a0"); foto("taller"); rule.onNode(hasText("Coche a")).performClick(); rule.waitForIdle()
        ir("foto-organizar").performClick(); rule.waitForIdle()
        assertEquals(listOf(1, 0), s.data.value.records.map { it.entries.size })
    }

    @Test fun conElGarajeProtegidoNoSeEnsenaNingunCoche() {
        val s = tienda(coche("b", "1234BCD")); s.update { it.copy(lockedNodes = listOf("garage.vehicles")) }
        abrir(s, Screen.PhotoActions()); leer(factura); ir("foto-importe-a0")
        assertTrue(rule.onAllNodesWithTag("foto-vehiculo-a0").fetchSemanticsNodes().isEmpty()); assertTrue(rule.onAllNodes(hasText("Coche b", substring = true)).fetchSemanticsNodes().isEmpty())
        ir("foto-organizar").performClick(); rule.waitForIdle()
        assertEquals(1, s.data.value.movements.size); assertTrue(s.data.value.records.single().entries.isEmpty())
    }

    @Test fun compartirDiasLibresSoloDiceLasFechas() {
        val h = Format.today(); val libre = h.plus(3, DateTimeUnit.DAY)
        val s = Store(); s.update { it.copy(jobs = listOf(Job("j", "Fábrica Ejemplo")), workShifts = listOf(WorkShift("l", "j", libre.toString(), "Libre"), WorkShift("t", "j", h.toString(), start = 360, end = 840))) }
        abrir(s, Screen.Work, 430, 1f)
        rule.onNodeWithTag("trabajo-lista").performScrollToNode(hasTestTag("cuadrante"))
        rule.onNodeWithTag("dias-libres-compartir").performClick(); rule.waitForIdle()
        val t = BackupFiles.sharedText!!
        assertTrue(Format.longDate(libre) in t, t); assertFalse("Fábrica" in t || "06:00" in t || Format.longDate(h) in t, t); assertEquals(2, t.lines().size)
    }
}
