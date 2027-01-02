package com.allthis.ios.data

import androidx.compose.ui.graphics.ImageBitmap
import com.allthis.ios.ui.DesignDraw
import com.allthis.ios.ui.DesignExport
import com.allthis.ios.ui.DesignExportRequest
import com.allthis.ios.ui.KeptMini
import com.allthis.ios.ui.eraseFrom
import com.allthis.ios.ui.lightFor
import com.allthis.ios.ui.lightFrom
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.TimeSource

// Los casos del fotomontaje (bloques M1 a M6), con las mismas fotos ficticias que PhotoCases.kt. Lo que busca solo el iPhone (Vision) no está aquí:
// en unos cuadros de color no hay nadie que encontrar.

/** Lo que tiene que salir, para que la prueba del iPhone simulado sepa que no falta ninguno. */
internal suspend fun PhotoCases.montage(step: suspend (String, suspend () -> Unit) -> Unit) {
    step("recorte") { cutout() }; step("borde limpio") { cleanEdge() }; step("luz de capa") { lit() }; step("suelo") { grounded() }; step("perspectiva") { tilted() }
    step("clonar") { cloned() }; step("clonar 12 MP") { clonedBig() }; step("borrar") { erased() }; step("borrar 12 MP") { erasedBig() }; step("retocar la de encima") { retouched() }; step("igualar luz") { matched() }; step("foto de abajo cambiada") { swapped() }; step("collage") { collage() }
    step("archivo alledit") { packed() }; step("guardados") { kept() }; step("marcos") { frames() }; step("motivos") { motifs() }
}

private val dark = listOf(255, 40, 40, 40)

/** Una foto con la otra (800 × 600) encima: centrada y a la mitad de ancho, si [f] no dice otra cosa. */
private fun PhotoCases.over(cut: ZoneArea? = null, clean: Boolean = false, f: DesignItem.(DesignPage) -> DesignItem = { this }): Pair<PhotoProject, PhotoEdit> {
    val p = project(lab.photo(1200, 900)); val b = PhotoProjects.bringBack(p.id, lab.photo(800, 600, other = true)).getOrThrow(); val l = PhotoLayers.of(PhotoEdit(), p.width, p.height)
    val i = Designs.image(l, b.file, b.w, b.h).copy(id = 1, x = l.width * 0.5f, y = l.height * 0.5f, w = l.width * 0.5f, h = l.height * 0.5f).f(l)
    val j = if (cut == null) i else i.cutTo(PhotoCuts.write(PhotoProjects.dir(p.id), cut, clean) ?: error("no se puede escribir el recorte"), CutBox.of(cut)!!)
    return p to PhotoEdit(layers = l.copy(items = listOf(Designs.sane(j))))
}
/** Entera hasta la mitad, a medias hasta tres cuartos, y el resto fuera. */
private val halves get() = ZoneArea.of(400, 300) { x, _ -> if (x < 200) 1f else if (x < 300) 0.5f else 0f }!!

/** [l]: qué es, dónde está (en partes de la imagen) y el color que tiene que haber. */
private fun PhotoCases.colours(name: String, c: CasePic, by: Int, vararg l: Triple<String, Pair<Double, Double>, List<Int>>) =
    l.forEach { (what, at, must) -> c.at(at.first, at.second).let { tell(near(it, must, by), "$name: $what: $it y tenía que ser $must") } }

private suspend fun PhotoCases.cutout() {
    val name = "recorte"; val (p, e) = over(halves); val q = p.edited(e); tell(PhotoProjects.save(q).isSuccess && PhotoProjects.load(q.id).project?.history == q.history, "$name: se guarda y vuelve igual")
    val c = picture(name, q) ?: return; corners(name, c, "RGBY")
    colours(name, c, 14, Triple("arriba a la izquierda", 0.3 to 0.3, corner.getValue('Y')), Triple("abajo a la izquierda", 0.3 to 0.7, corner.getValue('G')), Triple("entera hasta su borde", 0.49 to 0.5, dark),
        Triple("a medias pasado el borde", 0.51 to 0.5, listOf(255, 75, 75, 75)), Triple("a medias", 0.56 to 0.5, listOf(255, 75, 75, 75)), Triple("fuera del recorte, la foto de abajo", 0.66 to 0.5, gray))
    alike(name, q)
}

