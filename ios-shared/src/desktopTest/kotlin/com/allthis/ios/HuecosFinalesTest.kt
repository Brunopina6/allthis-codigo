package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.AppVersion
import com.allthis.ios.data.CleanItem
import com.allthis.ios.data.Device
import com.allthis.ios.data.DiskArea
import com.allthis.ios.data.DownloadQueue
import com.allthis.ios.data.Downloader
import com.allthis.ios.data.DupeLimits
import com.allthis.ios.data.DupeScanner
import com.allthis.ios.data.DupeSearch
import com.allthis.ios.data.FileGroup
import com.allthis.ios.data.FileKind
import com.allthis.ios.data.FinderFileSearch
import com.allthis.ios.data.FinderFilter
import com.allthis.ios.data.FinderMatch
import com.allthis.ios.data.FinderQuery
import com.allthis.ios.data.FinderSavedSearch
import com.allthis.ios.data.FinderSortKey
import com.allthis.ios.data.FinderSorter
import com.allthis.ios.data.FoundFile
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.LlmPrompts
import com.allthis.ios.data.Net
import com.allthis.ios.data.Store
import com.allthis.ios.data.StoredFile
import com.allthis.ios.data.VersionDetector
import com.allthis.ios.data.VoicePlayback
import com.allthis.ios.data.removeFinderSaved
import com.allthis.ios.data.saveFinderSearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Últimos huecos de paridad con Android (9-dic, App de iPhone 0.12): File Finder, duplicados, notas de voz y Asistente. */
class HuecosFinalesTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-huecos").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        com.allthis.ios.data.Http.handler = null
        Net.fake = null; Downloader.fake = null; Downloader.hold = false; DownloadQueue.reset(); AppDisk.fakeSpace = null
        Device.playing = null; Device.progress = 0f; Device.volume = 1f
    }

    // ───────────── File Finder: archivos ─────────────

    private fun file(name: String, project: String = "u/app", tag: String = "v1.0", pre: Boolean = false, published: String = "2026-12-01",
                     size: Long = 1000, downloads: Long = 0, release: String = tag) =
        FoundFile(name, com.allthis.ios.data.FileKinds.of(name), size, VersionDetector.forAsset(tag, name), tag, release, pre, published, project,
            "https://github.com/$project/releases/tag/$tag", "https://github.com/$project/releases/download/$tag/$name", downloads)

    @Test fun modosDeCoincidenciaComoAndroid() {
        val player = file("media-player-1.0.apk", project = "u/player")
        val other = file("tools-1.0.zip", project = "u/tools")
        // Todas las palabras: prefijos en nombre, proyecto o versión.
        assertNotNull(FinderQuery.score("media play", FinderMatch.ALL_WORDS, player))
        assertNull(FinderQuery.score("media play", FinderMatch.ALL_WORDS, other))
        // Exacta: la frase entera, y el nombre exacto puntúa más que dentro del proyecto.
        assertNotNull(FinderQuery.score("media player", FinderMatch.EXACT, player))
        assertNull(FinderQuery.score("player media", FinderMatch.EXACT, player))
        assertTrue(FinderQuery.score("media player 1 0", FinderMatch.EXACT, player)!! > FinderQuery.score("player", FinderMatch.EXACT, file("x.apk", project = "u/player"))!!)
        // Aproximada: perdona una errata («plaier»), no dos en una palabra corta.
        assertNotNull(FinderQuery.score("plaier", FinderMatch.APPROX, player))
        assertNull(FinderQuery.score("plaier", FinderMatch.ALL_WORDS, player))
        assertNull(FinderQuery.score("xyzzyq", FinderMatch.APPROX, player))
        // Consulta vacía: entra todo. Sin tildes.
        assertEquals(0.0, FinderQuery.score("", FinderMatch.EXACT, other))
        assertNotNull(FinderQuery.score("Médiá", FinderMatch.ALL_WORDS, player))
        // Transposición: «palyer» está a 1 de «player».
        assertEquals(1, FinderQuery.distance("palyer", "player", 2))
    }

    @Test fun filtrosYOrdenComoAndroid() {
        val apk = file("app-2.0.apk", tag = "v2.0", published = "2026-12-05", size = 3000)
        val beta = file("app-2.1-beta.apk", tag = "v2.1-beta", pre = true, published = "2026-12-08", size = 2000)
        val exe = file("app-1.0.exe", tag = "v1.0", published = "2026-01-01", size = 5000)
        val noDate = file("app-0.9.zip", tag = "v0.9", published = "", size = 0)
        val all = listOf(apk, beta, exe, noDate)
        assertEquals(listOf(apk, beta), all.filter(FinderFilter(kinds = listOf("Android"))::accepts))
        assertEquals(listOf(apk, exe, noDate), all.filter(FinderFilter(includePrerelease = false)::accepts))
        // Fecha de publicación: sin fecha no entra si se filtra por fecha.
        assertEquals(listOf(apk, beta), all.filter(FinderFilter(from = "2026-12-01")::accepts))
        assertEquals(listOf(exe), all.filter(FinderFilter(to = "2026-06-30")::accepts))
        assertEquals("2026-12-02", FinderFilter.withinDays(7, LocalDate(2026, 12, 9)))
        // Versión desde / hasta.
        assertEquals(listOf(apk, beta), all.filter(FinderFilter(minVersion = "2.0")::accepts))
        assertEquals(listOf(exe, noDate), all.filter(FinderFilter(maxVersion = "1.0")::accepts))
        assertTrue(FinderFilter(minVersion = "2").active && !FinderFilter().active)
        // Orden: lo desconocido siempre al final.
        fun names(k: FinderSortKey, asc: Boolean) = FinderSorter.apply("", FinderMatch.ALL_WORDS, FinderFilter(), k, asc, all).map { it.file.name }
        assertEquals(listOf("app-2.1-beta.apk", "app-2.0.apk", "app-1.0.exe", "app-0.9.zip"), names(FinderSortKey.DATE, false))
        assertEquals(listOf("app-1.0.exe", "app-2.0.apk", "app-2.1-beta.apk", "app-0.9.zip"), names(FinderSortKey.DATE, true))
        assertEquals(listOf("app-1.0.exe", "app-2.0.apk", "app-2.1-beta.apk", "app-0.9.zip"), names(FinderSortKey.SIZE, false))
        assertEquals("app-2.1-beta.apk", names(FinderSortKey.VERSION, false).first())
        assertEquals(listOf("app-0.9.zip", "app-1.0.exe", "app-2.0.apk", "app-2.1-beta.apk"), names(FinderSortKey.NAME, true))
        assertTrue(AppVersion.parse("2.1-beta") > AppVersion.parse("2.0"))
    }

    @Test fun variantesDeArquitecturaJuntas() {
        val arm = file("app-1.0-arm64-v8a.apk")
        val x86 = file("app-1.0-x86_64.apk")
        val exe = file("app-1.0.exe")
        val other = file("app-1.0-arm64-v8a.apk", project = "otro/app")
        val g = com.allthis.ios.data.FinderGrouping.group(listOf(exe, arm, x86, other, arm))
        assertEquals(listOf(listOf(exe), listOf(arm, x86), listOf(other)), g.map { it.files })
        assertEquals(listOf("arm64-v8a", "x86_64"), g[1].archs)
    }

    private fun releasesJson(repo: String, vararg files: String) = """[{"tag_name":"v1.0","name":"Versión 1.0","published_at":"2026-12-01T09:00:00Z","prerelease":false,"draft":false,
        "html_url":"https://github.com/$repo/releases/tag/v1.0","assets":[${files.joinToString(",") { """{"name":"$it","size":10,"download_count":3,"browser_download_url":"https://github.com/$repo/releases/download/v1.0/$it"}""" }}]}]"""

    private val repos = """{"total_count":9,"items":[
        {"full_name":"a/player","description":"","stargazers_count":5,"language":"Kotlin","pushed_at":"2026-12-01","html_url":"x","archived":false},
        {"full_name":"b/viejo","description":"","stargazers_count":1,"language":"","pushed_at":"2020-01-01","html_url":"x","archived":true},
        {"full_name":"c/player","description":"","stargazers_count":2,"language":"","pushed_at":"2026-11-01","html_url":"x","archived":false}]}"""

    private fun fakeGitHub(broken: String? = null): MutableList<String> {
        val asked = mutableListOf<String>()
        com.allthis.ios.data.Http.handler = { _, url, _, _ ->
            asked += url
            val body = when {
                url.startsWith(FinderFileSearch.reposUrl("player", 1).substringBefore("&page=")) -> repos
                url == FinderFileSearch.releasesUrl("a/player", 1) -> releasesJson("a/player", "player-1.0.apk", "player-1.0.exe")
                url == FinderFileSearch.releasesUrl("c/player", 1) -> if (broken == "c/player") null else releasesJson("c/player", "player-mac.dmg")
                url == FinderFileSearch.releasesUrl("u/app", 2) -> releasesJson("u/app", "app.zip")
                else -> null
            }
            if (body == null) 404 to null else 200 to body.encodeToByteArray()
        }
        return asked
    }

    @Test fun buscarArchivosPorPaginasConParcialesYCancelar() = runBlocking {
        val asked = fakeGitHub(broken = "c/player")
        val partial = mutableListOf<Int>()
        val p = FinderFileSearch.search("player", 1) { partial += it.size }
        assertEquals(listOf("player-1.0.apk", "player-1.0.exe"), p.files.map { it.name })
        assertTrue(p.hasMore, "9 repositorios de 4 en 4: hay más páginas")
        assertEquals(listOf("c/player: no se pudieron leer sus publicaciones"), p.errors)
        assertEquals(listOf(2), partial)
        assertTrue(asked.none { it.contains("b/viejo") }, "los archivados se saltan")
        assertTrue(asked.first().contains("per_page=4&page=1"))
        val f = p.files.first()
        assertEquals("Android", f.kind); assertEquals("a/player", f.project); assertEquals("2026-12-01", f.published); assertTrue(f.version.known)
        // Página 3: 3*4 = 12 ≥ 9, no hay más.
        assertFalse(FinderFileSearch.search("player", 3).hasMore)
        // Un enlace de GitHub va directo a sus publicaciones (y las páginas son de publicaciones).
        val direct = FinderFileSearch.search("https://github.com/u/app", 2)
        assertEquals(listOf("app.zip"), direct.files.map { it.name })
        assertFalse(direct.hasMore)
        // Cancelar entre repositorios deja lo que llegó.
        var n = 0
        val c = FinderFileSearch.search("player", 1, cancelled = { n++ > 0 })
        assertTrue(c.cancelled); assertEquals(2, c.files.size)
        // Sin conexión: error y nada inventado.
        com.allthis.ios.data.Http.handler = null
        val off = FinderFileSearch.search("player", 1)
        assertTrue(off.files.isEmpty() && off.errors.single().contains("GitHub no responde"))
    }

    @Test fun busquedasGuardadasConFiltrosEnLaCopia() {
        val store = Store()
        store.saveFinderSearch("  player ", FinderMatch.EXACT, FinderFilter(kinds = listOf("Android"), includePrerelease = false), FinderSortKey.SIZE, true)
        store.saveFinderSearch("player", FinderMatch.APPROX, FinderFilter(), FinderSortKey.DATE, false)
        store.saveFinderSearch("   ", FinderMatch.APPROX, FinderFilter(), FinderSortKey.DATE, false)
        val s = store.data.value.finderSaved.single()
        assertEquals("player", s.query); assertEquals(FinderMatch.APPROX, s.match); assertEquals(FinderSortKey.DATE, s.sortKey)
        // Valores dañados: se leen como los de fábrica.
        assertEquals(FinderMatch.ALL_WORDS, FinderSavedSearch("x", "x", mode = "RARO", sort = "RARO").match)
        // Entra en la copia del iPhone y se restaura sin pisar.
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val other = AppData(finderSaved = listOf(FinderSavedSearch("scrcpy", "scrcpy", FinderMatch.EXACT.name, FinderFilter(minVersion = "2.0"), savedAt = 5)))
        store.restoreIPhone(json.encodeToString(AppData.serializer(), other))
        assertEquals(setOf("player", "scrcpy"), store.data.value.finderSaved.map { it.query }.toSet())
        assertEquals("2.0", store.data.value.finderSaved.first { it.query == "scrcpy" }.filter.minVersion)
        store.removeFinderSaved("player")
        assertEquals(listOf("scrcpy"), store.data.value.finderSaved.map { it.query })
        // Una copia antigua (sin el campo) se lee igual.
        assertTrue(json.decodeFromString(AppData.serializer(), """{"notes":[]}""").finderSaved.isEmpty())
    }

    @Test fun pantallaBuscarArchivosFiltrarGuardarYCargarMas() {
        fakeGitHub()
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Finder) }
        rule.onNodeWithText("Archivos").performClick()
        rule.onNodeWithTag("buscar-archivos").performTextInput("player")
        rule.onNodeWithTag("buscar-archivos-boton").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("total-archivos").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("total-archivos").assertTextContains("3 archivos")
        // Filtro por tipo: solo Android.
        rule.onNodeWithTag("filtros-archivos").performClick()
        rule.onNodeWithText("Android").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("total-archivos"))
        rule.onNodeWithTag("total-archivos").assertTextContains("1 archivos")
        // Guardar la búsqueda con sus filtros.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("guardar-busqueda"))
        rule.onNodeWithTag("guardar-busqueda").performClick()
        val saved = store.data.value.finderSaved.single()
        assertEquals(listOf("Android"), saved.filter.kinds)
        assertEquals(listOf("player"), store.data.value.finderHistory)
        // Hay más páginas.
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("cargar-mas"))
        rule.onNodeWithTag("cargar-mas").assertExists()
    }

    // ───────────── CleanThis: duplicados con límites ─────────────

    private fun item(path: String, size: Long, modified: Long = 1) = CleanItem(path, DiskArea.DOCS, path, size, modified, FileGroup.OTHER, null)

    @Test fun duplicadosConMinimoLimitesEIlegibles() {
        val kb = 1024L
        val items = listOf(
            item("a1", 100 * kb, 1), item("a2", 100 * kb, 2),      // duplicados, pero no caben: primero los grandes
            item("b1", 4 * kb), item("b2", 4 * kb),                // pequeños: no se miran
            item("c1", 200 * kb), item("c2", 200 * kb),            // c2 ilegible
            item("d1", 300 * kb), item("d2", 300 * kb), item("d3", 300 * kb), // duplicados (los más grandes, van primero)
        )
        val hashed = mutableListOf<String>()
        val progress = mutableListOf<Int>()
        val r = DupeScanner.find(items, DupeLimits(maxFiles = 5), hash = { i, _ -> hashed += i.path; if (i.path == "c2") null else "h-" + i.path.take(1) }) { progress += it.done }
        assertEquals(listOf(listOf("d1", "d2", "d3")), r.groups.map { g -> g.map { it.path } })
        assertEquals(1, r.unreadable); assertEquals(2, r.tooSmall); assertTrue(r.truncated); assertFalse(r.cancelled)
        assertTrue(hashed.none { it.startsWith("b") || it.startsWith("a") })
        assertEquals(listOf(0, 1, 2, 3, 4, 5), progress)
        assertEquals("5 archivos comparados por contenido · 1 no se pudieron leer · se alcanzó el límite: puede haber más duplicados sin comparar", r.note)
        // Límite de bytes.
        assertTrue(DupeScanner.find(items, DupeLimits(maxTotalBytes = 500 * kb), hash = { i, _ -> i.path }).truncated)
        // Cancelar: sin grupos y marcado como cancelado.
        var n = 0
        val c = DupeScanner.find(items, cancelled = { n++ > 2 }, hash = { _, _ -> "x" })
        assertTrue(c.cancelled); assertTrue(c.groups.isEmpty())
    }

    @Test fun busquedaEnSegundoPlanoConProgresoYCancelable() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val items = (1..6).map { item("f$it", 100_000) }
            val gate = CountDownLatch(1)
            val s = DupeSearch(scope)
            s.start(items, hash = { i, cancelled -> if (i.path == "f2") { gate.await(5, TimeUnit.SECONDS) }; if (cancelled()) null else "mismo" })
            withTimeout(5_000) { s.progress.first { it != null && it.done == 1 && it.total == 6 } }
            assertTrue(s.running.value)
            s.cancel(); gate.countDown()
            val r = withTimeout(5_000) { s.result.first { it != null } }!!
            assertTrue(r.cancelled)
            assertFalse(s.running.value)
            // Otra vez sin cancelar: un grupo de 6.
            s.start(items, hash = { _, _ -> "mismo" })
            val ok = withTimeout(5_000) { s.result.first { it != null && !it.cancelled } }!!
            assertEquals(6, ok.groups.single().size)
            s.clear(); assertNull(s.result.value)
        } finally { scope.cancel() }
    }

    @Test fun pantallaDuplicadosIgnoraLosPequenosYDaLaNota() {
        val big = ByteArray(70_000) { (it % 7).toByte() }
        val small = ByteArray(2_000) { 1 }
        File(AppDisk.documents(), "Descargas").mkdirs()
        File(AppDisk.documents(), "Descargas/a.bin").writeBytes(big)
        File(AppDisk.documents(), "Descargas/b.bin").writeBytes(big)
        File(AppDisk.documents(), "Descargas/p1.bin").writeBytes(small)
        File(AppDisk.documents(), "Descargas/p2.bin").writeBytes(small)
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.CleanThis) }
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("grupo").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Duplicados").performClick()
        rule.onNodeWithTag("buscar-duplicados").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("nota-duplicados").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("nota-duplicados").assertTextContains("2 archivos comparados por contenido", substring = true)
        rule.onNodeWithTag("nota-duplicados").assertTextContains("de menos de 64 KB sin mirar", substring = true)
        assertEquals(1, rule.onAllNodesWithTag("grupo-duplicados").fetchSemanticsNodes().size)
    }

    // ───────────── Notas de voz: progreso y volumen ─────────────

    @Test fun avisoDeVolumenYPosicion() {
        assertNull(VoicePlayback.volumeWarning(null))
        assertNull(VoicePlayback.volumeWarning(0.5f))
        assertTrue(VoicePlayback.volumeWarning(0f)!!.contains("a cero"))
        assertTrue(VoicePlayback.volumeWarning(0.1f)!!.contains("muy bajo"))
        assertNull(VoicePlayback.volumeWarning(VoicePlayback.low))
        assertEquals("0:20 / 0:40", VoicePlayback.position(0.5f, 40.0))
        assertEquals("1:02 / 2:05", VoicePlayback.position(0.5f, 125.0))
        assertEquals("25 %", VoicePlayback.position(0.25f, null))
        assertEquals("0:00 / 0:40", VoicePlayback.position(-1f, 40.0))
    }

    @Test fun pantallaReproducirConBarraYAvisoDeVolumen() {
        val store = Store()
        store.addFile(StoredFile("", FileKind.VOICE, "Idea", "Grabaciones/idea.m4a", 1, seconds = 40.0))
        Device.volume = 0.05f; Device.progress = 0.5f
        rule.setContent { AllThisIosApp(store, Screen.Recorder) }
        rule.onNodeWithTag("escuchar").performClick()
        rule.waitUntil(3_000) { rule.onAllNodesWithTag("posicion-reproduccion").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("progreso-reproduccion").assertExists()
        rule.waitUntil(3_000) { runCatching { rule.onNodeWithTag("posicion-reproduccion").assertTextContains("0:20 / 0:40"); true }.getOrDefault(false) }
        rule.onNodeWithTag("aviso-volumen").assertTextContains("muy bajo", substring = true)
        // Al parar desaparecen la barra y el aviso.
        rule.onNodeWithTag("escuchar").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag("progreso-reproduccion").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithTag("aviso-volumen").fetchSemanticsNodes().size)
        // Con volumen normal no hay aviso.
        Device.volume = 0.8f
        rule.onNodeWithTag("escuchar").performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag("aviso-volumen").fetchSemanticsNodes().size)
        Device.stopPlaying()
    }

    // ───────────── Asistente: palabras clave (prueba de Android) ─────────────

    @Test fun palabrasClaveSinPalabrasDePregunta() {
        // La misma que `AiTextTest.keywordsSkipQuestionWords` de Android.
        assertEquals(listOf("itv", "coche"), LlmPrompts.keywords("¿Cuándo tengo la ITV del coche?"))
        assertTrue(LlmPrompts.askPrompt("¿Y?", listOf("[Notas] A")).contains("- [Notas] A"))
        assertEquals(8, LlmPrompts.keywords("uno dos tres cuatro cinco seis siete ocho nueve diez once").size)
        assertEquals(listOf("pan"), LlmPrompts.keywords("¿Dónde está el pan? pan PAN"))
    }

    @Test fun preguntarUsaLaPreguntaYLasPalabrasClave() {
        val store = Store()
        store.saveNote(null, "Tiene que ir Ana", "")
        store.saveNote(null, "ITV del coche", "Llevar la ficha técnica")
        store.saveNote(null, "Lavar el coche", "")
        val hits = LlmPrompts.askSources(store.data.value, "¿Cuándo tiene el coche la ITV?")
        assertEquals("ITV del coche", hits.first().title, "lo que cumple todo, primero")
        assertTrue(hits.any { it.title == "Lavar el coche" }, "cada palabra clave por separado también cuenta")
        assertTrue(hits.none { it.title == "Tiene que ir Ana" }, "las palabras de pregunta no traen ruido")
        assertTrue(LlmPrompts.askSources(store.data.value, "  ").isEmpty())
    }
}
