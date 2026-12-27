package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppData
import com.allthis.ios.data.AppTrigger
import com.allthis.ios.data.AppleReminders
import com.allthis.ios.data.CalAccess
import com.allthis.ios.data.CaptureOutcome
import com.allthis.ios.data.CaptureSource
import com.allthis.ios.data.CaptureVia
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.CutBar
import com.allthis.ios.data.ExpenseCapture
import com.allthis.ios.data.ExpenseDrop
import com.allthis.ios.data.ExpenseRecovery
import com.allthis.ios.data.LostPayment
import com.allthis.ios.data.Format
import com.allthis.ios.data.HostEnv
import com.allthis.ios.data.HostInfo
import com.allthis.ios.data.Inboxes
import com.allthis.ios.data.InstallMode
import com.allthis.ios.data.InstallModes
import com.allthis.ios.data.Links
import com.allthis.ios.data.Merchant
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.askNotify
import com.allthis.ios.data.ShortcutChoice
import com.allthis.ios.data.SpendCuts
import com.allthis.ios.data.Store
import com.allthis.ios.data.Time
import com.allthis.ios.data.confirmCaptured
import com.allthis.ios.data.deleteMerchantRule
import com.allthis.ios.data.expenseCategories
import com.allthis.ios.data.recategorizeCaptured
import com.allthis.ios.data.setCaptureNotify
import com.allthis.ios.data.setCapturePaused
import com.allthis.ios.data.setCaptureShortcutLink
import com.allthis.ios.data.setCaptureSource

// Finanzas › «Captura automática de gastos» y «Dónde puedes recortar» (10-dic, plan 3.1 y docs/IOS_CAPTURA_GASTOS_ENCARGO.md).
// La lógica está en data/ExpenseCapture.kt y data/SpendCuts.kt; aquí solo se enseña y se llama.

@Composable
private fun Title(t: String, modifier: Modifier = Modifier) =
    Text(t, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = modifier.semantics { heading() })

@Composable
private fun Soft(t: String, modifier: Modifier = Modifier) = Text(t, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = modifier)

@Composable
private fun Steps(steps: List<String>, modifier: Modifier = Modifier) {
    Column(modifier) {
        steps.forEachIndexed { i, s -> Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 4.dp)) }
    }
}

private fun hostInfo(): HostInfo = runCatching { HostEnv.info() }.getOrNull() ?: HostInfo(InstallMode.UNKNOWN)

/**
 * Receta a mano (iOS 26 o anterior, o si al añadir el atajo compartido se perdieron las tarjetas). En iOS 27 la automatización va
 * dentro del atajo y viaja con él al compartirlo (docs/IOS_ATAJO_GASTOS_LISTO.md); antes de iOS 27 cada persona crea la suya.
 */
internal object CaptureGuide {
    /**
     * Atajos aparte para los avisos (revisión de la 0.14): en iOS 27 las acciones son del atajo, no de cada disparador, así que la
     * automatización «Notificación» no puede ir dentro del atajo compartido de Apple Pay (que ya trae «Transacción» y su acción).
     */
    internal const val walletShortcutName = "AllThis · Aviso de Wallet"
    internal const val kutxabankShortcutName = "AllThis · Aviso de Kutxabank"

    /** Dónde se crea la automatización: dentro de un atajo en iOS 27; en la pestaña de automatizaciones en iOS 26 o anterior. */
    private fun otherShortcut(name: String) =
        "En Atajos, crea otro atajo, aparte del de Apple Pay (por ejemplo, «$name») › Automatización"
    private const val older = "En iOS 26 o anterior, la automatización se crea aparte: pestaña «Automatización» › «+»."
    private const val blank = "Marca «Ejecutar inmediatamente» (si no, iOS pregunta en cada pago). En iOS 26 o anterior, pulsa después «Siguiente» › «Nueva automatización en blanco»."
    private const val added = "Si ya añadiste el atajo «${ExpenseCapture.sharedShortcutName}», no sigas esta receta ni le añadas acciones (ya trae la suya): " +
        "ábrelo › Automatización, comprueba que están tus tarjetas y que está marcado «Ejecutar inmediatamente», y activa el interruptor."

