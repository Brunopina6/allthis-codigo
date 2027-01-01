package com.allthis.ios.data

import androidx.compose.ui.text.font.createFontFamilyResolver
import com.allthis.ios.res.Res
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.DesignFonts
import com.allthis.ios.ui.LayerInk
import com.allthis.ios.ui.photoThumb
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/** Una imagen ya reducida: [w] × [h] píxeles 0xAARRGGBB sin multiplicar, y lo que mide el archivo. */
class CasePic(val w: Int, val h: Int, val px: IntArray, val fullW: Int, val fullH: Int) {
    /** La media de 3 × 3 en un punto, en partes del ancho y del alto: opacidad, rojo, verde y azul. */
    fun at(fx: Double, fy: Double): List<Int> {
        val x = (fx * w).toInt(); val y = (fy * h).toInt(); val l = (-1..1).flatMap { a -> (-1..1).map { b -> px[(y + b).coerceIn(0, h - 1) * w + (x + a).coerceIn(0, w - 1)] } }
        return listOf(24, 16, 8, 0).map { s -> l.sumOf { (it ushr s) and 255 } / 9 }
    }
}

/** Lo que cada sistema hace a su manera. [ui]: donde se miden las letras. */
interface CaseLab {
    val ui: CoroutineContext
    /** El motor endereza las fotos con el giro apuntado. El del ordenador no lo lee: allí ese caso no dice nada. */
    val turns: Boolean
    /**
     * Un JPEG que, derecho, mide [w] × [h]: fondo gris y las esquinas (el 30 %) roja, verde, azul y amarilla. [turned]: guardado tumbado, con su
     * giro apuntado, como lo escribe una cámara. [other]: otra distinta, de fondo casi negro y con las esquinas amarilla, azul, verde y roja.
     */
    fun photo(w: Int, h: Int, turned: Boolean = false, other: Boolean = false): String
    /** Un PNG de [w] × [h] con la mitad izquierda transparente y la derecha naranja (240, 130, 20). */
    fun half(w: Int, h: Int): String
    fun read(path: String, side: Int): CasePic?
    /** Memoria que ocupa la app ahora, o 0 si aquí no se mide. */
    fun memory(): Long
}

/**
 * Una foto con cosas encima, con las piezas DE VERDAD de cada sistema. Lo ejecutan el PC, como prueba, y el iPhone simulado, donde el dibujo es de
 * Core Image: con los mismos casos se sabe si los dos hacen lo mismo. No va en la IPA.
 */
class PhotoCases(internal val lab: CaseLab, internal val say: (String) -> Unit, internal val show: (String, CasePic) -> Unit, internal val watch: suspend (String, suspend () -> Unit) -> Unit = { _, f -> f() }) {
    private var bad = 0; internal val made = mutableListOf<String>(); internal val fonts = createFontFamilyResolver(); private var clock = 1_000L
    internal fun tell(ok: Boolean, what: String) { if (!ok) bad++; say((if (ok) "OK " else "FALLO ") + what) }
    internal val gray = listOf(255, 110, 110, 110)
    internal val corner = mapOf('R' to listOf(255, 200, 40, 40), 'G' to listOf(255, 40, 160, 40), 'B' to listOf(255, 40, 40, 200), 'Y' to listOf(255, 200, 200, 40))
    internal fun near(a: List<Int>, b: List<Int>, by: Int = 14) = a.zip(b).all { (x, y) -> abs(x - y) <= by }

