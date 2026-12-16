package com.allthis.ios

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextContains
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.GitHub
import com.allthis.ios.data.Links
import com.allthis.ios.data.M3u
import com.allthis.ios.data.Net
import com.allthis.ios.data.Secrets
import com.allthis.ios.data.Store
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** File Finder (GitHub) e IPTV Analyzer. */
class OnlineTest {
    @get:Rule val rule = createComposeRule()

    @Before fun limpio() {
        System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-online").toFile().path)
        Net.fake = null; Net.fakeProbe = null; Links.opened = null; BackupFiles.toPick = null; BackupFiles.lastShared = null
        com.allthis.ios.data.NetProbe.fakeResolve = null
        com.allthis.ios.data.NetPath.link = com.allthis.ios.data.NetLink.UNKNOWN
    }

    private val search = """{"total_count":1,"items":[{"full_name":"localsend/localsend","description":"Comparte archivos","stargazers_count":60000,"language":"Dart","pushed_at":"2026-12-01T10:00:00Z","html_url":"https://github.com/localsend/localsend","archived":false}]}"""
    private val releases = """[{"tag_name":"v1.17.0","name":"v1.17.0","published_at":"2026-11-30T09:00:00Z","prerelease":false,"draft":false,"html_url":"x",
        "assets":[{"name":"LocalSend-1.17.0.apk","size":31457280,"download_count":1000,"browser_download_url":"https://github.com/localsend/localsend/releases/download/v1.17.0/LocalSend-1.17.0.apk"},
                  {"name":"LocalSend-1.17.0-windows-x86-64.exe","size":15000000,"download_count":500,"browser_download_url":"https://e/x.exe"}]},
        {"tag_name":"v1.18.0-beta","name":"","published_at":"2026-12-05T09:00:00Z","prerelease":true,"draft":true,"assets":[]}]"""

    @Test fun leeGitHub() {
        val r = GitHub.repos(search)!!.single()
        assertEquals("localsend/localsend", r.fullName)
        val rel = GitHub.releases(releases)!!
        assertEquals(1, rel.size) // el borrador no sale
        assertEquals(listOf("Android", "Windows"), rel.single().assets.map { it.kind })
        assertEquals("30 MB", GitHub.size(31457280))
        assertEquals(null, GitHub.repos("""{"message":"API rate limit exceeded"}"""))
        assertEquals("localsend/localsend", GitHub.repoFromLink("mira https://github.com/localsend/localsend/releases"))
    }

    @Test fun buscarYAbrirVersiones() {
        Net.fake = { url -> when { url.startsWith(GitHub.API + "/search") -> search; url == GitHub.releasesUrl("localsend/localsend") -> releases; else -> null } }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Finder) }
        rule.onNodeWithText("Proyectos").performClick()
        rule.onNodeWithTag("buscar-github").performTextInput("localsend")
        rule.onNodeWithTag("buscar").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("repo").assertCountEquals(1)
        rule.onNodeWithText("localsend/localsend").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("version").assertCountEquals(1)
        rule.onNodeWithText("Android").performClick()
        rule.onNodeWithText("LocalSend-1.17.0.apk · 30 MB · Android").performClick()
        assertTrue(Links.opened!!.endsWith("LocalSend-1.17.0.apk"))
        rule.onNodeWithContentDescription("Añadir a favoritos").performClick()
        rule.waitForIdle()
        val saved = Store().data.value
        assertEquals(listOf("localsend/localsend"), saved.finderFavs)
        assertEquals(listOf("localsend"), saved.finderHistory)
    }

    @Test fun limiteDeGitHubSeExplica() {
        Net.fake = { """{"message":"API rate limit exceeded"}""" }
        rule.setContent { AllThisIosApp(Store(), Screen.Finder) }
        rule.onNodeWithText("Proyectos").performClick()
        rule.onNodeWithTag("buscar-github").performTextInput("algo")
        rule.onNodeWithTag("buscar").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("límite", substring = true).assertExists()
    }

    private val m3u = """
        #EXTM3U
        #EXTINF:-1 tvg-logo="http://l/1.png" group-title="Noticias",Canal 24
        http://iptv.example.com:8080/pepe/secreta/1234.ts
        #EXTINF:-1 group-title="Deportes",Deportes 1
        https://cdn.example.com/live/dep1.m3u8?username=pepe&password=secreta
        esto no es un enlace
        https://cdn.example.com/suelto.m3u8
    """.trimIndent()

    @Test fun leeM3uYOcultaCredenciales() {
        val p = M3u.parse(m3u)
        assertEquals(3, p.channels.size)
        assertEquals(1, p.skipped)
        assertEquals("Noticias", p.channels[0].group)
        assertEquals("http://iptv.example.com:8080/•••/•••/1234.ts", Secrets.mask(p.channels[0].url))
        assertEquals("https://cdn.example.com/live/dep1.m3u8?username=•••&password=•••", Secrets.mask(p.channels[1].url))
        val out = M3u.export(com.allthis.ios.data.Playlist("x", "Mi lista", p.channels))
        assertFalse(out.contains("secreta") || out.contains("pepe"))
        assertTrue(out.contains("http://iptv.example.com:8080/USUARIO/CLAVE/1234.ts"))
    }

    @Test fun importarComprobarYExportar() {
        BackupFiles.toPick = m3u
        Net.fakeProbe = { url -> if (url.contains("1234")) 200 else 404 }
        // Plan 3.7: la comprobación resuelve antes el nombre (DNS): en las pruebas, una IP pública fija.
        com.allthis.ios.data.NetProbe.fakeResolve = { listOf("93.184.216.34") }
        val store = Store()
        rule.setContent { AllThisIosApp(store, Screen.Iptv) }
        rule.onNodeWithTag("abrir-m3u").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Vista previa: 3 canales", substring = true).assertExists()
        rule.onNodeWithTag("nombre-lista").performTextInput("Casa")
        rule.onNodeWithTag("guardar-lista").performClick()
        rule.waitForIdle()
        assertEquals(3, Store().data.value.playlists.single().channels.size)
        rule.onNodeWithText("Casa").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag("canal").assertCountEquals(3)
        rule.onNodeWithText("Deportes").performClick()
        rule.onAllNodesWithTag("canal").assertCountEquals(1)
        rule.onNodeWithText("Todos").performClick()
        // 9-dic: como Android, sin «Tengo permiso para comprobar esta lista» no se hace ninguna petición.
        rule.onNodeWithTag("permiso-iptv").performClick()
        rule.onNodeWithTag("confirmar-permiso").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Comprobar (hasta 30)").performClick()
        rule.waitUntil(3000) { rule.onAllNodesWithTag("diagnostico").fetchSemanticsNodes().isNotEmpty() && store.data.value.playlists.isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithTag("diagnostico").assertTextContains("Comprobados 3: 1 responden")
        rule.onNodeWithContentDescription("Exportar sin credenciales").performClick()
        assertFalse(BackupFiles.lastShared!!.second.contains("secreta"))
    }

    @Test fun pegarTextoSinCanalesAvisa() {
        rule.setContent { AllThisIosApp(Store(), Screen.Iptv) }
        rule.onNodeWithTag("pegar-m3u").performTextInput("hola")
        rule.onNodeWithTag("revisar").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("mensaje-iptv").assertExists()
    }
}
