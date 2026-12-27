package com.allthis.ios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.Biometrics
import com.allthis.ios.IosAvailability
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.Categories
import com.allthis.ios.data.Format
import com.allthis.ios.data.Incoming
import com.allthis.ios.data.IncomingLinks
import com.allthis.ios.data.Location
import com.allthis.ios.data.NodeLock
import com.allthis.ios.data.OwnActionReply
import com.allthis.ios.data.OwnActions
import com.allthis.ios.data.OwnParsed
import com.allthis.ios.data.OwnRequest
import com.allthis.ios.data.Store

// Acciones propias de AllThis en pantalla (10-dic): la vista previa de los enlaces `allthis://accion/…` y el botón «Probar en AllThis»
// de la ficha del Centro. Las dos llaman a OwnActions, igual que las App Intents. Nada se guarda sin pulsar «Hacerlo»; lo hecho se
// puede deshacer (va a «Eliminados recientemente», salvo las horas extra, que se quitan y la pantalla lo dice). Colores y componentes
// del tema activo (AllThisColors), para los 7 temas.

/** Nodos protegidos que siguen bloqueados ahora mismo (como los calcula App.kt). */
@Composable
internal fun hiddenNow(data: AppData): Set<String> {
    val unlocked by NodeLock.unlocked.collectAsState()
    return remember(data.lockedNodes, unlocked) { NodeLock.locked(data, unlocked, runCatching { Biometrics.kind() != null }.getOrDefault(false)) }
}

/** Resultado de una acción, con «Deshacer» si se puede y el botón para abrir su sección. */
@Composable
private fun ReplyCard(reply: OwnActionReply, code: String, store: Store, go: (Screen) -> Unit, onUndone: () -> Unit) {
    // Lo que dice OwnActions.undo de verdad (las horas extra no van a la papelera: se dice que se han quitado).
    var undone by rememberField<String?>(null, false, reply)
    AllThisCard(Modifier.fillMaxWidth().testTag("auto_accion_resultado")) {
        Text(undone ?: reply.message, color = if (reply.ok) AllThisColors.Ink else AllThisColors.InkSoft,
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("auto_accion_mensaje"))
        val u = reply.undo
        if (u != null && undone == null) SubtleButton("Deshacer", { OwnActions.undo(store, u)?.let { undone = it; onUndone() } }, Modifier.testTag("auto_accion_deshacer"), icon = AllThisIcons.Undo)
        OwnActions.nodeOf(code)?.let { IosAvailability.ready[it] }?.let { s ->
            SubtleButton("Abrir en AllThis", { go(s) }, Modifier.testTag("auto_accion_abrir"), icon = AllThisIcons.Arrow)
        }
    }
}

/** Hace la acción ya validada y, si es la copia, abre su pantalla (la de allthis://copia). */
private fun perform(store: Store, r: OwnRequest, hidden: Set<String>): OwnActionReply {
    val reply = OwnActions.apply(store, r, Format.nowLocal(), hidden)
    reply.openUrl?.let { IncomingLinks.handle(it) }
    return reply
}