    internal fun project(path: String): PhotoProject = PhotoProjects.create(path, "Prueba", clock++).getOrThrow().also { made += it.id }
    /** Con otra hora, como el editor: por ella se sabe que la miniatura guardada ya no vale. */
    internal fun PhotoProject.edited(e: PhotoEdit) = copy(history = history.push(e), updatedAt = clock++)
    private suspend fun export(p: PhotoProject, size: ExportSize = ExportSize.FULL) = withContext(lab.ui) { PhotoExport.render(p, size, ExportQuality.HIGH, now = clock++, ink = LayerInk(fonts)) }
    internal suspend fun picture(name: String, p: PhotoProject, size: ExportSize = ExportSize.FULL, side: Int = 900): CasePic? {
        // Solo exportar: ni fabricar la foto de prueba ni volver a leerla cuentan.
        val start = TimeSource.Monotonic.markNow(); var done: ExportResult? = null; watch(name) { done = export(p, size) }; val r = done!!; say("DATO $name: exportar, ${start.elapsedNow().inWholeMilliseconds} ms")
        val c = r.path?.let { lab.read(it, side) }
        if (c == null) tell(false, "$name: no sale (${r.error ?: "no se puede leer lo exportado"})") else { show(name, c); tell(c.fullW == r.width && c.fullH == r.height, "$name: mide ${c.fullW} × ${c.fullH}") }
        r.path?.let(PhotoExport::discard); return c
    }
    internal fun corners(name: String, c: CasePic, must: String) {
        val l = listOf(0.1 to 0.1, 0.9 to 0.1, 0.1 to 0.9, 0.9 to 0.9).map { (x, y) -> c.at(x, y) }
        tell(l.zip(must.toList()).all { (a, m) -> near(a, corner.getValue(m)) }, "$name: las esquinas tienen que ser $must y son $l")
    }

    /** Un objeto en ([x], [y]), en partes de la página. */
    internal fun DesignPage.box(x: Double, y: Double, color: Long, opacity: Float = 1f, w: Double = 0.16, h: Double = 0.12) =
        plus(Designs.shape(this, DesignShape.RECT).copy(x = (x * width).toFloat(), y = (y * height).toFloat(), w = (w * width).toFloat(), h = (h * height).toFloat(), color = color, opacity = opacity))
    private fun DesignPage.words(t: String, y: Double, own: DesignLetter? = null) = plus(Designs.text(this, t).let { it.copy(y = (y * height).toFloat(), color = 0xFFFFFFFF, own = own, shadow = null) })
    /** Cuántos puntos casi blancos hay en una franja. */
    private fun CasePic.white(y0: Double, y1: Double): Int { var n = 0; for (y in (y0 * h).toInt() until (y1 * h).toInt()) for (x in (0.31 * w).toInt() until (0.69 * w).toInt()) { val c = px[y * w + x]; if (((c shr 16) and 255) > 225 && ((c shr 8) and 255) > 225 && (c and 255) > 225) n++ }; return n }

    private suspend fun layered(name: String, path: String, e: PhotoEdit, must: String) {
        val bare = project(path); val (w, h) = bare.width to bare.height
        val f = PhotoProjects.bringBack(bare.id, lab.half(400, 300)).getOrThrow(); var edit = LayerPlace(DesignSpot(null, null)).put(e, f, w, h)!!.first
        var l = edit.layers!!; l = l.copy(items = l.items.map { it.copy(x = l.width * 0.5f, y = l.height * 0.85f, w = l.width * 0.2f, h = l.width * 0.15f) })
        l = l.box(0.5, 0.5, 0xFFC820C8).box(0.15, 0.5, 0xFF000000, 0.5f).words("HOLA", 0.15)
        val heart = if (ArtShelf.load()) ArtShelf.find("p-red-heart") else null; tell(heart != null, "$name: está el catálogo de dibujos")
        if (heart != null) l = l.plus(Designs.art(l, heart).copy(x = l.width * 0.85f, y = l.height * 0.5f))
        edit = edit.copy(layers = l); val p = bare.edited(edit); tell(PhotoProjects.save(p).isSuccess && PhotoProjects.load(p.id).project?.history == p.history, "$name: se guarda y vuelve igual")
        val c = picture(name, p) ?: return; corners(name, c, must)
        c.at(0.5, 0.5).let { tell(near(it, listOf(255, 200, 32, 200)), "$name: la forma, en el centro: $it") }
        c.at(0.15, 0.5).let { tell(near(it, listOf(255, 55, 55, 55)), "$name: la forma a medias deja ver la foto: $it") }
        c.at(0.5, 0.3).let { tell(near(it, gray), "$name: donde no hay nada, la foto: $it") }
        val (left, right) = c.at(0.45, 0.85) to c.at(0.55, 0.85)
        tell(near(left, gray) && near(right, listOf(255, 240, 130, 20)), "$name: la otra foto, transparente a la izquierda y naranja a la derecha: $left y $right")
        c.white(0.08, 0.22).let { tell(it > 300, "$name: el texto se lee ($it puntos blancos)") }
        if (heart != null) c.at(0.85, 0.5).let { tell(it[1] > 150 && it[2] < 110 && it[3] < 120, "$name: el corazón es rojo: $it") }
        alike(name, p)
    }

