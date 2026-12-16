package com.allthis.ios

import com.allthis.ios.data.AlarmDoor
import com.allthis.ios.data.AlarmLedger
import com.allthis.ios.data.AlarmSpec
import com.allthis.ios.data.LiveAlarm
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Alarmas de verdad (16-dic): la que suena no se calla sola y nunca hay dos del mismo aviso a la misma hora. */
class AlarmasRegistroTest {
    /** iOS de mentira: lo que tiene puesto, lo que suena, y sus fallos. */
    private class Puerta : AlarmDoor {
        class Puesta(val id: String, val title: String, val at: Long)
        val puestas = linkedMapOf<String, Puesta>()
        val suenan = mutableSetOf<String>()
        var registro = mapOf<String, String>()
        val quitadas = mutableListOf<String>()
        var ahora = 1_000L
        var listaFalla = false; var cancelarFalla = false; var ponerFalla = false; var ponerFallaPeroQueda = false
        var permiso = true
        private var n = 0
        override fun current() = if (listaFalla) null else puestas.values.map { LiveAlarm(it.id, it.id in suenan) }
        override fun allowed() = permiso
        override fun cancel(id: String): Boolean { if (cancelarFalla || id !in puestas) return false; puestas.remove(id); suenan.remove(id); quitadas += id; return true }
        override fun freshId() = "U${++n}"
        override fun now() = ahora
        override fun readRegistry() = registro
        override fun writeRegistry(registry: Map<String, String>) { registro = registry }
        override fun schedule(id: String, title: String, epochSeconds: Long, done: (String?) -> Unit) {
            // Antes de ponerla ya está apuntada.
            assertTrue(registro.values.any { it.startsWith("$id|") })
            if (ponerFalla) return done("no")
            puestas[id] = Puesta(id, title, epochSeconds)
            done(if (ponerFallaPeroQueda) "raro" else null)
        }
        fun pide(vararg a: AlarmSpec): List<String> {
            var r: List<String>? = null
            AlarmLedger.sync(this, a.toList()) { r = it }
            // Nunca queda una puesta sin apuntar, ni dos iguales a la misma hora.
            assertTrue(puestas.keys.all { id -> registro.values.any { it.startsWith("$id|") } }, "sin apuntar: $puestas / $registro")
            assertEquals(puestas.size, puestas.values.map { it.at to it.title }.toSet().size, "duplicadas")
            return r!!
        }
        fun horas() = puestas.values.map { it.at }.sorted()
        fun empiezaASonar() { suenan += puestas.values.filter { it.at <= ahora }.map { it.id } }
    }

    private fun a(key: String, at: Long, title: String = key) = AlarmSpec(key, title, at)

    @Test fun poneConservaYQuita() {
        val p = Puerta()
        assertEquals(listOf("a", "b"), p.pide(a("a", 2_000), a("b", 3_000)))
        assertEquals(listOf("a", "b"), p.pide(a("a", 2_000), a("b", 3_000))); assertTrue(p.quitadas.isEmpty(), "sin cambios no se toca nada")
        assertEquals(listOf("a"), p.pide(a("a", 2_500))); assertEquals(listOf(2_500L), p.horas())
        assertEquals(emptyList(), p.pide()); assertTrue(p.puestas.isEmpty() && p.registro.isEmpty())
    }

    @Test fun laQueSuenaNoSeCallaAlSalirDelPlan() {
        val p = Puerta(); p.pide(a("a", 2_000)); p.ahora = 2_100; p.empiezaASonar()
        p.pide()
        assertEquals(setOf("U1"), p.suenan); assertTrue(p.quitadas.isEmpty())
        // La persona la para: iOS ya no la tiene y se olvida.
        p.puestas.clear(); p.suenan.clear(); p.pide(); assertTrue(p.registro.isEmpty())
    }

    /** Revisión de Codex: con la lista de iOS fallando, «no sé cuáles suenan» se tomaba por «ninguna suena». */
    @Test fun siIosNoDiceCualesSuenanNoSeCancelaLaQueYaLlegoASuHora() {
        val p = Puerta(); p.pide(a("a", 2_000), a("b", 9_000)); p.ahora = 2_500; p.empiezaASonar(); p.listaFalla = true
        p.pide()
        assertEquals(setOf("U1"), p.suenan); assertTrue("U1" in p.puestas)
        // La que aún no ha llegado a su hora no puede estar sonando: esa sí se quita.
        assertEquals(listOf("U2"), p.quitadas)
        // Cuando iOS vuelve a contestar y ya no suena, se olvida.
        p.listaFalla = false; p.puestas.clear(); p.suenan.clear(); p.pide(); assertTrue(p.registro.isEmpty())
    }

