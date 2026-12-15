package com.allthis.ios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Fase 2 (15-dic): los módulos de `MODULOS.txt` y quién puede apoyarse en quién. Lee el código; no abre la app. */
class ArquitecturaTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.map { if (it.name == "ios-shared") it else File(it, "ios-shared") }.first { File(it, "MODULOS.txt").isFile }
    private val data = File(root, "src/commonMain/kotlin/com/allthis/ios/data")
    private val lines = File(root, "MODULOS.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
    private val owner = lines.filter { " -> " !in it }.flatMap { l -> l.substringAfter(": ").split(' ').filter { it.isNotBlank() }.map { it to l.substringBefore(':') } }
    private val allowed = lines.filter { " -> " in it }.associate { l -> l.substringBefore(" -> ") to l.substringAfter(" -> ").split(", ").filter { it.isNotBlank() }.toSet() }

    /** El código sin comentarios ni textos. */
    private fun code(f: File) = f.readText()
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("\"\"\".*?\"\"\"", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("\"(?:[^\"\\\\\\n]++|\\\\.)*+\""), "\"\"").replace(Regex("//.*"), "")

    private val sources by lazy { data.listFiles { f -> f.extension == "kt" }!!.sortedBy { it.name }.associate { it.nameWithoutExtension to code(it) } }

    @Test fun cadaArchivoTieneUnModulo() {
        assertEquals("archivos repetidos", emptyList<String>(), owner.groupBy { it.first }.filter { it.value.size > 1 }.keys.toList())
        assertEquals("MODULOS.txt y la carpeta data no coinciden", sources.keys.sorted(), owner.map { it.first }.sorted())
    }

    @Test fun losDatosNoDependenDeLaInterfaz() {
        val malos = sources.filterValues { "com.allthis.ios.ui" in it || Regex("androidx\\.compose\\.(ui|material3?|foundation)").containsMatchIn(it) }.keys
        assertTrue("data no puede usar ui ni Compose: $malos", malos.isEmpty())
    }

    @Test fun ningunCruceNuevoEntreModulos() {
        val types = Regex("^(?:@\\S+\\s+)*(?:(?:internal|public|expect|data|sealed|enum|value|abstract|open|fun)\\s+)*(?:class|object|interface|typealias)\\s+(\\w+)", RegexOption.MULTILINE)
        val members = Regex("^(?:(?:internal|expect|suspend|inline)\\s+)*(?:fun|val)\\s+(?:<[^>]+>\\s*)?(?:[\\w<>?]+\\.)?(\\w+)", RegexOption.MULTILINE)
        val declared = HashMap<String, String>()
        sources.forEach { (f, t) -> (types.findAll(t) + members.findAll(t)).forEach { declared.putIfAbsent(it.groupValues[1], f) } }
        val mod = owner.toMap()
        val real = HashMap<String, MutableMap<String, String>>()
        sources.forEach { (f, t) ->
            Regex("\\b\\w+\\b").findAll(t).map { it.value }.toSet().forEach { w ->
                val g = declared[w] ?: return@forEach
                if (mod[g] != mod[f] && (w[0].isUpperCase() || w.length > 8)) real.getOrPut(mod.getValue(f)) { HashMap() }.putIfAbsent(mod.getValue(g), "$f usa $w de $g")
            }
        }
        val nuevos = real.flatMap { (a, m) -> m.filterKeys { it !in allowed[a].orEmpty() }.map { (b, why) -> "$a -> $b ($why)" } }
        assertTrue("Cruces nuevos entre módulos:\n" + nuevos.joinToString("\n"), nuevos.isEmpty())
        val sobran = allowed.flatMap { (a, bs) -> bs.filter { it !in real[a].orEmpty() }.map { "$a -> $it" } }
        assertTrue("Ya no existen, bórralos de MODULOS.txt:\n" + sobran.joinToString("\n"), sobran.isEmpty())
    }
}
