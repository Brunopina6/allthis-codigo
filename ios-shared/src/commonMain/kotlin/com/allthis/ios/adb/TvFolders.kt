package com.allthis.ios.adb

import kotlinx.coroutines.CancellationException
import kotlin.random.Random

/** Lo que hay dentro de una carpeta del TV, con rutas relativas a ella. Las carpetas van siempre antes que su contenido. */
internal class TvTree(val dirs: List<String>, val files: Map<String, TvFile>) {
    val bytes: Long get() = files.values.sumOf { it.size }
    private fun sizes() = files.mapValues { it.value.size }
    /** Mismos nombres y tamaños. */
    fun sameAs(o: TvTree) = dirs.toSet() == o.dirs.toSet() && sizes() == o.sizes()
    /** Además, las mismas fechas: es la misma carpeta y nadie la ha tocado. */
    fun untouched(o: TvTree) = dirs.toSet() == o.dirs.toSet() && files == o.files
}

/**
 * Copiar y mover carpetas enteras (20-dic). Sin órdenes recursivas: se apunta lo que hay, se copia archivo a archivo en una carpeta
 * provisional propia, se compara cada uno y solo entonces toma su nombre. Al mover, cada original se vuelve a comparar justo antes de
 * borrarlo, y las carpetas se quitan con `rmdir`, que no puede con las que tienen algo. Ante cualquier duda, el original se queda.
 * Si se corta la conexión o se cancela, [cut] recibe qué hay en cada sitio según el punto en que estaba.
 */
internal class TvFolders(private val a: AdbClient, private val cut: (String) -> Unit = {}, private val progress: (total: Long, done: Long) -> Unit) {
    /** @property done hay una copia completa en su sitio. */
    data class Result(val done: Boolean, val message: String)
    private class Stop(val why: String) : Exception(why)

    /** Qué hay en cada sitio si se corta ahora mismo. Null: aún no se ha cambiado nada. */
    private var ifCut: String? = null

    suspend fun place(from: String, dir: String, move: Boolean): Result = try { run(from, dir, move) }
        catch (e: Stop) { Result(false, e.why) }
        catch (e: CancellationException) { ifCut?.let(cut); throw e }
        catch (e: AdbUnavailableException) { ifCut?.let(cut); throw e }

