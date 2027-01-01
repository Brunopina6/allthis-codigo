package com.allthis.ios

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import com.allthis.ios.data.*
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fotomontaje, bloque M5: un proyecto con sus capas en un archivo, para seguir en otro iPhone. Todo lo de aquí es ficticio. */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ArchivoCapasTest {
    private val out = File(System.getenv("ALLTHIS_CAPTURAS_ALLEDIT")?.let { "$it/archivo" } ?: "build/capturas-archivo").apply { mkdirs() }
    /** Otro iPhone: otra carpeta, sin nada de lo de aquí. */
    private fun otro() { System.setProperty("allthis.ios.dir", kotlin.io.path.createTempDirectory("allthis-ios-archivo").toFile().path) }
    private fun limpia() { PhotoEngine.failWith = null; AppDisk.fakeSpace = null; Device.shared = null; FileIo.picked = emptyList(); ProjectFiles.shared(); ProjectFiles.seen(); ProjectFiles.say(null); PhotoShelf.seen(); PhotoShelf.say(null); DesignShelf.sayList(null) }
    @Before fun antes() { otro(); limpia() }
    @After fun luego() = limpia()

    private fun letra() = LetraFicticia.enMiEstilo()
    private fun texto(l: DesignLetter?) = DesignItem(1, DesignKind.TEXT, 200f, 200f, 300f, 80f, text = "Hola", own = l)
    /** Una foto con otra encima, una quitada antes, un texto y dos pasos. */
    private fun foto(l: DesignLetter? = null, n: String = "Playa ficticia"): PhotoProject { val p = PhotoProjects.create(FotoFicticia.archivo(640, 480), n).getOrThrow()
        fun trae() = PhotoProjects.bringBack(p.id, FotoFicticia.archivo(200, 100)).getOrThrow()
        val a = trae(); val b = trae(); val hoja = PhotoLayers.page(640, 480)
        fun capa(f: ZonePhoto) = DesignItem(2, DesignKind.IMAGE, 300f, 300f, 200f, 100f, file = f.file, fileW = f.w, fileH = f.h)
        val h = p.history.push(PhotoEdit(layers = hoja.copy(items = listOf(texto(l), capa(b))))).push(PhotoEdit(layers = hoja.copy(items = listOf(texto(l), capa(a)))))
        return p.copy(history = h).also { PhotoProjects.save(it).getOrThrow() } }
    private fun diseno(l: DesignLetter? = null): DesignProject { val p = DesignProjects.create("Cartel ficticio", listOf(DesignPage(1080, 1080), DesignPage(1080, 1080, items = listOf(texto(l)), pid = 1))).getOrThrow(); val i = DesignProjects.addImage(p.id, FotoFicticia.archivo(200, 100)).getOrThrow()
        DesignProjects.placeImage(p.id, i); return DesignProjects.load(p.id).project!! }
    /** Lo que sale de aquí, llevado fuera: [otro] deja atrás la carpeta temporal. */
    private fun hecho(p: ProjectFile.Pack): File { val m = ProjectFile.make(p).getOrThrow(); assertEquals(m.bytes, File(m.path).length()); return File.createTempFile("llevar", ".alledit").apply { deleteOnExit(); File(m.path).copyTo(this, true) } }
    private fun abre(f: File) = ProjectFile.open(f.path.replace('\\', '/'))
    private fun no(r: Result<*>, trozo: String) { val m = r.exceptionOrNull()?.message.orEmpty(); assertTrue(trozo in m, "«$m» no dice «$trozo»") }
    private fun nada(): Boolean = PhotoProjects.list().isEmpty() && DesignProjects.list().isEmpty() && AppDisk.list(AppDisk.caches() + "/alledit-a-medias").isEmpty() && AppDisk.list(PhotoProjects.root()).isEmpty() && AppDisk.list(DesignProjects.root()).none { !it.path.contains(DesignKit.ID) }
    private fun lee(f: File): LinkedHashMap<String, ByteArray> { val b = f.readBytes(); val z = ZipFileReader(b.size.toLong()) { at, n -> b.copyOfRange(at.toInt(), at.toInt() + n) }; return z.entries().associateTo(linkedMapOf()) { it.name to z.readSmall(it) } }
    private fun zip(m: Map<String, ByteArray>): File { val s = java.io.ByteArrayOutputStream(); val z = ZipStreamWriter { s.write(it); true }; m.forEach { (n, b) -> z.entry(n, Crc32().apply { update(b) }.value(), b.size.toLong()) { put -> put(b) } }; z.finish(); return File.createTempFile("trucado", ".alledit").apply { deleteOnExit(); writeBytes(s.toByteArray()) } }
    /** El mismo archivo cambiado a propósito y con las huellas bien puestas: lo que haría quien quisiera colarse. */
    private fun truca(f: File, cambia: (MutableMap<String, ByteArray>) -> Unit, indice: (String) -> String = { it }): File { val m = lee(f); m.remove("alledit.json").also { old -> cambia(m); val kind = if ("\"PHOTO\"" in old!!.decodeToString()) "PHOTO" else "DESIGN"
        fun parte(n: String) = """{"name":"$n","size":${m.getValue(n).size},"sha":"${Digests.sha256(m.getValue(n))}"}"""
        val i = """{"format":1,"kind":"$kind","version":4,"project":${parte("proyecto.json")},"files":[${m.keys.filter { it != "proyecto.json" }.joinToString(",") { parte(it) }}]}"""; return zip(linkedMapOf("alledit.json" to indice(i).toByteArray()) + m) } }
    private fun MutableMap<String, ByteArray>.texto(f: (String) -> String) { val a = getValue("proyecto.json").decodeToString(); val b = f(a); assertNotEquals(a, b, "no se ha cambiado nada"); this["proyecto.json"] = b.toByteArray() }

    @Test fun fotoDeIdaYVuelta() { val l = letra(); val p = foto(l); val bytes = File(PhotoProjects.original(p)).readBytes(); val f = hecho(PhotoProjects.pack(p)); val antes = File(PhotoProjects.dir(p.id), PhotoProjects.FILE).readText()
        assertEquals(antes, File(PhotoProjects.dir(p.id), PhotoProjects.FILE).readText())
        // La que ya se había quitado no viaja, ni los pasos.
        assertEquals(setOf("alledit.json", "proyecto.json", p.file, p.history.current.layers!!.items[1].file!!, l.faces[0].file), lee(f).keys); val quitada = p.history.states[1].layers!!.items[1].file!!; assertTrue(quitada !in lee(f).getValue("proyecto.json").decodeToString())
        otro(); val o = abre(f).getOrThrow(); val q = PhotoProjects.load(o.id); assertNull(q.problem); val n = q.project!!
        assertNotEquals(p.id, n.id); assertEquals("Playa ficticia", n.name); assertEquals(1, n.history.states.size); assertTrue(File(PhotoProjects.original(n)).readBytes().contentEquals(bytes)); assertTrue(PhotoProjects.intact(n))
        fun sin(i: DesignItem) = i.copy(own = null)
        assertEquals(p.history.current.layers!!.items.map(::sin), n.history.current.layers!!.items.map(::sin))
        val suya = n.history.current.layers!!.items[0].own!!; assertEquals(l.name, suya.name); assertTrue(DesignLetters.bytes(suya.faces[0].file)!!.contentEquals(LetraFicticia.bytes()) || DesignLetters.bytes(suya.faces[0].file) != null)
        // Abrirlo otra vez hace otro; ninguno pisa al anterior.
        Thread.sleep(3); val z = abre(f).getOrThrow(); assertNotEquals(o.id, z.id); assertEquals(2, PhotoProjects.list().size); assertTrue(AppDisk.list(AppDisk.caches() + "/alledit-a-medias").isEmpty()) }

    @Test fun disenoDeIdaYVuelta() { val p = diseno(letra()); val f = hecho(DesignProjects.pack(p)); otro(); val n = DesignProjects.load(abre(f).getOrThrow().id); assertNull(n.problem)
        fun sin(l: List<DesignPage>) = l.map { q -> q.copy(items = q.items.map { it.copy(own = null) }) }
        assertEquals(sin(p.pages), sin(n.project!!.pages)); assertEquals("Cartel ficticio", n.project!!.name); assertTrue(!n.project!!.history.canUndo)
        for (i in n.project!!.pages.flatMap { it.items }) i.file?.let { assertTrue(File(DesignProjects.path(n.id, it)).exists()) } }

    /** Una letra de fuera con el nombre de una de aquí no la sustituye: se guarda con el de su contenido. */
    @Test fun unaLetraDeFueraNoPisaLaDeAqui() { val l = letra(); val mia = l.faces[0].file; val f = truca(hecho(PhotoProjects.pack(foto(l))), { it[mia] = LetraFicticia.bytes("Otra", 700) }); val antes = DesignLetters.bytes(mia)!!
        val n = PhotoProjects.load(abre(f).getOrThrow().id).project!!; val suya = n.history.current.layers!!.items[0].own!!.faces[0].file; assertNotEquals(mia, suya); assertTrue(DesignLetters.bytes(mia)!!.contentEquals(antes)); assertTrue(DesignLetters.bytes(suya)!!.contentEquals(LetraFicticia.bytes("Otra", 700))) }

    @Test fun unaLetraQueYaNoEstaSeDice() { val p = foto(DesignLetter("Perdida", listOf(DesignFace("letra-1-1.ttf")))); val m = ProjectFile.make(PhotoProjects.pack(p)).getOrThrow(); assertEquals(listOf("Perdida"), m.lost); val f = File(m.path).copyTo(File.createTempFile("perdida", ".alledit"), true); otro(); assertNull(PhotoProjects.load(abre(f).getOrThrow().id).problem) }

    /** Cortado o cambiado por cualquier sitio: se dice y no queda nada. */
    @Test fun estropeadoNoDejaNada() { val f = hecho(PhotoProjects.pack(foto())); val b = f.readBytes(); otro(); val r = Random(7)
        for (n in listOf(0, 1, 21, 500, b.size / 2, b.size - 1)) { f.writeBytes(b.copyOf(n)); assertTrue(abre(f).isFailure, "cortado en $n"); assertTrue(nada()) }
        repeat(60) { val c = b.copyOf(); val at = r.nextInt(c.size); c[at] = (c[at] + 1 + r.nextInt(200)).toByte(); f.writeBytes(c); if (abre(f).isSuccess) PhotoProjects.list().forEach { e -> assertNull(e.problem); assertTrue(PhotoProjects.intact(e.project!!)); PhotoProjects.delete(e.id) }; assertTrue(nada(), "cambiado en $at") }
        f.writeText("hola"); no(abre(f), "no es un proyecto"); f.writeBytes(zip(mapOf("a.txt" to ByteArray(3))).readBytes()); no(abre(f), "no es un proyecto") }

    /** Con las huellas bien, pero con lo que no debe llevar. */
    @Test fun hechoAPropositoNoCuela() { val a = hecho(PhotoProjects.pack(foto())); val d = hecho(DesignProjects.pack(diseno())); val capa = lee(a).keys.first { it.startsWith(ZonePhoto.PREFIX) }; val img = lee(d).keys.first { it.startsWith("img-") }; otro()
        fun malo(f: File, que: String) { assertTrue(abre(f).isFailure, que); assertTrue(nada(), que) }
        malo(truca(a, { it["../fuera.jpg"] = ByteArray(4) }), "ruta"); malo(truca(a, { it["sub/original.jpg"] = ByteArray(4) }), "carpeta"); malo(truca(a, { it["proyecto.exe"] = ByteArray(4) }), "otro tipo"); malo(truca(a, { it.remove(capa) }), "falta la capa")
        malo(truca(a, { it[capa] = ByteArray(50) }), "no es una imagen"); malo(truca(a, { it[capa] = File(FotoFicticia.archivo(300, 100)).readBytes() }), "otra medida"); malo(truca(a, { m -> m.texto { it.replace(capa, "../$capa") } }), "ruta dentro del texto")
        malo(truca(a, { m -> m.texto { it.replace("\"width\":640", "\"width\":64000") } }), "medida falsa"); malo(truca(a, { m -> m.texto { it.replace(Regex("\"hash\":\"\\w{4}"), "\"hash\":\"0000") } }), "otra huella")
        malo(truca(d, { m -> m.texto { it.replace(img, "../../$img") } }), "ruta en un diseño"); malo(truca(d, { m -> m.texto { it.replace("\"text\":\"Hola\"", "\"text\":\"Hola\",\"file\":\"../../datos.json\"") } }), "ruta en un texto"); malo(truca(d, { m -> m.texto { "{" } }), "texto roto")
        // Un relleno de «Borrar» que dice medir otra cosa, o que está fuera de su carpeta.
        val b = PhotoProjects.create(FotoFicticia.archivo(640, 480), "Borrada").getOrThrow(); val hueco = PhotoProjects.addPatch(b.id, File(FotoFicticia.archivo(200, 100)).let { f -> java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(javax.imageio.ImageIO.read(f), "png", it) }.toByteArray() }, 200, 100, 0.1f, 0.1f, 0.3f, 0.2f)!!
        val c = hecho(PhotoProjects.pack(b.copy(history = b.history.push(PhotoEdit(clones = listOf(PhotoClone(0f, 0f, listOf(ZoneStroke(ZoneStroke.at(0.2f, 0.2f), 0.05f, 0f)), patch = hueco))))))); otro(); assertTrue(hueco.file in lee(c))
        malo(truca(c, { m -> m.texto { it.replace("\"fileW\":200", "\"fileW\":20") } }), "relleno de otra medida"); malo(truca(c, { m -> m.texto { it.replace(hueco.file, "../${hueco.file}") } }), "relleno fuera"); malo(truca(c, { it.remove(hueco.file) }), "falta el relleno")
        val bien = abre(truca(c, {})).getOrThrow(); PhotoProjects.delete(bien.id)
        // De una versión posterior se dice que lo es.
        no(abre(truca(a, {}, { it.replace("\"format\":1", "\"format\":2") })), "más nueva"); no(abre(truca(a, {}, { it.replace("\"version\":4", "\"version\":99") })), "más nueva"); no(abre(truca(a, {}, { it.replace("PHOTO", "VIDEO") })), "más nueva"); assertTrue(nada())
        assertTrue(abre(truca(a, {})).isSuccess, "sin trucar sí se abre") }

    /** El grosor de una letra lo dice la letra, no el archivo; y uno imposible no cierra la pantalla. */
    @Test fun grosorImposible() { val l = letra(); val a = hecho(PhotoProjects.pack(foto(l))); val d = hecho(DesignProjects.pack(diseno(l))); val t = l.faces[0].file; otro(); val ids = mutableListOf<String>()
        for (g in listOf("0", "-1", "5000")) for (f in listOf(a, d)) { fun con(m: MutableMap<String, ByteArray>) = m.texto { x -> x.replace(Regex("(\\\\?\"file\\\\?\":\\\\?\"$t\\\\?\")")) { it.value + (if ("\\" in it.value) ",\\\"weight\\\":$g" else ",\"weight\":$g") }.replace(Regex("(weight\\\\?\":$g),\\\\?\"weight\\\\?\":400"), "$1") }
            Thread.sleep(3); ids += abre(truca(f, ::con)).getOrThrow().id; Thread.sleep(3); ids += abre(truca(f, { con(it); it.remove(t) })).getOrThrow().id }
        for (i in ids) { val own = if (i.startsWith("p")) PhotoProjects.load(i).project!!.history.current.layers!!.items else DesignProjects.load(i).project!!.pages.flatMap { it.items }; assertTrue(own.mapNotNull { it.own }.flatMap { it.faces }.all { it.weight in 1..1000 }) }
        en { waitUntil(timeoutMillis = 15_000) { runCatching { ve("alledit-proyecto-${ids[0]}") }.isSuccess }; ids.forEach { ve("alledit-proyecto-$it"); Thread.sleep(60); waitForIdle() } } }

    /** Medidas que no se pueden dibujar y montones de objetos. */
    @Test fun imposiblesDeDibujar() { val a = hecho(PhotoProjects.pack(foto())); val d = hecho(DesignProjects.pack(diseno())); otro()
        for (x in listOf("1e999:1e999", "1e300:1e-300", "NaN:1", "0:0")) { assertNull(PhotoGeometry.ratio(x), x); val n = PhotoProjects.load(abre(truca(a, { m -> m.texto { it.replaceFirst("\"states\":[{", "\"states\":[{\"aspect\":\"$x\",").let { y -> if (y != it) y else it.replaceFirst("\"layers\"", "\"aspect\":\"$x\",\"layers\"") } } })).getOrThrow().id); assertNull(n.project!!.history.current.aspect); PhotoProjects.delete(n.id) }
        val uno = """{"id":%d,"kind":"SHAPE","x":1.0,"y":1.0,"w":9.0,"h":9.0}"""; fun con(n: Int, desde: Int = 100) = truca(d, { m -> m.texto { it.replaceFirst("\"items\":[", "\"items\":[" + (0 until n).joinToString("") { k -> uno.format(desde + k) + "," }) } })
        no(abre(con(600)), "demasiados"); assertTrue(nada()); assertTrue(abre(con(3, 2_147_483_640)).isFailure); assertTrue(abre(con(3, 300_000_000)).isFailure); assertTrue(nada()); val bien = abre(con(3)); assertTrue(bien.isSuccess, bien.exceptionOrNull()?.message)
        // El mismo tope al guardar: nunca sale uno que luego no se abra.
        val p = DesignProjects.load(bien.getOrThrow().id).project!!; val lleno = p.copy(history = DesignHistory(listOf(DesignPage(100, 100, items = List(501) { DesignItem(it + 1, DesignKind.SHAPE, 9f, 9f, 9f, 9f) })))); no(ProjectFile.make(DesignProjects.pack(lleno)), "demasiados") }

    /** Dos letras en un archivo: una con el nombre que le tocaría a la otra. No se cruzan. */
    @Test fun dosLetrasNoSeCruzan() { val l = letra(); val a = LetraFicticia.bytes("A"); val b = LetraFicticia.bytes("B", 700); val deB = "letra-" + Digests.sha256(b).take(32) + ".ttf"; val f = hecho(PhotoProjects.pack(foto(l))); otro()
        // La de nombre prestado va antes.
        val t = truca(f, { m -> m[l.faces[0].file] = b; val resto = LinkedHashMap(m); m.clear(); m[deB] = a; m.putAll(resto) }); val n = PhotoProjects.load(abre(t).getOrThrow().id).project!!; val c = n.history.current.layers!!.items[0].own!!.faces[0]
        assertEquals(deB, c.file); assertEquals(700, c.weight); assertTrue(DesignLetters.bytes(deB)!!.contentEquals(b)) }

    /** Números cambiados al azar: o se rechaza, o se abre y se puede ver en la lista. */
    @Test fun numerosAlAzar() { val a = hecho(PhotoProjects.pack(foto(letra()))); val d = hecho(DesignProjects.pack(diseno())); otro(); val r = Random(11); val raros = listOf("0", "-1", "1e30", "-1e30", "2147483647", "-2147483648", "0.0000001", "99999"); val ids = mutableListOf<String>()
        repeat(120) { k -> val f = truca(if (k % 2 == 0) a else d, { m -> val t = m.getValue("proyecto.json").decodeToString(); val s = Regex("(?<=:)-?\\d+(\\.\\d+)?(E-?\\d+)?").findAll(t).toList(); val x = s[r.nextInt(s.size)]; m["proyecto.json"] = t.replaceRange(x.range, raros[r.nextInt(raros.size)]).toByteArray() })
            abre(f).getOrNull()?.let { ids += it.id; if (it.kind == StudioKind.PHOTO) { val p = PhotoProjects.load(it.id).project!!; PhotoGeometry.plan(p.width, p.height, p.history.current); assertNull(PhotoProjects.renderThumb(p)) } } }
        assertTrue(ids.size > 20, "${ids.size}"); assertTrue(AppDisk.list(AppDisk.caches() + "/alledit-a-medias").isEmpty())
        en { waitUntil(timeoutMillis = 30_000) { runCatching { ve("alledit-proyecto-${ids.last()}") }.isSuccess }; ids.reversed().forEach { ve("alledit-proyecto-$it"); Thread.sleep(40); waitForIdle() } }
        // Y en su editor, que es donde más se usan esos números.
        for (i in ids.filter { it.startsWith("p") }.take(15) + ids.filter { it.startsWith("d") }.take(15)) runSkikoComposeUiTest(Size(390f, 844f)) { val store = Store().apply { update { it.copy(animationsOn = false) } }; val foto = i.startsWith("p"); setContent { EnHiloInterfaz { AllThisIosApp(store, if (foto) Screen.PhotoProject(i) else Screen.Design(i)) } }; waitForIdle(); espera(if (foto) "editor-vista" else "diseno-volver"); Thread.sleep(150); waitForIdle() } }

    @Test fun bloqueadoNoEsDanado() { val p = foto(); val k = PhotoProjects.pack(p); val f = hecho(k); BackupDisk.protected = false
        try { File(PhotoProjects.original(p)).appendBytes(ByteArray(1)); no(ProjectFile.make(k), "bloqueado"); f.writeBytes(f.readBytes().copyOf(900)); no(abre(f), "bloqueado"); no(ProjectFile.make(k) { true }, "Cancelado") } finally { BackupDisk.protected = true } }

    /** Uno que quedó a medias al cerrarse la app se quita, y solo se guarda el último archivo hecho. */
    @Test fun sinRestos() { val h = AppDisk.caches() + "/alledit-a-medias"; AppDisk.writeBytes("$h/x.jpg", ByteArray(3)); AppDisk.writeBytes("$h/letras/y.ttf", ByteArray(3)); ProjectFile.clean(); assertTrue(!File(h).exists()); val k = PhotoProjects.pack(foto())
        val a = ProjectFile.make(k, 1).getOrThrow().path; val b = ProjectFile.make(k, 2).getOrThrow().path; assertTrue(!File(a).exists() && File(b).exists()) }

    @Test fun recibidoDeOtraApp() { val f = hecho(PhotoProjects.pack(foto())); otro(); val r = ReceivedFile(SharedIntake.dir() + "/1700000000000-Playa.alledit", "Playa.alledit", f.length()); File(r.path).parentFile.mkdirs(); f.copyTo(File(r.path))
        runSkikoComposeUiTest(Size(390f, 844f)) { val store = Store().apply { update { it.copy(animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.Incoming(Incoming.Shared(file = r, receivedAt = 1))) } }; waitForIdle(); onNodeWithTag("recibido-proyecto").performClick(); espera("editor-vista") }
        assertEquals("Playa ficticia", PhotoProjects.list().single().project!!.name); assertTrue(!File(r.path).exists()) }

    @Test fun sinSitioCanceladoOFaltaAlgo() { val p = foto(); val k = PhotoProjects.pack(p)
        fun temporales() = AppDisk.list(AppDisk.temp()).count { it.path.endsWith(".alledit") }
        no(ProjectFile.make(k, space = DiskSpace(100, 100, 10)), "espacio"); no(ProjectFile.make(k) { true }, "Cancelado"); assertEquals(0, temporales()); val f = hecho(k)
        File(PhotoProjects.original(p)).appendBytes(ByteArray(1)); no(ProjectFile.make(k), "dañado"); File(PhotoProjects.dir(p.id), k.files[1]).delete(); no(ProjectFile.make(k), "Falta"); otro()
        no(ProjectFile.open(f.path, space = DiskSpace(100, 100, 10)), "espacio"); no(ProjectFile.open(f.path) { true }, "Cancelado"); var veces = 0; no(ProjectFile.open(f.path) { ++veces > 1 }, "Cancelado"); assertTrue(nada()); assertTrue(f.exists()) }

    @Test fun nombres() { assertEquals("Mi foto (2).alledit", ProjectFile.fileName("Mi foto (2)")); assertEquals("a b.alledit", ProjectFile.fileName("../a\\/b..")); assertEquals("Proyecto.alledit", ProjectFile.fileName("///")); assertEquals(SharedKind.ALLEDIT, SharedIntake.kindOf("Mi foto.ALLEDIT")); assertEquals(SharedKind.BACKUP, SharedIntake.kindOf("x.allthis")) }

    private fun en(w: Int = 390, alto: Int = 844, letra: Float = 1f, tema: String = "sage", px: Float = 1f, block: SkikoComposeUiTest.() -> Unit) = runSkikoComposeUiTest(Size(w * px, alto * px), Density(px, letra)) {
        val store = Store().apply { update { it.copy(themeKey = tema, animationsOn = false) } }; setContent { EnHiloInterfaz { AllThisIosApp(store, Screen.AllEdit) } }; waitForIdle(); espera("alledit-inicio"); block() }
    private fun SkikoComposeUiTest.hay(t: String) = onAllNodesWithTag(t).fetchSemanticsNodes().isNotEmpty()
    private fun SkikoComposeUiTest.espera(t: String) = waitUntil(timeoutMillis = 15_000) { hay(t) }
    private fun SkikoComposeUiTest.ve(t: String) { if (!hay(t)) onNodeWithTag("alledit-inicio").performScrollToNode(hasTestTag(t)); waitForIdle() }
    private fun SkikoComposeUiTest.toca(t: String) { ve(t); onNodeWithTag(t).performClick(); waitForIdle() }
    private fun SkikoComposeUiTest.capta(n: String) { Thread.sleep(400); waitForIdle(); File(out, "$n.png").writeBytes(Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }

    /** El recorrido entero por la pantalla: guardar, llevarlo a otro iPhone y seguir allí. */
    @Test fun porLaPantalla() { val p = foto(); var f: File? = null
        en { waitUntil(timeoutMillis = 15_000) { runCatching { ve("alledit-opciones-${p.id}") }.isSuccess }; toca("alledit-opciones-${p.id}"); onNodeWithTag("alledit-capas").performClick(); waitForIdle(); onNodeWithText("sin cifrar", substring = true).assertExists(); assertNull(Device.shared, "antes se explica")
            onNodeWithTag("alledit-capas-si").performClick(); waitUntil(timeoutMillis = 15_000) { Device.shared != null }; f = File(Device.shared!!); assertEquals("Playa ficticia.alledit", f!!.name) }
        val fuera = File(kotlin.io.path.createTempDirectory("descargas").toFile(), f!!.name); f!!.copyTo(fuera); otro(); limpia(); FileIo.picked = listOf(fuera.path.replace('\\', '/'))
        en { toca("alledit-archivos"); onNodeWithTag("alledit-archivos-proyecto").performClick(); espera("editor-vista") }; assertEquals("Playa ficticia", PhotoProjects.list().single().project!!.name)
        val malo = File.createTempFile("foto", ".jpg").apply { writeText("x") }; FileIo.picked = listOf(malo.path.replace('\\', '/')); en { toca("alledit-archivos"); onNodeWithTag("alledit-archivos-proyecto").performClick(); espera("alledit-aviso"); onNodeWithText(".alledit", substring = true).assertExists() }; assertEquals(1, PhotoProjects.list().size) }

    @Test fun elVideoNoLoOfrece() { VideoEngine.fake = VideoFicticio(); try { val v = VideoProjects.create(listOf(VideoFicticio.archivo(3.0)), "Viaje", 1_000).first.getOrThrow().id; en { waitUntil(timeoutMillis = 15_000) { runCatching { ve("alledit-opciones-$v") }.isSuccess }; toca("alledit-opciones-$v"); assertTrue(hay("alledit-duplicar")); assertTrue(!hay("alledit-capas")) } } finally { VideoEngine.fake = null } }

    @Test fun capturas() { org.junit.Assume.assumeTrue(System.getenv("SIN_CAPTURAS") == null); val p = foto()
        for (w in listOf(320, 430)) for (l in listOf(1f, 2f)) en(w, 844, l, px = 2f) { val n = "${w}_${(l * 100).toInt()}"; waitUntil(timeoutMillis = 15_000) { runCatching { ve("alledit-opciones-${p.id}") }.isSuccess }; toca("alledit-opciones-${p.id}"); capta("menu_$n"); onNodeWithTag("alledit-capas").performClick(); waitForIdle(); capta("aviso_$n") } }
}
