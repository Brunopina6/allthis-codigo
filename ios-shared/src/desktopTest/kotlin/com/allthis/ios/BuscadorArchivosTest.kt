package com.allthis.ios

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.allthis.ios.data.FileKinds
import com.allthis.ios.data.FinderDedupe
import com.allthis.ios.data.FinderFileFavs
import com.allthis.ios.data.FinderFileSearch
import com.allthis.ios.data.FinderFilter
import com.allthis.ios.data.FinderGrouping
import com.allthis.ios.data.FinderHttp
import com.allthis.ios.data.FinderMatch
import com.allthis.ios.data.FinderSortKey
import com.allthis.ios.data.FinderSorter
import com.allthis.ios.data.FinderSource
import com.allthis.ios.data.FinderTerms
import com.allthis.ios.data.FoundFile
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.Http
import com.allthis.ios.data.HttpReply
import com.allthis.ios.data.LinkCheck
import com.allthis.ios.data.LinkReport
import com.allthis.ios.data.Links
import com.allthis.ios.data.Net
import com.allthis.ios.data.Store
import com.allthis.ios.data.VersionDetector
import com.allthis.ios.ui.FileSearchState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** File Finder en varios sitios (16-dic, 0.16.0). Las respuestas imitan el formato real de cada API, visto el 16-dic. */
class BuscadorArchivosTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-finder").toFile().path)
        FinderHttp.retryMs = 1; Links.opened = null; Http.log.clear()
    }

    @After fun recoge() { Http.handler = null; Http.fullHandler = null; Net.fake = null; FinderHttp.retryMs = 1_500 }

    private fun t(q: String) = FinderTerms.parse(q).let { it.words to it.exts }
    private fun file(name: String, project: String = "videolan/vlc", source: FinderSource = FinderSource.GITHUB, size: Long = 10, digest: String = "", title: String = "", url: String = "https://x/$source/$project/$name") =
        FoundFile(name, FileKinds.of(name), size, VersionDetector.forAsset("", name), "", title, false, "", project, "https://p", url, 0, digest, source)
    private fun names(q: String, vararg f: FoundFile, mode: FinderMatch = FinderMatch.ALL_WORDS) =
        FinderSorter.apply(q, mode, FinderFilter(), FinderSortKey.RELEVANCE, false, f.toList()).map { it.file.name }

    // ── Lo que se escribe ──

    @Test fun separaPalabrasYExtensiones() {
        assertEquals(listOf("vlc") to listOf("apk"), t("vlc apk"))
        assertEquals(listOf("vlc") to listOf("apk"), t("VLC .APK"))
        assertEquals(listOf("manual") to listOf("pdf"), t("manual.pdf"))
        assertEquals(listOf("ubuntu") to listOf("iso"), t("*.iso ubuntu"))
        assertEquals(listOf("chopin") to listOf("pdf"), t("ext:pdf chopin"))
        assertEquals(listOf("gato") to listOf("jpg", "jpeg"), t("gato jpg"))
        assertEquals(listOf("reproductor", "musica") to listOf("apk"), t("descargar reproductor de música apk"))
        // Una extensión en medio o sola es una palabra: «pdf reader» busca lectores.
        assertEquals(listOf("pdf", "reader") to emptyList(), t("pdf reader"))
        assertEquals(listOf("pdf") to emptyList(), t("pdf"))
        assertEquals("pdf", FinderTerms.parse(".pdf").text)
        // Si todo son palabras vacías, se buscan tal cual. Y no se confunde una versión con una extensión.
        assertEquals(listOf("the", "of"), FinderTerms.parse("the of").words)
        assertEquals(emptyList(), FinderTerms.parse("app 1.2").exts)
        assertEquals("", FinderTerms.parse("  ").text)
    }

    /** El fallo que se veía: con la extensión escrita no salía nada, porque se buscaba dentro del nombre sin extensión. */
    @Test fun escribirLaExtensionYaNoVaciaElResultado() {
        val apk = file("VLC-Android-3.7.2.apk"); val exe = file("vlc-3.0.exe")
        FinderMatch.entries.forEach { m -> assertEquals(listOf("VLC-Android-3.7.2.apk"), names("vlc apk", apk, exe, mode = m), m.name) }
        assertEquals(2, names("vlc", apk, exe).size)
        assertTrue("apk" !in FinderFileSearch.reposUrl("vlc apk", 1), "la extensión no se manda a GitHub como palabra")
        assertTrue("apk" !in GitHub.searchUrl("vlc apk"))
        assertTrue("sort=stars" !in FinderFileSearch.reposUrl("vlc", 1))
    }

    @Test fun relevanciaYNombresPegados() {
        assertEquals("manual.pdf", names("manual.pdf", file("manual-de-uso-manual.pdf"), file("manual.pdf")).first())
        assertEquals(listOf("SmartTube_stable.apk"), names("smart tube", file("SmartTube_stable.apk", "a/b"), file("otra.apk", "a/b")))
        // El título de la ficha también cuenta («01.mp3» dentro de «Chopin: Nocturnes»).
        assertEquals(listOf("01.mp3"), names("chopin mp3", file("01.mp3", "x", FinderSource.ARCHIVE, title = "Chopin: Nocturnes")))
        // Un enlace enseña todos los archivos del proyecto.
        assertEquals(listOf("app.zip"), names("https://github.com/u/app", file("app.zip", "u/otro")))
    }

    @Test fun tiposNuevosSinConfundirSistemas() {
        assertEquals("Documento", FileKinds.of("pharmacy.pdf")); assertEquals("Imagen", FileKinds.of("macro.JPG")); assertEquals("Audio", FileKinds.of("window.mp3"))
        assertEquals("Disco", FileKinds.of("linux.iso")); assertEquals("Mac", FileKinds.of("app-mac.zip")); assertEquals("Firma", FileKinds.of("app.sha256")); assertEquals("Firma", FileKinds.of("checksums.txt"))
    }

    @Test fun cadaCancionEsUnaTarjeta() {
        val songs = listOf(file("01.mp3", "x", FinderSource.ARCHIVE), file("02.mp3", "x", FinderSource.ARCHIVE))
        assertEquals(2, FinderGrouping.group(songs).size)
    }

    // ── Duplicados ──

    @Test fun elMismoArchivoSaleUnaVezPeroNuncaJuntaHuellasDistintas() {
        val gh = file("app.zip", "a/app", size = 100)
        val gl = file("App.zip", "a/app", FinderSource.GITLAB, size = 100)
        val one = FinderDedupe.merge(listOf(gh, gl, gh))
        assertEquals(1, one.size); assertEquals(listOf("GitLab"), one.single().alsoIn)
        // Volver a juntar lo ya juntado (al cargar más) no repite ni pierde nada.
        assertEquals(one, FinderDedupe.merge(one + gl.copy(url = "https://otro")))
        assertEquals(2, FinderDedupe.merge(listOf(gh.copy(digest = "sha1:a"), gl.copy(digest = "sha1:b"))).size, "huellas distintas")
        assertEquals(2, FinderDedupe.merge(listOf(gh, file("app.zip", "b/fork", size = 100))).size, "mismo sitio y sin huella: puede ser otra cosa")
        assertEquals(2, FinderDedupe.merge(listOf(gh.copy(size = 0), gl.copy(size = 0))).size, "sin tamaño no se sabe")
        assertEquals(1, FinderDedupe.merge(listOf(gh.copy(digest = "sha1:A"), file("otro-nombre.zip", "b/x", FinderSource.ARCHIVE, 100, "sha1:a"))).size)
    }

    // ── Sitios ──

    private val fdroidApps = """{"apps":[{"name":"VLC","summary":"Player","url":"https://f-droid.org/en/packages/org.videolan.vlc"},{"name":"Malo","summary":"","url":"https://f-droid.org/en/packages/../../x y"}]}"""
    private val fdroidPkg = """{"packageName":"org.videolan.vlc","suggestedVersionCode":13070208,"packages":[{"versionName":"3.7.2","versionCode":13070208},{"versionName":"3.7.1","versionCode":13070108}]}"""
    private val archiveIds = """{"response":{"numFound":98,"start":0,"docs":[{"identifier":"musopen-chopin"}]}}"""
    private val archiveMeta = """{"files":[
        {"name":"CD 1/Nocturne op.9.mp3","source":"original","size":"2000","sha1":"abc","format":"VBR MP3"},
        {"name":"partitura.pdf","source":"original","size":"900","sha1":"def","format":"PDF"},
        {"name":"privado.mp3","source":"original","size":"1","private":"true"},
        {"name":"musopen-chopin_meta.xml","source":"original","format":"Metadata","size":"9"},
        {"name":"musopen-chopin_archive.torrent","source":"metadata","size":"9"}],
        "metadata":{"identifier":"musopen-chopin","title":["Chopin completo"],"licenseurl":"http://creativecommons.org/publicdomain/zero/1.0/","publicdate":"2015-01-29 21:57:07"}}"""
    private val commons = """{"batchcomplete":true,"continue":{"gsroffset":20,"continue":"gsroffset||"},"query":{"pages":[
        {"pageid":2,"title":"File:Chopin b.png","index":2,"imageinfo":[{"timestamp":"2017-11-20T14:14:47Z","size":5,"url":"https://upload.wikimedia.org/b.png","descriptionurl":"https://commons.wikimedia.org/wiki/File:b.png","sha1":"2"}]},
        {"pageid":1,"title":"File:Chopin photo.jpeg","index":1,"imageinfo":[{"timestamp":"2026-08-28T18:20:59Z","size":1453748,"url":"https://upload.wikimedia.org/a.jpeg?utm_source=x","descriptionurl":"https://commons.wikimedia.org/wiki/File:a.jpeg","sha1":"58","extmetadata":{"LicenseShortName":{"value":"Public domain"}}}]}]}}"""
    private val zenodo = """{"hits":{"total":13,"hits":[{"id":13235081,"metadata":{"title":"Chopin: a study","publication_date":"2024-03-01","license":{"id":"cc-by-4.0"},"access_right":"open"},
        "files":[{"key":"04 A B.pdf","size":802042,"checksum":"md5:49e1","links":{"self":"https://zenodo.org/api/records/13235081/files/04%20A%20B.pdf/content"}}]},
        {"id":7,"metadata":{"title":"Cerrado","access_right":"restricted"},"files":[{"key":"no.pdf","size":1,"links":{"self":"https://zenodo.org/x"}}]}]}}"""
    private val gitlabProjects = """[{"path_with_namespace":"videolan/vlc"}]"""
    private val gitlabReleases = """[{"name":"VLC 4","tag_name":"4.0","released_at":"2026-02-18T00:00:00.000Z","upcoming_release":false,"assets":{"links":[
        {"name":"Instalador para Windows","url":"https://get.videolan.org/vlc-4.0.exe","direct_asset_url":"https://get.videolan.org/vlc-4.0.exe"},
        {"name":"Notas","url":"https://videolan.org/news","direct_asset_url":"https://videolan.org/news"},
        {"name":"inseguro.exe","url":"http://x/inseguro.exe","direct_asset_url":"http://x/inseguro.exe"}]}}]"""
    private val ghRepos = """{"total_count":9,"items":[{"full_name":"a/vlc","description":"","stargazers_count":5,"language":"","pushed_at":"2026-12-01","html_url":"x","archived":false}]}"""
    private val ghReleases = """[{"tag_name":"v1.0","name":"1.0","published_at":"2026-12-01T09:00:00Z","prerelease":false,"draft":false,"html_url":"https://github.com/a/vlc","assets":[{"name":"vlc-1.0.apk","size":10,"download_count":3,"browser_download_url":"https://github.com/a/vlc/vlc-1.0.apk"}]}]"""

    private fun answer(url: String): String? = when {
        url.startsWith("https://api.github.com/search") -> ghRepos
        url.startsWith("https://api.github.com/repos") -> ghReleases
        url.startsWith("https://gitlab.com") -> if ("/releases" in url) gitlabReleases else gitlabProjects
        url.startsWith("https://search.f-droid.org") -> fdroidApps
        url.startsWith("https://f-droid.org/api") -> fdroidPkg
        url.startsWith("https://archive.org/advancedsearch") -> archiveIds
        url.startsWith("https://archive.org/metadata") -> archiveMeta
        url.startsWith("https://commons.wikimedia.org") -> commons
        url.startsWith("https://zenodo.org") -> zenodo
        else -> null
    }
    private fun serve(special: (String) -> HttpReply? = { null }) {
        Http.fullHandler = { method, url, headers, _ ->
            assertEquals("AllThis-iOS", headers["User-Agent"], "agente genérico, sin datos de la persona")
            special(url) ?: if (method == "GET") answer(url)?.let { HttpReply(200, it.encodeToByteArray()) } ?: HttpReply(404, null) else HttpReply(200, null, mapOf("content-length" to "10"))
        }
    }
    private fun ask(q: String, pages: Map<FinderSource, Int> = FinderFileSearch.targets(q, FinderSource.entries.toSet()).associateWith { 1 }) = runBlocking { FinderFileSearch.federated(q, pages) }

    @Test fun leeCadaSitioConSuFormato() {
        serve()
        val r = ask("chopin")
        assertEquals(emptyList(), r.errors)
        fun of(s: FinderSource) = r.files.filter { it.source == s }
        of(FinderSource.FDROID).single().let {
            assertEquals("https://f-droid.org/repo/org.videolan.vlc_13070208.apk", it.url); assertEquals("3.7.2", it.tag); assertEquals("VLC", it.releaseName)
        }
        val ia = of(FinderSource.ARCHIVE)
        assertEquals(listOf("Nocturne op.9.mp3", "partitura.pdf"), ia.map { it.name }, "sin lo privado ni las fichas internas")
        assertEquals("https://archive.org/download/musopen-chopin/CD%201/Nocturne%20op.9.mp3", ia[0].url)
        assertEquals("CC0 (dominio público)", ia[0].license); assertEquals("2015-01-29", ia[0].published); assertEquals("Chopin completo", ia[0].releaseName)
        assertFalse(ia[0].version.known, "«op.9» no es la versión 9")
        val cm = of(FinderSource.COMMONS)
        assertEquals(listOf("Chopin photo.jpeg", "Chopin b.png"), cm.map { it.name }, "en el orden de relevancia del sitio")
        assertEquals("https://upload.wikimedia.org/a.jpeg", cm[0].url); assertEquals("Public domain", cm[0].license)
        assertEquals(listOf("04 A B.pdf"), of(FinderSource.ZENODO).map { it.name }, "lo de acceso restringido no sale")
        assertEquals(listOf("vlc-4.0.exe"), of(FinderSource.GITLAB).map { it.name }, "sin enlaces a páginas ni http sin cifrar")
        // Cada sitio dice si tiene más; GitLab y F-Droid no.
        assertEquals(setOf(FinderSource.GITHUB, FinderSource.ARCHIVE, FinderSource.COMMONS, FinderSource.ZENODO), r.next.keys)
        assertTrue(r.next.values.all { it == 2 })
        assertTrue(Http.log.all { it.first == "GET" }, "buscar no descarga archivos")
        assertTrue(Http.log.none { "/download/" in it.second || "/repo/" in it.second || "upload.wikimedia" in it.second })
    }

    @Test fun sinLicenciaDeclaradaNoSaleNadaDeInternetArchive() {
        serve { url -> if (url.startsWith("https://archive.org/metadata")) HttpReply(200, archiveMeta.replace(Regex("\"licenseurl\":\"[^\"]*\","), "").encodeToByteArray()) else null }
        assertTrue(ask("chopin", mapOf(FinderSource.ARCHIVE to 1)).files.isEmpty())
    }

    @Test fun preguntaSoloDondeTieneSentido() {
        assertEquals(FinderSource.entries.toSet() - FinderSource.COMMONS, FinderFileSearch.targets("vlc apk", FinderSource.entries.toSet()))
        assertTrue(FinderSource.FDROID !in FinderFileSearch.targets("chopin pdf", FinderSource.entries.toSet()))
        assertEquals(setOf(FinderSource.GITHUB), FinderFileSearch.targets("u/app", setOf(FinderSource.ZENODO)))
        assertTrue(FinderFileSearch.targets("  ", FinderSource.entries.toSet()).isEmpty())
        serve()
        val r = ask("chopin pdf")
        assertTrue(r.files.filter { it.source != FinderSource.GITHUB && it.source != FinderSource.GITLAB }.all { it.name.endsWith(".pdf") })
        assertTrue(Http.log.any { "filemime" in it.second && "application%2Fpdf" in it.second }); assertTrue(Http.log.any { "file_type=pdf" in it.second })
    }

    @Test fun unSitioCaidoNoTumbaALosDemasYSeReintentaSoloEl() {
        val asked = mutableListOf<String>()
        var down = true
        serve { url -> asked += url; if (down && url.startsWith("https://zenodo.org")) HttpReply(503, null) else null }
        val r = ask("chopin")
        assertEquals(listOf("Zenodo está saturado o en mantenimiento."), r.errors)
        assertEquals(mapOf(FinderSource.ZENODO to 1), r.failed)
        assertEquals(2, asked.count { it.startsWith("https://zenodo.org") }, "un solo reintento automático")
        assertTrue(r.files.any { it.source == FinderSource.COMMONS })
        down = false; asked.clear()
        val again = ask("chopin", r.failed)
        assertTrue(asked.all { it.startsWith("https://zenodo.org") }); assertEquals(1, again.files.size); assertTrue(again.failed.isEmpty())
    }

    @Test fun explicaElLimiteYNoInsiste() {
        val asked = mutableListOf<String>()
        val reset = Store.now() / 1000 + 600
        serve { url -> asked += url; if (url.startsWith("https://api.github.com/repos")) HttpReply(403, null, mapOf("x-ratelimit-remaining" to "0", "x-ratelimit-reset" to "$reset")) else null }
        val r = ask("u/app")
        assertTrue(r.errors.single().startsWith("GitHub ha llegado a su límite de búsquedas sin cuenta. Prueba dentro de "), r.errors.toString())
        assertEquals(1, asked.size)
        assertTrue(FinderHttp.problem("X", HttpReply(429, null, mapOf("retry-after" to "90"))).endsWith("dentro de 2 min."))
        assertEquals("X no responde. Comprueba la conexión.", FinderHttp.problem("X", HttpReply(0, null)))
        assertEquals("X no permite esta búsqueda ahora.", FinderHttp.problem("X", HttpReply(403, null)))
    }

    @Test fun respuestasRotasSeDicenSinInventar() {
        listOf("<html>no</html>", "[]", "{}", "null", """{"error":{"code":"cirrussearch-too-busy-error"}}""").forEach { bad ->
            Http.fullHandler = { _, _, _, _ -> HttpReply(200, bad.encodeToByteArray()) }
            val r = ask("chopin")
            assertTrue(r.files.isEmpty(), bad)
            if (bad.startsWith("<")) assertEquals(FinderSource.entries.toSet(), r.failed.keys)
        }
        Http.fullHandler = { _, _, _, _ -> HttpReply(200, """{"error":{"code":"x"}}""".encodeToByteArray()) }
        assertEquals("Wikimedia Commons está saturado ahora mismo.", ask("chopin", mapOf(FinderSource.COMMONS to 1)).errors.single())
    }

    // ── Enlaces ──

    @Test fun compruebaEnlacesSinDescargar() = runBlocking {
        fun s(code: Int, type: String = "application/octet-stream", name: String = "a.apk") = LinkCheck.report(name, code, mapOf("content-type" to type, "content-length" to "2048")).state
        assertEquals(LinkReport.State.OK, s(200)); assertEquals(LinkReport.State.GONE, s(404)); assertEquals(LinkReport.State.PAGE, s(200, "text/html; charset=utf-8"))
        assertEquals(LinkReport.State.OK, s(200, "text/html", "guia.html")); assertEquals(LinkReport.State.DENIED, s(403)); assertEquals(LinkReport.State.BUSY, s(503))
        assertEquals(LinkReport.State.OFFLINE, s(0)); assertEquals(LinkReport.State.UNKNOWN, s(405))
        serve()
        assertEquals(LinkReport(LinkReport.State.OK, 10), LinkCheck.check(file("a.apk")))
        assertEquals(LinkReport.State.UNKNOWN, LinkCheck.check(file("a.apk", url = "http://x/a.apk")).state)
        assertEquals(listOf("HEAD"), Http.log.map { it.first })
    }

    @Test fun favoritoDeOtroSitioRecuerdaSuPaginaYLosAntiguosSonDeGitHub() {
        val a = GitHub.Asset("x.pdf", 1, 0, "https://zenodo.org/x")
        val f = FinderFileFavs.toggle(emptyList(), "Zenodo 1", "", a, 5, FinderSource.ZENODO, "https://zenodo.org/records/1").single()
        assertEquals(FinderSource.ZENODO, f.from); assertEquals("https://zenodo.org/records/1", f.page)
        assertEquals(FinderSource.GITHUB, FinderFileFavs.toggle(emptyList(), "u/a", "v1", a, 5).single().from)
        assertNull(FinderSource.of("RARO")); assertEquals(FinderSource.entries.toSet(), FinderFilter(sources = listOf("RARO")).chosenSources)
    }

    // ── Pantalla ──

    @Test fun pantallaBuscaCompruebaReintentaYCargaMas() {
        var down = true
        serve { url -> if (down && url.startsWith("https://zenodo.org")) HttpReply(500, null) else null }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Finder) }
        fun to(tag: String) = rule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasTestTag(tag))
        rule.onNodeWithTag("buscar-archivos").performTextInput("chopin")
        rule.onNodeWithTag("buscar-archivos-boton").performClick()
        rule.waitUntil(10_000) { store.data.value.finderHistory == listOf("chopin") }
        to("total-archivos")
        rule.onNodeWithTag("total-archivos").assertTextContains("4 archivos")
        rule.onNodeWithTag("reparto-archivos").assertTextContains("Internet Archive 2 · Wikimedia Commons 2")
        to("comprobar-enlaces"); rule.onNodeWithTag("comprobar-enlaces").performClick()
        rule.waitUntil(5_000) { Http.log.count { it.first == "HEAD" } == 4 }
        down = false
        to("reintentar-archivos"); rule.onNodeWithTag("reintentar-archivos").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("errores-archivos").fetchSemanticsNodes().isEmpty() }
        to("total-archivos"); rule.onNodeWithTag("total-archivos").assertTextContains("5 archivos")
        Http.log.clear()
        to("cargar-mas"); rule.onNodeWithTag("cargar-mas").performClick()
        rule.waitUntil(10_000) { Http.log.any { "gsroffset=20" in it.second } && Http.log.any { "zenodo" in it.second && "page=2" in it.second } }
        rule.waitForIdle()
        to("total-archivos"); rule.onNodeWithTag("total-archivos").assertTextContains("5 archivos") // la página 2 trae lo mismo: sin repetir
    }

    /** El aviso y su resultado cambian a la vez: mientras se reintenta, el fallo sigue a la vista (antes se borraba al pulsar, con los resultados viejos). */
    @Test fun alReintentarElErrorSigueHastaQueElSitioContesta() {
        val s = FileSearchState(); val store = Store(); var down = true
        val seen = mutableListOf<Triple<Boolean, List<String>, Int>>()
        serve { url -> if (!url.startsWith("https://zenodo.org")) null else if (down) HttpReply(500, null) else { seen += Triple(s.searching, s.errors, s.raw.size); null } }
        s.query = "chopin"; runBlocking { s.run(store, this) }
        val before = s.errors
        assertEquals(1, before.size); assertEquals(mapOf(FinderSource.ZENODO to 1), s.failed)
        val size = s.raw.size
        // Si vuelve a fallar, se dice una vez, no dos.
        runBlocking { s.retry(this) }
        assertEquals(before, s.errors); assertEquals(size, s.raw.size)
        down = false
        runBlocking { s.retry(this) }
        assertEquals(listOf(Triple(true, before, size)), seen)
        assertTrue(s.errors.isEmpty()); assertTrue(s.failed.isEmpty()); assertEquals(size + 1, s.raw.size); assertEquals(2, s.next[FinderSource.ZENODO])
    }

    @Test fun cancelarUnReintentoNoPierdeElSitio() {
        val s = FileSearchState(); val store = Store(); var cancel = false
        serve { url -> if (url.startsWith("https://zenodo.org")) { if (cancel) { FinderHttp.retryMs = 60_000; s.cancel() }; HttpReply(500, null) } else null }
        s.query = "chopin"; runBlocking { s.run(store, this) }
        val before = s.errors
        cancel = true
        runBlocking { s.retry(this) }
        assertTrue(s.cancelled); assertFalse(s.searching)
        assertEquals(before, s.errors); assertEquals(mapOf(FinderSource.ZENODO to 1), s.failed, "se puede volver a reintentar")
    }

    @Test fun cancelarCargarMasNoSaltaLaPaginaDeQuienNoContesto() {
        val s = FileSearchState(); val store = Store(); var cancel = false
        serve { url -> if (cancel && url.startsWith("https://zenodo.org")) { FinderHttp.retryMs = 60_000; s.cancel(); HttpReply(500, null) } else null }
        s.query = "chopin"; runBlocking { s.run(store, this) }
        assertEquals(2, s.next[FinderSource.ZENODO])
        val size = s.raw.size
        cancel = true
        runBlocking { s.run(store, this, more = true) }
        assertTrue(s.cancelled); assertEquals(2, s.next[FinderSource.ZENODO], "«Cargar más» vuelve a pedir la misma página"); assertEquals(size, s.raw.size)
    }

    /** Con Internet de verdad. Solo si se pide (ALLTHIS_RED=1): la batería normal no depende de la red. */
    @Test fun redReal() {
        Assume.assumeTrue(System.getenv("ALLTHIS_RED") == "1")
        FinderHttp.retryMs = 1_500
        val client = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build()
        Http.fullHandler = { m, url, h, _ ->
            runCatching {
                val q = java.net.http.HttpRequest.newBuilder(java.net.URI(url)).timeout(java.time.Duration.ofSeconds(20)).method(m, java.net.http.HttpRequest.BodyPublishers.noBody())
                h.forEach { (k, v) -> q.header(k, v) }
                val r = client.send(q.build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray())
                HttpReply(r.statusCode(), r.body(), r.headers().map().map { it.key.lowercase() to it.value.first() }.toMap())
            }.getOrElse { HttpReply(0, null) }
        }
        val out = StringBuilder()
        val checked = mutableListOf<LinkReport>()
        // Qué tiene que salir, sin depender de números que cambian cada día: algo del tipo pedido y con el nombre buscado.
        listOf("vlc apk" to "apk", "smarttube" to null, "chopin pdf" to "pdf", "ubuntu iso" to "iso", "gato jpg" to "jpg", "notepad++ exe" to "exe").forEach { (q, ext) ->
            val r = ask(q)
            val shown = FinderSorter.apply(q, FinderMatch.ALL_WORDS, FinderFilter(), FinderSortKey.RELEVANCE, false, FinderDedupe.merge(r.files)).map { it.file }
            out.append("== $q: ${r.files.size} leídos, ${shown.size} coinciden; ${shown.groupingBy { it.source.label }.eachCount()}; errores ${r.errors}\n")
            shown.take(4).forEach { f -> out.append("   ${f.source.label} | ${f.releaseName.take(40)} | ${f.name.take(60)} | ${runBlocking { LinkCheck.check(f) }.also { checked += it }.text}\n") }
            assertTrue(shown.isNotEmpty(), "«$q» no encuentra nada. $out")
            assertTrue(shown.all { it.url.startsWith("https://") }, "«$q» da un enlace sin cifrar. $out")
            if (ext != null) assertTrue(shown.all { it.name.lowercase().substringAfterLast('.') in setOf(ext, if (ext == "jpg") "jpeg" else ext) }, "«$q» da otros tipos. $out")
            if (q == "vlc apk") assertTrue(shown.any { it.source == FinderSource.FDROID && "vlc" in (it.name + it.releaseName + it.url).lowercase() }, "VLC no sale en F-Droid. $out")
        }
        assertTrue(checked.count { it.state == LinkReport.State.OK } * 2 > checked.size, "Más de la mitad de los enlaces no responde. $out")
        val file = System.getenv("ALLTHIS_RED_SALIDA")?.takeIf { it.isNotBlank() }?.let { java.io.File(it) } ?: java.io.File.createTempFile("allthis-red-", ".txt")
        file.writeText(out.toString())
        println("Resultado de la red: ${file.path}")
    }
}
