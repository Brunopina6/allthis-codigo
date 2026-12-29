package com.allthis.ios

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.*
import com.allthis.ios.ui.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** El acabado aprobado por Bruno el 29-dic: cristal menta, Perla naranja y AllEdit en carbón. Datos ficticios. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class AcabadoTest {
    private val out = File(System.getenv("ALLTHIS_ACABADO") ?: "build/capturas-acabado")
    private val tallas = listOf(320 to 568, 430 to 932)
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-acabado").toFile().path); NodeLock.lockAll(); Biometrics.available = null }

    private fun lleno(evento: String = "Viaje a Lisboa", dias: Long = 24, cumple: Boolean = false): AppData { val h = LocalDate.now(); val t = Store.now()
        return AppData(userName = "Alex", animationsOn = false, events = listOf(CountdownEvent("a", evento, h.minusDays(300).toString(), h.plusDays(dias).toString(), icon = if (cumple) "cake" else "flight")),
            tasks = listOf(TaskItem("t1", "Regar las plantas", createdAt = t), TaskItem("t2", "Llamar al taller para la revisión del coche", h.plusDays(400).toString(), createdAt = t)),
            notes = listOf(Note("n1", "Lista para el viaje", "Cargador, chaqueta y billetes", createdAt = t, updatedAt = t, pinned = true)),
            movements = listOf(Movement("m1", 4250, false, "Compra", date = h.toString(), createdAt = t), Movement("m2", 120000, true, "Nómina", date = h.toString(), createdAt = t)),
            recent = listOf(RecentRef(Recent.EVENT, "a", t), RecentRef(Recent.SECTION, "files.documents", t), RecentRef(Recent.NOTE, "n1", t), RecentRef(Recent.SECTION, "finance.main", t), RecentRef(Recent.TASK, "t2", t))) }

    private fun en(w: Int, h: Int, letra: Float, d: AppData, pantalla: Screen = Screen.Home, px: Float = 1f, block: SkikoComposeUiTest.(Store) -> Unit) = runSkikoComposeUiTest(Size(w * px, h * px), Density(px, letra)) {
        val store = Store().apply { update { d } }; val top = if (h > 700) 59 else 20
        setContent { EnHiloInterfaz { CompositionLocalProvider(LocalTestSafeArea provides WindowInsets(0, (top * px).toInt(), 0, (if (h > 700) 34 * px else 0f).toInt())) { AllThisIosApp(store, pantalla) } } }; waitForIdle(); block(store) }
    private fun SkikoComposeUiTest.caja(tag: String): Rect? = onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    private fun SemanticsNodeInteraction.letras(): TextLayoutResult { val r = mutableListOf<TextLayoutResult>(); fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(r); return r.single() }

    private fun TextLayoutResult.cortado() = isLineEllipsized(lineCount - 1) || getLineEnd(lineCount - 1, visibleEnd = true) < layoutInput.text.trimEnd().length || (0 until lineCount).any { getLineRight(it) > size.width + 1f }

    @Test fun cadaTemaConSuAcabado() {
        for (t in IosThemes.all) assertEquals(if (GlassThemes.isGlass(t.key)) Finish.PLAIN else if (t.key == "pearl-orange") Finish.RELIEF else Finish.CLEAR, FinishThemes.of(t), t.key)
        // Fuera de Esmeralda no cambia ni un color, y el líquido de su cápsula también es el de siempre.
        for (t in AppThemes.all) if (t.key != "emerald") assertEquals(t, IosThemes.byKey(t.key))
        assertEquals(AppThemes.Emerald.liquidTop to AppThemes.Emerald.liquidBottom, FinishThemes.Mint.liquidTop to FinishThemes.Mint.liquidBottom)
    }

    /** Lo escrito se lee en el peor sitio: donde la luz del fondo es más fuerte, con la pieza encima y sin ella. */
    @Test fun seLeeSobreLaLuzYSobreElCristal() { val mal = mutableListOf<String>(); val l = AllEditLook
        for (t in IosThemes.all.filter { FinishThemes.of(it) != Finish.PLAIN }) {
            val base = listOf(t.background, t.backgroundAlt); val claro = FinishThemes.of(t) == Finish.CLEAR; val a = FinishThemes.glow(t.isDark)
            val fondos = if (t.key == "emerald") listOf(Color(0xFF9DD5C8), Color(0xFFF3FAF7)) else if (claro) base + base.map { t.accentTop.copy(alpha = a).compositeOver(it) } else base
            val piezas = if (claro) fondos.map { Color.White.copy(alpha = if (t.isDark) 0.07f else 0.50f).compositeOver(FinishThemes.base(t).compositeOver(it)) } else listOf(l.mix(t.background, Color.White, 0.5f))
            fun mira(que: String, c: Color, f: Color, min: Double) { val k = l.contrast(c, f); if (k < min) mal += "${t.key} $que ${"%.2f".format(k)}" }
            for (f in piezas) { mira("texto", t.ink, f, 4.5); mira("suave", t.inkSoft, f, 4.5); mira("apagado", t.inkMuted, f, minOf(3.0, l.contrast(t.inkMuted, t.surface) * 0.93)); mira("acento", t.accentDark, f, 3.0) }
            for (f in fondos) { mira("título en el fondo", t.heading, f, 4.5); mira("suave en el fondo", t.inkSoft, f, 4.5) }
            if (t.key == "emerald" || t.key == "pearl-orange") mira("botón", t.onAccent, t.accent, 4.5) }
        assertTrue(mal.isEmpty(), mal.distinct().joinToString("\n")) }

    /** El líquido no roza nada de lo escrito: ni los textos, ni el número con «días», ni el icono. */
    @Test fun elLiquidoNoRozaLoEscrito() { val mal = mutableListOf<String>()
        val casos = listOf(lleno() to "corto", lleno("Revisión anual de la caldera de casa", 1) to "largo", lleno("Cumpleaños de Vera", 3, true) to "lava", lleno("Viaje", 300) to "lejos", lleno().copy(events = emptyList(), tasks = listOf(TaskItem("t", "Regar", LocalDate.now().toString(), createdAt = 1))) to "hoy", lleno().copy(events = emptyList(), tasks = emptyList()) to "nada")
        for ((w, _) in tallas) for (letra in listOf(1f, 1.3f, 1.5f, 2f)) for (tema in listOf("emerald", "pearl-orange", "glass-perla")) for ((d, que) in casos) en(w, 3000, letra, d.copy(themeKey = tema)) {
            val tag = listOf("inicio-importante", "inicio-hoy-capsula").firstOrNull { caja(it) != null } ?: return@en Unit.also { mal += "$que sin cápsula" }; val c = caja(tag)!!
            // Lo llena que está lo dice ella misma; se redondea hacia arriba.
            val lleno = Regex("(\\d+) % del camino").find(onNodeWithTag(tag).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.ContentDescription].joinToString())!!.groupValues[1].toInt()
            val seco = c.top + c.height * heroDry(minOf(1f, (lleno + 1) / 100f))
            for (t in listOf("importante-etiqueta", "importante-titulo", "importante-detalle", "importante-dias", "importante-unidad")) caja(t)?.let { b0 -> // El hueco de la cifra es más alto que ella: cuenta hasta donde se apoya.
                val b = if (t == "importante-dias") b0.copy(bottom = b0.top + onNodeWithTag(t, useUnmergedTree = true).letras().lastBaseline) else b0; if (b.bottom > seco - HERO_GAP.value + 1.5f || b.top < c.top || b.right > c.right) mal += "$tema $w $letra $que $t ${b.bottom} seco $seco" }
            // Ni la curva de la derecha: se mira cada línea a la altura de su mitad.
            for (que2 in listOf("importante-etiqueta", "importante-titulo", "importante-detalle")) if (caja(que2) != null) { if (onNodeWithTag(que2, useUnmergedTree = true).letras().cortado()) mal += "$tema $w $letra $que $que2 cortado"; val n = onNodeWithTag(que2, useUnmergedTree = true).fetchSemanticsNode(); val r = onNodeWithTag(que2, useUnmergedTree = true).letras(); val radio = minOf(c.width, c.height) / 2
                for (i in 0 until r.lineCount) { val y = n.boundsInRoot.top + (r.getLineTop(i) + r.getLineBottom(i)) / 2 - c.top; val curva = if (y < radio) radio - kotlin.math.sqrt(radio * radio - (radio - y) * (radio - y)) else 0f; if (n.boundsInRoot.left + r.getLineRight(i) > c.right - curva - 4f) mal += "$tema $w $letra $que $que2 línea $i toca la curva" } }
            val t = onNodeWithTag("importante-titulo", useUnmergedTree = true).letras(); if (t.cortado()) mal += "$tema $w $letra $que título cortado" }
        assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    /** Con la letra al 200 %, «Seguir donde lo dejaste» enseña los nombres enteros. */
    @Test fun losNombresNoSeCortan() { val mal = mutableListOf<String>()
        for ((w, _) in tallas) for (letra in listOf(1f, 1.5f, 2f)) for (tema in listOf("emerald", "pearl-orange", "glass-onix")) en(w, 4200, letra, lleno().copy(themeKey = tema)) {
            if (onNodeWithTag("resumen-dia", useUnmergedTree = true).letras().cortado()) mal += "$tema $w $letra resumen cortado"
            val valores = onAllNodesWithTag("ficha-valor", useUnmergedTree = true); assertEquals(3, valores.fetchSemanticsNodes().size, "$tema $w $letra")
            for (i in 0..2) if (valores[i].letras().cortado()) mal += "$tema $w $letra ficha $i cortada"
            if (onNodeWithText("Lista para el viaje", useUnmergedTree = true).letras().cortado()) mal += "$tema $w $letra nota cortada"
            for (r in listOf("evento-a", "seccion-files.documents", "nota-n1", "seccion-finance.main", "tarea-t2")) { val n = onAllNodes(hasText("", substring = true) and hasAnyAncestor(hasTestTag("seguir-$r")), useUnmergedTree = true)
                if (n.fetchSemanticsNodes().isEmpty()) mal += "$tema $w $letra $r no está" else { val t = n.onFirst().letras(); if (t.cortado()) mal += "$tema $w $letra $r «${t.layoutInput.text}» cortado" } } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    /** El carbón va con todo AllEdit y solo con él; con su sección cerrada no se ve. */
    @Test fun elCarbonEsDeAllEditYSoloDeAllEdit() {
        for (tema in listOf("emerald", "pearl-orange", "glass-perla")) { en(390, 844, 1f, lleno().copy(themeKey = tema), Screen.AllEdit) { store ->
            val suyo = IosThemes.byKey(store.data.value.themeKey); assertTrue(ThemeState.current.isDark && ThemeState.current != suyo, tema)
            onNodeWithContentDescription("Volver").performClick(); waitForIdle(); assertEquals(suyo, ThemeState.current, tema) }
            for (p in listOf(Screen.PhotoEditor, Screen.VideoEditor, Screen.Designs, Screen.DesignTemplates, Screen.DesignKit)) en(390, 844, 1f, lleno().copy(themeKey = tema), p) { assertEquals(StudioTheme.of(IosThemes.byKey(tema)), ThemeState.current, "$tema $p") }
            for (p in listOf(Screen.Home, Screen.Settings, Screen.Notes, Screen.Finance)) en(390, 844, 1f, lleno().copy(themeKey = tema), p) { assertEquals(IosThemes.byKey(tema), ThemeState.current, "$tema $p") } }
        Biometrics.available = "Face ID"; Biometrics.succeed = false
        try { en(390, 844, 1f, lleno().copy(themeKey = "emerald", lockedNodes = listOf(OwnNodes.ALLEDIT)), Screen.AllEdit) { assertEquals(FinishThemes.Mint, ThemeState.current) } } finally { Biometrics.succeed = true; Biometrics.available = null } }

    /** Al pasar de un acabado a otro, lo que hay dentro de una tarjeta sigue como estaba. */
    @Test fun loEscritoEnUnaTarjetaNoSePierdeAlCambiarDeAcabado() { val con = com.allthis.core.designsystem.component.CardDecor(androidx.compose.ui.graphics.SolidColor(Color.Red), androidx.compose.ui.graphics.SolidColor(Color.Red), androidx.compose.ui.graphics.RectangleShape)
        var decor by androidx.compose.runtime.mutableStateOf<com.allthis.core.designsystem.component.CardDecor?>(con); var veces = 0
        runSkikoComposeUiTest(Size(200f, 200f)) { setContent { EnHiloInterfaz { CompositionLocalProvider(com.allthis.core.designsystem.component.LocalCardDecor provides decor) { com.allthis.core.designsystem.component.AllThisCard { androidx.compose.runtime.remember { veces++ } } } } }
            waitForIdle(); for (d in listOf(null, con, con.copy(piece = androidx.compose.ui.Modifier), null)) { decor = d; waitForIdle() }; assertEquals(1, veces) } }

    /** El acabado de las tarjetas es el mismo objeto mientras no cambie el tema: si no, cada fotograma del teclado reharía la pantalla entera. */
    @Test fun elAcabadoDeLasTarjetasNoSeRehaceSinMotivo() { val antes = ThemeState.current; val vistos = mutableListOf<Any?>(); var n by androidx.compose.runtime.mutableStateOf(0); var finish by androidx.compose.runtime.mutableStateOf(Finish.CLEAR)
        try { ThemeState.current = FinishThemes.Mint; runSkikoComposeUiTest(Size(100f, 100f)) { setContent { EnHiloInterfaz { CompositionLocalProvider(LocalFinish provides finish) { n; vistos += finishCards() } } }
            waitForIdle(); repeat(5) { n++; waitForIdle() }; assertTrue(vistos.size >= 6 && vistos.all { it != null && it === vistos[0] }, "${vistos.size} ${vistos.distinct().size}")
            ThemeState.current = AppThemes.Neon; waitForIdle(); assertTrue(vistos.last() !== vistos[0], "otro tema, otro acabado"); val neon = vistos.last(); finish = Finish.RELIEF; waitForIdle(); assertTrue(vistos.last() !== neon) } } finally { ThemeState.current = antes } }

    /** Con animaciones: al entrar en AllEdit y al salir solo queda a la vista la pantalla a la que se va. */
    @Test fun alEntrarYSalirDeAllEditNoSeVenLasDos() = en(390, 844, 1f, lleno().copy(themeKey = "emerald", animationsOn = true, recent = listOf(RecentRef(Recent.SECTION, OwnNodes.ALLEDIT, Store.now())))) {
        mainClock.autoAdvance = false; onNodeWithTag("seguir-seccion-${OwnNodes.ALLEDIT}").performClick(); mainClock.advanceTimeBy(700); assertTrue(ThemeState.current.isDark); assertEquals(0, onAllNodesWithTag("inicio-hoy").fetchSemanticsNodes().size)
        onNodeWithContentDescription("Volver").performClick(); mainClock.advanceTimeBy(700); assertEquals(FinishThemes.Mint, ThemeState.current); assertEquals(0, onAllNodesWithTag("alledit-inicio").fetchSemanticsNodes().size) }

    @Test fun capturas() { Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); out.mkdirs()
        fun SkikoComposeUiTest.saca(n: String) { repeat(3) { Thread.sleep(150); waitForIdle() }; File(out, "$n.png").writeBytes(Image.makeFromBitmap(onRoot().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        fun SkikoComposeUiTest.baja(h: Int) { onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipe(Offset(centerX, height * 0.8f), Offset(centerX, height * 0.8f - h * 1.25f), 900) }; waitForIdle() }
        for (tema in listOf("emerald", "pearl-orange")) for ((w, h) in tallas) for (l in listOf(1f, 2f)) en(w, h, l, lleno().copy(themeKey = tema), px = 2f) { saca("inicio_${tema}_${w}_${(l * 100).toInt()}"); baja(h); saca("inicio_${tema}_${w}_${(l * 100).toInt()}_abajo") }
        for (tema in listOf("emerald", "pearl-orange")) en(430, 932, 1f, lleno("Cumpleaños de Vera", 24, true).copy(themeKey = tema), px = 2f) { saca("lava_$tema") }
        for (t in IosThemes.all) en(430, 932, 1f, lleno().copy(themeKey = t.key), px = 2f) { saca("tema_${t.key}") }
        for ((n, d) in listOf("corto" to lleno(), "largo" to lleno("Revisión anual de la caldera de casa", 1))) for (l in listOf(1f, 2f)) en(320, 1700, l, d.copy(themeKey = "emerald", recent = emptyList()), px = 2f) { saca("capsula_${n}_${(l * 100).toInt()}") }
        for (tema in listOf("emerald", "pearl-orange")) for ((n, p) in listOf("tareas" to Screen.Tasks, "notas" to Screen.Notes, "finanzas" to Screen.Finance, "ajustes" to Screen.Settings, "nota" to Screen.NoteEdit("n1"), "buscar" to Screen.Search, "agenda" to Screen.Calendar)) en(430, 932, 1f, lleno().copy(themeKey = tema), p, 2f) { saca("nav_${tema}_$n") }
        for ((n, p) in listOf("alledit" to Screen.AllEdit, "disenos" to Screen.Designs, "plantillas" to Screen.DesignTemplates, "fotos" to Screen.PhotoEditor, "videos" to Screen.VideoEditor)) for ((w, h) in tallas) for (l in listOf(1f, 2f)) en(w, h, l, lleno().copy(themeKey = "emerald"), p, 2f) { saca("${n}_${w}_${(l * 100).toInt()}") } }
}