/** El recorte se pasa un poco del cuadro amarillo y se lleva una raya casi negra. Con el borde limpio tiene que salir amarilla. */
private suspend fun PhotoCases.cleanEdge() {
    val name = "borde limpio"; val a = ZoneArea.of(1000, 750) { x, y -> if (x < 304 && y < 228) 1f else 0f }!!
    suspend fun one(clean: Boolean): CasePic? { val (p, e) = over(a, clean) { copy(w = it.width.toFloat(), h = it.height.toFloat()) }; return picture(if (clean) name else "borde sin limpiar", p.edited(e), side = 1200) }
    val was = one(false) ?: return; val now = one(true) ?: return; val at = 0.302 to 0.15
    was.at(at.first, at.second).let { tell(it[1] < 110, "$name: sin limpiar, la raya es oscura: $it") }
    now.at(at.first, at.second).let { tell(it[1] > 165 && it[2] > 165 && it[3] < 90, "$name: la raya coge el color de dentro: $it") }
    colours(name, now, 14, Triple("lo de dentro no cambia", 0.15 to 0.15, corner.getValue('Y')), Triple("lo de fuera no cambia", 0.33 to 0.15, gray))
}

/** La misma luz en una foto puesta encima y en la de abajo tiene que dar lo mismo, aunque una la dibuje la pantalla y otra el motor de fotos. */
private suspend fun PhotoCases.lit() {
    lit("luz de capa", ItemLight(exposure = 0.6f, contrast = 0.2f, saturation = -0.4f, warmth = 0.5f, tint = 0.3f))
    lit("luz de capa con curvas", ItemLight(exposure = -0.3f, warmth = 0.3f, highlights = -0.8f, shadows = 0.9f, whites = -0.5f, blacks = 0.6f, curve = CurveStart.SOFT.points, red = CurveStart.FADED.points, blue = CurveStart.OPEN.points))
}
private suspend fun PhotoCases.lit(name: String, l: ItemLight) {
    val (p, e) = over { copy(w = it.width.toFloat(), h = it.height.toFloat(), light = l) }; val top = picture(name, p.edited(e)) ?: return
    val under = picture("$name: la misma, abajo", project(lab.photo(800, 600, other = true)).edited(l.edit())) ?: return
    val at = listOf(0.1 to 0.1, 0.9 to 0.1, 0.1 to 0.9, 0.9 to 0.9, 0.5 to 0.5)
    for ((x, y) in at) { val a = top.at(x, y); val b = under.at(x, y); tell(near(a, b), "$name: en $x, $y: encima $a y abajo $b") }
    tell(!near(top.at(0.5, 0.5), dark), "$name: se nota: ${top.at(0.5, 0.5)}")
}

private suspend fun PhotoCases.grounded() {
    val name = "suelo"; suspend fun one(what: String, f: ItemFloor): CasePic? { val (p, e) = over { copy(y = it.height * 0.4f, w = it.width * 0.3f, h = it.height * 0.3f, floor = f) }; val q = p.edited(e); return picture("$name, $what", q, side = 1200)?.also { corners("$name, $what", it, "RGBY") } }
    // La foto pisa en 0,55.
    one("reflejo", ItemFloor(mirror = 1f, depth = 1f))?.let { c -> colours("$name, reflejo", c, 32, Triple("del revés, a la izquierda", 0.38 to 0.565, corner.getValue('G')), Triple("del revés, a la derecha", 0.62 to 0.565, corner.getValue('R')))
        colours("$name, reflejo", c, 14, Triple("la foto", 0.38 to 0.53, corner.getValue('G')), Triple("al lado, nada", 0.25 to 0.6, gray)); val (a, b) = c.at(0.5, 0.57)[1] to c.at(0.5, 0.82)[1]; tell(a < 65 && b > a + 30, "$name, reflejo: se va perdiendo: de $a a $b") }
    one("sombra", ItemFloor(shade = 1f, lean = 1f, length = 0.5f, blur = 0f))?.let { c -> c.at(0.6125, 0.625).let { tell(it[1] < 80 && it[0] == 255, "$name, sombra: se tumba a la derecha: $it") }; colours("$name, sombra", c, 14, Triple("a la izquierda no hay", 0.4 to 0.625, gray)) }
    one("apoyo", ItemFloor(contact = 1f))?.let { c -> c.at(0.5, 0.5525).let { tell(it[1] < 95, "$name, apoyo: pegada a los pies: $it") }; colours("$name, apoyo", c, 14, Triple("más abajo no hay", 0.5 to 0.6, gray)) }
}