    /** [action]: la acción «Registrar gasto en AllThis» está de verdad (instalada directamente y con Metadata.appintents). */
    fun steps(source: String, lc: Boolean, action: Boolean = !lc): List<String> {
        val start = when (source) {
            CaptureSource.TRANSACTION -> listOf(
                added,
                "Si no lo tienes, en Atajos crea un atajo llamado «${ExpenseCapture.sharedShortcutName}» › Automatización › «Transacción». $older",
                "Elige tus tarjetas de Wallet (y, si sale, las categorías de comercio). Solo salta al pagar acercando el iPhone, no en webs ni apps, y no avisa de devoluciones.",
                blank,
            )
            CaptureSource.KUTXABANK -> listOf(
                "En la app de Kutxabank: Buzón › Configurar notificaciones › Tarjetas › activa «Cargos en tarjeta» con el importe mínimo. Es el único aviso que recoge también los pagos con el Apple Watch.",
                "En Ajustes del iPhone › Notificaciones › Kutxabank: «Permitir notificaciones» y «Entrega inmediata» (fuera del resumen programado).",
                "${otherShortcut(kutxabankShortcutName)} › «Notificación» › elige la app Kutxabank. No pongas filtros de título ni subtítulo (fallan): AllThis filtra solo. $older",
                blank,
            )
            else -> listOf(
                "En Ajustes del iPhone › Notificaciones › Cartera: «Permitir notificaciones» y «Entrega inmediata». Recoge también los pagos online con Apple Pay, pero no los del Apple Watch.",
                "${otherShortcut(walletShortcutName)} › «Notificación» › elige la app Cartera. No pongas filtros de título ni subtítulo (fallan): AllThis filtra solo. $older",
                blank,
            )
        }
        val end = listOf(
            "Comprueba que la automatización está activada: ábrela y activa el interruptor de arriba.",
            "Pulsa ⓘ › Privacidad › «Permitir ejecución con el dispositivo bloqueado».",
            "Haz un pago pequeño y vuelve a AllThis: el gasto sale en Finanzas y en el historial de abajo. Si iOS pregunta por Recordatorios, «Permitir siempre». Si no llega, mira «Diagnóstico».",
        )
        return start + ExpenseCapture.recipe(source, direct = action) + end
    }

    /** Solo para quien prefiera abrir AllThis en cada pago (dentro de LiveContainer, enlace de lanzamiento). */
    val immediate = listOf(
        "Plan B (abre AllThis en cada pago y no funciona con el iPhone bloqueado): en vez de «Añadir recordatorio nuevo», usa «Texto» con el enlace allthis://gasto?importe=…&comercio=…, «Codificar en Base64» con «Saltos de línea: Ninguno» y «Abrir URLs» con el enlace de lanzamiento de LiveContainer que sale en Diagnóstico.",
    )
}

