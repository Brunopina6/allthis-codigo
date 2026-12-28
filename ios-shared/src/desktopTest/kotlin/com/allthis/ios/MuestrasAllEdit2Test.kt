package com.allthis.ios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.FitText
import com.allthis.core.designsystem.component.LocalCardDecor
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.component.softShadow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AllThisTheme
import com.allthis.core.designsystem.theme.Radii
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.*
import com.allthis.ios.ui.*
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.test.assertTrue
import java.awt.Color as Tinta

/** Para qué es una superficie: el acabado la pinta según eso. */
private enum class Capa { TARJETA, HUECO, BOTON, BARRA, PUESTO }

/**
 * Un material para AllEdit. Solo cambia cómo se pintan fondo, tarjetas, huecos, botones y barra; los colores salen siempre del tema. [ACTUAL] es
 * el de la app. Los otros cinco son propuestas para que Bruno elija; ninguno está en la app.
 */
private enum class Acabado(val nombre: String) {
    ACTUAL("Actual"), PAPEL("Papel"), PORCELANA("Porcelana"), RELIEVE("Relieve"), SEDA("Seda"), CRISTAL("Cristal");

    fun fondo(): Modifier { val c = AllThisColors; val a = c.Background; val b = c.BackgroundAlt; val osc = c.isDark
        fun luces(vararg l: Pair<Offset, Color>) = Modifier.drawBehind { drawRect(Brush.verticalGradient(listOf(a, b))); l.forEach { (p, k) -> val o = Offset(size.width * p.x, size.height * p.y); val r = size.width * 0.95f; drawCircle(Brush.radialGradient(listOf(k, k.copy(alpha = k.alpha * 0.45f), k.copy(alpha = 0f)), o, r), r, o) } }
        return when (this) {
            ACTUAL, PORCELANA -> Modifier.background(Brush.verticalGradient(listOf(a, b)))
            PAPEL -> Modifier.background(mezcla(a, c.Outline, if (osc) 0f else 0.45f)).fibra(if (osc) 0.08f else 0.12f)
            RELIEVE -> Modifier.background(mezcla(a, c.Outline, if (osc) 0.10f else 0.38f))
            SEDA -> luces(Offset(0.05f, 0.02f) to c.Sage.copy(alpha = if (osc) 0.16f else 0.17f), Offset(1f, 0.55f) to c.Sage.copy(alpha = if (osc) 0.10f else 0.11f))
            CRISTAL -> luces(Offset(0f, 0.10f) to c.Blue.copy(alpha = 0.26f), Offset(1f, 0.32f) to c.Sage.copy(alpha = 0.30f), Offset(0.1f, 0.72f) to c.Peach.copy(alpha = 0.22f), Offset(1f, 0.95f) to c.Lavender.copy(alpha = 0.26f))
        }
    }

