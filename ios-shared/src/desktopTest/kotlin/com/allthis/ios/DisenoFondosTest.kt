package com.allthis.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.data.PhotoOverlay
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.DesignBack
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignKitData
import com.allthis.ios.data.DesignMotif
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignProjects
import com.allthis.ios.data.DesignShadow
import com.allthis.ios.data.DesignShape
import com.allthis.ios.data.DesignStyle
import com.allthis.ios.data.DesignTexts
import com.allthis.ios.data.DesignTones
import com.allthis.ios.data.KitColors
import com.allthis.ios.data.Designs
import com.allthis.ios.data.ReadyBack
import com.allthis.ios.data.Store
import com.allthis.ios.data.box
import com.allthis.ios.data.isGroup
import com.allthis.ios.data.receive
import com.allthis.ios.data.withBackground
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.MotifPaint
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Catálogo creativo, entrega 4: fondos con motivo o textura y textos con diseño. */
class DisenoFondosTest {
    @get:Rule val rule = createComposeRule()
    private val out = File("build/capturas-fondos").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-fondos").toFile().path); AppDisk.fakeSpace = null }

    private lateinit var m: TextMeasurer; private lateinit var letras: FontFamily.Resolver
    private fun medidor() { rule.setContent { m = rememberTextMeasurer(); letras = LocalFontFamilyResolver.current }; rule.waitForIdle() }
    private fun imagen(p: DesignPage, w: Int, h: Int = w * p.height / p.width) = DesignDraw.bitmap(p, w, h, false, { null }, m)
    private fun pinta(p: DesignPage, w: Int): PixelMap = imagen(p, w).toPixelMap()
    private fun PixelMap.media() = buffer.sumOf { ((it shr 16) and 255) + ((it shr 8) and 255) + (it and 255) } / 3.0 / buffer.size
    private fun hoja(n: String, l: List<ImageBitmap>, cols: Int) { val w = l.maxOf { it.width } + 8; val h = l.maxOf { it.height } + 8; val b = ImageBitmap(w * cols, h * ((l.size + cols - 1) / cols)); val c = Canvas(b); c.drawRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), Paint().apply { color = Color.Gray })
        l.forEachIndexed { i, x -> c.drawImage(x, androidx.compose.ui.geometry.Offset(4f + i % cols * w, 4f + i / cols * h), Paint()) }; File(out, "$n.png").writeBytes(Image.makeFromBitmap(b.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }

    /** Cada motivo se ve, no lo tapa todo, llega a las cuatro esquinas o a donde le toca y sale igual de grande en el archivo. */
    @Test fun cadaMotivoSeVeYSaleIgualAlExportar() {
        medidor(); val mal = mutableListOf<String>(); val vistos = mutableMapOf<Int, String>()
        for (x in DesignMotif.entries) for ((w, h) in listOf(1080 to 1080, 1080 to 1920, 1920 to 1080)) for (s in listOf(0f, 0.4f, 1f)) { val p = DesignPage(w, h, 0xFFFFFFFF, back = DesignBack(x, 0xFF000000, 1f, s)); val a = pinta(p, w / 2); val n = "$x ${w}x$h $s"
            val tinta = 255 - a.media(); if (tinta < 5 || tinta > 215) mal += "$n: tinta $tinta"
            if (x != DesignMotif.BLOBS && x != DesignMotif.HILLS) { val q = a.height / 3; for (t in 0..2) { var con = 0; for (y in t * q until (t + 1) * q) for (z in 0 until a.width) if (a[z, y].red < 0.97f) con++; if (con < 20) mal += "$n: vacío en el tercio $t" } }
            val b = pinta(p, w); if (abs(b.media() - a.media()) > 6) mal += "$n: en pequeño ${a.media()}, en grande ${b.media()}"
            if (s == 0.4f && w == h) vistos.put(a.buffer.contentHashCode(), n)?.let { mal += "$n igual que $it" } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }

    /** Los nuevos van detrás: el puesto decide el azar de cada uno. Aquí se mira el orden, no el dibujo. */
    @Test fun losDeAntesSiguenEnSuPuesto() {
        assertEquals("DOTS STRIPES DIAGONAL GRID GINGHAM CHECKER WAVES ZIGZAG SCALES HEX TRIANGLES HEARTS FLOWERS LEAVES STARS CONFETTI TERRAZZO BUBBLES BLOBS HILLS RAYS RINGS PAPER LINEN GRAIN", DesignMotif.entries.take(25).joinToString(" ") { it.name })
        assertEquals("LEAK PINK SUN PRISM BOKEH SPARKLE FOG SNOW RAIN CONFETTI HEARTS DUST PAPER CANVAS SCAN GLITCH DOTS", PhotoOverlay.entries.take(17).joinToString(" ") { it.name })
        medidor(); for (x in DesignMotif.entries) { fun con(s: Int) = pinta(DesignPage(600, 600, 0xFFFFFFFF, back = DesignBack(x, 0xFF000000, seed = s)), 300).buffer.contentHashCode()
            assertEquals(con(1), con(1)); assertEquals(x.random, con(1) != con(2), "$x") }
        assertEquals(ReadyBack.all.size, ReadyBack.all.map { it.id }.toSet().size); assertEquals(DesignMotif.entries.size, DesignMotif.entries.map { it.label }.toSet().size)
    }

    /** Los nuevos llenan el lienzo, sea cual sea su forma y su disposición: ningún noveno queda liso. */
    @Test fun losNuevosLleganATodasPartes() {
        medidor(); val mal = mutableListOf<String>()
        for (x in DesignMotif.entries.filter { it >= DesignMotif.BRICKS }) for ((w, h) in listOf(1080 to 1080, 1920 to 1080, 1080 to 1920, 16000 to 64, 64 to 16000)) for (z in listOf(0f, 0.5f, 1f)) for (s in if (x.random) (if (maxOf(w, h) > 9000) 1..3 else 1..60) else 1..1) { val a = imagen(DesignPage(w, h, 0xFFFFFFFF, back = DesignBack(x, 0xFF000000, 1f, z, s)), if (w > 9000) 8000 else if (h > 9000) 32 else 270, if (w > 9000) 32 else if (h > 9000) 8000 else 270 * h / w).toPixelMap()
            val largo = maxOf(w, h) > 9000; val nx = if (w > h && largo) 40 else if (largo) 1 else 3; val ny = if (h > w && largo) 40 else if (largo) 1 else 3
            for (j in 0 until ny) for (i in 0 until nx) { var con = 0; for (y in j * a.height / ny until (j + 1) * a.height / ny) for (q in i * a.width / nx until (i + 1) * a.width / nx) if (a[q, y].red < 0.985f) con++; if (con < 8) mal += "$x ${w}x$h $z semilla $s: $i,$j con $con" } }
        assertTrue(mal.isEmpty(), "${mal.size}\n" + mal.take(60).joinToString("\n"))
    }

    /** La junta de una textura no se nota: el salto entre dos cuadros es como el de dentro. */
    @Test fun lasTexturasNoTienenJunta() {
        medidor(); for (x in listOf(DesignMotif.PAPER, DesignMotif.LINEN, DesignMotif.GRAIN, DesignMotif.CORK, DesignMotif.DENIM)) { val a = pinta(DesignPage(1100, 1100, 0xFFFFFFFF, back = DesignBack(x, 0xFF000000, 1f, 0.3f / 2.3f)), 1100)
            fun salto(c: Int) = (0 until 1100).sumOf { abs(a[c, it].red - a[c - 1, it].red).toDouble() } / 1100
            val dentro = (100..240).map(::salto); assertTrue(salto(256) <= dentro.max() * 1.15, "$x: ${salto(256)} frente a ${dentro.max()}")
            fun baja(c: Int) = (0 until 1100).sumOf { abs(a[it, c].red - a[it, c - 1].red).toDouble() } / 1100
            val alto = (100..240).map(::baja); assertTrue(baja(256) <= alto.max() * 1.15, "$x, de arriba abajo: ${baja(256)} frente a ${alto.max()}") }
    }

    @Test fun seGuardaSeLimitaYCambiaConElEstilo() {
        val p = DesignProjects.create("X", 1000, 1000).getOrThrow(); val b = DesignBack(DesignMotif.LEAVES, 0xFF336699, 0.5f, 0.7f, 4); DesignProjects.save(p.copy(history = p.history.push(p.page.copy(back = b)))).getOrThrow(); assertEquals(b, DesignProjects.load(p.id).project!!.page.back)
        DesignBack(DesignMotif.DOTS, 0, Float.NaN, 9f).sane().let { assertEquals(1f, it.amount); assertEquals(1f, it.size) }
        medidor(); pinta(DesignPage(64, 6400, null, back = DesignBack(DesignMotif.DOTS, 0xFF000000, 1f, -5f)), 64)
        assertEquals(b, listOf(DesignPage(10, 10), DesignPage(10, 10, back = b)).withBackground(DesignPage(10, 10, back = b)).first().back)
        // Con «Mi estilo», el motivo toma sus colores y no destaca más que antes: el texto se sigue leyendo.
        val kit = DesignKitData(colors = listOf(0xFF102040, 0xFFE0B040, 0xFFFFFFFF)); val texto = DesignItem(1, DesignKind.TEXT, 500f, 500f, 800f, 100f, text = "Hola", color = 0xFF1A1A1A)
        for (r in ReadyBack.all) { val antes = r.on(DesignPage(1000, 1000, items = listOf(texto))); val q = kit.on(listOf(antes)).single(); val c = antes.back ?: continue; assertTrue(DesignTones.contrast(q.back!!.color, q.background!!) <= maxOf(DesignTones.contrast(c.color, antes.background!!), 1.15) + 0.01, r.name) }
        // Y se sigue viendo, también al repetirlo.
        for (l in Designs.palettes.map { it.second } + listOf(kit.colors, listOf(0xFF3F6E46))) for (r in ReadyBack.all) { var q = r.on(DesignPage(1000, 1000, items = listOf(texto))); val c = q.back ?: continue; val era = DesignTones.contrast(c.color, q.background!!)
            repeat(3) { n -> q = DesignKitData(colors = l).on(listOf(q)).single(); val k = DesignTones.contrast(q.back!!.color, q.background!!); assertTrue(k >= minOf(era, 1.1), "${r.name}, vez $n: $k (era $era)") } }
    }

    /** Cada composición, en cada combinación y sobre fondos claros, oscuros y degradados: dentro del lienzo, agrupada y legible. */
    @Test fun losTextosCabenYSeLeen() {
        medidor(); val mal = mutableListOf<String>(); assertEquals(DesignTexts.all.size, DesignTexts.all.map { it.id }.toSet().size)
        val fondos = listOf(DesignPage(1080, 1080), DesignPage(1920, 1080, 0xFF12122B), DesignPage(1004, 650, 0xFFF4C430), DesignPage(1080, 1920, 0xFFFFE3C2, background2 = 0xFFF59A8B))
        for (x in DesignTexts.all) for (f in fondos) for ((n, c) in Designs.palettes) { val t = DesignTones(c); val (p, ids) = f.receive(x.on(f, t).map { DesignDraw.fitted(Designs.sane(it), m) }); val b = p.box(ids)!!; val que = "${x.id} ${f.width}x${f.height} $n"
            if (ids.size > 1 && !p.isGroup(ids)) mal += "$que: sin grupo"
            if ((b.right - b.left) > f.width * 0.8f + 9 || (b.bottom - b.top) > f.height * 0.7f + 9 * f.height / 650f) mal += "$que: ocupa más de lo suyo $b"
            if (b.left < -1 || b.top < -1 || b.right > f.width + 1 || b.bottom > f.height + 1) mal += "$que: se sale $b"
            p.items.forEachIndexed { k, i -> if (i.kind == DesignKind.TEXT) { val bajo = p.items.take(k).lastOrNull { it.kind == DesignKind.SHAPE && it.covers(i.x, i.y) }?.color; val on = bajo?.let(::listOf) ?: listOfNotNull(f.background, f.background2); val min = on.minOf { DesignTones.contrast(i.color, it) }; if (min < 3.0) mal += "$que: «${i.text}» con contraste $min"
                if (i.fontSize < i.roomFont * 0.8f) mal += "$que: «${i.text}» encoge de ${i.roomFont} a ${i.fontSize}" } } }
        assertTrue(mal.isEmpty(), "${mal.size}\n" + mal.distinctBy { it.substringBefore(' ') + it.substringAfter(':').take(12) }.take(40).joinToString("\n"))
    }

    /** Sobre un motivo, las letras se leen siempre en los huecos y, encima del dibujo, tanto como permita el mejor color posible. */
    @Test fun losTextosSeLeenSobreElMotivo() {
        val mal = mutableListOf<String>()
        val listos = ReadyBack.all.map { it.name to it.on(DesignPage(1000, 1000)) } + ("hojas negras" to DesignPage(1000, 1000, 0xFFFFFFFF, back = DesignBack(DesignMotif.LEAVES, 0xFF000000, 1f)))
        for ((nombre, f) in listos) { val b = f.back ?: continue; val lisos = listOfNotNull(f.background, f.background2); val dibujo = lisos.flatMap { z -> (if (b.motif.random || b.motif == DesignMotif.GINGHAM) listOf(1.0, 0.62, 0.34) else listOf(1.0)).map { KitColors.mix(z, b.color, b.amount * it) } }; fun c(x: Long, on: List<Long>) = on.minOf { DesignTones.contrast(x, it) }
            for ((n, c) in Designs.palettes) for (x in DesignTexts.all) { val l = x.on(f, DesignTones(c)); l.forEachIndexed { k, i -> if (i.kind == DesignKind.TEXT && l.take(k).none { it.kind == DesignKind.SHAPE && it.covers(i.x, i.y) }) { val v = c(i.color, lisos); val w = c(i.color, dibujo)
                val tope = listOf(KitColors.WHITE, KitColors.BLACK).filter { c(it, lisos) >= 3 }.maxOf { c(it, dibujo) }; if (v < 3 || w < minOf(2.0, tope * 0.9)) mal += "$nombre ${x.id} $n: liso $v, dibujo $w, tope $tope" } } } }
        assertTrue(mal.isEmpty(), "${mal.size}\n" + mal.distinctBy { it.substringBefore(' ') }.joinToString("\n"))
    }

    /** El lienzo más alargado que se admite, con el motivo más menudo, no pide un sinfín de figuras. */
    @Test fun unLienzoMuyAlargadoNoSeAtasca() {
        medidor(); for (x in DesignMotif.entries) { val t = System.nanoTime(); imagen(DesignPage(16000, 64, 0xFFFFFFFF, back = DesignBack(x, 0xFF000000, 1f, 0f)), 1000, 4); val ms = (System.nanoTime() - t) / 1_000_000; println("16000x64 $x: $ms ms") }
        // Se cuentan los huecos, no los segundos: el tiempo depende del ordenador.
        for ((w, h) in listOf(16000f to 64f, 64f to 16000f, 1080f to 1080f)) { val s = MotifPaint.step(w, h, 0f); assertTrue(w * h / (s * s) <= 9001, "$w x $h: ${w * h / (s * s)}") }
        assertEquals(1080 * 0.03f, MotifPaint.step(1080f, 1080f, 0f), "en un lienzo normal no cambia nada")
    }

    /** Una placa del mismo color que el fondo no se ve: se elige otro. */
    @Test fun lasPlacasSeDistinguenDelFondo() {
        val mal = mutableListOf<String>()
        for ((n, c) in Designs.palettes) { val t = DesignTones(c); for (b in listOf(t.ink, t.strong, t.mid, t.soft, t.paper, 0xFFFFFFFF, 0xFF000000)) { val f = DesignPage(1000, 1000, b)
            for (x in DesignTexts.all) { if (x.id == "maquina") continue // Papel con su propio marco.
                x.on(f, t).filter { it.kind == DesignKind.SHAPE && it.h > 60 }.firstOrNull()?.let { val k = DesignTones.contrast(it.color, b); if (k < 1.15) mal += "${x.id} $n ${b.toString(16)}: $k" } } } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
        // La muestra enseña el fondo entero, con su degradado y su motivo, y la composición dentro.
        val f = ReadyBack.all.first { it.id == "mantel" }.on(DesignPage(10, 10)); for (x in DesignTexts.all) { val q = x.sample(f, DesignTones(Designs.palettes[0].second)); assertEquals(f.back, q.back); val b = q.box(q.items.map { it.id }.toSet())!!; assertTrue(b.left >= 0 && b.top >= 0 && b.right <= q.width && b.bottom <= q.height, "${x.id}: $b") }
    }

    /** Un texto con su color sobre una forma no sobresale de ella: fuera, sobre otro fondo, podría no leerse. */
    @Test fun ningunTextoSobresaleDeSuPlaca() {
        medidor(); val f = DesignPage(1000, 1000, 0xFFFFFFFF); val mal = mutableListOf<String>()
        for (x in DesignTexts.all) { val l = x.on(f, DesignTones(Designs.palettes[0].second)).mapIndexed { q, i -> DesignDraw.fitted(Designs.sane(i.copy(id = q + 1)), m) }
            l.forEachIndexed { k, i -> if (i.kind == DesignKind.TEXT && l.take(k).any { it.kind == DesignKind.SHAPE && it.covers(i.x, i.y) }) {
                val placa = pinta(f.copy(items = l.take(k).filter { it.kind == DesignKind.SHAPE }.map { it.copy(color = 0xFF000000, color2 = null) }), 500); val letra = pinta(f.copy(items = listOf(i.copy(color = 0xFF000000))), 500); var fuera = 0; var tinta = 0
                for (y in 0 until 500) for (z in 0 until 500) if (letra[z, y].red < 0.5f) { tinta++; if (placa[z, y].red > 0.5f) fuera++ }
                if (tinta == 0 || fuera > tinta / 100) mal += "${x.id}: «${i.text}» $fuera de $tinta" } } }
        assertTrue(mal.isEmpty(), mal.joinToString("\n"))
    }

    @Test fun exportaIgual() {
        medidor(); val p0 = DesignProjects.create("X", 1000, 1000).getOrThrow(); val t = DesignTones(Designs.palettes[0].second)
        for (r in listOf("noche", "lino", "mantel")) { val f = ReadyBack.all.first { it.id == r }.on(p0.page); val (q, _) = f.receive(DesignTexts.all.first { it.id == "descuento" }.on(f, t).map { DesignDraw.fitted(Designs.sane(it), m) }); val p = p0.copy(history = p0.history.push(q)); DesignProjects.save(p).getOrThrow()
            val e = runBlocking { DesignExport.render(p, DesignExportRequest(), p.pages.associate { it.pid to DesignExport.texts(it, letras) }) }; assertNull(e.error); val o = ImageIO.read(File(assertNotNull(e.path))); val v = pinta(p.page, 1000); var mal = 0
            for (x in 0 until 1000 step 4) for (y in 0 until 1000 step 4) { val c = Color(o.getRGB(x, y)); if (abs(c.red - v[x, y].red) + abs(c.green - v[x, y].green) + abs(c.blue - v[x, y].blue) > 0.12f) mal++ }; assertTrue(mal < 400, "$r: $mal") }
    }

    /** Lo que señaló la revisión de las entregas anteriores. */
    @Test fun arreglosDeLaRevision() {
        medidor(); val caja = DesignItem(1, DesignKind.SHAPE, 500f, 500f, 400f, 400f, color = 0xFFFF0000); val dura = DesignShadow(color = 0xFF0000FF, alpha = 1f, blur = 0f, angle = 0f, distance = 0f)
        // Sombra de algo desenfocado: se apaga poco a poco, sin corte en su caja.
        val f = pinta(DesignPage(1000, 1000, 0xFFFFFFFF, listOf(caja.copy(shadow = dura, soft = 0.1f))), 200).let { p -> (0 until 80).map { p[it, 100].green } }; assertTrue(f.zipWithNext().all { (a, b) -> a - b < 0.12f }, "${f.drop(38)}"); assertTrue(f[56] < 0.97f, "sale de su caja: ${f[56]}")
        // Contorno de una foto transparente: solo por fuera.
        val hueca = ImageBitmap(10, 10); val foto = DesignItem(1, DesignKind.IMAGE, 500f, 500f, 400f, 400f, file = "f", fileW = 10, fileH = 10, edge = 0.1f, edgeColor = 0xFF00FF00)
        for (s in listOf(DesignShape.RECT, DesignShape.ELLIPSE, DesignShape.HEART)) { val p = DesignDraw.bitmap(DesignPage(1000, 1000, 0xFFFFFFFF, listOf(foto.copy(shape = s))), 200, 200, false, { hueca }, m).toPixelMap(); assertTrue(p[100, 100].red > 0.98f); if (s == DesignShape.RECT) { assertTrue(p[64, 100].red > 0.98f, "${p[64, 100]}"); assertTrue(p[56, 100].red < 0.02f) } }
        // De dibujo a forma, con la proporción de la forma; entre formas, el tamaño que tenía.
        val pg = DesignPage(1000, 1000); val linea = Designs.swap(pg, caja.copy(art = "p-x"), DesignShape.LINE); assertTrue(linea.w > linea.h * 5); assertEquals(400f, linea.w); assertNull(linea.art); assertEquals(400f, Designs.swap(pg, caja, DesignShape.RIBBON).h)
        // Un estilo de antes de los efectos no los quita.
        val viejo = DesignStyle(1, "Viejo", DesignKind.SHAPE, 0xFF00FF00); viejo.on(caja.copy(shadow = dura, edge = 0.1f)).let { assertEquals(dura, it.shadow); assertEquals(0.1f, it.edge); assertEquals(0xFF00FF00, it.color) }
        assertNull(viejo.copy(effects = true).on(caja.copy(shadow = dura)).shadow)
        // Uno guardado con efectos antes de anotarlo los sigue poniendo.
        assertEquals(0.2f, viejo.copy(edge = 0.2f).on(caja).edge)
    }

    private fun abre(p: DesignPage, w: Int = 390, h: Int = 740, letra: Float = 1f, paso: () -> Unit) {
        val d = DesignProjects.create("Prueba", 1000, 1000, 1000).getOrThrow().let { x -> x.copy(history = x.history.push(p)).also { DesignProjects.save(it).getOrThrow() } }; val store = Store(); id = d.id
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, letra)) { Box(Modifier.requiredSize(w.dp, h.dp)) { EnHiloInterfaz { AllThisIosApp(store, Screen.Design(d.id)) } } } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("diseno-lienzo").fetchSemanticsNodes().isNotEmpty() }; paso()
    }
    private var id = ""
    private fun hoy() = DesignProjects.load(id).project!!.page
    private fun toca(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }
    private fun panel(t: String) { rule.onNodeWithTag(t).performScrollTo().performClick(); rule.waitForIdle() }

    private fun tira(m: String) { rule.onNodeWithTag("diseno-motivo-color-nombre").performScrollTo(); rule.onNodeWithTag("diseno-tira-motivo-lista").performScrollTo().performScrollToNode(hasTestTag("diseno-motivo-$m")); toca("diseno-motivo-$m") }

    @Test fun elPanelDelFondo() = abre(DesignPage(1000, 1000)) {
        toca("editor-grupo-fondo"); rule.onNodeWithTag("diseno-tira-fondos").performScrollTo(); rule.onNodeWithTag("diseno-tira-fondos-lista").performScrollToNode(hasTestTag("diseno-fondo-hecho-noche")); toca("diseno-fondo-hecho-noche"); assertEquals(ReadyBack.all.first { it.id == "noche" }.on(DesignPage(1000, 1000)).back, hoy().back)
        rule.onNodeWithTag("diseno-motivo-otro").performScrollTo(); panel("diseno-motivo-otro"); assertEquals(2, hoy().back!!.seed)
        tira("waves"); assertEquals(DesignMotif.WAVES, hoy().back!!.motif); assertTrue(rule.onAllNodesWithTag("diseno-motivo-otro").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag("diseno-motivo-intensidad").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(0.3f) }; rule.waitForIdle(); assertEquals(0.3f, hoy().back!!.amount, 0.011f)
        toca("diseno-deshacer"); assertEquals(1f, hoy().back!!.amount); tira("ninguno"); assertNull(hoy().back); assertEquals(0xFF12122B, hoy().background)
    }

    @Test fun ponerUnTextoConDiseno() = abre(DesignPage(1000, 1000, 0xFF12122B)) {
        rule.onNodeWithTag("diseno-anadir-texto").performScrollTo(); panel("diseno-textos"); rule.onNodeWithTag("textos-lista").performScrollToNode(hasTestTag("texto-cita")); toca("texto-cita"); val l = hoy().items; assertEquals(3, l.size); assertEquals(1, l.map { it.group }.toSet().size); assertTrue(l.all { it.group != 0 })
        rule.onNodeWithTag("diseno-mensaje").assertExists(); toca("diseno-deshacer"); assertTrue(hoy().items.isEmpty())
    }

    @Test fun hojas() {
        if (System.getenv("SIN_CAPTURAS") != null) return
        medidor(); hoja("motivos", DesignMotif.entries.map { imagen(DesignPage(1080, 1080, 0xFFF7EFE5, back = DesignBack(it, 0xFF3A86B8)), 260) }, 7); hoja("fondos", ReadyBack.all.map { imagen(it.on(DesignPage(1080, 810)), 320) }, 6)
        hoja("marmol", (1..12).map { imagen(DesignPage(1080, 1080, 0xFFF7F6F3, back = DesignBack(DesignMotif.MARBLE, 0xFF7D838C, 1f, listOf(0.1f, 0.5f, 1f)[it % 3], it)), 260) }, 6); hoja("texturas_a4", listOf(DesignMotif.PAPER, DesignMotif.LINEN, DesignMotif.GRAIN, DesignMotif.CORK, DesignMotif.DENIM).flatMap { m -> listOf(0.4f, 1f).map { z -> val e = imagen(DesignPage(2480, 3508, 0xFFF8F2E6, back = DesignBack(m, 0xFF8A7550, 1f, z)), 2480); ImageBitmap(500, 500).also { Canvas(it).drawImage(e, androidx.compose.ui.geometry.Offset(-900f, -900f), Paint()) } } }, 3)
        for ((n, f) in listOf("claro" to DesignPage(1000, 1000, 0xFFFFFFFF), "oscuro" to DesignPage(1000, 1000, 0xFF12122B))) hoja("textos_$n", DesignTexts.all.mapIndexed { k, x -> val p = f.copy(items = x.on(f, DesignTones(Designs.palettes[k % 8].second)).mapIndexed { q, i -> DesignDraw.fitted(Designs.sane(i.copy(id = q + 1)), m) }); imagen(p, 300) }, 7)
    }
}
