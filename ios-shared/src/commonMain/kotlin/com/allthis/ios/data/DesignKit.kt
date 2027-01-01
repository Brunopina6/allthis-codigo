package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Estudio de diseño, entrega D5: «Mi estilo». Colores, letras y logos propios para usarlos en cualquier diseño.

/** Contraste con el que un motivo ya se distingue de su fondo. */
private const val SEEN = 1.15

/** [title] y [body]: letra de los títulos y del resto; null = la que lleve cada diseño. */
@Serializable
data class DesignKitData(val colors: List<Long> = emptyList(), val title: DesignFont? = null, val body: DesignFont? = null, val logos: List<DesignImage> = emptyList(),
    /** Letras propias; [titleOwn] y [bodyOwn] son el nombre de una de ellas y mandan sobre [title] y [body]. */
    val letters: List<DesignLetter> = emptyList(), val titleOwn: String? = null, val bodyOwn: String? = null,
    /** Fondos propios, el último guardado primero. */
    val backs: List<KitBack> = emptyList()) {
    /** ¿Hay algo que poner en un diseño? */
    val dresses get() = colors.isNotEmpty() || lettering
    private val lettering get() = title != null || body != null || titleOwn != null || bodyOwn != null
    fun letter(name: String?) = letters.firstOrNull { it.name == name }
    /** Cinco tonos para las plantillas. Null si no hay colores. */
    fun tones(): DesignTones? = if (colors.isEmpty()) null else DesignTones(KitColors.five(colors))

    /** Un título que se ha encogido para caber en su sitio sigue siendo un título. */
    private fun lettered(p: DesignPage): DesignPage = if (!lettering) p else p.copy(items = p.items.map { i ->
        if (i.kind != DesignKind.TEXT || i.locked) return@map i
        val head = big(p, if (i.room > 0f && i.roomFont > 0f) i.roomFont else i.fontSize)
        val own = letter(if (head) titleOwn else bodyOwn); val f = if (head) title else body
        if (own != null) i.copy(own = own) else if (f != null) i.copy(font = f, own = null) else i
    })

    /** La plantilla [t] con este estilo. */
    fun on(t: VideoTemplate): DesignPage = lettered(t.page(tones() ?: t.tones))
    fun on(t: DesignTemplate): List<DesignPage> = (tones()?.let { t.pages(it) } ?: t.pages()).map(::lettered)

    /** Un diseño ya hecho con este estilo: cada color pasa al propio que le toca por lo claro que es, y todo texto se sigue leyendo, salvo encima de una foto. Lo fijado no cambia. */
    fun on(pages: List<DesignPage>): List<DesignPage> {
        val t = tones() ?: return pages.map(::lettered)
        val free = pages.flatMap { p -> p.items.filter { !it.locked && it.painted }.flatMap { i -> listOfNotNull(i.color, i.color2) + i.runs.flatMap { listOfNotNull(it.color, it.mark) } } + listOfNotNull(p.background, p.background2) }
        val to = KitColors.match(free, tones(t))
        return pages.map { p ->
            val q = p.copy(background = p.background?.let(to::getValue), background2 = p.background2?.let(to::getValue), items = p.items.map { i ->
                if (i.locked || !i.painted) i else i.copy(color = to.getValue(i.color), color2 = i.color2?.let(to::getValue), runs = i.runs.map { it.copy(color = it.color?.let(to::getValue), mark = it.mark?.let(to::getValue)) })
            })
            // Un texto fijado conserva su color: lo que tiene debajo solo puede pasar a uno con el que se siga leyendo como antes.
            val fixed = p.items.indices.filter { p.items[it].kind == DesignKind.TEXT && p.items[it].locked }.flatMap { n -> grounds(p, n).map { g -> Triple(g, n, minOf(need(p, n), least(letters(p, n), colors(p, g)))) } }
            fun ok(g: Int, c: Long) = fixed.all { (at, n, need) -> at != g || least(letters(p, n), listOf(c)) >= need - 0.001 }
            fun keeps(g: Int, now: Long, before: Long) = if (ok(g, now)) now else tones(t).filter { ok(g, it) }.minByOrNull { DesignTones.contrast(it, now) } ?: listOf(KitColors.WHITE, KitColors.BLACK).firstOrNull { ok(g, it) } ?: before
            val held = q.copy(background = q.background?.let { keeps(-1, it, p.background!!) }, background2 = q.background2?.let { keeps(-1, it, p.background2!!) }, items = q.items.mapIndexed { g, i ->
                if (i.locked || i.kind != DesignKind.SHAPE || !i.painted) i else i.copy(color = keeps(g, i.color, p.items[g].color), color2 = i.color2?.let { keeps(g, it, p.items[g].color2!!) })
            })
            fun all(from: DesignPage) = from.items.indices.fold(from) { l, n -> if (l.items[n].kind == DesignKind.TEXT && !l.items[n].locked) readable(l, n, t, ::ok) else l }
            // Dos textos pueden compartir fondo: si el segundo lo ha cambiado, se vuelve a mirar el primero.
            var r = all(held); repeat(3) { r = all(r) }
            r = r.items.indices.fold(r) { l, n -> if (l.items[n].kind == DesignKind.TEXT && !l.items[n].locked) worded(l, n, t) else l }
            lettered(r).let { q -> q.copy(back = p.back?.let { b -> b.copy(color = KitColors.calm(q.background, motif(q.background, KitColors.match(listOf(b.color), tones(t)).getValue(b.color), t), p.background, b.color)) }) }
        }
    }

    /** El color [c] para un motivo sobre [ground]; si se confunde con él, el tono propio más parecido al fondo que sí se vea. */
    private fun motif(ground: Long?, c: Long, t: DesignTones): Long {
        val g = ground ?: KitColors.WHITE; if (DesignTones.contrast(c, g) >= SEEN) return c
        return tones(t).filter { DesignTones.contrast(it, g) >= SEEN }.minByOrNull { DesignTones.contrast(it, g) } ?: DesignBack.tint(g)
    }
    private fun tones(t: DesignTones) = listOf(t.ink, t.strong, t.mid, t.soft, t.paper)
    private fun inks(p: DesignPage, n: Int) = p.items[n].let { listOfNotNull(it.color, it.color2) }
    /** Los colores de las letras del texto [n] que van directamente sobre lo de debajo, también los de unas palabras sueltas. */
    private fun letters(p: DesignPage, n: Int) = inks(p, n) + p.items[n].runs.mapNotNull { r -> r.color.takeIf { r.mark == null } }
    /** Que las palabras con color propio del texto [n] también se lean: las resaltadas, sobre su resaltado; las demás, sobre lo de debajo o, si no puede ser, como el resto del texto. */
    private fun worded(p: DesignPage, n: Int, t: DesignTones): DesignPage { val i = p.items[n]; if (i.runs.isEmpty()) return p
        val on = grounds(p, n).filter { p.items.getOrNull(it)?.kind != DesignKind.IMAGE }.flatMap { colors(p, it) }; val need = need(p, n)
        val runs = i.runs.map { r -> val own = r.color?.let(::listOf) ?: inks(p, n); val back = r.mark?.let(::listOf) ?: on
            if (r.mark == null && r.color == null || back.isEmpty() || least(own, back) >= need) r else if (r.mark == null) r.copy(color = null)
            else r.copy(color = listOf(t.paper, t.ink).maxBy { least(listOf(it), back) }.takeIf { least(listOf(it), back) >= need } ?: listOf(KitColors.WHITE, KitColors.BLACK).maxBy { least(listOf(it), back) }) }
        return p.copy(items = p.items.mapIndexed { m, x -> if (m == n) x.copy(runs = DesignWords.sane(runs, x.text)) else x }) }
    private fun least(inks: List<Long>, on: List<Long>) = inks.minOf { c -> on.minOfOrNull { DesignTones.contrast(c, it) } ?: 21.0 }
    /** Contraste que pide el texto [n]: uno grande se lee con menos. */
    private fun need(p: DesignPage, n: Int) = if (big(p, p.items[n].fontSize)) 3.0 else 4.5
    /** Colores del fondo [g]: el objeto con ese número de orden o, con −1, la página. */
    private fun colors(p: DesignPage, g: Int) = if (g < 0) listOfNotNull(p.background, p.background2) else inks(p, g)

    /** Qué hay debajo de las letras del texto [n], empezando por su centro. Aquí no se puede medir: el ancho de lo escrito es aproximado. */
    private fun grounds(p: DesignPage, n: Int): List<Int> {
        val i = p.items[n]; val r = i.rotation * kotlin.math.PI / 180
        fun under(dx: Double, dy: Double): Int { val x = i.x + (dx * kotlin.math.cos(r) - dy * kotlin.math.sin(r)).toFloat(); val y = i.y + (dx * kotlin.math.sin(r) + dy * kotlin.math.cos(r)).toFloat()
            return p.items.take(n).indexOfLast { it.kind != DesignKind.TEXT && it.opacity > 0.6f && it.covers(x, y) } }
        // En curva, el centro de la caja puede estar vacío o ser de otra cosa: se mira por donde van las letras.
        DesignArc.of(i)?.let { a -> return listOf(0f, -0.9f, 0.9f, -0.45f, 0.45f).map { k -> val (x, y) = a.at(k * a.half * a.radius); under((x - a.w / 2).toDouble() * if (i.mirror) -1 else 1, (y - a.h / 2).toDouble()) }.distinct() }
        val wide = minOf(i.w, i.text.lines().maxOf { it.length } * i.fontSize * (0.5f + i.spacing)); val side = (i.w - wide) / 2 * when (i.align) { DesignAlign.LEFT -> -1; DesignAlign.CENTER -> 0; DesignAlign.RIGHT -> 1 }
        return listOf(0f to 0f, -0.4f to 0f, 0.4f to 0f, 0f to -0.35f, 0f to 0.35f).map { (a, b) ->
            under((side + a * wide).toDouble(), (b * i.h).toDouble())
        }.distinct()
    }

    /** Que el texto número [n] se lea sobre lo que tiene debajo: cambia su color y, si es un degradado en el que nada se lee, el segundo color de este (a uno que valga según [ok]). */
    private fun readable(p: DesignPage, n: Int, t: DesignTones, ok: (Int, Long) -> Boolean): DesignPage {
        val under = grounds(p, n); val u = under.first(); val need = need(p, n)
        fun photo(g: Int) = p.items.getOrNull(g)?.kind == DesignKind.IMAGE
        // Encima de una foto no se sabe qué color hay: se queda el que le toca.
        val main = colors(p, u); if (photo(u) || main.isEmpty()) return p
        val every = main + under.drop(1).filter { !photo(it) }.flatMap { colors(p, it) }
        fun reads(c: Long, on: List<Long>) = least(listOf(c), on) >= need
        fun best(on: List<Long>) = listOf(t.paper, t.ink).maxBy { least(listOf(it), on) }.takeIf { reads(it, on) } ?: listOf(KitColors.WHITE, KitColors.BLACK).maxBy { least(listOf(it), on) }
        fun text(q: DesignPage, c: Long) = q.copy(items = q.items.mapIndexed { m, x -> if (m == n) x.copy(color = c, color2 = null) else x })
        if (inks(p, n).all { reads(it, every) }) return p
        if (reads(best(every), every)) return text(p, best(every))
        // Pisa dos fondos y no hay color que valga para los dos: manda el del centro.
        if (inks(p, n).all { reads(it, main) }) return p
        if (main.size == 1 || p.items.getOrNull(u)?.locked == true || reads(best(main), main)) return text(p, best(main))
        // Otro tono propio parecido con el que sí se lea; el último recurso es dejarlo liso.
        val a = main[0]; val calm = tones(t).filter { it != a && ok(u, it) && reads(best(listOf(a, it)), listOf(a, it)) }.minByOrNull { DesignTones.contrast(it, main[1]) }
        val q = if (u < 0) p.copy(background2 = calm) else p.copy(items = p.items.mapIndexed { m, x -> if (m == u) x.copy(color2 = calm) else x })
        return text(q, best(listOfNotNull(a, calm)))
    }

    private fun big(p: DesignPage, size: Float) = size >= minOf(p.width, p.height) * 0.055f
}

