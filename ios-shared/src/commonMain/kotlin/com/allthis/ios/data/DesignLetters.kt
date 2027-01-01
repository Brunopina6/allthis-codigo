package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

// Estudio de diseño, entrega D5: archivos de letra (.ttf y .otf) que trae la persona.

/** Un archivo de letra ya copiado. [weight]: 400 la normal, 700 la negrita. [axis]: archivo variable, que lleva dentro la normal y la negrita. */
@Serializable
data class DesignFace(val file: String, val weight: Int = 400, val italic: Boolean = false, val axis: Boolean = false)

/** Una letra propia con sus variantes. Un texto la lleva entera: así un diseño sabe qué archivos necesita. */
@Serializable
data class DesignLetter(val name: String, val faces: List<DesignFace>) {
    val safe get() = name.isNotBlank() && faces.isNotEmpty() && faces.all { DesignLetters.safeFile(it.file) }
}

/** De [text], los signos que no tiene la letra [bytes]; null si el archivo no se puede abrir como letra. */
internal expect fun letterMissing(bytes: ByteArray, text: String): String?

/** Elegir archivos de letra en Archivos. iOS entrega copias temporales: el original no se toca. Lista vacía si se cancela. */
internal expect object LetterPicker { fun pick(onPicked: (List<String>) -> Unit) }

/** Lo que dice un archivo de letra de sí mismo. */
internal data class LetterFile(val name: String, val weight: Int, val italic: Boolean, val axis: Boolean, val ext: String) {
    companion object {
        /** Null si [b] no es un .ttf o un .otf. Todo lo que se lee del archivo puede estar mal: un índice fuera de sitio es «no vale». */
        fun read(b: ByteArray, fallback: String): LetterFile? = runCatching {
            fun u16(at: Int) = ((b[at].toInt() and 255) shl 8) or (b[at + 1].toInt() and 255)
            fun u32(at: Int) = (u16(at).toLong() shl 16) or u16(at + 2).toLong()
            fun int(at: Int) = u32(at).also { require(it in 0 until b.size) }.toInt()
            val ext = when (u32(0)) { 0x00010000L, 0x74727565L -> "ttf"; 0x4F54544FL -> "otf"; else -> return null }
            val tables = (0 until u16(4)).associate { n -> val r = 12 + n * 16; b.decodeToString(r, r + 4) to int(r + 8) }
            // Nombre de la familia: el 16 junta todas las variantes; si no está, el 1.
            val name = tables["name"]?.let { t ->
                val from = t + u16(t + 4)
                (0 until u16(t + 2)).map { t + 6 + it * 12 }.filter { u16(it + 6) == 16 || u16(it + 6) == 1 }
                    .sortedWith(compareBy({ if (u16(it + 6) == 16) 0 else 1 }, { when (u16(it)) { 3 -> 0; 0 -> 1; else -> 2 } }, { if (u16(it + 4) == 0x409) 0 else 1 })).take(40)
                    .firstNotNullOfOrNull { r ->
                        val at = from + u16(r + 10); val size = minOf(u16(r + 8), 400)
                        (if (u16(r) == 1) CharArray(size) { (b[at + it].toInt() and 255).toChar() }.concatToString() else CharArray(size / 2) { u16(at + it * 2).toChar() }.concatToString())
                            .filter { !it.isISOControl() }.trim().takeIf { it.isNotEmpty() }
                    }
            } ?: fallback
            val os2 = tables["OS/2"]; val head = tables["head"] ?: return null
            val italic = (os2 != null && u16(os2 + 62) and 1 != 0) || u16(head + 44) and 2 != 0
            val weight = os2?.let { u16(it + 4) }?.takeIf { it in 1..1000 } ?: if (u16(head + 44) and 1 != 0) 700 else 400
            val axis = tables["fvar"]?.let { t -> (0 until u16(t + 8)).any { n -> val a = t + u16(t + 4) + n * u16(t + 10); b.decodeToString(a, a + 4) == "wght" && u16(a + 4) <= 400 && u16(a + 12) >= 700 } } ?: false
            LetterFile(Designs.cut(name, 40).ifBlank { "Letra" }, if (axis) 400 else weight, italic, axis, ext)
        }.getOrNull()
    }
}

