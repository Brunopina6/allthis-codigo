package com.allthis.ios.data

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Estudio de diseño, entrega D1 (plan en docs/IOS_EDITOR_MULTIMEDIA_PLAN.md). Aquí solo hay datos y cuentas: qué hay en el lienzo y
// cómo cambia. Lo dibuja ui/DesignDraw.kt, el mismo código para la pantalla y para exportar.

@Serializable enum class DesignKind { TEXT, IMAGE, SHAPE }
/** [d]: el contorno en un cuadro de 1000 × 1000 ([ArtPath]); null en las que se dibujan aparte. [ratio]: ancho partido por alto con el que se añade. */
@Serializable enum class DesignShape(val label: String, val d: String? = null, val ratio: Float = 1f) {
    RECT("Rectángulo"), ROUND("Redondeado"), ELLIPSE("Elipse"), TRIANGLE("Triángulo"), STAR("Estrella"), LINE("Línea"),
    HEART("Corazón", "m500 1000c-300-263-500-474-500-705c0-190 130-295 270-295c110 0 190 63 230 158c40-95 120-158 230-158c140 0 270 105 270 295c0 231-200 442-500 705z", 1.053f),
    DIAMOND("Rombo", "m500 0l500 500l-500 500l-500-500z", 1.000f),
    PENTAGON("Pentágono", "m500 0l500 382l-191 618l-618 0l-191-618z", 1.051f),
    HEXAGON("Hexágono", "m1000 500l-250 500l-500 0l-250-500l250-500l500 0z", 1.155f),
    PARALLELOGRAM("Inclinado", "m250 0l750 0l-250 1000l-750 0z", 1.000f),
    TRAPEZOID("Trapecio", "m200 0l600 0l200 1000l-1000 0z", 1.000f),
    HALF("Medio círculo", "m0 1000c0-552 224-1000 500-1000c276 0 500 448 500 1000z", 2.000f),
    QUARTER("Cuarto de círculo", "m0 0c552 0 1000 448 1000 1000l-1000 0z", 1.000f),
    ARCH("Arco", "m0 1000l0-500c0-276 224-500 500-500c276 0 500 224 500 500l0 500z", 1.000f),
    LEAF("Hoja", "m0 0l500 0c276 0 500 224 500 500l0 500l-500 0c-276 0-500-224-500-500z", 1.000f),
    DROP("Gota", "m500 0c150 227 500 409 500 636c0 201-224 364-500 364c-276 0-500-163-500-364c0-227 350-409 500-636z", 0.727f),
    MOON("Luna", "m680 20c-268-73-550 61-647 307c-97 246 25 520 279 629c254 108 554 14 688-216c-183 3-349-100-419-258c-71-159-31-342 99-462z", 0.939f),
    CLOUD("Nube", "m206 988c-107-10-193-129-205-281c-11-153 54-296 157-340c6-170 88-314 203-355c115-42 235 30 296 176c66-27 138-6 192 57c53 64 82 161 76 260c74 82 96 227 54 345c-43 119-138 177-227 138z", 1.438f),
    BLOB1("Mancha suave", "m1000 507c1 92-128 198-212 280c-84 82-198 215-293 213c-95-2-196-144-279-226c-82-82-211-173-216-267c-5-93 105-209 188-294c82-84 208-216 307-213c99 3 201 149 286 234c84 85 218 181 219 273z", 0.957f),
    BLOB2("Mancha alargada", "m1000 515c-1 137-165 331-250 408c-85 77-170 47-260 53c-91 6-201 60-283-17c-82-77-215-308-207-444c8-136 171-287 253-372c82-86 153-134 237-141c83-8 180 10 265 95c85 86 246 280 245 418z", 1.571f),
    BLOB3("Mancha irregular", "m1000 481c5 159-59 431-152 498c-94 68-289-46-409-91c-121-46-244-65-315-181c-70-116-161-408-109-515c52-107 288-101 422-129c133-27 287-104 381-35c94 70 177 295 182 453z", 1.198f),
    FLOWER("Flor", "m500 500c-149-307-166-472 0-500c166 28 149 193 0 500zm0 0c112-322 216-451 354-354c97 138-32 242-354 354zm0 0c307-149 472-166 500 0c-28 166-193 149-500 0zm0 0c322 112 451 216 354 354c-138 97-242-32-354-354zm0 0c149 307 166 472 0 500c-166-28-149-193 0-500zm0 0c-112 322-216 451-354 354c-97-138 32-242 354-354zm0 0c-307 149-472 166-500 0c28-166 193-149 500 0zm0 0c-322-112-451-216-354-354c138-97 242 32 354 354z", 1.000f),
    SCALLOP("Galleta", "m500 33c37-30 86-40 133-28c46 12 83 46 101 91c47-8 95 8 128 42c34 33 50 81 42 128c45 18 79 55 91 101c12 47 2 96-28 133c30 37 40 86 28 133c-12 46-46 83-91 101c8 47-8 95-42 128c-33 34-81 50-128 42c-18 45-55 79-101 91c-47 12-96 2-133-28c-37 30-86 40-133 28c-46-12-83-46-101-91c-47 8-95-8-128-42c-34-33-50-81-42-128c-45-18-79-55-91-101c-12-47-2-96 28-133c-30-37-40-86-28-133c12-46 46-83 91-101c-8-47 8-95 42-128c33-34 81-50 128-42c18-45 55-79 101-91c47-12 96-2 133 28z", 1.000f),
    BURST("Explosión", "m500 0l76 117l115-79l26 138l137-30l-30 137l138 26l-79 115l117 76l-117 76l79 115l-138 26l30 137l-137-30l-26 138l-115-79l-76 117l-76-117l-115 79l-26-138l-137 30l30-137l-138-26l79-115l-117-76l117-76l-79-115l138-26l-30-137l137 30l26-138l115 79z", 1.000f),
    SPARK("Destello", "m500 0c30 350 150 470 500 500c-350 30-470 150-500 500c-30-350-150-470-500-500c350-30 470-150 500-500z", 1.000f),
    STAR8("Estrella de ocho", "m500 0l119 214l235-68l-68 235l214 119l-214 119l68 235l-235-68l-119 214l-119-214l-235 68l68-235l-214-119l214-119l-68-235l235 68z", 1.000f),
    RING("Anillo", "m0 500c0-276 224-500 500-500c276 0 500 224 500 500c0 276-224 500-500 500c-276 0-500-224-500-500zm160 0c0 188 152 340 340 340c188 0 340-152 340-340c0-188-152-340-340-340c-188 0-340 152-340 340z", 1.000f),
    FRAME("Marco", "m0 0l1000 0l0 1000l-1000 0zm80 80l0 840l840 0l0-840z", 1.000f),
    CROSS("Cruz", "m330 0l340 0l0 330l330 0l0 340l-330 0l0 330l-340 0l0-330l-330 0l0-340l330 0z", 1.000f),
    ARROW("Flecha", "m0 300l600 0l0-300l400 500l-400 500l0-300l-600 0z", 1.4f),
    CHEVRON("Punta", "m0 0l600 0l400 500l-400 500l-600 0l400-500z", 1.000f),
    BUBBLE("Bocadillo", "m120 0l760 0c66 0 120 54 120 120l0 510c0 66-54 120-120 120l-460 0l-220 250l20-250l-100 0c-66 0-120-54-120-120l0-510c0-66 54-120 120-120z", 1.000f),
    BUBBLE2("Bocadillo redondo", "m500 0c195 0 373 91 455 234c81 142 51 309-77 428c-128 118-331 166-519 122l-240 216l60-293c-161-108-221-285-149-443c71-158 259-264 470-264z", 0.999f),
    RIBBON("Cinta", "m0 0l1000 0l-120 500l120 500l-1000 0l120-500z", 5f),
    TICKET("Entrada", "m0 0l1000 0l0 320c-99 0-180 81-180 180c0 99 81 180 180 180l0 320l-1000 0l0-320c99 0 180-81 180-180c0-99-81-180-180-180z", 2.2f),
    PENNANT("Banderín", "m0 0l1000 0l0 1000l-500-240l-500 240z", 0.6f),
    WAVE("Ola", "m0 343c170-438 330-438 500-110c170 329 330 329 500-109l0 876l-1000 0z", 3f);
    internal val outlines by lazy { d?.let(ArtPath::outlines).orEmpty() }
}
@Serializable enum class DesignAlign(val label: String) { LEFT("Izquierda"), CENTER("Centro"), RIGHT("Derecha") }