private suspend fun PhotoCases.tilted() {
    for ((name, f) in listOf<Pair<String, DesignItem.(DesignPage) -> DesignItem>>("perspectiva" to { copy(tilt = ItemTilt(side = 40f)) },
        "perspectiva a mano, girada y en espejo" to { copy(rotation = 20f, mirror = true, tilt = ItemTilt(pins = listOf(0.1f, 0.05f, -0.2f, 0.15f, 0f, -0.1f, 0.1f, 0f))) })) {
        val (p, e) = over(f = f); val l = e.layers!!; val i = l.items.single(); val q = p.edited(e); val c = picture(name, q) ?: continue
        /** Dónde cae un punto de la foto, en partes de la página. */
        fun at(u: Double, v: Double): Pair<Double, Double> { val (a, b) = i.lens!!.map((u - 0.5) * i.w, (v - 0.5) * i.h); val m = if (i.mirror) -a else a; val r = i.rotation * PI / 180; return (i.x + m * cos(r) - b * sin(r)) / l.width to (i.y + m * sin(r) + b * cos(r)) / l.height }
        colours(name, c, 14, *listOf(Triple(0.1, 0.1, 'Y'), Triple(0.9, 0.1, 'B'), Triple(0.1, 0.9, 'G'), Triple(0.9, 0.9, 'R')).map { (u, v, k) -> Triple("la esquina $k", at(u, v), corner.getValue(k)) }.toTypedArray(), Triple("el centro", at(0.5, 0.5), dark))
        // Por el lado que se aleja deja ver lo de abajo: ahí está la esquina verde de la otra foto.
        if (i.rotation == 0f) colours(name, c, 14, Triple("lo que deja libre", 0.745 to 0.255, corner.getValue('G')))
        // Su esquina amarilla, calculada a mano: (0,746, 0,380). Un poco hacia dentro se ve, y un poco hacia fuera ya no.
        else colours(name, c, 14, Triple("la esquina llevada a mano", 0.726 to 0.389, corner.getValue('Y')), Triple("y por fuera, la de abajo", 0.76 to 0.373, gray))
        alike(name, q)
    }
}

private fun line(x0: Float, y0: Float, x1: Float, y1: Float) = ZoneStroke(ZoneStroke.at(x0, y0) + ZoneStroke.at(x1, y1), 0.05f, 0f)
private fun dot(x: Float, y: Float) = ZoneStroke(ZoneStroke.at(x, y), 0.05f, 0f)
/** Una columna en el centro copiada del lado izquierdo (con un punto lejos, gris sobre gris: así su trozo es ancho y en una foto grande el iPhone lo dibuja en varias tiras); encima, un punto copiado de la esquina amarilla; y arriba, otro recuperado. */
private fun PhotoEdit.painted(w: Int, h: Int): PhotoEdit { val a = cloning(-0.4f, 0f, listOf(line(0.5f, 0.05f, 0.5f, 0.95f), dot(0.95f, 0.5f)))!!.cloning(0.4f, 0.4f, listOf(dot(0.5f, 0.5f)))!!; return a.restoring(listOf(dot(0.5f, 0.1f)), w, h)!!.settled(a, w, h) }
private fun PhotoCases.copied() = listOf(Triple("recuperado", 0.5 to 0.1, gray), Triple("copia de la esquina roja", 0.5 to 0.22, corner.getValue('R')), Triple("roja hasta su borde", 0.5 to 0.285, corner.getValue('R')), Triple("y gris pasado el borde", 0.5 to 0.315, gray),
    Triple("la segunda distancia", 0.5 to 0.5, corner.getValue('Y')), Triple("gris antes del borde", 0.5 to 0.685, gray), Triple("copia de la esquina azul", 0.5 to 0.715, corner.getValue('B')), Triple("al lado no se pinta", 0.42 to 0.85, gray))

