package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import com.allthis.core.common.modules.NodeIds
import com.allthis.ios.data.*
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assume
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Pantallas de Reglas (27-dic): del apartado al historial. */
class ReglasPantallaTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var store: Store

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-reglas-ui").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll()
        store = Store()
    }

    @After fun fin() { NodeLock.lockAll(); UndoCenter.reset(); Biometrics.available = "Face ID"; Biometrics.succeed = true }

    private fun dia(n: Int) = Days.plus(Format.today().toString(), n)!!
    private fun conDocs(vararg titulos: String) = store.update { d -> d.copy(docs = titulos.mapIndexed { i, t -> DocItem("d$i", t, "$t.pdf", "Documentos/d$i.pdf", category = "Identidad", expires = dia(3 + i)) }) }
    private fun abre(s: Screen) { rule.setContent { AllThisIosApp(store, s) }; rule.waitForIdle() }
    private fun toca(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun baja(tag: String) { rule.onNodeWithTag("reglas").performScrollToNode(hasTestTag(tag)); rule.waitForIdle() }
    private fun texto(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text }

    @Test fun delApartadoAlEjemploVistaPreviaYDeshacer() {
        conDocs("DNI ficticio")
        abre(Screen.Area(NodeIds.AREA_AUTOMATIONS))
        toca("apartado-${Rules.NODE}")
        baja("regla-ejemplo-renovar"); rule.onNodeWithTag("regla-ejemplo-renovar").performClick(); rule.waitForIdle()
        assertTrue(store.data.value.ownRules.isEmpty(), "Abrir un ejemplo no guarda nada")
        assertEquals("Al guardarla hará esto:", texto("regla-previa-dice"))
        rule.onNodeWithText("• Tarea «Renovar DNI ficticio» para el ${Format.date(dia(0))}").assertExists()
        rule.onNodeWithTag("regla-guardar").performClick(); rule.waitForIdle()
        assertEquals("Renovar DNI ficticio", store.data.value.tasks.single().title)
        val run = store.data.value.ruleRuns.single()
        baja("hecho-${run.id}")
        rule.onNodeWithTag("hecho-deshacer-${run.id}").performClick(); rule.waitForIdle()
        assertTrue(store.data.value.tasks.isEmpty())
        rule.onNodeWithTag("hecho-deshecho-${run.id}", useUnmergedTree = true).assertExists()
    }

    @Test fun loNuevoSePruebaConElUltimoMesYNoHaceNadaAlGuardar() {
        store.addMovement(25_000, false, "Casa", "Muebles Ficticios", Format.today().toString())
        abre(Screen.RuleEdit(null, "gasto-grande"))
        assertTrue("con lo del último mes habría hecho" in texto("regla-previa-dice"))
        assertTrue(rule.onAllNodesWithText("• Tarea «Revisar el gasto de Muebles Ficticios", substring = true).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag("regla-guardar").performClick(); rule.waitForIdle()
        assertEquals(1, store.data.value.ownRules.size); assertTrue(store.data.value.tasks.isEmpty())
    }

    @Test fun losNumerosMalEscritosNoSeGuardan() {
        abre(Screen.RuleEdit(null, "gasto-grande"))
        rule.onNodeWithTag("regla-importe").performScrollTo().performTextReplacement("abc"); rule.waitForIdle()
        rule.onNodeWithTag("regla-guardar").assertIsNotEnabled(); assertEquals("Revisa los números marcados.", texto("regla-falta"))
        rule.onNodeWithTag("regla-importe").performTextReplacement("12,50"); rule.waitForIdle()
        rule.onNodeWithTag("regla-guardar").assertIsEnabled().performClick(); rule.waitForIdle()
        assertEquals(1250, store.data.value.ownRules.single().minCents)
    }

    @Test fun cambiarElCuandoSoloDejaLoQueEncaja() {
        abre(Screen.RuleEdit(null))
        rule.onNodeWithText("Creo una nota").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("Ponerle una etiqueta").assertExists()
        assertTrue(rule.onAllNodesWithText("Apuntarlo en la compra").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("Ponerle una etiqueta").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("Escribe la etiqueta.", texto("regla-falta"))
        rule.onNodeWithTag("regla-que").performScrollTo().performTextInput("Cocina"); rule.waitForIdle()
        assertEquals("Cuando creo una nota, ponerle la etiqueta #Cocina.", texto("regla-frase"))
    }

    @Test fun laCategoriaSeEligeYSeVe() {
        store.update { d -> d.copy(docs = listOf(DocItem("a", "DNI ficticio", "a.pdf", "Documentos/a.pdf", category = "Identidad", expires = dia(3)), DocItem("b", "Seguro ficticio", "b.pdf", "Documentos/b.pdf", category = "Seguros", expires = dia(3)))) }
        abre(Screen.RuleEdit(null, "renovar"))
        toca("regla-elegir-categoria")
        rule.onNodeWithText("Seguros").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("Categoría: Seguros · Cambiar").assertExists()
        rule.onNodeWithTag("regla-guardar").performClick(); rule.waitForIdle()
        assertEquals("Renovar Seguro ficticio", store.data.value.tasks.single().title)
    }

    @Test fun editarPausarYBorrar() {
        conDocs("DNI ficticio")
        val id = store.saveRule(Rules.samples.first { it.id == "renovar" }.copy(id = ""))!!
        abre(Screen.Rules)
        rule.onNodeWithTag("reglas-pausa").assertExists()
        store.pauseRules(true); rule.waitForIdle()
        assertEquals(0, store.runRules())
        baja("regla-abrir-$id"); rule.onNodeWithTag("regla-abrir-$id").performClick(); rule.waitForIdle()
        assertTrue("en pausa" in texto("regla-previa-dice"))
        rule.onNodeWithTag("regla-nombre").performScrollTo().performTextInput("Papeles"); rule.waitForIdle()
        rule.onNodeWithTag("regla-guardar").performClick(); rule.waitForIdle()
        assertEquals("Papeles", store.data.value.ownRules.single().name)
        baja("regla-abrir-$id"); rule.onNodeWithTag("regla-abrir-$id").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("regla-borrar").performClick(); rule.waitForIdle()
        assertEquals(1, store.data.value.ownRules.size, "Antes de borrar se pregunta")
        rule.onNode(hasText("Borrar") and androidx.compose.ui.test.hasClickAction()).performClick(); rule.waitForIdle()
        assertTrue(store.data.value.ownRules.isEmpty())
    }

    @Test fun conLaSeccionCerradaNoSeVenNombresNiSeDeshace() {
        Biometrics.available = "Face ID"
        conDocs("Informe privado")
        store.saveRule(Rules.samples.first { it.id == "renovar" }.copy(id = "")); store.runRules()
        val run = store.data.value.ruleRuns.single()
        store.setNodeLocked("files.documents", true)
        abre(Screen.Rules)
        baja("hecho-${run.id}")
        rule.onNodeWithTag("hecho-cerrado-${run.id}", useUnmergedTree = true).assertExists()
        assertTrue(rule.onAllNodesWithText("Informe privado", substring = true).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("hecho-deshacer-${run.id}").assertDoesNotExist()
        val id = store.data.value.ownRules.single().id
        baja("regla-$id")
        assertTrue("protegida con Face ID" in texto("regla-parada-$id"))
        rule.onNodeWithTag("regla-abrir-$id").assertDoesNotExist()
    }

    @Test fun conFinanzasCerradaNoSeVenCategoriasPropiasNiLaRegla() {
        store.update { it.copy(userCategories = listOf(UserCategory("Psicología ficticia"))) }
        val id = store.saveRule(OwnRule("", whenCode = "gasto", category = "Psicología ficticia", thenCode = "tarea", what = "Mirar"))!!
        store.setNodeLocked("finance.main", true)
        val s = androidx.compose.runtime.mutableStateOf<Screen>(Screen.Rules)
        rule.setContent { androidx.compose.runtime.key(s.value) { AllThisIosApp(store, s.value) } }; rule.waitForIdle()
        fun nada() = assertTrue(rule.onAllNodesWithText("Psicología", substring = true).fetchSemanticsNodes().isEmpty())
        baja("regla-$id"); nada()
        rule.runOnIdle { s.value = Screen.RuleEdit(id) }; rule.waitForIdle(); rule.onNodeWithTag("regla-cerrada").assertExists(); nada()
        rule.runOnIdle { s.value = Screen.RuleEdit(null, "gasto-grande") }; rule.waitForIdle(); toca("regla-elegir-categoria"); nada()
        rule.onNodeWithText("Comida").assertExists()
    }

    @Test fun unBorradorSeTapaAlCerrarseLaSeccionYNoSePierde() {
        store.update { it.copy(userCategories = listOf(UserCategory("Psicología ficticia"))) }
        store.setNodeLocked("finance.main", true); NodeLock.unlock("finance.main")
        abre(Screen.RuleEdit(null, "gasto-grande"))
        rule.onNodeWithTag("regla-texto").performScrollTo().performTextInput("Clínica Ejemplo")
        toca("regla-elegir-categoria"); rule.onNodeWithText("Psicología ficticia").performScrollTo().performClick(); rule.waitForIdle()
        fun hay(t: String) = rule.onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty()
        assertTrue(hay("Clínica Ejemplo") && hay("Psicología"))
        rule.runOnIdle { NodeLock.lockAll() }; rule.waitForIdle()
        rule.onNodeWithTag("regla-cerrada").assertExists(); assertFalse(hay("Clínica") || hay("Psicología"))
        Biometrics.succeed = false; rule.onNodeWithTag("regla-desbloquear").performClick(); rule.waitForIdle(); rule.onNodeWithTag("regla-cerrada").assertExists()
        Biometrics.succeed = true; rule.onNodeWithTag("regla-desbloquear").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("regla-cerrada").assertDoesNotExist(); assertTrue(hay("Clínica Ejemplo") && hay("Psicología"))
    }

    @Test fun conLaSeccionCerradaSePuedeEmpezarUnaReglaPeroAlSalirSeTapa() {
        store.setNodeLocked("finance.main", true)
        abre(Screen.RuleEdit(null, "gasto-grande"))
        rule.onNodeWithTag("regla-texto").performScrollTo().performTextInput("Clínica"); rule.waitForIdle()
        rule.onNodeWithTag("regla-cerrada").assertDoesNotExist()
        rule.runOnIdle { NodeLock.lockAll() }; rule.waitForIdle(); rule.onNodeWithTag("regla-cerrada").assertExists()
    }

    @Test fun unaReglaNuevaVaciaNoSeTapa() {
        store.setNodeLocked("home.pantry", true); NodeLock.unlock("home.pantry")
        abre(Screen.RuleEdit(null)); rule.runOnIdle { NodeLock.lockAll() }; rule.waitForIdle()
        rule.onNodeWithTag("regla-formulario").assertExists()
    }

    @Test fun alVolverDeOtraAppSigueLoQueSeEstabaCambiando() {
        val id = store.saveRule(Rules.samples.first { it.id == "renovar" }.copy(id = ""))!!
        store.setNodeLocked("files.documents", true); store.setNodeLocked("agenda.reminders", true); NodeLock.unlock("files.documents"); NodeLock.unlock("agenda.reminders")
        abre(Screen.RuleEdit(id))
        rule.onNodeWithTag("regla-dias").performScrollTo().performTextReplacement("60"); rule.onNodeWithTag("regla-nombre").performScrollTo().performTextInput("Papeles"); rule.waitForIdle()
        rule.runOnIdle { NodeLock.lockAll() }; rule.waitForIdle(); rule.onNodeWithTag("regla-cerrada").assertExists()
        rule.onNodeWithText("protegidas con Face ID", substring = true).assertExists()
        rule.onNodeWithTag("regla-desbloquear").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("regla-guardar").performClick(); rule.waitForIdle()
        store.data.value.ownRules.single().let { assertEquals("Papeles", it.name); assertEquals(60, it.days) }
    }

    @Test fun unPlazoMalEscritoQueYaNoSeVeNoImpideGuardar() {
        abre(Screen.RuleEdit(null, "renovar"))
        rule.onNodeWithTag("regla-plazo").performScrollTo().performTextInput("999"); rule.waitForIdle(); rule.onNodeWithTag("regla-guardar").assertIsNotEnabled()
        rule.onNodeWithText("Se acaba algo de la despensa").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("Apuntarlo en la compra").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithTag("regla-guardar").assertIsEnabled()
    }

    @Test fun losBotonesDicenDeQueReglaSon() {
        conDocs("DNI ficticio"); val id = store.saveRule(Rules.samples.first { it.id == "renovar" }.copy(id = "", name = "Papeles"))!!; store.runRules()
        abre(Screen.Rules)
        fun dicho(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        baja("regla-abrir-$id"); assertEquals("Ver o cambiar Papeles", dicho("regla-abrir-$id"))
        val h = "hecho-deshacer-${store.data.value.ruleRuns.single().id}"; baja(h); assertTrue(dicho(h).startsWith("Deshacer Papeles, "), dicho(h))
    }

    @Test fun cambiarSoloElNombreAvisaDeLoQueHaraAlGuardar() {
        val id = store.saveRule(Rules.samples.first { it.id == "gasto-grande" }.copy(id = ""), now = Store.now() - 60_000)!!
        abre(Screen.RuleEdit(id))
        rule.runOnIdle { store.addMovement(15_000, false, "Casa", "Muebles Ficticios", Format.today().toString()) }; rule.waitForIdle()
        rule.onNodeWithTag("regla-nombre").performScrollTo().performTextInput("Grandes"); rule.waitForIdle()
        assertEquals("Al guardarla hará esto:", texto("regla-previa-dice"))
        rule.onNodeWithTag("regla-guardar").performClick(); rule.waitForIdle()
        assertEquals(1, store.data.value.tasks.size)
    }

    @Test fun vaciarElHistorialPregunta() {
        conDocs("DNI ficticio"); store.saveRule(Rules.samples.first { it.id == "renovar" }.copy(id = "")); store.runRules()
        abre(Screen.Rules); baja("reglas-vaciar"); rule.onNodeWithTag("reglas-vaciar").performClick(); rule.waitForIdle()
        assertEquals(1, store.data.value.ruleRuns.size)
        rule.onNode(hasText("Borrar") and androidx.compose.ui.test.hasClickAction()).performClick(); rule.waitForIdle()
        assertTrue(store.data.value.ruleRuns.isEmpty()); assertEquals(1, store.data.value.tasks.size)
    }

    @Test fun seEncuentraEnElBuscador() {
        assertTrue(Rules.NODE in IosAvailability.ready)
        assertEquals("En iPhone", IosAvailability.statusLabel(Rules.NODE))
        assertFalse(OwnNodes.plannedOf(OwnNodes.byId(Rules.NODE)!!).any())
    }

    /** Capturas con datos inventados, para mirarlas a ojo (fuera de git). */
    @OptIn(ExperimentalComposeUiApi::class)
    @Test fun capturas() {
        val dir = System.getProperty("allthis.capturas.dir") ?: System.getenv("ALLTHIS_CAPTURAS_REGLAS")
        Assume.assumeTrue("Sin carpeta de capturas", dir != null)
        conDocs("DNI ficticio", "Carné de ejemplo")
        store.update { it.copy(records = listOf(Rec("p", "pantry", "Yogures", endDate = dia(1)))) }
        listOf("renovar", "aprovechar", "gasto-grande").forEach { s -> store.saveRule(Rules.samples.first { it.id == s }.copy(id = "")) }
        store.runRules()
        val run = store.data.value.ruleRuns.first().id; store.undoRun(run)
        fun foto(nombre: String, tema: String, w: Int, letra: Float, s: Screen, alto: Int = 1700) {
            store.update { it.copy(themeKey = tema, animationsOn = false) }
            val scene = ImageComposeScene(w * 2, alto * 2, Density(2f, letra)) { AllThisIosApp(store, s) }
            var t = 0L; repeat(20) { t += 50_000_000; scene.render(t).close(); Thread.sleep(20) }
            File(dir!!).mkdirs(); File(dir, "$nombre.png").writeBytes(scene.render(t + 50_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close()
        }
        for (w in listOf(320, 430)) for (l in listOf(1f, 1.5f, 2f)) {
            foto("lista_${w}_${(l * 100).toInt()}", "sage", w, l, Screen.Rules, (1500 * l).toInt()); foto("editor_${w}_${(l * 100).toInt()}", "sage", w, l, Screen.RuleEdit(null, "renovar"), (1300 * l).toInt())
        }
        IosThemes.all.forEach { foto("tema_${it.key}", it.key, 390, 1f, Screen.Rules) }
    }
}