/** Letras del sistema del iPhone, con otras parecidas por si falta la primera. Solo se ofrecen las que tenga el aparato. */
@Serializable enum class DesignFont(val label: String, vararg names: String) {
    SYSTEM("Del sistema"), AVENIR("Avenir Next", "Avenir Next"), HELVETICA("Helvetica", "Helvetica Neue", "Arial"), FUTURA("Futura", "Futura"), GEORGIA("Georgia", "Georgia"),
    DIDOT("Didot", "Didot"), BASKERVILLE("Baskerville", "Baskerville"), TYPEWRITER("Máquina de escribir", "American Typewriter", "Courier New"), COPPERPLATE("Copperplate", "Copperplate"),
    SCRIPT("Caligrafía", "Snell Roundhand", "Segoe Script"), HAND("Escrita a mano", "Noteworthy", "Segoe Print"), MARKER("Rotulador", "Marker Felt"), CHALK("Pizarra", "Chalkboard SE", "Comic Sans MS");
    val families = names.toList()
}

/** Un objeto del lienzo. [x], [y] son su centro; todas las medidas, en píxeles del diseño; los colores, ARGB. */
@Serializable
data class DesignItem(
    val id: Int, val kind: DesignKind, val x: Float, val y: Float, val w: Float, val h: Float,
    val rotation: Float = 0f, val opacity: Float = 1f, val locked: Boolean = false, val color: Long = 0xFF222222,
    val text: String = "", val fontSize: Float = 64f, val bold: Boolean = false, val italic: Boolean = false, val align: DesignAlign = DesignAlign.CENTER,
    val shape: DesignShape = DesignShape.RECT,
    /** Archivo de la imagen dentro de la carpeta del diseño (copia exacta) y sus medidas. */
    val file: String? = null, val fileW: Int = 0, val fileH: Int = 0,
    /** Segundo color de un degradado, que avanza en la dirección [gradient] (grados: 0 = hacia la derecha, 90 = hacia abajo). */
    val color2: Long? = null, val gradient: Float = 0f,
    val font: DesignFont = DesignFont.SYSTEM,
    /** Hueco extra entre letras, en partes de la letra. [line]: alto de línea en veces la letra; 0 = el de la letra elegida. */
    val spacing: Float = 0f, val line: Float = 0f,
    /** Los del mismo número se eligen y se mueven juntos; 0 = suelto. */
    val group: Int = 0,
    /** Encuadre de una foto en su marco: siempre lo llena; [zoom] la acerca y [panX], [panY] (−1 a 1) eligen qué parte se ve. */
    val zoom: Float = 1f, val panX: Float = 0f, val panY: Float = 0f,
    /** Texto que se queda en su sitio: alto que puede ocupar y letra que lleva si cabe. Con más texto, la letra baja. 0 = crece lo que haga falta. */
    val room: Float = 0f, val roomFont: Float = 0f,
    /** Al cambiar de alto, el texto conserva su borde de arriba (párrafos bajo un título) en vez de su centro. */
    val top: Boolean = false,
    /** Letra traída por la persona: manda sobre [font]. */
    val own: DesignLetter? = null,
    /** Dibujo del catálogo ([ArtShelf]) en vez de una forma. [color]: el de un icono o el de la ropa de una ilustración; [ink]: el de sus líneas (null = negro). */
    val art: String? = null, val ink: Long? = null,
    /** Vuelto de izquierda a derecha. */
    val mirror: Boolean = false,
    /** Efectos. [edge]: grosor del contorno, por fuera; [soft]: desenfoque. Los dos, en partes de [unit]. */
    val shadow: DesignShadow? = null, val edge: Float = 0f, val edgeColor: Long = 0xFFFFFFFF, val soft: Float = 0f,
    /** Texto en curva, en una sola línea: radio en píxeles; por encima de cero, como un arco; por debajo, como una sonrisa; 0 = recto. [room] es entonces el largo que puede ocupar. */
    val bend: Float = 0f,
    /** Cómo se junta con lo que tiene debajo. */
    val mix: TopMix = TopMix.NORMAL,
    /** Lo que dice un código QR ([DesignCode]). [color]: el de los cuadros; [ink]: el de su fondo (null = blanco). */
    val code: String? = null,
    /** Un dibujo hecho a mano, en vez de una forma. */
    val trace: DesignTrace? = null,
    /** Palabras de un texto con un estilo distinto del resto. */
    val runs: List<DesignRun> = emptyList(),
    /** Lo que se ve de la foto: una máscara de la carpeta del proyecto ([PhotoCuts]); null = entera. */
    val cut: String? = null,
    /** Dónde está lo que se ve de la foto con [cut]; null, no se sabe o está entera. */
    val shown: CutBox? = null,
    /** Luz y color propios de la foto; null = como es. */
    val light: ItemLight? = null,
    /** Sombra y reflejo de la foto en el suelo que pisa. */
    val floor: ItemFloor? = null,
    /** Perspectiva de la foto; null = de frente. */
    val tilt: ItemTilt? = null,
    /** Clonado y borrado en la propia foto: [file] es entonces la copia retocada. */
    val mend: ItemMend? = null,
) {
    /** Lleva algo que una versión anterior de AllThis no sabría dibujar. */
    val fresh get() = bent || mix != TopMix.NORMAL || code != null || trace != null || runs.isNotEmpty() || cut != null || light != null || floor != null || tilt != null || mend != null

    /** La foto que lleva, con su recorte. */
    val image: DesignImage? get() = file?.let { DesignImage(it, fileW, fileH, cut) }

    /** Hueco de una plantilla que espera una foto. */
    val empty get() = kind == DesignKind.IMAGE && file == null

    /** Escala de la foto y dónde cae su esquina respecto a la del marco. Sin recortar, la foto y el marco coinciden. */
    fun crop(): Triple<Float, Float, Float> {
        val s = maxOf(w / maxOf(1, fileW), h / maxOf(1, fileH)) * zoom
        return Triple(s, -(fileW * s - w) / 2 * (1 + panX), -(fileH * s - h) / 2 * (1 + panY))
    }

    /** Otra foto en el mismo marco, centrada. */
    fun with(img: DesignImage) = copy(file = img.file, fileW = img.width, fileH = img.height, zoom = 1f, panX = 0f, panY = 0f, cut = null, shown = null, mend = null, floor = floor?.copy(lift = 0f)?.sane())

    /** Sus colores se pueden cambiar. Una foto y una pegatina llevan los suyos; un código QR, aparte, para que se siga leyendo. */
    val painted get() = kind != DesignKind.IMAGE && code == null && art?.startsWith(ArtKind.STICKER.prefix) != true
    fun title(): String = when (kind) { DesignKind.TEXT -> "Texto: ${Designs.cut(text.replace('\n', ' '), 30).ifBlank { "vacío" }}"; DesignKind.IMAGE -> if (empty) "Hueco de foto" else if (cut != null) "Recorte" else "Imagen"; DesignKind.SHAPE -> if (code != null) "Código QR" else if (trace != null) "Dibujo a mano" else if (art != null) ArtShelf.find(art)?.name ?: "Dibujo" else shape.label }

    /** Medio ancho y medio alto del rectángulo recto que lo contiene ya girado. */
    fun halfBounds(): Pair<Float, Float> {
        val r = rotation * PI / 180; val c = abs(cos(r)); val s = abs(sin(r))
        return ((w * c + h * s) / 2).toFloat() to ((w * s + h * c) / 2).toFloat()
    }

    /** ¿Está el punto dentro? Con [slop] de margen, para acertar con el dedo en algo pequeño. */
    fun hits(px: Float, py: Float, slop: Float = 0f): Boolean { val (lx, ly) = local(px, py); DesignArc.of(this)?.let { return it.holds((if (mirror) -lx else lx).toFloat() + it.w / 2, ly.toFloat() + it.h / 2, slop) }
        // Un trazo grande tiene mucho hueco: lo que se vea a través se puede tocar.
        if (trace != null) { val k = 2 / (w / trace.w + h / trace.h); return trace.near((((if (mirror) -lx else lx) / w + 0.5) * trace.w).toFloat(), ((ly / h + 0.5) * trace.h).toFloat(), slop * k) }
        // Inclinada, se toca donde se ve.
        lens?.inverse()?.let { l -> val x = if (mirror) -lx else lx; if (l.w(x, ly) <= 0) return false; val (a, b) = l.map(x, ly); return abs(a) <= w / 2 + slop && abs(b) <= h / 2 + slop }
        return abs(lx) <= w / 2 + slop && abs(ly) <= h / 2 + slop }
    /** Cuánto se sale de su caja un dibujo a mano. */
    val spill get() = trace?.let { if (it.sound) it.spill * maxOf(w / it.w, h / it.h) else 0f } ?: 0f
    /** Como [hits], pero un dibujo a mano ya elegido se arrastra desde cualquier punto de su caja: acertar en la línea cuesta. */
    fun holds(px: Float, py: Float): Boolean { if (trace == null) return hits(px, py); val (lx, ly) = local(px, py); return abs(lx) <= w / 2 && abs(ly) <= h / 2 }

    /** El punto visto desde el centro del objeto, sin su giro. */
    private fun local(px: Float, py: Float): Pair<Double, Double> {
        val r = -rotation * PI / 180; val dx = px - x; val dy = py - y
        return dx * cos(r) - dy * sin(r) to dx * sin(r) + dy * cos(r)
    }

    /** ¿Hay dibujo en ese punto? Como [hits], pero con el contorno de la forma: la esquina de una elipse está vacía. */
    fun covers(px: Float, py: Float): Boolean {
        // Un dibujo del catálogo tiene huecos y muchos colores: no cuenta como fondo de un texto.
        if (art != null || code != null || trace != null || w <= 0 || h <= 0 || !hits(px, py)) return false
        val (gx, gy) = local(px, py).let { (a, b) -> (if (mirror) -a else a) to b }; val (lx, ly) = lens?.inverse()?.map(gx, gy) ?: (gx to gy); val u = lx / w; val v = ly / h
        return when (shape) {
            DesignShape.RECT, DesignShape.LINE -> true
            DesignShape.ROUND -> { val r = minOf(w, h) * 0.18; val a = abs(lx) - (w / 2 - r); val b = abs(ly) - (h / 2 - r); a <= 0 || b <= 0 || a * a + b * b <= r * r }
            DesignShape.ELLIPSE -> u * u + v * v <= 0.25
            DesignShape.TRIANGLE -> abs(u) <= (v + 0.5) / 2
            DesignShape.STAR -> Designs.star.indices.count { n -> val (ax, ay) = Designs.star[n]; val (bx, by) = Designs.star[(n + 1) % 10]; (ay > v) != (by > v) && u < (bx - ax) * (v - ay) / (by - ay) + ax } % 2 == 1
            else -> ArtPath.inside(shape.outlines, ((u + 0.5) * 1000).toFloat(), ((v + 0.5) * 1000).toFloat())
        }
    }
}