private suspend fun PhotoCases.cloned() {
    val p = project(lab.photo(1200, 900)); val path = PhotoProjects.original(p)
    for ((name, shape) in listOf("clonar" to PhotoEdit(), "clonar, girada" to PhotoEdit(turns = 1), "clonar, en espejo y enderezada" to PhotoEdit(flip = true, straighten = 8f), "clonar, con perspectiva" to PhotoEdit(tiltV = 15f, tiltH = -10f))) {
        val e = shape.painted(p.width, p.height); val q = p.edited(e); val c = picture(name, q, side = 2000) ?: continue; val plan = PhotoGeometry.plan(p.width, p.height, e); val lens = plan.lens
        for ((what, at, must) in copied()) { val (x, y) = lens.map(at.first * p.width, at.second * p.height).let { (a, b) -> a / plan.width to b / plan.height }
            if (x in 0.01..0.99 && y in 0.01..0.99) colours(name, c, 14, Triple(what, x to y, must)) else tell(false, "$name: $what cae fuera de la foto") }
        // La vista al 100 % dibuja solo un trozo: tiene que ser el mismo que en la foto entera.
        val w = PhotoWindow(plan.width / 2 - 200, plan.height / 2 - 150, 400, 300); val out = AppDisk.temp() + "/trozo.png"; val why = PhotoProjects.renderClose(q, e, w, out); val t = if (why == null) lab.read(out, 2000) else null; AppDisk.delete(out)
        if (t == null || t.w != 400 || t.h != 300 || c.w != plan.width) { tell(false, "$name: el trozo no sale (${why ?: "${t?.w} × ${t?.h}, y la foto ${c.w} de ${plan.width}"})"); continue }
        var far = 0; for (y in 0 until 300) for (x in 0 until 400) { val a = t.px[y * 400 + x]; val b = c.px[(w.y + y) * c.w + w.x + x]; if (listOf(0, 8, 16).any { abs(((a shr it) and 255) - ((b shr it) and 255)) > 40 }) far++ }
        tell(far < 120_000 * 0.01, "$name: el trozo y la foto entera, distintos en $far puntos de 120000")
        // Todo lo demás es gris: un trozo corrido unos puntos solo se nota en los bordes del punto amarillo.
        val (mx, my) = lens.map(0.5 * p.width, 0.5 * p.height).let { (a, b) -> a.roundToInt() - w.x to b.roundToInt() - w.y }; fun yellow(v: Int) = (v and 255) < 75
        fun ends(n: Int, at: (Int) -> Int) = (0 until n).filter { yellow(at(it)) }.let { (it.firstOrNull() ?: -99) to (it.lastOrNull() ?: -99) }
        val one = listOf(ends(400) { t.px[my * 400 + it] }, ends(300) { t.px[it * 400 + mx] }); val all = listOf(ends(400) { c.px[(w.y + my) * c.w + w.x + it] }, ends(300) { c.px[(w.y + it) * c.w + w.x + mx] })
        tell(one.zip(all).all { (a, b) -> a.first > 0 && a.second > a.first + 60 && abs(a.first - b.first) <= 2 && abs(a.second - b.second) <= 2 }, "$name: el punto cae en el mismo sitio: $one y $all")
    }
    tell(PhotoProjects.intact(p) && AppDisk.exists(path), "clonar: la foto original no cambia")
}

/** Va a tiras, como las fotos de verdad. */
private suspend fun PhotoCases.clonedBig() { val name = "clonar 12 MP"; val p = project(lab.photo(4032, 3024)); val c = picture(name, p.edited(PhotoEdit().painted(p.width, p.height))) ?: return; corners(name, c, "RGBY"); colours(name, c, 14, *copied().toTypedArray()); tell(c.fullW == 4032, "$name: no se reduce") }

/** La esquina amarilla, tapada entera. */
private val yellow get() = listOf(ZoneStroke(ZoneStroke.at(0.85f, 0.85f), 0.2f, 0f))
/** [e] con [l] borrado. Cuenta lo que tarda y lo que ocupa: en el móvil es lo más pesado de la foto. */
private suspend fun PhotoCases.erase(name: String, p: PhotoProject, e: PhotoEdit, l: List<ZoneStroke>): PhotoEdit? { var r: PhotoPatch? = null; var why: String? = null; val start = TimeSource.Monotonic.markNow()
    watch("$name, rellenar") { eraseFrom(p, e, l).fold({ r = it.put(p.id) }, { why = it.message }) }; say("DATO $name: rellenar, ${start.elapsedNow().inWholeMilliseconds} ms"); val f = r ?: run { tell(false, "$name: no se rellena ($why)"); return null }
    return e.copy(clones = e.clones + PhotoClone(0f, 0f, l, patch = f)).clamped() }
private fun gone() = listOf(0.85 to 0.85, 0.72 to 0.72, 0.97 to 0.97, 0.72 to 0.96, 0.97 to 0.72).map { Triple("la esquina amarilla, rellena de gris", it, listOf(255, 110, 110, 110)) } + Triple("la roja sigue", 0.1 to 0.1, listOf(255, 200, 40, 40))

