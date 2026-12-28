package com.allthis.ios

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import com.allthis.ios.data.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

/**
 * Fase 9 (15-dic): TODAS las pantallas, sin datos y con los de ejemplo. Cada una se abre, se recorre hasta el final y no tiene botones
 * sin nombre (VoiceOver diría solo «botón»). Las pantallas nuevas entran solas: se sacan de [Screen].
 */
class TodasLasPantallasTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-todas").toFile().path)
        Net.fake = { null }; HostEnv.reset(); AppUpdates.reset()
    }
    @After fun fin() { Net.fake = null }

    /** Las que no piden nada salen solas de [Screen]; las que llevan parámetros, con todos los valores reales y uno que no existe. */
    internal fun screens(id: String, store: Store): List<Screen> {
        val types = Screen::class.java.declaredClasses.filter { Screen::class.java.isAssignableFrom(it) }
        val simple = types.mapNotNull { c -> c.declaredFields.firstOrNull { it.name == "INSTANCE" }?.get(null) as? Screen }
        val day = Format.today().toString(); val d = store.data.value
        val kinds = RecordSpecs.byNode.values.flatMap { n -> n.kinds.map { it.kind } }.distinct()
        val nodes = OwnNodes.everything.map { it.id } + id
        val rich: List<Screen> = nodes.map { Screen.Area(it) } + nodes.map { Screen.Node(it) } + (RecordSpecs.byNode.keys + id).flatMap { n -> (0..2).map { Screen.Records(n, it) } } +
            (kinds + Family.KIND + Cert10TLogic.KIND + id).flatMap { k -> listOf(Screen.RecordEdit(k, null), Screen.RecordEdit(k, d.records.firstOrNull { it.kind == k }?.id ?: id)) } +
            listOf(null, id).flatMap { listOf(Screen.NoteEdit(it), Screen.TaskEdit(it), Screen.CountdownEdit(it), Screen.EntryEdit(it, day), Screen.Documents(it), Screen.DocCompare(it ?: d.docs.firstOrNull()?.id ?: "x"), Screen.MemberEdit(it), Screen.FamilyEventEdit(it), Screen.PageEdit(it ?: d.pages.firstOrNull()?.id ?: "x")) } +
            d.notes.take(1).map { Screen.NoteEdit(it.id) } + d.tasks.take(1).map { Screen.TaskEdit(it.id) } + d.events.take(1).map { Screen.CountdownEdit(it.id) } +
            (d.records.filter { it.kind == "vehicle" }.map { it.id } + id).flatMap { v -> (0..4).map { Screen.Vehicle(v, it) } } +
            listOf(Screen.RuleEdit(null), Screen.RuleEdit(id), Screen.RuleEdit(null, "renovar"), Screen.PhotoProject(id), Screen.PhotoTemplates(id), Screen.VideoProject(id), Screen.Design(id), Screen.PermissionGuide(), Screen.PermissionGuide(auto = true), Screen.CycleDay(day), Screen.CycleDay(id), Screen.Incoming(com.allthis.ios.data.Incoming.Capture("hola")), Screen.Incoming(com.allthis.ios.data.Incoming.Expense(1250, "Bar")), Screen.PhotoActions(), Screen.PhotoActions("no-existe.jpg"))
        val missing = types.map { it.simpleName } - simple.map { it::class.java.simpleName }.toSet() - rich.map { it::class.java.simpleName }.toSet()
        assertTrue(missing.isEmpty(), "Pantallas con parámetros sin cubrir aquí: $missing")
        return simple.sortedBy { it::class.java.simpleName } + rich
    }

    private fun label(n: SemanticsNode): Boolean = !n.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty() ||
        n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.isNotBlank() } ||
        n.config.getOrNull(SemanticsActions.OnClick)?.label?.isNotBlank() == true || n.config.getOrNull(SemanticsProperties.EditableText) != null

    private fun recorre(store: Store, id: String, size: androidx.compose.ui.unit.DpSize? = null, font: Float = 1f) {
        val all = screens(id, store)
        assertTrue(all.size > 80, "Solo ${all.size} pantallas")
        val now = androidx.compose.runtime.mutableStateOf(all.first())
        rule.setContent {
            val d = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, font)) {
                androidx.compose.foundation.layout.Box(if (size == null) androidx.compose.ui.Modifier else androidx.compose.ui.Modifier.requiredSize(size)) {
                    androidx.compose.runtime.key(now.value) { AllThisIosApp(store, now.value) }
                }
            }
        }
        val bad = mutableListOf<String>()
        for (s in all) {
            val name = s.toString()
            try {
                rule.runOnIdle { now.value = s }
                rule.waitForIdle()
                val seen = mutableSetOf<String>()
                fun look() = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes(atLeastOneRootRequired = false).filterNot(::label).forEach {
                    seen += (it.config.getOrNull(SemanticsProperties.TestTag) ?: "en ${it.boundsInRoot}") }
                look()
                // Hasta el final de lo que se desplace, a saltos, como con el dedo.
                val scroll = SemanticsMatcher("se desplaza en vertical") { it.config.getOrNull(SemanticsActions.ScrollBy) != null && it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
                if (rule.onAllNodes(scroll).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()) for (i in 0 until 25) {
                    rule.onAllNodes(scroll)[0].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 500f) }
                    rule.waitForIdle(); look()
                    val r = rule.onAllNodes(scroll)[0].fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
                    if (r.value() >= r.maxValue()) break
                }
                if (seen.isNotEmpty()) bad += "$name: botones sin nombre $seen"
            } catch (e: Throwable) { bad += "$name: ${e::class.simpleName} ${e.message?.take(200)}" }
        }
        println("PANTALLAS ${all.size}")
        assertTrue(bad.isEmpty(), "\n" + bad.joinToString("\n"))
    }

    @Test fun sinDatosYConIdentificadoresQueNoExisten() = recorre(Store(), "no-existe")
    @Test fun conLosDatosDeEjemplo() { val s = Store(); s.addDemo(); s.newPage("Página")!!.let { p -> s.data.value.tasks.take(1).forEach { s.addToPage(p, Pages.REF, "tarea:${it.id}") }; s.addToPage(p, Pages.TEXT) }; recorre(s, Format.today().toString()) }

    /** iPhone SE de 1.ª generación (320 × 568, el más estrecho) con la letra al 150 %: nada se cierra ni pierde el nombre. */
    @Test fun enPantallaPequeniaYConLetraGrande() { val s = Store(); s.addDemo(); recorre(s, Format.today().toString(), androidx.compose.ui.unit.DpSize(androidx.compose.ui.unit.Dp(320f), androidx.compose.ui.unit.Dp(568f)), 1.5f) }
}
