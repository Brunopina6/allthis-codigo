package com.allthis.ios.data

import com.allthis.core.common.modules.ModuleStatus
import com.allthis.core.common.modules.NodeEntry
import com.allthis.core.common.modules.NodeIds
import com.allthis.core.common.modules.NodeKind
import com.allthis.core.common.modules.NodeTarget
import com.allthis.core.common.modules.NodeTree

/**
 * Nodos que solo existen en el iPhone. El árbol de módulos ([NodeTree]) es el de Android y no se toca desde aquí (Android es de solo
 * lectura): estos nodos se suman a él en las pantallas de área, el buscador («Ir a»), «Seguir donde lo dejaste» y el bloqueo por nodo.
 */
object OwnNodes {
    /** Centro de automatizaciones (10-dic): catálogo de atajos, recetas y atajos propios de AllThis. */
    internal const val SHORTCUTS = "auto.shortcuts"
    /** Comparador inteligente (17-dic): código de barras o nombre → precios de fuentes abiertas. Va justo detrás de la lista de la compra. */
    internal const val COMPARE = "shopping.compare"
    /** Editor de fotos (22-dic). Solo se anuncia lo que ya funciona. */
    internal const val EDITOR = "tools.editor"
    /** Estudio de diseño (23-dic): carteles, invitaciones, tarjetas y publicaciones. */
    internal const val DESIGN = "tools.design"
    /** Editor de vídeo (24-dic). Solo se anuncia lo que ya hace. */
    internal const val VIDEO = "tools.video"

    /** AllEdit (28-dic): fotos, vídeos y diseños juntos. Es también la sección que se protege con Face ID para los tres editores. */
    internal const val ALLEDIT = "tools.alledit"

    /** Lo que se hace desde AllEdit y no necesita otra entrada en Herramientas. */
    internal val inAllEdit = setOf(EDITOR, DESIGN, VIDEO)

    /** Mis páginas (25-dic): tareas, notas y documentos de un mismo asunto, juntos y sin copiarlos. */
    internal const val PAGES = "mind.pages"

    val all: List<NodeEntry> = listOf(
        NodeEntry(
            PAGES, "NODE-PAG", "Mis páginas", NodeKind.SUBNODE, NodeIds.AREA_MIND, ModuleStatus.IMPLEMENTED,
            functions = listOf("Apartados y texto propios", "Tareas, notas, documentos y fichas juntos, sin copiarlos", "Ordenar y marcar tareas desde la página"),
            target = NodeTarget("pages"), version = "iPhone 0.16",
        ),
        NodeEntry(
            SHORTCUTS, "NODE-ATJ", "Centro de automatizaciones", NodeKind.SUBNODE, NodeIds.AREA_AUTOMATIONS, ModuleStatus.IMPLEMENTED,
            functions = listOf("Catálogo de atajos con autor y procedencia", "Buscador en español", "Recetas y atajos propios de AllThis"),
            target = NodeTarget("automations"), version = "iPhone 0.13",
        ),
        NodeEntry(
            COMPARE, "NODE-CMP", "Comparar precios", NodeKind.SUBNODE, NodeIds.AREA_SHOPPING, ModuleStatus.IMPLEMENTED,
            functions = listOf("Escanear código o foto", "Buscar por nombre", "Mínimo, media y máximo con su tienda"),
            target = NodeTarget("shopping"), version = "iPhone 0.15",
        ),
        NodeEntry(
            ALLEDIT, "NODE-AED", "AllEdit", NodeKind.SUBNODE, NodeIds.AREA_TOOLS, ModuleStatus.IMPLEMENTED,
            functions = listOf("Vídeo, foto y diseño en un mismo sitio", "Herramientas y plantillas a un toque", "Todos tus proyectos juntos: abrir, nombrar, duplicar y borrar"),
            target = NodeTarget("editor"), version = "iPhone 0.22",
        ),
        NodeEntry(
            EDITOR, "NODE-FOT", "Editor de fotos", NodeKind.SUBNODE, NodeIds.AREA_TOOLS, ModuleStatus.IMPLEMENTED,
            functions = listOf("Recortar, girar y enderezar", "Luz, color y filtros con intensidad", "Deshacer siempre y exportar sin tocar la original"),
            target = NodeTarget("editor"), version = "iPhone 0.16",
        ),
        NodeEntry(
            DESIGN, "NODE-DIS", "Estudio de diseño", NodeKind.SUBNODE, NodeIds.AREA_TOOLS, ModuleStatus.IMPLEMENTED,
            functions = listOf("Carteles, invitaciones, tarjetas y publicaciones", "Textos, fotos y formas con capas y guías", "Exportar en PNG, JPEG o PDF"),
            target = NodeTarget("editor"), version = "iPhone 0.16",
        ),
        NodeEntry(
            VIDEO, "NODE-VID", "Editor de vídeo", NodeKind.SUBNODE, NodeIds.AREA_TOOLS, ModuleStatus.IMPLEMENTED,
            functions = listOf("Unir vídeos y ordenarlos", "Dividir y recortar al fotograma", "Exportar hasta en 4K sin tocar los originales"),
            target = NodeTarget("editor"), version = "iPhone 0.16",
        ),
    )