private suspend fun PhotoCases.erased() {
    val p = project(lab.photo(1200, 900)); val e = erase("borrar", p, PhotoEdit(), yellow) ?: return
    // Copiar después de donde estaba la esquina no la devuelve.
    val twice = e.cloning(0.35f, 0.35f, listOf(dot(0.5f, 0.5f)))!!
    for ((name, f) in listOf("borrar" to twice, "borrar, con perspectiva" to twice.copy(turns = 1, tiltV = 15f, tiltH = -10f))) {
        val q = p.edited(f); val c = picture(name, q) ?: continue; val plan = PhotoGeometry.plan(p.width, p.height, f)
        for ((what, at, must) in gone() + Triple("copiado de lo borrado", 0.5 to 0.5, gray)) { val (x, y) = plan.lens.map(at.first * p.width, at.second * p.height).let { (a, b) -> a / plan.width to b / plan.height }; if (x in 0.01..0.99 && y in 0.01..0.99) colours(name, c, 14, Triple(what, x to y, must)) }
        val left = c.px.count { v -> ((v shr 16) and 255) > 150 && ((v shr 8) and 255) > 150 && (v and 255) < 90 }; tell(left == 0, "$name: no queda amarillo ($left puntos)"); alike(name, q)
    }
    val q = p.edited(e); PhotoProjects.save(q).getOrThrow(); val file = ProjectFile.make(PhotoProjects.pack(q)).getOrElse { return tell(false, "borrar: el archivo alledit no se hace (${it.message})") }
    try { val o = ProjectFile.open(file.path).getOrElse { return tell(false, "borrar: el archivo alledit no se abre (${it.message})") }; made += o.id; val r = PhotoProjects.load(o.id).project ?: return tell(false, "borrar: lo abierto no se lee"); val c = picture("borrar, desde su archivo", r) ?: return; colours("borrar, desde su archivo", c, 14, *gone().toTypedArray()) } finally { PhotoExport.discard(file.path) }
    tell(PhotoProjects.intact(p), "borrar: la foto original no cambia")
}
private suspend fun PhotoCases.erasedBig() { val name = "borrar 12 MP"; val p = project(lab.photo(4032, 3024)); val e = erase(name, p, PhotoEdit(), yellow) ?: return; val c = picture(name, p.edited(e)) ?: return; colours(name, c, 14, *gone().toTypedArray()); tell(c.fullW == 4032, "$name: no se reduce") }

/** Borrar en una foto puesta encima, que en el iPhone está guardada tumbada: la copia sale derecha y del mismo tamaño, y la original no cambia. */
private suspend fun PhotoCases.retouched() {
    val name = "retocar la de encima"; val p = project(lab.photo(1200, 900, other = true)); val dir = PhotoProjects.dir(p.id); val b = PhotoProjects.bringBack(p.id, lab.photo(1200, 900, turned = lab.turns)).getOrThrow(); val l = PhotoLayers.of(PhotoEdit(), p.width, p.height)
    val i = Designs.image(l, b.file, b.w, b.h).copy(id = 1, x = l.width * 0.5f, y = l.height * 0.5f, w = l.width.toFloat(), h = l.height.toFloat()); val was = PhotoProjects.hashOf("$dir/${b.file}"); val q = PhotoMends.project(p.id, dir, i)
    var f: PhotoPatch? = null; var why: String? = null; watch("$name, rellenar") { eraseFrom(q, PhotoEdit(), yellow).fold({ f = it.put(q) }, { why = it.message }) }; val g = f ?: return tell(false, "$name: no se rellena ($why)")
    val plan = PhotoMends.planName(); val out = PhotoMends.copyName(b.file); watch("$name, guardar") { why = PhotoRenders.one { PhotoMends.bake(q, listOf(PhotoClone(0f, 0f, yellow, patch = g)), plan, out) } }; if (why != null) return tell(false, "$name: no se guarda ($why)")
    val j = i.mended(out, ItemMend(b.file, plan, listOf(g.file))); tell(PhotoEngine.size("$dir/$out") == b.w to b.h, "$name: la copia mide ${PhotoEngine.size("$dir/$out")} y la original ${b.w to b.h}"); tell(was != null && PhotoProjects.hashOf("$dir/${b.file}") == was, "$name: la original no cambia"); tell(PhotoMends.read(dir, j)?.size == 1, "$name: lo pintado se vuelve a leer")
    val r = p.edited(PhotoEdit(layers = l.copy(items = listOf(j)))); val c = picture(name, r) ?: return; colours(name, c, 14, *gone().toTypedArray()); alike(name, r)
    PhotoProjects.save(r).getOrThrow(); PhotoProjects.dropUnused(p.id, r.history); tell(j.files.all { AppDisk.exists("$dir/$it") }, "$name: al limpiar no se pierde nada")
}