    /** Lo que se enseña en pequeño, dibujado por la pantalla, y el archivo. */
    internal suspend fun alike(name: String, p: PhotoProject) {
        val seen = withContext(lab.ui) { photoThumb(p, fonts) }; val out = export(p, ExportSize.SMALL); val file = out.path?.let { lab.read(it, maxOf(seen?.width ?: 1, seen?.height ?: 1)) }; out.path?.let(PhotoExport::discard)
        if (seen == null || file == null || abs(seen.width - file.w) > 1 || abs(seen.height - file.h) > 1) return tell(false, "$name: la vista pequeña (${seen?.width} × ${seen?.height}) y el archivo (${file?.w} × ${file?.h}) no se pueden comparar")
        val px = IntArray(seen.width * seen.height); seen.readPixels(px); var far = 0; var n = 0
        for (y in 0 until minOf(seen.height, file.h)) for (x in 0 until minOf(seen.width, file.w)) { n++; val a = px[y * seen.width + x]; val b = file.px[y * file.w + x]; if (listOf(0, 8, 16).any { abs(((a shr it) and 255) - ((b shr it) and 255)) > 40 }) far++ }
        tell(far <= n * 0.03, "$name: lo que se ve y el archivo, distintos en el ${(far * 1000.0 / n).roundToInt() / 10.0} %")
    }

    private suspend fun clear() {
        val p = project(lab.photo(1200, 900)); val hole = PhotoEdit(zones = listOf(PhotoZone(ZoneKind.OVAL, soft = 0f, fill = PhotoZone.CLEAR))); val base = PhotoLayers.of(hole, p.width, p.height)
        val a = picture("fondo quitado", p.edited(hole)) ?: return
        a.at(0.5, 0.5).let { tell(it[0] <= 2, "fondo quitado: el centro es transparente: $it") }; corners("fondo quitado", a, "RGBY")
        val c = picture("sobre lo transparente", p.edited(hole.copy(layers = base.box(0.45, 0.5, 0xFFC820C8, w = 0.06).box(0.55, 0.5, 0xFFC820C8, 0.5f, w = 0.06)))) ?: return
        c.at(0.45, 0.5).let { tell(near(it, listOf(255, 200, 32, 200)), "sobre lo transparente: entera: $it") }; c.at(0.55, 0.5).let { tell(near(it, listOf(128, 200, 32, 200)), "sobre lo transparente: a medias: $it") }
    }

    /** Mezclas, un código QR y un trazo a mano, sobre el gris 110 de la foto. El código se lee cuadro a cuadro. */
    private suspend fun mixed() {
        val p = project(lab.photo(1200, 900)); val name = "mezclas"; val pink = 0xFFC820C8; val text = "https://ejemplo.test/fiesta"
        fun DesignPage.mix(m: TopMix, x: Double, y: Double, o: Float = 1f) = box(x, y, pink, o).let { g -> g.copy(items = g.items.dropLast(1) + g.items.last().copy(mix = m)) }
        // La hoja de las capas tiene su propia medida, que no es la de la foto.
        val sheet = PhotoLayers.of(PhotoEdit(), p.width, p.height); val qr = DesignCode.item(sheet, text)
        val line = DesignTrace.item(listOf(listOf(0.38f, 0.5f, 0.62f).map { it * sheet.width to 0.25f * sheet.height }), 0.03f * sheet.height, 0xFFF08214, 1f)!!
        val l = sheet.mix(TopMix.MULTIPLY, 0.5, 0.08).mix(TopMix.SCREEN, 0.5, 0.92).mix(TopMix.DIFFERENCE, 0.12, 0.5).mix(TopMix.MULTIPLY, 0.88, 0.5, 0.5f).plus(qr).plus(line)
        val c = picture(name, p.edited(PhotoEdit(layers = l)), side = 1200) ?: return; corners(name, c, "RGBY")
        for ((what, at, must) in listOf(Triple("multiplicar", 0.5 to 0.08, listOf(255, 86, 14, 86)), Triple("trama", 0.5 to 0.92, listOf(255, 224, 128, 224)), Triple("diferencia", 0.12 to 0.5, listOf(255, 90, 78, 90)),
            Triple("multiplicar a medias", 0.88 to 0.5, listOf(255, 98, 62, 98)), Triple("trazo", 0.5 to 0.25, listOf(255, 240, 130, 20)))) c.at(at.first, at.second).let { tell(near(it, must), "$name: $what: $it y tenía que ser $must") }
        val m = DesignCode.matrix(text)!!; val n = m.size + 2 * DesignCode.QUIET; var bad = 0
        for (y in 0 until n) for (x in 0 until n) { val dark = m.getOrNull(y - DesignCode.QUIET)?.getOrNull(x - DesignCode.QUIET) == true; val g = c.at((qr.x - qr.w / 2 + (x + 0.5) * qr.w / n) / sheet.width, (qr.y - qr.h / 2 + (y + 0.5) * qr.h / n) / sheet.height)[2]; if (dark != (g < 128)) bad++ }
        tell(bad == 0, "$name: código QR de $n × $n cuadros, $bad distintos")
        // Donde la foto es transparente no hay nada con qué mezclar: se ve el color tal cual.
        val hole = PhotoEdit(zones = listOf(PhotoZone(ZoneKind.OVAL, soft = 0f, fill = PhotoZone.CLEAR)))
        val e = picture("mezcla en lo transparente", p.edited(hole.copy(layers = PhotoLayers.of(hole, p.width, p.height).mix(TopMix.MULTIPLY, 0.5, 0.5)))) ?: return
        e.at(0.5, 0.5).let { tell(near(it, listOf(255, 200, 32, 200)), "mezcla en lo transparente: $it") }
    }

