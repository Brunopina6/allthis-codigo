package com.allthis.ios

import com.allthis.ios.data.AddrClass
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupMerge
import com.allthis.ios.data.BgEntry
import com.allthis.ios.data.BgEvent
import com.allthis.ios.data.BgHandler
import com.allthis.ios.data.BgQueue
import com.allthis.ios.data.BgState
import com.allthis.ios.data.BgTransfer
import com.allthis.ios.data.DiskSpace
import com.allthis.ios.data.Digests
import com.allthis.ios.data.DownloadJob
import com.allthis.ios.data.DownloadQueue
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.HeadReply
import com.allthis.ios.data.IptvCheck
import com.allthis.ios.data.IptvState
import com.allthis.ios.data.LlmCatalog
import com.allthis.ios.data.LlmFile
import com.allthis.ios.data.LlmPhase
import com.allthis.ios.data.LlmSpec
import com.allthis.ios.data.LlmStatus
import com.allthis.ios.data.LocalAiModel
import com.allthis.ios.data.LocalLlmBridge
import com.allthis.ios.data.Net
import com.allthis.ios.data.NetLink
import com.allthis.ios.data.PhotoCategory
import com.allthis.ios.data.PhotoCleanResult
import com.allthis.ios.data.PhotoMeta
import com.allthis.ios.data.PhotoSweep
import com.allthis.ios.data.ShotInbox
import com.allthis.ios.data.Store
import com.allthis.ios.data.ToolsHooks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import javax.swing.SwingUtilities
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Revisión del plan 3.7 (Herramientas, 10-dic) por dos revisores: cada prueba falla con el código de antes y pasa con el arreglo.
 */
class RevisionPlanHerramientasTest {
    private lateinit var dir: File
    private val roomy = DiskSpace(64_000_000_000, 20_000_000_000, null)

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val config = """{"model_type":"qwen3"}""".encodeToByteArray()
    private val weights = ByteArray(200_000) { (it * 7 % 251).toByte() }
    private val small = LlmSpec("prueba", "Modelo de prueba", "prueba/modelo", "abc123", "Apache 2.0",
        listOf(LlmFile("config.json", config.size.toLong(), sha(config)), LlmFile("model.safetensors", weights.size.toLong(), sha(weights))))

    @Before fun limpio() {
        dir = kotlin.io.path.createTempDirectory("allthis-ios-rev-herr").toFile()
        System.setProperty("allthis.ios.dir", dir.path)
        BgTransfer.reset(); BgQueue.reset(); DownloadQueue.reset()
        Net.fake = null
        LocalLlmBridge.engine = null; LocalLlmBridge.memory = null
        LocalAiModel.reset(small)
    }

    @After fun fin() {
        BgTransfer.reset(); BgQueue.reset(); DownloadQueue.reset()
        Net.fake = null
        LocalLlmBridge.engine = null
        LocalAiModel.reset()
    }