    @Composable fun pinta(forma: Shape, capa: Capa): Modifier { val c = AllThisColors; val osc = c.isDark; val s = c.Surface; val a = c.Background; val luz = Color.White; val m = Modifier; val firme = botonDe()
        val sombra = if (osc) Color.Black else c.Shadow; val decor = LocalCardDecor.current
        fun eleva(d: Dp) = m.shadow(d, forma, clip = false, ambientColor = sombra.copy(alpha = 0.5f), spotColor = sombra.copy(alpha = if (osc) 0.9f else 0.55f))
        fun borde(x: Color, y: Color) = Modifier.border(1.dp, Brush.verticalGradient(listOf(x, y)), forma)
        return when (this) {
            ACTUAL -> when (capa) {
                Capa.TARJETA -> if (decor != null) m.clip(decor.shape).background(decor.fill).border(decor.borderWidth, decor.border, decor.shape) else m.softShadow(8.dp, forma).clip(forma).background(s).border(1.dp, c.Outline.copy(alpha = 0.5f), forma)
                Capa.HUECO -> m.clip(forma).background(c.SurfaceSubtle).border(1.dp, c.Outline.copy(alpha = 0.7f), forma)
                Capa.BOTON -> m.clip(forma).background(firme); Capa.BARRA -> m; Capa.PUESTO -> m.clip(forma).background(c.SageContainer)
            }
            // Mate: ni sombra ni brillo. Fibra muy tenue y un filo.
            PAPEL -> when (capa) {
                Capa.TARJETA -> m.clip(forma).background(mezcla(s, a, if (osc) 0f else 0.55f)).fibra(if (osc) 0.05f else 0.07f).border(1.dp, c.OutlineStrong, forma)
                Capa.HUECO -> m.clip(forma).background(mezcla(a, s, 0.35f)).border(1.dp, c.OutlineStrong.copy(alpha = 0.8f), forma); Capa.BOTON -> m.clip(forma).background(firme).fibra(0.12f)
                Capa.BARRA -> m.background(mezcla(s, a, if (osc) 0f else 0.55f)).fibra(if (osc) 0.05f else 0.07f).drawBehind { drawLine(c.OutlineStrong.copy(alpha = 0.55f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }; Capa.PUESTO -> m.clip(forma).background(c.SageContainer).border(1.5.dp, c.Sage, forma)
            }
            // Lisa y luminosa: degradado casi imperceptible, filo de luz arriba y sombra ancha y blanda.
            PORCELANA -> when (capa) {
                Capa.TARJETA -> eleva(18.dp).clip(forma).background(Brush.verticalGradient(listOf(mezcla(s, luz, if (osc) 0.09f else 0.9f), mezcla(s, c.Outline, if (osc) 0.1f else 0.38f)))).then(borde(luz.copy(alpha = if (osc) 0.22f else 1f), c.OutlineStrong.copy(alpha = 0.45f)))
                Capa.HUECO -> eleva(3.dp).clip(forma).background(Brush.verticalGradient(listOf(mezcla(s, luz, if (osc) 0.06f else 0.9f), mezcla(s, c.Outline, if (osc) 0.1f else 0.30f)))).then(borde(luz.copy(alpha = if (osc) 0.16f else 1f), c.Outline))
                Capa.BOTON -> eleva(5.dp).clip(forma).background(Brush.verticalGradient(listOf(mezcla(firme, luz, 0.10f), firme, mezcla(firme, Color.Black, 0.16f)))).esmalte().then(borde(luz.copy(alpha = 0.45f), Color.Transparent))
                Capa.BARRA -> m.shadow(6.dp, RectangleShape, clip = false, ambientColor = sombra.copy(alpha = 0.3f), spotColor = sombra.copy(alpha = 0.35f)).background(Brush.verticalGradient(listOf(mezcla(s, luz, if (osc) 0.05f else 0.8f), s)))
                Capa.PUESTO -> m.clip(forma).background(Brush.verticalGradient(listOf(mezcla(c.SageContainer, luz, if (osc) 0.06f else 0.5f), c.SageContainer))).border(1.dp, c.Sage.copy(alpha = 0.45f), forma)
            }
            // Táctil: lo que se pulsa sobresale, con canto; lo que se rellena está hundido.
            RELIEVE -> when (capa) {
                Capa.TARJETA -> eleva(3.dp).clip(forma).background(s).canto(if (osc) Color.Black.copy(alpha = 0.45f) else c.OutlineStrong, 3.dp, forma).then(borde(luz.copy(alpha = if (osc) 0.16f else 0.95f), c.OutlineStrong.copy(alpha = 0.8f)))
                Capa.HUECO -> m.clip(forma).background(mezcla(c.Background, c.OutlineStrong, if (osc) 0.02f else 0.42f)).drawBehind { drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = if (osc) 0.45f else 0.16f), Color.Transparent), 0f, 7.dp.toPx())) }.then(borde(Color.Black.copy(alpha = if (osc) 0.5f else 0.16f), luz.copy(alpha = if (osc) 0.12f else 0.8f)))
                Capa.BOTON -> eleva(4.dp).clip(forma).background(Brush.verticalGradient(listOf(mezcla(firme, luz, 0.08f), firme))).canto(mezcla(firme, Color.Black, 0.42f), 4.dp, forma).then(borde(luz.copy(alpha = 0.40f), Color.Transparent))
                Capa.BARRA -> m.background(s).drawBehind { drawRect(c.OutlineStrong, Offset(0f, size.height - 2.dp.toPx()), Size(size.width, 2.dp.toPx())) }
                Capa.PUESTO -> m.clip(forma).background(mezcla(c.SageContainer, c.Sage, 0.18f)).drawBehind { drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.16f), Color.Transparent), 0f, 6.dp.toPx())) }.border(1.dp, c.Sage.copy(alpha = 0.7f), forma)
            }
            // Satinada: el color del tema baña la superficie en diagonal, con una banda de luz ancha.
            SEDA -> when (capa) {
                Capa.TARJETA -> eleva(6.dp).clip(forma).background(s).satin(c.SageContainer.copy(alpha = if (osc) 0.75f else 0.95f), if (osc) 0.05f else 0.75f).border(1.dp, Brush.linearGradient(listOf(c.Sage.copy(alpha = 0.40f), c.Sage.copy(alpha = 0.10f), c.Sage.copy(alpha = 0.30f))), forma)
                Capa.HUECO -> m.clip(forma).background(s.copy(alpha = 0.72f)).border(1.dp, c.Sage.copy(alpha = 0.30f), forma)
                Capa.BOTON -> eleva(5.dp).clip(forma).background(Brush.linearGradient(listOf(firme, mezcla(firme, luz, 0.10f), firme, mezcla(firme, Color.Black, 0.18f))))
                Capa.BARRA -> m.background(Brush.horizontalGradient(listOf(mezcla(s, c.SageContainer, 0.95f), s, mezcla(s, c.SageContainer, 0.6f))))
                Capa.PUESTO -> m.clip(forma).background(Brush.linearGradient(listOf(c.SageContainer, mezcla(c.SageContainer, c.Sage, 0.22f)))).border(1.dp, c.Sage.copy(alpha = 0.55f), forma)
            }
            // Translúcido sobre luces: borde que coge la luz y reflejo arriba. Sin desenfoque, que es lo que cuesta.
            CRISTAL -> when (capa) {
                Capa.TARJETA -> m.clip(forma).background(Brush.verticalGradient(listOf(s.copy(alpha = if (osc) 0.62f else 0.74f), s.copy(alpha = if (osc) 0.44f else 0.52f)))).reflejo(if (osc) 0.07f else 0.45f).border(1.2.dp, Brush.linearGradient(listOf(luz.copy(alpha = if (osc) 0.55f else 1f), luz.copy(alpha = 0.18f), c.Sage.copy(alpha = 0.35f), luz.copy(alpha = if (osc) 0.35f else 0.9f))), forma)
                Capa.HUECO -> m.clip(forma).background(s.copy(alpha = if (osc) 0.35f else 0.45f)).border(1.dp, luz.copy(alpha = if (osc) 0.20f else 0.85f), forma)
                Capa.BOTON -> m.clip(forma).background(Brush.verticalGradient(listOf(mezcla(firme, luz, 0.10f), firme))).reflejo(0.10f).border(1.dp, Brush.verticalGradient(listOf(luz.copy(alpha = 0.65f), luz.copy(alpha = 0.10f))), forma)
                Capa.BARRA -> m.background(s.copy(alpha = if (osc) 0.40f else 0.55f)).drawBehind { drawLine(luz.copy(alpha = if (osc) 0.25f else 0.95f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
                Capa.PUESTO -> m.clip(forma).background(c.SageContainer.copy(alpha = 0.85f)).border(1.dp, Brush.verticalGradient(listOf(luz.copy(alpha = if (osc) 0.4f else 1f), c.Sage.copy(alpha = 0.5f))), forma)
            }
        }
    }

    companion object {
        fun mezcla(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, a.alpha)
        private fun luz(c: Color): Double { fun k(v: Float) = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
            return 0.2126 * k(c.red) + 0.7152 * k(c.green) + 0.0722 * k(c.blue) }
        fun contraste(a: Color, b: Color): Double { val x = luz(a); val y = luz(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
        /** El primer tono del tema en el que se lee lo escrito, aun con el brillo de los acabados. */
        fun botonDe(): Color { val c = AllThisColors; return listOf(c.Sage, c.SageDark, c.SageDeep).firstOrNull { b -> listOf(b, mezcla(b, Color.White, 0.10f), mezcla(b, Color.Black, 0.18f)).all { contraste(it, c.OnAccent) >= 4.5 } } ?: c.SageDark }

        /** Fibra: puntos y trazos cortos en una loseta pequeña que se repite. [f]: lo que se nota. */
        private val losetas = HashMap<Pair<Float, Boolean>, ImageBitmap>()
        fun Modifier.fibra(f: Float): Modifier { val osc = AllThisColors.isDark; val t = losetas.getOrPut(f to osc) { val n = 256; val v = FloatArray(n * n); val r = java.util.Random(7)
            repeat(2600) { var x = r.nextInt(n); var y = r.nextInt(n); val k = r.nextFloat() - 0.5f; val dx = r.nextInt(3) - 1; repeat(3 + r.nextInt(9)) { v[y * n + x] += k; x = (x + 1) % n; if (r.nextInt(3) == 0) y = (y + dx + n) % n } }
            val img = BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB); for (i in v.indices) { val k = v[i].coerceIn(-1f, 1f); img.setRGB(i % n, i / n, ((abs(k) * f * 255).toInt() shl 24) or (if (k > 0) 0xFFFFFF else 0x2A2418)) }
                img.toComposeImageBitmap() }
            return drawWithCache { val p = ShaderBrush(ImageShader(t, TileMode.Repeated, TileMode.Repeated)); onDrawBehind { drawRect(p) } } }
        fun Modifier.canto(c: Color, d: Dp, forma: Shape) = drawWithCache { val h = d.toPx(); val o = forma.createOutline(size, layoutDirection, this); val todo = Path().apply { addOutline(o) }; val alto = Path().apply { addPath(todo, Offset(0f, -h)) }; val filo = Path().apply { op(todo, alto, PathOperation.Difference) }; val medio = Path().apply { addRect(androidx.compose.ui.geometry.Rect(0f, size.height / 2, size.width, size.height)) }; filo.op(filo, medio, PathOperation.Intersect); onDrawBehind { drawPath(filo, c) } }
        fun Modifier.satin(c: Color, brillo: Float) = drawBehind { drawRect(Brush.linearGradient(listOf(c, c.copy(alpha = c.alpha * 0.25f), c.copy(alpha = c.alpha * 0.8f)), Offset.Zero, Offset(size.width, size.height)))
            drawRect(Brush.linearGradient(0f to Color.Transparent, 0.30f to Color.Transparent, 0.46f to Color.White.copy(alpha = brillo), 0.62f to Color.Transparent, 1f to Color.Transparent, start = Offset(0f, size.height), end = Offset(size.width, 0f))) }
        /** El brillo del esmalte: una franja fina arriba, sin llegar a las letras. */
        fun Modifier.esmalte() = drawBehind { val x = size.height * 0.42f; val w = size.width - 2 * x; if (w > 0) drawRoundRect(Color.White.copy(alpha = 0.34f), Offset(x, 2.5.dp.toPx()), Size(w, 2.dp.toPx()), CornerRadius(1.dp.toPx())) }
        fun Modifier.reflejo(f: Float) = drawBehind { drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = f), Color.Transparent), 0f, minOf(size.height * 0.5f, 40.dp.toPx()))) }
    }
}

