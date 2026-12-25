package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.Format
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.LotEnd
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Note
import com.allthis.ios.data.NoteLots
import com.allthis.ios.data.ShakeBridge
import com.allthis.ios.data.favoriteNotes
import com.allthis.ios.data.fileNotes
import com.allthis.ios.data.trashNotes
import com.allthis.ios.data.purgeTrashed
import com.allthis.ios.data.restoreTrashed
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.setNodeLocked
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

/** Elegir varias notas (25-dic, 4.ª entrega del bloque). VoiceOver solo se comprueba en un iPhone. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class NotasLoteTest {
    private val out = File("build/capturas-editor").apply { mkdirs() }

    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-notaslote").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = true
    }
    @After fun luego() { LocalFiles.failWrites = false; NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true }

    private fun nota(id: String, at: Long, carpeta: String = "", fav: Boolean = false, fija: Boolean = false) = Note(id, "Nota $id", "Texto de $id", pinned = fija, createdAt = at, updatedAt = at, folder = carpeta, favorite = fav)
    private fun store(vararg n: Note = arrayOf(nota("a", 50), nota("b", 40, "Casa"), nota("c", 30, "Casa", fav = true), nota("d", 20, "Viajes"), nota("e", 10))) =
        Store().apply { update { it.copy(notes = n.toList(), animationsOn = false, hapticsOn = false) } }
    private fun Store.n(id: String) = data.value.notes.first { it.id == id }
    private val aviso get() = UndoCenter.notice.value?.text
    private fun Store.deshace() = undo(assertNotNull(UndoCenter.last))

    // ───────────── Datos ─────────────

    @Test fun carpetaEnUnaEscrituraYVuelta() {
        val s = store(); val antes = s.data.value.notes
        val r = s.fileNotes(setOf("a", "b", "d", "no-existe"), "Casa"); assertEquals(LotEnd.DONE, r.end); assertEquals("2 notas pasan a «Casa». 1 ya estaba ahí.", aviso)
        assertEquals(listOf("Casa", "Casa", "Casa", "Casa", ""), s.data.value.notes.map { it.folder }); assertEquals(antes.map { it.updatedAt }, s.data.value.notes.map { it.updatedAt }); assertEquals(s.data.value.notes, Store().data.value.notes)
        assertTrue(s.deshace()); assertEquals(antes, s.data.value.notes); assertEquals("2 notas como estaban.", aviso); assertNull(UndoCenter.last); assertEquals(antes, Store().data.value.notes)
        s.fileNotes(setOf("b", "c", "a"), "  "); assertEquals("2 notas sin carpeta. 1 no estaba en ninguna.", aviso); assertTrue(listOf("a", "b", "c").all { s.n(it).folder.isEmpty() }); s.deshace(); assertEquals(antes, s.data.value.notes)
    }

    @Test fun unaCarpetaParecidaNoSeDuplica() {
        assertEquals("Médico", NoteLots.folder(" medico ", listOf("Casa", "Médico"))); assertEquals("casa", NoteLots.folder("casa", listOf("Casa", "casa"))); assertEquals("Mis cosas", NoteLots.folder("  Mis   cosas ", emptyList())); assertEquals("", NoteLots.folder("   ", listOf("Casa"))); assertEquals(60, NoteLots.folder("x".repeat(90), emptyList()).length)
        val s = store(); s.fileNotes(setOf("a"), "CASA"); assertEquals("Casa", s.n("a").folder); s.fileNotes(setOf("a"), "Recetas"); assertEquals("1 nota pasa a «Recetas»", aviso); assertEquals("Recetas", s.n("a").folder)
    }

    @Test fun unaCarpetaLargaQueYaExisteNoSeRecorta() {
        val larga = "Papeles de la casa del pueblo que hay que revisar con calma antes del verano"; assertTrue(larga.length > 70); val s = store(nota("a", 50, larga), nota("b", 40))
        s.fileNotes(setOf("b"), larga); assertEquals(larga, s.n("b").folder); s.fileNotes(setOf("b"), ""); s.fileNotes(setOf("b"), larga.uppercase()); assertEquals(larga, s.n("b").folder)
        assertEquals("dos  espacios", NoteLots.folder("dos  espacios", listOf("dos  espacios")))
    }

    @Test fun recuperarlasUnaAUnaRetiraLaBarra() {
        val s = store(); val ids = { s.data.value.trash.map { it.id } }; s.trashNotes(setOf("a", "b")); val (x, y) = ids(); s.restoreTrashed(x); assertNotNull(UndoCenter.last); s.restoreTrashed(y); assertNull(UndoCenter.last)
        s.trashNotes(setOf("a", "b")); val (z, w) = ids(); s.purgeTrashed(z); assertNotNull(UndoCenter.last); s.purgeTrashed(w); assertNull(UndoCenter.last); assertNull(UndoCenter.notice.value)
    }

    @Test fun elFiltroQueSeVaciaVuelveATodas() {
        // Sin favoritas ni carpetas no hay filtros que tocar: la lista no se puede quedar vacía.
        val s = store(nota("a", 50, fav = true), nota("b", 40)); en(s) { onNodeWithContentDescription("Filtrar: Favoritas").performClick(); waitForIdle(); assertEquals(1, hay("nota")); empieza("a"); accion("elegir-favoritas"); assertEquals(2, hay("nota")) }
        val z = store(); en(z) {
            onNodeWithContentDescription("Filtrar: Viajes").performClick(); waitForIdle(); assertEquals(1, hay("nota")); z.fileNotes(setOf("d"), "Casa"); waitForIdle(); assertEquals(5, hay("nota")); z.fileNotes(setOf("e"), "Viajes"); waitForIdle(); assertEquals(5, hay("nota"))
        }
    }

    @Test fun lasDosAccionesDicenDeQueNota() { en(store(nota("a", 50).copy(title = ""))) { onNodeWithContentDescription("Favorita: Sin título").performClick(); waitForIdle(); onNodeWithContentDescription("Quitar de favoritas: Sin título").fetchSemanticsNode() } }

    @Test fun favoritasYBorrar() {
        val s = store(); val antes = s.data.value.notes
        s.favoriteNotes(setOf("a", "c"), true); assertEquals("1 nota añadida a favoritas. 1 ya lo era.", aviso); s.deshace(); assertEquals(antes, s.data.value.notes); s.favoriteNotes(setOf("c"), false); assertEquals("1 nota quitada de favoritas", aviso); assertEquals(antes[2].copy(favorite = false), s.n("c")); s.deshace()
        s.trashNotes(setOf("a", "c", "e")); assertEquals("3 notas borradas", aviso); assertEquals(listOf("b", "d"), s.data.value.notes.map { it.id }); assertEquals(3, s.data.value.trash.size); assertEquals(2, Store().data.value.notes.size)
        assertTrue(s.deshace()); assertEquals(antes, s.data.value.notes.sortedBy { it.id }); assertTrue(s.data.value.trash.isEmpty())
        // Lo borrado definitivamente no vuelve; el resto sí.
        s.trashNotes(setOf("a", "b")); s.purgeTrashed(s.data.value.trash.first { "Nota a" in it.label }.id); assertTrue(s.deshace()); assertEquals("1 nota como estaba. 1 ha cambiado después y se queda como está.", aviso); assertEquals(listOf("b", "c", "d", "e"), s.data.value.notes.map { it.id }.sorted())
    }

    @Test fun niPisaNiEscribeDeMas() {
        val s = store(); s.fileNotes(setOf("a", "b"), "Viajes"); s.saveNote("a", "Nota a", "Otro texto"); assertTrue(s.deshace()); assertEquals("1 nota como estaba. 1 ha cambiado después y se queda como está.", aviso); assertEquals("Viajes", s.n("a").folder); assertEquals("Otro texto", s.n("a").body); assertEquals("Casa", s.n("b").folder)
        UndoCenter.reset(); val antes = s.data.value
        for (r in listOf(s.fileNotes(setOf("b"), "Casa"), s.fileNotes(setOf("e"), ""), s.favoriteNotes(setOf("c"), true), s.trashNotes(emptySet()), s.trashNotes(setOf("x")))) assertEquals(LotEnd.NOTHING, r.end)
        assertTrue(antes === s.data.value); assertNull(UndoCenter.last)
        LocalFiles.failWrites = true; for (r in listOf(s.fileNotes(setOf("b"), "Viajes"), s.trashNotes(setOf("b")))) assertEquals(LotEnd.NOT_SAVED, r.end); assertEquals(antes, s.data.value); assertNull(UndoCenter.last)
        LocalFiles.failWrites = false; s.trashNotes(setOf("b")); val medio = s.data.value; LocalFiles.failWrites = true; assertFalse(s.deshace()); assertEquals(medio, s.data.value); LocalFiles.failWrites = false; assertTrue(s.deshace())
    }

    @Test fun conNotasCerradasAgitarNoToca() {
        val s = store(); s.trashNotes(setOf("a")); assertFalse(s.undoLast(setOf("mind.notes"))); assertEquals(4, s.data.value.notes.size); assertEquals("Abre la sección para deshacer.", aviso); assertTrue(s.undoLast(emptySet())); assertEquals(5, s.data.value.notes.size)
    }

    // ───────────── Pantalla ─────────────

    private fun en(s: Store, w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, inicio: Screen = Screen.Notes, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.lista(tag: String) { onNodeWithTag("lista-notas").performScrollToNode(hasTestTag(tag)); waitForIdle() }
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.accion(tag: String) { onNodeWithTag(tag).performScrollTo().performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.empieza(vararg id: String) { lista("elegir-empezar"); toca("elegir-empezar"); id.forEach { lista("elegir-nota-$it"); toca("elegir-nota-$it") } }
    private fun SkikoComposeUiTest.pon(texto: String) { onAllNodesWithText(texto).onLast().performClick(); waitForIdle() }

    @Test fun elegirCarpetaYDeshacer() {
        val s = store(); en(s) {
            empieza(); assertEquals("Toca las notas que quieras", dice("elegir-cuantas")); onNodeWithTag("elegir-carpeta").assertIsNotEnabled(); onNodeWithTag("elegir-nota-a").assertIsOff(); toca("elegir-nota-a"); onNodeWithTag("elegir-nota-a").assertIsOn(); toca("elegir-nota-b"); assertEquals("2 elegidas", dice("elegir-cuantas"))
            val fila = onNodeWithTag("elegir-nota-a").fetchSemanticsNode(); assertEquals(Role.Checkbox, fila.config.getOrNull(SemanticsProperties.Role)); assertTrue(fila.config[SemanticsProperties.Text].joinToString().contains("Texto de a"))
            accion("elegir-carpeta"); assertEquals(1, onAllNodesWithText("Carpeta de 2 notas").fetchSemanticsNodes().size); onNodeWithTag("elegir-carpeta-si").assertIsNotEnabled(); pon("Viajes"); assertEquals("", s.n("a").folder); toca("elegir-carpeta-si"); assertEquals("Viajes", s.n("a").folder); assertEquals("Viajes", s.n("b").folder); assertEquals(0, hay("elegir-barra"))
            toca("deshacer"); assertEquals("", s.n("a").folder); assertEquals("Casa", s.n("b").folder)
            // Una nueva, escrita; y quitarla de su carpeta.
            empieza("a"); accion("elegir-carpeta"); assertEquals(1, onAllNodesWithText("Carpeta de «Nota a»").fetchSemanticsNodes().size); assertEquals(0, onAllNodesWithText("Sin carpeta").fetchSemanticsNodes().size); onNodeWithTag("elegir-carpeta-nueva").performTextInput("Recetas"); waitForIdle(); toca("elegir-carpeta-si"); assertEquals("Recetas", s.n("a").folder)
            empieza("a"); accion("elegir-carpeta"); onNodeWithTag("elegir-carpeta-nueva").performTextInput("recetas"); waitForIdle(); onNodeWithTag("elegir-carpeta-si").assertIsNotEnabled(); pon("Sin carpeta"); toca("elegir-carpeta-si"); assertEquals("", s.n("a").folder)
        }
    }

    @Test fun favoritasYBorrarDesdeLaPantalla() {
        val s = store(); en(s) {
            empieza("c"); assertEquals("Quitar de favoritas", dice("elegir-favoritas")); toca("elegir-nota-a"); assertEquals("A favoritas", dice("elegir-favoritas")); accion("elegir-favoritas"); assertTrue(s.n("a").favorite && s.n("c").favorite)
            empieza("a", "e"); accion("elegir-borrar"); assertEquals(3, s.data.value.notes.size); toca("deshacer"); assertEquals(5, s.data.value.notes.size)
        }
        val m = store(*(1..12).map { nota("n$it", it.toLong()) }.toTypedArray()); en(m) {
            empieza(); accion("elegir-todas"); assertEquals("12 elegidas", dice("elegir-cuantas")); accion("elegir-borrar"); assertEquals(1, onAllNodesWithText("¿Borrar 12 notas?").fetchSemanticsNodes().size); assertEquals(12, m.data.value.notes.size); toca("elegir-borrar-si"); assertTrue(m.data.value.notes.isEmpty()); toca("deshacer"); assertEquals(12, m.data.value.notes.size)
        }
    }

    @Test fun soloSeTocaLoQueSeVe() {
        val s = store(); en(s) {
            empieza("a", "b"); onNodeWithContentDescription("Filtrar: Casa").performClick(); waitForIdle(); assertEquals("Toca las notas que quieras", dice("elegir-cuantas")); accion("elegir-todas"); assertEquals("2 elegidas", dice("elegir-cuantas")); s.deleteNote("b"); waitForIdle(); assertEquals("1 elegida", dice("elegir-cuantas"))
            onNodeWithContentDescription("Filtrar: Todas").performClick(); waitForIdle(); assertEquals("Toca las notas que quieras", dice("elegir-cuantas")); toca("elegir-nota-d"); accion("elegir-carpeta"); s.deleteNote("d"); waitForIdle(); assertEquals(0, hay("elegir-carpeta-si"))
            toca("elegir-nota-a"); onAllNodesWithText("Buscar en las notas").onLast().performTextInput("Nota e"); waitForIdle(); assertEquals("Toca las notas que quieras", dice("elegir-cuantas"))
        }
    }

    @Test fun volverPrimeroDejaDeElegir() {
        en(store()) {
            empieza("a"); onRoot().performTouchInput { swipe(Offset(4f, 420f), Offset(260f, 420f), 200) }; waitForIdle(); assertEquals(0, hay("elegir-barra")); assertEquals(1, hay("lista-notas"))
            empieza("a"); onNodeWithContentDescription("Volver").performClick(); waitForIdle(); assertEquals(0, hay("elegir-barra")); assertEquals(1, hay("lista-notas"))
        }
    }

    @Test fun sinGuardarSigueElegido() {
        val s = store(); en(s) { empieza("a", "b"); LocalFiles.failWrites = true; accion("elegir-borrar"); assertEquals("2 elegidas", dice("elegir-cuantas")); assertEquals(5, s.data.value.notes.size); LocalFiles.failWrites = false; accion("elegir-borrar"); assertEquals(3, s.data.value.notes.size) }
    }

    @Test fun laBarraSoloSaleEnNotasYNoTapa() {
        val s = store(); en(s, inicio = Screen.Tasks) { s.trashNotes(setOf("e")); waitForIdle(); assertEquals(0, hay("barra-deshacer")) }
        en(s, 320, 568, 2f) {
            s.favoriteNotes(setOf("a"), true); waitForIdle(); repeat(6) { onNodeWithTag("lista-notas").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 20_000f) }; waitForIdle() }
            val abajo = onAllNodesWithTag("nota").fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.maxOf { it.positionInRoot.y + it.size.height }; val barra = onNodeWithTag("barra-deshacer").fetchSemanticsNode().positionInRoot.y; assertTrue(abajo <= barra, "$abajo $barra")
        }
    }

    @Test fun conLetraGrandeSeLeeElTitulo() {
        en(store(nota("a", 50).copy(title = "Medidas de las ventanas")), 320, 568, 2f) {
            fun corta() = onAllNodesWithText("Medidas de las ventanas", useUnmergedTree = true).onLast().fetchSemanticsNode().let { n -> ArrayList<androidx.compose.ui.text.TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single().hasVisualOverflow }
            lista("nota"); assertFalse(corta()); empieza("a"); assertFalse(corta())
        }
    }

    @Test fun agitarConLaNotaAbierta() {
        val s = store(); en(s) {
            s.fileNotes(setOf("a", "b"), "Viajes"); waitForIdle(); onAllNodesWithText("Nota a").onLast().performClick(); waitForIdle(); assertEquals(0, hay("barra-deshacer")); onNodeWithContentDescription("Marcar como favorita").performClick(); waitForIdle()
            ShakeBridge.shaken(); waitForIdle(); assertEquals("", s.n("a").folder); onNodeWithTag("nota-texto").performTextInput("Más. "); waitForIdle(); onNodeWithContentDescription("Volver").performClick(); waitForIdle()
            // Se guardan el texto y la estrella puestos aquí, y la carpeta deshecha no vuelve.
            assertTrue("Más." in s.n("a").body); assertTrue(s.n("a").favorite); assertEquals("", s.n("a").folder); assertEquals("Casa", s.n("b").folder)
        }
    }

    @Test fun laBarraSeRetiraSiYaNoQuedaNada() {
        val s = store(); s.favoriteNotes(setOf("a", "b"), true); s.toggleNoteFav("a"); assertNotNull(UndoCenter.last); s.togglePin("b"); assertNull(UndoCenter.last); assertNull(UndoCenter.notice.value)
        s.fileNotes(setOf("a"), "Viajes"); s.saveNote("a", "Nota a", "Otro"); assertNull(UndoCenter.last)
    }

    @Test fun protegidasNoConservanLoElegido() {
        val s = store(); s.setNodeLocked("mind.notes", true); NodeLock.unlock("mind.notes"); en(s) {
            empieza("a"); Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay("elegir-barra") + hay("lista-notas")); NodeLock.unlock("mind.notes"); waitForIdle(); assertEquals(1, hay("lista-notas")); assertEquals(0, hay("elegir-barra"))
        }
    }

    @Test fun cabeYSeCaptura() {
        org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null)
        fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); File(out, "notaslote_$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        val at = Store.now(); fun ejemplo() = store(nota("a", at, "Casa", fija = true).copy(title = "Medidas de las ventanas", body = "Salón 120 × 90, cocina 80 × 60", tags = listOf("obra")), nota("b", at - 1, "Viajes", fav = true).copy(title = "Maleta"), nota("c", at - 2).copy(title = "Ideas para regalar", body = ""))
        for ((w, alto) in listOf(320 to 568, 430 to 932)) for (letra in listOf(1f, 1.5f, 2f)) { val n = "${w}_${(letra * 100).toInt()}"; UndoCenter.reset()
            en(ejemplo(), w, alto, letra, 2f) { foto("0lista_$n"); empieza("a", "c"); foto("1elegir_$n"); accion("elegir-carpeta"); foto("2carpeta_$n"); onNodeWithTag("elegir-carpeta-nueva").performScrollTo().performTextInput("Regalos"); waitForIdle(); toca("elegir-carpeta-si"); foto("3deshacer_$n") } }
        for (tema in IosThemes.all) { UndoCenter.reset(); en(ejemplo().apply { update { it.copy(themeKey = tema.key) } }, px = 2f) { empieza("a", "c"); foto("tema_${tema.key}"); accion("elegir-favoritas"); foto("tema_${tema.key}_barra") } }
    }
}
