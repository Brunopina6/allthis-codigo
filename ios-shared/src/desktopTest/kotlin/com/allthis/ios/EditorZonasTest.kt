package com.allthis.ios

import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.PhotoDetail
import com.allthis.ios.data.PhotoEdit
import com.allthis.ios.data.PhotoEngine
import com.allthis.ios.data.PhotoGeometry
import com.allthis.ios.data.PhotoLooks
import com.allthis.ios.data.PhotoProject
import com.allthis.ios.data.PhotoProjects
import com.allthis.ios.data.PhotoTone
import com.allthis.ios.data.PhotoZone
import com.allthis.ios.data.ZoneKind
import com.allthis.ios.data.ZoneMap
import com.allthis.ios.data.ZoneView
import com.allthis.ios.data.zoneNames
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Bloque 2d del editor de fotos: ajustes por zonas. La cuenta, su sitio en la foto y lo que llega al archivo. */
class EditorZonasTest {
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-zonas").toFile().path); PhotoEngine.failWith = null }

    private val oval = PhotoZone(x = 0.25f, y = 0.5f, w = 0.1f, h = 0.2f, soft = 0f, exposure = 1f)

    /** Gris liso: lo que cambie lo ha hecho la zona. */
    private fun gris(w: Int, h: Int, v: Int = 100): String { val im = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); im.createGraphics().apply { color = Color(v, v, v); fillRect(0, 0, w, h); dispose() }; return File(AppDisk.temp(), "gris-${System.nanoTime()}.png").also { ImageIO.write(im, "png", it) }.path.replace('\\', '/') }
    private fun dibuja(path: String, e: PhotoEdit, side: Int = 0): BufferedImage { val (w, h) = PhotoEngine.size(path)!!; val o = AppDisk.temp() + "/sale-${System.nanoTime()}.jpg"; assertNull(PhotoEngine.render(path, PhotoGeometry.plan(w, h, e, side), 1f, o)); return ImageIO.read(File(o)) }
    private fun BufferedImage.en(x: Double, y: Double) = getRGB((x * width).toInt().coerceIn(0, width - 1), (y * height).toInt().coerceIn(0, height - 1)).let { (it shr 8) and 255 }

    @Test fun elPesoVaDeDentroAFuera() {
        val z = PhotoZone(w = 0.2f, h = 0.1f, soft = 0.5f)
        assertEquals(1f, ZoneMap.weight(z, 0.0, 0.0)); assertEquals(1f, ZoneMap.weight(z, 0.1, 0.0)); assertEquals(0.5f, ZoneMap.weight(z, 0.15, 0.0), 0.001f); assertEquals(0.5f, ZoneMap.weight(z, 0.0, 0.075), 0.001f); assertEquals(0f, ZoneMap.weight(z, 0.201, 0.0)); assertEquals(0f, ZoneMap.weight(z, 0.0, 0.11))
        assertEquals(0f, ZoneMap.weight(z.copy(invert = true), 0.0, 0.0)); assertEquals(1f, ZoneMap.weight(z.copy(invert = true), 1.0, 0.0))
        val f = PhotoZone(ZoneKind.FADE, w = 0.1f); assertEquals(listOf(1f, 1f, 0.5f, 0f, 0f), listOf(-1.0, -0.1, 0.0, 0.1, 1.0).map { (ZoneMap.weight(f, 0.7, it) * 10_000).toInt() / 10_000f })
        // Sin borde suave tampoco hay una división por cero ni un salto fuera de 0 a 1.
        for (i in 0..200) assertTrue(ZoneMap.weight(z.copy(soft = 0f), i / 1000.0, 0.0) in 0f..1f)
    }

    @Test fun soloCambiaDentroYElGiroCuentaEnPixeles() {
        val f = gris(800, 400); val im = dibuja(f, PhotoEdit(zones = listOf(oval)))
        // El óvalo mide 80 × 160 píxeles hacia cada lado desde (200, 200).
        assertEquals(100, im.en(0.75, 0.5)); assertEquals(200, im.en(0.25, 0.5)); assertEquals(200, im.en(130 / 800.0, 0.5)); assertEquals(100, im.en(110 / 800.0, 0.5)); assertEquals(200, im.en(0.25, 50 / 400.0)); assertEquals(100, im.en(0.25, 30 / 400.0))
        val girado = dibuja(f, PhotoEdit(zones = listOf(oval.copy(angle = 90f)))); assertEquals(200, girado.en(50 / 800.0, 0.5)); assertEquals(100, girado.en(0.25, 100 / 400.0))
        val alReves = dibuja(f, PhotoEdit(zones = listOf(oval.copy(invert = true)))); assertEquals(100, alReves.en(0.25, 0.5)); assertEquals(200, alReves.en(0.75, 0.5))
    }

    @Test fun recortarOGirarNoLaMueveDeLaFoto() {
        val f = gris(800, 600); val z = PhotoZone(x = 0.3f, y = 0.6f, w = 0.3f, h = 0.18f, angle = 25f, soft = 0.6f, exposure = 1f, saturation = 0.3f); val base = dibuja(f, PhotoEdit(zones = listOf(z)))
        for (e in listOf(PhotoEdit(turns = 1), PhotoEdit(flip = true, turns = 3), PhotoEdit(straighten = 12f, zoom = 1.3f, cx = 0.2f, cy = 0.7f), PhotoEdit(aspect = "1:1", flip = true, straighten = -20f))) {
            val im = dibuja(f, e.copy(zones = listOf(z))); val v = ZoneView(800, 600, e); var n = 0; var worst = 0
            for (i in 1..39) for (j in 1..39) { val (px, py) = v.toPhoto(i / 40f, j / 40f); if (px in 0.01f..0.99f && py in 0.01f..0.99f) { n++; worst = maxOf(worst, abs(im.en(i / 40.0, j / 40.0) - base.en(px.toDouble(), py.toDouble()))) } }
            assertTrue(n > 700 && worst <= 5, "$worst en $n puntos: $e")
        }
    }

    @Test fun laVistaPreviaYElTrozoAl100SonLoQueSeExporta() {
        val p = PhotoProjects.create(gris(3200, 2400), "Ficticia", 1000).getOrThrow(); val e = PhotoEdit(turns = 1, zones = listOf(oval.copy(soft = 0.7f, angle = 30f), PhotoZone(ZoneKind.FADE, y = 0.8f, w = 0.1f, angle = 200f, exposure = -1f)), detail = PhotoDetail(vignette = -0.5f))
        val entera = AppDisk.temp() + "/entera.jpg"; assertNull(PhotoEngine.render(PhotoProjects.original(p), PhotoGeometry.plan(p.width, p.height, e), 1f, entera)); val big = ImageIO.read(File(entera))
        val chica = AppDisk.temp() + "/chica.jpg"; assertNull(PhotoProjects.renderSmall(p, e, 600, 1f, chica)); val small = ImageIO.read(File(chica)); var worst = 0
        for (i in 1..49) for (j in 1..49) worst = maxOf(worst, abs(small.en(i / 50.0, j / 50.0) - big.en(i / 50.0, j / 50.0))); assertTrue(worst <= 3, "vista previa: $worst")
        val trozo = AppDisk.temp() + "/trozo.jpg"; assertNull(PhotoProjects.renderClose(p, e, com.allthis.ios.data.PhotoWindow(700, 500, 400, 300), trozo)); val t = ImageIO.read(File(trozo)); worst = 0
        for (x in 0 until 400 step 9) for (y in 0 until 300 step 7) worst = maxOf(worst, abs(((t.getRGB(x, y) shr 8) and 255) - ((big.getRGB(700 + x, 500 + y) shr 8) and 255))); assertTrue(worst <= 3, "al 100 %: $worst")
    }

    @Test fun elColorDeLaZonaEsElDeLaFotoEntera() {
        // Una zona que lo tapa todo da lo mismo que ese ajuste puesto a la foto.
        val f = FotoFicticia.archivo(300, 200); val toda = PhotoZone(w = 1.5f, h = 1.5f, soft = 0f, exposure = 0.4f, contrast = 0.3f, saturation = -0.4f, warmth = 0.6f, highlights = -0.7f, shadows = 0.8f)
        val a = dibuja(f, PhotoEdit(zones = listOf(toda))); val b = dibuja(f, PhotoEdit(exposure = 0.4f, contrast = 0.3f, saturation = -0.4f, warmth = 0.6f, tone = PhotoTone(highlights = -0.7f, shadows = 0.8f)))
        for (x in 5 until 300 step 11) for (y in 5 until 200 step 9) for (s in listOf(16, 8, 0)) assertTrue(abs(((a.getRGB(x, y) shr s) and 255) - ((b.getRGB(x, y) shr s) and 255)) <= 3, "$x,$y")
    }

    @Test fun sigueAlDedoTambienGiradaYEnEspejo() {
        for (e in listOf(PhotoEdit(), PhotoEdit(turns = 1), PhotoEdit(flip = true, turns = 2, straighten = 15f), PhotoEdit(aspect = "9:16", zoom = 2f))) {
            val v = ZoneView(800, 600, e); val z = v.start(ZoneKind.OVAL); val (x, y) = v.toView(z.x, z.y); assertEquals(0.5f, x, 0.001f); assertEquals(0.5f, y, 0.001f)
            val m = v.move(z, 0.1f, -0.05f); val (x2, y2) = v.toView(m.x, m.y); assertEquals(0.6f, x2, 0.001f, "$e"); assertEquals(0.45f, y2, 0.001f, "$e")
            // La nueva cabe en lo que se ve, y el degradado empieza actuando por arriba.
            assertTrue(v.lines(z).flatten().all { it.first in 0f..1f && it.second in 0f..1f }, "$e"); val d = v.start(ZoneKind.FADE); val l = v.lines(d); assertTrue(l[0].all { it.second < 0.4f } && l[2].all { it.second > 0.4f }, "$e ${l.map { r -> r.map { it.second } }}")
            // Girar con dos dedos: el punto de la derecha baja, se mire como se mire la foto.
            val largo = z.copy(w = 0.2f, h = 0.05f); fun punta(q: PhotoZone) = v.lines(q)[0].maxBy { hypot((it.first - 0.5) * PhotoGeometry.plan(800, 600, e).width, (it.second - 0.5) * PhotoGeometry.plan(800, 600, e).height) * if (it.first > 0.5f) 1 else 0 }
            assertTrue(punta(v.pinch(largo, 1f, 20f)).second > punta(largo).second + 0.01f, "$e")
        }
        val v = ZoneView(800, 600, PhotoEdit()); val z = PhotoZone(w = 0.4f, h = 0.1f); val g = v.size(z, 100f); assertEquals(1.5f, g.w); assertEquals(4f, g.w / g.h, 0.01f); val c = v.size(z, 0.0001f); assertEquals(PhotoZone.MIN, c.h, 0.0001f); assertEquals(4f, c.w / c.h, 0.01f)
    }

    @Test fun losMandosHablanDeLoQueSeVe() {
        for (e in listOf(PhotoEdit(), PhotoEdit(turns = 1), PhotoEdit(turns = 3, flip = true), PhotoEdit(turns = 2, flip = true, straighten = 10f), PhotoEdit(flip = true))) {
            val v = ZoneView(800, 600, e); val z = PhotoZone(x = 0.3f, y = 0.6f, angle = 25f); val (x, y) = v.seen(z); val igual = v.place(z, x, y); assertEquals(z.x, igual.x, 0.0001f); assertEquals(z.y, igual.y, 0.0001f)
            val a = v.toView(z.x, z.y); val d = v.place(z, x + 0.1f, y).let { v.toView(it.x, it.y) }; val b = v.place(z, x, y + 0.1f).let { v.toView(it.x, it.y) }
            assertTrue(d.first > a.first + 0.05f, "a la derecha: $e"); assertTrue(b.second > a.second + 0.05f, "abajo: $e")
            // Recién puesta se ve recta, y así lo dice. Dejarla recta la deja recta.
            assertEquals(0f, v.seenAngle(v.start(ZoneKind.FADE)), 0.01f); val r = v.turn(z.copy(kind = ZoneKind.FADE), 0f); val l = v.lines(r)[1]; assertEquals(l[0].second, l[1].second, 0.001f, "$e"); assertTrue(v.lines(r)[0][0].second < l[0].second); assertEquals(40f, v.seenAngle(v.turn(z, 40f)), 0.01f)
        }
    }

    @Test fun elTopeDelGiroNoSaltaAlOtroLado() { for (e in listOf(PhotoEdit(straighten = 26.875391f), PhotoEdit(turns = 1, straighten = -28.430504f))) { val v = ZoneView(800, 600, e); assertEquals(180f, v.seenAngle(v.turn(PhotoZone(), 180f)), 0.01f) } }

    @Test fun noSaleDeSusLimitesYVaConLaFoto() {
        val n = Float.NaN; val z = PhotoZone(x = n, y = 9f, w = -1f, h = n, angle = 540f, soft = n, exposure = 9f, shadows = n).clamped(); assertEquals(PhotoZone(x = 0.5f, y = 1f, w = PhotoZone.MIN, h = 0.25f, angle = 180f, exposure = 2f), z)
        assertEquals(PhotoZone.LIMIT, PhotoEdit(zones = List(20) { oval }).clamped().zones.size); assertEquals(listOf("Óvalo 1", "Degradado 1", "Óvalo 2"), zoneNames(listOf(oval, PhotoZone(ZoneKind.FADE), oval)))
        val e = PhotoEdit(turns = 1, zones = listOf(oval)); assertTrue(!e.isOriginal); assertEquals(e.zones, e.withoutShape().zones); assertEquals(e.zones, e.turned(true).mirrored().zones); assertTrue(e.look().zones.isEmpty()); assertEquals(e.zones, e.wearing(PhotoEdit(exposure = 1f, zones = List(3) { oval })).zones)
        PhotoLooks.copy(e.copy(exposure = 1f)); assertEquals(PhotoEdit(exposure = 1f), PhotoLooks.copied.value); PhotoLooks.copy(null)
        // Sin cambios dentro no hay pasada que hacer. Un proyecto de antes, sin zonas, se abre igual.
        assertNull(PhotoGeometry.plan(100, 100, PhotoEdit(zones = listOf(PhotoZone()))).zones); assertEquals(PhotoEdit(exposure = 1f), Json { ignoreUnknownKeys = true }.decodeFromString<PhotoEdit>("""{"exposure":1.0}"""))
        val p = PhotoProjects.create(gris(40, 30), "Ficticia", 1000).getOrThrow(); PhotoProjects.save(p.copy(history = p.history.push(e))).getOrThrow(); assertEquals(e.clamped(), PhotoProjects.load(p.id).project!!.history.current)
    }
}