/** La misma foto encima y debajo: si son iguales no propone nada, y si la de debajo está más oscura, oscurece. */
private suspend fun PhotoCases.matched() {
    val name = "igualar luz"; val p = project(lab.photo(1200, 900)); val b = PhotoProjects.bringBack(p.id, lab.photo(1200, 900)).getOrThrow(); val l = PhotoLayers.of(PhotoEdit(), p.width, p.height); val i = Designs.image(l, b.file, b.w, b.h); val e = PhotoEdit(layers = l.copy(items = listOf(i)))
    suspend fun ask(f: PhotoEdit) = lightFor(p, f, i).getOrElse { tell(false, "$name: ${it.message}"); null }
    ask(e).let { tell(it == null, "$name: si ya se parecen no propone nada: $it") }; ask(e.copy(exposure = -1f)).let { tell(it != null && it.exposure < -0.15f && it.exposure > -1.5f, "$name: con la de debajo más oscura, oscurece: $it") }
    // Con otra foto puesta encima, que lleva su propia luz: como en Diseño y en Vídeo.
    suspend fun put(light: ItemLight?): ItemLight? { val h = l.copy(items = listOf(i.copy(id = 1, light = light), i.copy(id = 2))); return lightFrom(p.id, h.lightBelow(2)!!, h.item(2)!!).getOrElse { tell(false, "$name, entre dos puestas: ${it.message}"); null } }
    put(null).let { tell(it == null, "$name, entre dos puestas: si ya se parecen no propone nada: $it") }; put(ItemLight(exposure = -1f)).let { tell(it != null && it.exposure < -0.15f && it.exposure > -1.5f, "$name, entre dos puestas: con la de debajo más oscura, oscurece: $it") }
}

private suspend fun PhotoCases.swapped() {
    val name = "foto de abajo cambiada"; val p = project(lab.photo(1200, 900)); val f = PhotoProjects.bringBack(p.id, lab.photo(1000, 1000, other = true)).getOrThrow(); val base = PhotoLayers.of(PhotoEdit(), p.width, p.height).box(0.5, 0.5, 0xFFC820C8)
    val (e, _) = GroundPlace.put(PhotoEdit(layers = base), f)!!; val q = p.edited(e); val c = picture(name, q) ?: return
    // La misma, girada a la derecha y en espejo; y enderezada, que llena hasta las esquinas.
    fun posed(f: ZonePhoto) = p.edited(GroundPlace.put(PhotoEdit(layers = base), f)!!.first)
    val side = posed(f.turned(true).mirrored()); picture("foto de abajo, girada y en espejo", side)?.let { corners("foto de abajo, girada y en espejo", it, "YGBR") }; alike("foto de abajo, girada y en espejo", side)
    val lean = posed(f.copy(straighten = 20f)); picture("foto de abajo, enderezada", lean)?.let { colours("foto de abajo, enderezada", it, 14, Triple("arriba a la izquierda, sin salirse", 0.001 to 0.001, dark), Triple("arriba a la derecha, el azul", 0.999 to 0.001, listOf(255, 40, 40, 200)), Triple("abajo a la izquierda, el verde", 0.001 to 0.999, listOf(255, 40, 160, 40)), Triple("abajo a la derecha, sin salirse", 0.999 to 0.999, dark)) }; alike("foto de abajo, enderezada", lean)
    corners(name, c, "YBGR"); colours(name, c, 14, Triple("lo que iba encima sigue", 0.5 to 0.5, listOf(255, 200, 32, 200)), Triple("la nueva llena el marco", 0.5 to 0.02, dark)); tell(PhotoProjects.intact(p), "$name: la original no cambia"); alike(name, q)
}

private suspend fun PhotoCases.collage() {
    val d = DesignProjects.create("Prueba", 1200, 1200).getOrThrow()
    try {
        var l = d.page.copy(background = 0xFFFFFFFF); val other = mutableMapOf<Int, Boolean>()
        for (n in 0 until 4) { val img = DesignProjects.addImage(d.id, lab.photo(if (n < 2) 800 else 600, 600, other = n % 2 == 1)).getOrThrow(); l = l.plus(Designs.image(l, img.file, img.width, img.height)); other[l.items.last().id] = n % 2 == 1 }
        for (s in listOf(CollageStyle.MOSAIC, CollageStyle.LOOSE)) { val name = "collage ${s.label.lowercase()}"; val page = l.spread(CollageLook(s, gap = 0.5f, margin = 0.5f)); val q = d.copy(history = d.history.push(page)); tell(DesignProjects.save(q).isSuccess && DesignProjects.load(q.id).project?.page == page, "$name: se guarda y vuelve igual")
            var r: ExportResult? = null; watch(name) { r = withContext(lab.ui) { DesignExport.render(q, DesignExportRequest(), q.pages.associate { it.pid to DesignExport.texts(it, fonts) }) } }; val c = r!!.path?.let { lab.read(it, 900) }; r!!.path?.let(PhotoExport::discard)
            if (c == null) { tell(false, "$name: no sale (${r!!.error})"); continue }; show(name, c)
            // Encima de todas solo está seguro el centro de la última; las demás, si no las tapa otra.
            var seen = 0; for (i in page.items) { val x = i.x / page.width.toDouble(); val y = i.y / page.height.toDouble(); val under = page.items.dropWhile { it.id != i.id }.drop(1).any { o -> val (a, b) = o.halfBounds(); abs(o.x - i.x) < a + 12 && abs(o.y - i.y) < b + 12 }; if (!under) seen++; if (!under) colours(name, c, 14, Triple("la foto ${i.id}, en su sitio", x to y, if (other[i.id] == true) dark else gray)) }
            tell(seen == 4, "$name: se han mirado $seen de 4 fotos"); colours(name, c, 6, Triple("el margen es papel", 0.004 to 0.5, listOf(255, 255, 255, 255))) }
    } finally { DesignProjects.delete(d.id) }
}

