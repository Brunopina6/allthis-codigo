package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.DaySummary
import com.allthis.ios.data.LocalAi
import com.allthis.ios.data.Store

/**
 * Servidor propio compatible con OpenAI (p. ej. Ollama en el PC de casa). Apagado por defecto; solo https o la red local.
 * Antes de enviar se enseña exactamente lo que sale del iPhone, y la respuesta solo se muestra: no se ejecuta nada.
 */
@Composable
fun AiServerPanel(data: AppData, store: Store) {
    val srv = data.aiServer
    val hidden = hiddenNow(data)
    var url by rememberField(srv.url, true)
    ForgetLogin({ url }) { url = store.data.value.aiServer.url }
    var model by rememberField(srv.model, true)
    var question by rememberField("")
    var withDay by rememberField(false)
    // Lo que se va a enviar puede llevar el resumen del día: si cambia lo que está cerrado, se vuelve a preparar.
    var preview by rememberField<String?>(null, false, hidden)
    var sending by rememberField(false)
    var answer by rememberField<String?>(null)
    /** Las secciones cerradas al enviar, si iba el resumen del día. */
    var seen by rememberField<Set<String>?>(null)
    var err by rememberField<String?>(null)
    val (endpoint, endpointErr) = LocalAi.endpoint(url)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AllThisCard(Modifier.fillMaxWidth()) {
            SwitchRow("Usar mi servidor", srv.on, { on -> store.update { it.copy(aiServer = it.aiServer.copy(on = on)) } }, Modifier.testTag("servidor-activo"),
                subtitle = "Compatible con OpenAI (/v1/chat/completions), p. ej. Ollama o LM Studio en tu PC. Apagado por defecto.")
            AllThisTextField(url, { url = it; preview = null }, "Dirección (p. ej. http://192.168.1.10:11434)", Modifier.fillMaxWidth().testTag("servidor-url"),
                supporting = if (url.isBlank()) "Sin cifrar (http) solo en tu red local; para Internet, https." else endpointErr ?: "Se enviará a $endpoint", isError = url.isNotBlank() && endpointErr != null)
            AllThisTextField(model, { model = it; preview = null }, "Modelo (p. ej. llama3.2)", Modifier.fillMaxWidth().testTag("servidor-modelo"))
            SubtleButton("Guardar", { store.update { it.copy(aiServer = it.aiServer.copy(url = url.trim(), model = model.trim())) }; err = null; answer = null },
                Modifier.testTag("guardar-servidor"), icon = AllThisIcons.Check)
        }
        if (srv.on) AllThisCard(Modifier.fillMaxWidth()) {
            AllThisTextField(question, { question = it; preview = null }, "Pregunta", Modifier.fillMaxWidth().testTag("servidor-pregunta"), singleLine = false, minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(withDay, { withDay = it; preview = null }, modifier = Modifier.testTag("incluir-resumen"))
                Text("Incluir mi «Resumen del día» (tareas, citas y gastos del mes)", color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
            }
            SubtleButton("Ver lo que se enviará", {
                err = null; answer = null
                preview = when {
                    srv.url.isBlank() || srv.model.isBlank() -> { err = "Guarda primero la dirección y el modelo."; null }
                    LocalAi.endpoint(srv.url).first == null -> { err = LocalAi.endpoint(srv.url).second; null }
                    question.isBlank() -> { err = "Escribe una pregunta."; null }
                    else -> LocalAi.body(srv.model, question, if (withDay) DaySummary.of(data).text() else null)
                }
            }, Modifier.testTag("vista-previa-envio"), icon = AllThisIcons.Visibility)
            preview?.let { body ->
                Text("Se enviará a ${LocalAi.endpoint(srv.url).first}:", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                SelectionContainer { Text(body, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = AllThisColors.Ink, modifier = Modifier.testTag("cuerpo-envio")) }
                PrimaryButton(if (sending) "Esperando respuesta…" else "Enviar", {
                    if (!sending) {
                        sending = true; seen = if (withDay) hidden else null
                        LocalAi.send(srv, body) { a, e -> sending = false; answer = a; err = e }
                    }
                }, Modifier.fillMaxWidth().testTag("enviar-servidor"), enabled = !sending)
            }
            if (sending && preview == null) Text("Esperando respuesta…", color = AllThisColors.InkSoft, modifier = Modifier.testTag("servidor-esperando"))
            if (answer != null && seen?.containsAll(hidden) == false) ClosedSince() else answer?.let { a ->
                Text("Respuesta (solo se muestra; AllThis no hace nada por su cuenta):", style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
                SelectionContainer { Text(a, color = AllThisColors.Ink, modifier = Modifier.testTag("respuesta-servidor")) }
                SubtleButton("Copiar", { Clipboard.copy(a) }, icon = AllThisIcons.Copy)
            }
        }
        err?.let { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("error-servidor")) }
    }
}