/** Cuentas de color de «Mi estilo». */
internal object KitColors {
    private fun parts(c: Long) = listOf(16, 8, 0).map { ((c shr it) and 255).toInt() }
    fun mix(a: Long, b: Long, k: Double): Long = parts(a).zip(parts(b)).fold(0L) { n, (x, y) -> (n shl 8) or (x + (y - x) * k).toLong().coerceIn(0, 255) } or 0xFF000000
    private fun vivid(c: Long) = parts(c).let { it.max() - it.min() }
    const val BLACK = 0xFF000000; const val WHITE = 0xFFFFFFFF
    /** [c] hacia [to], lo justo para que se cumpla [ok]. */
    private fun until(c: Long, to: Long, ok: (Long) -> Boolean): Long { for (n in 0..50) mix(c, to, n / 50.0).let { if (ok(it)) return it }; return to }

    /** El color de un motivo sobre un fondo nuevo: hacia [to], sin destacar más de lo que destacaba [was] sobre [old], para que lo de encima se siga leyendo. */
    fun calm(ground: Long?, to: Long, old: Long?, was: Long): Long {
        if (ground == null || old == null) return to
        val top = maxOf(DesignTones.contrast(old, was), 1.15)
        return (50 downTo 0).map { mix(ground, to, it / 50.0) }.first { DesignTones.contrast(it, ground) <= top }
    }