/** Todo junto en un archivo `.alledit`, y de vuelta: sale otro proyecto con la misma foto. */
private suspend fun PhotoCases.packed() {
    val name = "archivo alledit"; val (p, e) = over(halves, clean = true) { copy(rotation = 10f, light = ItemLight(exposure = 0.4f), tilt = ItemTilt(up = 20f), floor = ItemFloor(shade = 0.6f, mirror = 0.4f)) }
    val back = PhotoProjects.bringBack(p.id, lab.photo(1000, 1000, other = true)).getOrThrow(); val (g, _) = GroundPlace.put(e.copy(fx = PhotoFx(frame = PhotoFrame.WOOD, frameSize = 0.3f, frameColor = PhotoFrame.WOOD.color)), back)!!
    val q = p.edited(g.painted(p.width, p.height)); PhotoProjects.save(q).getOrThrow(); val file = ProjectFile.make(PhotoProjects.pack(q)).getOrElse { return tell(false, "$name: no se hace (${it.message})") }
    try {
        val o = ProjectFile.open(file.path).getOrElse { return tell(false, "$name: no se abre (${it.message})") }; made += o.id; val r = PhotoProjects.load(o.id).project ?: return tell(false, "$name: lo abierto no se lee")
        tell(r.id != q.id && r.history.current.layers?.items?.size == 1 && r.history.current.clones == q.history.current.clones, "$name: otro proyecto, con sus capas y lo clonado")
        val a = picture("$name, antes", q) ?: return; val b = picture(name, r) ?: return; val far = if (a.px.size != b.px.size) -1 else a.px.indices.count { i -> listOf(0, 8, 16).any { abs(((a.px[i] shr it) and 255) - ((b.px[i] shr it) and 255)) > 12 } }
        tell(far in 0..a.px.size / 1000, "$name: antes y después, $far puntos distintos")
    } finally { PhotoExport.discard(file.path) }
}

private suspend fun waitFor(what: () -> Boolean): Boolean { repeat(600) { if (what()) return true; delay(50) }; return what() }

/** Todo menos el cuarto de abajo a la derecha. */
private val corner3 get() = ZoneArea.of(400, 300) { x, y -> if (x < 200 || y < 150) 1f else 0f }!!

