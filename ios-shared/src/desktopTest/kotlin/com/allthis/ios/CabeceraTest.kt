package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.ios.data.Format
import com.allthis.ios.data.Store
import com.allthis.ios.ui.LocalTestSafeArea
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Cabecera de Inicio (19-dic, indicación de Bruno): marca entera a su tamaño de la 0.16.0, cuatro botones de 44 pt y zona segura. */
class CabeceraTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() { carpeta() }
    private fun carpeta() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cabecera").toFile().path) }

    private fun conDatos(theme: String, logo: Int = 1): Store {
        carpeta()
        return Store().also { s ->
            s.addTask("Ejemplo · revisar el seguro", Format.today().toString())
            s.update { it.copy(themeKey = theme, logo = logo, animationsOn = false, userName = "Prueba") }
        }
    }

    private fun layoutOf(n: androidx.compose.ui.semantics.SemanticsNode) = ArrayList<TextLayoutResult>().also { n.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.single()
    private val botones = listOf("Buscar en todo", "Nota rápida", "Ajustes")

    /** En todos los temas y con los dos logos, a 320, 390 y 430 pt al 100 % y al 150 %: 30 sp (26 en la compacta), sin encoger ni cortar. */
    @Test fun marcaEnteraASuTamaño() {
        val s = conDatos("sage")
        var ancho by mutableStateOf(320)
        var letra by mutableStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, letra)) { Box(Modifier.requiredSize(ancho.dp, 800.dp)) { AllThisIosApp(s, Screen.Home) } }
        }
        val temas = AppThemes.all.map { it.key } + com.allthis.ios.ui.GlassThemes.all.map { it.key }
        for (tema in temas.distinct()) for (logo in listOf(1, 2)) {
            s.update { it.copy(themeKey = tema, logo = logo) }
            for (a in listOf(320, 390, 430)) for (l in listOf(1f, 1.5f)) {
                ancho = a; letra = l; rule.waitForIdle()
                val caso = "$tema, logo $logo, $a pt, letra $l"
                val node = rule.onNode(hasText("AllThis") and hasAnyAncestor(hasTestTag("marca-logo-$logo")), useUnmergedTree = true).fetchSemanticsNode()
                val t = layoutOf(node)
                val compacta = com.allthis.core.designsystem.theme.ThemeState.current.layout.name in listOf("SAGE", "CLASSIC")
                assertEquals(if (compacta) 26f else 30f, t.layoutInput.style.fontSize.value, caso)
                assertEquals(1, t.lineCount, caso)
                assertTrue(t.getLineRight(0) <= t.size.width + 1f, "cortado: $caso")
                val marca = node.boundsInRoot
                val rects = botones.map { rule.onNodeWithContentDescription(it, useUnmergedTree = true).fetchSemanticsNode().let { n -> (n.parent ?: n).boundsInRoot } } +
                    rule.onNodeWithTag("campana", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                val borde = rule.onNodeWithTag("marca-logo-$logo", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.left
                assertTrue(rects.none { it.overlaps(marca) }, "botones encima de la marca: $caso")
                for (r in rects) {
                    assertTrue(r.width >= 43.5f && r.height >= 43.5f, "zona táctil $r: $caso")
                    assertTrue(r.right <= borde + a - 18f, "fuera por la derecha $r: $caso")
                }
            }
        }
    }

    /** Saludo y cápsula a 320/390/430 pt, 100 % y 150 %: nombre entero, un solo «Hoy», letra original y el líquido por debajo del texto. */
    @Test fun saludoYCapsulaSeLeenEnteros() {
        val s = conDatos("sage")
        var ancho by mutableStateOf(320)
        var letra by mutableStateOf(1f)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, letra)) { Box(Modifier.requiredSize(ancho.dp, 1400.dp)) { AllThisIosApp(s, Screen.Home) } }
        }
        for (tema in listOf("sage", "neon", "glass-diamante", "glass-perla")) {
            s.update { it.copy(themeKey = tema) }
            for (a in listOf(320, 390, 430)) for (l in listOf(1f, 1.5f)) {
                ancho = a; letra = l; rule.waitForIdle()
                val caso = "$tema, $a pt, letra $l"
                fun entero(t: TextLayoutResult, que: String) = assertTrue(!t.isLineEllipsized(t.lineCount - 1) && t.getLineEnd(t.lineCount - 1, visibleEnd = true) == t.layoutInput.text.length && (0 until t.lineCount).all { t.getLineRight(it) <= t.size.width + 1f }, "$que cortado: $caso")
                val saludo = layoutOf(rule.onNode(hasText(", Prueba", substring = true), useUnmergedTree = true).fetchSemanticsNode())
                entero(saludo, "saludo")
                assertEquals(if (tema == "sage") 32f else 35f, saludo.layoutInput.style.fontSize.value, "saludo: $caso")
                rule.onAllNodes(hasAnyAncestor(hasTestTag("inicio-importante")) and hasText("Hoy", substring = true), useUnmergedTree = true).assertCountEquals(1)
                val titulo = rule.onNodeWithTag("importante-titulo", useUnmergedTree = true).fetchSemanticsNode()
                val t = layoutOf(titulo)
                assertEquals("Ejemplo · revisar el seguro", t.layoutInput.text.text)
                assertEquals(20f, t.layoutInput.style.fontSize.value, "título: $caso")
                entero(t, "título")
                // Ninguna palabra partida: cada línea acaba en espacio o al final.
                for (n in 0 until t.lineCount - 1) assertTrue(t.layoutInput.text.text[t.getLineEnd(n) - 1] == ' ', "palabra partida: $caso")
                val pill = rule.onNodeWithTag("inicio-importante").fetchSemanticsNode().boundsInRoot
                assertTrue(titulo.boundsInRoot.bottom <= pill.top + pill.height * com.allthis.ios.ui.heroDry(1f) + 1.5f, "el líquido cruza el título: $caso, ${titulo.boundsInRoot} en $pill")
            }
        }
    }

    /** Recortes de cada iPhone en puntos (izquierda, arriba, derecha, abajo). El apaisado no se da hoy: la app está fijada en vertical. */
    private val recortes = mapOf(
        "sin recorte (SE)" to Rect(0f, 20f, 0f, 0f), "notch" to Rect(0f, 47f, 0f, 34f), "Dynamic Island" to Rect(0f, 59f, 0f, 34f), "apaisado" to Rect(59f, 0f, 59f, 21f),
    )

    /** Nada queda debajo del recorte y el margen se aplica una sola vez, también con letra grande. */
    @Test fun zonaSeguraUnaSolaVez() {
        val s = conDatos("sage")
        var r by mutableStateOf(Rect.Zero)
        var letra by mutableStateOf(1f)
        var pantalla by mutableStateOf<Screen>(Screen.Home)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, letra), LocalTestSafeArea provides WindowInsets(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())) {
                Box(Modifier.testTag("raiz").requiredSize(390.dp, 760.dp)) { androidx.compose.runtime.key(pantalla) { AllThisIosApp(s, pantalla) } }
            }
        }
        fun marca(p: Screen): Rect = if (p == Screen.Home) rule.onNodeWithTag("cabecera").fetchSemanticsNode().boundsInRoot
            else rule.onNodeWithContentDescription("Volver").fetchSemanticsNode().boundsInRoot
        for (p in listOf(Screen.Home, Screen.Finance, Screen.TaskEdit(null), Screen.PhotoActions(), Screen.QuickAdd)) for (l in listOf(1f, 1.5f)) {
            pantalla = p; letra = l; r = Rect.Zero; rule.waitForIdle()
            val base = marca(p)
            val raiz = rule.onNodeWithTag("raiz").fetchSemanticsNode().boundsInRoot
            val guardar0 = if (p is Screen.TaskEdit) rule.onNodeWithTag("guardar-tarea").fetchSemanticsNode().boundsInRoot else null
            val barra0 = if (p == Screen.Home) rule.onNodeWithTag("barra-anadir").fetchSemanticsNode().boundsInRoot else null
            for ((nombre, c) in recortes) {
                // Arriba y abajo se comparan con el mismo ancho útil: en estrecho, un título o la cabecera pueden ocupar más líneas.
                r = Rect(c.left, 0f, c.right, 0f); rule.waitForIdle()
                val igual = marca(p)
                r = c; rule.waitForIdle()
                val m = marca(p); val caso = "$p, $nombre, letra $l"
                // Una vez: se desplaza exactamente lo que mide el recorte (ni menos = tapado, ni el doble).
                assertEquals(c.top, m.top - igual.top, 1.5f, "arriba: $caso")
                assertEquals(c.left, m.left - base.left, 1.5f, "izquierda: $caso")
                if (p == Screen.Home) for (b in botones.map { rule.onNodeWithContentDescription(it, useUnmergedTree = true).fetchSemanticsNode().let { n -> (n.parent ?: n).boundsInRoot } } +
                    rule.onNodeWithTag("campana", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot) {
                    assertTrue(b.top >= raiz.top + c.top && b.left >= raiz.left + c.left && b.right <= raiz.right - c.right, "botón fuera de la zona segura $b: $caso")
                }
                guardar0?.let { assertEquals(c.bottom, it.bottom - rule.onNodeWithTag("guardar-tarea").fetchSemanticsNode().boundsInRoot.bottom, 1.5f, "abajo: $caso") }
                barra0?.let { assertEquals(c.bottom, it.bottom - rule.onNodeWithTag("barra-anadir").fetchSemanticsNode().boundsInRoot.bottom, 1.5f, "barra: $caso") }
            }
        }
    }

    /** El resplandor sigue por detrás de la hora: sin raya donde empieza la lista. */
    @Test fun resplandorSinCorteEnLaZonaSegura() {
        for (tema in listOf("neon", "amethyst", "blue")) for (ancho in listOf(320, 390, 430)) {
            val s = conDatos(tema); s.update { it.copy(animationsOn = false) }
            val top = 59
            val scene = ImageComposeScene(ancho * 2, 1688, Density(2f, 1f)) {
                CompositionLocalProvider(LocalTestSafeArea provides WindowInsets(0, top * 2, 0, 68)) { AllThisIosApp(s, Screen.Home) }
            }
            var t = 0L; repeat(10) { scene.render(t); t += 16_000_000 }
            fun revisar(caso: String) {
                val px = org.jetbrains.skia.Bitmap.makeFromImage(scene.render(t))
                // A los lados de los botones también hay fondo: se mira toda la línea.
                for (x in 0 until ancho * 2) {
                    val a = px.getColor(x, top * 2 - 1); val b = px.getColor(x, top * 2)
                    for (bit in listOf(0, 8, 16)) assertTrue(kotlin.math.abs((a shr bit and 255) - (b shr bit and 255)) <= 3, "raya en x=$x: $caso, ${a.toUInt().toString(16)} y ${b.toUInt().toString(16)}")
                }
                // El resplandor sigue existiendo y llega a la zona de la hora.
                val lejos = px.getColor(4, top * 2 - 1); val cerca = px.getColor((ancho * 2 * 0.85f).toInt(), top * 2 - 1)
                assertTrue((0..2).sumOf { kotlin.math.abs((lejos shr it * 8 and 255) - (cerca shr it * 8 and 255)) } > 12, "sin resplandor: $caso")
            }
            revisar("$tema, $ancho pt")
            scene.close()
        }
    }

    /** Capturas a 320/390/430 pt, 100 % y 150 %, con el recorte dibujado (Dynamic Island) salvo a 320 (SE). */
    @Test fun capturas() {
        val out = File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-rediseno").apply { mkdirs() }
        val fase = System.getProperty("allthis.capturas.fase") ?: "despues"
        for (tema in listOf("sage", "neon", "glass-diamante", "glass-perla")) for (ancho in listOf(320, 390, 430)) for (letra in listOf(1f, 1.5f)) {
            val s = conDatos(tema, if (tema == "glass-perla") 2 else 1)
            val alto = if (ancho == 320) 568 else 844
            val top = if (ancho == 320) 20 else 59
            val scene = ImageComposeScene(ancho * 2, alto * 2, Density(2f, letra)) {
                CompositionLocalProvider(LocalTestSafeArea provides WindowInsets(0, top * 2, 0, if (ancho == 320) 0 else 68)) { AllThisIosApp(s, Screen.Home) }
            }
            var t = 0L; repeat(10) { scene.render(t); t += 16_000_000 }
            val f = File(out, "cabecera-${fase}_${tema}_$ancho-${(letra * 100).toInt()}.png")
            f.writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
            assertTrue(f.length() > 10_000, f.name)
        }
    }
}