private val LocalAcabado = staticCompositionLocalOf { Acabado.ACTUAL }
/** Lo que ocupan la hora y la isla: la barra se pinta también debajo. */
private val LocalAlto = staticCompositionLocalOf { 0.dp }

/**
 * Segunda propuesta de AllEdit (28-dic): más densidad, barra compacta, propiedades a mano y etiquetas siempre a la vista, y cinco materiales para
 * elegir uno. Son muestras: no forman parte de la app. Las fotos son paisajes calculados por ordenador (ALLTHIS_FOTOS_MUESTRA) o, si no están, un dibujo.
 */
class MuestrasAllEdit2Test {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/propuesta-2" } ?: "build/muestras-alledit-2").apply { mkdirs() }
    private fun foto(n: String): BufferedImage { val f = System.getenv("ALLTHIS_FOTOS_MUESTRA")?.let { File(it, "$n.png") }; if (f?.exists() == true) return ImageIO.read(f)
        val alta = n == "alta"; val w = if (alta) 900 else 1600; val h = if (alta) 1600 else 1200; return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.paint = GradientPaint(0f, 0f, Tinta(90, 140, 200), 0f, h.toFloat(), Tinta(240, 190, 150)); g.fillRect(0, 0, w, h); g.dispose() } }
    private fun corta(i: BufferedImage, w: Int, h: Int): BufferedImage { val k = maxOf(w / i.width.toDouble(), h / i.height.toDouble()); return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC); val a = (i.width * k).toInt(); val b = (i.height * k).toInt(); g.drawImage(i, (w - a) / 2, (h - b) / 2, a, b, null); g.dispose() } }
    private fun jpg(i: BufferedImage) = ByteArrayOutputStream().also { ImageIO.write(i, "jpg", it) }.toByteArray()
    private val tarde by lazy { foto("tarde") }; private val dia by lazy { foto("dia") }; private val alta by lazy { foto("alta") }; private val lago by lazy { foto("lago") }

    private val ficticio = VideoFicticio()
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-muestras2").toFile().path)
        VideoEngine.fake = object : VideoFake by ficticio { override fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) {
            val s = info(path).first!!; val k = side / maxOf(s.width, s.height).toFloat(); val b = jpg(corta(if (s.width < s.height) alta else if (s.duration > 5 * VideoTime.SECOND) tarde else dia, (s.width * k).toInt(), (s.height * k).toInt())); for (t in times) { if (!go()) return; each(t, b) } } }
        runBlocking { assertTrue(ArtShelf.load()) }
    }
    @After fun luego() { VideoEngine.fake = null }

    /** Como en la app: fondo y tarjetas del tema, y los márgenes de un iPhone con isla o de uno antiguo. */
    @OptIn(ExperimentalComposeUiApi::class)
    private fun saca(nombre: String, tema: String, w: Int, h: Int, letra: Float, acabado: Acabado = Acabado.ACTUAL, contenido: @Composable () -> Unit) {
        val antes = ThemeState.current; ThemeState.current = IosThemes.byKey(tema); val glass = GlassThemes.spec(tema); val isla = h > 700
        try { val s = ImageComposeScene(w * 2, h * 2, Density(2f, letra)) { CompositionLocalProvider(LocalGlass provides glass, LocalCardDecor provides if (acabado == Acabado.ACTUAL) glass?.let { cardDecorOf(it) } else null, LocalAcabado provides acabado, LocalAlto provides if (isla) 59.dp else 20.dp) { AllThisTheme {
                Box(Modifier.fillMaxSize().then(if (glass != null && acabado == Acabado.ACTUAL) Modifier.glassBackground(glass) else acabado.fondo())) {
                    Box(Modifier.fillMaxSize().padding(bottom = if (isla) 26.dp else 0.dp)) { contenido() }
                    if (isla) { Box(Modifier.align(Alignment.TopCenter).padding(top = 11.dp).size(122.dp, 36.dp).clip(CircleShape).background(Color.Black)); Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(140.dp, 5.dp).clip(CircleShape).background(AllThisColors.Ink)) }
                } } } }
            repeat(40) { s.render(it * 50_000_000L).close(); Thread.sleep(20) }
            val f = File(out, "$nombre.png"); f.writeBytes(s.render(2_100_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); s.close(); assertTrue(f.length() > 8_000, "vacía: $nombre")
        } finally { ThemeState.current = antes }
    }
    private fun todas(nombre: String, contenido: @Composable () -> Unit) {
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 1.5f, 2f)) saca("${nombre}_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, contenido = contenido)
        for (t in listOf("blue", "neon", "emerald", "glass-perla", "glass-aurora")) saca("${nombre}_tema_$t", t, 430, 932, 1f, contenido = contenido)
    }

    // ---- Piezas ----

    @Composable private fun Pon(forma: Shape, capa: Capa) = LocalAcabado.current.pinta(forma, capa)
    @Composable private fun grande() = LocalDensity.current.fontScale >= 1.4f
    @Composable private fun Letra(tope: Float, c: @Composable () -> Unit) { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(tope)), content = c) }

    @Composable private fun Boton(t: String, icono: ImageVector?, m: Modifier = Modifier) = Row(m.heightIn(min = 44.dp).padding(vertical = 3.dp).then(Pon(CircleShape, Capa.BOTON)).pressable {}.heightIn(min = 38.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (icono != null) { Icon(icono, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Letra(1.6f) { Text(t, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = AllThisColors.OnAccent, maxLines = 1) }
    }
    @Composable private fun Redondo(icono: ImageVector, dice: String, activo: Boolean = true, espejo: Boolean = false, lado: Dp = 44.dp) = Box(Modifier.size(lado).clip(CircleShape).pressable {}, contentAlignment = Alignment.Center) { Icon(icono, dice, tint = if (activo) AllThisColors.Ink else AllThisColors.InkMuted.copy(alpha = 0.6f), modifier = Modifier.size(22.dp).then(if (espejo) Modifier.scale(-1f, 1f) else Modifier)) }

    /** Una sola línea: volver, el nombre con su estado, y Exportar. */
    @Composable private fun Barra(nombre: String) = Row(Modifier.fillMaxWidth().then(Pon(RectangleShape, Capa.BARRA)).padding(top = LocalAlto.current).heightIn(min = 52.dp).padding(start = 4.dp, end = 12.dp, top = 3.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Redondo(AllThisIcons.Back, "Volver")
        Column(Modifier.weight(1f).padding(end = 8.dp)) { Letra(1.6f) { Text(nombre, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(AllThisIcons.Check, null, tint = AllThisColors.SageDark, modifier = Modifier.size(13.dp)); Text(" Guardado", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft, maxLines = 1) } } }
        Boton("Exportar", null)
    }

    /** Herramientas con su nombre siempre: si no caben a su tamaño, la fila se desliza en vez de perder el texto. */
    @Composable private fun Fila(l: List<Pair<String, ImageVector>>, puesta: String?, pestanas: Boolean = false) = BoxWithConstraints(Modifier.fillMaxWidth()) { val g = grande(); val ancho = maxWidth
        Row(Modifier.fillMaxWidth().then(if (g) Modifier.horizontalScroll(rememberScrollState(if (l.indexOfFirst { it.first == puesta } >= 3) 10_000 else 0)) else Modifier).padding(horizontal = 6.dp, vertical = 2.dp)) { l.forEach { (t, i) -> val on = t == puesta; val tinta = if (on) AllThisColors.SageDeep else if (pestanas) AllThisColors.InkSoft else AllThisColors.Ink
            Column((if (g) Modifier.widthIn(min = 72.dp) else Modifier.width((ancho - 12.dp) / l.size)).heightIn(min = 50.dp).padding(horizontal = 2.dp).then(if (on) Pon(RoundedCornerShape(Radii.md), Capa.PUESTO) else Modifier.clip(RoundedCornerShape(Radii.md))).pressable {}.padding(horizontal = if (g) 10.dp else 0.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Icon(i, null, tint = tinta, modifier = Modifier.size(21.dp)); Text(t, style = MaterialTheme.typography.labelSmall, color = tinta, maxLines = 1, softWrap = false) } } } }

    @Composable private fun Busca(t: String, m: Modifier = Modifier) = Row(m.fillMaxWidth().heightIn(min = 44.dp).then(Pon(CircleShape, Capa.HUECO)).pressable {}.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(AllThisIcons.Search, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(19.dp)); Spacer(Modifier.width(8.dp)); Text(t, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    @Composable private fun Temas(l: List<String>, on: String, borde: Dp = 16.dp) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = borde), horizontalArrangement = Arrangement.spacedBy(6.dp)) { l.forEach { t -> val s = t == on
        Box(Modifier.heightIn(min = 44.dp).padding(vertical = 4.dp).then(Pon(CircleShape, if (s) Capa.PUESTO else Capa.HUECO)).pressable {}.padding(horizontal = 14.dp, vertical = 6.dp), contentAlignment = Alignment.Center) { Text(t, style = MaterialTheme.typography.labelLarge, color = if (s) AllThisColors.SageDeep else AllThisColors.InkSoft, maxLines = 1) } } }

    // ---- Inicio ----

    @Composable private fun Titulo(t: String, accion: String? = null) = Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) { Text(t, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = AllThisColors.Ink, modifier = Modifier.weight(1f)); if (accion != null) Text(accion, style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark, modifier = Modifier.clip(CircleShape).pressable {}.padding(vertical = 10.dp, horizontal = 4.dp)) }

    @Composable private fun Inicio() { val g = grande(); val c = AllThisColors
        val hoy = remember { corta(dia, 1000, 560).toComposeImageBitmap() }; val cartel = remember { DesignTemplates.all.first { it.photos == 0 && it.width < it.height }.page() }
        val otros = remember { listOf(Triple("Atardecer en el fiordo", "Foto · Hoy, 12:05", corta(tarde, 480, 360).toComposeImageBitmap()), Triple("Cartel de la fiesta", "Diseño · Ayer", null), Triple("Entre montañas", "Vídeo · 24 dic", corta(alta, 480, 360).toComposeImageBitmap())) }
        val plantillas = remember { DesignTemplates.all.filter { it.photos == 0 && it.width <= it.height }.drop(1).take(6).map { it to it.page() } }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().then(Pon(RectangleShape, Capa.BARRA)).padding(top = LocalAlto.current).heightIn(min = 52.dp).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) { Redondo(AllThisIcons.Back, "Volver"); FitText("AllEdit", MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), c.Heading, Modifier.weight(1f), oneLine = true); Row(Modifier.heightIn(min = 44.dp).clip(CircleShape).pressable {}.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { Icon(AllThisIcons.Files, null, tint = c.SageDark, modifier = Modifier.size(19.dp)); Text(if (g) "Archivos" else " Archivos", style = MaterialTheme.typography.labelLarge, color = c.SageDark) } }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().then(Pon(RoundedCornerShape(Radii.lg), Capa.TARJETA)).padding(8.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(if (g) 2.4f else 2f).clip(RoundedCornerShape(Radii.md))) { Image(hoy, "Paseo por el fiordo", Modifier.fillMaxSize(), contentScale = ContentScale.Crop); Box(Modifier.align(Alignment.BottomStart).padding(8.dp).clip(CircleShape).background(Color(0xB3000000)).padding(horizontal = 9.dp, vertical = 3.dp)) { Letra(1.4f) { Text("Vídeo · 0:16", style = MaterialTheme.typography.labelSmall, color = Color.White) } } }
                    val datos: @Composable (Modifier) -> Unit = { m -> Column(m) { Text("Paseo por el fiordo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.Ink, maxLines = 2); Text("Hoy, 18:20", style = MaterialTheme.typography.bodySmall, color = c.InkSoft) } }
                    if (g) Column(Modifier.padding(start = 6.dp, top = 8.dp, end = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { datos(Modifier); Boton("Continuar", null, Modifier.fillMaxWidth()) } else Row(Modifier.padding(start = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) { datos(Modifier.weight(1f)); Boton("Continuar", null) }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { otros.forEach { (n, d, i) -> Column(Modifier.width(if (g) 190.dp else 128.dp).pressable {}) {
                    Box(Modifier.fillMaxWidth().height(if (g) 110.dp else 92.dp).then(Pon(RoundedCornerShape(Radii.md), Capa.HUECO)), contentAlignment = Alignment.Center) { if (i != null) Image(i, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else DesignPreview(cartel, { null }, Modifier.fillMaxSize().padding(6.dp)) }
                    Text(n, style = MaterialTheme.typography.labelLarge, color = c.Ink, maxLines = if (g) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp)); Text(d, style = MaterialTheme.typography.labelSmall, color = c.InkSoft, maxLines = 1) } } }
                Titulo("Crear")
                val tres = listOf(Triple("Nuevo vídeo", AllThisIcons.Video, c.BlueContainer to c.Blue), Triple("Editar foto", AllThisIcons.Photo, c.PeachContainer to c.Peach), Triple("Nuevo diseño", AllThisIcons.Image, c.LavenderContainer to c.Lavender))
                val caja = Modifier.padding(horizontal = 16.dp).fillMaxWidth().then(Pon(RoundedCornerShape(Radii.lg), Capa.TARJETA))
                val icono: @Composable (ImageVector, Pair<Color, Color>) -> Unit = { i, k -> Box(Modifier.size(42.dp).clip(RoundedCornerShape(Radii.md)).background(k.first), contentAlignment = Alignment.Center) { Icon(i, null, tint = k.second, modifier = Modifier.size(23.dp)) } }
                if (g) Column(caja) { tres.forEachIndexed { n, (t, i, k) -> if (n > 0) Box(Modifier.padding(start = 68.dp).fillMaxWidth().height(1.dp).background(c.Outline)); Row(Modifier.fillMaxWidth().pressable {}.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) { icono(i, k); Text(t, style = MaterialTheme.typography.titleSmall, color = c.Ink) } } }
                else Row(caja.height(94.dp)) { tres.forEachIndexed { n, (t, i, k) -> if (n > 0) Box(Modifier.padding(vertical = 14.dp).width(1.dp).fillMaxHeight().background(c.Outline)); Column(Modifier.weight(1f).pressable {}.padding(vertical = 11.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { icono(i, k); Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { FitText(t, MaterialTheme.typography.labelLarge, c.Ink, oneLine = true) } } } }
                Titulo("Plantillas", "Ver todas")
                Busca("Busca: fiesta, menú, boda…", Modifier.padding(horizontal = 16.dp)); Temas(listOf("Todas") + DesignTemplates.all.map { it.category.label }.distinct().take(5), "Todas")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { plantillas.forEach { (t, p) -> Column(Modifier.width(118.dp)) { DesignPreview(p, { null }, Modifier.fillMaxWidth().aspectRatio(p.width / p.height.toFloat()).clip(RoundedCornerShape(Radii.sm))); Text(t.name, style = MaterialTheme.typography.labelMedium, color = c.InkSoft, maxLines = if (g) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp)) } } }
            } } }

    @Test fun inicio() = todas("inicio") { Inicio() }

    /** Las cinco, sobre la misma pantalla, tema, contenido y tamaño. */
    @Test fun materiales() {
        for (t in listOf("sage", "neon", "glass-aurora", "glass-perla")) { val antes = ThemeState.current; ThemeState.current = IosThemes.byKey(t); val b = Acabado.botonDe()
            println("CONTRASTE $t botón ${"%.2f".format(Acabado.contraste(b, AllThisColors.OnAccent))} · texto suave en tarjeta ${"%.2f".format(Acabado.contraste(AllThisColors.InkSoft, AllThisColors.Surface))} · en fondo ${"%.2f".format(Acabado.contraste(AllThisColors.InkSoft, AllThisColors.Background))}"); ThemeState.current = antes }
        for (a in Acabado.entries) { val n = if (a.ordinal == 0) "0-actual" else "${a.ordinal}-${a.nombre.lowercase()}"; saca("material_$n", "sage", 430, 932, 1f, a) { Inicio() }
            for (t in listOf("neon", "glass-aurora")) saca("material_otros_${t}_$n", t, 430, 932, 1f, a) { Inicio() }; saca("material_letra200_$n", "sage", 430, 932, 2f, a) { Inicio() } }
    }

    // ---- Foto ----

    private fun proyecto(): Triple<String, DesignPage, Int> { val d = DesignProjects.create("Muestra", 1080, 1350, 1000).getOrThrow(); val f = File(AppDisk.temp(), "fiordo.jpg").also { ImageIO.write(corta(tarde, 1080, 1350), "jpg", it) }.path.replace('\\', '/')
        val im = DesignProjects.addImage(d.id, f).getOrThrow(); val b = d.page; val p = b.plus(Designs.image(b, im.file, 1080, 1350).copy(x = 540f, y = 675f, w = 1080f, h = 1350f, locked = true)).plus(Designs.art(b, ArtShelf.find("p-red-heart")!!).copy(x = 880f, y = 1130f, w = 150f, h = 150f, rotation = 8f))
            .plus(Designs.text(b, "Silencio").copy(x = 540f, y = 250f, w = 860f, h = 190f, fontSize = 160f, color = 0xFFFFFFFF)); return Triple(d.id, p, p.items.last().id) }

    @Composable private fun Foto(id: String, p: DesignPage, elegido: Int?, parte: String, abajo: String, panel: @Composable () -> Unit) { val pics = rememberDesignPictures(id, p, 1080); val m = rememberTextMeasurer(); rememberDesignArts(p)
        Column(Modifier.fillMaxSize()) { Barra("Atardecer en el fiordo")
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val alto = if (maxHeight < 560.dp) maxHeight * 0.44f else maxHeight * 0.38f
                Column(Modifier.fillMaxSize()) {
                    DesignCanvas(p, setOfNotNull(elegido), null to null, pics.bitmaps::get, m, 10.dp, {}, { _, _, _ -> }, {}, Modifier.weight(1f).fillMaxWidth())
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { Redondo(AllThisIcons.Undo, "Deshacer"); Redondo(AllThisIcons.Undo, "Rehacer", false, true)
                        val partes = listOf("Añadir", "Capas", "Propiedades"); Row(Modifier.weight(1f).padding(start = 4.dp).then(Pon(CircleShape, Capa.HUECO)).padding(3.dp)) { partes.forEach { t -> Box(Modifier.weight(if (t.length > 8) 1.5f else 1f).height(42.dp).then(if (t == parte) Pon(CircleShape, Capa.PUESTO) else Modifier.clip(CircleShape)).pressable {}.padding(horizontal = 5.dp), contentAlignment = Alignment.Center) { FitText(t, MaterialTheme.typography.labelLarge, if (t == parte) AllThisColors.SageDeep else AllThisColors.InkSoft, oneLine = true) } } } }
                    Column(Modifier.fillMaxWidth().height(alto - 48.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { panel() }
                    Fila(listOf("Elementos" to AllThisIcons.Add, "Editar" to AllThisIcons.Crop2, "Color" to AllThisIcons.Tune, "Zonas" to AllThisIcons.MyLocation, "Efectos" to AllThisIcons.Star), abajo, true)
                } } } }
    private val AllThisIcons.Crop2 get() = Icons.Outlined.Crop

    @Composable private fun Rejilla(n: Int, l: List<@Composable (Modifier) -> Unit>) = Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { l.chunked(n).forEach { f -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { f.forEach { it(Modifier.weight(1f)) }; repeat(n - f.size) { Spacer(Modifier.weight(1f)) } } } }

    @Composable private fun Anadir() { val g = grande(); val base = DesignPage(1000, 700, background = 0xFF24364A); val tonos = DesignTones(Designs.palettes.first().second)
        Busca("Busca textos, pegatinas y formas", Modifier.padding(horizontal = 16.dp)); Temas(listOf("Todo", "Texto", "Pegatinas", "Formas", "Fotos", "Iconos"), "Todo")
        val textos = DesignTexts.all.take(if (g) 2 else 3).map { t -> val s = t.sample(base, tonos); val f: @Composable (Modifier) -> Unit = { m -> DesignPreview(s, { null }, m.aspectRatio(s.width / s.height.toFloat()).clip(RoundedCornerShape(Radii.md)).pressable {}) }; f }
        Rejilla(textos.size, textos)
        val arte = listOf("sol", "corazon", "estrella", "flor", "gato", "globo", "cafe", "avion", "montaña", "barco").flatMap { ArtShelf.search(ArtKind.STICKER, it).take(1) }.distinctBy { it.id }.take(if (g) 6 else 10)
        rememberDesignArts(base.copy(items = arte.mapIndexed { n, a -> Designs.art(base, a).copy(id = n + 1) }))
        Rejilla(if (g) 3 else 5, arte.map { a -> { m -> ArtTile(Designs.art(DesignPage(1000, 1000), a), a.name, "m-${a.id}", m.aspectRatio(1f)) {} } })
    }

    @Composable private fun Propiedades(p: DesignPage, i: DesignItem, tool: ItemTool) { val g = grande()
        // Con letra grande, el nombre arriba y las acciones debajo, con su texto. La cabecera de la app, que ahí lo pierde, queda tapada.
        if (g) { Text("Texto: Silencio", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 16.dp)); Fila(listOf("Duplicar" to AllThisIcons.Duplicate, "Fijar" to AllThisIcons.Lock, "Quitar" to AllThisIcons.Delete), null) }
        Column(Modifier.then(if (g) Modifier.clipToBounds().layout { m, c -> val q = m.measure(c); val y = 56.dp.roundToPx(); layout(q.width, q.height - y) { q.place(0, -y) } } else Modifier), verticalArrangement = Arrangement.spacedBy(8.dp)) { ItemPanel(p, i, i, emptyList(), tool, {}, {}, {}, {}, {}, {}, {}, false, {}, {}) } }

    @Composable private fun Efectos(m: Map<String, ImageBitmap>, on: String, nombres: List<Pair<String, String>>) { val g = grande()
        Busca("Busca: nieve, retro, cine…", Modifier.padding(horizontal = 16.dp)); Temas(listOf("Filtros", "Luces", "Ambiente", "Fiesta", "Texturas", "Pantallas", "Marcos"), "Luces")
        EditorSlider("Intensidad", 80f, 0f..100f, "80 %", 80f, "m-int", {}, {}, reset = null)
        Rejilla(if (g) 2 else 4, nombres.map { (k, n) -> { mo -> val s = k == on; Column(mo.clip(RoundedCornerShape(Radii.md)).pressable {}, horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(Radii.md)).border(if (s) 3.dp else 0.dp, if (s) AllThisColors.Sage else Color.Transparent, RoundedCornerShape(Radii.md))) { m[k]?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }; if (s) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(AllThisColors.Sage), contentAlignment = Alignment.Center) { Icon(AllThisIcons.Check, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(15.dp)) } }
            Text(n, style = MaterialTheme.typography.labelMedium, color = if (s) AllThisColors.SageDeep else AllThisColors.Ink, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.padding(top = 4.dp)) } } })
    }

    @Test fun foto() { val (id, p, e) = proyecto(); val i = p.item(e)!!
        todas("foto_propiedades") { Foto(id, p, e, "Propiedades", "Elementos") { Propiedades(p, i, ItemTool.FONT) } }
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) { saca("foto_anadir_${w}_letra${(l * 100).toInt()}", "sage", w, h, l) { Foto(id, p, null, "Añadir", "Elementos") { Anadir() } }
            saca("foto_capas_${w}_letra${(l * 100).toInt()}", "sage", w, h, l) { Foto(id, p, e, "Capas", "Elementos") { LayersPanel(p, setOf(e), {}, { _, _ -> }, {}) } } }
    }

    /** Con el motor de verdad: cada casilla es la foto con ese efecto. */
    @Test fun efectos() { val base = File(AppDisk.temp(), "base.jpg").path.replace('\\', '/'); val g = File(AppDisk.temp(), "grande.jpg").path.replace('\\', '/')
        ImageIO.write(corta(tarde, 320, 320), "jpg", File(base)); ImageIO.write(corta(tarde, 1200, 900), "jpg", File(g)); val luz = PhotoOverlay.entries.filter { it.group == FxGroup.LIGHT } + PhotoOverlay.entries.filter { it.group != FxGroup.LIGHT }
        fun pinta(de: String, w: Int, h: Int, e: PhotoEdit): ImageBitmap { val o = AppDisk.temp() + "/sale.jpg"; val err = PhotoEngine.render(de, PhotoGeometry.plan(w, h, e), 0.92f, o); assertTrue(err == null, "$err"); return File(o).readBytes().decodeToImageBitmap() }
        val m = luz.associate { it.name to pinta(base, 320, 320, PhotoEdit(fx = PhotoFx(overlay = it))) }; val vista = pinta(g, 1200, 900, PhotoEdit(fx = PhotoFx(overlay = PhotoOverlay.LEAK)))
        val c: @Composable () -> Unit = { Column(Modifier.fillMaxSize()) { Barra("Atardecer en el fiordo"); BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val alto = if (maxHeight < 560.dp) maxHeight * (if (grande()) 0.62f else 0.52f) else maxHeight * 0.50f
            Column(Modifier.fillMaxSize()) { Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Image(vista, "Foto con Luz cálida", Modifier.fillMaxSize().padding(vertical = 4.dp), contentScale = ContentScale.Fit) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { Redondo(AllThisIcons.Undo, "Deshacer"); Redondo(AllThisIcons.Undo, "Rehacer", false, true); Spacer(Modifier.weight(1f)); Row(Modifier.heightIn(min = 44.dp).clip(CircleShape).pressable {}.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(AllThisIcons.Compare, null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp)); Text(" Antes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink) } }
                Column(Modifier.fillMaxWidth().height(alto - 44.dp).verticalScroll(rememberScrollState()).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Efectos(m, "LEAK", luz.map { it.name to it.label }) }
                Fila(listOf("Elementos" to AllThisIcons.Add, "Editar" to AllThisIcons.Crop2, "Color" to AllThisIcons.Tune, "Zonas" to AllThisIcons.MyLocation, "Efectos" to AllThisIcons.Star), "Efectos", true) } } } }
        todas("efectos", c)
    }

    // ---- Vídeo ----

    @Composable private fun Mandos(desk: VideoDesk) { val g = grande(); val t = "${VideoTime.text(desk.shown)} / ${VideoTime.text(desk.edit.duration)}"
        Column(horizontalAlignment = Alignment.CenterHorizontally) { if (g) Letra(1.6f) { Text(t, style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f)) { Redondo(AllThisIcons.Undo, "Deshacer"); Redondo(AllThisIcons.Undo, "Rehacer", false, true) }
                Redondo(AllThisIcons.ChevronLeft, "Un fotograma atrás"); Box(Modifier.size(46.dp).then(Pon(CircleShape, Capa.BOTON)).pressable {}, contentAlignment = Alignment.Center) { Icon(AllThisIcons.Play, "Reproducir", tint = AllThisColors.OnAccent, modifier = Modifier.size(26.dp)) }; Redondo(AllThisIcons.ChevronRight, "Un fotograma adelante")
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { if (!g) Column(Modifier.padding(end = 8.dp), horizontalAlignment = Alignment.End) { Text(VideoTime.text(desk.shown), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, maxLines = 1); Text("de ${VideoTime.text(desk.edit.duration)}", style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft, maxLines = 1) } } } } }

    /** El sonido de los propios clips, con otro color y otra altura. La onda es inventada: la app aún no la calcula. */
    @Composable private fun Sonido(desk: VideoDesk, vista: TimelineView) { val c = AllThisColors; Canvas(Modifier.fillMaxWidth().height(28.dp)) { val s = VideoStrip(desk.edit, desk.seen, size.width, vista.zoom * density / VideoTime.SECOND); val gap = 1.dp.toPx(); val paso = 3.dp.toPx()
        desk.edit.clips.indices.forEach { i -> val (a, b) = s.span(i); if (b <= 0 || a >= size.width) return@forEach; drawRoundRect(c.LavenderContainer, Offset(a + gap, 0f), Size(b - a - 2 * gap, size.height), CornerRadius(5.dp.toPx()))
            var x = maxOf(a + paso * 2, paso * 2); while (x < minOf(b - paso * 2, size.width)) { val q = x - s.x(0); val h = size.height * (0.14f + 0.62f * abs(sin(q * 0.021f) * sin(q * 0.0063f + i) * (0.55f + 0.45f * sin(q * 0.37f)))); drawLine(c.Lavender, Offset(x, (size.height - h) / 2), Offset(x, (size.height + h) / 2), 1.5.dp.toPx(), StrokeCap.Round); x += paso } }
        drawLine(c.Surface, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 5.dp.toPx()); drawLine(c.Ink, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx()) } }

    /** Afinar sin arrastrar: cada toque, un fotograma. */
    @Composable private fun Fino(t: String, v: String, m: Modifier) = Row(m.then(Pon(RoundedCornerShape(Radii.md), Capa.HUECO)).padding(2.dp), verticalAlignment = Alignment.CenterVertically) { Redondo(AllThisIcons.ChevronLeft, "$t, un fotograma antes"); Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Text(t, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft, maxLines = 1); Text(v, style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, maxLines = 1) }; Redondo(AllThisIcons.ChevronRight, "$t, un fotograma después") }

    @Composable private fun Clip(desk: VideoDesk) { val g = grande(); val c = desk.clip!!; Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().then(Pon(RoundedCornerShape(Radii.lg), Capa.TARJETA)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Clip ${desk.current + 1} de ${desk.edit.clips.size}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, modifier = Modifier.weight(1f)); Text(VideoTime.text(c.length), style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft) }
        if (g) { Fino("Principio", VideoTime.text(c.from), Modifier.fillMaxWidth()); Fino("Final", VideoTime.text(c.to), Modifier.fillMaxWidth()) } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Fino("Principio", VideoTime.text(c.from), Modifier.weight(1f)); Fino("Final", VideoTime.text(c.to), Modifier.weight(1f)) }
        Text("Velocidad", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink); Temas(listOf("0,5×", "1×", "1,5×", "2×", "4×"), "1×", 0.dp)
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Volumen", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, modifier = Modifier.weight(1f)); Text("100 %", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft) }
        Box(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.CenterStart) { Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(AllThisColors.Outline)); Box(Modifier.fillMaxWidth(0.5f).height(6.dp).clip(CircleShape).background(AllThisColors.Sage)); Row(Modifier.fillMaxWidth()) { Spacer(Modifier.weight(1f)); Box(Modifier.size(24.dp).then(Pon(CircleShape, Capa.BOTON))); Spacer(Modifier.weight(1f)) } } } }

    @Composable private fun Video(desk: VideoDesk, forma: Float) { val vista = remember { TimelineView() }; val img = remember(forma) { (if (forma > 1) corta(dia, 1280, 720) else corta(alta, 720, 1280)).toComposeImageBitmap() }; val g = grande()
        Column(Modifier.fillMaxSize()) { Barra("Paseo por el fiordo"); BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val bajo = maxHeight < 560.dp; val ancha = maxWidth / forma
            Column(Modifier.fillMaxSize()) {
                // Horizontal: justo su alto, y lo que queda es para trabajar. Vertical: todo lo que sobre, sin quitar nada de abajo.
                val hueco = if (forma > 1 && !bajo) Modifier.fillMaxWidth().height(ancha) else Modifier.fillMaxWidth().weight(1f)
                Box(hueco, contentAlignment = Alignment.Center) { Image(img, "Vista previa del vídeo", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                Mandos(desk); VideoTimeline(desk, vista, tall = if (bajo) 40.dp else if (forma > 1) 84.dp else 64.dp); Sonido(desk, vista)
                Fila(listOf("Dividir" to Icons.Outlined.ContentCut, "Añadir" to AllThisIcons.Add, "Quitar" to AllThisIcons.Delete, "Ampliar" to AllThisIcons.Search, "Ajustar" to AllThisIcons.Tune), if (forma > 1 && !bajo) "Ajustar" else null)
                if (forma > 1 && !bajo) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) { Clip(desk) }
                Fila(listOf("Clips" to Icons.Outlined.ContentCut, "Velocidad" to Icons.Outlined.Speed, "Audio" to Icons.AutoMirrored.Outlined.VolumeUp, "Formato" to Icons.Outlined.Crop, "Color" to AllThisIcons.Tune), "Clips", true)
            } } } }

    @Test fun video() { fun mesa(alto: Boolean): VideoDesk { val f = if (alto) listOf(VideoFicticio.archivo(9.0, 1080, 1920), VideoFicticio.archivo(4.0, 1080, 1920)) else listOf(VideoFicticio.archivo(4.0), VideoFicticio.archivo(3.0), VideoFicticio.archivo(9.0)); return VideoDesk(VideoProjects.create(f, "Muestra", if (alto) 2000 else 1000).first.getOrThrow(), null).also { it.seek(2 * VideoTime.SECOND) } }
        val h = mesa(false); val v = mesa(true); try { todas("video_horizontal") { Video(h, 16 / 9f) }; todas("video_vertical") { Video(v, 9 / 16f) } } finally { h.release(); v.release() } }
}