    /** Otra foto en el fondo de una zona. Va a tiras de 4 millones de píxeles: con 2400 × 1800 son dos, y un fallo de arriba abajo se vería. */
    private suspend fun behind() {
        val p = project(lab.photo(2400, 1800)); val f = PhotoProjects.bringBack(p.id, lab.photo(3000, 2250, other = true)).getOrThrow()
        val c = picture("otra foto detrás", p.edited(PhotoEdit(zones = listOf(PhotoZone(ZoneKind.OVAL, soft = 0f, invert = true, photo = f)), exposure = 0f))) ?: return
        corners("otra foto detrás", c, "YBGR"); c.at(0.5, 0.02).let { tell(near(it, listOf(255, 40, 40, 40)), "otra foto detrás: fuera de la zona, su fondo: $it") }
        c.at(0.5, 0.5).let { tell(near(it, gray), "otra foto detrás: en el centro, la de delante: $it") }
    }

    private suspend fun letter() {
        val temp = AppDisk.temp() + "/prueba-letra.ttf"; if (!AppDisk.writeBytes(temp, Res.readBytes("font/mrs_saint_delafield.ttf"))) return tell(false, "letra propia: no se puede preparar")
        val (l, _) = DesignKit.bringLetter(temp).getOrElse { return tell(false, "letra propia: ${it.message}") }; withContext(lab.ui) { DesignKit.addLetter(l) }?.let { return tell(false, "letra propia: $it") }
        val own = DesignKit.load().getOrThrow().letters.single { x -> x.faces.any { it.file == l.faces.single().file } }
        try {
            val p = project(lab.photo(1200, 900)); val base = PhotoLayers.of(PhotoEdit(), p.width, p.height); fun with(o: DesignLetter?) = p.edited(PhotoEdit(layers = base.words("Hola mundo", 0.5, o)))
            val mine = with(own); tell(PhotoProjects.save(mine).isSuccess && AppDisk.exists(PhotoProjects.path(p.id, l.faces.single().file)), "letra propia: la foto guarda su copia")
            val a = picture("letra del sistema", with(null)) ?: return; val b = picture("letra propia", mine) ?: return
            fun apart(x: CasePic, y: CasePic) = x.px.indices.count { i -> abs((x.px[i] and 255) - (y.px[i] and 255)) > 60 }
            tell(apart(a, b) > 1500 && b.white(0.4, 0.6) > 60, "letra propia: se nota (${apart(a, b)} puntos distintos)")
            withContext(lab.ui) { DesignKit.removeLetter(own) }; val c = picture("letra propia, ya fuera de Mi estilo", mine) ?: return
            tell(apart(b, c) < 60 && DesignFonts.family(own) != null, "letra propia: sin ella en Mi estilo sale igual (${apart(b, c)} puntos distintos)")
        } finally { withContext(lab.ui) { DesignKit.removeLetter(own) } }
    }