/** `allthis://accion/…`: se valida con los datos de ahora; las consultas se enseñan y lo demás espera a «Hacerlo». */
@Composable
fun IncomingActionScreen(item: Incoming.Action, data: AppData, store: Store, go: (Screen) -> Unit, onBack: () -> Unit) {
    val hidden = hiddenNow(data)
    val fresh = remember(item) { OwnActions.parse(item.code, item.params, store.data.value, Format.nowLocal()) }
    // Lo hecho se recuerda con lo que se leyó entonces: tras un bloqueo ni se ofrece otra vez ni se comprueba con los datos ya cambiados.
    var made by rememberField<Pair<OwnParsed, OwnActionReply>?>(null, false, item)
    val parsed = made?.first ?: fresh
    val reply = made?.second
    val query = item.code in OwnActions.queries
    LaunchedEffect(item, hidden) { if (query && parsed is OwnParsed.Ok) made = parsed to perform(store, parsed.request, hidden) }
    Column(Modifier.fillMaxSize().testTag("auto_accion_enlace")) {
        ScreenTopBar("Acción de AllThis", onBack, icon = AllThisIcons.Bolt)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (parsed) {
                is OwnParsed.Bad -> AllThisCard(Modifier.fillMaxWidth().testTag("auto_accion_no_valida")) {
                    Text(parsed.reason, color = AllThisColors.Ink)
                    Hint("No se ha hecho nada.", Modifier.padding(top = 6.dp))
                }
                is OwnParsed.Ok -> {
                    if (!query) AllThisCard(Modifier.fillMaxWidth().testTag("auto_accion_vista_previa")) {
                        Text("Llega desde un atajo o un enlace", style = MaterialTheme.typography.labelLarge, color = AllThisColors.SageDark)
                        Text(OwnActions.describe(parsed.request, Format.today(), hidden), style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp))
                        if (reply == null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton("Hacerlo", { made = parsed to perform(store, parsed.request, hidden) }, Modifier.weight(1f).testTag("auto_accion_hacer"), icon = AllThisIcons.Check)
                            SubtleButton("Cancelar", onBack, Modifier.testTag("auto_accion_cancelar"))
                        }
                    }
                    reply?.let { ReplyCard(it, item.code, store, go) {} }
                }
            }
        }
    }
}