    private suspend fun run(from: String, dir: String, move: Boolean): Result {
        val name = from.substringAfterLast('/')
        val home = from.substringBeforeLast('/')
        if (a.list(home).none { it.name == name && it.dir && !it.link }) throw Stop("Esa carpeta ya no está donde estaba. No se ha cambiado nada.")
        if (a.list(dir).any { it.name.equals(name, true) }) throw Stop("En esta carpeta ya hay algo con ese nombre. No se ha cambiado nada.")
        val source = tree(from)
        val temp = TvPath.child(dir, TvExtras.tempPrefix + Random.nextLong().toULong().toString(16))
        val part = TvPath.child(temp, name)
        val target = TvPath.child(dir, name)
        if ((listOf("") + source.dirs + source.files.keys).any { !TvPath.isValid("$part/$it".trimEnd('/')) }) throw Stop("Las rutas quedarían demasiado largas. No se ha cambiado nada.")
        ifCut = "Se ha cortado mientras se copiaba «$name». El original está entero en $home. En $dir puede haber quedado una copia a medias, «${temp.substringAfterLast('/')}»: se puede borrar."
        if (a.shell(TvCommands.mkdir(temp)).exitCode != 0) throw Stop("No se puede escribir en esta carpeta. El original sigue donde estaba.")

        // Solo se deshace lo que se ha creado aquí, pieza a pieza; si otra aplicación ha metido algo, rmdir no puede y se queda.
        val madeDirs = ArrayList<String>()
        val madeFiles = ArrayList<String>()
        suspend fun fail(why: String): Nothing {
            madeFiles.forEach { a.shell(TvCommands.removeFile(it)) }
            madeDirs.asReversed().forEach { a.shell(TvCommands.removeEmptyDir(it)) }
            a.shell(TvCommands.removeEmptyDir(temp))
            throw Stop(why)
        }
        suspend fun look(path: String): TvTree = try { tree(path) } catch (e: Stop) { fail(e.why) }

        for (path in listOf(part) + source.dirs.map { "$part/$it" }) {
            if (a.shell(TvCommands.mkdir(path)).exitCode != 0) fail("El TV no ha podido crear las carpetas de dentro. El original sigue donde estaba.")
            madeDirs += path
        }
        var sent = 0L
        var compared = true
        progress(source.bytes, 0)
        for ((rel, f) in source.files) {
            val to = "$part/$rel"
            madeFiles += to
            if (a.shell(TvCommands.copy("$from/$rel", to), TvExtras.longMs).exitCode != 0) fail("No se ha podido copiar «$rel»: puede que no quede sitio. El original sigue donde estaba.")
            if (compared) when (a.shell(TvCommands.compare("$from/$rel", to), TvExtras.longMs).exitCode) {
                0 -> Unit
                1 -> fail("«$rel» no ha quedado igual que el original: puede que haya cambiado o que no quede sitio. El original sigue donde estaba.")
                else -> compared = false
            }
            sent += f.size
            progress(source.bytes, sent)
        }
        if (!look(part).sameAs(source) || !look(from).untouched(source)) fail("La carpeta ha cambiado mientras se copiaba. No se ha dejado ninguna copia y el original sigue donde estaba: vuelve a probar.")

        ifCut = "Se ha cortado al terminar de copiar «$name». El original está entero en $home. La copia puede estar ya en $dir, pero sin la última comprobación: no borres el original sin mirarla."
        a.shell(TvCommands.move(part, target))
        // «mv -n» no avisa: si alguien acaba de crear ese nombre, o no hace nada o la mete dentro. Solo vale si está entera en su sitio.
        if (a.list(temp).any { it.name == name }) fail("El TV no ha podido poner el nombre a la copia: puede que acabe de aparecer otra cosa con ese nombre. El original sigue donde estaba.")
        a.shell(TvCommands.removeEmptyDir(temp))
        if (!tree(target).sameAs(source)) throw Stop("Acaba de aparecer otra carpeta con ese nombre y la copia ha quedado dentro, o ha cambiado algo. El original sigue donde estaba.")
        if (!compared) return Result(true, "Carpeta copiada, pero este TV no deja comparar el contenido: solo se han mirado los nombres y los tamaños." + if (move) " Por eso no se ha borrado la original: está en los dos sitios." else "")
        if (!move) return Result(true, "Carpeta copiada y comprobada (${count(source)})")

        // A partir de aquí la copia está entera y comprobada, y es el original el que puede quedar a medias.
        var gone = 0
        fun gone() = if (gone == 0) "No se ha borrado ningún archivo de la original" else "De la original se ${if (gone == 1) "ha" else "han"} borrado $gone de ${count(source)}, que ya solo ${if (gone == 1) "está" else "están"} en la copia"
        ifCut = "Se ha cortado antes de quitar la original. «$name» está en los dos sitios: entera en $dir y en $home."
        if (!tree(from).untouched(source)) return Result(true, "Carpeta copiada, pero la original ha cambiado mientras se movía y no se ha borrado. Mira cuál quieres.")
        for (rel in source.files.keys) {
            if (a.shell(TvCommands.compare("$from/$rel", "$target/$rel"), TvExtras.longMs).exitCode != 0) return Result(true, "Carpeta copiada, pero «$rel» ha cambiado mientras se movía y no se ha borrado. La copia está en $dir. ${gone()}; el resto sigue también en $home.")
            ifCut = "Se ha cortado mientras se quitaba la original. La copia de «$name» está entera en $dir. ${gone()}, y quizá también «$rel»; el resto sigue además en $home."
            if (a.shell(TvCommands.removeFile("$from/$rel")).exitCode == 0) gone++
        }
        ifCut = "Se ha cortado al quitar la original. La copia de «$name» está entera en $dir. ${gone()}; en $home pueden quedar carpetas vacías."
        source.dirs.asReversed().forEach { a.shell(TvCommands.removeEmptyDir("$from/$it")) }
        a.shell(TvCommands.removeEmptyDir(from))
        return Result(true, if (a.list(home).none { it.name == name }) "Carpeta movida y comprobada (${count(source)})" else "Carpeta copiada entera en $dir, pero la original no se ha podido quitar del todo. ${gone()}. Mira lo que queda en $home.")
    }

    private fun count(t: TvTree) = if (t.files.size == 1) "1 archivo" else "${t.files.size} archivos"

    /** Apunta todo lo que hay dentro. Si algo no se puede leer o hay demasiado, no sigue: una lista a medias perdería archivos. */
    private suspend fun tree(root: String): TvTree {
        val dirs = ArrayList<String>()
        val files = LinkedHashMap<String, TvFile>()
        val pending = ArrayDeque(listOf(""))
        while (pending.isNotEmpty()) {
            val rel = pending.removeFirst()
            val path = if (rel.isEmpty()) root else "$root/$rel"
            val inside = a.list(path)
            // El listado sale vacío también cuando el TV no deja leer la carpeta: se pregunta de otra manera antes de darla por vacía.
            if (inside.isEmpty()) a.shell(TvCommands.listAll(path)).let { if (it.exitCode != 0 || it.output.isNotBlank()) throw Stop("El TV no deja leer todo lo que hay dentro. El original sigue donde estaba.") }
            for (f in inside.sortedBy { it.name }) {
                val r = if (rel.isEmpty()) f.name else "$rel/${f.name}"
                if (f.link) throw Stop("Dentro hay un acceso directo a otro sitio («$r»). El original sigue donde estaba.")
                if ('/' in f.name || !TvPath.isValid("$root/$r")) throw Stop("Dentro hay un nombre que no se puede copiar desde aquí. El original sigue donde estaba.")
                if (f.dir) { dirs += r; pending += r } else files[r] = f
                if (dirs.size + files.size > maxItems) throw Stop("Tiene más de $maxItems archivos y carpetas: llévala por partes. El original sigue donde estaba.")
            }
        }
        return TvTree(dirs, files)
    }

    companion object { const val maxItems = 500 }
}