    private suspend fun template() {
        val p = project(lab.photo(1200, 900)); val t = DesignTemplates.get("se-busca")!!; val base = PhotoLayers.of(PhotoEdit(), p.width, p.height)
        PhotoProjects.save(p.edited(PhotoEdit(layers = base.box(0.5, 0.5, 0xFFC820C8)))).getOrThrow()
        withContext(lab.ui) { DesignShelf.restart(); DesignShelf.withPhoto(p.id, "Prueba", t.pages(), lab.ui, LayerInk(fonts)) }
        var n = 0; while (DesignShelf.state.value.making != null && n++ < 600) delay(100)
        val id = DesignShelf.state.value.made?.second ?: return tell(false, "plantilla: no se hace (${DesignShelf.state.value.photoNews?.second ?: "sin respuesta"})")
        val d = DesignProjects.load(id).project; val i = d?.page?.items?.singleOrNull { it.file != null }
        if (d == null || i == null) tell(false, "plantilla: la foto no está en su hueco") else {
            tell(i.fileW == 1200 && i.fileH == 900, "plantilla: la foto mide ${i.fileW} × ${i.fileH}")
            val r = withContext(lab.ui) { DesignExport.render(d, DesignExportRequest(), d.pages.associate { it.pid to DesignExport.texts(it, fonts) }) }; val c = r.path?.let { lab.read(it, 900) }; r.path?.let(PhotoExport::discard)
            if (c == null) tell(false, "plantilla: no sale (${r.error})") else { show("plantilla", c); c.at(i.x / d.page.width.toDouble(), i.y / d.page.height.toDouble()).let { tell(near(it, listOf(255, 200, 32, 200)), "plantilla: el centro del hueco lleva la forma que iba encima: $it") } }
        }
        withContext(lab.ui) { DesignShelf.seenMade() }; DesignProjects.delete(id)
    }

    /** Solo dice cuánto tarda y cuánta memoria pide; que quepa en un iPhone hay que verlo en uno. */
    private suspend fun big(w: Int, h: Int) {
        val name = "${(w.toLong() * h + 500_000) / 1_000_000} MP"; val p = project(lab.photo(w, h)); val base = PhotoLayers.of(PhotoEdit(), w, h)
        val c = picture(name, p.edited(PhotoEdit(layers = base.box(0.5, 0.5, 0xFFC820C8).words("GRANDE", 0.15))))
        if (c != null) { corners(name, c, "RGBY"); c.at(0.5, 0.5).let { tell(near(it, listOf(255, 200, 32, 200)), "$name: la forma, en su sitio: $it") }; tell(c.fullW == w && c.fullH == h, "$name: no se reduce"); c.white(0.08, 0.22).let { tell(it > 300, "$name: el texto se lee ($it puntos blancos)") } }
    }

    /** Devuelve cuántos fallos hay. [sizes]: las fotos grandes que se prueban. */
    suspend fun run(sizes: List<Pair<Int, Int>>): Int {
        suspend fun step(name: String, f: suspend () -> Unit) = try { f() } catch (e: Throwable) { tell(false, "$name se ha parado: ${e::class.simpleName} ${e.message}") }
        try {
            step("capas") { layered("capas", lab.photo(1200, 900), PhotoEdit(), "RGBY") }
            if (lab.turns) step("foto tumbada") { layered("foto tumbada", lab.photo(900, 1200, turned = true), PhotoEdit(), "RGBY") }
            else say("SIN PROBAR foto tumbada: este motor no lee el giro apuntado")
            step("girada") { layered("girada", lab.photo(1200, 900), PhotoEdit(turns = 1), "BRYG") }
            step("en espejo y recortada") { layered("en espejo y recortada", lab.photo(1200, 900), PhotoEdit(flip = true, aspect = "1:1"), "GRYB") }
            step("transparente", ::clear); step("mezclas", ::mixed); step("otra foto detrás", ::behind); step("letra propia", ::letter); step("plantilla", ::template)
            for ((w, h) in sizes) step("$w × $h") { big(w, h) }
            montage(::step)
        } finally { made.forEach { PhotoProjects.delete(it) } }
        return bad
    }
}
