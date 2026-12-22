package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.Store
import com.allthis.ios.ui.IosThemes
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Before
import org.junit.Test
import java.awt.BasicStroke
import java.awt.Color
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertTrue

/** Capturas del editor con un paisaje dibujado aquí mismo. Salen en `build/capturas-editor` (fuera de git), para mirarlas a ojo. */
class CapturasEditorTest {
    private val out = File(System.getProperty("allthis.capturas.dir") ?: "build/capturas-editor").apply { mkdirs() }
    private lateinit var id: String

    private fun paisaje(): String {
        val img = BufferedImage(1200, 900, BufferedImage.TYPE_INT_RGB); val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.paint = GradientPaint(0f, 0f, Color(95, 160, 215), 0f, 560f, Color(250, 215, 175)); g.fillRect(0, 0, 1200, 560)
        g.color = Color(255, 240, 200); g.fillOval(820, 300, 130, 130)
        g.color = Color(110, 125, 150); g.fillPolygon(intArrayOf(0, 260, 470, 700, 980, 1200, 1200, 0), intArrayOf(500, 260, 430, 230, 440, 330, 600, 600), 8)
        g.paint = GradientPaint(0f, 560f, Color(60, 130, 150), 0f, 900f, Color(25, 70, 95)); g.fillRect(0, 560, 1200, 340)
        g.color = Color(200, 90, 60); g.fillPolygon(intArrayOf(360, 620, 570, 410), intArrayOf(690, 690, 750, 750), 4)
        g.color = Color(245, 240, 230); g.fillPolygon(intArrayOf(480, 480, 610), intArrayOf(470, 670, 670), 3)
        g.stroke = BasicStroke(6f); g.color = Color(70, 45, 35); g.drawLine(474, 460, 474, 690); g.dispose()
        return File(com.allthis.ios.data.AppDisk.temp(), "paisaje.jpg").also { ImageIO.write(img, "jpg", it) }.path.replace('\\', '/')
    }

    @Before fun datos() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-cap-editor").toFile().path)
        id = PhotoProjects.create(paisaje(), "Ejemplo · barco", 1000).getOrThrow().let { p ->
            PhotoProjects.save(p.copy(history = p.history.push(PhotoEdit(exposure = 0.3f, contrast = 0.2f, filter = "calido", amount = 0.8f)))); p.id
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun captura(nombre: String, tema: String, w: Int, h: Int, letra: Float, pantalla: Screen, grupo: Int? = null) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }
        val scene = ImageComposeScene(w * 2, h * 2, Density(2f, letra)) { AllThisIosApp(store, pantalla) }
        var t = 0L
        fun corre(ms: Int) { repeat(ms / 50) { t += 50_000_000; scene.render(t).close(); Thread.sleep(25) } }
        corre(1000)
        if (grupo != null) {
            // Tumbado, las herramientas están en la mitad derecha.
            val ancho = if (w > h) w else w; val x0 = if (w > h) w / 2f else 0f
            val p = Offset((x0 + (ancho - x0) * (grupo + 0.5f) / 4) * 2, (h - 26f) * 2)
            scene.sendPointerEvent(PointerEventType.Press, p); corre(50); scene.sendPointerEvent(PointerEventType.Release, p); corre(1200)
        }
        val f = File(out, "$nombre.png")
        f.writeBytes(scene.render(t + 50_000_000).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close()
        assertTrue(f.length() > 8_000, "captura vacía: $nombre")
    }

    private val grupos = listOf("editar", "color", "efectos", "exportar")

    @Test fun porTamanoYLetra() {
        listOf(320 to 568, 430 to 932).forEach { (w, h) -> listOf(1f, 1.5f, 2f).forEach { l ->
            grupos.forEachIndexed { i, g -> captura("${g}_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, Screen.PhotoProject(id), i) }
            captura("inicio_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, Screen.PhotoEditor)
        } }
        captura("tumbado_efectos", "sage", 844, 390, 1f, Screen.PhotoProject(id), 2)
    }

    @Test fun enTodosLosTemas() = IosThemes.all.forEach { captura("tema_${it.key}", it.key, 390, 844, 1f, Screen.PhotoProject(id), 2) }
}
