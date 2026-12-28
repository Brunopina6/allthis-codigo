package com.allthis.ios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AllThisTheme
import com.allthis.core.designsystem.theme.Radii
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.*
import com.allthis.ios.ui.*
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.assertTrue
import java.awt.Color as Tinta

/**
 * Muestras de AllEdit (28-dic) para que Bruno las vea antes de extender el rediseño: inicio, foto y vídeo con un proyecto inventado. No
 * forman parte de la app. Usan las piezas de verdad (línea de tiempo, lienzo, paneles, temas); los dibujos los hace esta prueba. Salen en
 * `build/muestras-alledit` o en la carpeta de ALLTHIS_CAPTURAS_ALLEDIT.
 */
class MuestrasAllEditTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT") ?: "build/muestras-alledit").apply { mkdirs() }

    /** Un paisaje inventado; [tono] cambia la hora del día. */
    private fun paisaje(w: Int, h: Int, tono: Int = 0): BufferedImage {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB); val g = img.createGraphics(); val y = h * 0.62f
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val (a, b, m) = listOf(Triple(Tinta(95, 160, 215), Tinta(250, 215, 175), Tinta(60, 130, 150)), Triple(Tinta(70, 60, 120), Tinta(245, 150, 110), Tinta(85, 70, 120)), Triple(Tinta(130, 195, 225), Tinta(230, 240, 235), Tinta(70, 150, 120)))[tono % 3]
        g.paint = GradientPaint(0f, 0f, a, 0f, y, b); g.fillRect(0, 0, w, h)
        val r = minOf(w, h) / 6; g.color = Tinta(255, 240, 200); g.fillOval((w * 0.68f).toInt(), (h * 0.3f).toInt(), r, r)
        fun x(vararg p: Double) = p.map { (it * w).toInt() }.toIntArray()
        fun yy(vararg p: Double) = p.map { (it * h).toInt() }.toIntArray()
        g.color = Tinta(110, 125, 150); g.fillPolygon(x(0.0, 0.22, 0.4, 0.58, 0.82, 1.0, 1.0, 0.0), yy(0.55, 0.32, 0.48, 0.28, 0.5, 0.38, 0.7, 0.7), 8)
        g.paint = GradientPaint(0f, y, m, 0f, h.toFloat(), m.darker().darker()); g.fillRect(0, y.toInt(), w, h)
        g.color = Tinta(200, 90, 60); g.fillPolygon(x(0.3, 0.52, 0.48, 0.34), yy(0.76, 0.76, 0.82, 0.82), 4); g.color = Tinta(245, 240, 230); g.fillPolygon(x(0.4, 0.4, 0.51), yy(0.52, 0.74, 0.74), 3); g.dispose(); return img
    }
    private fun jpg(i: BufferedImage) = ByteArrayOutputStream().also { ImageIO.write(i, "jpg", it) }.toByteArray()

    private val ficticio = VideoFicticio()
    @Before fun antes() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-muestras").toFile().path)
        VideoEngine.fake = object : VideoFake by ficticio {
            override fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) {
                val s = info(path).first!!; val k = side / maxOf(s.width, s.height).toFloat(); val b = jpg(paisaje((s.width * k).toInt(), (s.height * k).toInt(), if (s.width < s.height) 1 else 0))
                for (t in times) { if (!go()) return; each(t, b) }
            }
        }
        runBlocking { assertTrue(ArtShelf.load()) }
    }
    @After fun luego() { VideoEngine.fake = null }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun saca(nombre: String, tema: String, w: Int, h: Int, letra: Float, contenido: @Composable () -> Unit) {
        val antes = ThemeState.current; ThemeState.current = IosThemes.byKey(tema)
        try {
            val s = ImageComposeScene(w * 2, h * 2, Density(2f, letra)) { AllThisTheme { Box(Modifier.fillMaxSize().background(AllThisColors.Background)) { contenido() } } }
            repeat(40) { s.render(it * 50_000_000L).close(); Thread.sleep(25) }
            val f = File(out, "$nombre.png"); f.writeBytes(s.render(2_100_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); s.close(); assertTrue(f.length() > 8_000, "vacía: $nombre")
        } finally { ThemeState.current = antes }
    }
    private fun todas(nombre: String, contenido: @Composable () -> Unit) {
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) saca("${nombre}_${w}_letra${(l * 100).toInt()}", "sage", w, h, l, contenido)
        IosThemes.all.forEach { saca("${nombre}_tema_${it.key}", it.key, 390, 844, 1f, contenido) }
    }

    // ---- Inicio ----

    private class Reciente(val tipo: String, val icono: ImageVector, val nombre: String, val detalle: String, val imagen: ImageBitmap?, val hoja: DesignPage?)

    @Composable private fun Entrada(texto: String, icono: ImageVector, fondo: Color, tinta: Color, m: Modifier, ancha: Boolean) {
        val forma = m.clip(RoundedCornerShape(Radii.lg)).background(fondo).pressable {}.heightIn(min = if (ancha) 60.dp else 104.dp).padding(12.dp)
        if (ancha) Row(forma, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(icono, null, tint = tinta, modifier = Modifier.size(28.dp)); Text(texto, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink) }
        else Column(forma, verticalArrangement = Arrangement.SpaceBetween) { Icon(icono, null, tint = tinta, modifier = Modifier.size(30.dp)); Text(texto, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink) }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable private fun Titulo(t: String, accion: String? = null) = FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(t, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink); if (accion != null) SubtleButton(accion, {})
    }

    @Composable private fun Ficha(r: Reciente) = AllThisCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(10.dp), onClick = {}) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.15f).clip(RoundedCornerShape(Radii.md)).background(AllThisColors.SurfaceSubtle), contentAlignment = Alignment.Center) {
            r.imagen?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            r.hoja?.let { DesignPreview(it, { null }, Modifier.fillMaxSize().padding(8.dp)) }
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(r.nombre, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(Radii.pill)).pressable {}.semantics { contentDescription = "Opciones de ${r.nombre}" }, contentAlignment = Alignment.Center) { Icon(AllThisIcons.MoreHoriz, null, tint = AllThisColors.Ink) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(r.icono, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(16.dp)); Text(r.tipo, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
        }
        Text(r.detalle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }

    @Composable private fun Inicio() {
        val grande = LocalDensity.current.fontScale >= 1.4f
        val plantillas = remember { DesignTemplates.all.filter { it.photos == 0 && it.width <= it.height }.take(6).map { it to it.page() } }
        val recientes = remember { listOf(
            Reciente("Vídeo", AllThisIcons.Video, "Paseo por la costa", "Hoy, 18:20 · 0:16", paisaje(640, 560, 0).toComposeImageBitmap(), null),
            Reciente("Foto", AllThisIcons.Photo, "Barco al atardecer", "Hoy, 12:05", paisaje(640, 560, 1).toComposeImageBitmap(), null),
            Reciente("Diseño", AllThisIcons.Image, "Cartel de la fiesta", "Ayer · 1080 × 1350", null, plantillas[1].second),
            Reciente("Foto", AllThisIcons.Photo, "Mañana en el lago", "24 dic", paisaje(640, 560, 2).toComposeImageBitmap(), null)) }
        Column(Modifier.fillMaxSize()) {
            ScreenTopBar("AllEdit", {})
            LazyVerticalGrid(GridCells.Fixed(if (grande) 1 else 2), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val c = AllThisColors
                    val tres = listOf(Triple("Nuevo vídeo", AllThisIcons.Video, c.BlueContainer to c.Blue), Triple("Editar foto", AllThisIcons.Photo, c.PeachContainer to c.Peach), Triple("Nuevo diseño", AllThisIcons.Image, c.LavenderContainer to c.Lavender))
                    if (grande) tres.forEach { (t, i, k) -> Entrada(t, i, k.first, k.second, Modifier.fillMaxWidth(), true) }
                    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { tres.forEach { (t, i, k) -> Entrada(t, i, k.first, k.second, Modifier.weight(1f), false) } }
                    SubtleButton("Abrir desde Archivos", {}, Modifier.heightIn(min = 48.dp), icon = AllThisIcons.Files)
                    Titulo("Plantillas", "Ver todas")
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) { plantillas.forEach { (t, p) -> Column(Modifier.width(92.dp)) {
                        DesignPreview(p, { null }, Modifier.fillMaxWidth().height(116.dp)); if (!grande) Text(t.name, style = MaterialTheme.typography.labelSmall, color = AllThisColors.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp)) } } }
                    Titulo("Recientes")
                } }
                item(span = { GridItemSpan(maxLineSpan) }) { ToolChips(listOf("Todo", "Vídeos", "Fotos", "Diseños"), "Todo", { it }, { "m-$it" }, {}, Modifier.layout { m, c -> val e = 16.dp.roundToPx(); val q = m.measure(c.copy(minWidth = c.maxWidth + 2 * e, maxWidth = c.maxWidth + 2 * e)); layout(c.maxWidth, q.height) { q.place(-e, 0) } }) }
                items(recientes) { Ficha(it) }
            }
        }
    }

    @Test fun inicio() { todas("inicio") { EnHilo { Inicio() } }
        saca("inicio_entero_430", "sage", 430, 1180, 1f) { EnHilo { Inicio() } } }

    @Composable private fun EnHilo(c: @Composable () -> Unit) = c()

    // ---- Foto ----

    @Composable private fun Arriba(antes: Boolean) = Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        EditorAction(AllThisIcons.Back, "Volver", {}); Box(Modifier.weight(1f))
        EditorAction(AllThisIcons.Undo, "Deshacer", {}); EditorAction(AllThisIcons.Undo, "Rehacer", {}, enabled = false, mirrored = true)
        if (antes) EditorAction(AllThisIcons.Compare, "Antes", {})
        EditorAction(AllThisIcons.Export, "Exportar", {}, on = true)
    }

    @Composable private fun Foto(id: String, p: DesignPage, elegido: Int?) {
        val pics = rememberDesignPictures(id, p, 1080); val m = rememberTextMeasurer(); rememberDesignArts(p)
        Column(Modifier.fillMaxSize()) {
            Arriba(true)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val alto = maxOf(236.dp, maxHeight * 0.36f).coerceAtMost(maxHeight * 0.46f)
                Column(Modifier.fillMaxSize()) {
                    DesignCanvas(p, setOfNotNull(elegido), null to null, pics.bitmaps::get, m, 16.dp, {}, { _, _, _ -> }, {}, Modifier.weight(1f).fillMaxWidth())
                    Column(Modifier.fillMaxWidth().height(alto).verticalScroll(rememberScrollState()).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val i = elegido?.let(p::item)
                        if (i == null) AddPanel(false, false, {}, {}, {}, {}, {}, {})
                        else ItemPanel(p, i, i, emptyList(), ItemTool.CONTENT, {}, {}, {}, {}, {}, {}, {}, false, {}, {})
                    }
                    EditorTabs(listOf(EditorTab("anadir", "Añadir", AllThisIcons.Add), EditorTab("editar", "Editar", AllThisIcons.Edit), EditorTab("color", "Color", AllThisIcons.Tune), EditorTab("zonas", "Zonas", AllThisIcons.MyLocation), EditorTab("efectos", "Efectos", AllThisIcons.Photo)), "anadir", {})
                }
            }
        }
    }

    @Test fun foto() {
        val d = DesignProjects.create("Muestra", 1080, 1080, 1000).getOrThrow(); val f = File(AppDisk.temp(), "barco.jpg").also { ImageIO.write(paisaje(1600, 1600, 1), "jpg", it) }.path.replace('\\', '/')
        val foto = DesignProjects.addImage(d.id, f).getOrThrow(); val b = d.page
        val sol = ArtShelf.search(ArtKind.STICKER, "sol").first(); val ancla = ArtShelf.find("p-red-heart")!!
        val p = b.plus(Designs.image(b, foto.file, 1600, 1600).copy(x = 540f, y = 540f, w = 1080f, h = 1080f, locked = true))
            .plus(Designs.art(b, sol).copy(x = 190f, y = 200f, w = 210f, h = 210f, rotation = -10f))
            .plus(Designs.art(b, ancla).copy(x = 900f, y = 900f, w = 170f, h = 170f, rotation = 8f))
            .plus(Designs.text(b, "Verano en la costa").copy(x = 540f, y = 390f, w = 900f, h = 130f, fontSize = 100f, color = 0xFFFFFFFF))
        assertTrue(p.items.size == 4)
        todas("foto_texto") { Foto(d.id, p, p.items.last().id) }
        for ((w, h) in listOf(320 to 568, 430 to 932)) for (l in listOf(1f, 2f)) saca("foto_anadir_${w}_letra${(l * 100).toInt()}", "sage", w, h, l) { Foto(d.id, p, null) }
    }

    // ---- Vídeo ----

    /** La música, bajo el vídeo y a su misma escala. */
    @Composable private fun Musica(desk: VideoDesk, vista: TimelineView) { val m = rememberTextMeasurer(); val c = AllThisColors; val d = LocalDensity.current
        val estilo: TextStyle = MaterialTheme.typography.labelMedium.copy(color = c.Ink); val nombre = desk.project.audios.first().name; val nota = Icons.Outlined.MusicNote
        val pintor = androidx.compose.ui.graphics.vector.rememberVectorPainter(nota)
        Canvas(Modifier.fillMaxWidth().height(30.dp).semantics { contentDescription = "Música: $nombre" }) {
            val s = VideoStrip(desk.edit, desk.seen, size.width, vista.zoom * density / VideoTime.SECOND); val a = s.x(0); val b = s.x(desk.edit.music!!.length(desk.edit.duration))
            drawRoundRect(c.LavenderContainer, Offset(a, 0f), Size(b - a, size.height), CornerRadius(6.dp.toPx()))
            val x = maxOf(a, 0f) + 8.dp.toPx(); val t = m.measure(nombre, estilo, density = Density(d.density, d.fontScale.coerceAtMost(1.25f)), maxLines = 1)
            clipRect(a, 0f, b, size.height) { translateIcon(x, (size.height - 16.dp.toPx()) / 2) { with(pintor) { draw(Size(16.dp.toPx(), 16.dp.toPx()), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(c.Lavender)) } }; drawText(t, topLeft = Offset(x + 22.dp.toPx(), (size.height - t.size.height) / 2)) }
            drawLine(c.Surface, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 5.dp.toPx()); drawLine(c.Ink, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx())
        }
    }
    private fun androidx.compose.ui.graphics.drawscope.DrawScope.translateIcon(x: Float, y: Float, f: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) { drawContext.transform.translate(x, y); f(); drawContext.transform.translate(-x, -y) }

    @Composable private fun Video(desk: VideoDesk) { val vista = remember { TimelineView() }; val img = remember { paisaje(1280, 720, 0).toComposeImageBitmap() }
        Column(Modifier.fillMaxSize()) {
            Arriba(false)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val alto = maxOf(132.dp, maxHeight * 0.26f)
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(Radii.lg)).background(AllThisColors.SurfaceSubtle), contentAlignment = Alignment.Center) { Image(img, null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit) }
                    Transport(desk); VideoTimeline(desk, vista, tall = if (this@BoxWithConstraints.maxHeight < 560.dp) 40.dp else VIDEO_ROW); Musica(desk, vista)
                    Column(Modifier.fillMaxWidth().height(alto).verticalScroll(rememberScrollState()).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { CutPanel(desk, true, {}, {}) }
                    EditorTabs(listOf(EditorTab("montaje", "Editar", Icons.Outlined.ContentCut), EditorTab("velocidad", "Velocidad", Icons.Outlined.Speed), EditorTab("sonido", "Audio", Icons.AutoMirrored.Outlined.VolumeUp), EditorTab("encuadre", "Formato", Icons.Outlined.Crop), EditorTab("color", "Color", AllThisIcons.Tune)), "montaje", {})
                }
            }
        }
    }

    @Test fun video() {
        val p = VideoProjects.create(listOf(VideoFicticio.archivo(4.0), VideoFicticio.archivo(3.0, 1080, 1920), VideoFicticio.archivo(9.0)), "Muestra", 1000).first.getOrThrow()
        val pista = "audio-1.mp3"; File(VideoProjects.dir(p.id), pista).writeText("audio;${60 * VideoTime.SECOND}")
        val desk = VideoDesk(p, null); assertTrue(desk.bringMusic(VideoAudio(pista, 60 * VideoTime.SECOND, "Canción de ejemplo"))); desk.seek(2 * VideoTime.SECOND)
        try { todas("video") { Video(desk) } } finally { desk.release() }
    }
}
