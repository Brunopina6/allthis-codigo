package com.allthis.ios

import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.CaseLab
import com.allthis.ios.data.CasePic
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.KeptCuts
import com.allthis.ios.data.PhotoCases
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoProjects
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.Executors
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Los casos que también ejecuta el iPhone simulado (PhotoCheck.kt), aquí con el motor del ordenador. */
class CasosDeFotoTest {
    private class Pc(override val ui: kotlin.coroutines.CoroutineContext) : CaseLab {
        private var n = 0; override val turns = false
        private fun file(ext: String) = File(AppDisk.temp(), "caso-${n++}.$ext").apply { parentFile.mkdirs() }
        override fun photo(w: Int, h: Int, turned: Boolean, other: Boolean): String {
            val i = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); val g = i.createGraphics()
            fun box(x: Double, y: Double, s: Double, c: Color) { g.color = c; g.fillRect((x * w).roundToInt(), (y * h).roundToInt(), (s * w).roundToInt(), (s * h).roundToInt()) }
            val four = listOf(Color(200, 40, 40), Color(40, 160, 40), Color(40, 40, 200), Color(200, 200, 40)).let { if (other) it.reversed() else it }
            box(0.0, 0.0, 1.0, if (other) Color(40, 40, 40) else Color(110, 110, 110)); four.forEachIndexed { k, c -> box(k % 2 * 0.7, k / 2 * 0.7, 0.3, c) }; g.dispose()
            // Girada un cuarto a la izquierda, con «girar a la derecha para verla» apuntado (EXIF 6).
            val s = if (!turned) i else BufferedImage(h, w, BufferedImage.TYPE_INT_RGB).also { r -> for (y in 0 until h) for (x in 0 until w) r.setRGB(y, w - 1 - x, i.getRGB(x, y)) }
            val f = file("jpg"); ImageIO.write(s, "jpg", f); if (turned) f.writeBytes(f.readBytes().let { b -> b.copyOf(2) + EXIF6 + b.copyOfRange(2, b.size) }); return f.path.replace('\\', '/')
        }
        override fun half(w: Int, h: Int): String { val i = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); for (y in 0 until h) for (x in w / 2 until w) i.setRGB(x, y, 0xFFF08214.toInt()); val f = file("png"); ImageIO.write(i, "png", f); return f.path.replace('\\', '/') }
        override fun read(path: String, side: Int): CasePic? {
            val i = ImageIO.read(File(path)) ?: return null; val k = minOf(1.0, side.toDouble() / maxOf(i.width, i.height)); val w = (i.width * k).roundToInt(); val h = (i.height * k).roundToInt()
            val o = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); val g = o.createGraphics(); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); g.drawImage(i, 0, 0, w, h, null); g.dispose()
            return CasePic(w, h, o.getRGB(0, 0, w, h, null, 0, w), i.width, i.height)
        }
        override fun memory() = 0L
    }

    @Test fun losMismosCasosQueEnElIphoneSimulado() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-casos").toFile().path); PhotoEngine.failWith = null; AppDisk.fakeSpace = null
        val hilo = Executors.newSingleThreadExecutor(); val dicho = mutableListOf<String>(); var fotos = 0
        try {
            val out = System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { File(it, "casos").apply { mkdirs() } }
            val mal = runBlocking { PhotoCases(Pc(hilo.asCoroutineDispatcher()), { println(it); dicho += it }, { n, c -> fotos++; if (out != null) ImageIO.write(BufferedImage(c.w, c.h, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, c.w, c.h, c.px, 0, c.w) }, "png", File(out, "${n.replace(' ', '-')}.png")) }).run(listOf(4032 to 3024)) }
            assertEquals(0, mal, dicho.filter { it.startsWith("FALLO") }.joinToString("\n")); assertEquals(53, fotos)
            // Los nombres que espera la prueba del iPhone simulado: una errata se vería aquí, no allí.
            val swift = File("../iosApp/AllThisUITests/PhotoLayersTests.swift").readText().substringAfter("for name in [").substringBefore("] {"); val names = Regex("\"([^\"]+)\"").findAll(swift).map { it.groupValues[1] }.toList() - setOf("foto tumbada", "49 MP"); assertTrue(names.size > 40)
            assertEquals(emptyList(), names.filter { n -> dicho.none { it.startsWith("OK $n:") } }); assertTrue(KeptCuts.state.value.list!!.isEmpty()); assertTrue(PhotoProjects.list().isEmpty() && DesignProjects.list().isEmpty(), "sin restos")
        } finally { hilo.shutdown() }
    }

    private companion object {
        /** Solo la etiqueta de orientación, con valor 6. */
        val EXIF6 = intArrayOf(0xFF, 0xE1, 0, 34, 0x45, 0x78, 0x69, 0x66, 0, 0, 0x4D, 0x4D, 0, 42, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, 6, 0, 0, 0, 0, 0, 0).map { it.toByte() }.toByteArray()
    }
}
