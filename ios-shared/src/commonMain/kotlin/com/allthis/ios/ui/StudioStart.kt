package com.allthis.ios.ui

/** Las herramientas del inicio de AllEdit: cada una abre el selector y después el editor, ya en su sitio. [tab]: el grupo del editor. */
internal enum class StudioTool(val label: String, val video: Boolean, val tab: String) {
    CROP("Recortar", false, "editar"), FILTERS("Filtros", false, "efectos"), EFFECTS("Efectos", false, "efectos"), CUTOUT("Quitar fondo", false, "zonas"),
    FRAMES("Marcos", false, "efectos"), SPEED("Velocidad", true, "velocidad"),
    COLOR("Color", false, "color"), TILT("Perspectiva", false, "editar"), DETAIL("Nitidez", false, "efectos"), ZONES("Zonas", false, "zonas"),
    TEXT("Texto en foto", false, ""), STICKERS("Pegatinas", false, ""),
    JOIN("Unir vídeos", true, "montaje"), MUSIC("Música", true, "sonido"), GRADE("Color de vídeo", true, "color"), SHAPE("Formato", true, "formato"),
}

/** La herramienta elegida mientras llega la foto o el vídeo. Solo en memoria: si el proyecto no llega a crearse, se olvida. */
internal object StudioStart {
    private var next: StudioTool? = null
    private val waiting = mutableMapOf<String, StudioTool>()
    fun choose(t: StudioTool?) { next = t }
    fun made(id: String) { next?.let { waiting[id] = it }; next = null }
    /** Al abrir el editor, una sola vez. */
    fun take(id: String): StudioTool? = waiting.remove(id)
}