private suspend fun PhotoCases.kept() {
    val name = "guardados"; val (p, e) = over(corner3) { copy(edge = 0.03f, edgeColor = 0xFFC820C8) }; val i = e.layers!!.items.single(); KeptCuts.look(); if (!waitFor { KeptCuts.state.value.list != null }) return tell(false, "$name: no se lee la lista"); val had = KeptCuts.state.value.list!!.map { it.id }.toSet()
    KeptCuts.hush(); KeptCuts.add(PhotoProjects.dir(p.id), i); waitFor { KeptCuts.state.value.let { it.saving == null && it.news != null } }; val k = KeptCuts.state.value.list.orEmpty().singleOrNull { it.id !in had } ?: return tell(false, "$name: no se guarda (${KeptCuts.state.value.news?.second})")
    try {
        val m = withContext(lab.ui) { KeptMini.of(k) }?.pic() ?: return tell(false, "$name: la muestra no sale"); show("$name, la muestra", m)
        tell(m.w == KeptMini.SIDE && m.h == KeptMini.SIDE && m.at(0.69, 0.64)[0] < 10 && m.at(0.3, 0.5)[0] > 245 && m.at(0.69, 0.35)[0] > 245, "$name: la muestra está recortada: ${m.at(0.69, 0.64)}"); tell(AppDisk.exists(KeptCuts.mini(k)), "$name: la muestra queda hecha")
        // En otra foto, aunque la primera ya no esté.
        PhotoProjects.delete(p.id); val q = project(lab.photo(1200, 900)); val f = PhotoProjects.addCut(q.id, k.clip()).getOrElse { return tell(false, "$name: no se pone (${it.message})") }
        val n = LayerPlace(DesignSpot(null, null, paste = k.item)).put(PhotoEdit(), f, q.width, q.height)!!.first; val l = n.layers!!; val j = l.items.single(); tell(j.cut == k.item.cut && j.edge == k.item.edge, "$name: lleva su recorte y su contorno")
        val c = picture(name, q.edited(n)) ?: return; corners(name, c, "RGBY")
        val (s, ox, oy) = j.crop(); fun at(u: Double, v: Double, out: Double = 0.0) = (j.x - j.w / 2 + ox + u * j.fileW * s - out) / l.width to (j.y - j.h / 2 + oy + v * j.fileH * s) / l.height
        colours(name, c, 14, Triple("la foto recortada", at(0.4, 0.5), dark), Triple("el cuarto que falta deja ver la de abajo", at(0.75, 0.75), gray), Triple("el contorno, por fuera", at(0.0, 0.5, j.edge * j.unit / 2.0), listOf(255, 200, 32, 200)))
    } finally { KeptCuts.remove(k.id); waitFor { KeptCuts.state.value.list?.none { it.id == k.id } == true } }
}

private fun ImageBitmap.pic() = CasePic(width, height, IntArray(width * height).also { readPixels(it) }, width, height)

/** Los marcos y las texturas de la última entrega: se ven donde tienen que verse y lo del centro no cambia. */
private suspend fun PhotoCases.frames() {
    val p = project(lab.photo(1200, 900)); fun CasePic.spread(x0: Double, x1: Double, y0: Double, y1: Double): Pair<Int, Int> { val l = buildList { for (y in (y0 * h).toInt() until (y1 * h).toInt()) for (x in (x0 * w).toInt() until (x1 * w).toInt()) add((px[y * w + x] shr 8) and 255) }; return l.count { abs(it - 110) > 14 } * 100 / l.size to l.max() - l.min() }
    for (f in PhotoFrame.entries.filter { it >= PhotoFrame.STAMP }) { val name = "marco ${f.label.lowercase()}"; val c = picture(name, p.edited(PhotoEdit(fx = PhotoFx(frame = f, frameSize = 0.6f, frameColor = f.color)))) ?: continue
        val (edge, _) = c.spread(0.0, 0.14, 0.35, 0.65); val (mid, _) = c.spread(0.35, 0.65, 0.35, 0.65); tell(edge >= 4 && mid == 0, "$name: cambia el $edge % del borde y el $mid % del centro") }
    for (o in PhotoOverlay.entries.filter { it >= PhotoOverlay.WRINKLE }) { val name = "textura ${o.label.lowercase()}"; val c = picture(name, p.edited(PhotoEdit(fx = PhotoFx(overlay = o, amount = 1f)))) ?: continue
        val (_, by) = c.spread(0.35, 0.65, 0.35, 0.65); tell(by >= 12 && c.at(0.5, 0.5)[1] in 40..200, "$name: se nota en el centro (de más oscuro a más claro, $by)") }
}

private suspend fun PhotoCases.motifs() {
    val side = 300; val l = DesignMotif.entries.filter { it >= DesignMotif.BRICKS }; val all = IntArray(side * 4 * side * 2) { -1 }
    for ((n, m) in l.withIndex()) { val page = DesignPage(1080, 1080, 0xFFE8D8C0, back = DesignBack(m, 0xFF6B3E26, 1f)); val c = withContext(lab.ui) { DesignDraw.bitmap(page, side, side, opaque = true, images = { null }) { error("sin texto") } }.pic()
        for (y in 0 until side) for (x in 0 until side) if (n < 8) all[(n / 4 * side + y) * side * 4 + n % 4 * side + x] = c.px[y * side + x]
        val by = (0..3).map { k -> val t = buildList { for (y in k / 2 * 150 until k / 2 * 150 + 150) for (x in k % 2 * 150 until k % 2 * 150 + 150) add((c.px[y * side + x] shr 8) and 255) }; t.max() - t.min() }
        tell(c.px.all { it ushr 24 == 255 } && by.min() >= 8, "motivo ${m.label.lowercase()}: se dibuja en las cuatro partes ($by)") }
    show("motivos", CasePic(side * 4, side * 2, all, side * 4, side * 2))
}