/**
 * Dónde está cada archivo de letra. El nombre es único y las copias son iguales, así que vale cualquiera de las carpetas en que se haya
 * visto: la de «Mi estilo», la de un diseño, la de una foto o la de un vídeo.
 */
object DesignLetters {
    const val MAX_BYTES = 10_000_000L
    /** Lo que hace falta para escribir en español. */
    const val SPANISH = "abcxyzABCXYZñÑáéíóúüÁÉÍÓÚ¿¡0123456789€"
    private val seen = MutableStateFlow(emptyMap<String, Set<String>>())

    internal fun safeFile(f: String) = f.startsWith("letra-") && f.substringAfterLast('.') in setOf("ttf", "otf") && f.substringBeforeLast('.').all { it.isLetterOrDigit() || it == '-' }
    internal fun used(pages: List<DesignPage>) = pages.flatMap { p -> p.items.mapNotNull { it.own } }.distinct()
    /** [dir]: la carpeta entera, no solo su nombre. */
    internal fun saw(dir: String, letters: List<DesignLetter>) {
        val files = letters.flatMap { l -> l.faces.map { it.file } }.toSet(); if (files.isEmpty()) return
        seen.update { was -> was + files.associateWith { was[it].orEmpty() + dir } }
    }

    /** Ruta de un archivo que se puede leer ahora, o null. */
    fun path(file: String): String? = if (!safeFile(file)) null else (seen.value[file].orEmpty() + DesignProjects.dir(DesignKit.ID)).firstNotNullOfOrNull { d -> "$d/$file".takeIf(AppDisk::exists) }
    fun bytes(file: String): ByteArray? = path(file)?.let { p -> AppDisk.size(p)?.takeIf { it in 1..MAX_BYTES }?.let { AppDisk.read(p, 0, it.toInt()) } }

    /** Lleva a la carpeta [dir] las letras que le falten. Falso si una de [pages] está y no se ha podido copiar; de una que ya no está en ningún sitio no hay nada que copiar. Las de [others] (otros pasos del historial) se intentan sin que impidan guardar. */
    internal fun settle(dir: String, pages: List<DesignPage>, others: List<DesignPage>): Boolean {
        fun bring(l: List<DesignLetter>) = l.flatMap { it.faces }.map { it.file }.distinct().filter(::safeFile).map { f -> val to = "$dir/$f"; AppDisk.exists(to) || path(f)?.let { AppDisk.copy(it, to) } ?: true }.all { it }
        val now = used(pages); val rest = used(others) - now.toSet(); if (now.isEmpty() && rest.isEmpty()) return true
        val ok = bring(now); bring(rest); saw(dir, now + rest); return ok
    }

    /** Se guarda también en «Mi estilo», aunque venga solo de un diseño o de una foto. Falso si no se ha podido copiar. */
    internal fun keep(l: DesignLetter) = settle(DesignProjects.dir(DesignKit.ID), listOf(DesignPage(1, 1, items = listOf(DesignItem(1, DesignKind.TEXT, 0f, 0f, 1f, 1f, own = l)))), emptyList())

    private val _erased = MutableStateFlow(0)
    /** Sube cuando se borra algún archivo: lo que se tuviera en memoria puede no estar ya en el disco. */
    internal val erased: Int get() = _erased.value
    internal fun erased() = _erased.update { it + 1 }

    /** Borra de «Mi estilo» los archivos de [l] que ya no necesita nadie: ni la lista de letras, ni un estilo guardado, ni un diseño, una foto o un vídeo sin guardar. Si algo de eso no se puede leer, se quedan. */
    internal fun drop(l: DesignLetter) {
        val kit = DesignKit.load().getOrNull() ?: return; val styles = DesignStyles.load().getOrNull() ?: return
        val needed = (kit.letters + styles.mapNotNull { it.own } + DesignProjects.waiting().flatMap { used(it.history.states) } + PhotoProjects.waiting().flatMap { used(it.history.pages) } + VideoProjects.waiting().flatMap { used(it.history.pages) }).flatMap { x -> x.faces.map { it.file } }.toSet()
        l.faces.map { it.file }.filter { safeFile(it) && it !in needed }.forEach { AppDisk.delete(DesignProjects.path(DesignKit.ID, it)) }; erased()
    }
}
