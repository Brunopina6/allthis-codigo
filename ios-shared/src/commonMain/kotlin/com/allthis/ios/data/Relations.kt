package com.allthis.ios.data

/**
 * Relaciones entre datos (encargo de Codex del 22-dic; idea de los enlaces y las «menciones sin enlazar» de Obsidian y de las
 * conexiones de DEVONthink, sin copiar nada de ellos). Une una persona, un vehículo, una compra, un documento o una gestión sin
 * duplicarlos, y dice **por qué** están relacionados:
 * - «Enlazado por ti»: un [DataLink] que puso la persona. Se quita con Deshacer.
 * - «Repostaje, multa… de este vehículo»: el registro guarda el id del vehículo (`extra["vehicle"]`).
 * - «Misma persona»: el campo Persona de un registro coincide con el nombre de una ficha de Personas o Familia.
 * - «El documento menciona …»: el texto del documento (título, nota o texto leído) contiene el nombre del registro. Solo se
 *   sugiere, como mención sin enlazar, y se puede enlazar con un toque.
 *
 * Nunca entran los datos que tampoco salen en el buscador ([DataSearch.notSearchable]: salud, ciclo, ficha de emergencia,
 * aparcamiento y trayectos), ni lo de una sección protegida: quien llama pasa los datos ya enmascarados (`NodeLock.mask`).
 */
object Relations {
    /** Un dato al que se puede enlazar: [kind] es un [DataSearch.Target] y [id] su id. */
    data class Ref(val kind: String, val id: String) {
        val key: String get() = "$kind:$id"
    }

    /** Lo que se enseña de un dato relacionado y el motivo. [explicit] = enlace puesto por la persona (se puede quitar). */
    data class Related(val ref: Ref, val title: String, val section: String, val reason: String, val explicit: Boolean, val recKind: String = "")

    /** Tipos que se pueden enlazar (los que tienen ficha propia). */
    val kinds = setOf(DataSearch.Target.REC, DataSearch.Target.DOC, DataSearch.Target.MOVEMENT, DataSearch.Target.NOTE, DataSearch.Target.TASK, DataSearch.Target.EVENT)

    /** Nombres más cortos que esto no cuentan como mención (evita «Luz» dentro de cualquier texto). */
    internal const val MIN_MENTION = 4
    /** Tope de relacionados que se enseñan y de enlaces por dato. */
    const val MAX = 30

    private const val KEY_VEHICLE = "vehicle"
    private val personKinds = setOf("person", Family.KIND)

    fun parse(key: String): Ref? {
        val k = key.substringBefore(':', ""); val id = key.substringAfter(':', "")
        return if (k in kinds && id.isNotBlank()) Ref(k, id) else null
    }

    private fun rec(d: AppData, id: String) = d.records.firstOrNull { it.id == id && it.kind !in DataSearch.notSearchable }

    /** Título, sección y tipo de registro de un dato que existe y se puede enseñar; null si falta o es privado. */
    fun describe(d: AppData, r: Ref): Triple<String, String, String>? {
        val kindTitle = { k: String -> RecordSpecs.allKinds.firstOrNull { it.kind == k }?.tab ?: "Registros" }
        return when (r.kind) {
            DataSearch.Target.REC -> rec(d, r.id)?.let { Triple(it.title.ifBlank { "Sin nombre" }, kindTitle(it.kind), it.kind) }
            DataSearch.Target.DOC -> d.docs.firstOrNull { it.id == r.id }?.let { Triple(it.title, "Documentos", "") }
            DataSearch.Target.MOVEMENT -> d.movements.firstOrNull { it.id == r.id }?.let {
                Triple("${it.note.ifBlank { it.category }} · ${if (it.income) "+" else "−"}${Format.money(it.cents)}", "Finanzas", "")
            }
            DataSearch.Target.NOTE -> d.notes.firstOrNull { it.id == r.id }?.let { Triple(it.title.ifBlank { "Sin título" }, "Notas", "") }
            DataSearch.Target.TASK -> d.tasks.firstOrNull { it.id == r.id }?.let { Triple(it.title, "Tareas", "") }
            DataSearch.Target.EVENT -> d.events.firstOrNull { it.id == r.id }?.let { Triple(it.title, "Cuentas atrás", "") }
            else -> null
        }
    }

    fun exists(d: AppData, r: Ref) = describe(d, r) != null

    /** [theirs] (una copia) con sus enlaces y páginas señalando a los documentos de [mine]: al restaurar, el mismo archivo que ya está aquí con otro id no se trae otra vez. */
    fun withDocsOf(mine: AppData, theirs: AppData): AppData {
        val same = mine.docs.filter { it.sha256.isNotEmpty() }.associateBy { it.sha256 }
        val own = mine.docs.map { it.id }.toSet()
        val ids = theirs.docs.filter { it.id !in own }.mapNotNull { t -> same[t.sha256]?.let { Ref(DataSearch.Target.DOC, t.id).key to Ref(DataSearch.Target.DOC, it.id).key } }.toMap()
        if (ids.isEmpty()) return theirs
        fun here(p: OwnPage) = p.copy(blocks = p.blocks.map { b -> if (b.type == Pages.REF) b.copy(ref = ids[b.ref] ?: b.ref) else b }.distinctBy { if (it.type == Pages.REF) it.ref else "id:" + it.id })
        return theirs.copy(links = theirs.links.map { it.copy(a = ids[it.a] ?: it.a, b = ids[it.b] ?: it.b) }.filter { it.a != it.b },
            pages = theirs.pages.map(::here), trash = theirs.trash.map { DeletedItems.withPage(it, ::here) })
    }

