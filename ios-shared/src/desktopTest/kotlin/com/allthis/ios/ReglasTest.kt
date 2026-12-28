package com.allthis.ios

import com.allthis.ios.data.*
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reglas propias (27-dic): qué cuenta, qué hacen, que no se repiten, que se deshacen y que nunca tocan lo protegido. */
class ReglasTest {
    private val hoy = LocalDate(2026, 12, 27)
    private val ahora = 1_798_370_000_000L
    private val dia = 86_400_000L

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-reglas").toFile().path)
        UndoCenter.reset(); NodeLock.lockAll(); LocalFiles.failWrites = false
    }
    @After fun fin() { LocalFiles.failWrites = false; UndoCenter.reset(); AppTriggers.reset() }

    private fun regla(w: RuleWhen, t: RuleThen, id: String = "r1", hacer: OwnRule.() -> OwnRule = { this }) = OwnRule(id, whenCode = w.code, thenCode = t.code, what = Rules.suggested(w, t)).hacer()
    private fun gasto(id: String, cents: Long, comercio: String = "Tienda Ficticia", creado: Long = ahora, fecha: String = "2026-12-27", cat: String = "Casa") =
        Movement(id, cents, false, cat, "", fecha, creado, merchant = comercio)
    private fun doc(id: String, titulo: String, caduca: String?, cat: String = "Identidad") = DocItem(id, titulo, "$titulo.pdf", "Documentos/$id.pdf", category = cat, expires = caduca)
    private fun producto(id: String, titulo: String, caduca: String? = null, acabado: String? = null) = Rec(id, "pantry", titulo, endDate = caduca, done = acabado != null, doneAt = acabado)
    private fun tarea(id: String, titulo: String, dia: String?) = TaskItem(id, titulo, dia, createdAt = 1)
    private fun Store.pon(f: (AppData) -> AppData) = update(f)

    // ── Qué cuenta ──

    @Test fun gastosSoloLosNuevosQueCumplenTodo() {
        val r = regla(RuleWhen.EXPENSE, RuleThen.TASK) { copy(minCents = 10_000, text = "fictícia", category = "casa", since = ahora - 1000) }
        val d = AppData(movements = listOf(
            gasto("bien", 10_000), gasto("barato", 9_999), gasto("viejo", 20_000, creado = ahora - 1000), gasto("otro", 20_000, comercio = "Bar"), gasto("ocio", 20_000, cat = "Ocio"),
            gasto("antiguo", 20_000, fecha = "2026-10-01"), gasto("ejemplo", 20_000).copy(isDemo = true), gasto("ingreso", 20_000).copy(income = true),
            gasto("propia", 20_000).copy(kind = MoveKind.TRANSFER), gasto("anulado", 20_000).copy(status = MoveKind.CANCELLED), gasto("doble", 20_000).copy(status = MoveKind.DUPLICATE)))
        assertEquals(listOf("bien"), Rules.hits(d, r, hoy).map { it.id })
        val p = Rules.plan(d, r, hoy, ahora)
        assertEquals("Revisar el gasto de Tienda Ficticia: ${Format.money(10_000)}", p.data.tasks.single().title)
        assertEquals("2026-12-27", p.data.tasks.single().due)
    }

    @Test fun documentosQueCaducanDentroDelMargenYNoLosYaCaducados() {
        val r = regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30, dueDays = 60, priority = 1) }
        val d = AppData(docs = listOf(doc("a", "DNI ficticio", "2027-01-26"), doc("b", "Pasaporte", "2027-01-27"), doc("c", "Carné", "2026-12-26"), doc("d", "Sin fecha", null)))
        val t = Rules.plan(d, r, hoy, ahora).data.tasks.single()
        assertEquals("Renovar DNI ficticio", t.title)
        assertEquals("2027-01-26", t.due, "La tarea nunca es para después de la caducidad")
        assertEquals(1, t.priority)
        assertTrue(Rules.hits(d, r.copy(category = "Coche"), hoy).isEmpty())
    }

    @Test fun despensaAcabadaVaALaCompraUnaVez() {
        val r = regla(RuleWhen.PANTRY_DONE, RuleThen.SHOP) { copy(since = ahora) }
        val d = AppData(records = listOf(producto("l", "Leche", acabado = "2026-12-27"), producto("a", "Arroz"), producto("p", "Pan", acabado = "2026-12-27")),
            shopping = listOf(ShoppingItem("s1", "pan")))
        val p = Rules.plan(d, r, hoy, ahora)
        assertEquals(listOf("pan", "Leche"), p.data.shopping.map { it.title }, "Lo que ya está apuntado no se repite")
        assertEquals(2, p.done.size)
        assertTrue(Rules.plan(p.data, r.copy(done = p.done), hoy, ahora).steps.isEmpty())
    }

    @Test fun atrasadasPasanAHoySinPerderSerieNiVecesPospuestas() {
        val r = regla(RuleWhen.LATE, RuleThen.TODAY) { copy(days = 2) }
        val serie = tarea("s", "Regar", "2026-12-20").copy(repeat = Repeat.WEEKLY, anchor = "2026-12-20", snoozeCount = 4)
        val d = AppData(tasks = listOf(serie, tarea("ayer", "Ayer", "2026-12-26"), tarea("hoy", "Hoy", "2026-12-27"), tarea("sin", "Sin fecha", null), tarea("ya", "Hecha", "2026-12-01").copy(done = true)))
        val n = Rules.plan(d, r, hoy, ahora).data.tasks
        assertEquals(listOf("2026-12-27", "2026-12-26", "2026-12-27", null, "2026-12-01"), n.map { it.due })
        assertEquals("2026-12-20", n.first().anchor); assertEquals(4, n.first().snoozeCount)
    }

    @Test fun prioridadSoloSube() {
        val d = AppData(tasks = listOf(tarea("a", "A", "2026-12-01"), tarea("b", "B", "2026-12-01").copy(priority = 2)))
        val p = Rules.plan(d, regla(RuleWhen.LATE, RuleThen.PRIORITY) { copy(priority = 1) }, hoy, ahora)
        assertEquals(listOf(1, 2), p.data.tasks.map { it.priority }); assertEquals(1, p.steps.size)
    }

    @Test fun notasEtiquetaYCarpetaSinQuitarLoDeLaPersona() {
        val notas = listOf(Note("a", "Receta de pan", "", createdAt = ahora, updatedAt = 5, tags = listOf("casa")), Note("b", "Otra", "receta", createdAt = ahora, updatedAt = 5, folder = "Mía"), Note("v", "Receta vieja", "", createdAt = 1, updatedAt = 5))
        val d = AppData(notes = notas)
        val e = Rules.plan(d, regla(RuleWhen.NOTE, RuleThen.TAG) { copy(text = "receta", what = "#Cocina", since = ahora - 1) }, hoy, ahora).data.notes
        assertEquals(listOf(listOf("casa", "Cocina"), listOf("Cocina"), emptyList()), e.map { it.tags })
        assertTrue(e.all { it.updatedAt == 5L })
        val c = Rules.plan(d, regla(RuleWhen.NOTE, RuleThen.FOLDER) { copy(text = "receta", what = "Cocina", since = ahora - 1) }, hoy, ahora).data.notes
        assertEquals(listOf("Cocina", "Mía", ""), c.map { it.folder })
    }

    // ── Topes, repeticiones y bucles ──

    @Test fun elTopeDejaElRestoParaLasSiguientes() {
        val r = regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30, max = 5) }
        var d = AppData(docs = (1..12).map { doc("d$it", "Doc $it", "2027-01-10") }, ownRules = listOf(r))
        assertEquals(7, Rules.plan(d, r, hoy, ahora).left)
        for (n in listOf(5, 10, 12, 12)) { d = Rules.run(d, hoy, ahora); assertEquals(n, d.tasks.size) }
        assertEquals(12, d.tasks.map { it.id }.distinct().size); assertEquals(3, d.ruleRuns.size)
    }

    @Test fun sinNadaNuevoNoEscribeNada() {
        val d = AppData(docs = listOf(doc("a", "DNI", "2027-01-01")), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) }))
        val uno = Rules.run(d, hoy, ahora)
        assertTrue(Rules.run(uno, hoy, ahora + dia) === uno)
    }

    @Test fun loBorradoPorLaPersonaNoVuelveAunqueLaReglaPierdaLaMemoria() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01")), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) })) }
        assertEquals(1, s.runRules(hoy, ahora))
        s.deleteTask(s.data.value.tasks.single().id)
        assertEquals(0, s.runRules(hoy, ahora)); assertTrue(s.data.value.tasks.isEmpty())
        // Una copia antigua, con la regla sin su lista de atendidos.
        s.pon { d -> d.copy(ownRules = d.ownRules.map { it.copy(done = emptyList()) }) }
        assertEquals(0, s.runRules(hoy, ahora)); assertTrue(s.data.value.tasks.isEmpty())
    }

    @Test fun laMemoriaNoCreceConLoQueYaNoCumple() {
        val r = regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) }
        val d = Rules.run(AppData(docs = listOf(doc("a", "DNI", "2027-01-01")), ownRules = listOf(r)), hoy, ahora)
        assertEquals(1, d.ownRules.single().done.size)
        // Renovado: la fecha nueva queda lejos y se olvida la vieja.
        val e = Rules.run(d.copy(docs = listOf(doc("a", "DNI", "2036-01-01"))), hoy, ahora)
        assertTrue(e.ownRules.single().done.isEmpty()); assertEquals(1, e.tasks.size)
    }

    @Test fun elHistorialTieneTope() {
        var d = AppData(ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30, max = 1) }), docs = (1..50).map { doc("d$it", "Doc $it", "2027-01-10") })
        repeat(50) { d = Rules.run(d, hoy, ahora + it) }
        assertEquals(50, d.tasks.size); assertEquals(Rules.MAX_RUNS, d.ruleRuns.size)
    }

    // ── Encender, apagar y pausar ──

    @Test fun loQuePasoAntesDeEncenderNoCuenta() {
        val s = Store()
        s.pon { it.copy(movements = listOf(gasto("viejo", 50_000, creado = ahora - 5)), records = listOf(producto("l", "Leche", acabado = "2026-12-27"))) }
        assertNotNull(s.saveRule(regla(RuleWhen.EXPENSE, RuleThen.TASK, ""), hoy, ahora))
        assertNotNull(s.saveRule(regla(RuleWhen.PANTRY_DONE, RuleThen.SHOP, ""), hoy, ahora))
        assertEquals(0, s.runRules(hoy, ahora + 1))
        s.pon { it.copy(movements = it.movements + gasto("nuevo", 700, creado = ahora + 5), records = it.records + producto("p", "Pan", acabado = "2026-12-27")) }
        assertEquals(2, s.runRules(hoy, ahora + 10))
        assertEquals("Pan", s.data.value.shopping.single().title)
    }

    @Test fun apagadaYEnPausaNoHacenNadaNiSePonenAlDia() {
        val s = Store()
        val id = s.saveRule(regla(RuleWhen.EXPENSE, RuleThen.TASK, ""), hoy, ahora)!!
        s.setRuleOn(id, false)
        s.pon { it.copy(movements = listOf(gasto("m1", 100, creado = ahora + 5))) }
        assertEquals(0, s.runRules(hoy, ahora + 6))
        s.setRuleOn(id, true, hoy, ahora + 10)
        assertEquals(0, s.runRules(hoy, ahora + 11))
        s.pauseRules(true)
        s.pon { it.copy(movements = it.movements + gasto("m2", 100, creado = ahora + 15)) }
        assertEquals(0, s.runRules(hoy, ahora + 16))
        s.pauseRules(false, hoy, ahora + 20)
        assertEquals(0, s.runRules(hoy, ahora + 21))
        s.pon { it.copy(movements = it.movements + gasto("m3", 100, creado = ahora + 25)) }
        assertEquals(1, s.runRules(hoy, ahora + 26))
    }

    @Test fun cambiarSoloElTextoDeLaTareaNoRepiteLoHecho() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01"))) }
        val id = s.saveRule(regla(RuleWhen.DOC, RuleThen.TASK, "") { copy(days = 30) }, hoy, ahora)!!
        assertEquals(1, s.runRules(hoy, ahora))
        s.setRuleOn(id, false)
        s.saveRule(s.data.value.ownRules.single().copy(what = "Pedir cita: {nombre}"), hoy, ahora + 5)
        assertFalse(s.data.value.ownRules.single().on, "Cambiar una regla apagada no la enciende")
        s.setRuleOn(id, true, hoy, ahora + 6)
        assertEquals(0, s.runRules(hoy, ahora + 7)); assertEquals(1, s.data.value.tasks.size)
    }

    // ── Deshacer ──

    @Test fun deshacerDejaTodoComoEstabaYNoLoVuelveAHacer() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01")), tasks = listOf(tarea("t", "Llamar", "2026-12-01")), notes = listOf(Note("n", "Receta", "", createdAt = ahora, updatedAt = 1)),
            ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) }, regla(RuleWhen.LATE, RuleThen.TODAY, "r2"), regla(RuleWhen.NOTE, RuleThen.TAG, "r3") { copy(what = "Cocina", since = ahora - 1) })) }
        val antes = s.data.value
        assertEquals(3, s.runRules(hoy, ahora))
        s.data.value.ruleRuns.map { it.id }.forEach { assertEquals(1, s.undoRun(it)) }
        assertEquals(antes.tasks, s.data.value.tasks); assertEquals(antes.notes, s.data.value.notes); assertTrue(s.data.value.trash.isEmpty())
        assertEquals(0, s.runRules(hoy, ahora + 1)); assertEquals(antes.tasks, s.data.value.tasks)
        // Dos veces no hace nada, y sigue igual al volver a abrir.
        assertEquals(0, s.undoRun(s.data.value.ruleRuns.first().id))
        assertTrue(Store().data.value.ruleRuns.all { it.undoneAt > 0 })
    }

    @Test fun deshacerRespetaLoCambiadoDespues() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01"), doc("b", "Carné", "2027-01-02")), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) })) }
        s.runRules(hoy, ahora)
        val tocada = s.data.value.tasks.first()
        s.saveTask(tocada.copy(notes = "Cita a las 10"))
        val run = s.data.value.ruleRuns.single().id
        assertEquals(1, s.undoRun(run))
        assertEquals(tocada.id, s.data.value.tasks.single().id); assertEquals("Cita a las 10", s.data.value.tasks.single().notes)
        assertEquals(1, s.data.value.ruleRuns.single().undone)
    }

    @Test fun deshacerPasarAHoyNoSeVuelveAHacerSoloAunqueSeHayaVueltoALaApp() {
        val s = Store()
        s.pon { it.copy(tasks = listOf(tarea("t", "Llamar", "2026-12-26")), ownRules = listOf(regla(RuleWhen.LATE, RuleThen.TODAY))) }
        assertEquals(1, s.runRules(hoy, ahora)); assertEquals(0, s.runRules(hoy, ahora + 1))
        assertEquals(1, s.undoRun(s.data.value.ruleRuns.single().id))
        assertEquals(0, s.runRules(hoy, ahora + 2)); assertEquals("2026-12-26", s.data.value.tasks.single().due)
        // También si la persona la mueve y la devuelve a mano; con otra fecha atrasada, sí cuenta.
        s.moveTask("t", "2026-12-30"); s.runRules(hoy, ahora + 3); s.pon { d -> d.copy(tasks = d.tasks.map { it.copy(due = "2026-12-26") }) }
        assertEquals(0, s.runRules(hoy, ahora + 4))
        s.pon { d -> d.copy(tasks = d.tasks.map { it.copy(due = "2026-12-25") }) }
        assertEquals(1, s.runRules(hoy, ahora + 5))
    }

    @Test fun deshacerPasarAHoyTampocoSeRepiteConMuchoAtraso() {
        val s = Store()
        s.pon { it.copy(tasks = listOf(tarea("t", "Llamar", "2026-11-10")), ownRules = listOf(regla(RuleWhen.LATE, RuleThen.TODAY))) }
        assertEquals(1, s.runRules(hoy, ahora)); assertEquals(0, s.runRules(hoy, ahora + 1))
        assertEquals(1, s.undoRun(s.data.value.ruleRuns.single().id))
        assertEquals(0, s.runRules(hoy, ahora + 2)); assertEquals(0, s.runRules(hoy, ahora + 3)); assertEquals("2026-11-10", s.data.value.tasks.single().due)
        // Tampoco si se marca hecha por error y se desmarca después.
        fun hecha(v: Boolean) = s.pon { d -> d.copy(tasks = d.tasks.map { it.copy(done = v) }) }
        hecha(true); s.runRules(hoy, ahora + 4); hecha(false); assertEquals(0, s.runRules(hoy, ahora + 5))
        s.deleteTask("t"); s.purgeTrashed(s.data.value.trash.single().id); s.runRules(hoy, ahora + 6); assertTrue(s.data.value.ownRules.single().done.isEmpty())
    }

    @Test fun pasarPorLaPapeleraNoHaceRepetirLoDeshecho() {
        val s = Store()
        s.pon { it.copy(notes = listOf(Note("n", "Receta", "", createdAt = ahora, updatedAt = 1)), tasks = listOf(tarea("t", "Llamar", "2026-11-10")),
            ownRules = listOf(regla(RuleWhen.NOTE, RuleThen.FOLDER) { copy(what = "Ideas", since = ahora - 1) }, regla(RuleWhen.LATE, RuleThen.PRIORITY, "r2"))) }
        assertEquals(2, s.runRules(hoy, ahora)); s.data.value.ruleRuns.map { it.id }.forEach { assertEquals(1, s.undoRun(it)) }
        s.deleteNote("n"); s.deleteTask("t"); assertEquals(0, s.runRules(hoy, ahora + 1))
        s.data.value.trash.map { it.id }.forEach { assertTrue(s.restoreTrashed(it)) }
        assertEquals(0, s.runRules(hoy, ahora + 2)); assertEquals("", s.data.value.notes.single().folder); assertEquals(0, s.data.value.tasks.single().priority)
        // Borrado del todo, se olvida.
        s.deleteNote("n"); s.purgeTrashed(s.data.value.trash.single().id); s.runRules(hoy, ahora + 3); assertTrue(s.data.value.ownRules.first().done.isEmpty())
    }

    @Test fun laPausaNoOlvidaLoQueEstaEnLaPapelera() {
        val s = Store(); val id = s.saveRec(Rec("", "pantry", "Leche"))
        s.pon { it.copy(ownRules = listOf(regla(RuleWhen.PANTRY_DONE, RuleThen.SHOP) { copy(since = ahora - 1) })) }
        s.pon { d -> d.copy(records = d.records.map { it.copy(done = true, doneAt = Format.dayOf(ahora)) }) }
        assertEquals(1, s.runRules(hoy, ahora)); assertEquals(1, s.undoRun(s.data.value.ruleRuns.single().id))
        s.deleteRec(id); assertTrue(s.data.value.records.isEmpty())
        s.pauseRules(true, hoy, ahora + 1); s.pauseRules(false, hoy, ahora + 2)
        assertTrue(s.restoreTrashed(s.data.value.trash.single().id)); assertEquals(0, s.runRules(hoy, ahora + 3)); assertTrue(s.data.value.shopping.isEmpty())
    }

    @Test fun conUnBuzonPreparadoElTopeEsUnoPorVisita() {
        val s = Store(); val antes = AppleReminders.access; val quitar = RuleHooks.install()
        try {
            AppleReminders.access = CalAccess.GRANTED
            s.pon { it.copy(reminderListIds = mapOf(Inboxes.bandeja.key to "l1"), tasks = (1..5).map { n -> tarea("t$n", "Tarea $n", "2026-12-01") }, ownRules = listOf(regla(RuleWhen.LATE, RuleThen.TODAY) { copy(max = 1) })) }
            fun hechos() = s.data.value.ruleRuns.sumOf { it.steps.size }
            AppTriggers.fire(s, AppTrigger.OPEN); AppTriggers.afterInbox!!(s); assertEquals(1, hechos())
            AppTriggers.fire(s, AppTrigger.FOREGROUND); assertEquals(2, hechos())
            // Con sitio de sobra, la segunda pasada sigue y el aviso dice el total.
            s.pon { d -> d.copy(ownRules = d.ownRules.map { it.copy(max = 5) }) }; AppTriggers.afterInbox!!(s); assertEquals(5, hechos())
            assertTrue("4 cambios" in UndoCenter.notice.value!!.text, UndoCenter.notice.value!!.text)
        } finally { AppleReminders.access = antes; quitar() }
    }

    @Test fun deshacerNoQuitaLoEnlazadoNiLoPuestoEnUnaPagina() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01"), doc("b", "Carné", "2027-01-02"), doc("c", "Título", "2027-01-03")), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) })) }
        s.runRules(hoy, ahora)
        val (a, b, c) = s.data.value.tasks.map { it.id }
        s.pon { it.copy(links = listOf(DataLink("doc:a", "${DataSearch.Target.TASK}:$a")), pages = listOf(OwnPage("p", "Papeles", listOf(PageBlock("x", Pages.REF, ref = "${DataSearch.Target.TASK}:$b"))))) }
        assertEquals(1, s.undoRun(s.data.value.ruleRuns.single().id))
        assertEquals(listOf(a, b), s.data.value.tasks.map { it.id }); assertTrue(c.isNotBlank())
    }

    // ── Copias ──

    @Test fun lasReglasDeUnaCopiaLleganApagadasSiAquiYaHayDatos() {
        val s = Store()
        s.pon { it.copy(tasks = listOf(tarea("t", "Llamar", "2026-12-01")), ownRules = listOf(regla(RuleWhen.LATE, RuleThen.TODAY))) }
        val copia = s.exportJson()
        s.deleteRule("r1")
        val dicho = s.restoreIPhone(copia)
        assertTrue("1 regla llega apagada" in dicho, dicho)
        val r = s.data.value.ownRules.single()
        assertTrue(!r.on && r.fromBackup); assertEquals(0, s.runRules(hoy, ahora))
        s.setRuleOn("r1", true, hoy, ahora); assertFalse(s.data.value.ownRules.single().fromBackup); assertEquals(1, s.runRules(hoy, ahora + 1))
        // La que ya estaba aquí no cambia; en un iPhone vacío, todo vuelve como estaba.
        s.restoreIPhone(copia); assertTrue(s.data.value.ownRules.single().on)
        limpio(); val nuevo = Store(); nuevo.restoreIPhone(copia); assertTrue(nuevo.data.value.ownRules.single().on)
    }

    @Test fun unaCopiaEnPausaNoPausaLasReglasDeAquiYSeSumaLoAtendido() {
        val s = Store()
        s.pon { it.copy(notes = listOf(Note("n", "Receta", "", createdAt = ahora, updatedAt = 1)), ownRules = listOf(regla(RuleWhen.NOTE, RuleThen.TAG) { copy(what = "x", since = ahora - 1) })) }
        s.runRules(hoy, ahora); s.undoRun(s.data.value.ruleRuns.single().id); s.pauseRules(true, hoy, ahora - 1)
        val copia = s.exportJson()
        // Aquí la nota ya no está ni en la papelera, y la regla la ha olvidado.
        s.pauseRules(false, hoy, ahora - 1); s.deleteNote("n"); s.purgeTrashed(s.data.value.trash.single().id); s.runRules(hoy, ahora + 1)
        assertTrue(s.data.value.ownRules.single().done.isEmpty())
        s.restoreIPhone(copia)
        assertFalse(s.data.value.rulesPaused); assertEquals("n", s.data.value.notes.single().id)
        assertEquals(0, s.runRules(hoy, ahora + 2)); assertTrue(s.data.value.notes.single().tags.isEmpty())
        // Sin reglas aquí, la pausa de la copia sí vale.
        limpio(); val nuevo = Store(); nuevo.restoreIPhone(copia); assertTrue(nuevo.data.value.rulesPaused)
    }

    @Test fun alJuntarHistorialesQuedaLoMasReciente() {
        fun run(id: String, at: Long) = RuleRun(id, at, "r", "Regla", listOf("mind.notes"), listOf("x"), listOf(RuleStep("etiqueta", "n", after = "x")))
        val aqui = AppData(ruleRuns = (1..40).map { run("aqui$it", 10_000L + it) }); val copia = AppData(ruleRuns = (1..40).map { run("copia$it", it.toLong()) })
        assertEquals(aqui.ruleRuns, BackupMerge.fill(aqui, copia).data.ruleRuns)
    }

    // ── Privacidad y seguridad ──

    @Test fun loBorradoDefinitivamenteTampocoSeQuedaEnElHistorial() {
        val s = Store()
        s.pon { it.copy(notes = listOf(Note("n1", "Secreto ficticio", "", createdAt = ahora, updatedAt = 1), Note("n2", "Otra", "", createdAt = ahora, updatedAt = 1)),
            ownRules = listOf(regla(RuleWhen.NOTE, RuleThen.TAG) { copy(what = "x", since = ahora - 1) }, regla(RuleWhen.NOTE, RuleThen.TASK, "r2") { copy(since = ahora - 1) })) }
        assertEquals(4, s.runRules(hoy, ahora))
        s.deleteNote("n1")
        assertTrue(s.data.value.ruleRuns.any { r -> r.lines.any { "Secreto" in it } }, "En la papelera todavía se puede recuperar")
        s.purgeTrashed(s.data.value.trash.single().id)
        assertEquals(2, s.data.value.ruleRuns.size)
        s.data.value.ruleRuns.forEach { r -> assertEquals(1, r.lines.size); assertEquals(1, r.steps.size); assertFalse("Secreto" in r.toString(), r.toString()) }
        s.clearRuleRuns(); assertTrue(s.data.value.ruleRuns.isEmpty()); assertEquals(2, s.data.value.tasks.size)
        assertEquals(0, s.runRules(hoy, ahora + 1), "Vaciar el historial no hace repetir")
    }

    @Test fun alProtegerDespuesSeDiceLoQueSigueALaVista() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01")), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) })) }
        s.runRules(hoy, ahora); assertEquals(0, Rules.shownOutside(s.data.value))
        s.setNodeLocked("files.documents", true); assertEquals(1, Rules.shownOutside(s.data.value))
        s.deleteRule("r1"); s.clearRuleRuns(); assertEquals(1, Rules.shownOutside(s.data.value), "Aunque ya no queden ni la regla ni el historial")
        s.setNodeLocked("agenda.reminders", true); assertEquals(0, Rules.shownOutside(s.data.value))
    }

    @Test fun siElArchivoNoSeBorraVuelvenElDocumentoYSuHistorial() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01")), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) })) }
        s.runRules(hoy, ahora); val antes = s.data.value.ruleRuns
        try { Device.failDelete = true; assertFalse(s.deleteDoc("a")) } finally { Device.failDelete = false }
        assertEquals(antes, s.data.value.ruleRuns); assertEquals("a", s.data.value.docs.single().id)
        assertTrue(s.deleteDoc("a")); assertTrue(s.data.value.ruleRuns.isEmpty())
    }

    @Test fun trasDeshacerUnaParteElHistorialNoDiceQueSeDeshizoLoQueSigue() {
        val s = Store()
        s.pon { it.copy(notes = listOf(Note("a", "Una", "", createdAt = ahora, updatedAt = 1), Note("b", "Dos", "", createdAt = ahora, updatedAt = 1)), ownRules = listOf(regla(RuleWhen.NOTE, RuleThen.TASK) { copy(since = ahora - 1) })) }
        assertEquals(2, s.runRules(hoy, ahora))
        s.saveTask(s.data.value.tasks.last().copy(notes = "Mía")); assertEquals(1, s.undoRun(s.data.value.ruleRuns.single().id))
        s.deleteNote("a"); s.purgeTrashed(s.data.value.trash.single().id)
        val r = s.data.value.ruleRuns.single(); assertEquals(1, r.steps.size); assertEquals(0, r.undone)
    }

    @Test fun alQuitarLaProteccionNoSePoneAlDia() {
        val s = Store(); val ya = Store.now()
        s.pon { it.copy(lockedNodes = listOf("finance.main"), movements = listOf(gasto("m", 100, creado = ya - 5, fecha = Format.today().toString())), ownRules = listOf(regla(RuleWhen.EXPENSE, RuleThen.TASK) { copy(since = ya - dia) })) }
        s.setNodeLocked("finance.main", false)
        assertEquals(0, s.runRules())
    }

    @Test fun conUnaSeccionProtegidaNoSaleNiUnNombre() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "Informe privado", "2027-01-01")), lockedNodes = listOf("files.documents"), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) })) }
        assertEquals(0, s.runRules(hoy, ahora))
        // Aunque se acabe de abrir con Face ID: la tarea se quedaría a la vista después.
        NodeLock.unlock("files.documents")
        assertEquals(0, s.runRules(hoy, ahora)); assertTrue(s.data.value.tasks.isEmpty()); assertTrue(s.data.value.ruleRuns.isEmpty())
    }

    @Test fun siNoSePuedeGuardarNoCambiaNada() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01")), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) })) }
        val antes = s.data.value
        LocalFiles.failWrites = true
        assertEquals(0, s.runRules(hoy, ahora)); assertEquals(antes, s.data.value)
        LocalFiles.failWrites = false
        assertEquals(1, s.runRules(hoy, ahora))
        LocalFiles.failWrites = true
        assertNull(s.undoRun(s.data.value.ruleRuns.single().id)); assertEquals(1, s.data.value.tasks.size)
        assertNull(s.saveRule(regla(RuleWhen.LATE, RuleThen.TODAY, "")))
    }

    @Test fun nuncaBorraNiTocaElDinero() {
        val d = AppData(movements = listOf(gasto("m", 50_000)), docs = listOf(doc("a", "DNI", "2027-01-01")), records = listOf(producto("l", "Leche", "2026-12-28"), producto("p", "Pan", acabado = "2026-12-27")),
            tasks = listOf(tarea("t", "Llamar", "2026-12-01")), notes = listOf(Note("n", "Nota", "", createdAt = ahora, updatedAt = 1)),
            ownRules = RuleWhen.entries.flatMap { w -> w.thens.map { t -> regla(w, t, "${w.code}-${t.code}") { copy(what = what.ifBlank { "algo" }, days = 30, since = ahora - 1) } } }.take(Rules.MAX_RULES))
        val e = Rules.run(d, hoy, ahora)
        assertTrue(e.ruleRuns.size >= 10)
        assertEquals(d.movements, e.movements); assertEquals(d.docs, e.docs); assertEquals(d.records, e.records); assertEquals(d.trash, e.trash)
        assertTrue(e.tasks.map { it.id }.containsAll(d.tasks.map { it.id })); assertEquals(d.notes.map { it.id }, e.notes.map { it.id })
    }

    @Test fun unaReglaDeOtraVersionNoHaceNadaYSeConserva() {
        val s = Store()
        s.pon { it.copy(ownRules = listOf(OwnRule("x", whenCode = "luna-llena", thenCode = "aullar"))) }
        assertEquals(0, s.runRules(hoy, ahora)); assertNotNull(Rules.problem(s.data.value.ownRules.single())); assertEquals(1, Store().data.value.ownRules.size)
    }

    @Test fun textosQueFaltanNoSeGuardan() {
        assertNotNull(Rules.problem(regla(RuleWhen.NOTE, RuleThen.TAG)))
        assertNotNull(Rules.problem(regla(RuleWhen.EXPENSE, RuleThen.SHOP)))
        assertNull(Store().saveRule(regla(RuleWhen.NOTE, RuleThen.TAG, "")))
        Rules.samples.forEach { assertNull(Rules.problem(it), it.id); assertFalse('{' in Rules.sentence(it), Rules.sentence(it)) }
    }

    // ── Con el resto de la app ──

    @Test fun seMiranAlAbrirYAlVolverPeroNoConLaAppCerrada() {
        val s = Store()
        val quitar = RuleHooks.install()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", Format.today().toString())), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK))) }
        AppTriggers.fire(s, AppTrigger.BACKGROUND); AppTriggers.fire(s, AppTrigger.REMINDERS_CHANGED)
        assertTrue(s.data.value.tasks.isEmpty())
        AppTriggers.fire(s, AppTrigger.FOREGROUND)
        assertEquals("Renovar DNI", s.data.value.tasks.single().title)
        val aviso = UndoCenter.notice.value!!.text
        assertTrue("1 cambio" in aviso && "DNI" !in aviso, aviso)
        quitar()
    }

    @Test fun losGastosDelBuzonCuentanEnLaMismaVuelta() {
        val s = Store(); val quitar = RuleHooks.install()
        s.pon { it.copy(ownRules = listOf(regla(RuleWhen.EXPENSE, RuleThen.TASK) { copy(since = 1) })) }
        AppTriggers.fire(s, AppTrigger.FOREGROUND); assertTrue(s.data.value.tasks.isEmpty())
        // Lo que hace el buzón al contestar.
        s.addMovement(500, false, "Comida", "Café ficticio", Format.today().toString()); AppTriggers.afterInbox!!(s)
        assertEquals(1, s.data.value.tasks.size)
        quitar(); assertNull(AppTriggers.afterInbox)
    }

    @Test fun lasReglasSeMiranCuandoTerminaElBuzonAunqueEsaVueltaNoGuardeNada() {
        val s = Store(); var n = 0
        val antes = AppleReminders.access
        try {
            AppleReminders.access = CalAccess.GRANTED; s.pon { it.copy(reminderListIds = mapOf(Inboxes.bandeja.key to "l1")) }
            AppTriggers.afterInbox = { n++ }
            AppTriggers.fire(s, AppTrigger.REMINDERS_CHANGED); assertEquals(0, n)
            AppTriggers.fire(s, AppTrigger.FOREGROUND); assertEquals(1, n)
        } finally { AppleReminders.access = antes }
    }

    @Test fun conMilesDeDatosNoSeAtasca() {
        val r = regla(RuleWhen.EXPENSE, RuleThen.SHOP) { copy(what = "{nombre}", since = 1) }
        val d = AppData(movements = (1..5000).map { gasto("m$it", 100, comercio = "Tienda $it") }, shopping = (1..500).map { ShoppingItem("s$it", "Cosa $it") },
            tasks = (1..2000).map { tarea("t$it", "Tarea $it", "2026-12-01") }, ownRules = listOf(r, regla(RuleWhen.LATE, RuleThen.TODAY, "r2")))
        val t = System.nanoTime(); val e = Rules.run(d, hoy, ahora); val ms = (System.nanoTime() - t) / 1_000_000
        assertEquals(510, e.shopping.size); assertEquals(2, e.ruleRuns.size)
        assertTrue(ms < 3000, "Tarda $ms ms"); println("Reglas con 5000 gastos y 2000 tareas: $ms ms")
    }

    @Test fun noQuitaElDeshacerDeLaPersona() {
        val s = Store(); val quitar = RuleHooks.install()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", Format.today().toString())), notes = listOf(Note("n", "Nota", "", createdAt = 1, updatedAt = 1)), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK))) }
        s.deleteNote("n")
        AppTriggers.fire(s, AppTrigger.FOREGROUND)
        assertEquals(1, s.data.value.tasks.size)
        assertNotNull(UndoCenter.last); assertNotNull(UndoCenter.notice.value?.undo)
        quitar()
    }

    @Test fun vanEnLaCopiaYNoSeDuplicanAlRestaurar() {
        val s = Store()
        s.pon { it.copy(docs = listOf(doc("a", "DNI", "2027-01-01")), ownRules = listOf(regla(RuleWhen.DOC, RuleThen.TASK) { copy(days = 30) })) }
        s.runRules(hoy, ahora)
        val copia = s.exportJson()
        s.restoreIPhone(copia)
        assertEquals(1, s.data.value.ownRules.size); assertEquals(1, s.data.value.ruleRuns.size)
        assertEquals(0, s.runRules(hoy, ahora)); assertEquals(1, s.data.value.tasks.size)
    }
}