/** Finanzas › «Captura automática de gastos». */
@Composable
fun BankCaptureScreen(store: Store, onBack: () -> Unit, onCuts: () -> Unit) {
    val data by store.data.collectAsState()
    val status by Inboxes.status.collectAsState()
    val drop by ExpenseCapture.lastDrop.collectAsState()
    val info = remember { hostInfo() }
    val lc = info.mode == InstallMode.LIVECONTAINER
    // La acción solo se da por disponible si la app trae Metadata.appintents (se mira al ejecutarse, no se da por hecho).
    val metadata = remember { "acciones" in InstallModes.built }
    val action = info.mode == InstallMode.DIRECT && metadata
    var msg by rememberField<String?>(null)
    // Permiso de avisos de iOS (sin preguntar): para decir si el aviso «Gasto anotado» puede salir.
    var notifyPermission by remember { mutableStateOf<Boolean?>(true) }
    LaunchedEffect(Unit) { runCatching { Notifier.permission { notifyPermission = it } } }
    var consent by remember { mutableStateOf(false) }
    var guide by rememberField(CaptureSource.WALLET)
    var link by rememberField(data.capture.shortcutLink, true)
    ForgetLogin({ link }) { link = store.data.value.capture.shortcutLink }
    var editing by rememberField<String?>(null)
    // «Hacerlo a mano»: null = según haya enlace del atajo (plegado) o no (abierto); si no, lo que eligió la persona.
    var manualOpen by rememberField<Boolean?>(null)
    val prepared = ExpenseCapture.INBOX_KEY in data.reminderListIds
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Captura automática de gastos", onBack, icon = AllThisIcons.Wallet)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("captura-pantalla"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // ── Estado y modo ──
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-estado")) {
                Title("Estado")
                Text(InstallModes.headline(info), color = AllThisColors.Ink, modifier = Modifier.testTag("captura-modo"))
                Soft(if (lc) "Dentro de LiveContainer, los atajos dejan cada gasto en la lista «${ExpenseCapture.LIST_NAME}» de Recordatorios y AllThis lo recoge al abrirla o al volver a ella. Sin abrir AllThis al pagar."
                    else if (action) "Instalada directamente: la acción «${ExpenseCapture.SHORTCUT_NAME}» guarda el gasto en segundo plano sin abrir AllThis. El buzón de Recordatorios queda como respaldo."
                    else if (info.mode == InstallMode.DIRECT) "Instalada directamente, pero esta AllThis no trae los datos de sus acciones para Atajos: usa el buzón de Recordatorios, que funciona igual."
                    else "No se sabe cómo está instalada AllThis: usa el buzón de Recordatorios, que funciona en los dos modos.", Modifier.testTag("captura-via"))
                SwitchRow("Captura automática", !data.capture.paused, { store.setCapturePaused(!it) }, Modifier.testTag("captura-activa"),
                    subtitle = if (data.capture.paused) "En pausa: lo que llegue se queda pendiente y entra en Finanzas cuando la actives." else "Activa: lo que llegue entra en Finanzas.")
                val pending = ExpenseCapture.unconfirmed(data)
                if (pending.isNotEmpty()) Text("${pending.size} pago${if (pending.size == 1) "" else "s"} detectado${if (pending.size == 1) "" else "s"} por «Transacción» sin confirmar (abajo).",
                    color = AllThisColors.InkSoft, modifier = Modifier.testTag("captura-sin-confirmar"))
                val noAmount = data.pendingExpenses.count { !it.isDemo }
                if (noAmount > 0) Text(if (noAmount == 1) "1 gasto sin importe por revisar (abajo)." else "$noAmount gastos sin importe por revisar (abajo).",
                    color = AllThisColors.InkSoft, modifier = Modifier.testTag("captura-sin-importe-aviso"))
                Soft("Todo se calcula en este iPhone: AllThis no se conecta a tu banco ni envía nada a Internet. Funciona solo con lo que te avisa el iPhone; si un aviso no llega (iOS a veces los pierde), importa el extracto en CSV.")
            }
            // ── Fuentes ──
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-fuentes")) {
                Title("Fuentes")
                val last = ExpenseCapture.lastBySource(data)
                CaptureSource.switchable.forEach { src ->
                    Column(Modifier.testTag("captura-fuente-$src")) {
                        SwitchRow(CaptureSource.label(src), src !in data.capture.offSources, { store.setCaptureSource(src, it) }, Modifier.testTag("captura-fuente-switch-$src"))
                        val l = last[src]
                        Soft(if (l == null) "Todavía no ha llegado ningún gasto de esta fuente."
                            else "Último: ${Format.date(Format.dayOf(l.first.at))} ${Time.hhmm(l.first.at)}" + (l.second?.let { m -> " · ${Format.money(m.cents)}" + (if (m.merchant.isNotBlank()) " · ${Merchant.display(m.merchant)}" else "") } ?: "") +
                                " · por ${CaptureVia.label(l.first.via)}", Modifier.testTag("captura-fuente-ultimo-$src"))
                    }
                }
            }
            // ── Entrada: buzón de Recordatorios y acción ──
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-buzon")) {
                Title("Buzón de Recordatorios «${ExpenseCapture.LIST_NAME}»")
                Soft(if (lc) "Es la vía que funciona dentro de LiveContainer." else "Funciona en los dos modos; instalada directamente queda como respaldo de la acción.")
                Text(Inboxes.describe(data, ExpenseCapture.INBOX_KEY), color = AllThisColors.Ink, modifier = Modifier.testTag("captura-buzon-estado"))
                val access = AppleReminders.status()
                if (prepared && access != CalAccess.GRANTED) Text(com.allthis.ios.data.RemindersText.explain(access), color = AllThisColors.Danger, modifier = Modifier.testTag("captura-buzon-permiso"))
                AppleReminders.blocked()?.let { Text(it, color = AllThisColors.Danger, modifier = Modifier.testTag("captura-buzon-bloqueado")) }
                if (consent && !prepared) Column(Modifier.testTag("captura-buzon-aviso")) {
                    Text(Inboxes.consentText(ExpenseCapture.inbox), color = AllThisColors.Ink)
                    // El texto del permiso que enseña iOS es el general de AllThis («No los copia a AllThis»): este buzón es la
                    // excepción, y se dice aquí antes de pedirlo (revisión del 10-dic).
                    Soft("En este buzón sí se copia: el importe, el comercio y la tarjeta de cada recordatorio de «${ExpenseCapture.LIST_NAME}» se guardan como gasto en Finanzas. " +
                        "Es la única lista que AllThis copia; el texto del permiso de iOS habla de tus otros Recordatorios.", Modifier.testTag("captura-buzon-aviso-gastos"))
                    FlowRow {
                        SubtleButton("Preparar", { consent = false; Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { msg = it } }, Modifier.testTag("captura-buzon-seguir"), icon = AllThisIcons.Check)
                        SubtleButton("Cancelar", { consent = false }, Modifier.testTag("captura-buzon-cancelar"))
                    }
                } else FlowRow {
                    SubtleButton(if (prepared) "Preparar otra vez" else "Preparar", { if (prepared) Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { msg = it } else consent = true },
                        Modifier.testTag("captura-buzon-preparar"), icon = AllThisIcons.Check)
                    SubtleButton("Revisar ahora", {
                        // Primero los archivos de la acción (al momento) y después Recordatorios, que contesta más tarde: el mensaje
                        // final lleva los dos (antes el de Recordatorios pisaba el de la acción).
                        val n = ExpenseCapture.syncDrop(store)
                        val fromAction = if (n > 0) " Y $n de la acción «${ExpenseCapture.SHORTCUT_NAME}»." else ""
                        msg = "Revisando…$fromAction"
                        Inboxes.sync(store, AppTrigger.MANUAL) { st ->
                            val r = st.lists[ExpenseCapture.INBOX_KEY]
                            msg = (st.skipped ?: r?.error ?: "Revisado: ${r?.saved ?: 0} nuevos, ${r?.repeated ?: 0} repetidos, ${r?.discarded ?: 0} descartados" +
                                (r?.kept?.takeIf { it > 0 }?.let { ", $it pendientes" } ?: "") + ".") + fromAction
                        }
                    }, Modifier.testTag("captura-revisar"), icon = AllThisIcons.Refresh)
                }
                Title("Acción «${ExpenseCapture.SHORTCUT_NAME}»", Modifier.padding(top = 10.dp))
                val accion = InstallModes.features(info).firstOrNull { it.key == "acciones" }
                Text(when {
                    lc -> "No disponible dentro de LiveContainer: LiveContainer no puede registrar acciones de la app invitada (LiveContainer #1567). Usa el buzón de Recordatorios."
                    action -> "Disponible: en Atajos, busca «AllThis» entre las acciones. Guarda el gasto en segundo plano (iOS 26 o posterior; en versiones anteriores, sin abrir la app igualmente) y entra en Finanzas al abrir AllThis. " +
                        "Si el aviso no es un pago (un código, el saldo, un ingreso), la acción no guarda su texto."
                    info.mode == InstallMode.DIRECT -> "No disponible en esta versión: a esta AllThis le faltan los datos de sus acciones (Metadata.appintents) y Atajos no la enseñaría. Usa el buzón de Recordatorios."
                    else -> accion?.why ?: "No se sabe si está disponible."
                }, color = if (lc) AllThisColors.InkSoft else AllThisColors.Ink, modifier = Modifier.testTag("captura-accion"))
                drop?.let { Soft(it, Modifier.testTag("captura-accion-leidos")) }
                if (status.lastRunAt > 0) Soft("Última revisión del buzón: ${Time.hhmm(status.lastRunAt)}" + (status.skipped?.let { " · $it" } ?: ""))
            }
            // ── Añadir el atajo (0.14): en iOS 27 el atajo compartido lleva dentro la automatización ──
            val bundled = remember { runCatching { ExpenseDrop.bundledShortcut() }.getOrNull() }
            val choice = ExpenseCapture.shortcutChoice(data.capture.shortcutLink, hasBundled = bundled != null)
            // El atajo deja los gastos en la lista «AllThis · Gastos»: si el buzón no está preparado, se prepara antes de abrirlo
            // (así la lista existe cuando Atajos pregunta cuál usar).
            val addShortcut: (() -> Unit) -> Unit = { open ->
                if (prepared) open() else Inboxes.prepare(store, ExpenseCapture.INBOX_KEY) { m ->
                    msg = m
                    if (ExpenseCapture.INBOX_KEY in store.data.value.reminderListIds) open()
                }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-atajo")) {
                Title("Añadir el atajo")
                when (choice) {
                    is ShortcutChoice.Link -> {
                        Soft(if (choice.pasted) "Atajo del enlace de iCloud que pegaste. Se abre en la app Atajos."
                            else "Atajo «${ExpenseCapture.sharedShortcutName}», compartido por AllThis. Funciona igual instalada directamente y dentro de LiveContainer, porque solo usa Recordatorios.",
                            Modifier.testTag("captura-atajo-origen"))
                        if (!prepared) Soft("Antes se prepara el buzón: " + Inboxes.consentText(ExpenseCapture.inbox), Modifier.padding(top = 4.dp).testTag("captura-atajo-buzon"))
                        PrimaryButton(if (prepared) "Añadir el atajo" else "Preparar el buzón y añadir el atajo", { addShortcut { Links.open(choice.url) } },
                            Modifier.padding(top = 6.dp).testTag("captura-atajo-anadir"))
                        // Uno debajo de otro: en un iPhone estrecho (o con el texto grande) no caben los dos en una fila.
                        Column {
                            SubtleButton("Otra forma de abrirlo", { addShortcut { Links.open(choice.alternative) } }, Modifier.testTag("captura-atajo-alternativa"), icon = AllThisIcons.Link)
                            SubtleButton("Copiar el enlace", { Clipboard.copy(choice.url); msg = "Enlace copiado: ábrelo en Safari si Atajos no se abre." },
                                Modifier.testTag("captura-atajo-copiar"), icon = AllThisIcons.Copy)
                        }
                    }
                    ShortcutChoice.Bundled -> {
                        Soft("Esta AllThis trae, firmado, el atajo «${ExpenseCapture.bundledShortcutName}». Ábrelo con Atajos desde la hoja de compartir.", Modifier.testTag("captura-atajo-origen"))
                        // Es un respaldo: no consta que lleve la automatización de iOS 27, así que no se enseñan los pasos para activarla.
                        Soft("Es un respaldo y puede que no traiga la automatización que lo pone en marcha al pagar. Después de añadirlo, abre «${ExpenseCapture.bundledShortcutName}» en Atajos: " +
                            "si no tiene Automatización, créala con «Hacerlo a mano» (abajo).", Modifier.padding(top = 4.dp).testTag("captura-atajo-respaldo"))
                        if (!prepared) Soft("Antes se prepara el buzón: " + Inboxes.consentText(ExpenseCapture.inbox), Modifier.padding(top = 4.dp).testTag("captura-atajo-buzon"))
                        PrimaryButton(if (prepared) "Añadir el atajo" else "Preparar el buzón y añadir el atajo",
                            { addShortcut { msg = if (ExpenseDrop.shareBundledShortcut()) null else "No se pudo abrir el atajo." } }, Modifier.padding(top = 6.dp).testTag("captura-atajo-anadir"))
                    }
                    ShortcutChoice.Manual -> Soft("Todavía no hay un atajo compartido de AllThis ni has pegado un enlace de iCloud, e iOS no deja que una app cree atajos. " +
                        "Hazlo a mano (abajo) o pega aquí el enlace de iCloud si alguien te lo comparte.", Modifier.testTag("captura-atajo-sin"))
                }
                // Los pasos de iOS 27 son los del atajo compartido (lleva dentro la automatización); el de respaldo no consta que la traiga.
                if (choice is ShortcutChoice.Link) {
                    Text("Después, en iOS 27:", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkMuted, modifier = Modifier.padding(top = 8.dp))
                    Steps(ExpenseCapture.importSteps, Modifier.testTag("captura-atajo-pasos"))
                    Soft("Si al añadirlo se perdieron las tarjetas o los permisos, o tu iPhone tiene iOS 26 o anterior, hazlo a mano (abajo).", Modifier.padding(top = 4.dp))
                }
                AllThisTextField(link, { link = it.take(300) }, "Enlace de iCloud del atajo", Modifier.fillMaxWidth().padding(top = 6.dp).testTag("captura-atajo-enlace"))
                SubtleButton("Guardar enlace", {
                    msg = store.setCaptureShortcutLink(link) ?: if (link.isBlank()) "Enlace quitado." else "Enlace guardado."
                    // Se enseña tal como se ha guardado (normalizado).
                    if (ExpenseCapture.validShortcutLink(link) || link.isBlank()) link = store.data.value.capture.shortcutLink
                }, Modifier.testTag("captura-atajo-guardar"), icon = AllThisIcons.Check)
            }
            // ── Guía paso a paso con capturas (0.14, plegada al principio; AtajoGuia.kt) ──
            AtajoGuiaDesplegable()
            // ── Hacerlo a mano (plegado si hay enlace del atajo compartido) ──
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-asistente")) {
                // Abierta si no hay atajo o si solo está el de respaldo (que puede no traer la automatización).
                val open = manualOpen ?: (choice !is ShortcutChoice.Link)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title("Hacerlo a mano (iOS 26 o anterior, o si se perdieron las tarjetas)", Modifier.weight(1f))
                    SubtleButton(if (open) "Ocultar" else "Ver", { manualOpen = !open }, Modifier.testTag("captura-a-mano"))
                }
                if (open) {
                    Soft("Hay tres automatizaciones posibles; cada una es opcional y AllThis junta el mismo pago si llega por dos. Crea a mano la que quieras si no puedes añadir el atajo de arriba.")
                    ChoiceChips(listOf(CaptureSource.WALLET, CaptureSource.TRANSACTION, CaptureSource.KUTXABANK), guide, {
                        when (it) { CaptureSource.WALLET -> "Aviso de Wallet"; CaptureSource.TRANSACTION -> "Transacción"; else -> "Kutxabank" }
                    }, { guide = it })
                    Steps(CaptureGuide.steps(guide, lc, action), Modifier.testTag("captura-pasos"))
                    if (lc) Soft(CaptureGuide.immediate.first(), Modifier.padding(top = 6.dp))
                    Soft("Aviso: en iOS 27.0 la automatización «Notificación» a veces no salta (foro de Apple 852334, FB25255777). «Transacción» es la más fiable, pero solo en tienda; por eso se marca «detectado» hasta que la confirma un aviso.",
                        Modifier.padding(top = 6.dp))
                    SubtleButton("Copiar la receta", {
                        Clipboard.copy(ExpenseCapture.recipe(guide, direct = action).mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")); msg = "Receta copiada."
                    }, Modifier.testTag("captura-receta-copiar"), icon = AllThisIcons.Copy)
                }
            }
            // ── Probar y aviso ──
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-probar-tarjeta")) {
                Title("Probar")
                Soft("Crea un gasto de prueba de 0,01 € marcado como ejemplo, lo pasa por el buzón (si está preparado), el lector y la clasificación, y lo quita. No queda nada en Finanzas.")
                PrimaryButton("Probar", { ExpenseCapture.selfTest(store) { msg = it } }, Modifier.testTag("captura-probar"))
                SwitchRow("Aviso «Gasto anotado»", data.capture.notify, { on ->
                    store.setCaptureNotify(on)
                    // Sin el permiso de avisos de iOS no sale nada: se pide al activarlo (no hace falta ninguna clave de Info).
                    if (on) store.askNotify { ok -> notifyPermission = ok }
                }, Modifier.testTag("captura-avisar"),
                    subtitle = "Opcional. Enseña el importe y el comercio en la pantalla bloqueada (con Finanzas protegida, no). " +
                        (if (action) "Con la acción, avisa al pagar si es un pago (no con códigos, saldos ni ingresos, ni con la captura en pausa); con el buzón, al entrar en AllThis."
                        else "Avisa al entrar en AllThis, cuando el gasto llega por el buzón."))
                if (data.capture.notify) {
                    val problems = listOfNotNull(
                        if (notifyPermission == false) "iOS no deja avisar a AllThis: actívalo en Ajustes del iPhone › Notificaciones › ${if (lc) "LiveContainer" else "AllThis"}." else null,
                        if (!data.remindersOn) "Los avisos de AllThis están apagados (Ajustes › Avisos): los gastos que entran por el buzón no avisarán." else null,
                    )
                    if (problems.isNotEmpty()) Text(problems.joinToString(" "), color = AllThisColors.Danger, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("captura-avisar-problema"))
                }
            }
            // ── Pagos que se completaron en Recordatorios sin llegar a Finanzas ──
            if (prepared) AllThisCard(Modifier.fillMaxWidth().testTag("captura-recuperar")) {
                // No se guarda: lo que falta puede apuntarse a mano mientras tanto, y se añadiría dos veces.
                var lost by remember { mutableStateOf<List<LostPayment>?>(null) }
                var note by remember { mutableStateOf<String?>(null) }
                fun search(then: String? = null) = ExpenseRecovery.find(store) { l, err ->
                    lost = if (err == null) l else null
                    note = err ?: then ?: if (l.isEmpty()) "No falta ningún pago." else null
                }
                Title("Pagos que faltan")
                Soft("Busca en «${ExpenseCapture.LIST_NAME}» los pagos del último año que ya están completados y no están en Finanzas. Tú eliges cuáles añadir.")
                SubtleButton("Buscar", { search() }, Modifier.testTag("captura-recuperar-buscar"), icon = AllThisIcons.Refresh)
                val found = lost.orEmpty()
                found.take(50).forEach { l ->
                    Row(Modifier.testTag("captura-recuperar-${l.id}"), verticalAlignment = Alignment.CenterVertically) {
                        Text("${Format.date(Format.dayOf(l.at))} · ${if (l.refund) "+" else ""}${Format.money(l.cents)}" + (if (l.currency != "EUR") " (${l.currency})" else "") +
                            (if (l.merchant.isNotBlank()) " · ${Merchant.display(l.merchant)}" else ""), color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        SubtleButton("Añadir", { search(ExpenseRecovery.add(store, listOf(l))) }, Modifier.testTag("captura-recuperar-anadir-${l.id}"))
                    }
                }
                if (found.size > 50) Soft("Y ${found.size - 50} más.")
                if (found.size > 1) SubtleButton("Añadir los ${found.size}", { search(ExpenseRecovery.add(store, found)) }, Modifier.testTag("captura-recuperar-todos"), icon = AllThisIcons.Check)
                note?.let { Text(it, color = AllThisColors.SageDeep, modifier = Modifier.testTag("captura-recuperar-nota")) }
            }
            msg?.let { Text(it, color = AllThisColors.SageDeep, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("captura-mensaje")) }
            // ── Sin importe (acción de Atajos) ──
            PendingExpensesCard(data, store) { msg = it }
            // ── Detectados sin confirmar ──
            val unconfirmed = ExpenseCapture.unconfirmed(data)
            if (unconfirmed.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth().testTag("captura-detectados")) {
                Title("Detectados sin confirmar")
                Soft("La automatización «Transacción» también salta con pagos rechazados. Cuando llega el aviso de Wallet o del banco se confirman solos; si sabes que se cobró, confírmalo tú.")
                unconfirmed.sortedByDescending { it.createdAt }.take(10).forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${Format.date(m.date)} · ${Format.money(m.cents)} · ${m.note}", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        SubtleButton("Confirmar", { store.confirmCaptured(m.id) }, Modifier.testTag("captura-confirmar-${m.id}"))
                    }
                }
            }
            // ── Historial ──
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-historial")) {
                Title("Historial de importaciones")
                val log = data.captureLog.filter { !it.isDemo }.sortedByDescending { it.at }.take(20)
                if (log.isEmpty()) Soft("Todavía no ha llegado nada.")
                log.forEach { e ->
                    val m = data.movements.firstOrNull { it.id == e.movementId } ?: data.heldMovements.firstOrNull { it.id == e.movementId }
                    Column(Modifier.padding(top = 6.dp).testTag("captura-historial-${e.id}")) {
                        Text("${Format.date(Format.dayOf(e.at))} ${Time.hhmm(e.at)} · ${CaptureSource.label(e.source)}", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink,
                            style = MaterialTheme.typography.bodyMedium)
                        Soft(CaptureOutcome.label(e.outcome) + (m?.let { " · ${Format.money(it.cents)}" + (if (it.merchant.isNotBlank()) " · ${Merchant.display(it.merchant)}" else "") + " · ${it.category}" } ?: ""))
                        if (m != null && data.movements.any { it.id == m.id } && !m.income) {
                            if (editing == e.id) {
                                ChoiceChips(data.expenseCategories(), m.category, { it }, { c -> store.recategorizeCaptured(m.id, c); editing = null; msg = "Categoría cambiada. Los próximos de este comercio irán a «$c»." })
                            } else SubtleButton("Cambiar categoría", { editing = e.id }, Modifier.testTag("captura-categoria-${e.id}"), icon = AllThisIcons.Edit)
                        }
                    }
                }
            }
            // ── Diagnóstico ──
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-diagnostico")) {
                Title("Diagnóstico")
                val last = data.captureLog.maxByOrNull { it.at }
                Text(if (last == null) "Todavía no ha llegado ningún mensaje."
                    else "Último mensaje: ${Format.date(Format.dayOf(last.at))} ${Time.hhmm(last.at)}, por ${CaptureVia.label(last.via)}, fuente «${CaptureSource.label(last.source)}». " +
                        "Campos: ${last.fields.ifBlank { "ninguno" }}. Resultado: ${CaptureOutcome.label(last.outcome)}.",
                    color = AllThisColors.Ink, modifier = Modifier.testTag("captura-diagnostico-ultimo"))
                Soft(when {
                    data.capture.paused -> "La captura está en pausa."
                    !prepared && !action ->"Falta preparar el buzón: sin él no entra nada."
                    last == null -> "Si has pagado y no llega nada: comprueba que la automatización está activada, que tiene «Ejecutar inmediatamente» y que el aviso del banco o de Wallet está en «Entrega inmediata». " +
                        "Si añadiste el atajo, ábrelo y elige la lista «${ExpenseCapture.LIST_NAME}»."
                    last.outcome == CaptureOutcome.NO_AMOUNT || last.outcome == CaptureOutcome.HELD -> "El último no traía importe: en «Transacción», pasa la variable «Importe» (si llega a 0, sácala con «Obtener valor del diccionario»)."
                    last.outcome == CaptureOutcome.BROKEN -> "El último no se pudo leer: usa la acción «Diccionario» de Atajos (escapa las comas y comillas)."
                    else -> "Sin datos del pago en el diagnóstico: solo qué campos llegaron y qué se hizo."
                }, Modifier.testTag("captura-diagnostico-consejo"))
            }
            // ── Categorías aprendidas ──
            AllThisCard(Modifier.fillMaxWidth().testTag("captura-categorias")) {
                Title("Categorías por comercio")
                Soft("AllThis clasifica cada comercio con un diccionario local y aprende cuando cambias la categoría de un gasto: los próximos del mismo comercio irán a esa.")
                if (data.merchantRules.isEmpty()) Soft("Aún no has corregido ninguna.")
                data.merchantRules.sortedBy { it.key }.forEach { r ->
                    Row(Modifier.testTag("captura-regla-${r.key}"), verticalAlignment = Alignment.CenterVertically) {
                        Text("${r.key} → ${r.category}", color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                        SubtleButton("Quitar", { store.deleteMerchantRule(r.key) })
                    }
                }
            }
            PrimaryButton("Dónde puedes recortar", onCuts, Modifier.fillMaxWidth().testTag("captura-recortar"))
        }
    }
}

