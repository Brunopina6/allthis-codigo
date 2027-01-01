package com.allthis.ios

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.allthis.ios.VideoFicticio.Companion.S
import com.allthis.ios.data.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Plantillas de vídeo (reels e historias): las cuentas, el guardado y la pantalla. Cómo lo pinta iOS lo prueba el iPhone simulado con los casos de siempre: no usan nada nuevo del motor. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class PlantillasVideoTest {
    private val f = VideoFicticio(); private val out = File((System.getenv("ALLTHIS_CAPTURAS_ALLEDIT") ?: "build/capturas-editor") + "/plantillas").apply { mkdirs() }
    @Before fun antes() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-plantillas-video").toFile().path); VideoEngine.fake = f }
    @After fun luego() { VideoPicker.choice = emptyList(); VideoShelf.say(null); VideoShelf.seen(); VideoEngine.fake = null }
    private fun video(s: Double, w: Int = 1080, h: Int = 1920) = File.createTempFile("ficticio", ".mov").apply { writeText("$w;$h;${(s * S).toLong()};30;true"); deleteOnExit() }.path
    private fun src(n: Int, s: Double, w: Int = 1920, h: Int = 1080) = VideoSource("video-$n.mov", w, h, (s * S).toLong(), 30f)
    private val todas = VideoTemplate.all

    /** Cada una dura lo que dice, con sus transiciones enteras, y todo lo que lleva tiene su momento. */
    @Test fun todasValen() { val mal = mutableListOf<String>(); assertEquals(todas.size, todas.map { it.id }.distinct().size); assertEquals(todas.size, todas.map { it.name }.distinct().size)
        for (t in todas) { val e = t.edit(t.samples); val p = t.page(); assertEquals(t.shots.size, e.clips.size, t.id); assertEquals(t.shots.mapIndexed { i, x -> if (i == 0) 0L else x.enters?.length ?: 0L }, e.laps, t.id); assertEquals(t.shots.sumOf { it.want } - e.laps.sum(), e.duration, t.id); assertTrue(e.duration in 5 * S..(if (t.sort == ReelSort.STORY) 15 else 30) * S, t.id)
            val l = e.layers!!; assertTrue(l.page.items.size <= VideoLayers.LIMIT); assertEquals(p.items.map { it.id }, l.page.items.map { it.id }); assertEquals(p.items.size, l.spans.size); assertEquals(p.items.indices.toList(), t.cues.flatMap { it.items.toList() }); assertEquals(t.shots.indices.toSet(), t.cues.map { it.shot }.toSet(), "${t.id}: todos los planos dicen algo")
            for (c in t.cues) { val s = l.span(p.items[c.items.first].id)!!; val a = e.startOf(s); val b = e.endOf(s); val i = c.shot; assertTrue(a >= e.start(i) + e.laps[i] && b <= e.start(i + 1), "${t.id}, plano $i: ni entra antes ni se queda después")
                // Da tiempo a leerlo, contando lo que tarda en entrar.
                val letras = c.items.sumOf { p.items[it].text.length }; if ((b - a) / S.toDouble() < 0.9 + letras / 22.0) mal += "${t.id}, plano $i: ${(b - a) / S.toDouble()} s para $letras letras"; assertTrue(c.items.count() == 1 || c.motion?.enter?.part == null, "${t.id}: un conjunto se mueve entero") }
            assertEquals(e, VideoEdit(e.clips, e.shape, layers = e.layers).sane(t.samples), t.id); val plan = VideoPlan.of(e, t.samples)!!; assertEquals(1080 to 1920, plan.width to plan.height); assertTrue(plan.shots.all { it.ids.size <= 20 }) }; assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    /** Con cualquier combinación de colores se lee: cada texto va sobre una placa que contrasta (4,5, o 3 si es grande y gruesa: 22 puntos en un iPhone) o lleva su borde. Y nada cae donde las redes ponen sus botones. */
    @Test fun seLeen() { val mal = mutableSetOf<String>(); for (t in todas) for ((nombre, c) in Designs.palettes) { val p = t.page(DesignTones(c)); val k = Reel.W / 1000f
        for ((n, i) in p.items.withIndex()) { if (i.kind == DesignKind.TEXT) { val placa = p.items.take(n).lastOrNull { q -> q.kind == DesignKind.SHAPE && q.group == i.group && i.group != 0 && abs(q.x - i.x) < q.w / 2 && abs(q.y - i.y) < q.h / 2 }; val grande = i.fontSize >= 66 * k && i.bold; if (!(i.edge > 0f || i.shadow != null || placa != null && DesignTones.contrast(i.color, placa.color) >= (if (grande) 3.0 else 4.5))) mal += "${t.id}, $nombre: «${i.text}» ${placa?.let { DesignTones.contrast(i.color, it.color) }}" }
            if (!(i.x - i.w / 2 >= 50 * k && i.x + i.w / 2 <= 950 * k && i.y - i.h / 2 >= 230 * k && i.y + i.h / 2 <= 1430 * k)) mal += "${t.id}: «${i.text}» ${i.x / k} ${i.y / k} ${i.w / k} ${i.h / k}" } }; assertTrue(mal.isEmpty(), mal.joinToString("\n")) }

    /** Con un solo vídeo, cada hueco enseña otro momento; con varios, van por orden. Uno corto entra entero, y lo de encima se encoge con él. */
    @Test fun pocosVideosOCortos() { for (t in todas) { val uno = t.edit(listOf(src(1, 60.0))); assertEquals(t.duration, uno.duration, t.id); assertEquals(t.shots.size, uno.clips.map { it.from }.distinct().size); assertTrue(uno.clips.zipWithNext().all { (a, b) -> a.to <= b.from }, "${t.id}: no se repite nada"); assertTrue(uno.clips.all { it.from % 8000 == 0L && it.to <= 60 * S && it.fill })
            val dos = t.edit(listOf(src(1, 60.0), src(2, 60.0))); assertEquals(List(t.shots.size) { "video-${it % 2 + 1}.mov" }, dos.clips.map { it.file }); val n = t.shots.size + 3; assertEquals(t.shots.size, t.edit(List(n) { src(it, 9.0) }).clips.map { it.file }.distinct().size)
            for (d in listOf(0.1, 0.4, 1.0)) { val e = t.edit(List(t.shots.size) { src(it, d) }); val l = e.layers!!; assertEquals(t.page().items.size, l.spans.size); assertTrue(e.clips.all { it.length in 1..(d * S).toLong() }); for (s in l.spans) assertTrue(e.endOf(s) > e.startOf(s) && s.at < e.clips[e.index(s.clip)].to, "${t.id} $d"); assertEquals(e, e.sane(List(t.shots.size) { src(it, d) })); assertNotNull(VideoPlan.of(e, List(t.shots.size) { src(it, d) })!!.shots) } }
        assertEquals(VideoEdit(), todas[0].edit(emptyList())) }

    @Test fun buscar() { fun q(s: String, x: ReelSort? = null): List<String> { return VideoTemplate.find(s, x).map { it.id } }
        assertEquals(todas.map { it.id }, q("")); assertTrue("viaje" in q("viajes")); assertEquals(listOf("receta"), q("recetas de cocina")); assertTrue("cumple-video" in q("cumpleaños")); assertTrue(q("zzz").isEmpty()); assertTrue(q("", ReelSort.STORY).let { l -> l.isNotEmpty() && l.all { VideoTemplate.get(it)!!.sort == ReelSort.STORY } }) }

    /** Es un proyecto normal: se guarda, se vuelve a leer igual, y deshacer no lo deja vacío. */
    @Test fun seGuarda() { for (t in todas) { val p = VideoProjects.create(List(t.shots.size) { video(8.0) }, t.name, 1000L + todas.indexOf(t)) { t.edit(it) }.first.getOrThrow(); val e = VideoProjects.load(p.id); assertNull(e.problem, t.id); assertTrue(!e.cut, t.id); assertEquals(p.edit, e.project!!.edit, t.id); assertTrue(!p.history.canUndo); assertEquals(t.duration, p.edit.duration, t.id) } }

    /** Otro vídeo en un hueco: dura lo mismo y lo que lleva encima sigue a su hora. */
    @Test fun cambiarUno() { val t = VideoTemplate.get("tres-consejos")!!; val l = List(5) { src(it, 10.0) }; val e = t.edit(l); val s = src(9, 20.0, 1080, 1920); val q = e.swapped(2, s)!!; assertEquals(e.duration, q.duration); assertEquals("video-9.mov", q.clips[1].file); assertEquals(e.clips[1].pass, q.clips[1].pass); assertEquals(e.clips.filter { it.id != 2 }, q.clips.filter { it.id != 2 })
        for (x in e.layers!!.spans) { val y = q.layers!!.span(x.item)!!; assertEquals(e.startOf(x), q.startOf(y)); assertEquals(e.endOf(x), q.endOf(y)) }; assertEquals(q, q.sane(l + s)); assertEquals(8 * S, q.clips[1].from)
        // Más corto: todo cabe en él, y los demás planos siguen con lo suyo.
        val c = e.swapped(2, src(8, 1.0))!!; assertEquals(S, c.clips[1].length); for (x in c.layers!!.spans.filter { it.clip == 2 }) assertTrue(x.at in c.clips[1].from until c.clips[1].to && c.endOf(x) <= c.start(1) + S + 2); for (x in e.layers!!.spans.filter { it.clip == 4 }) assertEquals(e.startOf(x) - e.start(3), c.startOf(c.layers!!.span(x.item)!!) - c.start(3))
        assertNull(e.swapped(99, s)); assertNull(e.swapped(2, src(7, 0.05))); val rapido = e.speed(1, 4f).swapped(2, src(8, 0.2))!!; assertTrue(rapido.clips[1].length >= VideoClip.LEAST)
        // Un vídeo de encima, los subtítulos y los puntos de volumen de lo que había.
        val m = e.dress(1) { it.copy(levels = listOf(VideoLevel(it.from + S, 0.3f)), zoom = 2f, turns = 1) }.addTop(l[0], e.start(1) + S)!!.copy(captions = VideoCaptions(listOf(VideoCaption(1, 2, e.clips[1].from + S, S, "Hola")))); val n = m.swapped(2, s)!!; assertEquals(m.startOf(m.tops[0]), n.startOf(n.tops[0])); assertEquals(m.shownCaptions, n.shownCaptions); assertTrue(n.clips[1].levels.isEmpty() && n.clips[1].zoom == 1f && n.clips[1].turns == 0) }

    private fun tres(w: Int = 1920, h: Int = 1080) = List(3) { src(it, 10.0, w, h) }.let { l -> l to l.foldIndexed(VideoEdit()) { i, e, s -> e.add(s, i - 1) } }
    /** Cambiar el primero no cambia la forma de los demás; con uno solo, manda el nuevo. */
    @Test fun laFormaSigue() { val (l, e) = tres(); val alto = src(9, 10.0, 1080, 1920); assertEquals("16:9", e.swapped(1, alto, l[0])!!.shape); assertNull(e.swapped(2, alto, l[1])!!.shape); assertNull(e.swapped(1, src(9, 10.0, 3840, 2160), l[0])!!.shape); assertEquals("1:1", e.copy(shape = "1:1").swapped(1, alto, l[0])!!.shape)
        assertEquals("9:16", e.dress(0) { it.copy(turns = 1) }.swapped(1, src(9, 10.0), l[0])!!.shape); assertNull(VideoEdit().add(l[0]).swapped(1, alto, l[0])!!.shape); for ((w, h) in listOf(1440 to 1080, 1080 to 1440, 1080 to 1080, 2560 to 1080)) { val (m, f) = tres(w, h); val q = f.swapped(1, if (w > h) alto else src(9, 10.0), m[0])!!.shape!!.split(':').map { it.toInt() }; assertEquals(w.compareTo(h), q[0].compareTo(q[1]), "$w × $h") }
        val plan = VideoPlan.of(e.swapped(1, alto, l[0])!!, l + alto)!!; assertEquals(1920 to 1080, plan.width to plan.height) }
    /** Con uno más corto: lo que cae en los demás trozos dura allí lo mismo, y los puntos de una animación se encogen con ella. */
    @Test fun loQueSigueDuraLoMismo() { val (l, e) = tres(); val page = VideoTemplate.get("frase")!!.page().let { it.copy(items = it.items.take(2).mapIndexed { i, x -> x.copy(id = i + 1, group = 0) }) }; val keys = VideoMotion(keys = listOf(VideoKey(0, x = -0.3f), VideoKey(8 * S, x = 0.1f), VideoKey(14 * S)))
        val m = e.copy(layers = VideoLayers.clean(page, listOf(VideoSpan(1, 1, 0, 25 * S, keys), VideoSpan(2, 1, 5 * S))), captions = VideoCaptions(listOf(VideoCaption(1, 1, 8 * S, 5 * S, "Sigue")))); val q = m.swapped(1, src(9, 2.0), l[0])!!; assertEquals(2 * S, q.clips[0].length)
        val a = q.layers!!.span(1)!!; assertEquals(17 * S, a.length); assertEquals(listOf(0L, (1.6 * S).toLong(), 6 * S), a.motion!!.keys.map { it.at }); assertEquals(VideoSpan.ENDLESS, q.layers!!.span(2)!!.length); assertEquals(S, q.layers!!.span(2)!!.at); assertEquals(ShownCaption(1, (1.6 * S).toLong(), 5 * S, "Sigue"), q.shownCaptions.single()) }
    /** Un subtítulo escondido por un recorte sigue escondido; del que asomaba queda lo que se veía. */
    @Test fun losEscondidosNoVuelven() { val (l, e) = tres(); val s = e.trim(0, 0, 6 * S, l[0]).trim(0, 3 * S, 6 * S, l[0]).also { assertEquals(3 * S to 6 * S, it.clips[0].from to it.clips[0].to) }.copy(captions = VideoCaptions(listOf(VideoCaption(1, 1, 0, S, "antes"), VideoCaption(2, 1, 2 * S, 2 * S, "asoma"), VideoCaption(3, 1, 4 * S, S, "dentro"), VideoCaption(4, 1, 8 * S, S, "después")))); assertEquals(listOf(2, 3), s.shownCaptions.map { it.id })
        for (d in listOf(20.0, 3.0, 1.0)) { val q = s.swapped(1, src(9, d), l[0])!!; assertEquals(listOf("asoma", "dentro"), q.shownCaptions.map { it.text }, "$d"); if (d >= 3) assertEquals(s.shownCaptions, q.shownCaptions); assertEquals(2, q.hiddenCaptions, "no se pierde ninguno"); assertEquals(4, q.captions!!.lines.size); assertEquals(q, q.sane(l + src(9, d))) }
        // Acababa justo donde empieza el recorte, con unas unidades de redondeo: sigue sin verse, a cualquier velocidad.
        for (v in listOf(1f, 3f, 0.5f)) for (x in 0L..7L) for (d in listOf(20.0, 3.2, 1.0)) { val j = e.trim(0, 3 * S, 9 * S, l[0]).speed(0, v).let { it.copy(captions = VideoCaptions(listOf(VideoCaption(1, 1, 0, (3 * S / v.toDouble()).toLong() + x, "antes")))) }; assertEquals(1, j.hiddenCaptions); assertEquals(1, j.swapped(1, src(9, d), l[0])!!.hiddenCaptions, "$v $x $d") } }
    /** El número de un trozo quitado puede ser de otro cuando llega el vídeo: entonces no se cambia nada. */
    @Test fun elNumeroNoBasta() { val p = VideoProjects.create(List(3) { video(5.0 + it) }, "Tres", 5L).first.getOrThrow(); val c = p.edit.clips[2]; val s = src(9, 9.0); assertNotNull(VideoProjects.swap(p, s, c)); val otro = p.edit.remove(2).split(2 * S) { 8000 }!!; assertEquals(3, otro.clips[1].id); assertNull(VideoProjects.swap(p.copy(history = p.history.push(otro)), s, c)) }
    @Test fun loQueSeDice() { val c = VideoClip(1, "a", 0, 5 * S); assertNull(c.swapNote(src(1, 5.0))); val n = c.copy(zoom = 2f, volume = 0f, levels = listOf(VideoLevel(0, 0.5f))).swapNote(src(1, 2.0))!!; for (t in listOf("más corto", "encuadre", "puntos de volumen", "sin sonido")) assertTrue(t in n, n) }

    // --- En la pantalla ---
    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, px: Float = 1f, tema: String = "sage", donde: Screen = Screen.VideoTemplates, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) { val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, donde) } }; waitForIdle(); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.toca(t: String) { onNodeWithTag(t).let { n -> runCatching { n.performScrollTo() }; n.performClick() }; waitForIdle() }
    private fun SkikoComposeUiTest.abre(id: String) { onNodeWithTag("reels-lista").performScrollToNode(hasTestTag("reel-$id")); toca("reel-$id") }
    private fun SkikoComposeUiTest.texto(t: String) = onNodeWithTag(t).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    private val hecho get() = VideoProjects.list().single().project!!
    private fun SkikoComposeUiTest.enElEditor() { waitUntil(timeoutMillis = 15_000) { hay("editor-grupo-montaje") }; waitForIdle() }

    /** Elegir plantilla, colores y vídeos: se abre el editor con todo puesto, y se sigue como en cualquier vídeo. */
    @Test fun deLaPlantillaAlEditor() = en { abre("viaje"); assertTrue("Vídeo 1 de 5" in texto("reel-plano")); onNodeWithTag("reel-posicion").performSemanticsAction(SemanticsActions.SetProgress) { it(4f * S) }; waitForIdle(); assertTrue("Vídeo 2 de 5" in texto("reel-plano") && "Empujar" in texto("reel-plano"), texto("reel-plano")); toca("plantilla-color-noche")
        VideoPicker.choice = List(5) { video(6.0 + it) }; toca("reel-usar"); enElEditor(); val e = hecho.edit; assertEquals("Diario de viaje", hecho.name); assertEquals(5, e.clips.size); assertEquals("9:16", e.shape); assertEquals(5, e.clips.map { it.file }.distinct().size); val t = VideoTemplate.get("viaje")!!; assertEquals(t.duration, e.duration)
        assertEquals(t.page(DesignTones(Designs.palettes.first { it.first == "Noche" }.second)).items.map { it.text to it.color }, e.layers!!.page.items.map { it.text to it.color }); assertTrue(hecho.history.states.size == 1)
        // Cambiar el vídeo de la marca por otro.
        irAlGrupo("montaje"); VideoPicker.choice = listOf(video(3.5)); toca("video-cambiar"); waitUntil(timeoutMillis = 15_000) { hecho.history.states.size == 2 && !VideoShelf.state.value.busy }; waitForIdle(); assertEquals(6, hecho.sources.size); assertEquals(e.clips.drop(1), hecho.edit.clips.drop(1)); assertTrue(hecho.edit.clips[0].file != e.clips[0].file); assertEquals(e.duration, hecho.edit.duration)
        toca("editor-deshacer"); assertEquals(e, hecho.edit) }
    /** De Archivos pueden llegar más de los que caben: se usan los primeros y se dice. */
    @Test fun sobran() = en { abre("antes-despues"); VideoPicker.choice = List(4) { video(5.0) }; toca("reel-archivos"); waitUntil(timeoutMillis = 15_000) { VideoProjects.list().isNotEmpty() && !VideoShelf.state.value.busy }; waitForIdle(); assertEquals(2, hecho.sources.size); assertEquals("La plantilla tiene sitio para 2: 2 no se han traído.", texto("reels-mensaje")); assertTrue(hay("reel-vista"))
        // Volver a la lista no lo abre: se sigue ofreciendo.
        onNodeWithContentDescription("Volver").performClick(); waitForIdle(); Thread.sleep(300); waitForIdle(); assertTrue(hay("reels-lista") && hay("reels-hecho") && !hay("editor-grupo-montaje")); toca("reels-abrir"); enElEditor() }
    /** Si el primero no vale, entra el que sobraba; y se dice todo. */
    @Test fun elQueSobraEntra() = en { abre("antes-despues"); VideoPicker.choice = listOf(File.createTempFile("malo", ".mov").apply { writeText("nada"); deleteOnExit() }.path) + List(3) { video(5.0 + it) }; toca("reel-archivos"); waitUntil(timeoutMillis = 15_000) { hay("reels-hecho") }; assertEquals(2, hecho.sources.size); assertEquals(2, hecho.edit.clips.map { it.file }.distinct().size)
        assertTrue(texto("reels-mensaje").let { "Uno no se ha podido traer" in it && "sitio para 2: uno no se ha traído" in it }, texto("reels-mensaje")); val id = hecho.id; VideoShelf.delete(id, kotlin.coroutines.EmptyCoroutineContext); waitUntil(timeoutMillis = 15_000) { !hay("reels-abrir") } }
    /** La pantalla se ha ido (un bloqueo) y el vídeo ha llegado después: al volver se ofrece, sin repetirlo ni abrirse solo. */
    @Test fun llegaConLaPantallaCerrada() { VideoPicker.choice = listOf(video(9.0)); VideoShelf.pick(null, false, kotlin.coroutines.EmptyCoroutineContext, 1, { l -> VideoTemplate.get("frase")!!.edit(l) }) { "Frase" }; val fin = System.currentTimeMillis() + 15_000; while (VideoShelf.state.value.made == null && System.currentTimeMillis() < fin) Thread.sleep(20)
        en { abre("frase"); assertEquals("Tu vídeo ya está hecho.", texto("reels-hecho")); toca("reels-abrir"); enElEditor(); assertNull(VideoShelf.state.value.made) } }
    /** Sin elegir nada no se crea nada, y uno que no se puede leer se dice. */
    @Test fun nadaOMalo() = en { abre("frase"); VideoPicker.choice = emptyList(); toca("reel-usar"); waitForIdle(); assertTrue(VideoProjects.list().isEmpty()); VideoPicker.choice = listOf(File.createTempFile("malo", ".mov").apply { writeText("nada"); deleteOnExit() }.path); toca("reel-usar"); waitUntil(timeoutMillis = 15_000) { hay("reels-mensaje") }; assertTrue(VideoProjects.list().isEmpty()); assertTrue(hay("reel-vista")) }
    @Test fun buscarYFiltrar() = en { toca("reels-historias"); assertTrue(hay("reel-cita") && !hay("reel-viaje")); toca("reels-todas"); onNodeWithTag("reels-buscar").performTextInput("gimnasio"); waitForIdle(); assertTrue(hay("reel-entreno") && !hay("reel-viaje")); onNodeWithTag("reels-buscar").performTextInput(" zzz"); waitForIdle(); assertTrue(hay("reels-vacio")) }
    /** Se llega desde las plantillas de diseño y desde el editor de vídeo. */
    @Test fun seLlega() { en(donde = Screen.DesignTemplates) { toca("plantillas-video"); assertTrue(hay("reels-lista")) }; en(donde = Screen.VideoEditor) { toca("video-plantillas"); assertTrue(hay("reels-lista")) }; en(donde = Screen.AllEdit) { toca("alledit-mas"); toca("alledit-plantillas-video"); assertTrue(hay("reels-lista")) } }

    private fun SkikoComposeUiTest.foto(n: String) { waitForIdle(); Thread.sleep(400); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    @Test fun capturas() { if (System.getenv("SIN_CAPTURAS") != null) return
        for ((w, alto, letra) in listOf(Triple(320, 568, 1f), Triple(320, 568, 2f), Triple(430, 932, 1f), Triple(430, 932, 2f))) en(w, alto, letra, 2f, if (w == 430 && letra == 1f) "obsidian" else "sage") { val z = "$w-${(letra * 100).toInt()}"; foto("lista-$z"); abre("tres-consejos"); foto("detalle-$z") }
        for ((w, alto, letra) in listOf(Triple(320, 568, 1.35f), Triple(375, 667, 1f), Triple(375, 667, 1.35f))) { VideoShelf.say("Uno no se ha podido traer. Es demasiado corto."); en(w, alto, letra, 2f) { abre("viaje"); foto("aviso-$w-${(letra * 100).toInt()}") } }
        // Cada plantilla en seis momentos, como se verá en el vídeo.
        for (t in todas) runSkikoComposeUiTest(Size(6 * 216f, 384f), Density(1f)) { setContent { EnHiloInterfaz { val m = rememberTextMeasurer(); val p = remember { com.allthis.ios.ui.DesignDraw.fitted(t.page(), m) }; Row { repeat(6) { n -> com.allthis.ios.ui.ReelView(t, p, t.tones, t.duration * (2 * n + 1) / 12, Modifier.size(216.dp, 384.dp)) } } } }; foto("tira-${t.id}") } }
}
