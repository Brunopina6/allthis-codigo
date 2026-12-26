package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.Biometrics
import com.allthis.ios.data.ClockEntry
import com.allthis.ios.data.Device
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.Format
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.QrItem
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.Rec
import com.allthis.ios.data.ShoppingItem
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.TaskItem
import com.allthis.ios.data.Time
import com.allthis.ios.data.TimerItem
import com.allthis.ios.data.UndoCenter
import com.allthis.ios.data.splitTask
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Herramientas, fichaje, compra y códigos no pierden lo escrito con un bloqueo, y no guardan contraseñas (26-dic). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, kotlin.time.ExperimentalTime::class)
class BloqueoHerramientasTest {
    private lateinit var dir: File
    @Before fun antes() { com.allthis.ios.data.Net.fake = { null }
        dir = kotlin.io.path.createTempDirectory("allthis-ios-herr").toFile(); System.setProperty("allthis.ios.dir", dir.path)
        UndoCenter.reset(); NodeLock.lockAll(); Biometrics.available = "Face ID"; Biometrics.succeed = true; Device.deleted.clear(); Device.created.clear(); Device.written.clear(); FileIo.fake.clear()
    }
    @After fun luego() { QrDevice.slow = null; QrDevice.toScan = null; com.allthis.ios.data.Net.fake = null; com.allthis.ios.data.PdfLock.passwordFor = null; UndoCenter.reset(); Biometrics.succeed = true; Ocr.release(); Ocr.hold = false; Ocr.answer = null; Device.slowPhoto = null; Device.photo = null; FileIo.slowPick = null; FileIo.beforeRead = null; FileIo.picked = emptyList(); FileIo.fake.clear() }
    private fun con(vararg r: Rec) = Store().also { s -> s.update { it.copy(animationsOn = false, hapticsOn = false, lockOn = true, lockAfterSeconds = 0, records = r.toList()) } }
    private fun en(s: Store, inicio: Screen, alto: Float = 6000f, prueba: SkikoComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(Size(390f, alto), Density(1f, 1f)) { setContent { AllThisIosApp(s, inicio) }; waitForIdle(); prueba() }
    private fun SkikoComposeUiTest.hay(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.dice(t: String) = onAllNodesWithText(t, substring = true).fetchSemanticsNodes().size
    private fun SkikoComposeUiTest.escrito(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun SkikoComposeUiTest.texto(tag: String) = onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private fun SkikoComposeUiTest.toca(tag: String) { onNodeWithTag(tag).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.pulsa(t: String) { onNodeWithText(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.vuelve() { onNodeWithContentDescription("Volver").performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.escribe(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> onNodeWithTag(tag).performTextReplacement(t); waitForIdle() }
    private fun SkikoComposeUiTest.siguen(vararg v: Pair<String, String>) = v.forEach { (tag, t) -> assertEquals(1, hay(tag), "no está $tag"); assertEquals(t, escrito(tag), tag) }
    private fun SkikoComposeUiTest.hasta(que: String, si: () -> Boolean) = runCatching { waitUntil(timeoutMillis = 10_000) { si() } }.getOrElse { throw AssertionError("no llega: $que") }.also { waitForIdle() }
    /** Se sale de AllThis, se bloquea, pasa [entre] y se vuelve a entrar con Face ID. */
    private fun SkikoComposeUiTest.sale(entre: () -> Unit = {}) {
        Biometrics.succeed = false; runOnIdle { Biometrics.background!!.invoke() }; waitForIdle(); assertEquals(1, hay("bloqueo")); entre(); waitForIdle()
        Biometrics.succeed = true; runOnIdle { Biometrics.foreground!!.invoke() }; waitForIdle(); assertEquals(0, hay("bloqueo"))
    }
    private fun ms(h: Int, min: Int = 0) = Time.millis(kotlinx.datetime.LocalDateTime(kotlinx.datetime.LocalDate(2026, 12, 1), kotlinx.datetime.LocalTime(h, min)))
    private fun SkikoComposeUiTest.abre(id: String) { runOnIdle { com.allthis.ios.data.IncomingLinks.handle("allthis://abrir?seccion=$id") }; waitForIdle() }

    // ───────────── Fichaje ─────────────

    @Test fun fichajeAMano() {
        val s = con()
        en(s, Screen.Clock) {
            pulsa("Añadir a mano"); escribe("entrada" to "08:15", "salida" to "16:45", "fichaje-parada" to "30", "fichaje-nota" to "Obra")
            sale(); siguen("entrada" to "08:15", "salida" to "16:45", "fichaje-parada" to "30", "fichaje-nota" to "Obra"); toca("guardar-fichaje")
            s.data.value.clock.single().let { assertEquals("08:15|16:45|30|Obra", "${Time.hhmm(it.start)}|${Time.hhmm(it.end!!)}|${it.pauseMinutes}|${it.note}") }
            // El siguiente empieza limpio.
            pulsa("Añadir a mano"); siguen("entrada" to "09:00", "fichaje-nota" to "")
        }
    }

    /** Se corrige la entrada y, con la app bloqueada, se ficha la salida con Atajos: guardar no la borra. */
    @Test fun corregirNoPisaLaSalida() {
        val s = con(); s.update { it.copy(clock = listOf(ClockEntry("a", ms(8)))) }
        en(s, Screen.Clock) {
            pulsa("08:00 – ahora"); escribe("entrada" to "07:30"); sale { s.update { d -> d.copy(clock = d.clock.map { it.copy(end = ms(15), pauseMinutes = 20) }) } }
            siguen("entrada" to "07:30", "salida" to "15:00", "fichaje-parada" to "20"); toca("guardar-fichaje"); assertEquals(ClockEntry("a", ms(7, 30), ms(15), 20), s.data.value.clock.single())
            // Si se borró en otro sitio, no se vuelve a crear.
            pulsa("07:30 – 15:00 · pausa 20 min"); s.update { it.copy(clock = emptyList()) }; waitForIdle(); assertEquals(1, dice("Esto ya no existe")); vuelve(); assertEquals(1, dice("Sin fichajes"))
            pulsa("Añadir a mano"); siguen("entrada" to "09:00")
        }
    }

    /** Se borra desde otra pantalla abierta encima: el siguiente fichaje no hereda lo escrito en él. */
    @Test fun elNuevoNoHeredaDelBorrado() {
        val s = con(); s.update { it.copy(clock = listOf(ClockEntry("a", ms(8), ms(15)))) }
        en(s, Screen.Clock) {
            pulsa("08:00 – 15:00"); escribe("entrada" to "07:30", "fichaje-nota" to "Obra"); abre("work.clock"); assertEquals(0, hay("entrada")); s.deleteClock("a"); waitForIdle(); vuelve(); assertEquals(1, dice("Esto ya no existe")); vuelve()
            pulsa("Añadir a mano"); siguen("entrada" to "09:00", "fichaje-nota" to "")
        }
    }

    /** Cerrar a mano con una pausa en curso la descuenta; cambiar solo la nota de un turno de más de un día no le quita horas. */
    @Test fun pausaYTurnoLargo() {
        val dia = 86_400_000L; val s = con(); s.update { it.copy(clock = listOf(ClockEntry("a", ms(8), pauseMinutes = 10, pauseFrom = ms(12)))) }
        en(s, Screen.Clock) {
            pulsa("08:00 – ahora · pausa 10 min"); assertEquals(0, hay("fichaje-cierra-pausa")); escribe("salida" to "15:00"); assertTrue("suma 180 min" in texto("fichaje-cierra-pausa")); escribe("entrada" to "13:00"); assertEquals(0, hay("fichaje-cierra-pausa")); escribe("entrada" to "08:00"); toca("guardar-fichaje"); assertEquals(ClockEntry("a", ms(8), ms(15), 190), s.data.value.clock.single())
            s.update { it.copy(clock = listOf(ClockEntry("b", ms(8) + 5_000, ms(9) + dia))) }; waitForIdle(); pulsa("08:00 – 09:00"); assertTrue("24 h 59 min" in texto("fichaje-otro-dia"), texto("fichaje-otro-dia")); escribe("fichaje-nota" to "Guardia"); toca("guardar-fichaje"); assertEquals(ClockEntry("b", ms(8) + 5_000, ms(9) + dia, note = "Guardia"), s.data.value.clock.single())
            pulsa("08:00 – 09:00 · Guardia"); escribe("entrada" to "07:30"); assertTrue("25 h 30 min" in texto("fichaje-otro-dia"), texto("fichaje-otro-dia")); escribe("entrada" to "08:00"); escribe("salida" to "09:30"); assertEquals(0, hay("fichaje-otro-dia")); toca("guardar-fichaje"); assertEquals(ms(8) to ms(9, 30), s.data.value.clock.single().let { it.start to it.end })
        }
    }

    /** Con la entrada a medio escribir y la salida puesta, la app se cerraba. */
    @Test fun entradaAMedias() {
        val s = con(); s.update { it.copy(clock = listOf(ClockEntry("a", ms(8), ms(15)))) }
        en(s, Screen.Clock) { pulsa("08:00 – 15:00"); escribe("entrada" to "8:"); assertEquals(1, hay("guardar-fichaje")); toca("guardar-fichaje"); assertEquals(ms(8), s.data.value.clock.single().start); escribe("entrada" to "8:30"); toca("guardar-fichaje"); assertEquals(ms(8, 30), s.data.value.clock.single().start) }
    }

    @Test fun jornadaAMedias() {
        val s = con()
        en(s, Screen.Clock) { escribe("jornada" to "37,"); sale(); siguen("jornada" to "37,"); escribe("jornada" to ""); sale(); siguen("jornada" to ""); assertEquals(37.0, s.data.value.weeklyHours) }
    }

    // ───────────── Calculadoras y temporizadores ─────────────

    @Test fun calculadoraDeTrayecto() {
        val campos = arrayOf("km" to "120", "consumo" to "7", "precio" to "1,6", "trayecto-personas" to "3", "trayecto-peajes" to "12", "deposito" to "45", "nivel" to "10", "desvio-litros" to "33", "desvio-cerca" to "1,7", "desvio-lejos" to "1,5", "desvio-km" to "9",
            "bateria" to "52", "carga-desde" to "15", "carga-hasta" to "90", "precio-kwh" to "0,4", "cargador-kw" to "22", "coche-kw" to "11")
        en(con(), Screen.TripCalc) { escribe(*campos); onNode(isToggleable() and hasAnyAncestor(hasTestTag("ida-vuelta"))).performClick(); waitForIdle(); val antes = dice("Por persona:"); sale(); siguen(*campos); assertEquals(1, antes); assertEquals(1, dice("Por persona: 16,96 €")) }
    }

    /** Con un vehículo elegido, su consumo y de dónde sale el precio. */
    @Test fun trayectoConVehiculo() {
        val s = con(Rec("v", "vehicle", "Coche", extra = mapOf(com.allthis.ios.data.GarageMore.KEY_CONS to "5.8")), Rec("f", "refuel", "Repostaje", date = "2026-12-01", amountCents = 6000, number = 40.0, person = "Coche"))
        en(s, Screen.TripCalc) { pulsa("Coche"); val pista = dice("Precio del último repostaje"); sale(); assertEquals(1, pista); assertEquals(1, dice("Precio del último repostaje")); siguen("precio" to "1,5", "consumo" to "5,8"); assertEquals(1, onAllNodes(androidx.compose.ui.test.isSelected() and androidx.compose.ui.test.hasText("Coche")).fetchSemanticsNodes().size) }
    }

    /** Cada calculadora conserva lo suyo, también al mirar otra. */
    @Test fun calculadoras() {
        en(con(), Screen.Calc) {
            escribe("operacion" to "12*3"); pulsa("Científica"); toca("grados"); sale(); siguen("operacion" to "12*3"); assertEquals(1, dice("Radianes"))
            pulsa("Porcentajes"); escribe("porcentaje" to "10", "cantidad" to "50", "antes" to "4", "ahora" to "5"); sale(); siguen("porcentaje" to "10", "cantidad" to "50", "antes" to "4", "ahora" to "5")
            pulsa("IVA"); escribe("importe-iva" to "100"); pulsa("10 %"); pulsa("Ya lleva IVA"); val iva = texto("resultado"); sale(); siguen("importe-iva" to "100"); assertEquals(iva, texto("resultado"))
            pulsa("Cuenta"); escribe("total-cuenta" to "90", "personas" to "4"); pulsa("5 %"); val cuenta = texto("resultado"); sale(); siguen("total-cuenta" to "90", "personas" to "4"); assertEquals(cuenta, texto("resultado"))
            pulsa("Unidades"); pulsa("Volumen"); escribe("valor-unidad" to "7"); val u = texto("resultado"); sale(); siguen("valor-unidad" to "7"); assertEquals(u, texto("resultado"))
            pulsa("Calculadora"); siguen("operacion" to "12*3"); pulsa("Cuenta"); siguen("total-cuenta" to "90")
        }
    }

    @Test fun monedas() {
        val s = con(); s.update { it.copy(ecbCache = """<Cube time='2026-12-24'><Cube currency='USD' rate='1.10'/><Cube currency='GBP' rate='0.80'/></Cube>""") }
        en(s, Screen.Calc) { pulsa("Monedas"); escribe("cantidad-moneda" to "250"); toca("intercambiar"); val r = texto("resultado"); sale(); siguen("cantidad-moneda" to "250"); assertEquals(r, texto("resultado")); assertTrue(r.endsWith("EUR"), r) }
    }

    @Test fun temporizadores() {
        val s = con(); s.update { it.copy(timers = listOf(TimerItem("t", "Pasta", 600))) }
        en(s, Screen.Timers) {
            escribe("minutos" to "12", "nombre-temporizador" to "Horno"); sale(); siguen("minutos" to "12", "nombre-temporizador" to "Horno")
            pulsa("Pomodoro"); escribe("pomodoro-trabajo" to "40", "pomodoro-descanso" to "8", "pomodoro-largo" to "20", "pomodoro-rondas" to "3"); sale(); siguen("pomodoro-trabajo" to "40", "pomodoro-descanso" to "8", "pomodoro-largo" to "20", "pomodoro-rondas" to "3")
            toca("editar-temporizador"); escribe("editar-nombre" to "Arroz", "editar-horas" to "1", "editar-minutos" to "2", "editar-segundos" to "3"); sale(); siguen("editar-nombre" to "Arroz", "editar-horas" to "1", "editar-minutos" to "2", "editar-segundos" to "3")
            toca("guardar-temporizador"); s.data.value.timers.single().let { assertEquals("Arroz|3723", "${it.label}|${it.totalSec}") }; toca("editar-temporizador"); siguen("editar-nombre" to "Arroz")
        }
    }

    /** El temporizador se puso en marcha, cambió o se borró en otra pantalla mientras se editaba. */
    @Test fun temporizadorQueCambia() {
        val s = con(); s.update { it.copy(timers = listOf(TimerItem("t", "Pasta", 600), TimerItem("p", "Estudio", 1500, kind = "pomodoro"))) }
        en(s, Screen.Timers) {
            onAllNodesWithTag("editar-temporizador")[0].performClick(); waitForIdle(); escribe("editar-nombre" to "Arroz"); abre("tools.timers"); s.startTimer("t"); waitForIdle(); val fin = s.data.value.timers.first { it.id == "t" }.endsAt; assertTrue(fin != null); vuelve()
            siguen("editar-nombre" to "Arroz", "editar-minutos" to "10"); toca("guardar-temporizador"); s.data.value.timers.first { it.id == "t" }.let { assertEquals("Arroz" to fin, it.label to it.endsAt) }
            s.pauseTimer("t"); s.editTimer("t", "Arroz", 600); waitForIdle(); onAllNodesWithTag("editar-temporizador")[0].performClick(); waitForIdle(); escribe("editar-nombre" to "Sopa"); s.editTimer("t", "Arroz", 3723); waitForIdle(); siguen("editar-nombre" to "Sopa", "editar-horas" to "1", "editar-minutos" to "2", "editar-segundos" to "3")
            s.deleteTimer("t"); waitForIdle(); assertEquals(1, dice("Esto ya no existe")); vuelve(); toca("editar-temporizador"); siguen("editar-nombre" to "Estudio")
            // Borrado desde otra pantalla abierta encima: el siguiente que se edita no hereda su nombre.
            escribe("editar-nombre" to "Leer"); abre("tools.timers"); s.update { it.copy(timers = listOf(TimerItem("n", "Horno", 60))) }; waitForIdle(); vuelve(); assertEquals(1, dice("Esto ya no existe")); vuelve(); toca("editar-temporizador"); siguen("editar-nombre" to "Horno")
            s.update { it.copy(timers = listOf(TimerItem("p", "Estudio", 1500, kind = "pomodoro"))) }; waitForIdle()
        }
        s.startTimer("p"); val fin = s.data.value.timers.single().endsAt; s.editTimer("p", "Leer", 0, 25, 5, 15, 4); s.data.value.timers.single().let { assertEquals("Leer" to fin, it.label to it.endsAt) }; s.editTimer("p", "Leer", 0, 25, 5, 15, 3); assertEquals(null, s.data.value.timers.single().endsAt); assertEquals(3, s.data.value.timers.single().rounds); s.startTimer("p"); s.editTimer("p", "Leer", 0, 30, 5, 15, 3); assertEquals(null, s.data.value.timers.single().endsAt)
    }

    // ───────────── Códigos QR ─────────────

    @Test fun codigoAMedias() {
        val s = con()
        en(s, Screen.QrGen) {
            pulsa("Contacto"); escribe("qr-campo-0" to "Ana", "qr-campo-1" to "600", "qr-campo-2" to "a@b.es", "qr-campo-3" to "Taller"); sale(); siguen("qr-campo-0" to "Ana", "qr-campo-1" to "600", "qr-campo-2" to "a@b.es", "qr-campo-3" to "Taller")
            pulsa("Evento"); siguen("qr-campo-0" to "", "qr-campo-1" to ""); escribe("qr-campo-0" to "Cena", "qr-inicio" to "21:00", "qr-fin" to "23:00"); sale(); siguen("qr-campo-0" to "Cena", "qr-inicio" to "21:00", "qr-fin" to "23:00"); toca("qr-todo-el-dia"); sale(); assertEquals(0, hay("qr-inicio"))
        }
    }

    /** La red se recuerda; su contraseña no, y hay que volver a escribirla. */
    @Test fun laClaveDelWifiNoSeGuarda() {
        en(con(), Screen.QrGen) {
            pulsa("Wi-Fi"); escribe("qr-campo-0" to "Casa", "qr-campo-1" to "secreta123"); assertEquals(1, hay("qr")); sale(); siguen("qr-campo-0" to "Casa", "qr-campo-1" to ""); assertEquals(0, hay("qr")); assertEquals(1, dice("Falta la contraseña"))
            escribe("qr-campo-1" to "secreta123"); assertEquals(1, hay("qr")); pulsa("SMS"); siguen("qr-campo-1" to ""); escribe("qr-campo-1" to "Hola"); pulsa("Wi-Fi"); siguen("qr-campo-1" to "")
            // Pegada entera como texto, tampoco.
            pulsa("Texto"); escribe("qr-campo-0" to "WIFI:T:WPA;S:Casa;P:secreta123;;"); siguen("qr-campo-0" to "WIFI:T:WPA;S:Casa;P:secreta123;;"); sale(); siguen("qr-campo-0" to "")
        }
    }

    @Test fun codigoLeido() {
        val s = con(); s.update { it.copy(qrHistory = false, qr = (1..6).map { n -> QrItem("q$n", "texto $n", "leído", n.toLong(), label = "Codigo $n") }) }
        en(s, Screen.QrRead) {
            QrDevice.toScan = "https://ejemplo.es/a"; toca("escanear"); escribe("buscar-qr" to "Codigo 3"); sale(); assertEquals(1, hay("vista-qr")); siguen("buscar-qr" to "Codigo 3"); assertEquals(0, dice("Codigo 4"))
            // Una red leída lleva su contraseña: al bloquearse deja de estar.
            QrDevice.toScan = "WIFI:T:WPA;S:Casa;P:secreta123;;"; toca("escanear"); assertEquals(1, hay("clave-wifi")); sale(); assertEquals(0, hay("clave-wifi")); assertEquals(0, hay("vista-qr"))
            QrDevice.toScan = "https://ejemplo.es/b"; toca("escanear"); assertEquals(1, hay("vista-qr")); assertEquals(1, dice("ejemplo.es/b"))
        }
    }

    /** Lo leído de una foto que llega con la app bloqueada se enseña al volver, también una red, y manda sobre lo que hubiera. */
    @Test fun codigoQueLlegaTarde() {
        val s = con(); s.update { it.copy(qrHistory = false) }; var llega: (() -> Unit)? = null; QrDevice.slow = { llega = it }
        en(s, Screen.QrRead) {
            QrDevice.toScan = "WIFI:T:WPA;S:Casa;P:secreta123;;"; toca("desde-foto"); sale { llega!!() }; assertEquals(1, hay("clave-wifi")); sale(); assertEquals(0, hay("vista-qr"))
            toca("desde-foto"); val foto = llega!!; sale(); toca("escanear"); assertEquals(1, hay("clave-wifi")); QrDevice.toScan = "https://ejemplo.es/z"; runOnIdle { foto() }; waitForIdle(); assertEquals(0, hay("clave-wifi")); assertEquals(1, dice("ejemplo.es/z"))
            QrDevice.toScan = null; toca("desde-foto"); sale { llega!!() }; assertEquals(1, hay("mensaje-qr"))
            // Con «Enseñar en grande» abierto.
            QrDevice.toScan = "https://ejemplo.es/w"; toca("desde-foto"); toca("ensenar-qr-leido"); assertEquals(0, hay("desde-foto")); runOnIdle { llega!!() }; waitForIdle(); toca("salir-ensenar"); assertEquals(1, dice("ejemplo.es/w")); assertEquals(0, hay("mensaje-qr"))
        }
    }

    @Test fun queEsPrivado() {
        assertEquals("clave", com.allthis.ios.data.QrPayload.parse("Wifi:P:clave;S:x;;").secret)
        listOf("WIFI:T:WPA;S:x;P:clave;;", "Wifi:P:clave;S:x;;", "otpauth://totp/a?secret=ABC", "otpauth-migration://offline?data=ABC", "https://ana:clave@ejemplo.es/", "https://ejemplo.es/a?token=abc", "Contraseña: abc").forEach { assertTrue(com.allthis.ios.data.QrInfo.isPrivate(it), it) }
        listOf("WIFI:T:nopass;S:x;;", "https://ejemplo.es/a?b=1", "https://ejemplo.es/noticias/2026/1234", "https://ejemplo.es/2026/12/26", "https://ejemplo.es/?user=ana&sid=3", "https://ejemplo.es:8080/a@b", "usuario: Ana", "Hola", "8410000000000").forEach { assertTrue(!com.allthis.ios.data.QrInfo.isPrivate(it), it) }
    }

    /** El nombre a medio poner sigue, y es el de ese código. */
    @Test fun nombreDelCodigo() {
        val s = con(); s.update { it.copy(qr = listOf(QrItem("a", "uno", "leído", 1, label = "Uno"), QrItem("b", "dos", "leído", 2, label = "Dos"))) }
        en(s, Screen.QrRead) {
            onAllNodesWithContentDescription("Poner nombre")[0].performClick(); waitForIdle(); val era = escrito("nombre-qr"); escribe("nombre-qr" to "Entrada"); sale(); siguen("nombre-qr" to "Entrada"); toca("confirmar-nombre-qr")
            assertEquals(setOf("Entrada", if (era == "Uno") "Dos" else "Uno"), s.data.value.qr.map { it.label }.toSet()); onAllNodesWithContentDescription("Poner nombre")[1].performClick(); waitForIdle(); assertTrue(escrito("nombre-qr") != "Entrada")
        }
    }

    // ───────────── Si pierdes el iPhone ─────────────

    @Test fun planSinContrasena() {
        val s = con(); val datos = arrayOf("plan-compania" to "Fibra", "plan-compania-tel" to "900", "plan-banco" to "Caja", "plan-banco-tel" to "901", "plan-imei" to "123", "plan-serie" to "S1", "plan-nota" to "cajón")
        en(s, Screen.LostPhone) {
            escribe(*datos); escribe("plan-clave" to "abcdefgh1", "plan-clave2" to "abcdefgh1"); sale(); siguen(*datos); siguen("plan-clave" to "", "plan-clave2" to "")
            toca("plan-guardar"); assertEquals("Fibra|cajón", s.data.value.lostPhone.let { "${it.carrier}|${it.note}" }); sale(); assertEquals(1, dice("Guardado."))
            // Guardado con un espacio de más: sigue a lo que se cambie después y no lo pisa.
            escribe("plan-compania" to "Fibra "); toca("plan-guardar"); siguen("plan-compania" to "Fibra"); s.update { it.copy(lostPhone = it.lostPhone.copy(carrier = "Otra")) }; waitForIdle(); siguen("plan-compania" to "Otra"); toca("plan-ver"); assertEquals("Otra", s.data.value.lostPhone.carrier); escribe("plan-compania" to "Fibra"); toca("plan-guardar")
            escribe("plan-clave" to "a"); toca("plan-crear"); val aviso = texto("plan-mensaje"); sale(); assertTrue(aviso != texto("plan-mensaje"), aviso)
            sale { s.update { it.copy(lostPhone = it.lostPhone.copy(bank = "Otro")) } }; siguen("plan-banco" to "Otro", "plan-compania" to "Fibra")
        }
    }

    // ───────────── Compra y tareas ─────────────

    @Test fun compraAMedias() {
        val s = con(); s.update { it.copy(shopping = listOf(ShoppingItem("p", "Pan", "1"), ShoppingItem("l", "Leche", "2"))) }
        en(s, Screen.Shopping) {
            escribe("compra-producto" to "Tomates", "compra-cantidad" to "2 kg"); pulsa("Bebidas"); pulsa("Pan"); escribe("compra-editar-cantidad" to "3 barras")
            sale(); siguen("compra-producto" to "Tomates", "compra-cantidad" to "2 kg", "compra-editar-cantidad" to "3 barras"); toca("compra-guardar-cantidad"); assertEquals("3 barras", s.data.value.shopping.first { it.id == "p" }.quantity)
            toca("compra-anadir"); s.data.value.shopping.first { it.title == "Tomates" }.let { assertEquals("2 kg|Bebidas", "${it.quantity}|${it.aisle}") }
            // Otro producto enseña su cantidad, no la que se escribió en el anterior.
            pulsa("Leche"); siguen("compra-editar-cantidad" to "2"); pulsa("Pan"); siguen("compra-editar-cantidad" to "3 barras")
        }
    }

    @Test fun partirTarea() {
        val s = con(); s.update { it.copy(tasks = listOf(TaskItem(id = "t", title = "Mudanza", createdAt = 1, snoozeCount = 4))) }
        en(s, Screen.Tasks) { toca("sugerencia-partir"); escribe("primer-paso" to "Pedir cajas"); sale(); siguen("primer-paso" to "Pedir cajas"); toca("confirmar-partir"); assertEquals(1, s.data.value.tasks.count { it.title == "Pedir cajas" }) }
    }

    /** La tarea se borró en otra pantalla: se dice y no se da por apuntado. */
    @Test fun partirLaQueYaNoEsta() {
        val s = con(); s.update { it.copy(tasks = listOf(TaskItem(id = "t", title = "Mudanza", createdAt = 1, snoozeCount = 4))) }
        en(s, Screen.Tasks) { toca("sugerencia-partir"); escribe("primer-paso" to "Pedir cajas"); s.update { it.copy(tasks = emptyList()) }; waitForIdle(); assertEquals(0, hay("primer-paso")); assertEquals(1, dice("«Mudanza» ya no está pendiente")); assertEquals(0, dice("Apuntado para hoy"))
            // Si se recupera, el diálogo no vuelve a salir solo.
            s.update { it.copy(tasks = listOf(TaskItem(id = "t", title = "Mudanza", createdAt = 1, snoozeCount = 4))) }; waitForIdle(); assertEquals(1, hay("sugerencia-partir")); assertEquals(0, hay("primer-paso")); s.update { it.copy(tasks = emptyList()) }
            assertEquals(false, s.splitTask("t", "x")) }
    }
}