// ───────────────────────────── Dónde puedes recortar ─────────────────────────────

@Composable
private fun CompareBar(b: CutBar, max: Long, tag: String) {
    val nowFrac = if (max <= 0) 0f else (b.now.toFloat() / max).coerceIn(0f, 1f)
    val avgFrac = if (max <= 0 || b.avg == null) 0f else (b.avg.toFloat() / max).coerceIn(0f, 1f)
    val desc = "${b.key}: ${Format.money(b.now)} este mes" + (b.avg?.let { ", media ${Format.money(it)}" } ?: "")
    Column(Modifier.padding(top = 6.dp).testTag(tag).semantics { contentDescription = desc }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(b.key, color = AllThisColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(Format.money(b.now) + (SpendCuts.change(b)?.let { "  ($it)" } ?: ""), color = AllThisColors.Ink, style = MaterialTheme.typography.bodySmall)
        }
        Bar(nowFrac, AllThisColors.Sage)
        if (b.avg != null) Bar(avgFrac, AllThisColors.InkMuted.copy(alpha = 0.5f))
    }
}

@Composable
private fun Bar(frac: Float, color: Color) {
    Box(Modifier.fillMaxWidth().padding(top = 2.dp).height(8.dp).background(AllThisColors.SurfaceSubtle, RoundedCornerShape(4.dp))) {
        if (frac > 0f) Box(Modifier.fillMaxWidth(frac).height(8.dp).background(color, RoundedCornerShape(4.dp)))
    }
}

