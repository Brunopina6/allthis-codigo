package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ChoiceChips
import com.allthis.core.designsystem.component.PrimaryButton
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.SwitchRow
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.core.designsystem.theme.ThemeTints
import com.allthis.ios.Screen
import com.allthis.ios.data.AppData
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.Demo
import com.allthis.ios.data.Device
import com.allthis.ios.data.dropPhoto
import com.allthis.ios.data.FileIo
import com.allthis.ios.data.Format
import com.allthis.ios.data.Links
import com.allthis.ios.data.Prefs
import com.allthis.ios.data.Store
import com.allthis.ios.data.enableReminders
import com.allthis.ios.data.addDemo
import com.allthis.ios.data.removeDemo
import com.allthis.ios.data.setAnimations
import com.allthis.ios.data.setAvatar
import com.allthis.ios.data.setBubbles
import com.allthis.ios.data.setHaptics
import com.allthis.ios.data.setHideInSwitcher
import com.allthis.ios.data.setLockAfter
import com.allthis.ios.data.setQrHistory
import com.allthis.ios.data.setShowSeconds
import com.allthis.ios.data.setSnoozeMinutes
import com.allthis.ios.data.setThemeTint
import com.allthis.ios.data.setUserName

/**
 * Apartado de Ajustes al que llevar al abrirlo (9-dic): lo ponen el «Ir a» del buscador y el chequeo de seguridad. Ajustes baja
 * hasta él y lo olvida.
 */
object SettingsAnchor {
    const val PROFILE = "sec-perfil"
    const val NOTIFY = "sec-avisos"
    const val LOOK = "sec-apariencia"
    const val SECURITY = "sec-seguridad"
    const val BACKUP = "sec-copia"
    const val THEME = "sec-tema"
    const val DATA = "sec-datos"
    var target by mutableStateOf<String?>(null)
}

