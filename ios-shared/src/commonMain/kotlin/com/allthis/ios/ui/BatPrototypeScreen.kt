package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.Pill
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.BatDemo
import com.allthis.ios.data.BatNfc
import com.allthis.ios.data.CardNfc
import com.allthis.ios.data.Links
import com.allthis.ios.data.NfcOutcome
import com.allthis.ios.data.TransitCards
import com.allthis.core.designsystem.component.ScreenTopBar

/** Prototipo de la BAT: diagnóstico NFC de verdad y una demostración rotulada. No recibe el Store a propósito: nada se puede guardar. */
@Composable
fun BatPrototypeScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Prototipo BAT", onBack)
        LazyColumn(Modifier.weight(1f).testTag("bat-lista"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "aviso") {
                AllThisCard(Modifier.fillMaxWidth().testTag("bat-aviso")) {
                    Text("Todavía no recarga", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                    Body("AllThis no cobra, no recarga la tarjeta y no lee su saldo. Para eso hace falta que el operador de la BAT dé acceso oficial.")
                    val bat = TransitCards.all.first { it.name == "BAT" }
                    SubtleButton("Dónde recargarla de verdad", { Links.open(bat.url) }, Modifier.testTag("bat-oficial"), icon = AllThisIcons.Link)
                }
            }
            item(key = "nfc") { NfcCard() }
            item(key = "demo") { DemoCard() }
        }
    }
}

@Composable
private fun Body(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = modifier.padding(top = 4.dp))

/** Lo que permite de verdad este iPhone. El botón solo existe si se puede leer. */
@Composable
private fun NfcCard() {
    val env = remember { CardNfc.env() }
    var reading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<NfcOutcome?>(null) }
    var alive by remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { alive = false; if (reading) CardNfc.cancel() } }
    AllThisCard(Modifier.fillMaxWidth().testTag("bat-nfc")) {
        Text("Lectura NFC en este iPhone", style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
        Body("iPhone con lector NFC: ${if (env.hardware) "sí" else "no"}", Modifier.testTag("bat-hardware"))
        Body("La firma lo permite: ${when (env.signature) { true -> "sí"; false -> "no"; null -> "no se ha podido comprobar" }}", Modifier.testTag("bat-firma"))
        val why = BatNfc.blocked(env)
        if (why != null) {
            Body(why, Modifier.testTag("bat-bloqueo"))
            return@AllThisCard
        }
        val r = result
        val text = when { reading -> "Esperando una tarjeta…"; r != null -> BatNfc.message(r); else -> "Solo mira qué tipo de chip tiene la tarjeta. No lee su número ni su contenido, y no guarda nada." }
        Body(text, Modifier.testTag("bat-lectura").semantics { liveRegion = LiveRegionMode.Polite })
        if (reading) SubtleButton("Cancelar", { CardNfc.cancel() }, Modifier.testTag("bat-cancelar-lectura"))
        else if (r == null || BatNfc.canRetry(r)) PrimaryButton(if (r == null) "Ver el tipo de tarjeta" else "Volver a intentarlo", {
            reading = true; result = null
            CardNfc.detect { o -> if (alive) { reading = false; result = o } }
        }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("bat-detectar"))
    }
}

/** Demostración del flujo: importe, repaso y resultado. Vive solo en la pantalla. */
@Composable
private fun DemoCard() {
    var amount by rememberSaveable { mutableStateOf("") }
    var review by rememberSaveable { mutableStateOf(false) }
    var case by rememberSaveable { mutableStateOf(BatDemo.Case.OK) }
    var attempt by rememberSaveable { mutableStateOf(0) }
    val focus = LocalFocusManager.current
    val euros = BatDemo.parse(amount)
    val problem = BatDemo.problem(amount)
    val result = if (review && attempt > 0 && euros != null && problem == null) BatDemo.run(euros, case, attempt) else null
    fun restart() { review = false; attempt = 0 }

    AllThisCard(Modifier.fillMaxWidth().testTag("bat-demo")) {
        // La etiqueta, corta; lo importante va en un texto normal, que nunca se corta en pantallas estrechas.
        Pill("DEMOSTRACIÓN", container = AllThisColors.YellowContainer, content = AllThisColors.Ink)
        Text("No es una recarga real", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp).testTag("bat-no-real"))
        Text(
            result?.title ?: if (review) "Repasa la recarga de prueba" else "Prueba las pantallas",
            style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink,
            modifier = Modifier.padding(top = 8.dp).testTag("bat-titulo").semantics { liveRegion = LiveRegionMode.Polite },
        )
        when {
            result != null -> {
                Body(result.detail, Modifier.testTag("bat-resultado"))
                if (result.canRetry) PrimaryButton("Volver a intentarlo", { attempt++ }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("bat-reintentar"))
                SubtleButton(if (result.done) "Hacer otra prueba" else "Cambiar el importe", ::restart, Modifier.testTag("bat-otra"))
            }
            review -> {
                Body("Importe: $euros €", Modifier.testTag("bat-importe-repaso"))
                Body("Elige qué quieres que pase:")
                ChoiceChips(BatDemo.Case.entries, case, { it.label }, { case = it }, Modifier.padding(top = 6.dp).testTag("bat-casos"))
                PrimaryButton("Probar con $euros € inventados", { attempt = 1 }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("bat-probar"))
                SubtleButton("Cancelar", ::restart, Modifier.testTag("bat-cancelar"))
            }
            else -> {
                Body("Elige un importe, de ${BatDemo.STEP} en ${BatDemo.STEP} euros. No se guarda ni aparece en Finanzas.")
                ChoiceChips(BatDemo.quick, euros ?: 0, { "$it €" }, { amount = it.toString() }, Modifier.padding(vertical = 8.dp).testTag("bat-rapidos"))
                AllThisTextField(amount, { amount = it }, "Otro importe (€)", Modifier.fillMaxWidth().testTag("bat-importe"), number = true,
                    isError = amount.isNotBlank() && problem != null, supporting = if (amount.isNotBlank()) problem else null)
                PrimaryButton("Continuar", { focus.clearFocus(); attempt = 0; review = true }, Modifier.fillMaxWidth().padding(top = 8.dp).testTag("bat-continuar"), enabled = problem == null)
            }
        }
    }
}