/** Finanzas › «Dónde puedes recortar». */
@Composable
fun SpendCutsScreen(data: AppData, onBack: () -> Unit) {
    val today = Format.today()
    val r = remember(data, today) { SpendCuts.build(data, today) }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Dónde puedes recortar", onBack, icon = AllThisIcons.Trend)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AllThisCard(Modifier.fillMaxWidth().testTag("recortar-resumen")) {
                Title("Resumen")
                Text(when {
                    r.totalSaving > 0 -> "Podrías ahorrar unos ${Format.moneyShort(r.totalSaving)} al mes con las propuestas de abajo (estimación; si dos hablan del mismo gasto, cuenta una sola vez)."
                    r.paceSaving > 0 -> "Sin recortes concretos, pero a este ritmo acabarás el mes por encima de tu media (mira «Previsión de fin de mes» abajo)."
                    else -> "No hay propuestas de recorte con ahorro claro este mes."
                }, color = AllThisColors.Ink, modifier = Modifier.testTag("recortar-ahorro"))
                if (r.totalSaving > 0 && r.paceSaving > 0) Soft("La previsión del mes no se suma: ya incluye esos mismos gastos.", Modifier.testTag("recortar-ahorro-ritmo"))
                Soft("Este mes (${SpendCuts.daysIn(r)} días) frente a la media de " + when (r.monthsBack) { 0 -> "ningún mes anterior (aún no hay historial)"; 1 -> "1 mes anterior"; else -> "${r.monthsBack} meses anteriores" } +
                    ". Incluye ${r.captured} gasto${if (r.captured == 1) "" else "s"} capturado${if (r.captured == 1) "" else "s"} al pagar; los de ejemplo no cuentan.", Modifier.testTag("recortar-base"))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(12.dp).height(8.dp).background(AllThisColors.Sage, RoundedCornerShape(2.dp))); Soft("  este mes   ")
                    Box(Modifier.width(12.dp).height(8.dp).background(AllThisColors.InkMuted.copy(alpha = 0.5f), RoundedCornerShape(2.dp))); Soft("  media mensual")
                }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("recortar-categorias")) {
                Title("En qué gastas más (por categoría)")
                if (r.categories.isEmpty()) Soft("Sin gastos este mes.")
                val max = r.categories.maxOfOrNull { maxOf(it.now, it.avg ?: 0) } ?: 0
                r.categories.take(8).forEach { CompareBar(it, max, "recortar-categoria-${it.key}") }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("recortar-comercios")) {
                Title("Por comercio")
                if (r.merchants.isEmpty()) Soft("Sin comercios este mes (los gastos sin comercio no salen aquí).")
                val max = r.merchants.maxOfOrNull { maxOf(it.now, it.avg ?: 0) } ?: 0
                r.merchants.forEach { CompareBar(it, max, "recortar-comercio-${it.key}") }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("recortar-menos")) {
                Title("En qué gastas menos")
                if (r.least.isEmpty()) Soft("Sin gastos este mes.")
                r.least.forEach { Text("${it.key}: ${Format.money(it.now)}" + (SpendCuts.change(it)?.let { c -> " ($c frente a tu media)" } ?: ""), color = AllThisColors.Ink) }
            }
            AllThisCard(Modifier.fillMaxWidth().testTag("recortar-propuestas")) {
                Title("Propuestas")
                if (r.tips.isEmpty()) Soft("Nada que proponer: ni suscripciones que se solapen, ni subidas, ni comercios que crezcan, ni pequeños gastos que sumen mucho.")
                r.tips.forEach { t ->
                    Column(Modifier.padding(top = 8.dp).testTag("recortar-propuesta-${t.key}")) {
                        Text(t.title + if (t.savingCents > 0) " · ahorro ~${Format.moneyShort(t.savingCents)}/mes" else "", fontWeight = FontWeight.SemiBold, color = AllThisColors.Ink)
                        Soft(t.text)
                    }
                }
                Soft("Los ahorros son estimaciones al mes con tus propios datos. AllThis no sabe cuánto usas cada suscripción.", Modifier.padding(top = 8.dp))
            }
        }
    }
}

/** Ejemplo de enlace del gasto, para la tarjeta de «Atajos de Apple». */
internal val captureExampleJson = """{"v":1,"tipo":"gasto","fuente":"wallet-aviso","titulo":"Kutxabank","subtitulo":"Mercadona, Bilbao","cuerpo":"12,34 €"}"""

@Composable
internal fun CaptureJsonExample(onCopy: (String) -> Unit) {
    SelectionContainer { Text(captureExampleJson, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = AllThisColors.Ink) }
    Row { SubtleButton("Copiar", { Clipboard.copy(captureExampleJson); onCopy("Copiado el ejemplo del buzón de gastos.") }, icon = AllThisIcons.Copy) }
}