    private fun until(what: String, ms: Long = 10_000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "No se cumplió a tiempo: $what" }
            SwingUtilities.invokeAndWait {}
            Thread.sleep(10)
        }
    }

    private fun onMain(f: () -> Unit) = SwingUtilities.invokeAndWait(f)

    // ───────── Descargas en segundo plano ─────────

    /** Revisor 1: una terminada con la app abierta se volvía a entregar en el siguiente restore() (al volver a primer plano). */
    @Test fun unaTerminadaSeEntregaUnaSolaVezAunqueSeVuelvaALaApp() {
        BgTransfer.enabled = true
        val calls = mutableListOf<String>()
        BgQueue.register("prueba", object : BgHandler {
            override fun onProgress(e: BgEntry, received: Long, total: Long) = Unit
            override fun onDone(e: BgEntry, path: String?, error: String?) { calls += e.id } // aún sin forget(): «comprobando la huella»
        })
        onMain { BgQueue.enqueue(listOf(BgEntry("x1", "prueba", "https://x/1", "prueba/x1.part", 100))) }
        onMain { BgTransfer.complete("x1", ByteArray(10)) }
        onMain { BgQueue.restore(); BgQueue.restore() }
        assertEquals(listOf("x1"), calls, "entregada una sola vez")
        // Si se vuelve a pedir (fallo de huella → reintento), su nueva terminación sí se entrega.
        onMain { BgQueue.forget("x1"); BgQueue.enqueue(listOf(BgEntry("x1", "prueba", "https://x/1", "prueba/x1.part", 100))) }
        onMain { BgTransfer.complete("x1", ByteArray(10)) }
        assertEquals(listOf("x1", "x1"), calls)
    }

    /** El caso real del revisor: File Finder termina, se vuelve a la app mientras se calcula el SHA-256 y el job acababa en «fallo». */
    @Test fun fileFinderNoSeComprueba2VecesAlVolver() {
        BgTransfer.enabled = true
        val store = Store()
        val b = ByteArray(4000) { (it % 13).toByte() }
        val asset = GitHub.Asset("app.zip", b.size.toLong(), 0, "https://github.com/u/r/releases/download/v1/app.zip", "")
        onMain { DownloadQueue.enqueue(store, "u/r", "v1", asset, Digests.sha256(b)) }
        val id = DownloadQueue.jobs.single().id
        // En el mismo turno del hilo principal: termina (empieza la huella en segundo plano) y la app vuelve a primer plano.
        onMain { BgTransfer.complete(id, b); BgQueue.restore() }
        until("guardada") { DownloadQueue.jobs.single().finished && BgQueue.entries("finder").isEmpty() }
        Thread.sleep(200); onMain { }
        assertEquals(DownloadJob.State.DONE, DownloadQueue.jobs.single().state, DownloadQueue.jobs.single().message)
        assertEquals(listOf("Descargas/app.zip"), store.data.value.finderDownloads.map { it.path })
    }

    /**
     * Revisores 1 y 2: con la app cerrada terminan los dos archivos del modelo; al abrir se entregan a la vez y el primero que acababa
     * de comprobarse daba la descarga por cancelada mientras el otro aún se comprobaba. Además la prueba de antes no cubría la rama
     * «se entregan las terminadas» de restore().
     */
    @Test fun alAbrirSeEntreganVariasTerminadasYNoSeDaPorCancelada() {
        BgTransfer.enabled = true
        LocalLlmBridge.engine = FakeLlm()
        onMain { LocalAiModel.download(roomy, wifiOnly = false, link = NetLink.UNMETERED) }
        // iOS cierra AllThis y la despierta en segundo plano sin pantalla: nadie registrado, solo se apunta en la cola guardada.
        BgQueue.reset(); LocalAiModel.reset(small)
        BgTransfer.listener = { ev: BgEvent -> BgQueue.onEvent(ev) }
        onMain { BgTransfer.complete("ia-prueba-config.json", config); BgTransfer.complete("ia-prueba-model.safetensors", weights) }
        assertEquals(listOf(BgState.DONE, BgState.DONE), BgQueue.entries("ia").map { it.state })
        // «Nuevo proceso» con la pantalla: se lee la cola del disco, iOS no tiene ninguna viva.
        BgQueue.reset(); LocalAiModel.reset(small); BgTransfer.aliveIds = emptyList()
        val seen = Collections.synchronizedList(mutableListOf<LlmStatus>())
        val watch = CoroutineScope(Dispatchers.Unconfined)
        LocalAiModel.status.onEach { seen += it }.launchIn(watch)
        try {
            // Se retiene el hilo principal hasta que las dos comprobaciones han terminado: sus resultados se atienden seguidos.
            onMain { LocalAiModel.restore(); BgQueue.restore(); Thread.sleep(400) }
            until("modelo listo") { LocalAiModel.status.value.installed && LocalAiModel.status.value.phase == LlmPhase.IDLE }
        } finally { watch.cancel() }
        assertTrue(BgTransfer.started.isEmpty(), "no se vuelve a bajar nada")
        assertFalse(seen.any { it.phase == LlmPhase.IDLE && !it.installed && it.message.orEmpty().contains("cancelada") },
            "no se da por cancelada mientras otro archivo se comprueba: " + seen.map { it.phase to it.message })
        assertTrue(LocalAiModel.installed())
        assertTrue(BgQueue.entries().isEmpty())
    }

    /** Revisor 2: en un arranque en frío lo restaurado iba antes que el modelo guardado y la tarjeta salía «sin descargar». */
    @Test fun arranqueEnFrioConElModeloGrandeDescargandoseEnSegundoPlano() {
        val big = LlmCatalog.qwen3_17
        BgTransfer.enabled = true
        LocalLlmBridge.engine = FakeLlm()
        onMain {
            BgQueue.enqueue(big.files.take(2).map { f ->
                BgEntry("ia-${big.id}-${f.name}", "ia", big.url(f), "ia/${big.id}/${f.name}.part", f.size + 1_000_000)
            })
        }
        // Nuevo proceso: iOS sigue con las dos descargas; el modelo en memoria es el de fábrica (el ligero).
        BgQueue.reset(); LocalAiModel.reset(LlmCatalog.qwen3)
        val store = Store().apply { update { it.copy(aiModelId = big.id) } }
        onMain { ToolsHooks.restoreDownloads(store) }
        assertEquals(big.id, LocalAiModel.status.value.specId)
        assertEquals(LlmPhase.DOWNLOADING, LocalAiModel.status.value.phase, "se ve que se está descargando (con «Cancelar»)")
        assertTrue(LocalAiModel.status.value.background)
        // Y si el modelo se aplica después (configure desde el LaunchedEffect), también.
        BgQueue.reset(); LocalAiModel.reset(LlmCatalog.qwen3)
        onMain { LocalAiModel.restore(); LocalAiModel.configure(big.id, true) }
        assertEquals(LlmPhase.DOWNLOADING, LocalAiModel.status.value.phase)
        assertEquals(big.id, LocalAiModel.status.value.specId)
    }

    // ───────── Versiones de File Finder ─────────

    /** Revisor 2: FinderUpdates.check corría en Dispatchers.Default y Store.update no está sincronizado con el hilo principal. */
    @Test fun versionesSeCompruebanEnElHiloPrincipal() {
        val store = Store()
        store.update { it.copy(finderFavs = listOf("u/r"), finderNotify = true) }
        val onMainThread = Collections.synchronizedList(mutableListOf<Boolean>())
        Net.fake = { onMainThread += SwingUtilities.isEventDispatchThread(); """[{"tag_name":"v1.0","name":"","published_at":"2026-12-01","prerelease":false,"draft":false,"assets":[]}]""" }
        com.allthis.ios.data.BackupDisk.reset()
        ToolsHooks.checkVersionsNow(store)
        until("comprobada") { store.data.value.finderSeen["u/r"] == "v1.0" && com.allthis.ios.data.ExtraTime.open == 0 }
        assertEquals(listOf(true), onMainThread, "la consulta y las escrituras en Store van por el hilo principal")
        assertEquals(1, com.allthis.ios.data.ExtraTime.total, "con un rato de iOS por si se sale de la app (plan 3.7)")
    }

    // ───────── Copia de seguridad ─────────

    @Test fun copiaRecortaCapturasVistasYNoTraeElModeloDeIa() {
        val mine = List(300) { "aqui-$it" }
        val merged = BackupMerge.fill(AppData(shotsSeen = mine), AppData(shotsSeen = List(300) { "otro-$it" }, aiModelId = LlmCatalog.qwen3_17.id)).data
        assertEquals(ShotInbox.MAX_SEEN, merged.shotsSeen.size)
        assertEquals(mine, merged.shotsSeen, "se quedan las de esta fototeca")
        assertEquals("", merged.aiModelId, "el modelo depende de la memoria de cada iPhone")
        // En un iPhone recién instalado sí se traen las vistas (misma fototeca tras reinstalar).
        assertEquals(listOf("a"), BackupMerge.fill(AppData(), AppData(shotsSeen = listOf("a"))).data.shotsSeen)
    }

    // ───────── Ráfagas ─────────

    /** Revisores 1 y 2: con varias elegidas por la persona, se proponía borrar una de ellas (y la representativa). */
    @Test fun rafagaConVariasElegidasNoMarcaNingunaElegida() {
        val t = 1_765_000_000_000L
        fun p(id: String, i: Int) = PhotoMeta(id, created = t + i, width = 4032, height = 3024, bytes = 3_000_000, burstId = "B")
        val list = listOf(
            p("rep", 0).copy(burstRepresentative = true, burstPick = true),
            p("fav1", 1).copy(burstUserPick = true, burstPick = true),
            p("fav2", 2).copy(burstUserPick = true, burstPick = true),
        ) + (3..19).map { p("d$it", it) }
        val g = PhotoSweep.bursts(list).single()
        assertEquals(20, g.ids.size)
        assertEquals("fav1", g.keep, "se conserva la primera que elegiste")
        assertEquals(listOf("fav2"), g.spare)
        val sel = PhotoSweep.defaultSelection(PhotoCleanResult(listOf(g), 20))
        assertFalse("fav2" in sel, "tu otra elegida no se marca")
        assertTrue("rep" in sel && (3..19).all { "d$it" in sel }, "las descartables y la representativa sí")
        assertEquals(18L * 3_000_000, g.bytes)
        // Sin elegidas por la persona: se conserva la que representa la ráfaga en Fotos.
        val plain = PhotoSweep.bursts(listOf(p("a", 0), p("b", 1).copy(burstRepresentative = true), p("c", 2).copy(burstPick = true))).single()
        assertEquals("b", plain.keep)
        assertEquals(PhotoCategory.BURST, plain.category)
    }

    // ───────── IPTV ─────────

    /** Revisor 2: una IP escrita en la URL o en Location se juzgaba con NetPolicy (sin 198.18/15, documentación ni NAT64). */
    @Test fun ipEscritaEnLaRedireccionPasaLasMismasReglas() = runBlocking {
        val resolve: suspend (String) -> List<String>? = { listOf("93.184.216.34") }
        for (loc in listOf("http://[64:ff9b::c0a8:0101]/", "http://198.18.0.10/", "http://[::192.168.1.1]/", "http://203.0.113.5/")) {
            val asked = mutableListOf<String>()
            val r = IptvCheck.run("http://canal.example/1.ts", false, resolve) { u -> asked += u; if (u.contains("canal")) HeadReply(302, loc) else HeadReply(200) }
            assertEquals(IptvState.BLOCKED, r.state, loc)
            assertEquals(listOf("http://canal.example/1.ts"), asked, "$loc nunca se pide")
        }
        assertEquals(IptvState.BLOCKED, IptvState.precheck("http://[64:ff9b::a00:1]/x", false))
        assertEquals(IptvState.BLOCKED, IptvState.precheck("http://192.0.2.1/x", true), "documentación: nunca")
        assertEquals(null, IptvState.precheck("http://[64:ff9b::a00:1]/x", true), "equipo de mi red (10.0.0.1 por NAT64): se deja")
        assertEquals(null, IptvState.precheck("http://8.8.8.8/x", false))
        assertEquals(AddrClass.PRIVATE, com.allthis.ios.data.IptvGuard.classify("64:ff9b::c0a8:0101"))
    }
}