/** Formulario de «Probar en AllThis» para la acción [code] (los mismos datos que pide la acción de Atajos). */
@Composable
internal fun OwnActionTester(code: String, data: AppData, store: Store, go: (Screen) -> Unit) {
    val hidden = hiddenNow(data)
    var f by rememberField(mapOf<String, String>(), false, code)
    var preview by rememberField<OwnParsed?>(null, false, code)
    var reply by rememberField<OwnActionReply?>(null, false, code)
    var locating by rememberField(false, false, code)
    // La respuesta puede llevar saldos o listas: si se dio con su sección abierta y ya se ha cerrado, no se enseña hasta que se abra.
    val closed = OwnActions.nodeOf(code) in hidden
    var openThen by rememberField(false, false, code)
    fun answer(r: OwnActionReply) { reply = r; openThen = !closed }
    fun set(k: String, v: String?) { f = if (v.isNullOrBlank()) f - k else f + (k to v); preview = null; reply = null }
    fun field(k: String, label: String, multiline: Boolean = false) =
        @Composable { AllThisTextField(f[k].orEmpty(), { set(k, it.take(1_000)) }, label, Modifier.fillMaxWidth().testTag("auto_prueba_$k"), singleLine = !multiline, minLines = if (multiline) 3 else 1) }

    AllThisCard(Modifier.fillMaxWidth().testTag("auto_prueba")) {
        Text("Probar en AllThis", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink)
        Hint(if (code in OwnActions.queries) "Hace la misma consulta que la acción de Atajos y enseña la respuesta." else "Hace lo mismo que la acción de Atajos, con tus datos de verdad. Antes de guardar se enseña qué se va a hacer, y luego se puede deshacer.",
            Modifier.padding(top = 2.dp, bottom = 6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (code) {
                OwnActions.MOVEMENT -> {
                    val income = f["tipo"] == "ingreso"
                    ChoiceChips(listOf(false, true), income, { if (it) "Ingreso" else "Gasto" }, { set("tipo", if (it) "ingreso" else "gasto"); set("categoria", null) }, Modifier.testTag("auto_prueba_tipo"))
                    field("importe", "Importe (p. ej. 12,50)")()
                    val cats = (if (income) Categories.income else Categories.expense) + data.userCategories.filter { it.income == income }.map { it.name }
                    ChoiceChips(cats.distinct(), f["categoria"] ?: "Otros", { it }, { set("categoria", it) }, Modifier.testTag("auto_prueba_categoria"))
                    field("nota", "Nota (opcional)")()
                }
                OwnActions.REMINDER, OwnActions.COUNTDOWN -> {
                    field(if (code == OwnActions.REMINDER) "texto" else "titulo", if (code == OwnActions.REMINDER) "Qué hay que recordar" else "Nombre de la cuenta atrás")()
                    DateField(if (code == OwnActions.REMINDER) "Fecha (opcional)" else "Fecha", f["fecha"], { set("fecha", it) }, Modifier.testTag("auto_prueba_fecha"), allowClear = true)
                    TimeField("Hora (opcional)", f["hora"], { set("hora", it) }, Modifier.testTag("auto_prueba_hora"))
                }
                OwnActions.OVERTIME -> {
                    field("horas", "Horas (p. ej. 1,5 o 1:30)")()
                    DateField("Fecha (hoy si no eliges)", f["fecha"], { set("fecha", it) }, Modifier.testTag("auto_prueba_fecha"), allowClear = true)
                    val jobs = data.jobs.filter { it.active }.ifEmpty { data.jobs }
                    if (jobs.size > 1) ChoiceChips(jobs.map { it.name }, f["empleo"] ?: jobs.minByOrNull { it.createdAt }!!.name, { it }, { set("empleo", it) }, Modifier.testTag("auto_prueba_empleo"))
                    ChoiceChips(listOf(false, true), f["compensar"] == "si", { if (it) "Se compensan con descanso" else "Se cobran" }, { set("compensar", if (it) "si" else null) })
                }
                OwnActions.PARK -> {
                    field("nota", "Nota (planta, plaza…)")()
                    Hint("Usa la ubicación actual del iPhone (la acción de Atajos la recibe de «Obtener ubicación actual»).")
                }
                OwnActions.SHOP_ADD -> field("texto", "Productos (p. ej. leche, pan y 2 kg de manzanas)")()
                OwnActions.SHOP_DONE -> field("texto", "Lo que has comprado (p. ej. leche y pan)")()
                OwnActions.NOTE -> { field("titulo", "Título (opcional)")(); field("texto", "Texto", multiline = true)() }
                OwnActions.BACKUP -> ChoiceChips(listOf("", "carpeta", "drive"), f["destino"].orEmpty(), { when (it) { "carpeta" -> "Carpeta"; "drive" -> "Google Drive"; else -> "Las dos" } }, { set("destino", it) })
                else -> {}
            }
            fun check() {
                reply = null
                if (code == OwnActions.PARK) {
                    locating = true
                    Location.current { p, err ->
                        locating = false
                        if (p == null) answer(OwnActionReply(false, err ?: "No se pudo leer la ubicación. No se ha guardado nada."))
                        else { f = f + ("lat" to p.lat.toString()) + ("lon" to p.lon.toString()); preview = OwnActions.parse(code, f, store.data.value, Format.nowLocal()) }
                    }
                } else {
                    val p = OwnActions.parse(code, f, store.data.value, Format.nowLocal())
                    if (code in OwnActions.queries && p is OwnParsed.Ok) answer(perform(store, p.request, hidden)) else preview = p
                }
            }
            if (preview !is OwnParsed.Ok || reply != null)
                PrimaryButton(if (locating) "Buscando dónde estás…" else "Probar", { check() }, Modifier.fillMaxWidth().testTag("auto_probar"), enabled = !locating, icon = AllThisIcons.Bolt)
            when (val p = preview) {
                is OwnParsed.Bad -> Text(p.reason, color = AllThisColors.InkSoft, modifier = Modifier.testTag("auto_prueba_error"))
                is OwnParsed.Ok -> if (reply == null) {
                    Text(OwnActions.describe(p.request, Format.today(), hidden), color = AllThisColors.Ink, modifier = Modifier.testTag("auto_prueba_vista_previa"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryButton("Hacerlo", { answer(perform(store, p.request, hidden)) }, Modifier.weight(1f).testTag("auto_prueba_hacer"), icon = AllThisIcons.Check)
                        SubtleButton("Cancelar", { preview = null }, Modifier.testTag("auto_prueba_cancelar"))
                    }
                }
                null -> {}
            }
        }
    }
    reply?.let {
        if (closed && openThen) AllThisCard(Modifier.fillMaxWidth().testTag("auto_accion_tapada")) { Text("Su sección está protegida y se ha vuelto a cerrar: ábrela para ver la respuesta.", color = AllThisColors.InkSoft) }
        else ReplyCard(it, code, store, go) { }
    }
}
