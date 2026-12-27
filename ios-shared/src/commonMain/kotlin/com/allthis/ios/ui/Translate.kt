package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.Languages
import com.allthis.ios.data.Translator
import com.allthis.ios.data.Apertium
import com.allthis.ios.data.ExtraTranslatorBridge
import com.allthis.ios.data.TranslateEngine
import com.allthis.ios.data.TranslateRoute

/** Traductor con la traducción de Apple, en el propio iPhone. */
@Composable
fun TranslateScreen(onBack: () -> Unit, data: com.allthis.ios.data.AppData? = null, store: com.allthis.ios.data.Store? = null) {
    val online = data?.translateOnline == true
    var text by remember { mutableStateOf("") }
    var from by remember { mutableStateOf<String?>(null) }
    var to by remember { mutableStateOf("en") }
    var result by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    val detected = if (from == null && text.isNotBlank()) Translator.detect(text) else null

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Traductor", onBack, icon = AllThisIcons.Translate)
        val p = picking
        if (p != null) {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text(if (p == "from") "Traducir desde" else "Traducir a", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink) }
                if (p == "from") item {
                    AllThisCard(Modifier.fillMaxWidth().testTag("idioma-auto"), onClick = { from = null; picking = null }) { Text("Detectar automáticamente", color = AllThisColors.Ink) }
                }
                items(Languages.all, key = { it.first }) { (code, name) ->
                    AllThisCard(Modifier.fillMaxWidth().testTag("idioma-$code"), onClick = {
                        if (p == "from") from = code else to = code
                        result = null; picking = null
                    }) { Text(name, color = AllThisColors.Ink) }
                }
            }
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton(from?.let(Languages::name) ?: (detected?.let { "Detectado: ${Languages.name(it)}" } ?: "Automático"), { picking = "from" }, Modifier.weight(1f).testTag("desde"))
                    SubtleButton("⇄", {
                        val src = from ?: detected
                        if (src != null) { from = to; to = src; result?.let { text = it }; result = null }
                    }, Modifier.semantics { contentDescription = "Intercambiar idiomas" })
                    SubtleButton(Languages.name(to), { picking = "to" }, Modifier.weight(1f).testTag("hacia"))
                }
            }
            item {
                AllThisTextField(text, { text = it; result = null; msg = null }, "Texto", Modifier.fillMaxWidth().testTag("texto-traducir"), singleLine = false, minLines = 4)
            }
            item {
                // Texto de una foto: OCR en el propio iPhone (Vision) y después se traduce como cualquier texto.
                fun read(path: String) {
                    busy = true; msg = "Leyendo el texto…"; result = null
                    var gap = ""
                    com.allthis.ios.data.Ocr.recognize(path, com.allthis.ios.data.Docs.ocrLanguagesFor(from), { gap = it.text }) { t, err ->
                        busy = false
                        runCatching { com.allthis.ios.data.Device.delete(path) }
                        val clean = t?.let(com.allthis.ios.data.Docs::cleanOcr).orEmpty()
                        if (clean.isBlank()) msg = err ?: listOf(gap, "No se ha encontrado texto en la imagen.").filter { it.isNotEmpty() }.joinToString(" ")
                        else { text = clean; msg = listOf("Texto leído de la imagen.", gap, "Revísalo y pulsa «Traducir».").filter { it.isNotEmpty() }.joinToString(" ") }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Texto de una foto", {
                        if (!busy) com.allthis.ios.data.Device.photoWithoutLocation { p, e -> if (p != null) read(p) else if (e != null) msg = e }
                    }, Modifier.testTag("traducir-foto"), icon = AllThisIcons.Photo)
                    SubtleButton("Con la cámara", {
                        if (!busy) {
                            val tmp = "tmp/traducir-${com.allthis.ios.data.Store.now()}.pdf"
                            com.allthis.ios.data.Device.scanDocument(tmp) { pages, e -> if (pages != null) read(tmp) else if (e != null) msg = e }
                        }
                    }, Modifier.testTag("traducir-camara"), icon = AllThisIcons.Scan)
                }
            }
            item {
                PrimaryButton(if (busy) "Traduciendo…" else "Traducir", {
                    if (busy || text.isBlank()) return@PrimaryButton
                    if ((from ?: detected) == to) { msg = "El texto ya está en ${Languages.name(to)}."; return@PrimaryButton }
                    // Plan 3.7: catalán y gallego no los traduce Apple; van con el traductor extra (si lo hay) o en línea con Apertium (si lo activaste).
                    val src = from ?: detected?.takeIf { it in TranslateRoute.notApple }
                    when (TranslateRoute.engineFor(src, to, online)) {
                        TranslateEngine.APPLE -> { busy = true; msg = null; Translator.translate(text.trim(), from, to) { r, err -> busy = false; result = r; msg = err } }
                        TranslateEngine.EXTRA -> { busy = true; msg = null; ExtraTranslatorBridge.impl?.translate(text.trim(), src!!, to) { r, err -> busy = false; result = r; msg = err } }
                        TranslateEngine.ONLINE -> { busy = true; msg = null; Apertium.translate(text.trim(), src!!, to) { r, err -> busy = false; result = r; msg = err } }
                        TranslateEngine.NONE -> msg = TranslateRoute.why(src, to, online)
                    }
                }, Modifier.fillMaxWidth().testTag("traducir"))
            }
            // Catalán y gallego (plan 3.7): se explica qué se envía antes de activarlo; apagado, no sale nada del iPhone.
            val needsOther = to in TranslateRoute.notApple || (from ?: detected) in TranslateRoute.notApple
            if (needsOther && store != null && ExtraTranslatorBridge.impl == null) item {
                AllThisCard(Modifier.fillMaxWidth().testTag("traductor-catalan-gallego")) {
                    Text("Catalán y gallego", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text("La traducción de Apple no los tiene. Si lo activas, se traducen con Apertium (apertium.org, software libre y gratuito): se envía solo el texto que escribes, cifrado (HTTPS). AllThis no guarda nada allí.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    com.allthis.core.designsystem.component.SwitchRow("Catalán y gallego en línea", online, { on -> store.update { it.copy(translateOnline = on) } },
                        Modifier.testTag("traductor-en-linea"), subtitle = "Con español, inglés, francés, italiano y portugués.")
                }
            }
            msg?.let { m -> item { Text(m, color = AllThisColors.InkSoft, modifier = Modifier.testTag("mensaje-traductor")) } }
            result?.let { r ->
                item {
                    AllThisCard(Modifier.fillMaxWidth()) {
                        SelectionContainer { Text(r, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.testTag("traduccion").semantics { contentDescription = "Traducción" }) }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SubtleButton("Copiar", { Clipboard.copy(r); msg = "Traducción copiada" }, icon = AllThisIcons.Copy)
                            SubtleButton("Compartir", { com.allthis.ios.data.BackupFiles.shareText(r) }, icon = AllThisIcons.Share)
                        }
                    }
                }
            }
            item {
                Text(
                    "La traducción la hace el iPhone. La primera vez, iOS pide descargar cada idioma; después funciona sin Internet y el texto no sale del teléfono (salvo catalán y gallego en línea, si lo activas).",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft,
                )
            }
        }
    }
}