    /** Cinco tonos de oscuro a claro a partir de los colores elegidos, sean los que sean, con contraste de sobra entre los extremos. */
    fun five(colors: List<Long>): List<Long> {
        val l = colors.map { it or 0xFF000000 }.distinct().sortedBy(DesignTones::light)
        val ink = until(l.first(), BLACK) { DesignTones.contrast(it, WHITE) >= 12 }
        val paper = until(l.last(), WHITE) { DesignTones.contrast(it, ink) >= 11 && DesignTones.contrast(it, WHITE) <= 1.25 }
        // En medio, los más vivos; si faltan, versiones más claras del principal.
        val main = l.maxBy(::vivid)
        val own = l.filter { it != ink && it != paper }.sortedByDescending(::vivid).take(3)
        val three = (own + listOf(mix(main, WHITE, 0.35), mix(main, WHITE, 0.7), mix(main, BLACK, 0.3)).take(3 - own.size)).sortedBy(DesignTones::light)
        val strong = until(three[0], ink) { DesignTones.contrast(it, paper) >= 3.4 }
        val soft = until(three[2], paper) { DesignTones.contrast(it, ink) >= 5.2 }
        return listOf(ink, strong, three[1], soft, paper)
    }

    /** A cada color de [used], el de [tones] más parecido en claridad; dos distintos no acaban en el mismo mientras haya sitio. */
    fun match(used: List<Long>, tones: List<Long>): Map<Long, Long> {
        val l = used.distinct().sortedBy(DesignTones::light); val at = tones.map(DesignTones::light)
        val near = l.map { c -> val v = DesignTones.light(c); at.indices.minBy { kotlin.math.abs(at[it].pow13() - v.pow13()) } }.toIntArray()
        // Uno que ya lleva estos tonos se queda igual.
        if (l.size <= tones.size && !l.all { it in tones || it == BLACK || it == WHITE }) {
            for (n in 1..near.lastIndex) near[n] = maxOf(near[n], near[n - 1] + 1)
            for (n in near.indices.reversed()) near[n] = minOf(near[n], tones.size - (near.size - n))
        }
        return l.withIndex().associate { (n, c) -> c to tones[near[n]] }
    }
    /** La claridad como la nota el ojo. */
    private fun Double.pow13() = kotlin.math.cbrt(this)
}

