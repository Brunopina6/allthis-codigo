package com.allthis.ios

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.allthis.ios.data.AddrClass
import com.allthis.ios.data.Apertium
import com.allthis.ios.data.AppDisk
import com.allthis.ios.data.BgEntry
import com.allthis.ios.data.BgQueue
import com.allthis.ios.data.BgQueueLogic
import com.allthis.ios.data.BgState
import com.allthis.ios.data.BgTask
import com.allthis.ios.data.BgTransfer
import com.allthis.ios.data.DataSearch
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.DownloadJob
import com.allthis.ios.data.DownloadQueue
import com.allthis.ios.data.Digests
import com.allthis.ios.data.Downloader
import com.allthis.ios.data.ExtraTranslatorBridge
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.HeadReply
import com.allthis.ios.data.Http
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.IptvCheck
import com.allthis.ios.data.IptvGuard
import com.allthis.ios.data.IptvNet
import com.allthis.ios.data.IptvState
import com.allthis.ios.data.Languages
import com.allthis.ios.data.LlmAdvisor
import com.allthis.ios.data.LlmCatalog
import com.allthis.ios.data.LlmFile
import com.allthis.ios.data.LlmPhase
import com.allthis.ios.data.LlmSpec
import com.allthis.ios.data.LocalAiModel
import com.allthis.ios.data.LocalLlmBridge
import com.allthis.ios.data.MemoryProbe
import com.allthis.ios.data.NetLink
import com.allthis.ios.data.Note
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.Ocr
import com.allthis.ios.data.PhotoAccess
import com.allthis.ios.data.PhotoCategory
import com.allthis.ios.data.PhotoCleanResult
import com.allthis.ios.data.PhotoGroup
import com.allthis.ios.data.PhotoLibrary
import com.allthis.ios.data.PhotoMeta
import com.allthis.ios.data.PhotoScan
import com.allthis.ios.data.PhotoSweep
import com.allthis.ios.data.ShotInbox
import com.allthis.ios.data.SpeechInput
import com.allthis.ios.data.Store
import com.allthis.ios.data.TranslateEngine
import com.allthis.ios.data.TranslateRoute
import com.allthis.ios.data.VoicePhase
import com.allthis.ios.data.VoiceSearch
import com.allthis.ios.data.markShotsSeen
import com.allthis.ios.data.setShotsAuto
import com.allthis.ios.ui.LocalAiCard
import com.allthis.ios.ui.PhotoSweepScreen
import com.allthis.ios.ui.SearchMemory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import javax.swing.SwingUtilities
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Plan 3.7 (10-dic), zona Herramientas: descargas en segundo plano, IA local más capaz, Limpiar Fotos, capturas nuevas al abrir,
 * catalán y gallego, búsqueda por voz e IPTV con DNS y anti-SSRF. Lógica y recorridos pulsando como una persona; lo nativo, con
 * los dobles deterministas de PlanHerramientasDesktop.kt.
 */
class PlanHerramientasTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private val day = 86_400_000L
    private val roomy = DiskSpace(64_000_000_000, 20_000_000_000, null)

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val config = """{"model_type":"qwen3"}""".encodeToByteArray()
    private val weights = ByteArray(200_000) { (it * 7 % 251).toByte() }
    private val small = LlmSpec("prueba", "Modelo de prueba", "prueba/modelo", "abc123", "Apache 2.0",
        listOf(LlmFile("config.json", config.size.toLong(), sha(config)), LlmFile("model.safetensors", weights.size.toLong(), sha(weights))))

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-plan-herr").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        BgTransfer.reset(); BgQueue.reset(); PhotoLibrary.reset(); PhotoScan.reset(); SpeechInput.reset(); VoiceSearch.reset(); IptvNet.reset()
        ShotInbox.set(emptyList())
        DownloadQueue.reset()
        Downloader.fake = null
        Http.handler = null
        ExtraTranslatorBridge.impl = null
        LocalLlmBridge.engine = null; LocalLlmBridge.memory = null
        LocalAiModel.reset(small)
        AppDisk.fakeSpace = null
        Ocr.answer = null; Ocr.calls.clear()
        NodeLock.lockAll()
        SearchMemory.clear()
    }

    @After fun fin() {
        BgTransfer.reset(); BgQueue.reset(); PhotoLibrary.reset(); PhotoScan.reset(); SpeechInput.reset(); VoiceSearch.reset(); IptvNet.reset()
        DownloadQueue.reset()
        LocalLlmBridge.engine = null; LocalLlmBridge.memory = null
        LocalAiModel.reset()
        Http.handler = null
    }

    /** Deja correr lo mandado al hilo principal (Swing) hasta que se cumpla [cond]. */
    private fun until(what: String = "condición", ms: Long = 10_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "No se cumplió a tiempo: $what" }
            SwingUtilities.invokeAndWait {}
            Thread.sleep(10)
        }
    }

    private fun onMain(f: () -> Unit) = SwingUtilities.invokeAndWait(f)

    // ───────────── Descargas en segundo plano ─────────────

    @Test fun colaRutasSegurasYDescripcion() {
        assertEquals("ia/prueba/config.json.part", BgQueueLogic.safeRel("ia/prueba/config.json.part"))
        listOf("", "/abs/x", "../x", "a/../b", "a//b", "a\\b", "a/./b").forEach { assertNull(BgQueueLogic.safeRel(it), it) }
        val t = BgTask("ia-prueba-config.json", "https://x/y", "ia/prueba/config.json.part", 1000, true)
        val d = BgQueueLogic.describe(t)
        assertEquals("ia-prueba-config.json|ia/prueba/config.json.part|1000", d)
        assertFalse(d.contains(AppDisk.documents()), "nunca la ruta absoluta")
        assertEquals(t.copy(url = "", wifiOnly = false), BgQueueLogic.parse(d))
        assertNull(BgQueueLogic.parse("otra cosa"))
        assertNull(BgQueueLogic.parse("id|../fuera|10"), "ruta insegura")
        assertNull(BgQueueLogic.parse("id con espacios|a|10"))
        assertNull(BgQueueLogic.parse("id|a|0"))
        assertEquals("com.allthis.ios.descargas.wifi", BgQueueLogic.session(true))
        assertEquals(86_400.0, BgQueueLogic.RESOURCE_TIMEOUT_S)
    }

    @Test fun colaJuntaReanudaYEntrega() {
        val a = BgEntry("a", "ia", "https://x/a", "ia/a", 10, createdAt = 1)
        val b = BgEntry("b", "finder", "https://x/b", "finder/b", 10, createdAt = 2)
        val q = BgQueueLogic.merge(emptyList(), listOf(a, b))
        assertEquals(2, BgQueueLogic.merge(q, listOf(a)).size, "no se repite la misma descarga")
        val failed = BgQueueLogic.finish(q, "a", "sin red")
        assertEquals(BgState.FAILED, failed.first().state)
        assertEquals(BgState.QUEUED, BgQueueLogic.merge(failed, listOf(a.copy(createdAt = 9))).first().state, "la fallida vuelve a la cola")
        val done = BgQueueLogic.finish(q, "b", null)
        val plan = BgQueueLogic.restorePlan(done, alive = listOf("x"))
        assertEquals(listOf("a"), plan.restart.map { it.id })
        assertEquals(listOf("b"), plan.deliver.map { it.id })
        assertTrue(BgQueueLogic.restorePlan(done, listOf("a")).attach.single().id == "a")
        val many = (1..250).map { BgEntry("e$it", "ia", "https://x/$it", "ia/$it", 1, state = BgState.DONE) }
        assertEquals(BgQueueLogic.MAX, BgQueueLogic.merge(emptyList(), many).size)
        assertEquals(q, BgQueueLogic.decode(BgQueueLogic.encode(q)))
        assertTrue(BgQueueLogic.decode("no es json").isEmpty())
    }

    @Test fun modeloDeIaEnSegundoPlanoSeCompruebaYSeGuarda() {
        BgTransfer.enabled = true
        LocalLlmBridge.engine = FakeLlm()
        onMain { assertNull(LocalAiModel.download(roomy, wifiOnly = true, link = NetLink.UNMETERED)) }
        assertTrue(LocalAiModel.status.value.background)
        assertEquals(setOf("ia-prueba-config.json", "ia-prueba-model.safetensors"), BgTransfer.started.keys)
        assertTrue(BgTransfer.started.values.all { it.wifiOnly && it.rel.startsWith("ia/prueba/") })
        // La cola queda en Application Support (no en AppData ni en la copia).
        assertTrue(File(BgTransfer.folder(), BgQueueLogic.FILE).readText().contains("ia-prueba-config.json"))
        onMain { BgTransfer.complete("ia-prueba-config.json", config) }
        // La cola y la fase cambian seguidas en el hilo principal: se esperan las dos (mirar solo la cola fallaba a veces).
        until("primer archivo") { BgQueue.entries("ia").size == 1 && LocalAiModel.status.value.phase == LlmPhase.DOWNLOADING }
        assertEquals(LlmPhase.DOWNLOADING, LocalAiModel.status.value.phase)
        onMain { BgTransfer.complete("ia-prueba-model.safetensors", weights) }
        until("modelo listo") { LocalAiModel.status.value.installed && LocalAiModel.status.value.phase == LlmPhase.IDLE }
        assertTrue(LocalAiModel.installed())
        assertTrue(BgQueue.entries().isEmpty(), "comprobado: sale de la cola")
        assertContains(LocalAiModel.status.value.message.orEmpty(), "SHA-256")
    }

    @Test fun modeloEnSegundoPlanConHuellaMalaNoSeGuarda() {
        BgTransfer.enabled = true
        LocalLlmBridge.engine = FakeLlm()
        onMain { LocalAiModel.download(roomy, wifiOnly = false, link = NetLink.METERED) }
        onMain { BgTransfer.complete("ia-prueba-config.json", "otra cosa".encodeToByteArray().copyOf(config.size)) }
        onMain { BgTransfer.complete("ia-prueba-model.safetensors", null, "sin red") }
        until("fallo") { LocalAiModel.status.value.phase == LlmPhase.IDLE }
        assertFalse(LocalAiModel.installed())
        val m = LocalAiModel.status.value.message.orEmpty()
        assertTrue(m.contains("huella") || m.contains("sin red"), m)
    }

    /**
     * Solo la reanudación de la perdida: config.json se termina y se comprueba en este mismo proceso. La entrega de las que
     * terminaron con AllThis cerrada la prueba RevisionPlanHerramientasTest.alAbrirSeEntreganVariasTerminadasYNoSeDaPorCancelada
     * (revisión 10-dic: el nombre de antes prometía las dos cosas).
     */
    @Test fun alVolverSeReanudanLasPerdidas() {
        BgTransfer.enabled = true
        LocalLlmBridge.engine = FakeLlm()
        onMain { LocalAiModel.download(roomy, wifiOnly = false, link = NetLink.UNMETERED) }
        // Una termina (y se comprueba) con AllThis abierta; iOS pierde la otra.
        onMain { BgTransfer.complete("ia-prueba-config.json", config) }
        until("primera") { BgQueue.entries("ia").size == 1 }
        // «Nuevo proceso»: la cola se vuelve a leer del disco y iOS no tiene ninguna viva.
        BgQueue.reset(); BgTransfer.started.clear(); BgTransfer.aliveIds = emptyList()
        LocalAiModel.reset(small)
        onMain { LocalAiModel.restore(); BgQueue.restore() }
        assertEquals(setOf("ia-prueba-model.safetensors"), BgTransfer.started.keys, "la perdida se vuelve a pedir")
        assertEquals(LlmPhase.DOWNLOADING, LocalAiModel.status.value.phase)
        onMain { BgQueue.restore() }
        assertEquals(1, BgTransfer.started.size, "una sola vez por proceso")
        onMain { BgTransfer.complete("ia-prueba-model.safetensors", weights) }
        until("modelo") { LocalAiModel.status.value.installed }
    }

    @Test fun fileFinderDescargaEnSegundoPlano() {
        BgTransfer.enabled = true
        val store = Store()
        val b = ByteArray(4000) { (it % 13).toByte() }
        val asset = GitHub.Asset("app.zip", b.size.toLong(), 0, "https://github.com/u/r/releases/download/v1/app.zip", "")
        onMain { assertNull(DownloadQueue.enqueue(store, "u/r", "v1", asset, Digests.sha256(b))) }
        val id = DownloadQueue.jobs.single().id
        assertTrue(BgTransfer.started.containsKey(id))
        assertEquals("finder/$id.part", BgTransfer.started.getValue(id).rel)
        assertEquals("u/r", BgQueue.entries("finder").single().meta["repo"])
        onMain { BgTransfer.complete(id, b) }
        until("guardada") { DownloadQueue.jobs.single().finished }
        assertEquals(DownloadJob.State.DONE, DownloadQueue.jobs.single().state, DownloadQueue.jobs.single().message)
        assertEquals("Descargas/app.zip", store.data.value.finderDownloads.single().path)
        // Sale de la cola justo después de marcarse como guardada, en el hilo principal.
        until("fuera de la cola") { BgQueue.entries("finder").isEmpty() }
        // Cancelar una en curso.
        onMain { DownloadQueue.enqueue(store, "u/r", "v1", asset, null) }
        val job = DownloadQueue.jobs.last()
        onMain { DownloadQueue.cancel(job) }
        until("cancelada") { job.state == DownloadJob.State.CANCELLED }
        assertTrue(job.id in BgTransfer.cancelled)
    }

    // ───────────── IA local más capaz ─────────────

    @Test fun catalogoConQwen17YHuellasFijadas() {
        val big = LlmCatalog.qwen3_17
        assertEquals("mlx-community/Qwen3-1.7B-4bit", big.repo)
        assertEquals(40, big.revision.length)
        assertEquals("3b1b1768f8f8cf8351c712464f906e86c2b8269e", big.revision)
        val w = big.files.single { it.name == "model.safetensors" }
        assertEquals(968_080_210L, w.size)
        assertEquals("0e86d9677e519323849eac1bc272caae88567a481ff188c431f70be543d9995f", w.sha256)
        assertTrue(big.files.all { it.sha256.matches(Regex("[0-9a-f]{64}")) })
        assertEquals(listOf(LlmCatalog.qwen3, big), LlmCatalog.all)
        assertEquals(big, LlmCatalog.byId("qwen3-1.7b-4bit"))
        assertTrue(big.url(w).startsWith("https://huggingface.co/mlx-community/Qwen3-1.7B-4bit/resolve/3b1b1768"))
    }

    @Test fun recomendacionSegunLaMemoria() {
        assertEquals(LlmCatalog.qwen3_17.id, LlmAdvisor.recommend(6_000_000_000, 3_000_000_000).specId)
        assertEquals(LlmCatalog.qwen3.id, LlmAdvisor.recommend(4_000_000_000, 3_000_000_000).specId, "4 GB de RAM")
        assertEquals(LlmCatalog.qwen3.id, LlmAdvisor.recommend(6_000_000_000, 1_200_000_000).specId, "poca memoria libre (LiveContainer)")
        assertEquals(LlmCatalog.qwen3.id, LlmAdvisor.recommend(0, 0).specId)
        assertContains(LlmAdvisor.recommend(6_000_000_000, 1_200_000_000).why, "LiveContainer")
        assertNotNull(LlmAdvisor.warning(LlmCatalog.qwen3_17, 1_000_000_000))
        assertNull(LlmAdvisor.warning(LlmCatalog.qwen3, 3_000_000_000))
        assertNull(LlmAdvisor.warning(LlmCatalog.qwen3_17, 0), "si no se sabe, no se avisa")
    }

    @Test fun activarDesactivarYElegirModelo() {
        val engine = FakeLlm { _, _ -> "hola" }
        LocalLlmBridge.engine = engine
        LocalAiModel.configure("", true)
        assertEquals("prueba", LocalAiModel.status.value.specId, "vacío: se queda el que hay")
        LocalAiModel.configure("no-existe", true)
        assertEquals("prueba", LocalAiModel.status.value.specId)
        LocalAiModel.configure("", false)
        assertFalse(LocalAiModel.status.value.enabled)
        var err: String? = null
        onMain { LocalAiModel.run("s", "p", 10, {}) { _, e -> err = e } }
        assertContains(err.orEmpty(), "desactivada")
        assertNull(LocalAiModel.select(LlmCatalog.qwen3_17.id))
        assertEquals(LlmCatalog.qwen3_17.id, LocalAiModel.status.value.specId)
        assertEquals("Ese modelo no existe.", LocalAiModel.select("x"))
        LocalLlmBridge.memory = object : MemoryProbe {
            override fun availableBytes() = 2_500_000_000L
            override fun physicalBytes() = 6_000_000_000L
        }
        assertEquals(6_000_000_000L to 2_500_000_000L, LocalAiModel.measureMemory())
    }

    @Test fun tarjetaDeIaEligeModeloYSeApaga() {
        LocalLlmBridge.engine = FakeLlm()
        LocalLlmBridge.memory = object : MemoryProbe {
            override fun availableBytes() = 3_000_000_000L
            override fun physicalBytes() = 6_000_000_000L
        }
        LocalAiModel.reset(LlmCatalog.qwen3)
        LocalAiModel.refresh()
        val store = Store()
        rule.setContent {
            val st by LocalAiModel.status.collectAsState()
            val d by store.data.collectAsState()
            LocalAiCard(st, true, null, d, store)
        }
        rule.onNodeWithTag("ajustes-ia").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("recomendado-${LlmCatalog.qwen3_17.id}", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("recomendacion-ia").assertExists()
        rule.onNodeWithTag("modelo-ia-${LlmCatalog.qwen3_17.id}").performClick()
        rule.waitForIdle()
        assertEquals(LlmCatalog.qwen3_17.id, store.data.value.aiModelId)
        assertEquals(LlmCatalog.qwen3_17.id, LocalAiModel.status.value.specId)
        rule.onNode(hasAnyAncestor(hasTestTag("ia-activada")) and isToggleable()).performClick()
        rule.waitForIdle()
        assertFalse(store.data.value.aiEnabled)
        rule.onNodeWithTag("estado-ia").assertExists()
        assertTrue(rule.onAllNodesWithTag("modelo-ia-${LlmCatalog.qwen3.id}").fetchSemanticsNodes().isEmpty())
    }

    // ───────────── Limpiar Fotos ─────────────

    private val now = 1_765_000_000_000L
    private fun photo(id: String, created: Long, bytes: Long = 3_000_000, w: Int = 4032, h: Int = 3024, fav: Boolean = false) =
        PhotoMeta(id, created = created, width = w, height = h, bytes = bytes, favorite = fav)

    @Test fun duplicadosExactosSoloConHuellaIgual() {
        val a = photo("a", now - 3 * day); val b = photo("b", now - 2 * day); val c = photo("c", now - day)
        val other = photo("d", now, bytes = 1)
        assertEquals(listOf(listOf(a, b, c)), PhotoSweep.exactCandidates(listOf(a, b, c, other)))
        val g = PhotoSweep.exactGroups(listOf(a, b, c), mapOf("a" to "AA", "b" to "aa", "c" to "bb")).single()
        assertEquals(PhotoCategory.EXACT, g.category)
        assertEquals(listOf("a", "b"), g.ids)
        assertEquals("a", g.keep, "se conserva la más antigua (el original)")
        assertEquals(3_000_000, g.bytes)
        assertEquals("b", PhotoSweep.keeper(listOf(a, b.copy(favorite = true)))?.id, "la favorita gana")
    }

    @Test fun parecidasConCorteRelativoYRafagas() {
        assertNull(PhotoSweep.cut(listOf(1.0, 2.0, null), PhotoSweep.Level.NORMAL), "pocas medidas")
        assertEquals(5.0, PhotoSweep.cut(listOf(10.0, 10.0, 10.0, 12.0, 8.0), PhotoSweep.Level.NORMAL))
        val min = 60_000L
        val p = listOf(photo("p1", now), photo("p2", now + min, w = 100, h = 100), photo("p3", now + 2 * min), photo("p4", now + 3 * day))
        val groups = PhotoSweep.similarGroups(p, listOf(1.0, 2.0, 1.0), cut = 3.0)
        assertEquals(listOf("p1", "p2", "p3"), groups.single().ids, "la de días después no entra aunque se parezca")
        assertEquals("p1", groups.single().keep)
        assertTrue(PhotoSweep.similarGroups(p, listOf(1.0, 2.0, 1.0), cut = 3.0, exclude = setOf("p1", "p2")).isEmpty())
        assertTrue(PhotoSweep.similarGroups(p, listOf(1.0, 2.0, 1.0), cut = null).isEmpty())
        val burst = listOf(photo("r1", now).copy(burstId = "B"), photo("r2", now + 1).copy(burstId = "B", burstPick = true), photo("r3", now + 2).copy(burstId = "B"))
        val bg = PhotoSweep.bursts(burst).single()
        assertEquals("r2", bg.keep, "la que eligió iOS")
        assertEquals(3, bg.ids.size)
    }

    @Test fun capturasAntiguasYVideosGrandes() {
        val old = photo("s1", now - 40 * day).copy(screenshot = true)
        val fresh = photo("s2", now - 2 * day).copy(screenshot = true)
        val favShot = photo("s3", now - 90 * day, fav = true).copy(screenshot = true)
        assertEquals(listOf("s1"), PhotoSweep.oldScreenshots(listOf(old, fresh, favShot), now).single().ids)
        assertNull(PhotoSweep.oldScreenshots(listOf(old), now).single().keep)
        val big = PhotoMeta("v1", video = true, bytes = 900_000_000, created = now)
        val longUnknown = PhotoMeta("v2", video = true, bytes = 0, seconds = 600.0, created = now)
        val smallVid = PhotoMeta("v3", video = true, bytes = 10_000_000, seconds = 20.0, created = now)
        assertEquals(listOf("v1", "v2"), PhotoSweep.bigVideos(listOf(smallVid, longUnknown, big)).single().ids)
    }

    @Test fun seleccionYBorradoSeguro() {
        val r = PhotoCleanResult(listOf(
            PhotoGroup(PhotoCategory.EXACT, listOf("a", "b"), "a", 10),
            PhotoGroup(PhotoCategory.OLD_SHOTS, listOf("s1", "s2"), null, 20),
        ), scanned = 10)
        assertEquals(setOf("b"), PhotoSweep.defaultSelection(r), "capturas y vídeos se eligen a mano")
        assertEquals(listOf("b", "s1"), PhotoSweep.safeToDelete(r, setOf("a", "b", "s1")), "nunca la que se conserva")
        val after = PhotoSweep.without(r, setOf("b", "s1"))
        assertEquals(listOf(PhotoCategory.OLD_SHOTS), after.groups.map { it.category }, "un grupo exacto con una sola foto desaparece")
        assertEquals(listOf("s2"), after.groups.single().ids)
        assertContains(PhotoSweep.summary(r, listOf(photo("b", now, bytes = 5_000_000))), "2 grupos")
        assertContains(PhotoSweep.summary(PhotoCleanResult(emptyList(), 3), emptyList()), "No se ha encontrado")
    }

    @Test fun analisisCompletoConLosDobles() {
        val all = listOf(
            photo("a", now - 5 * day), photo("b", now - 4 * day),
            photo("p1", now - 1000, bytes = 2_000_000, w = 3000, h = 2000), photo("p2", now - 500, bytes = 1_500_000, w = 3000, h = 2000),
            photo("x1", now - 9 * day, bytes = 7), photo("x2", now - 8 * day, bytes = 8), photo("x3", now - 7 * day, bytes = 9), photo("x4", now - 6 * day, bytes = 10),
            photo("s1", now - 60 * day, bytes = 400_000).copy(screenshot = true),
        )
        val dist = mapOf("p1|p2" to 1.0)
        val r = PhotoSweep.analyze(all, now, PhotoSweep.Level.NORMAL, hash = { if (it == "a" || it == "b") "h" else null },
            dist = { ids -> ids.zipWithNext { x, y -> dist["$x|$y"] ?: 20.0 } })
        assertEquals(setOf(PhotoCategory.EXACT, PhotoCategory.SIMILAR, PhotoCategory.OLD_SHOTS), r.groups.map { it.category }.toSet())
        assertEquals(listOf("p1", "p2"), r.of(PhotoCategory.SIMILAR).single().ids)
        assertEquals(all.size, r.scanned)
        assertEquals(10.0, r.similarCut)
    }

    @Test fun pantallaDeFotosAnalizaYBorraConConfirmacion() {
        PhotoLibrary.access = PhotoAccess.FULL
        PhotoLibrary.library = listOf(photo("a", now - 5 * day), photo("b", now - 4 * day), photo("c", now - 3 * day, bytes = 99))
        PhotoLibrary.hashes += mapOf("a" to "h", "b" to "h")
        rule.setContent { PhotoSweepScreen {} }
        rule.onNodeWithTag("fotos-analizar").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("fotos-resumen").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("fotos-grupo-exact").assertExists()
        rule.onNodeWithTag("foto-b").assertExists()
        assertTrue(rule.onAllNodesWithTag("foto-a").fetchSemanticsNodes().isEmpty(), "la que se conserva no tiene casilla")
        rule.onNodeWithTag("fotos-borrar").performClick()
        rule.onNodeWithTag("fotos-confirmar").performClick()
        rule.waitForIdle()
        assertEquals(listOf("b"), PhotoLibrary.deleted)
        rule.onNodeWithTag("fotos-mensaje").assertExists()
    }

    @Test fun siIosNoDejaBorrarSeOfreceElAlbum() {
        PhotoLibrary.access = PhotoAccess.FULL
        PhotoLibrary.deleteError = "iOS no ha dejado borrarlas."
        PhotoLibrary.library = listOf(photo("a", now - 5 * day), photo("b", now - 4 * day))
        PhotoLibrary.hashes += mapOf("a" to "h", "b" to "h")
        rule.setContent { PhotoSweepScreen {} }
        rule.onNodeWithTag("fotos-analizar").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("fotos-borrar").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("fotos-borrar").performClick()
        rule.onNodeWithTag("fotos-confirmar").performClick()
        rule.onNodeWithTag("fotos-album").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("b"), PhotoLibrary.album)
        assertTrue(PhotoLibrary.deleted.isEmpty())
    }

    @Test fun sinPermisoSePideYBloqueadoSeExplica() {
        PhotoLibrary.grant = PhotoAccess.DENIED
        rule.setContent { PhotoSweepScreen {} }
        rule.onNodeWithTag("fotos-permiso").performClick()
        rule.onNodeWithTag("fotos-sin-permiso").assertExists()
    }

    @Test fun cleanThisAbreLimpiarFotos() {
        val store = Store()
        PhotoLibrary.blockedReason = "La app que abre AllThis no declara el permiso de Fotos."
        rule.setContent { AllThisIosApp(store, Screen.CleanThis) }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("analizar").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag("limpiar-fotos"))
        rule.onNodeWithTag("limpiar-fotos").performClick()
        rule.onNodeWithTag("fotos-explicacion").assertExists()
        rule.onNodeWithTag("fotos-bloqueado").assertExists()
    }

    // ───────────── Capturas nuevas al abrir ─────────────

    @Test fun capturasNuevasReglas() {
        val l = listOf(
            PhotoMeta("s1", created = 100, screenshot = true), PhotoMeta("s2", created = 300, screenshot = true),
            PhotoMeta("f", created = 400), PhotoMeta("s3", created = 200, screenshot = true),
        )
        assertEquals(listOf("s3", "s2"), ShotInbox.fresh(l, since = 150, seen = emptyList()).map { it.id })
        assertEquals(listOf("s3"), ShotInbox.fresh(l, since = 150, seen = listOf("s2")).map { it.id })
        assertEquals(listOf("b", "a"), ShotInbox.remember(listOf("a", "b"), listOf("a")))
        assertEquals(ShotInbox.MAX_SEEN, ShotInbox.remember((1..400).map { "$it" }, listOf("x")).size)
        val store = Store()
        store.setShotsAuto(true, now = 1234)
        assertTrue(store.data.value.shotsAutoCheck)
        assertEquals(1234, store.data.value.shotsSince)
        store.setShotsAuto(true, now = 9999)
        assertEquals(1234, store.data.value.shotsSince, "volver a activarlo no mueve la fecha")
        assertNull(ShotInbox.why(store.data.value, PhotoAccess.FULL, null))
        assertNotNull(ShotInbox.why(store.data.value, PhotoAccess.DENIED, null))
        assertEquals("bloq", ShotInbox.why(store.data.value, PhotoAccess.FULL, "bloq"))
    }

    @Test fun alAbrirSeMiranLasCapturasYSeApuntanLasVistas() {
        val store = Store()
        store.setShotsAuto(true, now = 1000)
        PhotoLibrary.library = listOf(PhotoMeta("vieja", created = 500, screenshot = true), PhotoMeta("n1", created = 2000, screenshot = true))
        ShotInbox.check(store)
        Thread.sleep(50)
        assertTrue(ShotInbox.pending.value.isEmpty(), "sin permiso no se mira (y no se pide solo)")
        PhotoLibrary.access = PhotoAccess.FULL
        ShotInbox.check(store, locked = true)
        Thread.sleep(50)
        assertTrue(ShotInbox.pending.value.isEmpty(), "sección bloqueada")
        ShotInbox.check(store)
        until("nuevas") { ShotInbox.pending.value.isNotEmpty() }
        assertEquals(listOf("n1"), ShotInbox.pending.value.map { it.id })
        store.markShotsSeen(listOf("n1"))
        assertTrue(ShotInbox.pending.value.isEmpty())
        assertEquals(listOf("n1"), store.data.value.shotsSeen)
        assertTrue(PhotoLibrary.deleted.isEmpty(), "nunca se borra nada de Fotos")
    }

    @Test fun pantallaDeCapturasLeeLasNuevas() {
        val store = Store()
        NodeLock.unlock(ShotInbox.NODE)
        PhotoLibrary.grant = PhotoAccess.FULL
        Ocr.answer = { "Reunión con el banco el 12/01/2027" }
        rule.setContent { AllThisIosApp(store, Screen.Screenshots) }
        rule.onNode(hasAnyAncestor(hasTestTag("capturas-auto")) and isToggleable()).performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(store.data.value.shotsAutoCheck)
        assertEquals(PhotoAccess.FULL, PhotoLibrary.access)
        ShotInbox.set(listOf(PhotoMeta("n1", created = store.data.value.shotsSince + 10, screenshot = true)))
        rule.waitUntil(3000) { rule.onAllNodesWithTag("capturas-leer-nuevas").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("capturas-nuevas-cuantas").assertExists()
        rule.onNodeWithTag("capturas-leer-nuevas").performClick()
        rule.waitUntil(3000) { rule.onAllNodesWithTag("captura-0").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("n1"), PhotoLibrary.exported)
        rule.onNodeWithTag("captura-descartar-0").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("n1"), store.data.value.shotsSeen, "descartada: no se vuelve a proponer")
        assertTrue(PhotoLibrary.deleted.isEmpty())
    }

    // ───────────── Búsqueda por voz ─────────────

    @Test fun vozLimpiaLaConsulta() {
        assertEquals("seguro coche", VoiceSearch.clean("Busca seguro coche."))
        assertEquals("nómina julio", VoiceSearch.clean("  nómina   julio? "))
        assertEquals("factura luz", VoiceSearch.clean("encuéntrame factura luz"))
        val d = com.allthis.ios.data.AppData(notes = listOf(Note("n1", "Seguro del coche", "", createdAt = 0, updatedAt = 0), Note("n2", "seguro del COCHE", "", createdAt = 0, updatedAt = 0), Note("n3", "Wifi", "", createdAt = 0, updatedAt = 0)))
        val v = DataSearch.vocabulary(d)
        assertEquals(1, v.count { it.equals("seguro", ignoreCase = true) }, "sin repetidas")
        assertFalse(v.any { it.equals("del", ignoreCase = true) }, "solo palabras de 4 letras o más")
    }

    @Test fun vozRellenaElBuscador() {
        SpeechInput.heard = listOf("busca", "busca seguro coche")
        val store = Store()
        store.update { it.copy(notes = listOf(Note("n1", "Seguro del coche", "", createdAt = 0, updatedAt = 0))) }
        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-voz").performClick()
        rule.waitForIdle()
        assertEquals("seguro coche", SearchMemory.query)
        assertEquals(VoicePhase.IDLE, VoiceSearch.state.value.phase)
        assertTrue(SpeechInput.lastHints.any { it.equals("seguro", ignoreCase = true) })
    }

    @Test fun vozBloqueadaLoDice() {
        SpeechInput.blockedReason = "La app que abre AllThis no declara el permiso de micrófono."
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Search) }
        rule.onNodeWithTag("buscar-voz").performClick()
        rule.onNodeWithTag("buscar-voz-estado").assertExists()
        assertEquals("", SearchMemory.query)
    }

    // ───────────── IPTV: DNS y anti-SSRF ─────────────

    @Test fun direccionesEscondidasYReservadas() {
        assertEquals(AddrClass.LOOPBACK, IptvGuard.classify("::ffff:127.0.0.1"))
        assertEquals(AddrClass.PRIVATE, IptvGuard.classify("64:ff9b::10.0.0.1"))
        assertEquals(AddrClass.PRIVATE, IptvGuard.classify("::192.168.1.2"))
        assertEquals(AddrClass.RESERVED, IptvGuard.classify("198.18.0.1"))
        assertEquals(AddrClass.RESERVED, IptvGuard.classify("203.0.113.9"))
        assertEquals(AddrClass.PUBLIC, IptvGuard.classify("8.8.8.8"))
        assertEquals(AddrClass.INVALID, IptvGuard.classify("no-ip"))
        assertNull(IptvGuard.afterResolve(listOf("8.8.8.8"), false))
        assertEquals(IptvState.BLOCKED, IptvGuard.afterResolve(listOf("8.8.8.8", "10.0.0.2"), false), "basta una mala")
        assertNull(IptvGuard.afterResolve(listOf("192.168.1.10"), localNetwork = true))
        assertEquals(IptvState.BLOCKED, IptvGuard.afterResolve(listOf("127.0.0.1"), localNetwork = false), "un nombre que apunta a este teléfono")
        assertEquals(IptvState.BLOCKED, IptvGuard.afterResolve(listOf("0.0.0.0"), localNetwork = true), "sin dirección, nunca")
        assertEquals(IptvState.DNS, IptvGuard.afterResolve(emptyList(), false))
        assertEquals("iptv.example.com", IptvGuard.host("http://user:pw@IPTV.example.com:8080/x"))
        assertEquals("::1", IptvGuard.host("http://[::1]:80/x"))
        assertEquals("https://b.example/z", IptvGuard.redirect("http://a.example/x/y", "https://b.example/z"))
        assertEquals("http://c.example/q", IptvGuard.redirect("http://a.example/x/y", "//c.example/q"))
        assertEquals("http://a.example/r", IptvGuard.redirect("http://a.example/x/y", "/r"))
        assertEquals("http://a.example/x/r", IptvGuard.redirect("http://a.example/x/y", "r"))
        assertNull(IptvGuard.redirect("http://a.example/", "a\nb"))
    }

    @Test fun comprobacionPasoAPaso() = runBlocking {
        val dns = mapOf("ok.example" to listOf("93.184.216.34"), "interno.example" to listOf("10.0.0.5"), "salto.example" to listOf("93.184.216.35"))
        val resolve: suspend (String) -> List<String>? = { dns[it] }
        assertEquals(IptvState.DNS, IptvCheck.run("http://nadie.example/1.ts", false, resolve) { HeadReply(200) }.state)
        assertEquals(IptvState.OK, IptvCheck.run("http://ok.example/1.ts", false, resolve) { HeadReply(200) }.state)
        val asked = mutableListOf<String>()
        val viaRedirect = IptvCheck.run("http://salto.example/1.ts", false, resolve) { u -> asked += u; if (u.contains("salto")) HeadReply(302, "http://interno.example/admin") else HeadReply(200) }
        assertEquals(IptvState.BLOCKED, viaRedirect.state)
        assertEquals(1, viaRedirect.hops)
        assertEquals(listOf("http://salto.example/1.ts"), asked, "el salto a la red local nunca se pide")
        val literal = IptvCheck.run("http://salto.example/1.ts", false, resolve) { HeadReply(301, "http://127.0.0.1/x") }
        assertEquals(IptvState.BLOCKED, literal.state)
        val loop = IptvCheck.run("http://ok.example/1.ts", false, resolve) { HeadReply(302, "/otra") }
        assertEquals(IptvState.TOO_MANY_REDIRECTS, loop.state)
        assertEquals(IptvCheck.MAX_REDIRECTS, loop.hops)
        assertEquals(IptvState.NO_ANSWER, IptvCheck.run("http://ok.example/1.ts", false, resolve) { HeadReply(null) }.state)
    }

    @Test fun comprobacionConElDobleDeRed() = runBlocking {
        IptvNet.fakeHead = { u -> if (u.endsWith("/a")) HeadReply(302, "https://cdn.example/b") else HeadReply(200) }
        val r = IptvCheck.run("https://ok.example/a", false, resolve = { listOf("93.184.216.34") })
        assertEquals(IptvState.OK, r.state)
        assertEquals(listOf("https://ok.example/a", "https://cdn.example/b"), IptvNet.asked)
    }

    // ───────────── Catalán y gallego ─────────────

    @Test fun rutasDeApertiumYMotor() {
        assertTrue(Languages.all.any { it.first == "ca" } && Languages.all.any { it.first == "gl" })
        assertEquals(listOf("spa" to "cat"), Apertium.route("es", "ca"))
        assertEquals(listOf("cat" to "spa", "spa" to "glg"), Apertium.route("ca", "gl"))
        assertNull(Apertium.route("fr", "gl"))
        assertNull(Apertium.route("de", "ca"))
        assertNull(Apertium.route("ca", "ca"))
        assertEquals(TranslateEngine.APPLE, TranslateRoute.engineFor("es", "en", false, emptyList()))
        assertEquals(TranslateEngine.NONE, TranslateRoute.engineFor("es", "ca", false, emptyList()))
        assertEquals(TranslateEngine.ONLINE, TranslateRoute.engineFor("es", "ca", true, emptyList()))
        assertEquals(TranslateEngine.NONE, TranslateRoute.engineFor(null, "ca", true, emptyList()))
        assertEquals(TranslateEngine.EXTRA, TranslateRoute.engineFor("es", "gl", false, listOf("es", "gl")))
        assertContains(TranslateRoute.why("es", "ca", false).orEmpty(), "Activa")
        assertContains(TranslateRoute.why(null, "ca", true).orEmpty(), "origen")
        assertNull(TranslateRoute.why("es", "ca", true))
    }

    @Test fun apertiumLeeYEnviaSoloElTexto() {
        assertEquals("langpair=spa%7Ccat&markUnknown=no&q=Hola%20mundo", Apertium.body("Hola mundo", "spa" to "cat").replace("+", "%20"))
        assertEquals("Hola món" to null, Apertium.parse(200, """{"responseData":{"translatedText":"Hola món"},"responseStatus":200}"""))
        assertContains(Apertium.parse(400, """{"status":"error","code":400,"explanation":"That pair is not installed"}""").second.orEmpty(), "not installed")
        assertContains(Apertium.parse(0, null).second.orEmpty(), "Sin conexión")
        val sent = mutableListOf<Pair<String, String>>()
        Http.handler = { method, url, _, body ->
            sent += url to body!!.decodeToString()
            val out = if (body.decodeToString().contains("cat%7Cspa")) "Hola, que tal" else "Ola, que tal"
            200 to """{"responseData":{"translatedText":"$out"},"responseStatus":200}""".encodeToByteArray()
        }
        var result: String? = null
        Apertium.translate("Hola, què tal?", "ca", "gl") { r, _ -> result = r }
        assertEquals("Ola, que tal", result)
        assertEquals(2, sent.size, "pasando por el español")
        assertTrue(sent.all { it.first == Apertium.URL && !it.first.contains("q=") }, "el texto va en el cuerpo, no en la dirección")
        var err: String? = null
        Apertium.translate("x".repeat(Apertium.MAX_CHARS + 1), "es", "ca") { _, e -> err = e }
        assertContains(err.orEmpty(), "Demasiado")
    }

    // ───────────── Enlaces ─────────────

    @Test fun enlacesDeBuscarCapturasYVersiones() {
        assertEquals(Incoming.Open(IncomingLinks.OPEN_SEARCH, "nómina julio"), IncomingLinks.parse("allthis://buscar?q=n%C3%B3mina%20julio"))
        assertEquals(Incoming.Open(ShotInbox.NODE, "nuevas"), IncomingLinks.parse("allthis://capturas?nuevas=1"))
        assertEquals(Incoming.Open(ShotInbox.NODE), IncomingLinks.parse("allthis://capturas"))
        assertEquals(Incoming.Open(IncomingLinks.OPEN_VERSIONS), IncomingLinks.parse("allthis://versiones"))
    }

    @Test fun camposNuevosConValorPorDefecto() {
        val d = com.allthis.ios.data.AppData()
        assertEquals("", d.aiModelId); assertTrue(d.aiEnabled); assertFalse(d.shotsAutoCheck)
        assertEquals(0, d.shotsSince); assertTrue(d.shotsSeen.isEmpty()); assertFalse(d.translateOnline)
    }
}
