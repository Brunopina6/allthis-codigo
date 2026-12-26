package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons

/**
 * Un papel (tique, nómina, 10-T, multa) que se está leyendo mientras se puede escribir a mano. Lo leído nunca pisa lo escrito, y el papel
 * solo se enlaza solo al primer formulario que se abrió mientras se leía; si puede ser de otro, espera a que la persona decida.
 */
internal class LateRead {
    private var forms = 0
    private var began = 0
    private var savedSince = false
    /** El papel se ha enlazado a lo que se estaba escribiendo: se puede quitar. */
    var linked by mutableStateOf(false)
        private set
    /** Documento leído que espera a que se quiera revisar. */
    var waiting by mutableStateOf<String?>(null)
        private set

    /** Una foto elegida que aún está llegando: lo que se escriba desde ahora ya es «mientras se leía». */
    private var coming = false
    fun coming() { begin(); coming = true }
    fun notComing() { coming = false }
    /** Empieza una lectura. */
    fun reading() { if (coming) coming = false else begin() }
    private fun begin() { began = forms; savedSince = false; waiting = null }
    /** Se abre un formulario (a mano, para cambiar uno guardado o con lo leído). */
    fun opened() { forms++; linked = false }
    fun saved() { if (forms > began) savedSince = true; linked = false }
    /** La lectura acaba con un formulario abierto: ¿se enlaza el papel? [free]: es nuevo y aún no tiene papel. */
    fun whileTyping(id: String, free: Boolean): Boolean { linked = free && forms == began + 1; if (!linked) waiting = id; return linked }
    /** La lectura acaba y mientras tanto ya se guardó algo a mano: abrir otro formulario del mismo papel lo apuntaría dos veces. */
    fun afterSaving(id: String): Boolean { if (!savedSince) return false; savedSince = false; waiting = id; return true }
    fun unlink(id: String) { linked = false; waiting = id }
    /** Se sale del formulario sin guardarlo: el papel que se le había enlazado se puede revisar aparte. */
    fun left(docId: String?) { if (linked && docId != null) unlink(docId) }
    fun review() { waiting = null; savedSince = false }

    companion object {
        fun typing(linked: Boolean) = if (linked) "El papel está guardado en Documentos y enlazado. No he cambiado lo que has escrito."
            else "El papel está guardado en Documentos. No he cambiado lo que has escrito; cuando acabes, puedes revisar lo leído."
        const val SAVED = "El papel está guardado en Documentos. Mientras se leía has guardado otro a mano: si no es el mismo, pulsa «Revisar el papel leído»."
        const val UNLINKED = "El papel sigue en Documentos, sin enlazar."
        const val LOCKED = "El PDF tiene contraseña. Está guardado en Documentos: cuando acabes con esto podrás escribirla para leerlo."
    }
}

/** En el formulario: quitar el papel que se enlazó al acabar de leerse. */
@Composable
internal fun LateReadUnlink(late: LateRead, docId: String?, prefix: String, onUnlink: () -> Unit) {
    if (late.linked && docId != null) SubtleButton("No es este papel: quitarlo", { late.unlink(docId); onUnlink() }, Modifier.testTag("$prefix-quitar-papel"), icon = AllThisIcons.Close)
}

/** Fuera del formulario: revisar el papel que se leyó mientras se escribía otra cosa. */
@Composable
internal fun LateReadOffer(late: LateRead, prefix: String, onReview: (docId: String) -> Unit) {
    late.waiting?.let { id -> SubtleButton("Revisar el papel leído", { late.review(); onReview(id) }, Modifier.testTag("$prefix-revisar-leido"), icon = AllThisIcons.Files) }
}