@Composable
fun SettingsScreen(data: AppData, store: Store, onBack: () -> Unit, go: (Screen) -> Unit = {}) {
    var message by remember { mutableStateOf<String?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // «Ir a» un apartado: se baja hasta que aparece y se deja arriba.
    LaunchedEffect(SettingsAnchor.target) {
        val key = SettingsAnchor.target ?: return@LaunchedEffect
        // Se espera a que la lista se haya dibujado (antes no se sabe qué hay debajo).
        androidx.compose.runtime.snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 }
        var tries = 0
        while (listState.layoutInfo.visibleItemsInfo.none { it.key == key } && listState.canScrollForward && tries < 60) { listState.scrollBy(400f); tries++ }
        listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.let { listState.scrollToItem(it.index) }
        SettingsAnchor.target = null
    }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Ajustes", onBack, icon = AllThisIcons.Settings)
        // Buscador fijo arriba (rediseño, orden 6): lleva al ajuste exacto sin perder los enlaces de siempre.
        com.allthis.core.designsystem.component.AllThisTextField(query, { query = it }, "Buscar en Ajustes",
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("ajustes-buscar"), leading = AllThisIcons.Search)
        if (query.isNotBlank()) {
            val found = SettingsSearch.find(query)
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("ajustes-resultados")) {
                if (found.isEmpty()) item {
                    Text("No hay ningún ajuste con «${query.trim()}». Prueba con otra palabra, como «copia», «tema» o «avisos».",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("ajustes-sin-resultados"))
                }
                items(found, key = { it.id }) { e ->
                    AllThisCard(Modifier.fillMaxWidth()) {
                        NavLine(AllThisIcons.Settings, e.title, e.where, Modifier.testTag("ajustes-resultado-${e.id}")) {
                            query = ""
                            if (e.screen != null) go(e.screen) else SettingsAnchor.target = e.anchor
                        }
                    }
                }
            }
        } else LazyColumn(state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = SettingsAnchor.PROFILE) { Section("Tu perfil") }
            item { ProfileCard(data, store) { message = it } }
            item { Section("Organización") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    NavLine(AllThisIcons.Tune, "Personalizar inicio", "Ordena y oculta tarjetas, accesos y modo sencillo", Modifier.testTag("ir-personalizar")) { go(Screen.CustomizeHome) }
                    NavLine(AllThisIcons.Star, "Módulos", "Activa solo lo que necesitas (no se borra nada)", Modifier.testTag("ir-modulos")) { go(Screen.Modules) }
                    NavLine(AllThisIcons.Place, "Lugares y domicilio", "Casa, aviso al salir y recordatorios por ubicación", Modifier.testTag("ir-lugares")) { go(Screen.Places) }
                }
            }
            item(key = SettingsAnchor.NOTIFY) { Section("Avisos") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Avisos de AllThis", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                            Text("El interruptor general: tareas, cuentas atrás, citas, medicación, ciclo, garaje y copias. Se enciende solo al dar el permiso. Cada cosa conserva sus avisos; los temporizadores y lo que tiene su propio interruptor (resumen diario, repaso, luz) van aparte.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Switch(
                            checked = data.remindersOn,
                            onCheckedChange = { on ->
                                if (!on) { store.setReminders(false); message = null }
                                // 10-dic: con el error de iOS, si lo hay (dentro de LiveContainer, sin «Fix Local Notification»).
                                else store.enableReminders(runCatching { com.allthis.ios.data.HostEnv.info() }.getOrElse { com.allthis.ios.data.HostInfo(com.allthis.ios.data.InstallMode.UNKNOWN) }) { message = it }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent),
                            // El texto va en otra columna: sin esto VoiceOver solo decía «interruptor, activado», sin saber de qué.
                            modifier = Modifier.testTag("avisos").semantics { contentDescription = "Avisos de AllThis" },
                        )
                    }
                    // El interruptor puede estar encendido y iOS no dejar avisar (se quitó el permiso en Ajustes del iPhone después):
                    // entonces no llega nada y no había forma de saberlo. Se pregunta a iOS al abrir Ajustes (sin pedir nada), y la app
                    // vuelve a preguntar al volver del segundo plano: tras dar el permiso en Ajustes del iPhone, el aviso se va.
                    val permission by store.notifyPermission.collectAsState()
                    androidx.compose.runtime.LaunchedEffect(data.remindersOn) { if (data.remindersOn) store.checkNotifyPermission() }
                    if (data.remindersOn && permission?.allowed == false) {
                        Text(
                            "iOS no deja avisar a AllThis: no te llegará ningún aviso. Actívalo en Ajustes del iPhone › Notificaciones " +
                                "(si usas LiveContainer, en LiveContainer).",
                            style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.padding(top = 6.dp).testTag("avisos-denegados"),
                        )
                        SubtleButton("Abrir Ajustes del iPhone", { Links.open("app-settings:") }, Modifier.testTag("avisos-abrir-ajustes"), icon = AllThisIcons.Settings)
                    }
                    if (data.remindersOn) {
                        Spacer(Modifier.height(10.dp))
                        Text("Hora del aviso", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        Spacer(Modifier.height(6.dp))
                        ChoiceChips(listOf(8, 9, 12, 18, 21), data.reminderHour, { "$it:00" }, store::setReminderHour)
                        QuietHoursSetting(data, store)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Duración de «Posponer»", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(6.dp))
                    ChoiceChips(Prefs.snoozeChoices, data.snoozeMinutes, { Prefs.minutesText(it) }, store::setSnoozeMinutes, Modifier.testTag("posponer"))
                    Text("En la tarea y en el botón del aviso. «1 h» y «Mañana» siguen igual.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
                    Spacer(Modifier.height(8.dp))
                    // En Android es «Ocultar contenido en pantalla bloqueada»; en el iPhone lo hace iOS para todas las apps.
                    Text(
                        "Contenido en la pantalla bloqueada: lo decide iOS en Ajustes del iPhone › Notificaciones › Mostrar previsualizaciones " +
                            "(«Si está desbloqueado» es lo que trae de fábrica). Las secciones protegidas con Face ID nunca enseñan el texto.",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("previsualizaciones"),
                    )
                }
            }
            // Avisos fiables (10-dic): aviso de prueba, cupo de iOS, aviso de seguridad y alarmas de verdad (AlarmKit).
            avisosFiablesSettings(data, store)
            // Calendario «AllThis», Recordatorios de Apple y repaso semanal (funciones nuevas de la agenda, 9-dic).
            agendaAppleSettings(data, store, go)
            item(key = SettingsAnchor.LOOK) { Section("Apariencia y movimiento") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SwitchRow("Animaciones", data.animationsOn, store::setAnimations, Modifier.testTag("animaciones"),
                        subtitle = "Líquido, brillos y transiciones. Desactívalas para reducir el movimiento")
                    SwitchRow("Burbujas en las cápsulas", data.bubblesOn, store::setBubbles, Modifier.testTag("burbujas"), enabled = data.animationsOn)
                    SwitchRow("Respuesta háptica", data.hapticsOn, store::setHaptics, Modifier.testTag("haptica"))
                    SwitchRow("Mostrar segundos en las cuentas atrás", data.showSeconds, store::setShowSeconds, Modifier.testTag("segundos"))
                }
            }
            item(key = SettingsAnchor.SECURITY) { Section("Seguridad") }
            item {
                val method = com.allthis.ios.data.Biometrics.kind()
                AllThisCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Bloquear AllThis", style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
                            Text(if (method == null) "Pon un código en el iPhone para poder bloquear la app." else "Pide $method al abrir la app y al volver a ella.",
                                style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                        }
                        Switch(
                            checked = data.lockOn && method != null,
                            enabled = method != null,
                            // Para activarlo o quitarlo hay que pasar el Face ID: nadie con el móvil desbloqueado puede cambiarlo sin ti.
                            onCheckedChange = { on -> com.allthis.ios.data.Biometrics.authenticate(if (on) "Activar el bloqueo" else "Quitar el bloqueo") { ok -> if (ok) store.setLock(on) } },
                            colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent),
                            modifier = Modifier.testTag("bloquear").semantics { contentDescription = "Bloquear AllThis" },
                        )
                    }
                    if (data.lockOn && method != null) {
                        Spacer(Modifier.height(8.dp))
                        Text("Volver a bloquear tras", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft)
                        Spacer(Modifier.height(6.dp))
                        // Alargar el tiempo también pide Face ID (como quitar el bloqueo); acortarlo, no.
                        ChoiceChips(Prefs.lockAfterChoices, data.lockAfterSeconds, Prefs::lockAfterText, { s ->
                            if (s <= data.lockAfterSeconds) store.setLockAfter(s)
                            else com.allthis.ios.data.Biometrics.authenticate("Cambiar cuándo se bloquea") { ok -> if (ok) store.setLockAfter(s) }
                        }, Modifier.testTag("rebloquear"))
                    }
                    SwitchRow("Ocultar en el selector de apps", data.hideInSwitcher, store::setHideInSwitcher, Modifier.testTag("ocultar-selector"),
                        subtitle = "Tapa AllThis al cambiar de app o abrir el Centro de control. iOS no deja bloquear las capturas de pantalla")
                    // 10-dic (plan 3.6): tapa opaca mientras se graba o se duplica la pantalla.
                    PrivateScreenRow(data, store)
                }
            }
            item { NodeLockSettings(data, store) }
            // 9-dic (2.ª ronda): cuánto dura en el portapapeles lo sensible que se copia.
            item { ClipboardSettingsCard(data, store) }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    NavLine(AllThisIcons.Lock, "Chequeo de seguridad", "Repasa si todo está a salvo y dónde arreglarlo", Modifier.testTag("ir-chequeo")) { go(Screen.SafetyCheck) }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Permisos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text(
                        "AllThis te los ofrece uno a uno al empezar, o cuando usas la función que los necesita. Denegar uno no impide usar el resto. Para cambiarlos, en Ajustes del iPhone " +
                            "(con LiveContainer, en los de LiveContainer).",
                        style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp),
                    )
                    // 10-dic (plan 3.6): estado real de cada permiso, sin volver a pedirlo, y guía de LiveContainer.
                    NavLine(AllThisIcons.Lock, "Permisos y diagnóstico", "Qué permite iOS ahora y qué falta por decidir", Modifier.testTag("ir-permisos")) { go(Screen.Permissions) }
                    SubtleButton("Abrir Ajustes del iPhone", { Links.open("app-settings:") }, Modifier.testTag("abrir-ajustes-iphone"), icon = AllThisIcons.Settings)
                }
            }
            item(key = SettingsAnchor.BACKUP) { Section("Copia de seguridad") }
            item { BackupCard(data, store) { message = it } }
            // Copia automática (10-dic, plan 3.4): al abrir, a una carpeta con versiones y a Drive cuando esté activo.
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    NavLine(AllThisIcons.Backup, "Copia automática", com.allthis.ios.data.AutoBackupPolicy.label(data.autoBackup.days) +
                        " · carpeta con versiones · restaurar copias grandes", Modifier.testTag("ir-copia-automatica")) { go(Screen.AutoBackup) }
                }
            }
            message?.let { m -> item { AllThisCard(Modifier.fillMaxWidth().testTag("mensaje-ajustes")) { Text(m, color = AllThisColors.Ink) } } }
            item { DriveCard(store) { message = it } }
            item { AndroidImportCard(store) { message = it } }
            item(key = SettingsAnchor.THEME) { Section("Tema") }
            // Carrusel (17-dic): los ocho de cristal y los de siempre; nada cambia hasta «Aplicar». VoiceOver: cada vista previa es
            // una elección única y dice cuál está en uso; las flechas pasan de un tema a otro.
            item(key = "temas") { ThemeCarousel(data.themeKey) { store.setTheme(it) } }
            // Tonos del tema elegido (los mismos que en Android; el Clásico no tiene).
            val tints = ThemeTints.forTheme(data.themeKey)
            if (tints.isNotEmpty()) item(key = "tonos") {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Tono de ${com.allthis.ios.ui.IosThemes.byKey(data.themeKey).name}", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text("Cambia el color del acento y del líquido de las cápsulas.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    Spacer(Modifier.height(6.dp))
                    val current = ThemeTints.parse(data.themeTints)[data.themeKey] ?: "orig"
                    ChoiceChips(tints.map { it.key }, current, { k -> tints.first { it.key == k }.name }, { k -> store.setThemeTint(data.themeKey, k) }, Modifier.testTag("tonos"))
                }
            }
            item(key = "logo") { LogoSettings(data.logo) { store.setLogo(it) } }
            item(key = SettingsAnchor.DATA) { Section("Datos") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    SwitchRow("Guardar los códigos QR leídos", data.qrHistory, store::setQrHistory, Modifier.testTag("historial-qr"),
                        subtitle = "En el historial de Leer códigos. Los que creas solo se guardan si lo pides")
                    Text("Los datos de ejemplo se marcan como tales y nunca se mezclan con los tuyos.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SubtleButton("Añadir ejemplos", { store.addDemo(); message = "Datos de ejemplo añadidos" }, Modifier.testTag("anadir-ejemplos"), icon = AllThisIcons.Add)
                        if (Demo.has(data)) SubtleButton("Eliminar ejemplos", { store.removeDemo(); message = "Datos de ejemplo eliminados. Lo tuyo sigue igual." },
                            Modifier.testTag("eliminar-ejemplos"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
                    }
                    NavLine(AllThisIcons.Download, "Versiones de AllThis", com.allthis.ios.data.AppUpdates.toShow(data)?.let { "Disponible la ${it.version}" } ?: "Busca versiones nuevas y mira sus novedades",
                        Modifier.testTag("ir-versiones")) { go(Screen.AppUpdates) }
                    NavLine(AllThisIcons.Diagnostics, "Diagnóstico", "Avisos programados y estado, sin datos personales", Modifier.testTag("ir-diagnostico")) { go(Screen.Diagnostics) }
                    // 9-dic: lo borrado se puede recuperar (nunca se vacía sola).
                    NavLine(AllThisIcons.Restore, "Eliminados recientemente",
                        if (data.trash.isEmpty()) "Recupera lo que borres" else "${data.trash.size} elemento${if (data.trash.size == 1) "" else "s"} que puedes recuperar",
                        Modifier.testTag("ir-papelera")) { go(Screen.Trash) }
                    NavLine(AllThisIcons.Bolt, "Precio de la luz", "PVPC de hoy y de mañana, horas más baratas y aviso", Modifier.testTag("ir-luz")) { go(Screen.Electricity) }
                }
            }
            // 10-dic (plan 3.6): accesos con atajos de Apple y widget con Scriptable.
            item { Section("Fuera de la app") }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    NavLine(AllThisIcons.Link, "Accesos rápidos", "Centro de control, pantalla de inicio, «Tocar atrás» y Siri", Modifier.testTag("ir-accesos")) { go(Screen.Shortcuts) }
                    NavLine(AllThisIcons.Home, "Widget en la pantalla de inicio", "Con la app Scriptable, sin datos sensibles", Modifier.testTag("ir-widget")) { go(Screen.Widget) }
                }
            }
            item {
                AllThisCard(Modifier.fillMaxWidth()) {
                    Text("Tus datos", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                    Text(
                        "Se guardan en este iPhone, en la carpeta de AllThis, cifrados por iOS. Con el teléfono bloqueado no se pueden leer tus datos ni los documentos y fotos que guardes desde esta versión. " +
                            "Las notas de voz, las descargas y los vídeos sí se pueden usar entonces, para no cortarse al apagar la pantalla. " +
                            "AllThis no los envía a ningún servidor propio: sus copias van solo adonde tú elijas. Si tienes activada la copia de seguridad del iPhone en iCloud, también van en ella.",
                        style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            item { Text(remember { com.allthis.ios.data.AppUpdates.footer() }, modifier = Modifier.testTag("ajustes-version"), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted) }
        }
    }
}

/** Nombre del saludo y foto de perfil (como «Tu perfil» de Android). Solo se guardan en el iPhone. */
@Composable
private fun ProfileCard(data: AppData, store: Store, onMessage: (String?) -> Unit) {
    AllThisCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val photo = rememberAvatar(data.avatarPath)
            Box(Modifier.size(56.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                if (photo != null) androidx.compose.foundation.Image(photo, "Tu foto", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else Icon(AllThisIcons.Profile, null, tint = AllThisColors.InkSoft, modifier = Modifier.size(36.dp))
            }
            Spacer(Modifier.width(12.dp))
            AllThisTextField(data.userName, store::setUserName, "Tu nombre (para el saludo)", Modifier.weight(1f).testTag("nombre"))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton(if (data.avatarPath.isBlank()) "Elegir foto" else "Cambiar foto", {
                // La foto se guarda sin ubicación ni datos de la cámara, en la carpeta de la app; la original no se toca.
                Device.photoWithoutLocation { p, err ->
                    if (p == null) { if (err != null) onMessage(err); return@photoWithoutLocation }
                    val bytes = FileIo.readBytes(p); runCatching { Device.delete(p) } // la copia temporal
                    val rel = "profile/avatar-${Store.now()}.jpg"
                    if (bytes != null && Device.writeBytes(rel, bytes)) {
                        val old = data.avatarPath
                        store.setAvatar(rel)
                        store.dropPhoto(old)
                        onMessage(null)
                    } else onMessage("No se pudo usar esa foto.")
                }
            }, Modifier.testTag("elegir-foto"), icon = AllThisIcons.Profile)
            if (data.avatarPath.isNotBlank()) SubtleButton("Quitar foto", {
                val old = data.avatarPath
                store.setAvatar("")
                store.dropPhoto(old)
            }, Modifier.testTag("quitar-foto"), color = AllThisColors.Danger, icon = AllThisIcons.Delete)
        }
    }
}

@Composable
internal fun NavLine(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).pressable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = ThemeState.current.accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            WordText(title, style = MaterialTheme.typography.bodyLarge, color = AllThisColors.Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        }
        Icon(AllThisIcons.Arrow, null, tint = AllThisColors.InkMuted)
    }
}

@Composable
internal fun Section(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink, modifier = Modifier.padding(top = 6.dp))
