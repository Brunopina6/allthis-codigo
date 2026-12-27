package com.allthis.ios.data

/**
 * Lo que iOS pone encima de AllThis: la vista previa de un documento y la hoja de compartir. No son de Compose, así que la pantalla de
 * bloqueo queda DEBAJO y no las tapa (27-dic).
 */
expect object SystemSheets {
    /** Cierra la vista previa, sin animación, y borra su copia temporal si la tenía. Sin nada abierto no hace nada. */
    fun closePreview()
    /** Cierra la hoja de compartir como si la persona la hubiera cerrado. */
    fun closeShare()
}

/**
 * Cuándo se cierran. La vista previa, al salir: antes de que iOS haga la foto del selector de apps. La hoja de compartir, al volver: cerrarla
 * al salir podría cortar un guardado, pero dejarla abierta permitiría a otra persona mandar el documento.
 */
object SheetGuard {
    /** Cuántas veces se ha salido de la app. */
    private var exits = 0
    /**
     * Un «sí» de Face ID pedido antes de salir no vale después: abriría una sección, la bóveda o la app recién cerradas. Lo usa
     * [Biometrics.authenticate] para todos los que lo piden.
     */
    fun intime(onResult: (Boolean) -> Unit): (Boolean) -> Unit { val mine = exits; return { ok -> onResult(ok && mine == exits) } }

    /** Al salir había algo que se protege solo: una sección con Face ID o la bóveda abierta. */
    private var guarded = false

    /** Al pasar a segundo plano y ANTES de cerrar la bóveda ([vaultOpen] es como estaba). */
    fun leave(d: AppData, readable: Boolean, vaultOpen: Boolean, canAuth: Boolean) {
        exits++
        guarded = canAuth && (!readable || vaultOpen || d.lockedNodes.isNotEmpty())
        // Con «Volver a bloquear tras…» aún no se sabe si se cerrará: se decide al volver.
        if (guarded || canAuth && d.lockOn && d.lockAfterSeconds == 0) SystemSheets.closePreview()
    }

    /** Al volver, con la decisión del bloqueo ya tomada ([locked]). */
    fun back(locked: Boolean) {
        if (locked || guarded) { SystemSheets.closePreview(); SystemSheets.closeShare() }
        guarded = false
    }
}
