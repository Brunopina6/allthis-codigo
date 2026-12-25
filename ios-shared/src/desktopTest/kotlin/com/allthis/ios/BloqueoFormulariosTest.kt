package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.CalendarEntry
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Device
import com.allthis.ios.data.Family
import com.allthis.ios.data.FamilyKind
import com.allthis.ios.data.LocalFiles
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Rec
import com.allthis.ios.data.Store
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.setNodeLocked
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

/** Un bloqueo (de la app o de la sección) no tira lo que se estaba escribiendo en un formulario (25-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class BloqueoFormulariosTest {
    @Before fun antes() = limpio()
    @After fun luego() { LocalFiles.failWrites = false; NodeLock.lockAll(); UndoCenter.reset(); Biometrics.succeed = true }
    private fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-bloqueo").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false; Biometrics.available = "Face ID"; Biometrics.succeed = true
    }

    private class Caso(val pantalla: Screen, val campo: String, val guardar: String, val seccion: String, val cuantos: (Store) -> Int)
    private val casos = listOf(
        Caso(Screen.EntryEdit(null, null), "cita-titulo", "guardar-cita", "agenda.calendar") { it.data.value.calendar.size },
        Caso(Screen.FamilyEventEdit(null), "acontecimiento-titulo", "acontecimiento-guardar", "family.people") { it.data.value.events.size },
        Caso(Screen.MemberEdit(null), "persona-nombre", "persona-guardar", "family.people") { s -> s.data.value.records.count { it.kind == Family.KIND } },
        Caso(Screen.RecordEdit("subscription", null), "campo-title", "guardar-registro", "finance.subscriptions") { s -> s.data.value.records.count { it.kind == "subscription" } },
    )

    private fun en(s: Store, inicio: Screen, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(390f, 3000f), Density(1f, 1f)) { s.data.value.lockedNodes.forEach(NodeLock::unlock); setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun Store.listo() = apply { update { it.copy(animationsOn = false, hapticsOn = false) } }

    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(tag: String, t: String) { onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.marca(tag: String) { onNode(isToggleable() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)))).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun protegida(vararg n: String) = Store().listo().also { s -> n.forEach { s.setNodeLocked(it, true); NodeLock.unlock(it) } }
    private fun SkikoComposeUiTest.cierraYAbre(vararg n: String, entre: () -> Unit = {}) { Biometrics.succeed = false; NodeLock.lockAll(); waitForIdle(); assertEquals(1, hay("nodo-bloqueado")); entre(); waitForIdle(); n.forEach(NodeLock::unlock); waitForIdle(); assertEquals(0, hay("nodo-bloqueado")) }

    /** Todo lo que se elige, no solo los textos. */
    @Test fun vuelveTodoLoElegido() {
        val s = protegida("agenda.calendar", "agenda.countdown", "family.people"); s.update { it.copy(events = listOf(CountdownEvent("e", "Viaje", "2026-12-01", "2027-03-05", alerts = listOf("0", "1d")))) }
        en(s, Screen.CountdownEdit("e")) {
            marca("evento-importante"); marca("urgente-1d"); escribe("aviso-dias", "4"); escribe("evento-categoria", "Playa"); cierraYAbre("agenda.countdown"); assertEquals("4", escrito("aviso-dias")); toca("guardar-evento")
            s.data.value.events.single().let { assertEquals(listOf(true, "Playa", listOf("1d"), listOf("0", "1d")), listOf(it.pinned, it.category, it.alarmAlerts, it.alerts)) }
        }
        en(s, Screen.FamilyEventEdit(null)) {
            escribe("acontecimiento-titulo", "Boda"); onNodeWithText(FamilyKind.label(FamilyKind.VACATION)).performClick(); waitForIdle(); cierraYAbre("family.people"); toca("acontecimiento-guardar"); assertEquals(FamilyKind.VACATION, s.data.value.events.last().familyKind)
        }
    }

    /** Lo que cambia por otro lado mientras tanto se recoge; lo escrito aquí se queda. */
    @Test fun unValorViejoNoPisaUnoNuevo() {
        val s = protegida("agenda.calendar", "agenda.countdown", "family.people", "finance.subscriptions"); s.update { it.copy(events = listOf(CountdownEvent("e", "Boda", "2026-12-01", "2027-03-05", familyKind = FamilyKind.ANNIVERSARY)),
            calendar = listOf(CalendarEntry("c", "u", "Dentista", "2027-01-10", place = "Centro")), records = listOf(Rec("r", "subscription", "Luz", amountCents = 1000), Rec("p", Family.KIND, "Ana", note = "Vieja"))) }
        en(s, Screen.CountdownEdit("e")) { escribe("evento-titulo", "Boda de Ana"); cierraYAbre("agenda.countdown") { s.update { d -> d.copy(events = d.events.map { it.copy(title = "Otra", category = "Nueva") }) } }; assertEquals("Boda de Ana" to "Nueva", escrito("evento-titulo") to escrito("evento-categoria")); toca("guardar-evento"); s.data.value.events.single().let { assertEquals("Boda de Ana" to "Nueva", it.title to it.category) } }
        en(s, Screen.EntryEdit("c", null)) { escribe("cita-titulo", "Dentista de Ana"); cierraYAbre("agenda.calendar") { s.update { d -> d.copy(calendar = d.calendar.map { it.copy(place = "Norte", repeat = "WEEKLY") }) } }; toca("guardar-cita"); s.data.value.calendar.single().let { assertEquals(listOf("Dentista de Ana", "Norte", "WEEKLY"), listOf(it.title, it.place, it.repeat)) } }
        en(s, Screen.MemberEdit("p")) { escribe("persona-nombre", "Ana María"); cierraYAbre("family.people") { s.update { d -> d.copy(records = d.records.map { if (it.id == "p") it.copy(note = "Nueva") else it }) } }; toca("persona-guardar"); s.data.value.records.first { it.id == "p" }.let { assertEquals("Ana María" to "Nueva", it.title to it.note) } }
        // De Familia a «Más opciones» y vuelta: el color puesto allí no se pierde al guardar aquí.
        en(s, Screen.FamilyEventEdit("e")) { escribe("acontecimiento-titulo", "Bodas de plata"); toca("acontecimiento-mas"); s.update { d -> d.copy(events = d.events.map { it.copy(color = "blue") }) }; vuelve(); assertEquals("Bodas de plata", escrito("acontecimiento-titulo")); toca("acontecimiento-guardar"); s.data.value.events.single().let { assertEquals("Bodas de plata" to "blue", it.title to it.color) } }
        en(s, Screen.RecordEdit("subscription", "r")) { escribe("campo-title", "Luz de casa"); cierraYAbre("finance.subscriptions") { s.update { d -> d.copy(records = d.records.map { if (it.id == "r") it.copy(amountCents = 2000) else it }) } }; toca("guardar-registro"); s.data.value.records.first { it.id == "r" }.let { assertEquals("Luz de casa" to 2000L, it.title to it.amountCents) } }
    }

    /** La ficha general se guarda sola al taparse: si después el mismo dato cambia en otro sitio, manda ese, y se ve el que es. */
    @Test fun laFichaGuardadaSolaNoPisaLoSiguiente() {
        val s = protegida("finance.subscriptions"); s.update { it.copy(records = listOf(Rec("r", "subscription", "Luz", amountCents = 1000))) }
        fun cambia(f: (Rec) -> Rec) = s.update { d -> d.copy(records = d.records.map { if (it.id == "r") f(it) else it }) }
        fun r() = s.data.value.records.single()
        en(s, Screen.RecordEdit("subscription", "r")) {
            escribe("campo-title", "Luz de casa"); escribe("campo-amount", "12,50"); cierraYAbre("finance.subscriptions") { assertEquals("Luz de casa" to 1250L, r().title to r().amountCents); cambia { it.copy(title = "Luz piso", amountCents = 1500) } }
            assertEquals("Luz piso", escrito("campo-title")); assertEquals(1500L, com.allthis.ios.data.Format.parseMoney(escrito("campo-amount")))
            // Con la ficha abierta: lo cambiado por una acción de la pantalla se ve, y lo escrito y sin guardar se queda.
            cambia { it.copy(amountCents = 1800) }; waitForIdle(); assertEquals(1800L, com.allthis.ios.data.Format.parseMoney(escrito("campo-amount"))); escribe("campo-title", "Mía"); escribe("campo-amount", "18"); cambia { it.copy(title = "Suya", amountCents = 1900) }; waitForIdle(); assertEquals("Mía", escrito("campo-title")); assertEquals(1900L, com.allthis.ios.data.Format.parseMoney(escrito("campo-amount")), "reescrito igual: sigue sin tocar"); vuelve(); assertEquals("Mía" to 1900L, r().title to r().amountCents)
        }
        // Un número que no se entiende sigue a la vista; el que había se conserva.
        en(s, Screen.RecordEdit("subscription", "r")) { escribe("campo-title", "Luz"); escribe("campo-amount", "12,x"); cierraYAbre("finance.subscriptions"); assertEquals("12,x", escrito("campo-amount")); assertEquals("Luz" to 1900L, r().title to r().amountCents) }
        // Si lo escrito no vale (sin nombre) no se guardó: al volver sigue así y no se da por guardado.
        en(s, Screen.RecordEdit("subscription", "r")) { escribe("campo-title", ""); cierraYAbre("finance.subscriptions"); assertEquals("", escrito("campo-title")); assertEquals("Luz", r().title) }
    }

    /** Una ficha nueva que ya se guardó sola y se borra en otro sitio no vuelve. */
    @Test fun laFichaNuevaBorradaNoVuelve() {
        val s = protegida("finance.subscriptions"); en(s, Screen.RecordEdit("subscription", null)) { escribe("campo-title", "Luz"); cierraYAbre("finance.subscriptions") { s.deleteRec(s.data.value.records.single().id) }; assertEquals(1, onAllNodesWithText("Esto ya no existe").fetchSemanticsNodes().size); vuelve(); assertEquals(0, s.data.value.records.size); assertEquals(1, s.data.value.trash.size) }
        limpio(); val o = protegida("finance.subscriptions"); en(o, Screen.RecordEdit("subscription", null)) { escribe("campo-title", "Luz"); cierraYAbre("finance.subscriptions"); onNodeWithContentDescription("Borrar").performClick(); waitForIdle(); assertEquals(0, o.data.value.records.size); assertEquals(1, o.data.value.trash.size) }
    }

    /** Lo que no se ha tocado sigue cada cambio de fuera, no solo el primero. */
    @Test fun sigueCadaCambio() {
        val s = protegida("agenda.countdown", "family.people"); s.update { it.copy(events = listOf(CountdownEvent("e", "Riego", "2026-12-01", "2027-03-05")), records = listOf(Family.withBirth(Rec("p", Family.KIND, "Ana"), "1985-05-01", true))) }
        en(s, Screen.CountdownEdit("e")) { for (n in 2..3) cierraYAbre("agenda.countdown") { s.update { d -> d.copy(events = d.events.map { it.copy(title = "Riego $n", repeat = "DAYS", every = n) }) } }; assertEquals("Riego 3", escrito("evento-titulo")); toca("guardar-evento"); s.data.value.events.single().let { assertEquals(Triple("Riego 3", "DAYS", 3), Triple(it.title, it.repeat, it.every)) } }
        en(s, Screen.MemberEdit("p")) { for (n in 6..7) cierraYAbre("family.people") { s.update { d -> d.copy(records = d.records.map { Family.withBirth(it, "1990-0$n-02", true) }) } }; toca("persona-guardar"); Family.birth(s.data.value.records.single())!!.let { assertEquals(1990 to 7, it.year to it.month) } }
    }

    /** Lo que se elige junto cambia junto: ni «cada 10» de otra regla, ni el año de otra fecha. */
    @Test fun loQueVaJuntoNoSeMezcla() {
        val s = protegida("agenda.countdown", "family.people"); s.update { it.copy(events = listOf(CountdownEvent("e", "Riego", "2026-12-01", "2027-03-05")), records = listOf(Family.withBirth(Rec("p", Family.KIND, "Ana"), "2000-05-01", false))) }
        en(s, Screen.CountdownEdit("e")) { onNodeWithText("Mensual").performClick(); waitForIdle(); cierraYAbre("agenda.countdown") { s.update { d -> d.copy(events = d.events.map { it.copy(repeat = "DAYS", every = 10) }) } }; toca("guardar-evento"); s.data.value.events.single().let { assertEquals("MONTHLY" to 1, it.repeat to it.every) } }
        en(s, Screen.MemberEdit("p")) { marca("persona-con-anio"); cierraYAbre("family.people") { s.update { d -> d.copy(records = d.records.map { Family.withBirth(it, "1990-06-02", true) }) } }; escribe("persona-nombre", "Ana B"); toca("persona-guardar"); s.data.value.records.single().let { assertEquals("Ana B", it.title); assertEquals(null, Family.birth(it)?.year) } }
    }

    /** La foto que llega con la app ya bloqueada (el selector estaba abierto) también está al volver; si ya se salió, no queda su copia. */
    @Test fun laFotoQueLlegaBloqueada() {
        for ((pantalla, elegir, n) in listOf(Triple(Screen.CountdownEdit(null), "elegir-foto-evento", "agenda.countdown"), Triple(Screen.MemberEdit(null), "persona-foto", "family.people"))) for (sale in listOf(false, true)) { limpio()
            val s = protegida(n); Device.photo = kotlin.io.path.createTempFile("foto", ".jpg").toFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }.path; Device.written.clear(); Device.deleted.clear(); fun copias() = (Device.written.keys - Device.deleted.toSet()).size
            var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }
            try { en(s, pantalla) {
                toca(elegir); if (sale) { vuelve(); llega!!(); waitForIdle(); assertEquals(0, copias(), "$pantalla") }
                else { cierraYAbre(n) { llega!!() }; assertEquals(1, onAllNodesWithText("Cambiar").fetchSemanticsNodes().size, "$pantalla"); assertEquals(1, copias()); vuelve(); assertEquals(0, copias(), "$pantalla") }
            } } finally { Device.slowPhoto = null; Device.photo = null } }
    }

    private val conFoto = listOf(listOf(Screen.Countdown, "anadir-evento", "evento-titulo", "elegir-foto-evento", "agenda.countdown"), listOf(Screen.Family, "anadir-persona", "persona-nombre", "persona-foto", "family.people"))
    private fun fotoLista() { Device.photo = kotlin.io.path.createTempFile("foto", ".jpg").toFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }.path; Device.written.clear(); Device.deleted.clear() }
    private fun copiasSueltas() = (Device.written.keys - Device.deleted.toSet()).size

    /** Salir y abrir otra igual es otro formulario: la foto que se pidió en el primero no se queda suelta ni aparece en el segundo. */
    @Test fun laFotoDeUnFormularioCerradoNoPasaAlSiguiente() {
        for ((lista, nueva, _, elegir, n) in conFoto) { limpio(); val s = protegida(n as String); fotoLista(); var llega: (() -> Unit)? = null; Device.slowPhoto = { llega = it }
            try { en(s, lista as Screen) { toca(nueva as String); toca(elegir as String); vuelve(); toca(nueva); llega!!(); waitForIdle(); assertEquals(0, copiasSueltas(), "$lista"); assertEquals(0, onAllNodesWithText("Cambiar").fetchSemanticsNodes().size, "$lista") } }
            finally { Device.slowPhoto = null; Device.photo = null } }
    }

    /** Volver y abrir otra antes de que acabe la animación: empieza vacía y también guarda lo escrito al bloquearse. */
    @Test fun reabrirDuranteLaAnimacion() {
        for ((lista, nueva, campo, elegir, n) in conFoto) { limpio(); val s = protegida(n as String); s.update { it.copy(animationsOn = true) }; fotoLista(); campo as String
            try { en(s, lista as Screen) {
                toca(nueva as String); escribe(campo, "Primera"); mainClock.autoAdvance = false
                onNodeWithContentDescription("Volver").performClick(); mainClock.advanceTimeBy(100); assertEquals(1, hay(campo), "sigue saliendo")
                onNodeWithTag(nueva).performSemanticsAction(SemanticsActions.OnClick); mainClock.advanceTimeBy(100); mainClock.autoAdvance = true; waitForIdle()
                assertEquals("", escrito(campo)); escribe(campo, "Segunda"); toca(elegir as String); cierraYAbre(n)
                assertEquals("Segunda", escrito(campo)); assertEquals(1, onAllNodesWithText("Cambiar").fetchSemanticsNodes().size); assertEquals(1, copiasSueltas()); vuelve(); assertEquals(0, copiasSueltas(), "$lista")
            } } finally { Device.photo = null } }
    }

    /** También cuando cambia o se borra con el formulario a la vista, sin ningún bloqueo de por medio. */
    @Test fun cambiaConElFormularioALaVista() {
        val s = protegida("agenda.calendar"); s.update { it.copy(calendar = listOf(CalendarEntry("c", "u", "Dentista", "2027-01-10"))) }
        en(s, Screen.EntryEdit("c", null)) {
            s.update { d -> d.copy(calendar = d.calendar.map { it.copy(repeat = "WEEKLY", every = 2) }) }; waitForIdle(); assertEquals("2", escrito("cada"), "se ve la repetición nueva")
            s.update { d -> d.copy(calendar = d.calendar.map { it.copy(every = 3) }) }; waitForIdle(); assertEquals("3", escrito("cada"), "y el número nuevo"); escribe("cada", ""); assertEquals("", escrito("cada")); escribe("cada", "4"); assertEquals("4", escrito("cada"))
            toca("guardar-cita"); s.data.value.calendar.single().let { assertEquals("WEEKLY" to 4, it.repeat to it.every) }
        }
        en(s, Screen.EntryEdit("c", null)) {
            s.update { it.copy(calendar = emptyList()) }; waitForIdle(); assertEquals(1, onAllNodesWithText("Esto ya no existe").fetchSemanticsNodes().size); assertEquals(0, hay("guardar-cita")); vuelve(); assertEquals(0, s.data.value.calendar.size)
        }
    }

    /** Lo que se borra mientras tanto no se vuelve a crear al guardar. */
    @Test fun loBorradoNoSeCreaOtraVez() {
        for ((pantalla, n) in listOf(Screen.CountdownEdit("e") to "agenda.countdown", Screen.FamilyEventEdit("e") to "family.people", Screen.EntryEdit("c", null) to "agenda.calendar", Screen.MemberEdit("p") to "family.people", Screen.RecordEdit("subscription", "r") to "finance.subscriptions", Screen.RecordEdit(Family.KIND, "p") to "family.people")) { limpio()
            val s = protegida(n); s.update { it.copy(events = listOf(CountdownEvent("e", "Boda", "2026-12-01", "2027-03-05", familyKind = FamilyKind.ANNIVERSARY)), calendar = listOf(CalendarEntry("c", "u", "Dentista", "2027-01-10")), records = listOf(Rec("r", "subscription", "Luz"), Rec("p", Family.KIND, "Ana"))) }
            en(s, pantalla) { cierraYAbre(n) { s.update { it.copy(events = emptyList(), calendar = emptyList(), records = emptyList()) } }; assertEquals(1, onAllNodesWithText("Esto ya no existe").fetchSemanticsNodes().size, "$pantalla"); vuelve(); assertEquals(0, s.data.value.let { it.events.size + it.calendar.size + it.records.size }, "$pantalla") }
        }
    }

    /** La foto recién elegida sigue ahí tras un bloqueo, y si se sale sin guardar se borra su copia. */
    @Test fun laFotoElegidaNoSePierde() {
        for ((pantalla, elegir, n) in listOf(Triple(Screen.CountdownEdit(null), "elegir-foto-evento", "agenda.countdown"), Triple(Screen.MemberEdit(null), "persona-foto", "family.people"))) for (sale in listOf("volver", "bloqueada")) { limpio()
            val s = protegida(n); val origen = kotlin.io.path.createTempFile("foto", ".jpg").toFile().apply { writeBytes(byteArrayOf(1, 2, 3)) }; Device.photo = origen.path; Device.written.clear(); Device.deleted.clear(); fun copias() = (Device.written.keys - Device.deleted.toSet()).size
            en(s, pantalla) {
                toca(elegir); assertEquals(1, copias()); cierraYAbre(n); assertEquals(1, copias(), "$pantalla"); assertEquals(1, onAllNodesWithText("Cambiar").fetchSemanticsNodes().size)
                if (sale == "volver") vuelve() else { NodeLock.lockAll(); waitForIdle(); vuelve() }; assertEquals(0, copias(), "$pantalla $sale")
            }; Device.photo = null }
    }

    /** Un número a medias que no se entiende sigue a la vista, y una ficha nueva sin nombre no se guarda sola. */
    @Test fun loQueAunNoValeTampocoSePierde() {
        val s = protegida("finance.subscriptions"); en(s, Screen.RecordEdit("subscription", null)) { escribe("campo-amount", "12,x"); cierraYAbre("finance.subscriptions"); assertEquals("12,x", escrito("campo-amount")); assertEquals(0, s.data.value.records.size); escribe("campo-amount", "12,5"); escribe("campo-title", "Luz"); vuelve(); s.data.value.records.single().let { assertEquals("Luz" to 1250L, it.title to it.amountCents) } }
    }

    @Test fun nadaSePierdeNiSeDuplica() {
        val mal = mutableListOf<String>()
        for (c in casos) for (toda in listOf(true, false)) { limpio(); val s = Store().listo(); if (toda) s.update { it.copy(lockOn = true, lockAfterSeconds = 0) } else { s.setNodeLocked(c.seccion, true); NodeLock.unlock(c.seccion) }
            val quien = "${c.campo} ${if (toda) "app" else "sección"}"
            runCatching { en(s, c.pantalla) {
                onNodeWithTag(c.campo).performTextReplacement("Casa"); waitForIdle(); Biometrics.succeed = false; if (toda) Biometrics.background!!.invoke() else NodeLock.lockAll(); waitForIdle(); assertEquals(0, hay(c.campo), "se ve bloqueado")
                Biometrics.succeed = true; if (toda) Biometrics.foreground!!.invoke() else NodeLock.unlock(c.seccion); waitForIdle(); assertEquals("Casa", escrito(c.campo)); onNodeWithTag(c.campo).performTextReplacement("Casa nueva"); waitForIdle()
                onNodeWithTag(c.guardar).performClick(); waitForIdle(); assertEquals(1, c.cuantos(s), "guardados"); assertEquals(emptyList(), s.data.value.records.filter { it.createdAt == 0L }, "sin fecha de alta")
            } }.onFailure { mal += "$quien: ${it.message?.lineSequence()?.first()}" } }
        assertEquals(emptyList(), mal)
    }
}