/**
 * «Mi estilo», en Documentos/disenos/mi-estilo/: `estilo.json` y las copias de los logos y de las letras. Como los estilos y las favoritas: lo que no se
 * puede leer no se toma por vacío ni se pisa. Un diseño lleva su propia copia del logo: quitarlo de aquí no lo cambia.
 */
object DesignKit {
    /** Nombre de la carpeta. No es un número de diseño: la lista no lo enseña. */
    const val ID = "mi-estilo"
    const val MAX_COLORS = 12
    const val MAX_LOGOS = 10
    const val MAX_LETTERS = 10
    const val MAX_BACKS = 20
    private const val PROBLEM = "No se puede leer tu estilo ahora. No se ha borrado nada."
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private fun path() = DesignProjects.path(ID, "estilo.json")

    private val _state = MutableStateFlow(Result.success(DesignKitData()))
    val state: StateFlow<Result<DesignKitData>> = _state.asStateFlow()

    fun load(): Result<DesignKitData> = read().also { _state.value = it }

    private fun read(): Result<DesignKitData> {
        if (!AppDisk.exists(path())) return Result.success(DesignKitData())
        val k = AppDisk.readText(path())?.let { t -> runCatching { json.decodeFromString<DesignKitData>(t) }.getOrNull() }
        // Un nombre de archivo raro no puede llevar a otra carpeta.
        if (k == null || k.logos.any { !DesignProjects.safeFile(it.file) || it.width <= 0 || it.height <= 0 } || k.letters.any { !it.safe }) return Result.failure(IllegalStateException(PROBLEM))
        DesignLetters.saw(DesignProjects.dir(ID), k.letters)
        return Result.success(k.copy(backs = k.backs.map { it.copy(back = it.back?.sane()) }))
    }

