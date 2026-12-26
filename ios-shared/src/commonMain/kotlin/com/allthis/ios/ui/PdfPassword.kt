package com.allthis.ios.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.PdfPasswords
import com.allthis.ios.data.Store

/**
 * El PDF pide contraseña (11-dic): se escribe aquí, se abre en el propio iPhone y se sigue leyendo. «Recordar en el Llavero» viene
 * apagado; la contraseña no se guarda en ningún otro sitio ni se escribe en los registros.
 */
@Composable
internal fun PdfPasswordCard(docId: String, store: Store, prefix: String, onOpened: (notice: String?) -> Unit, onCancel: (() -> Unit)? = null, triedSaved: Boolean = false) {
    var password by remember(docId) { mutableStateOf("") }
    var rememberIt by rememberField(false, false, docId)
    var busy by rememberField(false, false, docId)
    var error by rememberField<String?>(null, false, docId)
    var tick by remember { mutableIntStateOf(0) }
    val saved = remember(tick) { PdfPasswords.hasRemembered() }
    AllThisCard(Modifier.fillMaxWidth().testTag("$prefix-pdf-clave")) {
        Text("Este PDF tiene contraseña", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
        Hint("Muchas nóminas llegan protegidas, a menudo con el DNI. Se abre en este iPhone y la contraseña no sale de él." +
            if (saved && triedSaved) " La contraseña guardada en el Llavero no ha servido para este PDF." else "")
        AllThisTextField(password, { password = it.take(128); error = null }, "Contraseña del PDF", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("$prefix-clave"),
            password = true, isError = error != null, supporting = error)
        SwitchRow("Recordar en el Llavero", rememberIt, { rememberIt = it }, Modifier.testTag("$prefix-recordar"),
            subtitle = "Para abrir sola la próxima nómina. Solo en este iPhone; puedes olvidarla cuando quieras.")
        if (busy) Text("Abriendo el PDF…", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        PrimaryButton("Abrir el PDF", {
            busy = true; error = null
            PdfPasswords.read(store, docId, password, rememberIt) { ok, notice ->
                busy = false
                if (ok) { password = ""; tick++; onOpened(notice) } else error = notice
            }
        }, Modifier.fillMaxWidth().padding(top = 6.dp).testTag("$prefix-abrir"), enabled = password.isNotEmpty() && !busy, icon = AllThisIcons.Lock)
        if (saved) SubtleButton("Olvidar la contraseña guardada", {
            val e = PdfPasswords.forget(); tick++
            error = e
        }, Modifier.testTag("$prefix-olvidar"), color = AllThisColors.Danger)
        onCancel?.let { SubtleButton("Ahora no", it, Modifier.testTag("$prefix-clave-cancelar")) }
    }
}