    /** Enlaces puestos por la persona en los que está [me] (el otro lado, exista o no). */
    fun linksOf(d: AppData, me: Ref): List<Ref> = d.links.mapNotNull { l ->
        when (me.key) { l.a -> parse(l.b); l.b -> parse(l.a); else -> null }
    }

    /** Todo lo relacionado con [me], con su motivo: primero lo enlazado a mano, luego lo deducido y al final las menciones. */
    fun related(d: AppData, me: Ref): List<Related> {
        if (!exists(d, me)) return emptyList()
        val out = LinkedHashMap<String, Related>()
        fun add(r: Ref, reason: String, explicit: Boolean) {
            if (r == me || r.key in out) return
            val (title, section, recKind) = describe(d, r) ?: return
            out[r.key] = Related(r, title, section, reason, explicit, recKind)
        }
        linksOf(d, me).forEach { add(it, "Enlazado por ti", true) }
        if (me.kind == DataSearch.Target.REC) {
            val r = rec(d, me.id)!!
            // Vehículo: sus repostajes, multas y demás guardan su id; y al revés, el vehículo de un repostaje.
            if (r.kind == "vehicle") d.records.filter { it.extra[KEY_VEHICLE] == r.id }.forEach {
                add(Ref(DataSearch.Target.REC, it.id), "${RecordSpecs.allKinds.firstOrNull { k -> k.kind == it.kind }?.tab ?: "Registro"} de este vehículo", false)
            }
            r.extra[KEY_VEHICLE]?.takeIf { it.isNotBlank() }?.let { add(Ref(DataSearch.Target.REC, it), "Vehículo de este registro", false) }
            // Persona: ficha de Personas o Familia con ese nombre exacto (sin tildes ni mayúsculas).
            val name = TextNorm.normalize(r.person)
            if (r.kind in personKinds) {
                val mine = TextNorm.normalize(r.title)
                if (mine.isNotBlank()) d.records.filter { it.kind !in personKinds && TextNorm.normalize(it.person) == mine }.forEach {
                    add(Ref(DataSearch.Target.REC, it.id), "Su campo Persona es «${r.title}»", false)
                }
            } else if (name.isNotBlank()) d.records.filter { it.kind in personKinds && TextNorm.normalize(it.title) == name }.forEach {
                add(Ref(DataSearch.Target.REC, it.id), "Misma persona: «${it.title}»", false)
            }
            // Menciones sin enlazar: documentos cuyo texto nombra este registro.
            mentioned(d, r.title).forEach { add(Ref(DataSearch.Target.DOC, it.id), "El documento menciona «${r.title}»", false) }
        }
        if (me.kind == DataSearch.Target.DOC) {
            val doc = d.docs.first { it.id == me.id }
            val text = docText(doc)
            d.records.filter { it.kind !in DataSearch.notSearchable && mentions(text, it.title) }.forEach {
                add(Ref(DataSearch.Target.REC, it.id), "El documento menciona «${it.title}»", false)
            }
        }
        return out.values.take(MAX)
    }

    private fun docText(doc: DocItem) = " " + TextNorm.words(listOf(doc.title, doc.note, doc.reference, doc.ocr).joinToString(" ")).joinToString(" ") + " "

    /** ¿Aparece [name] como palabras enteras en [text] (ya normalizado con espacios)? */
    internal fun mentions(text: String, name: String): Boolean {
        val w = TextNorm.words(name)
        if (w.isEmpty() || w.joinToString(" ").length < MIN_MENTION) return false
        return text.contains(" " + w.joinToString(" ") + " ")
    }

    private fun mentioned(d: AppData, name: String): List<DocItem> = d.docs.filter { mentions(docText(it), name) }

    /**
     * Enlaza [a] y [b]. No hace nada (y devuelve los mismos datos) si son el mismo, si alguno no existe o es privado, si ya
     * estaban enlazados o si [a] ya tiene [MAX] enlaces.
     */
    fun link(d: AppData, a: Ref, b: Ref, now: Long): AppData {
        if (a == b || !exists(d, a) || !exists(d, b)) return d
        if (d.links.any { (it.a == a.key && it.b == b.key) || (it.a == b.key && it.b == a.key) }) return d
        if (linksOf(d, a).size >= MAX) return d
        return d.copy(links = d.links + DataLink(a.key, b.key, now))
    }

    fun unlink(d: AppData, a: Ref, b: Ref): AppData =
        d.copy(links = d.links.filterNot { (it.a == a.key && it.b == b.key) || (it.a == b.key && it.b == a.key) })

    /** Candidatos para enlazar con [me]: lo que encuentra el buscador universal, sin [me], sin lo ya enlazado y sin lo privado. */
    fun candidates(d: AppData, me: Ref, query: String, max: Int = 12): List<Related> {
        val taken = linksOf(d, me).map { it.key }.toSet() + me.key
        return DataSearch.search(d, query, max = 40, requireAll = true).asSequence()
            .filter { it.kind in kinds && it.id.isNotBlank() }
            .map { Ref(it.kind, it.id) }.filter { it.key !in taken }.distinct()
            .mapNotNull { r -> describe(d, r)?.let { (t, s, k) -> Related(r, t, s, "", false, k) } }
            .take(max).toList()
    }
}

fun Store.link(a: Relations.Ref, b: Relations.Ref) = update { Relations.link(it, a, b, Store.now()) }
fun Store.unlink(a: Relations.Ref, b: Relations.Ref) = update { Relations.unlink(it, a, b) }