    /** Devuelve el motivo si no se ha podido cambiar. */
    private fun change(f: (DesignKitData) -> DesignKitData): String? {
        val now = load().getOrElse { return it.message }; val next = f(now)
        if (next == now) return null
        if (!AppDisk.writeText(path(), json.encodeToString(next))) return "No se ha podido guardar tu estilo (¿falta espacio?)."
        _state.value = Result.success(next); return null
    }

    /** Añade [c] o, con [instead], lo pone en el sitio de otro. */
    fun color(c: Long, instead: Long? = null): String? {
        val l = load().getOrElse { return it.message }.colors
        if (c in l && c != instead) return "Ese color ya está."
        if (instead == null && l.size >= MAX_COLORS) return "Ya hay $MAX_COLORS colores. Quita alguno para añadir otro."
        return change { k -> k.copy(colors = if (instead == null) k.colors + c else k.colors.map { if (it == instead) c else it }) }
    }
    fun addBack(b: KitBack): String? {
        val l = load().getOrElse { return it.message }.backs
        return if (b in l) null else if (l.size >= MAX_BACKS) "Ya hay $MAX_BACKS fondos. Quita alguno en «Mi estilo», en el inicio de AllEdit, para guardar otro." else change { it.copy(backs = listOf(b) + it.backs) }
    }
    fun removeBack(b: KitBack): String? = change { it.copy(backs = it.backs - b) }
    fun removeColor(c: Long): String? = change { it.copy(colors = it.colors - c) }
    /** Letra de los títulos ([head]) o del resto: una del sistema, una propia o, sin nada, la que lleve cada diseño. */
    fun font(head: Boolean, f: DesignFont?, own: DesignLetter? = null): String? = change { if (head) it.copy(title = f, titleOwn = own?.name) else it.copy(body = f, bodyOwn = own?.name) }