    /** Dónde va cada nodo del iPhone dentro de su área (detrás de cuál); los demás, al final. */
    private val placeAfter = mapOf(COMPARE to "shopping.list", PAGES to "mind.notes")

    /** El nodo, sea del árbol de Android o de los del iPhone. */
    fun byId(id: String): NodeEntry? = NodeTree.byId(id) ?: all.firstOrNull { it.id == id }

    /** Hijos de un área: los del árbol y, detrás, los del iPhone. */
    fun children(parentId: String): List<NodeEntry> {
        val out = NodeTree.children(parentId).toMutableList()
        all.filter { it.parent == parentId }.forEach { n ->
            val i = placeAfter[n.id]?.let { a -> out.indexOfFirst { it.id == a } } ?: -1
            if (i >= 0) out.add(i + 1, n) else out.add(n)
        }
        return out
    }

    /** Todos los nodos (árbol de Android + los del iPhone). */
    val everything: List<NodeEntry> get() = NodeTree.all + all

    /**
     * Lo que hace un apartado en el iPhone cuando no es lo del árbol de Android (0.14): «Gastos desde avisos del banco» no lee
     * notificaciones como en Android, sino que recibe los pagos de Apple Pay por una automatización de Atajos.
     */
    private val iosFunctions: Map<String, List<String>> = mapOf(
        "finance.bank" to listOf("Pagos con Apple Pay mediante Atajos", "Avisos del banco con Atajos (experimental)", "Sin duplicados"),
        // Revisión de la 0.14: sin el escáner de Google ni lo que solo existe en Android («Acceso de uso», APK).
        "files.scanner" to listOf("Escáner de documentos de iOS", "Recorta y endereza solo", "Varias páginas en un PDF"),
        "tools.cleandroid" to listOf(
            "Espacio libre del iPhone y lo que ocupa AllThis", "Archivos grandes y duplicados de AllThis", "Temporales y caché",
            "Papelera propia con restaurar", "Limpiar Fotos: duplicados, ráfagas y capturas (con permiso)",
        ),
        Rules.NODE to listOf("Cuando pase algo en AllThis, crear una tarea, apuntar en la compra u ordenar una nota", "Vista previa antes de encenderla", "Historial con deshacer y pausa de todas"),
    )

    /** Funciones que se enseñan de un apartado: las del iPhone si son distintas; si no, las del árbol. */
    fun functionsOf(n: NodeEntry): List<String> = iosFunctions[n.id] ?: n.functions

    /**
     * Lo previsto en el iPhone cuando lo del árbol no se puede hacer en iOS (revisión de la 0.14): el «Historial de notificaciones»
     * no puede guardar los avisos de otras apps, porque iOS no deja leerlos; solo los que envía la propia AllThis.
     */
    private val iosPlanned: Map<String, List<String>> = mapOf(
        "auto.notifications" to listOf("Historial de los avisos que envía AllThis (tareas, recordatorios, gastos anotados)", "Buscar y convertir en tarea"),
        // Ya está hecho en el iPhone: no queda nada previsto que anunciar.
        Rules.NODE to emptyList(),
    )

    /** Lo previsto de un apartado: lo del iPhone si es distinto; si no, lo del árbol. */
    fun plannedOf(n: NodeEntry): List<String> = iosPlanned[n.id] ?: n.planned

    /** Lo que iOS no deja hacer en un apartado previsto, para no prometerlo en su ficha. */
    val iosLimits: Map<String, String> = mapOf(
        "auto.notifications" to "iOS no deja a las apps leer las notificaciones de otras apps: en el iPhone solo podrá guardar los avisos de la propia AllThis.",
    )
}
