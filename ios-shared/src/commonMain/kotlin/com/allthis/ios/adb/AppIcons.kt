package com.allthis.ios.adb

import com.allthis.ios.data.AndroidImportException
import com.allthis.ios.data.Inflate

/** El dibujo de una aplicación: una imagen (o la capa de delante) y, en los iconos por capas, su fondo. */
internal class AppIcon(val image: ByteArray, val layered: Boolean = false, val back: ByteArray? = null, val color: Int? = null)

/** Cómo leer un APK del TV: lo que ocupa, y bloques de 64 KB (desde cuál, cuántos). */
internal class ApkSource(val size: Long, val blocks: suspend (Long, Int) -> ByteArray)

internal class BadApkException : Exception()
private fun bad(): Nothing = throw BadApkException()

/**
 * Iconos de las aplicaciones del TV (20-dic). Android no los da por ADB: se sacan del propio APK trayendo solo los trozos que hacen
 * falta (el índice, el manifiesto, la tabla de recursos y la imagen). No se instala nada en el TV ni se usa Internet.
 * Los iconos dibujados con vectores no se interpretan: esas aplicaciones se quedan sin imagen.
 */
internal object AppIcons {
    private const val mb = 1024 * 1024
    private const val tvDpi = 320
    private val raster = Regex("\\.(png|webp|jpe?g)$", RegexOption.IGNORE_CASE)

    private class Part(val apk: RemoteApk, val table: ResTable)

    suspend fun read(a: AdbClient, pkg: String): AppIcon? {
        val paths = TvParsers.apkPaths(a.shell(TvCommands.apkPath(pkg)).output)
        val base = paths.firstOrNull { it.endsWith("/base.apk") } ?: paths.firstOrNull() ?: return null
        // Las aplicaciones en varias partes llevan las imágenes de cada pantalla en la suya («split_config.xhdpi.apk»).
        val all = listOf(base) + paths.filter { it != base && "dpi" in it.substringAfterLast('/') }.take(2)
        return find(all.map { path ->
            ApkSource(a.shell(TvCommands.fileSize(path)).output.trim().toLongOrNull() ?: 0) { from, count -> a.exec(TvCommands.readPart(path, from, count)) }
        })
    }

    /** El primero de [sources] es el APK principal. null si no hay una imagen que se pueda usar, o el APK no se entiende. */
    suspend fun find(sources: List<ApkSource>): AppIcon? = try {
        val apks = sources.mapNotNull { RemoteApk.open(it) }
        val ids = apks.firstOrNull()?.file("AndroidManifest.xml", 2 * mb)?.let(BinaryXml::iconIds).orEmpty()
        val parts = if (ids.isEmpty()) emptyList() else apks.mapNotNull { apk -> apk.file("resources.arsc", 16 * mb)?.let { Part(apk, ResTable(it)) } }
        ids.firstNotNullOfOrNull { id -> image(parts, id)?.let { AppIcon(it) } ?: layers(parts, id) }
    } catch (e: BadApkException) { null } catch (e: AndroidImportException) { null } catch (e: IndexOutOfBoundsException) { null } catch (e: IllegalArgumentException) { null }

    private suspend fun image(parts: List<Part>, id: Int): ByteArray? {
        val files = parts.flatMap { p -> p.table.values(id).mapNotNull { v -> v.text?.takeIf(raster::containsMatchIn)?.let { Triple(p.apk, it, v) } } }
        // La de la densidad de un TV, o la siguiente más grande; antes la que no es de un idioma concreto.
        val best = files.sortedWith(compareBy({ it.third.locale != 0 }, { if (it.third.dpi >= tvDpi) it.third.dpi else 100_000 - it.third.dpi }))
        return best.firstNotNullOfOrNull { (apk, path, _) -> apk.file(path, mb) }
    }

    private suspend fun layers(parts: List<Part>, id: Int): AppIcon? {
        for (p in parts) for (v in p.table.values(id)) {
            val xml = v.text?.takeIf { it.endsWith(".xml", true) }?.let { p.apk.file(it, mb) } ?: continue
            val (back, front) = BinaryXml.adaptive(xml) ?: continue
            val image = front.ref?.let { image(parts, it) } ?: continue
            val color = back.color ?: back.ref?.let { r -> parts.firstNotNullOfOrNull { o -> o.table.values(r).firstNotNullOfOrNull { it.color } } }
            return AppIcon(image, true, back.ref?.let { image(parts, it) }, color)
        }
        return null
    }
}

private fun ByteArray.u8(o: Int) = this[o].toInt() and 0xff
private fun ByteArray.u16(o: Int) = u8(o) or (u8(o + 1) shl 8)
private fun ByteArray.i32(o: Int) = u16(o) or (u16(o + 2) shl 16)
private fun ByteArray.u32(o: Int) = i32(o).toLong() and 0xFFFFFFFFL