    /** Revisión de Codex: el mismo aviso pasa a otra hora mientras suena la de antes. */
    @Test fun cambiarDeHoraMientrasSuenaNoLaCallaYNoDuplica() {
        for (sinLista in listOf(false, true)) {
            val p = Puerta(); p.pide(a("a", 2_000)); p.ahora = 2_100; p.empiezaASonar(); p.listaFalla = sinLista
            assertEquals(listOf("a"), p.pide(a("a", 5_000)), "sin lista: $sinLista")
            assertEquals(setOf("U1"), p.suenan); assertTrue(p.quitadas.isEmpty())
            repeat(3) { assertEquals(listOf("a"), p.pide(a("a", 5_000))) }
            assertEquals(listOf(2_000L, 5_000L), p.horas(), "la que suena y la siguiente, nada más")
            p.listaFalla = false; p.suenan.clear(); p.puestas.remove("U1"); p.pide(a("a", 5_000))
            assertEquals(1, p.registro.size); assertEquals(listOf(5_000L), p.horas())
        }
    }

    @Test fun justoALaHoraSeDaPorSonando() {
        val p = Puerta(); p.pide(a("a", 2_000)); p.ahora = 2_001 // iOS aún no dice que suena.
        p.pide(); assertTrue(p.quitadas.isEmpty())
        p.ahora = 2_000 + AlarmLedger.JUST_NOW; p.pide(); assertEquals(listOf("U1"), p.quitadas)
    }

    @Test fun sinListaNoSePoneDosVecesLaMisma() {
        val p = Puerta(); p.pide(a("a", 2_000)); p.listaFalla = true
        p.cancelarFalla = true; repeat(3) { assertEquals(listOf("a"), p.pide(a("a", 2_000))) }
        p.cancelarFalla = false; assertEquals(listOf("a"), p.pide(a("a", 2_000)))
        assertEquals(1, p.puestas.size)
    }

    @Test fun siNoSeDejaQuitar() {
        val p = Puerta(); p.pide(a("a", 2_000, "Pan")); p.cancelarFalla = true
        // Solo cambia el texto: suena una vez, con el de antes, y el texto se corrige cuando se deja.
        assertEquals(listOf("a"), p.pide(a("a", 2_000, "Pan y leche"))); assertEquals(1, p.puestas.size)
        // Cambia la hora: la nueva se pone y la vieja queda apuntada para quitarla después.
        assertEquals(listOf("a"), p.pide(a("a", 4_000, "Pan"))); assertEquals(listOf(2_000L, 4_000L), p.horas())
        // Vuelve a la hora de antes: se aprovecha la que seguía puesta.
        assertEquals(listOf("a"), p.pide(a("a", 2_000, "Pan"))); assertEquals(listOf(2_000L, 4_000L), p.horas())
        p.cancelarFalla = false
        assertEquals(listOf("a"), p.pide(a("a", 2_000, "Pan y leche")))
        assertEquals(listOf(2_000L), p.horas()); assertEquals("Pan y leche", p.puestas.values.single().title); assertEquals(1, p.registro.size)
    }

    @Test fun siNoSePuedePonerVaComoAvisoNormal() {
        val p = Puerta(); p.ponerFalla = true
        assertEquals(emptyList(), p.pide(a("a", 2_000))); assertTrue(p.registro.isEmpty())
        p.ponerFalla = false; p.ponerFallaPeroQueda = true
        assertEquals(listOf("a"), p.pide(a("a", 2_000)), "iOS dio error pero la tiene"); assertEquals(1, p.puestas.size)
    }

    @Test fun sinPermisoNoPoneNadaYConservaLaQueSuena() {
        val p = Puerta(); p.pide(a("a", 2_000)); p.ahora = 2_100; p.empiezaASonar(); p.permiso = false
        assertEquals(emptyList(), p.pide(a("b", 3_000))); assertEquals(setOf("U1"), p.puestas.keys.toSet())
    }

    /** Con fallos y cambios al azar: lo que suena no se corta, nada sin apuntar, nada repetido (lo comprueba [Puerta.pide]). */
    @Test fun conFallosAlAzar() {
        val azar = java.util.Random(16)
        repeat(400) {
            val p = Puerta()
            repeat(25) {
                p.ahora += azar.nextInt(400); p.empiezaASonar()
                p.listaFalla = azar.nextInt(4) == 0; p.cancelarFalla = azar.nextInt(4) == 0; p.ponerFalla = azar.nextInt(6) == 0
                val sonaban = p.suenan.toSet()
                p.pide(*(0..3).filter { azar.nextBoolean() }.map { k -> a("k$k", p.ahora + 1 + azar.nextInt(900)) }.toTypedArray())
                assertEquals(sonaban, p.suenan, "se calló una que sonaba")
                if (azar.nextInt(3) == 0) { p.suenan.toList().forEach { p.puestas.remove(it) }; p.suenan.clear() }
            }
            p.listaFalla = false; p.cancelarFalla = false; p.suenan.clear(); p.ahora += 10_000
            p.pide(); assertTrue(p.puestas.isEmpty() && p.registro.isEmpty(), "al final no queda nada suelto")
        }
    }

    /** Swift no puede volver a decidir por su cuenta: un solo sitio cancela y otro pone. */
    @Test fun swiftSoloObedece() {
        val f = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "iosApp/AllThis/AppleAlarms.swift") }.first { it.exists() }
        val t = f.readText()
        assertEquals(1, Regex("\\.cancel\\(id:").findAll(t).count()); assertEquals(1, Regex("\\.schedule\\(id:").findAll(t).count())
        assertTrue("AlarmLedger.shared.sync(" in t); assertFalse("?? []).filter" in t)
    }
}