/** Dónde va una foto que se ha pedido: el marco [id] de la página [page]; con [id] null, un objeto nuevo. [file]: la que tiene el marco al pedirla; los números se reutilizan, y así no se confunde con otro. */
data class DesignSpot(val id: Int?, val file: String?, val page: Int = 0, /** Un logo: entra pequeño y en una esquina. */ val logo: Boolean = false, /** Un recorte copiado: entra con el aspecto que tenía. */ val paste: DesignItem? = null)

/** El hueco vacío más grande de la primera página que tenga alguno: qué página es y qué objeto. */
internal fun List<DesignPage>.hole(): Pair<Int, DesignItem>? = withIndex().firstNotNullOfOrNull { (n, p) -> p.items.filter { it.empty }.maxByOrNull { it.w * it.h }?.let { n to it } }

/** El lienzo. [background] null = transparente. La lista va de atrás hacia delante. */
@Serializable
data class DesignPage(val width: Int, val height: Int, val background: Long? = 0xFFFFFFFF, val items: List<DesignItem> = emptyList(),
    /** Segundo color del fondo, si es un degradado. */
    val background2: Long? = null, val gradient: Float = 90f,
    /** Número propio de la página dentro del diseño: no cambia al ordenarlas. */
    val pid: Int = 0,
    /** Motivo o textura sobre el color del fondo. */
    val back: DesignBack? = null,
    /** Lo que se ve en el vídeo del diseño, en partes de [VideoTime.SECOND]; null, lo de siempre ([DesignMovie.PAGE]). */
    val time: Long? = null,
    /** Cómo entra en el vídeo, mientras sale la anterior; null, de golpe. En la primera no cuenta. */
    val pass: VideoPass? = null,
    /** Cómo se repartieron sus fotos la última vez. Solo para el panel: lo que se ve son los sitios de cada una. */
    val collage: CollageLook? = null) {
    fun item(id: Int?) = items.firstOrNull { it.id == id }
    /** Nombre de cada objeto; los que se llaman igual van numerados, para distinguirlos sin verlos. */
    fun titles(): Map<Int, String> = items.groupBy { it.title() }.flatMap { (t, l) -> l.sortedBy { it.id }.mapIndexed { n, i -> i.id to if (l.size == 1) t else "$t, ${n + 1} de ${l.size}" } }.toMap()
    private fun nextId() = (items.maxOfOrNull { it.id } ?: 0) + 1

    fun plus(i: DesignItem): DesignPage = copy(items = items + i.copy(id = nextId()))
    /** Cambia un objeto. Uno bloqueado solo se puede desbloquear. */
    fun edit(id: Int, f: (DesignItem) -> DesignItem): DesignPage = copy(items = items.map { if (it.id != id) it else if (it.locked) it.copy(locked = f(it).locked) else Designs.sane(f(it).copy(id = id)) })
    /** Pone una foto: en el marco [into] si sigue ahí, con la foto que tenía, y no está fijado; si no, como objeto nuevo. */
    fun photo(img: DesignImage, into: DesignSpot?): DesignPage = if (into?.id != null && holds(into)) edit(into.id) { it.with(img) } else if (into?.paste != null) plus(Designs.paste(this, into.paste, img)) else plus(Designs.image(this, img.file, img.width, img.height).let { if (into?.logo == true) Designs.corner(this, it) else it })
    /** ¿Sigue aquí el marco [s]? Los números de los objetos se repiten entre páginas: cuenta también la suya. */
    fun holds(s: DesignSpot) = s.page == pid && item(s.id)?.let { it.kind == DesignKind.IMAGE && !it.locked && it.file == s.file } == true
    fun minus(id: Int): DesignPage = if (item(id)?.locked == true) this else copy(items = items.filter { it.id != id }).tidy()
    fun duplicate(id: Int): DesignPage = item(id)?.let { i ->
        val d = minOf(width, height) * 0.04f
        val at = items.indexOf(i)
        copy(items = items.take(at + 1) + i.copy(id = nextId(), x = i.x + d, y = i.y + d, locked = false) + items.drop(at + 1))
    } ?: this

    /** Un puesto hacia delante (+1) o hacia atrás (−1); con [all], hasta el final. */
    fun order(id: Int, up: Boolean, all: Boolean = false): DesignPage {
        val from = items.indexOfFirst { it.id == id }; if (from < 0 || items[from].locked) return this
        val to = if (all) (if (up) items.lastIndex else 0) else (from + if (up) 1 else -1).coerceIn(0, items.lastIndex)
        return if (to == from) this else copy(items = items.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** El de más adelante bajo el dedo. Los bloqueados también se eligen (para poder desbloquearlos) si no hay otro. */
    fun at(px: Float, py: Float, slop: Float = 0f): DesignItem? =
        items.lastOrNull { !it.locked && it.hits(px, py) } ?: items.lastOrNull { !it.locked && it.hits(px, py, slop) } ?: items.lastOrNull { it.hits(px, py) }
}

/** Sitio donde se queda un objeto al moverlo y las guías que hay que pintar. */
data class DesignSnap(val x: Float, val y: Float, val guideX: Float? = null, val guideY: Float? = null)

data class DesignSize(val label: String, val width: Int, val height: Int)

object Designs {
    /** Puntas de la estrella, desde su centro y en partes de su ancho y su alto. */
    val star: List<Pair<Double, Double>> = List(10) { n -> val r = if (n % 2 == 0) 0.5 else 0.2; val a = -PI / 2 + n * PI / 5; r * cos(a) to r * sin(a) }
    const val MIN_SIDE = 64
    /** Más grande no se deja hasta medir la memoria en el iPhone (16 MP son 64 MB al exportar). */
    const val MAX_PIXELS = 16_000_000L
    /** Lado máximo: un JPEG no admite más de 65 535 y los objetos se colocan hasta 20 000. */
    const val MAX_SIDE = 16_000
    const val MIN_ITEM = 8f
    /** Hasta dónde se puede llevar un objeto, contado desde la esquina del lienzo. */
    const val FAR = 20_000f
    const val MAX_TEXT = 2_000

    val sizes = listOf(
        DesignSize("Publicación cuadrada", 1080, 1080), DesignSize("Publicación vertical", 1080, 1350), DesignSize("Historia", 1080, 1920),
        DesignSize("Presentación", 1920, 1080), DesignSize("Invitación 5 × 7 pulgadas", 1500, 2100), DesignSize("Tarjeta 85 × 55 mm", 1004, 650),
        DesignSize("Cartel A4", 2480, 3508),
    )

    /** Motivo por el que no vale ese tamaño, o null. */
    fun sizeProblem(w: Int?, h: Int?): String? = when {
        w == null || h == null -> "Escribe el ancho y el alto en píxeles."
        w < MIN_SIDE || h < MIN_SIDE -> "Cada lado tiene que medir al menos $MIN_SIDE píxeles."
        w > MAX_SIDE || h > MAX_SIDE -> "Cada lado puede medir como mucho $MAX_SIDE píxeles."
        w.toLong() * h > MAX_PIXELS -> "Es demasiado grande. Por ahora, hasta ${MAX_PIXELS / 1_000_000} millones de píxeles (por ejemplo, 4000 × 4000)."
        else -> null
    }

    /** Las primeras [max] letras sin partir un emoji: medio emoji no se puede escribir en el iPhone y el diseño no se guardaría. */
    fun cut(t: String, max: Int): String = t.take(max).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }

    private fun ok(v: Float, or: Float) = if (v.isNaN() || v.isInfinite()) or else v

    /** Límites de cada objeto: un proyecto dañado o un gesto brusco no pueden pedir algo imposible de dibujar. */
    fun sane(i: DesignItem): DesignItem = i.copy(
        x = ok(i.x, 0f).coerceIn(-FAR, FAR), y = ok(i.y, 0f).coerceIn(-FAR, FAR),
        w = ok(i.w, 100f).coerceIn(MIN_ITEM, 20_000f), h = ok(i.h, 100f).coerceIn(MIN_ITEM, 20_000f),
        rotation = angle(ok(i.rotation, 0f)), opacity = ok(i.opacity, 1f).coerceIn(0f, 1f), fontSize = ok(i.fontSize, 64f).coerceIn(6f, 2_000f), text = cut(i.text, MAX_TEXT),
        gradient = angle(ok(i.gradient, 0f)), spacing = ok(i.spacing, 0f).coerceIn(-0.1f, 1f), line = ok(i.line, 0f).let { if (it <= 0f) 0f else it.coerceIn(0.7f, 3f) }, group = maxOf(0, i.group),
        zoom = ok(i.zoom, 1f).coerceIn(1f, 5f), panX = ok(i.panX, 0f).coerceIn(-1f, 1f), panY = ok(i.panY, 0f).coerceIn(-1f, 1f), room = ok(i.room, 0f).coerceIn(0f, 20_000f), roomFont = ok(i.roomFont, 0f).coerceIn(0f, 2_000f),
        edge = ok(i.edge, 0f).coerceIn(0f, DesignLook.MAX_EDGE), soft = ok(i.soft, 0f).coerceIn(0f, DesignLook.MAX_SOFT),
        shadow = i.shadow?.let { s -> s.copy(alpha = ok(s.alpha, 0.35f).coerceIn(0f, 1f), blur = ok(s.blur, 0f).coerceIn(0f, DesignLook.MAX_BLUR), angle = angle(ok(s.angle, 0f)), distance = ok(s.distance, 0f).coerceIn(0f, DesignLook.MAX_FAR)) },
        art = i.art?.takeIf { i.kind == DesignKind.SHAPE && ArtShelf.valid(it) },
        // Si deja de poder curvarse, el largo que tenía permitido no le vale de alto.
        bend = ok(i.bend, 0f).let { if (i.kind != DesignKind.TEXT || it == 0f || i.text.length > DesignArc.LONGEST) 0f else if (it > 0) it.coerceIn(1f, 100_000f) else it.coerceIn(-100_000f, -1f) },
        // Un código vacío o un trazo estropeado se quedan como están, sin dibujarse: cambiados por un rectángulo taparían el diseño y se perderían.
        code = i.code?.takeIf { i.kind == DesignKind.SHAPE }?.let { cut(it, DesignCode.MAX) },
        trace = i.trace?.takeIf { i.kind == DesignKind.SHAPE && i.code == null },
        mend = i.mend?.takeIf { i.kind == DesignKind.IMAGE && !i.empty }, cut = i.cut?.takeIf { i.kind == DesignKind.IMAGE && !i.empty }, shown = i.shown?.takeIf { i.cut != null && it.sound }, light = i.light?.takeIf { i.kind == DesignKind.IMAGE && !i.empty }?.sane(), floor = i.floor?.takeIf { i.kind == DesignKind.IMAGE && !i.empty }?.sane(), tilt = i.tilt?.takeIf { i.kind == DesignKind.IMAGE && !i.empty }?.sane(),
        runs = if (i.kind == DesignKind.TEXT) DesignWords.sane(i.runs, cut(i.text, MAX_TEXT)) else emptyList(),
    ).let { if (it.bend == 0f && i.bent) it.copy(room = 0f, roomFont = 0f) else it }
        // Un código que no es cuadrado o está del revés no se lee.
        .let { if (it.code != null) it.copy(h = it.w, art = null, shape = DesignShape.RECT, color2 = null, mirror = false) else if (it.trace != null) it.copy(art = null, shape = DesignShape.RECT) else it }

    /** [i] a [f] veces su tamaño, sin deformarse aunque llegue a un límite. En un texto crece también la letra. */
    fun scaled(i: DesignItem, f: Float): DesignItem {
        var lo = MIN_ITEM / minOf(i.w, i.h); var hi = 20_000f / maxOf(i.w, i.h)
        if (i.kind == DesignKind.TEXT) { lo = maxOf(lo, 6f / i.fontSize); hi = minOf(hi, 2_000f / i.fontSize) }
        val k = ok(f, 1f).coerceIn(minOf(lo, 1f), maxOf(hi, 1f))
        return if (i.kind == DesignKind.TEXT) i.copy(w = i.w * k, h = i.h * k, fontSize = i.fontSize * k, room = i.room * k, roomFont = i.roomFont * k, bend = i.bend * k) else i.copy(w = i.w * k, h = i.h * k)
    }

    /** El recorte copiado [i], con su foto ya en [img], en el centro y del tamaño de una foto nueva. Conserva giro, contorno, sombra y lo demás. */
    fun paste(p: DesignPage, i: DesignItem, img: DesignImage): DesignItem {
        val (bw, bh) = i.halfBounds(); val k = minOf(p.width * 0.35f / bw, p.height * 0.35f / bh)
        return sane(scaled(i, k).copy(x = p.width / 2f, y = p.height / 2f, file = img.file, fileW = img.width, fileH = img.height, cut = i.cut, mend = null, group = 0, locked = false))
    }

    /** [i] pequeño, abajo a la derecha y con margen: donde suele ir un logo. */
    fun corner(p: DesignPage, i: DesignItem): DesignItem {
        val s = minOf(p.width, p.height).toFloat(); val k = s * 0.24f / maxOf(i.w, i.h); val m = s * 0.05f; val w = i.w * k; val h = i.h * k
        return i.copy(w = w, h = h, x = p.width - m - w / 2, y = p.height - m - h / 2)
    }

    /** Pega [i] a un lado del lienzo o lo centra; −1, 0 o 1 en cada sentido, null para dejarlo como está. */
    fun placed(p: DesignPage, i: DesignItem, across: Int? = null, down: Int? = null): DesignItem {
        val b = i.sight
        fun at(side: Int, from: Float, to: Float, total: Int) = when (side) { -1 -> -from; 1 -> total - to; else -> (total - from - to) / 2 }
        return i.copy(x = across?.let { at(it, b.left, b.right, p.width) } ?: i.x, y = down?.let { at(it, b.top, b.bottom, p.height) } ?: i.y)
    }

    /** Colores con nombre (el que dice VoiceOver). */
    val colors: List<Pair<String, Long>> = listOf(
        "Negro" to 0xFF1A1A1A, "Gris oscuro" to 0xFF555555, "Gris" to 0xFF9A9A9A, "Gris claro" to 0xFFE2E2E2, "Blanco" to 0xFFFFFFFF, "Crema" to 0xFFFAF1DD,
        "Amarillo" to 0xFFF4C430, "Naranja" to 0xFFEE8434, "Coral" to 0xFFEF6F6C, "Rojo" to 0xFFC62828, "Granate" to 0xFF6D1B2E, "Rosa" to 0xFFF2A7C3,
        "Violeta" to 0xFF7E57C2, "Azul marino" to 0xFF1B2F55, "Azul" to 0xFF2F6FDE, "Azul claro" to 0xFFA9D3F5, "Turquesa" to 0xFF2A9D8F, "Verde" to 0xFF3F6E46, "Verde claro" to 0xFFBFD8B8, "Marrón" to 0xFF7A5236,
    )

    /** Combinaciones propias, para no elegir colores a ciegas. */
    val palettes: List<Pair<String, List<Long>>> = listOf(
        "Verano" to listOf(0xFFFFF4E0, 0xFFFFC857, 0xFFFF7F51, 0xFF2EC4B6, 0xFF14505C), "Bosque" to listOf(0xFFF3F1E7, 0xFFBFCBA8, 0xFF6B8F5E, 0xFF2F4F3A, 0xFFB5651D),
        "Mar" to listOf(0xFFEFF7FA, 0xFF9AD1E3, 0xFF3A86B8, 0xFF1D3F66, 0xFFF2C879), "Noche" to listOf(0xFF12122B, 0xFF2E2A5A, 0xFF6C5CB8, 0xFFE6C86E, 0xFFF5F3FF),
        "Dulce" to listOf(0xFFFFF5F7, 0xFFF9C6D3, 0xFFE58FA8, 0xFF9C5C7C, 0xFF5B3A54), "Tierra" to listOf(0xFFF7EFE5, 0xFFE0BE95, 0xFFC07F4F, 0xFF7B4A2E, 0xFF38302B),
        "Elegante" to listOf(0xFFFAF8F3, 0xFFD9CBA8, 0xFFB08D46, 0xFF3B3B3B, 0xFF141414), "Fiesta" to listOf(0xFFFFFFFF, 0xFFFFD23F, 0xFFEE4266, 0xFF3BCEAC, 0xFF540D6E),
    )

    fun hex(c: Long) = "#" + (c and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')
    /** «#3F6E46» o «3F6E46»; null si no es un color. */
    fun parseHex(t: String): Long? = t.trim().removePrefix("#").takeIf { s -> s.length == 6 && s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' } }?.let { 0xFF000000 or it.toLong(16) }
    fun colorName(c: Long) = colors.firstOrNull { it.second == c }?.first ?: hex(c)
    /** Segundo color de partida para un degradado: el mismo, más claro o más oscuro. */
    fun partner(c: Long): Long {
        val to = if (dark(c)) 255 else 0
        fun mix(shift: Int): Long { val v = ((c shr shift) and 255).toInt(); return (v + (to - v) * 0.45f).toLong() }
        return 0xFF000000 or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    /** ¿Se lee mejor en blanco lo que vaya encima? */
    fun dark(c: Long) = 0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255) < 140

    /** Entre −180 y 180. */
    fun angle(a: Float): Float { val r = ((a % 360) + 360) % 360; return if (r > 180) r - 360 else r }

    /** Al girar con los dedos, se queda recto cerca de cada 45°. */
    fun snapAngle(a: Float, tolerance: Float = 3f): Float { val near = kotlin.math.round(a / 45f) * 45f; return angle(if (abs(a - near) <= tolerance) near else a) }

    /**
     * Ajuste al mover [id] a [x], [y]: bordes y centro del lienzo y de los demás objetos. [tolerance] en píxeles del diseño (la pantalla
     * la calcula para que sean siempre los mismos puntos bajo el dedo).
     */
    fun snap(p: DesignPage, id: Int, x: Float, y: Float, tolerance: Float): DesignSnap {
        // Lo que se ajusta es lo que se ve, que inclinado puede no estar centrado.
        val b = p.item(id)?.sight ?: return DesignSnap(x, y); val s = snap(p, setOf(id), x + b.x, y + b.y, b.w / 2, b.h / 2, tolerance)
        return DesignSnap(s.x - b.x, s.y - b.y, s.guideX, s.guideY)
    }

    /** Lo mismo para varios: [x], [y] es el centro del conjunto y [hw], [hh] la mitad de sus medidas. */
    fun snap(p: DesignPage, ids: Set<Int>, x: Float, y: Float, hw: Float, hh: Float, tolerance: Float): DesignSnap {
        val others = p.items.filter { it.id !in ids }
        fun best(at: Float, half: Float, lines: List<Float>): Pair<Float, Float?> {
            var move = Float.MAX_VALUE; var line: Float? = null
            for (l in lines) for (edge in floatArrayOf(0f, -half, half)) { val d = l - (at + edge); if (abs(d) <= tolerance && abs(d) < abs(move)) { move = d; line = l } }
            return if (line == null) at to null else (at + move) to line
        }
        val (sx, gx) = best(x, hw, listOf(p.width / 2f, 0f, p.width.toFloat()) + others.flatMap { val b = it.sight; listOf(it.x + b.x, it.x + b.left, it.x + b.right) })
        val (sy, gy) = best(y, hh, listOf(p.height / 2f, 0f, p.height.toFloat()) + others.flatMap { val b = it.sight; listOf(it.y + b.y, it.y + b.top, it.y + b.bottom) })
        return DesignSnap(sx, sy, gx, gy)
    }

    /** Objeto nuevo en el centro, con un tamaño proporcionado al lienzo. */
    fun text(p: DesignPage, text: String): DesignItem { val f = minOf(p.width, p.height) * 0.08f; return DesignItem(0, DesignKind.TEXT, p.width / 2f, p.height / 2f, p.width * 0.8f, f * 1.4f, text = text, fontSize = f, bold = true, color = if (p.background?.let(::dark) == true) 0xFFFFFFFF else 0xFF1A1A1A) }
    fun shape(p: DesignPage, s: DesignShape): DesignItem { val m = minOf(p.width, p.height) * 0.35f; return DesignItem(0, DesignKind.SHAPE, p.width / 2f, p.height / 2f, if (s == DesignShape.LINE) m * 1.6f else if (s.ratio >= 1) m else m * s.ratio, if (s == DesignShape.LINE) m * 0.03f + MIN_ITEM else if (s.ratio >= 1) m / s.ratio else m, shape = s, color = 0xFF3F6E46) }
    /** Un dibujo del catálogo. Una ilustración entra más grande que un icono. */
    fun art(p: DesignPage, a: Art): DesignItem {
        val k = minOf(p.width, p.height) * (if (a.kind == ArtKind.DRAWING) 0.6f else 0.3f) / maxOf(a.w, a.h)
        return DesignItem(0, DesignKind.SHAPE, p.width / 2f, p.height / 2f, a.w * k, a.h * k, art = a.id, color = if (a.kind == ArtKind.DRAWING) 0xFFEF6F6C else 0xFF3F6E46)
    }
    /** Otro dibujo en el mismo sitio, con el mismo giro y ocupando lo mismo. */
    fun swap(i: DesignItem, a: Art): DesignItem { val k = maxOf(i.w, i.h) / maxOf(a.w, a.h); return i.copy(art = a.id, w = a.w * k, h = a.h * k) }
    /** Una forma en el sitio de otra cosa, con su proporción: una línea no sale cuadrada. */
    fun swap(p: DesignPage, i: DesignItem, s: DesignShape): DesignItem { if (i.art == null) return i.copy(shape = s); val n = shape(p, s); val k = maxOf(i.w, i.h) / maxOf(n.w, n.h); return i.copy(art = null, shape = s, w = n.w * k, h = maxOf(MIN_ITEM, n.h * k)) }
    fun image(p: DesignPage, file: String, w: Int, h: Int): DesignItem {
        val k = minOf(p.width * 0.7f / w, p.height * 0.7f / h)
        return DesignItem(0, DesignKind.IMAGE, p.width / 2f, p.height / 2f, w * k, h * k, file = file, fileW = w, fileH = h)
    }
}