    /** Lee y copia el archivo de letra [tempPath]. Fuera del hilo principal; hasta [addLetter] no cuenta. El segundo valor son los signos del español que no tiene. */
    fun bringLetter(tempPath: String): Result<Pair<DesignLetter, String>> {
        val file = tempPath.substringAfterLast('/').substringAfterLast('\\')
        fun no(t: String) = Result.failure<Pair<DesignLetter, String>>(IllegalStateException("$file: $t"))
        val size = AppDisk.size(tempPath) ?: return no("no se puede leer.")
        if (size > DesignLetters.MAX_BYTES) return no("ocupa demasiado. Hasta ${DesignLetters.MAX_BYTES / 1_000_000} MB.")
        val b = AppDisk.read(tempPath, 0, size.toInt()) ?: return no("no se puede leer.")
        val f = LetterFile.read(b, file.substringBeforeLast('.')); val missing = if (f == null) null else letterMissing(b, DesignLetters.SPANISH)
        if (f == null || missing == null) return no("no es una letra que se pueda usar. Tiene que ser un archivo .ttf u .otf.")
        val name = "letra-${Store.now()}-${(100_000..999_999).random()}.${f.ext}"
        return if (AppDisk.move(tempPath, DesignProjects.path(ID, name))) Result.success(DesignLetter(f.name, listOf(DesignFace(name, f.weight, f.italic, f.axis))) to missing) else no("no hay sitio para copiarla.")
    }
    /** Apunta una letra ya copiada; si es otra variante de una que ya está (su negrita, su cursiva), se junta con ella. En el hilo de la interfaz. */
    fun addLetter(l: DesignLetter): String? {
        val k = load().getOrNull(); val was = k?.letter(l.name); val new = l.faces.single()
        val problem = when {
            was != null && was.faces.any { it.italic == new.italic && (it.weight == new.weight || it.axis) } -> "«${l.name}» ya está."
            was == null && k != null && k.letters.size >= MAX_LETTERS -> "Ya hay $MAX_LETTERS letras. Quita alguna para añadir otra."
            else -> change { n -> n.copy(letters = if (was == null) n.letters + l else n.letters.map { if (it.name == l.name) it.copy(faces = it.faces + new) else it }) }
        }
        if (problem != null) AppDisk.delete(DesignProjects.path(ID, new.file))
        return problem
    }
    /** Los diseños que la usan llevan su copia; para un estilo guardado, el archivo se queda hasta que se quite. */
    fun removeLetter(l: DesignLetter): String? = change { k -> k.copy(letters = k.letters.filter { it.name != l.name }, titleOwn = k.titleOwn.takeIf { it != l.name }, bodyOwn = k.bodyOwn.takeIf { it != l.name }) }
        .also { if (it == null) DesignLetters.drop(l) }

    /** Copia la foto [tempPath] a la carpeta. Fuera del hilo principal; hasta [addLogo] no cuenta. */
    fun bringLogo(tempPath: String): Result<DesignImage> = DesignProjects.bring(ID, tempPath)
    /** Apunta un logo ya copiado. En el hilo de la interfaz, como los demás cambios: así no se pisan. */
    fun addLogo(img: DesignImage): String? {
        val k = load().getOrNull()
        val problem = if (k != null && k.logos.size >= MAX_LOGOS) "Ya hay $MAX_LOGOS logos. Quita alguno para añadir otro." else change { it.copy(logos = it.logos + img) }
        if (problem != null) AppDisk.delete(DesignProjects.path(ID, img.file))
        return problem
    }
    /** Primero deja de contar y luego se borra: si algo falla a mitad, no queda un logo sin archivo. */
    fun removeLogo(file: String, erase: (String) -> Unit = { AppDisk.delete(it) }): String? = change { k -> k.copy(logos = k.logos.filter { it.file != file }) }.also { if (it == null) erase(DesignProjects.path(ID, file)) }
}
