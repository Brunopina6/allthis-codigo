package com.allthis.ios

import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.AppUpdates
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.Job
import com.allthis.ios.data.Net
import com.allthis.ios.data.Store
import com.allthis.ios.data.addDemo
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Mide todas las pantallas con los datos de ejemplo (27-dic): lo que se toca, los textos cortados y lo que VoiceOver sabe de cada cosa. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class MedidaMenusTest {
    @Before fun limpio() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-medida").toFile().path); Net.fake = { null }; HostEnv.reset(); AppUpdates.reset() }
    @After fun fin() { Net.fake = null }
    private companion object {
        /** Un identificador que nunca existirá (con la fecha de hoy, la prueba caducaba al cambiar de año). */
        const val NO_EXISTE = "no-existe"
        /** Con la letra al 200 % a 320 puntos: etiquetas dentro de campos y textos que se dejan así, uno a uno. */
        val CONOCIDAS = setOf("Automóvil · matthewcassinelli.com · Matthew Cassinelli", "Domótica · matthewcassinelli.com · Matthew Cassinelli", "Finanzas · matthewcassinelli.com · Matthew Cassinelli", "Multimedia · RoutineHub · r07qxo", "Multimedia · grabio.adityaarsharma.com · Aditya R Sharma", "Hacerlo a mano (iOS 26 o anterior, o si se perdieron las tar", "Hora del aviso (vacío: la del acontecimiento)", "Próximos acontecimientos", "IP y puerto (192.168.1.50:5555)", "Ejemplo", "Gastado (con devoluciones restadas)", "Primera matriculación", "2. Con un atajo: acción «Añadir recordatorio nuevo» en la li", "Energía (con pérdidas)")
    }

    private fun SemanticsNode.dice() = (config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }).joinToString(" ").replace(Regex("\\s+"), " ").take(60)
    private fun SemanticsNode.todos(): List<SemanticsNode> = listOf(this) + children.flatMap { it.todos() }

    /** Lo que de verdad responde al dedo: Compose amplía lo pequeño hasta 48 puntos, salvo donde está el vecino (a medias con él). */
    private fun alcance(n: SemanticsNode, otros: List<SemanticsNode>): Pair<Int, Int> {
        val b = n.boundsInRoot; val v = otros.filter { it.id != n.id }.map { it.boundsInRoot }.filterNot { it.left <= b.left && it.top <= b.top && it.right >= b.right && it.bottom >= b.bottom }
        fun lado(hueco: Float?) = minOf(48f, (hueco ?: 48f).coerceAtLeast(0f) / 2)
        val alto = v.filter { it.left < b.right && it.right > b.left }; val ancho = v.filter { it.top < b.bottom && it.bottom > b.top }
        val h = b.height + minOf((48 - b.height).coerceAtLeast(0f) / 2, lado(alto.filter { it.bottom <= b.top + 1 }.minOfOrNull { b.top - it.bottom })) + minOf((48 - b.height).coerceAtLeast(0f) / 2, lado(alto.filter { it.top >= b.bottom - 1 }.minOfOrNull { it.top - b.bottom }))
        val w = b.width + minOf((48 - b.width).coerceAtLeast(0f) / 2, lado(ancho.filter { it.right <= b.left + 1 }.minOfOrNull { b.left - it.right })) + minOf((48 - b.width).coerceAtLeast(0f) / 2, lado(ancho.filter { it.left >= b.right - 1 }.minOfOrNull { it.left - b.right }))
        return w.toInt() to h.toInt()
    }

    private fun mide(w: Float, h: Float, letra: Float, sal: String) = enUnHilo {
        val s = Store(); s.addDemo(); s.update { it.copy(animationsOn = false, hapticsOn = false, jobs = listOf(Job("curro", "Empleo de ejemplo"))) }; val all = TodasLasPantallasTest().screens(NO_EXISTE, s); val now = mutableStateOf(all.first()); val out = linkedSetOf<String>()
        runSkikoComposeUiTest(Size(w, h), Density(1f, letra)) {
            setContent { key(now.value) { AllThisIosApp(s, now.value) } }
            for (p in all) {
                runOnIdle { now.value = p }; waitForIdle(); val nombre = p.toString().take(70); var titulo = false; val mejor = linkedMapOf<String, Pair<Int, String>>()
                fun mira() {
                    val raiz = onAllNodes(SemanticsMatcher("raíz") { it.isRoot }).fetchSemanticsNodes().last(); val unidos = raiz.todos()
                    // En el propio texto: un encabezado puesto en una caja vacía no lo encuentra VoiceOver.
                    if (unidos.any { it.config.getOrNull(SemanticsProperties.Heading) != null && it.dice().isNotBlank() }) titulo = true
                    // La barra de abajo es otra capa: lo que se desplaza por detrás no la tiene de vecina.
                    fun barra(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.TestTag).orEmpty().let { it.startsWith("pestana-") || it == "barra-anadir" }
                    val tocables = unidos.filter { it.config.getOrNull(SemanticsActions.OnClick) != null && it.boundsInRoot.height > 0 && !barra(it) }
                    for (n in unidos) {
                        val toca = n.config.getOrNull(SemanticsActions.OnClick) != null; val b = n.boundsInRoot; val t = n.config.getOrNull(SemanticsProperties.TestTag).orEmpty().replace(Regex("\\d{4,}"), "#")
                        // Lo que asoma por un borde se mide cuando se ve entero.
                        if (toca && b.width > 0 && b.height >= n.size.height - 1 && b.width >= n.size.width - 1) {
                            if (n.size.height < 44 || n.size.width < 44) alcance(n, tocables).let { (x, y) ->
                                // Pegado a la barra de abajo mide menos: al desplazar se despega, así que vale su mejor sitio.
                                val k = "$t|${n.dice()}"; val fila = "PEQUENO\t$nombre\t${n.size.width}x${n.size.height} toca ${x}x$y\t$t\t${n.dice()}"; val v = minOf(x, 44) + minOf(y, 44)
                                if (v > (mejor[k]?.first ?: -1)) mejor[k] = v to fila
                            }
                            if (n.config.getOrNull(SemanticsProperties.Role) == null && n.config.getOrNull(SemanticsProperties.EditableText) == null) out += "SIN_PAPEL\t$nombre\t\t$t\t${n.dice()}"
                        }
                    }
                    for (n in onAllNodes(SemanticsMatcher("texto") { it.config.getOrNull(SemanticsActions.GetTextLayoutResult) != null }, true).fetchSemanticsNodes(false)) {
                        val l = mutableListOf<TextLayoutResult>(); n.config[SemanticsActions.GetTextLayoutResult].action?.invoke(l); val r = l.firstOrNull() ?: continue; val x = r.layoutInput.text.text
                        if (n.config.getOrNull(SemanticsProperties.EditableText) != null || x.isBlank()) continue
                        if (r.lineCount > 0 && r.isLineEllipsized(r.lineCount - 1) || r.multiParagraph.height > r.size.height + 2 || (0 until r.lineCount).any { r.getLineRight(it) - r.getLineLeft(it) > r.size.width + 2 }) out += "CORTADO\t$nombre\t${r.lineCount} ${r.isLineEllipsized(r.lineCount - 1)} ${r.multiParagraph.height.toInt()}/${r.size.height} ${r.getLineRight(0).toInt()}/${r.size.width}\t\t${x.replace('\n', ' ').take(60)}"
                        // Una palabra partida entre dos líneas.
                        for (i in 0 until r.lineCount - 1) { val e = r.getLineEnd(i); if (e in 1 until x.length && (x[e - 1].isLetterOrDigit() || x[e - 1] in ".,") && x[e].isLetterOrDigit()) { out += "PARTIDO\t$nombre\t\t\t${x.replace('\n', ' ').take(60)}"; break } }
                    }
                }
                mira(); val baja = SemanticsMatcher("baja") { it.config.getOrNull(SemanticsActions.ScrollBy) != null && it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }
                if (onAllNodes(baja).fetchSemanticsNodes(false).isNotEmpty()) for (i in 0 until 60) {
                    onAllNodes(baja)[0].performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, h * 0.35f) }; waitForIdle(); mira(); val r = onAllNodes(baja)[0].fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]; if (r.value() >= r.maxValue()) break
                }
                mejor.values.filter { it.first < 88 }.forEach { out += it.second }
                if (!titulo) out += "SIN_TITULO\t$nombre\t\t\t"
            }
        }
        File("build/medida-menus").apply { mkdirs() }.resolve("$sal.tsv").writeText(out.joinToString("\n")); println("MEDIDA $sal pantallas ${all.size} " + out.groupingBy { it.substringBefore('\t') }.eachCount())
        assertTrue(all.size > 80, "se miden ${all.size} pantallas")
        // Lo del mapa es el sustituto del ordenador (en el iPhone es un mapa de Apple). Sin título solo se admite lo que la app no abre:
        // registros inexistentes y los apartados propios como «área» o ficha suelta (tienen su pantalla).
        val ours = out.map { it.split('\t') }.filterNot { it.getOrElse(3) { "" }.startsWith("mapa-") || it[0] == "SIN_TITULO" && (NO_EXISTE in it[1] || Regex("^(Area|Node)\\(id=(.+)\\)").find(it[1])?.let { m -> com.allthis.core.common.modules.NodeTree.byId(m.groupValues[2]) == null } == true) }
        fun de(que: String) = ours.filter { it[0] == que }.map { it.drop(1).joinToString(" ") }
        assertEquals(emptyList(), de("SIN_PAPEL"), "$sal: se pulsa y no dice qué es (TalkBack)")
        assertEquals(emptyList(), de("SIN_TITULO"), "$sal: pantalla sin encabezado")
        // En el calendario de un iPhone de 320 puntos caben 38 por día a lo ancho: es lo que hay con siete columnas (de alto, 44).
        val dedo = Regex("toca (\\d+)x(\\d+)"); val pequenos = ours.filter { it[0] == "PEQUENO" }.filterNot { r -> val (x, y) = dedo.find(r[2])!!.destructured; y.toInt() >= 43 && (x.toInt() >= 44 || Regex("^(agenda|ciclo|ciclo-cal|trabajo)-dia-").containsMatchIn(r[3]) && x.toInt() >= 36) }
        assertEquals(emptyList(), pequenos.map { it.drop(1).joinToString(" ") }, "$sal: cuesta acertar con el dedo")
        // Un texto con menos de tres cuartos de su alto, o que se sale por la derecha, no se lee entero: quedó fuera de la pantalla o aplastado.
        val altos = Regex(" (\\d+)/(\\d+) "); assertEquals(emptyList(), ours.filter { it[0] == "CORTADO" }.filter { r -> val (hay, cabe) = altos.find(r[2])!!.destructured; val (sale, ancho) = Regex(" (\\d+)/(\\d+)$").find(r[2])!!.destructured; cabe.toInt() * 4 < hay.toInt() * 3 || sale.toInt() > ancho.toInt() + 2 || " true " in r[2] && letra == 1f }.map { it.drop(1).joinToString(" ") }, "$sal: texto que no se ve")
        val partidos = ours.filter { it[0] == "PARTIDO" }.filterNot { "://" in it[4] || it[4].startsWith("{") }
        assertEquals(emptyList(), partidos.filterNot { letra > 1f && it[4] in CONOCIDAS }.map { it.drop(1).joinToString(" ") }, "$sal: palabras partidas")
    }

    /** El papel exacto, no solo «algo»: casilla, pestaña y opción no son botones. */
    @Test fun papelesExactos() = enUnHilo {
        val s = Store(); s.addDemo(); s.update { it.copy(animationsOn = false, hapticsOn = false) }; val now = mutableStateOf<Screen>(Screen.Home)
        runSkikoComposeUiTest(Size(390f, 2400f), Density(1f)) {
            setContent { key(now.value) { AllThisIosApp(s, now.value) } }; waitForIdle()
            fun papel(que: String, si: (SemanticsNode) -> Boolean) = onAllNodes(SemanticsMatcher(que, si)).fetchSemanticsNodes().also { assertTrue(it.isNotEmpty(), "no se ve $que") }.map { it.config.getOrNull(SemanticsProperties.Role) }.toSet()
            fun SemanticsNode.etiqueta() = config.getOrNull(SemanticsProperties.TestTag).orEmpty()
            assertEquals(setOf(Role.Tab), papel("pestañas") { it.etiqueta().startsWith("pestana-") }); assertEquals(setOf(Role.Button), papel("añadir") { it.etiqueta() == "barra-anadir" })
            assertEquals(setOf(Role.Checkbox), papel("tareas") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.startsWith("Marcar como") } })
        }
        runSkikoComposeUiTest(Size(390f, 200f), Density(1f)) {
            setContent { com.allthis.ios.ui.Toggle("Opción", true, "opcion", radio = true) {} }; waitForIdle()
            assertEquals(listOf(Role.RadioButton), onAllNodes(SemanticsMatcher("opción") { it.config.getOrNull(SemanticsProperties.TestTag) == "opcion" }).fetchSemanticsNodes().map { it.config.getOrNull(SemanticsProperties.Role) })
        }
    }

    /** El calendario de la pestaña «Calendario» del ciclo, a lo que mide dentro de un iPhone de 320 puntos. */
    @Test fun calendarioDelCicloSeAcierta() = enUnHilo {
        runSkikoComposeUiTest(Size(288f, 900f), Density(1f)) {
            setContent { com.allthis.ios.ui.CycleMonth(emptyList(), 28, 5, {}) }; waitForIdle()
            val dias = onAllNodes(SemanticsMatcher("día") { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty().startsWith("ciclo-cal-dia-") }).fetchSemanticsNodes()
            assertTrue(dias.size >= 28); assertTrue(dias.all { it.size.height >= 44 && it.size.width >= 36 }, dias.map { it.size }.toSet().toString())
        }
    }

    @Test fun normal() = mide(390f, 844f, 1f, "normal")
    @Test fun estrecha() = mide(320f, 568f, 1f, "estrecha")
    @Test fun letraGrande() = mide(320f, 568f, 2f, "grande")

    /** Capturas con datos ficticios para mirarlas en el PC (no se suben). */
    @Test fun capturas() {
        org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val dir = File("build/capturas-editor/menus").apply { mkdirs() }
        val vistas = listOf("inicio" to Screen.Home, "agenda" to Screen.Calendar, "herramientas" to Screen.Area(com.allthis.core.common.modules.NodeIds.AREA_TOOLS), "bandeja" to Screen.QuickAdd, "cuentas" to Screen.Countdown,
            "cuenta" to Screen.CountdownEdit(null), "personalizar" to Screen.CustomizeHome, "boveda" to Screen.Vault, "finanzas" to Screen.Finance, "ciclo" to Screen.Records("health.cycle", 1), "trayectos" to Screen.GarageTrips, "foto" to Screen.PhotoActions())
        fun foto(sufijo: String, tema: String, w: Float, h: Float, letra: Float) = enUnHilo {
            val s = Store(); s.addDemo(); s.update { it.copy(animationsOn = false, hapticsOn = false, themeKey = tema) }; val now = mutableStateOf(vistas.first().second)
            runSkikoComposeUiTest(Size(w, h), Density(1f, letra)) {
                setContent { key(now.value) { AllThisIosApp(s, now.value) } }
                for ((n, v) in vistas) { runOnIdle { now.value = v }; waitForIdle(); File(dir, "${n}_$sufijo.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureToImage().asSkiaBitmap()).encodeToData()!!.bytes) }
            }
        }
        for (w in listOf(320f, 430f)) for (l in listOf(1f, 1.5f, 2f)) foto("${w.toInt()}_${(l * 100).toInt()}", "sage", w, if (w == 320f) 568f else 932f, l)
        for (t in com.allthis.ios.ui.IosThemes.all) foto("tema_${t.key}", t.key, 390f, 844f, 1f)
    }
}