/** Un APK del TV, leído por trozos: el índice del ZIP al abrirlo y cada archivo cuando se pide. */
internal class RemoteApk private constructor(private val source: ApkSource) {
    private class Entry(val method: Int, val offset: Long, val packed: Int, val size: Int)
    private val entries = HashMap<String, Entry>()

    private suspend fun range(from: Long, length: Int): ByteArray {
        if (from < 0 || length <= 0 || from + length > source.size) bad()
        val first = from / block
        val count = ((from + length + block - 1) / block - first).toInt()
        val got = source.blocks(first, count)
        val skip = (from - first * block).toInt()
        if (got.size < skip + length) bad()
        return got.copyOfRange(skip, skip + length)
    }

    private suspend fun index() {
        val tail = range(maxOf(0, source.size - maxTail), minOf(source.size, maxTail).toInt())
        val end = (tail.size - 22 downTo 0).firstOrNull { tail.i32(it) == 0x06054b50 } ?: bad()
        val length = tail.i32(end + 12)
        if (length !in 1..maxIndex) bad()
        val dir = range(tail.u32(end + 16), length)
        var p = 0
        while (p + 46 <= dir.size && dir.i32(p) == 0x02014b50) {
            val name = dir.decodeToString(p + 46, p + 46 + dir.u16(p + 28))
            entries[name] = Entry(dir.u16(p + 10), dir.u32(p + 42), dir.i32(p + 20), dir.i32(p + 24))
            p += 46 + dir.u16(p + 28) + dir.u16(p + 30) + dir.u16(p + 32)
        }
    }

    /** El archivo ya descomprimido, o null si no está o es más grande de lo esperable. */
    suspend fun file(name: String, max: Int): ByteArray? {
        val e = entries[name] ?: return null
        if (e.size !in 1..max || e.packed !in 1..max) return null
        val head = range(e.offset, 30)
        if (head.i32(0) != 0x04034b50) return null
        val data = range(e.offset + 30 + head.u16(26) + head.u16(28), e.packed)
        return when (e.method) { 0 -> data; 8 -> Inflate(data, 0, data.size, e.size).run(); else -> null }
    }

    companion object {
        const val block = 65_536
        private const val maxTail = 22L + 65_535
        private const val maxIndex = 8 * 1024 * 1024
        suspend fun open(source: ApkSource): RemoteApk? = if (source.size < 22) null else RemoteApk(source).also { it.index() }
    }
}

/** Textos de los archivos compilados de Android (ResStringPool). */
private class StringPool(private val b: ByteArray, private val at: Int) {
    private val count = b.i32(at + 8)
    private val utf8 = b.i32(at + 16) and 0x100 != 0
    private val start = at + b.i32(at + 20)

    operator fun get(i: Int): String? {
        if (i !in 0 until count) return null
        var p = start + b.i32(at + b.u16(at + 2) + 4 * i)
        if (utf8) {
            p += if (b.u8(p) and 0x80 != 0) 2 else 1
            var n = b.u8(p++)
            if (n and 0x80 != 0) n = ((n and 0x7f) shl 8) or b.u8(p++)
            return b.decodeToString(p, p + n)
        }
        val n = b.u16(p)
        if (n > 4096) return null // ninguna ruta ni etiqueta es tan larga
        return CharArray(n) { b.u16(p + 2 + 2 * it).toChar() }.concatToString()
    }
}

/** Tabla de recursos (resources.arsc): qué archivo o color hay detrás de un número de recurso. */
internal class ResTable(private val b: ByteArray) {
    class Value(val dpi: Int, val locale: Int, val text: String? = null, val color: Int? = null, val ref: Int? = null)
    private val pool: StringPool
    private val packages = ArrayList<Int>()

    init {
        if (b.u16(0) != 0x0002) bad()
        var strings: StringPool? = null
        for (p in chunks(b.u16(2), b.size)) when (b.u16(p)) { 0x0001 -> if (strings == null) strings = StringPool(b, p); 0x0200 -> packages += p }
        pool = strings ?: bad()
    }

    private fun chunks(from: Int, end: Int): List<Int> {
        val out = ArrayList<Int>()
        var p = from
        while (p + 8 <= end) {
            val size = b.i32(p + 4)
            if (size < 8 || size > end - p) bad()
            out += p
            p += size
        }
        return out
    }

    /** Todos los valores de ese recurso, uno por configuración. Sigue las referencias a otros recursos. */
    fun values(id: Int, depth: Int = 0): List<Value> {
        val out = ArrayList<Value>()
        for (pkg in packages) {
            if (b.i32(pkg + 8) != id ushr 24) continue
            for (p in chunks(pkg + b.u16(pkg + 2), pkg + b.i32(pkg + 4))) {
                if (b.u16(p) != 0x0201 || b.u8(p + 8) != ((id ushr 16) and 0xff)) continue
                val v = entry(p, id and 0xffff)?.let { value(it, p) } ?: continue
                if (v.ref == null) out += v else if (depth < 5) out += values(v.ref, depth + 1)
            }
        }
        return out
    }

