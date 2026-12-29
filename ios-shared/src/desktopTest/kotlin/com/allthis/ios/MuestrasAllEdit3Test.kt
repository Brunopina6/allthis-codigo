package com.allthis.ios

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.LocalCardDecor
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AllThisTheme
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
import kotlin.math.pow
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import java.awt.Color as Tinta

/**
 * Tercera propuesta de AllEdit (28-dic): la organización que pide Bruno, con los colores de cada tema. Accesos de color y rejilla de iconos en el inicio;
 * en el editor, la imagen arriba, los mandos debajo, las pistas o las capas y una fila de herramientas. Son muestras: no forman parte de la app.
 * Las fotos son paisajes calculados por ordenador (ALLTHIS_FOTOS_MUESTRA) o, si no están, un degradado.
 */
class MuestrasAllEdit3Test {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/propuesta-3" } ?: "build/muestras-alledit-3").apply { mkdirs() }
    private fun foto(n: String): BufferedImage { val f = System.getenv("ALLTHIS_FOTOS_MUESTRA")?.let { File(it, "$n.png") }; if (f?.exists() == true) return ImageIO.read(f)
        val w = if (n == "alta") 900 else 1600; val h = if (n == "alta") 1600 else 1200; return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.paint = GradientPaint(0f, 0f, Tinta(90, 140, 200), 0f, h.toFloat(), Tinta(240, 190, 150)); g.fillRect(0, 0, w, h); g.dispose() } }
    private fun corta(i: BufferedImage, w: Int, h: Int): BufferedImage { val k = maxOf(w / i.width.toDouble(), h / i.height.toDouble()); return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { val g = it.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC); val a = (i.width * k).toInt(); val b = (i.height * k).toInt(); g.drawImage(i, (w - a) / 2, (h - b) / 2, a, b, null); g.dispose() } }
    private fun jpg(i: BufferedImage) = ByteArrayOutputStream().also { ImageIO.write(i, "jpg", it) }.toByteArray()
    private val tarde by lazy { foto("tarde") }; private val dia by lazy { foto("dia") }; private val alta by lazy { foto("alta") }; private val lago by lazy { foto("lago") }

    private val ficticio = VideoFicticio()
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-muestras3").toFile().path)
        VideoEngine.fake = object : VideoFake by ficticio { override fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) {
            val s = info(path).first!!; val k = side / maxOf(s.width, s.height).toFloat(); val b = jpg(corta(if (s.duration < 5 * VideoTime.SECOND) lago else if (s.width < s.height) alta else dia, (s.width * k).toInt(), (s.height * k).toInt())); for (t in times) { if (!go()) return; each(t, b) } } }
        runBlocking { assertTrue(ArtShelf.load()) }
    }
    @After fun luego() { VideoEngine.fake = null }

    /** Como en la app: fondo del tema y los márgenes de un iPhone con isla o de uno antiguo. */
    @OptIn(ExperimentalComposeUiApi::class)
    private fun saca(nombre: String, tema: String, w: Int, h: Int, letra: Float, contenido: @Composable () -> Unit) {
        val antes = ThemeState.current; ThemeState.current = IosThemes.byKey(tema); val glass = GlassThemes.spec(tema); val isla = h > 700
        try { val s = ImageComposeScene(w * 2, h * 2, Density(2f, letra)) { CompositionLocalProvider(LocalGlass provides glass, LocalCardDecor provides glass?.let { cardDecorOf(it) }) { AllThisTheme {
                Box(Modifier.fillMaxSize().then(if (glass != null) Modifier.glassBackground(glass) else Modifier.background(Brush.verticalGradient(listOf(AllThisColors.Background, AllThisColors.BackgroundAlt))))) {
                    Box(Modifier.fillMaxSize().padding(top = if (isla) 54.dp else 20.dp)) { contenido() }
                    if (isla) { Box(Modifier.align(Alignment.TopCenter).padding(top = 11.dp).size(122.dp, 36.dp).clip(CircleShape).background(Color.Black)); Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(140.dp, 5.dp).clip(CircleShape).background(AllThisColors.Ink)) }
                } } } }
            repeat(40) { s.render(it * 50_000_000L).close(); Thread.sleep(20) }
            val f = File(out, "$nombre.png"); f.writeBytes(s.render(2_100_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); s.close(); assertTrue(f.length() > 8_000, "vacía: $nombre")
        } finally { ThemeState.current = antes }
    }
    private fun todas(nombre: String, temas: List<String> = listOf("neon", "blue", "glass-aurora", "glass-perla"), contenido: @Composable () -> Unit) {
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) saca("${nombre}_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, contenido)
        for (t in temas) saca("${nombre}_tema_$t", t, 430, 932, 1f, contenido)
    }

    // ---- Piezas ----

    private fun mezcla(a: Color, b: Color, f: Float) = Color(a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f)
    private fun contraste(a: Color, b: Color): Double { fun k(v: Float) = if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        fun luz(c: Color) = 0.2126 * k(c.red) + 0.7152 * k(c.green) + 0.0722 * k(c.blue)
        val x = luz(a); val y = luz(b); return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) }
    /** Dos tonos del acento del tema en los que se lee lo escrito. */
    private fun acento(): Pair<Color, Color> { val c = AllThisColors; val b = listOf(c.Sage, c.SageDark, c.SageDeep).firstOrNull { contraste(it, c.OnAccent) >= 4.5 } ?: c.SageDark
        val claro = listOf(0.8f, 0.6f, 0.4f, 0.2f, 0f).map { mezcla(b, c.AccentTop, it) }.first { it == b || contraste(it, c.OnAccent) >= 4.5 }; return claro to b }
    @Composable private fun grande() = LocalDensity.current.fontScale >= 1.4f
    @Composable private fun Letra(tope: Float, c: @Composable () -> Unit) { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(tope)), content = c) }
    @Composable private fun Toque(icono: ImageVector, dice: String, activo: Boolean = true, espejo: Boolean = false, tam: Dp = 23.dp, tinta: Color = AllThisColors.Ink) = Box(Modifier.size(44.dp).clip(CircleShape).pressable {}, contentAlignment = Alignment.Center) { Icon(icono, dice, tint = if (activo) tinta else AllThisColors.InkMuted.copy(alpha = 0.55f), modifier = Modifier.size(tam).then(if (espejo) Modifier.scale(-1f, 1f) else Modifier)) }
    @Composable private fun suelo(): Modifier = if (LocalGlass.current != null) Modifier.background(AllThisColors.Surface.copy(alpha = 0.78f)) else Modifier.background(AllThisColors.Surface)

    // ---- Inicio ----

    @Composable private fun Acceso(t: String, i: ImageVector, m: Modifier) { val (a, b) = acento(); Column(m.clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(a, b))).pressable {}.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(i, null, tint = AllThisColors.OnAccent, modifier = Modifier.size(32.dp)); Spacer(Modifier.height(7.dp)); Text(t, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = AllThisColors.OnAccent, textAlign = TextAlign.Center) } }
    @Composable private fun Segundo(t: String, i: ImageVector, m: Modifier) = Row(m.clip(RoundedCornerShape(12.dp)).then(suelo()).border(1.dp, AllThisColors.Outline, RoundedCornerShape(12.dp)).pressable {}.padding(horizontal = 9.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(i, null, tint = AllThisColors.SageDark, modifier = Modifier.size(22.dp)); Text(t, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, maxLines = 2) }

    /** En un iPhone estrecho, el icono va encima para que el nombre quepa entero. */
    @Composable private fun SegundoEstrecho(t: String, i: ImageVector, m: Modifier) = Column(m.clip(RoundedCornerShape(12.dp)).then(suelo()).border(1.dp, AllThisColors.Outline, RoundedCornerShape(12.dp)).pressable {}.padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)) {
        Icon(i, null, tint = AllThisColors.SageDark, modifier = Modifier.size(20.dp)); Text(t, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink, maxLines = 1, softWrap = false) }

    private val atajos = listOf("Recortar" to Icons.Outlined.Crop, "Filtros" to Icons.Outlined.FilterVintage, "Efectos" to Icons.Outlined.AutoAwesome, "Quitar fondo" to Icons.Outlined.PersonOutline,
        "Unir vídeos" to Icons.Outlined.VideoLibrary, "Velocidad" to Icons.Outlined.Speed, "Marcos" to Icons.Outlined.FilterFrames, "Varias fotos" to Icons.Outlined.Collections)

    private class Obra(val nombre: String, val detalle: String, val icono: ImageVector, val imagen: ImageBitmap?, val hoja: DesignPage? = null)

    @Composable private fun Inicio() { val g = grande(); val c = AllThisColors
        val cartel = remember { DesignTemplates.all.first { it.photos == 0 && it.width < it.height }.page() }
        val obras = remember { listOf(Obra("Paseo por el fiordo", "Vídeo · 0:13 · Hoy, 18:20", AllThisIcons.Video, corta(alta, 300, 300).toComposeImageBitmap()), Obra("Atardecer", "Foto · Hoy, 12:05", AllThisIcons.Photo, corta(tarde, 300, 300).toComposeImageBitmap()), Obra("Cartel de la fiesta", "Diseño · Ayer, 21:40", AllThisIcons.Image, null, cartel), Obra("Lago de mañana", "Foto · 24 dic", AllThisIcons.Photo, corta(lago, 300, 300).toComposeImageBitmap())) }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 6.dp).heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) { Toque(AllThisIcons.Back, "Volver"); Letra(1.5f) { Text("AllEdit", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.Heading, maxLines = 1, modifier = Modifier.weight(1f)) }; Toque(AllThisIcons.Search, "Buscar plantillas"); Toque(AllThisIcons.Files, "Abrir desde Archivos") }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 12.dp)) {
                if (g) Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Acceso("Nuevo vídeo", Icons.Outlined.AddBox, Modifier.fillMaxWidth().heightIn(min = 96.dp)); Acceso("Editar foto", Icons.Outlined.Image, Modifier.fillMaxWidth().heightIn(min = 96.dp)); Segundo("Nuevo diseño", Icons.Outlined.Draw, Modifier.fillMaxWidth().heightIn(min = 52.dp)); Segundo("Plantillas", Icons.Outlined.DashboardCustomize, Modifier.fillMaxWidth().heightIn(min = 52.dp)) }
                else BoxWithConstraints { val estrecho = maxWidth < 370.dp; Row(Modifier.padding(horizontal = 16.dp).height(118.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { Acceso("Nuevo vídeo", Icons.Outlined.AddBox, Modifier.weight(if (estrecho) 1.15f else 1.45f).fillMaxHeight()); Acceso("Editar foto", Icons.Outlined.Image, Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.weight(if (estrecho) 1.2f else 1.08f), verticalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Nuevo diseño" to Icons.Outlined.Draw, "Plantillas" to Icons.Outlined.DashboardCustomize).forEach { (t, i) -> val m = Modifier.fillMaxWidth().weight(1f); if (estrecho) SegundoEstrecho(t, i, m) else Segundo(t, i, m) } } } }
                Spacer(Modifier.height(14.dp))
                val n = if (g) 2 else 4
                atajos.chunked(n).forEach { f -> Row(Modifier.padding(horizontal = 8.dp)) { f.forEach { (t, i) -> Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).pressable {}.padding(vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) { Icon(i, null, tint = c.Ink, modifier = Modifier.size(26.dp)); Text(t, style = MaterialTheme.typography.labelMedium, color = c.Ink, textAlign = TextAlign.Center, maxLines = 2) } } } }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) { Text("Proyectos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.Ink, modifier = Modifier.weight(1f))
                    Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).pressable {}.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text("Todos", style = MaterialTheme.typography.labelLarge, color = c.SageDark); Icon(Icons.Outlined.KeyboardArrowDown, null, tint = c.SageDark, modifier = Modifier.size(20.dp)) } }
                obras.forEach { o -> Row(Modifier.fillMaxWidth().pressable {}.padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(mezcla(c.SurfaceSubtle, c.Outline, 0.5f)), contentAlignment = Alignment.Center) { o.imagen?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }; o.hoja?.let { DesignPreview(it, { null }, Modifier.fillMaxSize().padding(4.dp)) } }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) { Text(o.nombre, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c.Ink, maxLines = if (g) 2 else 1, overflow = TextOverflow.Ellipsis)
                        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) { Icon(o.icono, null, tint = c.InkSoft, modifier = Modifier.size(15.dp)); Text(o.detalle, style = MaterialTheme.typography.labelMedium, color = c.InkSoft) } }
                    Toque(AllThisIcons.MoreHoriz, "Opciones de ${o.nombre}") } }
            }
        } }

    // ---- Editor: lo común ----

    /** Una línea: cerrar, nombre, medida con la que sale y Exportar. */
    @Composable private fun Barra(nombre: String, medida: String) { val (_, b) = acento(); Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) { Toque(AllThisIcons.Close, "Cerrar. Los cambios están guardados")
        BoxWithConstraints(Modifier.weight(1f)) { if (maxWidth >= 100.dp * LocalDensity.current.fontScale) Text(nombre, style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis) }; Letra(1.45f) {
            Row(Modifier.heightIn(min = 44.dp).padding(vertical = 5.dp).clip(RoundedCornerShape(9.dp)).then(suelo()).border(1.dp, AllThisColors.Outline, RoundedCornerShape(9.dp)).pressable {}.padding(start = 10.dp, end = 5.dp).heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) { Text(medida, style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, maxLines = 1); Icon(Icons.Outlined.KeyboardArrowDown, null, tint = AllThisColors.Ink, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(8.dp)); Box(Modifier.heightIn(min = 44.dp).padding(vertical = 5.dp).clip(RoundedCornerShape(9.dp)).background(b).pressable {}.padding(horizontal = 14.dp).heightIn(min = 34.dp), contentAlignment = Alignment.Center) { Text("Exportar", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = AllThisColors.OnAccent, maxLines = 1) } } } }

    /** Herramientas con icono y nombre; la fila se desliza y la última asoma. */
    @Composable private fun Fila(l: List<Pair<String, ImageVector>>, puesta: String? = null, volver: Boolean = false) = Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (volver) { Box(Modifier.padding(end = 4.dp).width(36.dp).height(52.dp).clip(RoundedCornerShape(10.dp)).background(AllThisColors.SurfaceSubtle).pressable {}, contentAlignment = Alignment.Center) { Icon(AllThisIcons.ChevronLeft, "Volver a las herramientas", tint = AllThisColors.Ink) } }
        l.forEach { (t, i) -> val k = if (t == puesta) AllThisColors.SageDark else AllThisColors.Ink; Column(Modifier.widthIn(min = 66.dp).clip(RoundedCornerShape(10.dp)).pressable {}.padding(horizontal = 7.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) { Icon(i, null, tint = k, modifier = Modifier.size(24.dp)); Text(t, style = MaterialTheme.typography.labelMedium, color = k, maxLines = 1, softWrap = false) } } }

    /** Un mando fino: nombre, línea y valor en una sola fila. [centro]: el cero está en medio. */
    @Composable private fun Mando(nombre: String, valor: String, f: Float, centro: Boolean) { val c = AllThisColors; val g = grande()
        val linea: @Composable (Modifier) -> Unit = { m -> BoxWithConstraints(m.height(40.dp), contentAlignment = Alignment.CenterStart) { val w = maxWidth - 22.dp; Box(Modifier.padding(horizontal = 11.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(c.OutlineStrong)); val de = if (centro) minOf(0.5f, f) else 0f; val a = if (centro) maxOf(0.5f, f) else f
            Box(Modifier.padding(start = 11.dp + w * de).width(w * (a - de)).height(3.dp).background(c.SageDark)); if (centro) Box(Modifier.padding(start = 10.dp + w * 0.5f).size(2.dp, 10.dp).background(c.InkSoft)); Box(Modifier.padding(start = w * f).size(22.dp).clip(CircleShape).background(c.Surface).border(2.5.dp, c.SageDark, CircleShape)) } }
        if (g) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Row { Text(nombre, style = MaterialTheme.typography.labelLarge, color = c.Ink, modifier = Modifier.weight(1f)); Text(valor, style = MaterialTheme.typography.labelLarge, color = c.Ink) }; linea(Modifier.fillMaxWidth()) }
        else Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Text(nombre, style = MaterialTheme.typography.labelLarge, color = c.Ink); linea(Modifier.weight(1f).padding(horizontal = 8.dp)); Text(valor, style = MaterialTheme.typography.labelLarge, color = c.Ink, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 34.dp)) } }

    /** Cabecera de un panel: sus partes, como texto, y el visto. */
    @Composable private fun Partes(l: List<String>, on: String) = Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 8.dp)) { l.forEach { t -> val s = t == on; val ver = remember { BringIntoViewRequester() }; if (s) LaunchedEffect(Unit) { repeat(3) { withFrameNanos { } }; ver.bringIntoView() }
        Column(Modifier.bringIntoViewRequester(ver).width(IntrinsicSize.Max).heightIn(min = 44.dp).pressable {}.padding(horizontal = 9.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { Text(t, style = MaterialTheme.typography.labelLarge, fontWeight = if (s) FontWeight.Bold else FontWeight.Medium, color = if (s) AllThisColors.Ink else AllThisColors.InkSoft, maxLines = 1); Box(Modifier.padding(top = 4.dp).height(2.dp).fillMaxWidth().background(if (s) AllThisColors.SageDark else Color.Transparent)) } } }
        Toque(AllThisIcons.Check, "Hecho", tinta = AllThisColors.SageDark, tam = 26.dp) }

    /** Los mandos bajo la imagen: comparar, lo del medio, y deshacer y rehacer. */
    @Composable private fun Mandos(ampliar: Boolean = false, medio: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { val g = grande()
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { if (ampliar) Toque(Icons.Outlined.OpenInFull, "Ver a pantalla completa", tam = 20.dp)
            val m = Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).pressable {}.padding(horizontal = if (g) 4.dp else 7.dp); val icono: @Composable () -> Unit = { Icon(AllThisIcons.Compare, null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp)) }; val texto: @Composable () -> Unit = { Letra(1.45f) { Text("Antes", style = MaterialTheme.typography.labelLarge, color = AllThisColors.Ink, maxLines = 1, softWrap = false) } }
            if (g) Column(m, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { icono(); texto() } else Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { icono(); texto() } }
        medio(); Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) { Toque(AllThisIcons.Undo, "Deshacer"); Toque(AllThisIcons.Undo, "Rehacer", false, true) } }

    @Composable private fun Marco(barra: @Composable () -> Unit, abajo: @Composable ColumnScope.(Boolean) -> Unit, vista: @Composable BoxScope.() -> Unit) = Column(Modifier.fillMaxSize()) { barra(); BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val bajo = maxHeight < 560.dp
        Column(Modifier.fillMaxSize()) { Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center, content = vista)
            Column(Modifier.fillMaxWidth().then(suelo()).padding(bottom = if (bajo) 0.dp else 22.dp)) { abajo(bajo) } } } }

    /** Lo que se dibuja y todavía no existe lo dice la propia imagen. */
    @Composable private fun BoxScope.Aviso(t: String) = Letra(1.3f) { Text(t, style = MaterialTheme.typography.labelMedium, color = AllThisColors.Ink, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.TopCenter).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(AllThisColors.Surface).padding(8.dp)) }

    // ---- Vídeo ----

    /** OBJETIVO: cómo queda la pantalla cuando existan las herramientas que faltan. No es lo que hay hoy, y la imagen lo dice. */
    private enum class Modo { NORMAL, TROZO, AJUSTAR, AUDIO, OBJETIVO }

    /** Una fila de debajo del vídeo, a su misma escala: el botón para traer algo o la barra de lo que ya hay. */
    @Composable private fun Pista(desk: VideoDesk, vista: TimelineView, alto: Dp, icono: ImageVector, pide: String, nombre: String?, elegida: Boolean) = BoxWithConstraints(Modifier.fillMaxWidth().height(alto)) { val c = AllThisColors; val x0 = maxWidth / 2 - (vista.zoom * desk.seen / VideoTime.SECOND.toFloat()).dp
        val forma = RoundedCornerShape(6.dp)
        if (x0 > 60.dp) Box(Modifier.padding(start = x0 - alto - 8.dp).size(alto).clip(forma).background(c.SurfaceSubtle), contentAlignment = Alignment.Center) { Icon(icono, null, tint = c.InkSoft, modifier = Modifier.size(18.dp)) }
        Row(Modifier.padding(start = maxOf(x0, 0.dp)).fillMaxSize().clip(forma).background(if (nombre == null) c.SurfaceSubtle else c.LavenderContainer).then(if (elegida) Modifier.border(2.5.dp, c.SageDark, forma) else Modifier).pressable {}.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Icon(if (nombre == null) AllThisIcons.Add else icono, null, tint = if (nombre == null) c.InkSoft else c.Lavender, modifier = Modifier.size(17.dp)); Letra(1.3f) { Text(nombre ?: pide, style = MaterialTheme.typography.labelMedium, color = if (nombre == null) c.InkSoft else c.Ink, maxLines = 1) } }
        Box(Modifier.align(Alignment.Center).width(2.dp).fillMaxHeight().background(c.Ink)) }

    @Composable private fun Video(desk: VideoDesk, forma: Float, modo: Modo) { val vista = remember { TimelineView() }; val img = remember(forma) { (if (forma > 1) corta(dia, 1280, 720) else corta(alta, 720, 1280)).toComposeImageBitmap() }; val g = grande(); val c = AllThisColors; val meta = modo == Modo.OBJETIVO
        val tiempo: @Composable () -> Unit = { Text(VideoTime.text(desk.shown), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = c.Ink); Text(" / ${VideoTime.text(desk.edit.duration)}", style = MaterialTheme.typography.labelMedium, color = c.InkSoft) }
        Marco({ Barra("Paseo por el fiordo", "1080p") }, { bajo -> val alto = if (bajo) 44.dp else 58.dp; val fila = if (bajo) 28.dp else 34.dp
            Mandos(meta) { if (!meta) Toque(AllThisIcons.ChevronLeft, "Un fotograma atrás"); Toque(Icons.Filled.PlayArrow, "Reproducir", tam = 34.dp); if (!meta) Toque(AllThisIcons.ChevronRight, "Un fotograma adelante") }
            if (g) Letra(1.5f) { Row(Modifier.padding(start = 14.dp)) { tiempo() } }
            Box(Modifier.fillMaxWidth()) {
                Column { VideoTimeline(desk, vista, tall = alto); Spacer(Modifier.height(4.dp)); Pista(desk, vista, fila, Icons.Outlined.MusicNote, "Añadir audio", desk.project.audios.firstOrNull()?.name, modo == Modo.AUDIO)
                    if (meta) { Spacer(Modifier.height(4.dp)); Pista(desk, vista, fila, Icons.Outlined.TextFields, "Añadir texto", null, false) } }
                if (!g) Row(Modifier.background(Brush.horizontalGradient(0f to c.Surface, 0.8f to c.Surface, 1f to c.Surface.copy(alpha = 0f))).padding(start = 14.dp, end = 30.dp)) { tiempo() }
                if (!g && desk.seen == 0L) Column(Modifier.padding(start = 12.dp, top = 24.dp).clip(RoundedCornerShape(8.dp)).pressable {}.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.AutoMirrored.Outlined.VolumeOff, null, tint = c.Ink, modifier = Modifier.size(22.dp)); Text("Silenciar", style = MaterialTheme.typography.labelSmall, color = c.Ink) }
                Box(Modifier.align(Alignment.TopEnd).padding(end = 10.dp, top = if (bajo) 21.dp else 28.dp).size(38.dp).clip(RoundedCornerShape(9.dp)).background(c.Surface).border(1.dp, c.OutlineStrong, RoundedCornerShape(9.dp)).pressable {}, contentAlignment = Alignment.Center) { Icon(AllThisIcons.Add, "Añadir vídeo al final", tint = c.Ink, modifier = Modifier.size(24.dp)) } }
            Spacer(Modifier.height(if (bajo) 4.dp else 14.dp))
            when (modo) {
                Modo.NORMAL -> Fila(listOf("Editar" to Icons.Outlined.ContentCut, "Audio" to Icons.Outlined.MusicNote, "Filtros" to Icons.Outlined.FilterVintage, "Ajustar" to AllThisIcons.Tune, "Formato" to Icons.Outlined.AspectRatio))
                Modo.OBJETIVO -> Fila(listOf("Editar" to Icons.Outlined.ContentCut, "Audio" to Icons.Outlined.MusicNote, "Texto" to Icons.Outlined.TextFields, "Efectos" to Icons.Outlined.AutoAwesome, "Superposición" to Icons.Outlined.PictureInPicture, "Subtítulos" to Icons.Outlined.Subtitles, "Filtros" to Icons.Outlined.FilterVintage, "Ajustar" to AllThisIcons.Tune, "Pegatinas" to Icons.Outlined.EmojiEmotions, "Formato" to Icons.Outlined.AspectRatio, "Fondo" to Icons.Outlined.Wallpaper))
                Modo.TROZO -> Fila(listOf("Dividir" to Icons.Outlined.ContentCut, "Velocidad" to Icons.Outlined.Speed, "Volumen" to Icons.AutoMirrored.Outlined.VolumeUp, "Encuadre" to Icons.Outlined.Crop, "Duplicar" to AllThisIcons.Duplicate, "Quitar" to AllThisIcons.Delete, "Mover antes" to AllThisIcons.Back, "Mover después" to AllThisIcons.Arrow), volver = true)
                Modo.AJUSTAR -> { Partes(listOf("Luz", "Contraste", "Altas luces", "Sombras", "Blancos", "Negros", "Saturación", "Viveza", "Temperatura", "Tinte"), "Contraste"); Mando("Contraste", "+24", 0.62f, true); Spacer(Modifier.height(8.dp)) }
                Modo.AUDIO -> { Partes(listOf("Volumen", "Subir al empezar", "Bajar al acabar", "Cambiar", "Quitar"), "Volumen"); Mando("Volumen", "100 %", 1f, false); Spacer(Modifier.height(8.dp)) }
            } }) { Image(img, "Vista previa del vídeo", Modifier.fillMaxSize().padding(bottom = 2.dp), contentScale = ContentScale.Fit)
                if (meta) Aviso("Objetivo, aún no funciona entero: faltan Texto, Efectos, Superposición, Subtítulos, Pegatinas, Fondo y pantalla completa") } }

    private fun mesa(alto: Boolean, audio: Boolean, t: Long): VideoDesk { val f = if (alto) listOf(VideoFicticio.archivo(9.0, 1080, 1920), VideoFicticio.archivo(4.0, 1080, 1920)) else listOf(VideoFicticio.archivo(9.0), VideoFicticio.archivo(4.0)); val p = VideoProjects.create(f, "Muestra", if (alto) 2000 else if (audio) 3000 else 1000).first.getOrThrow()
        return VideoDesk(p, null).also { d -> if (audio) { File(VideoProjects.dir(p.id), "audio-1.mp3").writeText("audio;${60 * VideoTime.SECOND}"); assertEquals(null, d.bringSound(VideoAudio("audio-1.mp3", 60 * VideoTime.SECOND, "Audio de ejemplo"), com.allthis.ios.data.VideoSpot())) }; d.seek(t) } }

    // ---- Foto ----

    private fun proyecto(): Triple<String, DesignPage, Int> { val d = DesignProjects.create("Muestra", 1080, 1350, 1000).getOrThrow(); val f = File(AppDisk.temp(), "fiordo.jpg").also { ImageIO.write(corta(tarde, 1080, 1350), "jpg", it) }.path.replace('\\', '/')
        val im = DesignProjects.addImage(d.id, f).getOrThrow(); val b = d.page; val p = b.plus(Designs.image(b, im.file, 1080, 1350).copy(x = 540f, y = 675f, w = 1080f, h = 1350f, locked = true)).plus(Designs.art(b, ArtShelf.find("p-red-heart")!!).copy(x = 880f, y = 1130f, w = 150f, h = 150f, rotation = 8f))
            .plus(Designs.text(b, "Silencio").copy(x = 540f, y = 470f, w = 760f, h = 200f, fontSize = 160f, color = 0xFFFFFFFF)); return Triple(d.id, p, p.items.last().id) }

    /** Las capas, en el sitio que en vídeo ocupan las pistas: de atrás hacia delante. */
    @Composable private fun Capas(p: DesignPage, elegida: Int?, mini: ImageBitmap) = Letra(1.5f) { val c = AllThisColors; Row(Modifier.fillMaxWidth().padding(end = 10.dp, top = 4.dp, bottom = 4.dp)) { Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        p.items.forEach { i -> val s = i.id == elegida; Column(Modifier.widthIn(min = 58.dp).pressable {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) { Box(Modifier.size(54.dp).clip(RoundedCornerShape(9.dp)).background(c.SurfaceSubtle).border(if (s) 2.5.dp else 1.dp, if (s) c.SageDark else c.Outline, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
            when (i.kind) { DesignKind.IMAGE -> Image(mini, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop); DesignKind.TEXT -> Icon(Icons.Outlined.TextFields, null, tint = c.Ink, modifier = Modifier.size(27.dp)); else -> DesignPreview(DesignPage(200, 200, background = null).let { q -> q.copy(items = listOf(i.copy(x = 100f, y = 100f, w = 130f, h = 130f, rotation = 0f))) }, { null }, Modifier.fillMaxSize().padding(5.dp)) } }
            Text(when (i.kind) { DesignKind.IMAGE -> "Foto"; DesignKind.TEXT -> "Silencio"; else -> "Corazón" }, style = MaterialTheme.typography.labelSmall, color = if (s) c.SageDark else c.InkSoft, maxLines = 1) } } }
        Column(Modifier.padding(start = 10.dp).widthIn(min = 58.dp).pressable {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) { Box(Modifier.size(54.dp).clip(RoundedCornerShape(9.dp)).border(1.dp, c.OutlineStrong, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) { Icon(AllThisIcons.Add, null, tint = c.Ink) }; Text("Añadir", style = MaterialTheme.typography.labelSmall, color = c.Ink, maxLines = 1) } } }

    @Test fun inicio() = todas("inicio") { Inicio() }

    @Test fun video() { val v = mesa(true, false, 0); val a = mesa(true, true, 3 * VideoTime.SECOND); val h = mesa(false, false, 0); try {
        todas("video") { Video(v, 9 / 16f, Modo.NORMAL) }; for ((w, hh) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) { val n = "${w}_letra${(l * 100).toInt()}"; saca("video_trozo_$n", "sage", w, hh, l) { Video(a, 9 / 16f, Modo.TROZO) }; saca("video_audio_$n", "sage", w, hh, l) { Video(a, 9 / 16f, Modo.AUDIO) }; saca("video_objetivo_$n", "sage", w, hh, l) { Video(v, 9 / 16f, Modo.OBJETIVO) }; saca("video_ajustar_$n", "sage", w, hh, l) { Video(a, 9 / 16f, Modo.AJUSTAR) }; saca("video_horizontal_$n", "sage", w, hh, l) { Video(h, 16 / 9f, Modo.NORMAL) } } } finally { v.release(); a.release(); h.release() } }

    @Test fun foto() { val (id, p, e) = proyecto(); val mini = corta(tarde, 160, 160).toComposeImageBitmap(); val base = File(AppDisk.temp(), "base.jpg").path.replace('\\', '/'); val gr = File(AppDisk.temp(), "grande.jpg").path.replace('\\', '/'); ImageIO.write(corta(tarde, 240, 240), "jpg", File(base)); ImageIO.write(corta(tarde, 1080, 1350), "jpg", File(gr))
        fun pinta(de: String, w: Int, h: Int, x: PhotoEdit): ImageBitmap { val o = AppDisk.temp() + "/sale.jpg"; val err = PhotoEngine.render(de, PhotoGeometry.plan(w, h, x), 0.92f, o); assertTrue(err == null, "$err"); return File(o).readBytes().decodeToImageBitmap() }
        val filtros = PhotoFilters.all.filter { it.group == FilterGroup.CINE }.ifEmpty { PhotoFilters.all }.take(8); val casillas = filtros.map { it.name to pinta(base, 240, 240, PhotoEdit(filter = it.id)) }; val puesto = filtros[1]; val vista = pinta(gr, 1080, 1350, PhotoEdit(filter = puesto.id, amount = 0.8f))
        val capas: @Composable () -> Unit = { val pics = rememberDesignPictures(id, p, 1080); val m = rememberTextMeasurer(); rememberDesignArts(p)
            Marco({ Barra("Atardecer", "Original") }, { bajo -> Mandos { Letra(1.45f) { Text("Ajustada", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft, maxLines = 1) } }; Capas(p, e, mini); Spacer(Modifier.height(if (bajo) 2.dp else 12.dp))
                Fila(listOf("Recortar" to Icons.Outlined.Crop, "Texto" to Icons.Outlined.TextFields, "Pegatinas" to Icons.Outlined.EmojiEmotions, "Filtros" to Icons.Outlined.FilterVintage, "Ajustar" to AllThisIcons.Tune, "Efectos" to Icons.Outlined.AutoAwesome, "Marcos" to Icons.Outlined.FilterFrames, "Fondo" to Icons.Outlined.Wallpaper, "Zonas" to AllThisIcons.MyLocation)) }) { DesignCanvas(p, setOf(e), null to null, pics.bitmaps::get, m, 2.dp, {}, { _, _, _ -> }, {}, Modifier.fillMaxSize()); Aviso("Objetivo: aún no se pueden poner capas desde aquí") } }
        val filtro: @Composable () -> Unit = { Marco({ Barra("Atardecer", "Original") }, { bajo -> Mandos { Letra(1.45f) { Text("Ajustada", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft, maxLines = 1) } }; Mando("Intensidad", "80", 0.8f, false)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { casillas.forEach { (n, i) -> val s = n == puesto.name; Column(Modifier.widthIn(min = 66.dp).pressable {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) { Image(i, null, Modifier.size(if (bajo) 56.dp else 66.dp).clip(RoundedCornerShape(9.dp)).border(if (s) 3.dp else 0.dp, if (s) AllThisColors.SageDark else Color.Transparent, RoundedCornerShape(9.dp)), contentScale = ContentScale.Crop); Text(n, style = MaterialTheme.typography.labelSmall, color = if (s) AllThisColors.SageDark else AllThisColors.InkSoft, maxLines = 1) } } }
            Partes(FilterGroup.entries.map { it.label }, FilterGroup.CINE.label) }) { Image(vista, "Foto con el filtro", Modifier.fillMaxSize().padding(bottom = 2.dp), contentScale = ContentScale.Fit) } }
        todas("foto_capas", contenido = capas); todas("foto_filtros", listOf("neon"), filtro) }
}
