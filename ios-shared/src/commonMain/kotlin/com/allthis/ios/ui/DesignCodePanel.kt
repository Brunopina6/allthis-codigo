package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.DesignCode
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.QrMake
import com.allthis.ios.data.QrPayload
import com.allthis.ios.data.WifiInfo

/** Qué dirá un código QR: una dirección, un texto o los datos de una red Wi-Fi. [was]: lo que dice el que ya hay. */
@Composable
internal fun CodeDialog(was: String?, close: () -> Unit, onDone: (String) -> Unit) {
    val old = remember(was) { was?.let(QrPayload::parse)?.takeIf { it.kind == "Wi-Fi" } }
    var wifi by remember(was) { mutableStateOf(old != null) }
    var text by remember(was) { mutableStateOf(if (old == null) was.orEmpty() else "") }
    var net by remember(was) { mutableStateOf(old?.title.orEmpty()) }; var key by remember(was) { mutableStateOf(old?.secret.orEmpty()) }
    val code = if (wifi) QrMake.wifi(WifiInfo(net.trim(), key, if (key.isEmpty()) "nopass" else "WPA", was?.contains(";H:true", ignoreCase = true) == true)) else text.takeIf { it.isNotBlank() }?.let(DesignCode::written)
    val fits = code != null && DesignCode.matrix(code) != null
    AlertDialog(
        // Tocar fuera sin querer no tira lo escrito.
        onDismissRequest = { if (code == was || code == null) close() },
        title = { Text(if (was == null) "Código QR" else "Cambiar el código QR") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OneOfTwo("Enlace o texto", "Wi-Fi", wifi, "qr-diseno-texto", "qr-diseno-wifi") { wifi = it }
            if (wifi) {
                AllThisTextField(net, { net = it.take(64) }, "Nombre de la red", Modifier.fillMaxWidth().testTag("qr-diseno-red"))
                AllThisTextField(key, { key = it.take(128) }, "Contraseña (vacía si no tiene)", Modifier.fillMaxWidth().testTag("qr-diseno-clave"), password = true)
            } else AllThisTextField(text, { text = it }, "Dirección web o texto", Modifier.fillMaxWidth().testTag("qr-diseno-escribir"), singleLine = false, minLines = 2)
            Text(when { code == null -> "El código se crea en el iPhone, sin internet."; !fits -> "Es demasiado largo: caben hasta ${DesignCode.MAX} letras."; else -> DesignCode.says(code) + "." + if (wifi && key.isNotEmpty()) " Quien vea el código podrá leer la contraseña." else "" },
                style = MaterialTheme.typography.bodySmall, color = AllThisColors.Ink, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("qr-diseno-dice"))
        } },
        confirmButton = { TextButton({ close(); onDone(code!!) }, Modifier.testTag("qr-diseno-ok"), enabled = fits) { Text("Listo") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } },
    )
}

/** Los mandos propios de un código QR ya puesto. */
@Composable
internal fun CodePanel(i: DesignItem, used: List<Long>, set: ((DesignItem) -> DesignItem) -> Unit) {
    var asking by remember(i.id) { mutableStateOf(false) }; var back by remember(i.id) { mutableStateOf(false) }
    DesignHint(DesignCode.says(i.code.orEmpty()) + ".", Modifier.testTag("diseno-qr-dice"))
    SubtleButton("Cambiar lo que dice", { asking = true }, Modifier.padding(horizontal = 12.dp).testTag("diseno-cambiar-qr"), icon = AllThisIcons.Edit)
    DesignCode.doubt(i)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Danger, modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("diseno-qr-aviso")) }
    OneOfTwo("Cuadros", "Su fondo", back, "diseno-qr-cuadros", "diseno-qr-fondo", Modifier.padding(horizontal = 16.dp)) { back = it }
    if (back) Swatches(i.ink ?: 0xFFFFFFFF, false, used, "diseno-qr-tinta-fondo") { c -> if (c != null) set { it.copy(ink = c) } } else Swatches(i.color, false, used, "diseno-qr-tinta") { c -> if (c != null) set { it.copy(color = c) } }
    DesignHint("Antes de imprimirlo o publicarlo, léelo con la cámara para comprobarlo.")
    if (asking) CodeDialog(i.code, { asking = false }) { c -> set { it.copy(code = c) } }
}