    /** Dónde está la entrada [i] en ese bloque, en cualquiera de los tres formatos del índice. */
    private fun entry(p: Int, i: Int): Int? {
        val flags = b.u8(p + 9)
        val count = b.i32(p + 12)
        val index = p + b.u16(p + 2)
        val start = p + b.i32(p + 16)
        return when {
            flags and 1 != 0 -> (0 until count).firstOrNull { b.u16(index + 4 * it) == i }?.let { start + 4 * b.u16(index + 4 * it + 2) }
            i >= count -> null
            flags and 2 != 0 -> b.u16(index + 2 * i).takeIf { it != 0xffff }?.let { start + 4 * it }
            else -> b.i32(index + 4 * i).takeIf { it != -1 }?.let { start + it }
        }
    }

    private fun value(e: Int, chunk: Int): Value? {
        val flags = b.u16(e + 2)
        val type: Int
        val data: Int
        when {
            flags and 8 != 0 -> { type = flags ushr 8; data = b.i32(e + 4) } // entrada compacta
            flags and 1 != 0 -> return null // lista o estilo
            else -> { val v = e + b.u16(e); type = b.u8(v + 3); data = b.i32(v + 4) }
        }
        val config = chunk + 20
        // 0 = sin decir (mdpi); 0xFFFE y 0xFFFF = cualquiera o ninguna.
        val dpi = b.u16(config + 14).let { if (it == 0) 160 else if (it >= 0xfffe) 0 else it }
        val locale = b.i32(config + 8)
        return when (type) {
            1 -> Value(dpi, locale, ref = data)
            3 -> Value(dpi, locale, text = pool[data])
            in 0x1c..0x1f -> Value(dpi, locale, color = data)
            else -> null
        }
    }
}

/** XML compilado de Android: el manifiesto y los iconos por capas. */
internal object BinaryXml {
    class Layer(val ref: Int?, val color: Int?)
    private const val icon = 0x01010002
    private const val banner = 0x010103f2
    private const val drawable = 0x01010199

    /** Llama a [each] con cada etiqueta y sus atributos (número de atributo de Android → tipo y dato). */
    private fun tags(b: ByteArray, each: (String, Map<Int, Pair<Int, Int>>) -> Unit) {
        if (b.u16(0) != 0x0003) bad()
        var pool: StringPool? = null
        var map = 0
        var mapped = 0
        var p = b.u16(2)
        while (p + 8 <= b.size) {
            val size = b.i32(p + 4)
            if (size < 8 || size > b.size - p) bad()
            when (b.u16(p)) {
                0x0001 -> if (pool == null) pool = StringPool(b, p)
                0x0180 -> { map = p + b.u16(p + 2); mapped = (size - b.u16(p + 2)) / 4 }
                0x0102 -> {
                    val x = p + b.u16(p + 2)
                    val attrs = HashMap<Int, Pair<Int, Int>>()
                    repeat(b.u16(x + 12)) { i ->
                        val at = x + b.u16(x + 8) + i * b.u16(x + 10)
                        val name = b.i32(at + 4)
                        if (name in 0 until mapped) attrs[b.i32(map + 4 * name)] = b.u8(at + 15) to b.i32(at + 16)
                    }
                    each(pool?.get(b.i32(x + 4)).orEmpty(), attrs)
                }
            }
            p += size
        }
    }

    /** El cartel de la aplicación (lo que enseña un Android TV), el de su pantalla y el icono, por ese orden. */
    fun iconIds(xml: ByteArray): List<Int> {
        fun ref(v: Pair<Int, Int>?) = v?.takeIf { it.first == 1 && it.second != 0 }?.second
        val app = ArrayList<Int>()
        val screens = ArrayList<Int>()
        val icons = ArrayList<Int>()
        tags(xml) { tag, attrs ->
            if (tag == "application") { ref(attrs[banner])?.let { app += it }; ref(attrs[icon])?.let { icons += it } }
            if (tag == "activity" || tag == "activity-alias") ref(attrs[banner])?.let { screens += it }
        }
        return (app + screens.take(1) + icons).distinct()
    }

    /** Fondo y frente de un icono por capas, o null si ese XML es otra cosa. */
    fun adaptive(xml: ByteArray): Pair<Layer, Layer>? {
        val found = HashMap<String, Layer>()
        var root: String? = null
        tags(xml) { tag, attrs ->
            if (root == null) root = tag
            if (tag == "background" || tag == "foreground") attrs[drawable]?.let { (type, data) -> found[tag] = Layer(data.takeIf { type == 1 }, data.takeIf { type in 0x1c..0x1f }) }
        }
        val front = found["foreground"]
        return if (root != "adaptive-icon" || front == null) null else (found["background"] ?: Layer(null, null)) to front
    }
}
