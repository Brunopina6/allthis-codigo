package com.allthis.ios

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.AppLogo
import com.allthis.ios.data.CountdownEvent
import com.allthis.ios.data.Format
import com.allthis.ios.ui.GlassThemes
import com.allthis.ios.ui.IosThemes
import com.allthis.ios.data.Store
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Temas de cristal y logos (encargo de Bruno del 17-dic): contraste, guardado, carrusel, logo y capturas de los 16 pares. */
class TemasCristalTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-cristal").toFile().path)
    }

    private fun contraste(a: Color, b: Color): Double {
        val (claro, oscuro) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (claro + 0.05) / (oscuro + 0.05)
    }

    // ── 1. Los de siempre no cambian; los ocho nuevos tienen nombre y clave propios ──

    @Test fun temasDeSiempreIntactosYOchoNuevos() {
        assertEquals(listOf("sage", "terracotta", "emerald", "amethyst", "blue", "neon", "classic"), AppThemes.all.map { it.key })
        assertEquals(8, GlassThemes.all.size)
        // Los 15 de antes, en su orden, y el que se añadió el 29-dic.
        assertEquals((GlassThemes.all + AppThemes.all).map { it.key to it.name }, IosThemes.all.filter { it.key != "pearl-orange" }.map { it.key to it.name })
        assertEquals(16, IosThemes.all.size)
        assertEquals(IosThemes.all.size, IosThemes.all.map { it.key }.toSet().size, "claves repetidas")
        assertEquals(IosThemes.all.size, IosThemes.all.map { it.name }.toSet().size, "nombres repetidos")
        GlassThemes.all.forEach { assertNotNull(GlassThemes.spec(it.key), it.key) }
        // Las referencias 1, 3, 5, 6 y 7 son oscuras; 2, 4 y 8, claras.
        assertEquals(listOf(true, false, true, false, true, true, true, false), GlassThemes.all.map { it.isDark })
        AppThemes.all.forEach { assertFalse(GlassThemes.isGlass(it.key)) }
    }

    // ── 2. Legibilidad: textos sobre el fondo y sobre el cristal de las tarjetas (WCAG AA) ──

    @Test fun textosLegiblesEnLosOchoTemas() {
        GlassThemes.all.forEach { t ->
            val spec = GlassThemes.spec(t.key)!!
            val fondos = spec.background + listOf(t.background, t.backgroundAlt)
            // El cristal de la tarjeta encima del fondo más desfavorable.
            val tarjetas = fondos.flatMap { f -> listOf(spec.cardTop.compositeOver(f), spec.cardBottom.compositeOver(f)) }
            (fondos + tarjetas).forEach { f ->
                assertTrue(contraste(t.ink, f) >= 4.5, "${t.name}: texto ${contraste(t.ink, f)}")
                assertTrue(contraste(t.inkSoft, f) >= 4.5, "${t.name}: texto suave ${contraste(t.inkSoft, f)}")
                assertTrue(contraste(t.heading, f) >= 4.5, "${t.name}: títulos ${contraste(t.heading, f)}")
                assertTrue(contraste(t.accent, f) >= 3.0, "${t.name}: enlaces y acento ${contraste(t.accent, f)}")
            }
            // Superficies opacas (menús, hojas y diálogos) y el texto de los botones.
            assertTrue(contraste(t.ink, t.surface) >= 4.5, "${t.name}: texto en menús")
            assertTrue(contraste(t.onAccent, t.accent) >= 4.5, "${t.name}: texto de botón ${contraste(t.onAccent, t.accent)}")
            assertEquals(1f, t.surface.alpha, "${t.name}: los menús y diálogos deben ser opacos")
        }
    }

    // ── 3. Guardado: tema y logo vuelven al abrir; lo desconocido se ve por defecto sin borrar lo guardado ──

    @Test fun temaYLogoSeGuardanYSonIndependientes() {
        val s = Store()
        assertEquals(AppLogo.MAIN, s.data.value.logo)
        s.setTheme("glass-diamante")
        s.setLogo(AppLogo.ALT)
        val otra = Store().data.value
        assertEquals("glass-diamante", otra.themeKey)
        assertEquals(AppLogo.ALT, otra.logo)
        // Cambiar de tema no toca el logo, ni al revés.
        s.setTheme("neon")
        assertEquals(AppLogo.ALT, Store().data.value.logo)
        s.setLogo(AppLogo.MAIN)
        assertEquals("neon", Store().data.value.themeKey)
        // Un logo desconocido (versión futura) se guarda como el 1; un tema desconocido se ve como el Clásico y no se borra.
        s.setLogo(7)
        assertEquals(AppLogo.MAIN, s.data.value.logo)
        assertEquals(AppLogo.MAIN, AppLogo.normalized(9))
        s.update { it.copy(themeKey = "tema-del-futuro") }
        assertEquals("classic", IosThemes.byKey(Store().data.value.themeKey).key)
        assertEquals("tema-del-futuro", Store().data.value.themeKey)
    }

    @Test fun datosAnterioresSinLogoSeLeen() {
        val dir = File(System.getProperty("allthis.ios.dir")).apply { mkdirs() }
        // Un archivo de la 0.16.0: sin el campo «logo».
        File(dir, Store.FILE).writeText("""{"version":1,"themeKey":"emerald","notes":[{"id":"n1","title":"Nota de ejemplo","body":"","createdAt":1,"updatedAt":1}]}""")
        val d = Store().data.value
        assertEquals("emerald", d.themeKey)
        assertEquals(AppLogo.MAIN, d.logo)
        assertEquals("Nota de ejemplo", d.notes.single().title)
    }

    // ── 4. Carrusel: mirar no cambia nada; «Cancelar» vuelve; «Aplicar» cambia y se guarda ──

    @Test fun carruselAplicaYCancela() {
        val store = Store()
        store.setTheme("sage")
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("carrusel-temas"))
        rule.onNodeWithTag("carrusel-temas").assertIsDisplayed()
        rule.onNodeWithTag("tema-sage").assertIsSelected()
        TemaEnCarrusel.ir(rule, "Perla")
        assertEquals("sage", store.data.value.themeKey, "solo mirar no cambia el tema")
        rule.onNodeWithTag("tema-cancelar").performClick()
        rule.waitForIdle()
        assertEquals("Salvia", TemaEnCarrusel.visto(rule))
        assertEquals("sage", store.data.value.themeKey)
        TemaEnCarrusel.aplicar(rule, "Prisma")
        assertEquals("glass-prisma", store.data.value.themeKey)
        assertEquals("glass-prisma", Store().data.value.themeKey)
        assertEquals("glass-prisma", ThemeState.current.key)
        rule.onNodeWithTag("tema-glass-prisma").assertIsSelected()
    }

    // ── 5. Logo: elegir el 2, volver al 1; el icono del sistema es aparte y aquí (ordenador) se dice que no se puede ──

    @Test fun logoSeEligeYVuelveAlUno() {
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Settings) }
        val lista = rule.onAllNodes(hasScrollAction()).onFirst()
        lista.performScrollToNode(hasTestTag("ajustes-logo"))
        rule.onNodeWithTag("logo-1").assertIsSelected()
        rule.onNodeWithTag("icono-no-disponible").assertExists()
        rule.onNodeWithTag("logo-2").performClick()
        rule.waitForIdle()
        assertEquals(AppLogo.ALT, store.data.value.logo)
        rule.onNodeWithTag("logo-2").assertIsSelected()
        lista.performScrollToNode(hasTestTag("logo-volver"))
        rule.onNodeWithTag("logo-volver").performClick()
        rule.waitForIdle()
        assertEquals(AppLogo.MAIN, store.data.value.logo)
        assertEquals(AppLogo.MAIN, Store().data.value.logo)
    }

    @Test fun cabeceraEnseñaElLogoElegidoEnTemasAntiguosYNuevos() {
        val store = Store()
        store.update { it.copy(themeKey = "sage", logo = 2) }
        rule.setContent { AllThisIosApp(store, Screen.Home) }
        rule.onNodeWithTag("marca-logo-2", useUnmergedTree = true).assertExists()
        store.update { it.copy(themeKey = "glass-aurora", logo = 1) }
        rule.waitForIdle()
        rule.onNodeWithTag("marca-logo-1", useUnmergedTree = true).assertExists()
    }

    // ── 6. Capturas: los 8 temas con los 2 logos (16 pares) y los de siempre, con datos ficticios ──

    @Test fun capturasDeLosDieciseisPares() {
        val out = File(System.getProperty("allthis.capturas.dir") ?: "build/temas-cristal").apply { mkdirs() }
        val today = Format.today()
        fun preparar(store: Store, theme: AppTheme, logo: Int) = store.update {
            it.copy(
                themeKey = theme.key, logo = logo, animationsOn = false, userName = "Prueba",
                events = listOf(
                    CountdownEvent("e1", "Ejemplo · mudanza", start = today.plus(-300, DateTimeUnit.DAY).toString(), date = today.plus(41, DateTimeUnit.DAY).toString()),
                    CountdownEvent("e2", "Ejemplo · viaje", start = today.plus(-60, DateTimeUnit.DAY).toString(), date = today.plus(282, DateTimeUnit.DAY).toString()),
                ),
            )
        }
        var n = 0
        (GlassThemes.all.flatMap { t -> AppLogo.all.map { t to it } } + AppThemes.all.map { it to AppLogo.MAIN }).forEach { (t, logo) ->
            System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-cap").toFile().path)
            val store = Store()
            store.addTask("Ejemplo · revisar seguro", today.toString())
            store.saveNote(null, "Ejemplo · ideas", "Dato ficticio")
            store.addMovement(9100, false, "Comida", "Ejemplo", today.toString())
            preparar(store, t, logo)
            // iPhone 13 Pro Max: 428 x 926 puntos, 3x.
            val scene = Escena(1284, 2778, Density(3f)) { AllThisIosApp(store, Screen.Home) }
            val file = File(out, "${t.key}_logo$logo.png")
            file.writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
            assertTrue(file.length() > 50_000, "captura vacía: ${file.name}")
            n++
        }
        assertEquals(16 + 7, n)
    }

    /** Revisión de Codex (18-dic): título largo a 320 puntos de ancho y letra al 150 % a 430, en los 8 temas de cristal. */
    @Test fun capturasTituloLargoYLetraGrande() {
        val out = File(System.getProperty("allthis.capturas.dir") ?: "build/temas-cristal").apply { mkdirs() }
        val today = Format.today()
        var n = 0
        GlassThemes.all.forEach { t ->
            listOf(Triple("_largo320", 320, 1f), Triple("_letra150", 430, 1.5f)).forEach { (suffix, widthPt, font) ->
                System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-cap").toFile().path)
                val store = Store()
                store.addTask("Ejemplo · llamar al seguro del coche para cambiar la póliza antes de fin de mes", today.toString())
                store.update {
                    it.copy(
                        themeKey = t.key, logo = AppLogo.MAIN, animationsOn = false, userName = "Prueba",
                        events = listOf(
                            CountdownEvent("e1", "Ejemplo · mudanza al piso nuevo con todas las cajas y la furgoneta alquilada",
                                start = today.plus(-300, DateTimeUnit.DAY).toString(), date = today.plus(41, DateTimeUnit.DAY).toString()),
                        ),
                    )
                }
                val scene = Escena(widthPt * 3, 2400, Density(3f, font)) { AllThisIosApp(store, Screen.Home) }
                val file = File(out, "${t.key}$suffix.png")
                file.writeBytes(scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes)
                scene.close()
                assertTrue(file.length() > 50_000, "captura vacía: ${file.name}")
                n++
            }
        }
        assertEquals(16, n)
    }
}
