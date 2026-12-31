package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddToQueue
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CastConnected
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FastRewind
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.SettingsRemote
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.LocalVisualPrefs
import com.allthis.ios.adb.PadMode
import com.allthis.ios.adb.TvKey
import kotlin.math.abs
import kotlin.math.min

// Device Tools con la distribución aprobada el 31-dic: Estado, Mando y Herramientas. Aquí solo se pinta: lo que se enseña llega medido y lo que se toca se pide fuera.

internal enum class TvSection(val label: String, val icon: ImageVector) { State("Estado", Icons.Outlined.Home), Remote("Mando", Icons.Outlined.SettingsRemote), Tools("Herramientas", Icons.Outlined.Widgets) }
internal enum class TvKind(val label: String, val steps: String) {
    Fire("Fire TV", "Configuración → Mi Fire TV → Acerca de → pulsa 7 veces el nombre del equipo → atrás → Opciones para desarrolladores → activa Depuración ADB."),
    Google("Google TV", "Ajustes → Sistema → Información → pulsa 7 veces «Compilación» → atrás → Opciones para desarrolladores → activa Depuración inalámbrica o por red."),
    Android("Android TV", "Ajustes → Preferencias del dispositivo → Información → pulsa 7 veces «Compilación» → atrás → Opciones de desarrollador → activa Depuración por red."),
}
/** Lo que siempre se ve del equipo. */
internal data class TvHeader(val name: String, val connected: Boolean, val status: String)
/** Una aplicación con lo medido. [icon]: el de verdad, si se ha podido leer. [canStop]: falso en lo que el TV necesita para funcionar. */
internal data class TvAppUse(val pkg: String, val name: String, val size: String, val part: Float = 0f, val icon: (@Composable (Modifier) -> Unit)? = null, val canStop: Boolean = true)
/** [free] y [total], ya escritos; [used], de 0 a 1. Null: el equipo no deja leerlo. */
internal data class TvAmount(val free: String, val unit: String, val total: String, val used: Float)
/** [reading]: se está midiendo. [asked] y [askedApps]: ya se ha preguntado; solo entonces lo que falta es que el equipo no lo deja leer. */
internal data class TvHealth(val reading: Boolean, val asked: Boolean, val askedApps: Boolean, val memory: TvAmount?, val measured: String, val apps: List<TvAppUse>?, val storage: TvAmount?, val biggest: List<TvAppUse>?) { fun gap(asked: Boolean, no: String) = if (reading) "Midiendo…" else if (asked) no else "Sin medir" }
internal enum class TvTool(val label: String, val icon: ImageVector) {
    Capture("Capturar pantalla", Icons.Outlined.CameraAlt), Record("Grabar pantalla", Icons.Outlined.Videocam), Send("Enviar archivos", Icons.AutoMirrored.Outlined.Send),
    Install("Instalar una app", Icons.Outlined.FileDownload), Uninstall("Desinstalar apps", Icons.Outlined.DeleteOutline), Hotspot("Ayuda: internet desde el móvil", Icons.Outlined.Wifi),
    Add("Añadir otro TV", Icons.Outlined.AddToQueue), History("Historial de cambios", Icons.Outlined.History), Settings("Ajustes", Icons.Outlined.Tune), Pair("Emparejar con código", Icons.Outlined.QrCode2),
    Files("Archivos del TV", Icons.Outlined.FolderOpen), Mirror("Ver la pantalla en directo", Icons.Outlined.CastConnected), Keys("Más teclas: números, canales y colores", Icons.Outlined.Dialpad), Optimize("Optimizar", Icons.Outlined.Speed), Console("Consola", Icons.Outlined.Terminal),
    Reboot("Reiniciar el TV", Icons.Outlined.RestartAlt), ResetKey("Restablecer la clave ADB", Icons.Outlined.Key), Exit("Salir de Device Tools", Icons.Outlined.Close),
}

/** El fondo de Device Tools, que se elige en sus ajustes. No cambia nada del resto de AllThis. [key]: lo que se guarda. */
internal enum class TvBackdrop(val key: String, val label: String) {
    Sky("", "Azul y naranja"), Dusk("atardecer", "Atardecer"), White("blanco", "Blanco");
    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: Sky }
}

/** Los tonos de las fotos: negro neutro, azul y blanco, con un acento naranja. Son los de esta herramienta en cualquier tema; claro u oscuro lo decide el tema. */
internal object TvLook {
    private val night get() = AllThisColors.isDark
    val slab: Color get() = if (night) Color(0xFF23262D) else Color(0xFF111214)
    val onSlab: Color get() = Color.White
    val onSlabSoft: Color get() = Color(0xFFB4B7BD)
    /** El botón principal: en un tema oscuro, lo negro no destacaría. */
    val main: Color get() = if (night) blue else slab
    val onMain: Color get() = if (night) Color(0xFF0D1522) else onSlab
    val blue: Color get() = if (night) Color(0xFF8FBEEB) else Color(0xFF2B6CB0)
    val orange: Color get() = Color(0xFFF2A766)
    val tint: Color get() = if (night) Color(0xFF223650) else Color(0xFFCFE1F1)
    val soft: Color get() = AllEditLook.mix(AllThisColors.Surface, AllThisColors.Ink, 0.07f)
    var backdrop by mutableStateOf(TvBackdrop.Sky)
    /** El atardecer lleva solo los tonos de un cielo, medidos. */
    val sunset: Boolean get() = backdrop == TvBackdrop.Dusk
    private val dusk = listOf(0f to Color(0xFF3F0A66), 0.17f to Color(0xFF63076C), 0.37f to Color(0xFFA01272), 0.53f to Color(0xFFCC1765), 0.68f to Color(0xFFE62D4A), 0.85f to Color(0xFFF9692D), 1f to Color(0xFFFA9424))
    /** De azul, arriba, a naranja, abajo. En medio, casi neutro: ahí van las tarjetas. */
    val sky: Brush get() = sky(backdrop)
    fun sky(b: TvBackdrop): Brush = if (b == TvBackdrop.White) SolidColor(Color.White) else if (b == TvBackdrop.Dusk) Brush.verticalGradient(*dusk.map { (at, c) -> at to if (night) AllEditLook.mix(c, Color(0xFF0B0610), 0.62f) else c }.toTypedArray())
        else if (night) Brush.linearGradient(0f to Color(0xFF16304F), 0.5f to Color(0xFF14161C), 1f to Color(0xFF4A2A14)) else Brush.linearGradient(0f to Color(0xFFB9D6F3), 0.48f to Color(0xFFF3F1F0), 1f to Color(0xFFFFCFA6))
    /** ¿La hora y la batería del iPhone van en blanco? El atardecer es oscuro arriba con cualquier tema. */
    val darkTop: Boolean get() = sunset || night
    /**
     * El fondo blanco es blanco de verdad, también con un tema oscuro: por eso lleva su propia paleta clara, solo aquí dentro.
     * Las tarjetas son gris muy claro, para que se distingan. Un tema claro conserva sus acentos.
     */
    fun paper(t: AppTheme): AppTheme { val base = if (t.isDark) AppThemes.Classic.copy(accent = Color(0xFF2B6CB0), accentDark = Color(0xFF1F5288), accentDeep = Color(0xFF173F69), accentLight = Color(0xFFD6E5F4), accentContainer = Color(0xFFDCE9F6), accentTop = Color(0xFF4F8CCB)) else t
        return base.copy(key = t.key, name = t.name, layout = t.layout, tagline = t.tagline, isDark = false, background = Color.White, backgroundAlt = Color.White, surface = Color(0xFFF1F3F6), surfaceSubtle = Color(0xFFE4E8ED),
            outline = Color(0xFFDDE1E7), outlineStrong = Color(0xFFC3C9D1), ink = Color(0xFF16181C), inkSoft = Color(0xFF4C525A), inkMuted = Color(0xFF666C75), heading = Color(0xFF16181C), shadow = Color(0xFF8A929C)) }
    /** Letra puesta sobre el fondo, sin tarjeta: arriba y, donde el atardecer ya es naranja, abajo. */
    val over: Color get() = if (sunset) Color.White else AllThisColors.Ink
    val overSoft: Color get() = if (sunset) Color(0xFFF3DDF0) else AllThisColors.InkSoft
    val under: Color get() = if (!sunset) AllThisColors.InkSoft else if (night) Color(0xFFFFE9DC) else Color(0xFF2A0716)
}
private val CARD = RoundedCornerShape(26.dp)
private val BUTTON = RoundedCornerShape(18.dp)
private val SIDE = 15.dp

/** Con letra grande se cambia la colocación; donde el sitio es fijo, además, no crece sin fin. */
@Composable private fun large() = LocalDensity.current.fontScale >= 1.5f
@Composable private fun Capped(most: Float, content: @Composable () -> Unit) { val d = LocalDensity.current; CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(most)), content = content) }

@Composable private fun big(size: Int, weight: FontWeight = FontWeight.Medium) = MaterialTheme.typography.headlineLarge.copy(fontSize = size.sp, lineHeight = (size * 1.06f).sp, fontWeight = weight, letterSpacing = (-0.5).sp)
@Composable private fun name() = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
@Composable private fun small() = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp)

@Composable
internal fun TvFill(text: String, tag: String, modifier: Modifier = Modifier, back: Color = TvLook.main, ink: Color = TvLook.onMain, enabled: Boolean = true, onClick: () -> Unit) =
    Box(modifier.fillMaxWidth().heightIn(min = 52.dp).clip(BUTTON).background(back).tvButton(enabled, onClick = onClick).semantics { role = Role.Button }.testTag(tag).padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(text, style = name(), color = ink, textAlign = TextAlign.Center)
    }

/** Enlace de texto con sitio de sobra para el dedo. */
@Composable
internal fun TvLink(text: String, tag: String, color: Color = AllThisColors.InkSoft, style: TextStyle = small(), onClick: () -> Unit) =
    Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).tvButton(onClick = onClick).semantics { role = Role.Button }.testTag(tag).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { Text(text, style = style, color = color, textAlign = TextAlign.Center) }

@Composable
internal fun TvRound(icon: ImageVector, spoken: String, tag: String, back: Color = AllThisColors.Surface, ink: Color = AllThisColors.Ink, onClick: () -> Unit) =
    Box(Modifier.size(44.dp).clip(CircleShape).background(back).tvButton(onClick = onClick).semantics { contentDescription = spoken; role = Role.Button }.testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, null, tint = ink, modifier = Modifier.size(22.dp)) }

/** Un televisor propio, con los colores del tema en la pantalla. */
@Composable
internal fun TvPicture(modifier: Modifier) { val c = AllThisColors; Canvas(modifier.aspectRatio(1.5f)) {
    val w = size.width; val h = size.height; val edge = w * 0.012f; val screen = Size(w, h * 0.84f)
    drawOval(Brush.radialGradient(listOf(c.Shadow.copy(alpha = 0.28f), Color.Transparent), Offset(w / 2, h * 0.97f), w * 0.46f), Offset(w * 0.04f, h * 0.93f), Size(w * 0.92f, h * 0.08f))
    val foot = if (c.isDark) c.OutlineStrong else Color(0xFFB9BDC4); for (x in listOf(0.17f, 0.83f)) drawRect(foot, Offset(w * x - edge, screen.height), Size(edge * 2, h * 0.11f)); drawRoundRect(foot, Offset(w * 0.12f, h * 0.945f), Size(w * 0.76f, edge * 1.6f), CornerRadius(edge))
    drawRoundRect(if (c.isDark) Color(0xFF05070A) else Color(0xFF1B1D22), Offset.Zero, screen, CornerRadius(edge * 1.5f))
    val inner = Path().apply { addRect(androidx.compose.ui.geometry.Rect(edge, edge, w - edge, screen.height - edge)) }
    clipPath(inner) {
        val tones = listOf(c.Blue, c.Lavender, c.Pink, c.Peach, c.Yellow); drawRect(Brush.linearGradient(listOf(c.AccentTop, c.SageDark), Offset.Zero, Offset(w, h)))
        tones.forEachIndexed { i, t -> val y = screen.height * (0.18f + i * 0.17f); val p = Path().apply { moveTo(0f, y); cubicTo(w * 0.3f, y - h * 0.16f, w * 0.55f, y + h * 0.2f, w, y - h * 0.03f); lineTo(w, h); lineTo(0f, h); close() }; drawPath(p, Brush.linearGradient(listOf(AllEditLook.mix(t, Color.White, 0.18f), AllEditLook.mix(t, c.SageDeep, 0.12f)), Offset(0f, y), Offset(w, y + h * 0.3f))) }
    }
} }

// --- Entrada ---

/** Antes de conectar. [found]: lo que ya se ve en la red o está guardado, con lo que pasa al tocarlo. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvEntryPanel(kind: TvKind, onKind: (TvKind) -> Unit, search: String?, searching: Boolean, found: List<Pair<TvHeader, () -> Unit>>, onSearch: () -> Unit, onIp: () -> Unit, onPair: () -> Unit, onHelp: () -> Unit, onClose: () -> Unit, onSettings: () -> Unit, onManage: (() -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxSize()) { val short = maxHeight < 640.dp; Column(Modifier.fillMaxSize().padding(horizontal = 18.dp).testTag("tv-entrada")) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) { TvRound(Icons.Outlined.Close, "Cerrar Device Tools", "tv-cerrar", onClick = onClose); TvRound(Icons.Outlined.Tune, "Ajustes de Device Tools", "tv-ajustes", onClick = onSettings) }
            Capped(1.35f) { Text(buildAnnotatedString { append("Tu TV,\ndesde tu\n"); withStyle(SpanStyle(TvLook.overSoft)) { append("iPhone.") } }, style = big(if (short) 30 else 37), color = TvLook.over, modifier = Modifier.padding(top = if (short) 6.dp else 12.dp).semantics { heading() }) }
            // Con letra grande baja con lo demás: fijo abajo no dejaría sitio al resto.
            if (large()) search?.let { SearchLine(it) }
            if (found.isEmpty()) TvPicture(Modifier.padding(vertical = if (short) 10.dp else 22.dp).width(if (short) 104.dp else 156.dp).align(Alignment.CenterHorizontally)) else Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { found.forEach { (h, go) -> FoundTv(h, go) }
                onManage?.let { go -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(BUTTON).background(AllThisColors.Surface).tvButton(early = false, onClick = go).testTag("tv-gestionar").padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text("Ver y gestionar mis equipos", style = name().copy(fontSize = 15.sp), color = AllThisColors.Ink, modifier = Modifier.weight(1f)); Icon(Icons.Outlined.ChevronRight, null, tint = AllThisColors.InkMuted) } } }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                TvKind.entries.forEach { k -> val on = k == kind
                    Box(Modifier.weight(1f).widthIn(min = if (large()) 130.dp else 88.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(16.dp)).background(if (on) TvLook.main else AllThisColors.Surface).tvButton { onKind(k) }.semantics { role = Role.Tab; selected = on }.testTag("tv-tipo-${k.name}").padding(horizontal = 6.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { Text(k.label, style = small().copy(fontSize = 14.sp, fontWeight = FontWeight.Medium), color = if (on) TvLook.onMain else AllThisColors.Ink, textAlign = TextAlign.Center) } }
            }
            Text(kind.steps, style = small().copy(lineHeight = 18.sp), color = AllThisColors.Ink, modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(AllThisColors.Surface).padding(horizontal = 16.dp, vertical = 14.dp).testTag("tv-pasos"))
        }
        if (!large()) search?.let { SearchLine(it) }
        TvFill(if (searching) "Parar la búsqueda" else "Buscar mi TV", "tv-buscar", Modifier.padding(top = 8.dp), onClick = onSearch)
        FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = if (short) 6.dp else 26.dp), horizontalArrangement = Arrangement.SpaceEvenly) { TvLink("Escribir la IP", "tv-ip", TvLook.under, onClick = onIp); TvLink("Con código", "tv-codigo", TvLook.under, onClick = onPair); TvLink("Ayuda", "tv-ayuda", TvLook.under, onClick = onHelp) }
    } }
}
/** Cómo va la búsqueda. Sobre el atardecer lleva su propio fondo. */
@Composable
private fun SearchLine(text: String) = Text(text, style = small(), color = if (TvLook.sunset) AllThisColors.Ink else TvLook.under, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).then(if (TvLook.sunset) Modifier.clip(RoundedCornerShape(14.dp)).background(AllThisColors.Surface).padding(horizontal = 12.dp, vertical = 7.dp) else Modifier).testTag("tv-buscando"))
@Composable
private fun FoundTv(h: TvHeader, go: () -> Unit) = Row(Modifier.fillMaxWidth().clip(CARD).background(AllThisColors.Surface).tvButton(early = false, onClick = go).semantics { role = Role.Button }.testTag("tv-encontrado-${h.name}").padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    TvPicture(Modifier.width(48.dp)); Column(Modifier.weight(1f)) { Text(h.name, style = name(), color = AllThisColors.Ink); Text(h.status, style = small(), color = AllThisColors.InkSoft) }; Icon(Icons.Outlined.ChevronRight, null, tint = AllThisColors.InkMuted)
}

// --- Conectado ---

/** Las tres secciones, con el nombre, el cambio de equipo y la conexión siempre arriba y la barra siempre abajo. */
@Composable
internal fun TvPanels(section: TvSection, onSection: (TvSection) -> Unit, head: TvHeader, onDevices: () -> Unit, onPower: () -> Unit, bottom: Dp = 26.dp, notice: @Composable () -> Unit = {}, content: @Composable ColumnScope.(room: Dp) -> Unit) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).tvButton(onClick = onDevices).semantics(mergeDescendants = true) { contentDescription = "${head.name}, ${head.status}. Cambiar de equipo"; role = Role.Button; heading() }.testTag("tv-equipo"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            if (section == TvSection.State) Box(Modifier.size(56.dp, 44.dp).clip(RoundedCornerShape(14.dp)).background(AllThisColors.Surface), contentAlignment = Alignment.Center) { TvPicture(Modifier.width(38.dp)) }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text(head.name, style = name().copy(fontSize = 17.sp), color = TvLook.over, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)); Icon(Icons.Outlined.ExpandMore, null, tint = TvLook.over, modifier = Modifier.padding(start = 4.dp).size(18.dp)) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Box(Modifier.size(7.dp).clip(CircleShape).background(if (TvLook.sunset) (if (head.connected) Color(0xFF7DF0A8) else Color(0xFFFFC46B)) else if (head.connected) AllThisColors.Sage else AllThisColors.Danger)); Text(head.status, style = small(), color = TvLook.overSoft, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("tv-conexion")) }
            }
        }
        if (section == TvSection.Remote) TvRound(Icons.Outlined.PowerSettingsNew, "Encender o apagar la pantalla del TV", "tv-encendido", Color(0xFFC63A2B), Color.White, onPower)
    }
    notice()
    // Cada sección empieza arriba: no hereda lo que se hubiera bajado en otra.
    key(section) { BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { val room = maxHeight; Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = SIDE).padding(bottom = 10.dp).testTag(if (section == TvSection.Remote) "mando" else "tv-${section.name}")) { content(room) } } }
    Capped(1.25f) { Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(TvLook.slab).padding(top = 8.dp, bottom = bottom, start = 6.dp, end = 6.dp).testTag("tv-secciones")) {
        TvSection.entries.forEach { t -> val on = t == section; val ink = if (on) (if (AllThisColors.isDark) TvLook.blue else TvLook.onSlab) else TvLook.onSlabSoft
            Column(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).tvButton { onSection(t) }.semantics(mergeDescendants = true) { role = Role.Tab; selected = on }.testTag("tv-seccion-${t.name}").padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) { Icon(t.icon, null, tint = ink, modifier = Modifier.size(22.dp)); Text(t.label, style = small().copy(fontSize = 12.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = ink, textAlign = TextAlign.Center, maxLines = 1) } }
    } }
}

// --- Estado ---

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.TvHealthPanel(h: TvHealth, onTrim: () -> Unit, onRefresh: () -> Unit, onAll: () -> Unit, onStop: (TvAppUse) -> Unit, onApps: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).clip(CARD).background(TvLook.tint).padding(16.dp).testTag("tv-memoria")) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Bottom) {
            Row(verticalAlignment = Alignment.Bottom) { Text(h.memory?.free ?: "—", style = big(if (large()) 40 else 58), color = AllThisColors.Ink, modifier = Modifier.alignByBaseline()); h.memory?.let { Text(" ${it.unit}", style = big(24, FontWeight.Normal), color = AllThisColors.InkSoft, modifier = Modifier.alignByBaseline()) } }
            Column(Modifier.align(Alignment.Bottom).padding(bottom = 6.dp), horizontalAlignment = if (large()) Alignment.Start else Alignment.End) { Text("Memoria libre", style = name().copy(fontSize = 15.sp), color = AllThisColors.Ink); Text(h.memory?.let { "de ${it.total}" } ?: h.gap(h.asked, "El TV no deja leerla"), style = small(), color = AllThisColors.InkSoft) }
        }
        h.memory?.let { m -> Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(17.dp).clip(CircleShape).background(AllEditLook.mix(TvLook.tint, AllThisColors.Surface, 0.75f)).semantics { contentDescription = "${(m.used * 100).toInt()} % de la memoria en uso" }) { Box(Modifier.fillMaxWidth(m.used.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(TvLook.main)) } }
        TvFill("Vaciar temporales", "tv-vaciar", Modifier.padding(top = 14.dp), onClick = onTrim)
        Text("Libera almacenamiento. Antes te pregunta.", style = small(), color = AllThisColors.InkSoft, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
    }
    Column(Modifier.fillMaxWidth().padding(top = 9.dp).clip(CARD).background(AllThisColors.Surface).padding(16.dp).testTag("tv-uso")) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f).widthIn(min = 150.dp)) { Text("Las que más memoria usan", style = name(), color = AllThisColors.Ink); Text(if (h.reading) "Midiendo…" else h.measured, style = small(), color = AllThisColors.InkSoft, modifier = Modifier.testTag("tv-medido")) }
            Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(44.dp).clip(CircleShape).tvButton(onClick = onRefresh).semantics { contentDescription = "Volver a medir"; role = Role.Button }.testTag("tv-medir"), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Refresh, null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp)) }; TvLink("Ver todo", "tv-ver-todo", AllThisColors.Ink, onClick = onAll) }
        }
        if (h.apps == null) Text(if (h.reading) "Preguntando al TV lo que usa cada una. Puede tardar unos segundos." else h.gap(h.askedApps, "El TV no deja leer lo que usa cada aplicación."), style = small(), color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 8.dp))
        h.apps?.forEachIndexed { i, a -> FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppFace(a, i); Column(Modifier.weight(1f).widthIn(min = if (large()) 180.dp else 90.dp)) { Text(a.name, style = name().copy(fontSize = 15.sp), color = AllThisColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(a.size, style = small(), color = AllThisColors.InkSoft) }
            if (a.canStop) Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(TvLook.soft).tvButton(early = false) { onStop(a) }.semantics { contentDescription = "Detener ${a.name}"; role = Role.Button }.testTag("tv-detener-${a.pkg}").padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) { Text("Detener", style = small().copy(fontSize = 14.sp, fontWeight = FontWeight.Medium), color = AllThisColors.Ink) }
        } }
    }
    Column(Modifier.fillMaxWidth().padding(top = 9.dp).clip(CARD).background(TvLook.slab).padding(16.dp).testTag("tv-almacenamiento")) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) { Text("Almacenamiento", style = name(), color = TvLook.onSlab, maxLines = 1); TvLink("Ver apps", "tv-ver-apps", TvLook.onSlab, onClick = onApps) }
        h.storage?.let { s -> val rest = (s.used - h.biggest.orEmpty().sumOf { it.part.toDouble() }.toFloat()).coerceAtLeast(0f); val top = Color(0xFF93C1E9)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).height(38.dp).semantics { contentDescription = "${(s.used * 100).toInt()} % ocupado" }, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                @Composable fun piece(part: Float, c: Color, tall: Boolean = false) { if (part > 0f) Box(Modifier.weight(part).fillMaxHeight(if (tall) 1f else 0.84f).clip(RoundedCornerShape(8.dp)).background(c)) }
                h.biggest.orEmpty().forEachIndexed { i, a -> piece(a.part, if (i == 0) top else AllEditLook.mix(TvLook.slab, TvLook.onSlab, 0.34f), i == 0) }; piece(rest, AllEditLook.mix(TvLook.slab, TvLook.onSlab, 0.16f)); piece(1 - s.used, if (AllThisColors.isDark) AllEditLook.mix(TvLook.slab, TvLook.onSlab, 0.85f) else Color.White, true)
            }
            FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text(if (h.biggest == null) h.gap(h.askedApps, "El TV no deja leer lo que ocupa cada una") else h.biggest.firstOrNull()?.let { "${it.name}, ${it.size}" }.orEmpty(), style = small().copy(fontWeight = FontWeight.Medium), color = TvLook.onSlab, modifier = Modifier.padding(end = 12.dp)); Text("${s.free} ${s.unit} libres de ${s.total}", style = small(), color = TvLook.onSlabSoft) }
        } ?: Text(h.gap(h.asked, "El TV no deja leerlo."), style = small(), color = TvLook.onSlabSoft)
    }
}
@Composable
private fun AppFace(a: TvAppUse, i: Int) { val c = AllThisColors; val (back, ink) = listOf(c.BlueContainer to c.Blue, c.LavenderContainer to c.Lavender, c.TealContainer to c.Teal, c.PeachContainer to c.Peach)[i % 4]
    if (a.icon != null) a.icon.invoke(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))) else Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(back), contentAlignment = Alignment.Center) { Capped(1.1f) { Text(a.name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }, style = name().copy(fontSize = 15.sp), color = AllEditLook.mix(ink, c.Ink, 0.35f), maxLines = 1) } }
}

// --- Mando ---

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ColumnScope.TvRemotePanel(room: Dp, pad: PadMode, onPad: (PadMode) -> Unit, onKey: (TvKey) -> Unit, onTurn: (TvKey) -> Unit, onKeyboard: () -> Unit, onApps: () -> Unit, onVoice: () -> Unit, touch: @Composable (PadMode, Dp) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        PadMode.entries.forEach { p -> val on = p == pad
            Column(Modifier.width(IntrinsicSize.Max).heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).tvButton { onPad(p) }.semantics(mergeDescendants = true) { role = Role.Tab; selected = on }.testTag("tv-panel-${p.name}").padding(horizontal = 13.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(when (p) { PadMode.Keys -> "Cruceta"; PadMode.Gestures -> "Touchpad"; PadMode.Mouse -> "Ratón" }, style = small().copy(fontSize = 15.sp, lineHeight = 18.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) TvLook.over else TvLook.overSoft, maxLines = 1)
                Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(2.dp).background(if (on) (if (AllThisColors.isDark && !TvLook.sunset) TvLook.blue else TvLook.over) else Color.Transparent)) } }
    }
    if (pad == PadMode.Keys) {
        // Entero a la vista si cabe con las teclas de debajo; nunca tan pequeño que cueste acertar.
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { val free = room - 44.dp - 192.dp; val side = minOf(maxWidth * 0.88f, free - 16.dp).coerceIn(200.dp, 360.dp); TvDial(onKey, Modifier.padding(vertical = ((free - side) / 2).coerceIn(8.dp, 110.dp)).size(side)) }
    } else BoxWithConstraints(Modifier.fillMaxWidth()) { val free = room - 44.dp - 192.dp; val high = (free - 28.dp).coerceIn(230.dp, maxOf(230.dp, maxWidth * 0.91f)); Box(Modifier.padding(vertical = ((free - high) / 2).coerceIn(14.dp, 110.dp))) { touch(pad, high) } }
    Capped(1.4f) { Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for ((k, label, icon) in listOf(Triple(TvKey.Back, "Volver", Icons.AutoMirrored.Outlined.ArrowBack), Triple(TvKey.Home, "Inicio", Icons.Outlined.Home), Triple(TvKey.Menu, "Menú", Icons.Outlined.DragHandle)))
            FlowRow(Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp).clip(BUTTON).background(AllThisColors.Surface).tvButton { onKey(k) }.semantics(mergeDescendants = true) { role = Role.Button }.testTag("tv-tecla-${k.name}").padding(horizontal = 6.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp)); Text(label, style = small().copy(fontSize = 15.sp, fontWeight = FontWeight.Medium), color = AllThisColors.Ink, maxLines = 1) }
    }
    VolumeWheel(onKey, onTurn) }
    Row(Modifier.fillMaxWidth().padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        @Composable fun key(icon: ImageVector, spoken: String, tag: String, wide: Float = 1f, strong: Boolean = false, go: () -> Unit) = Box(Modifier.weight(wide).height(52.dp).clip(RoundedCornerShape(17.dp)).background(if (strong) TvLook.main else AllThisColors.Surface).tvButton(onClick = go).semantics { contentDescription = spoken; role = Role.Button }.testTag(tag), contentAlignment = Alignment.Center) { Icon(icon, null, tint = if (strong) TvLook.onMain else AllThisColors.Ink, modifier = Modifier.size(21.dp)) }
        key(Icons.Outlined.FastRewind, TvKey.Rewind.label, "tv-tecla-Rewind") { onKey(TvKey.Rewind) }; key(Icons.Outlined.Pause, TvKey.PlayPause.label, "tv-tecla-PlayPause", 1.25f, true) { onKey(TvKey.PlayPause) }; key(Icons.Outlined.FastForward, TvKey.Forward.label, "tv-tecla-Forward") { onKey(TvKey.Forward) }
        key(Icons.Outlined.Mic, "Dictar un texto para el TV", "tv-voz", go = onVoice); key(Icons.Outlined.Keyboard, "Teclado", "tv-teclado", go = onKeyboard); key(Icons.Outlined.Apps, "Aplicaciones", "tv-apps", go = onApps)
    }
}

/** La cara del touchpad y del ratón: blanca, con puntos. El dedo lo atiende quien la pone. */
@Composable
internal fun TvPadFace(text: String, modifier: Modifier) { val c = AllThisColors; val dot = c.InkMuted.copy(alpha = 0.45f)
    Box(modifier.clip(RoundedCornerShape(30.dp)).background(c.Surface), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) { val step = 17.dp.toPx(); val nx = (size.width / step).toInt(); val ny = (size.height / step).toInt(); val x0 = (size.width - (nx - 1) * step) / 2; val y0 = (size.height - (ny - 1) * step) / 2; for (i in 0 until nx) for (j in 0 until ny) drawCircle(dot, 1.dp.toPx(), Offset(x0 + i * step, y0 + j * step)) }
        Text(text, style = small().copy(fontSize = 15.sp, lineHeight = 20.sp), color = c.InkSoft, textAlign = TextAlign.Center, modifier = Modifier.background(c.Surface).padding(horizontal = 10.dp, vertical = 4.dp))
    } }
/** Los botones del ratón, debajo de su cara. */
@Composable
internal fun TvMouseKeys(held: Boolean, onClick: () -> Unit, onSecond: () -> Unit, onHold: () -> Unit) = Capped(1.4f) { Row(Modifier.fillMaxWidth().padding(top = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    for ((t, tag, go) in listOf(Triple("Clic", "raton-clic", onClick), Triple("Clic derecho", "raton-secundario", onSecond), Triple(if (held) "Soltar" else "Arrastrar", "raton-arrastrar", onHold))) { val on = held && tag == "raton-arrastrar"
        Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(BUTTON).background(if (on) TvLook.main else AllThisColors.Surface).tvButton(onClick = go).semantics { role = Role.Button }.testTag(tag).padding(6.dp), contentAlignment = Alignment.Center) { Text(t, style = small().copy(fontSize = 14.sp, fontWeight = FontWeight.Medium), color = if (on) TvLook.onMain else AllThisColors.Ink, textAlign = TextAlign.Center) } }
} }

/** Ruleta sin principio ni fin: el volumen que tiene el TV no se sabe y no se enseña. Cada marca que pasa es una pulsación; al soltar se para, sin inercia. */
@Composable
private fun VolumeWheel(onKey: (TvKey) -> Unit, onTurn: (TvKey) -> Unit) {
    var shift by remember { mutableStateOf(0f) }; val mark = with(LocalDensity.current) { 9.dp.toPx() }; val go by rememberUpdatedState(onTurn); val c = AllThisColors
    Row(Modifier.fillMaxWidth().padding(top = 7.dp).heightIn(min = 54.dp).clip(BUTTON).background(c.Surface), verticalAlignment = Alignment.CenterVertically) {
        @Composable fun side(t: String, k: TvKey) = Box(Modifier.size(48.dp).clip(CircleShape).tvButton { shift += if (k == TvKey.VolumeUp) mark else -mark; onKey(k) }.semantics { contentDescription = k.label; role = Role.Button }.testTag("tv-tecla-${k.name}"), contentAlignment = Alignment.Center) { Text(t, style = name().copy(fontSize = 21.sp), color = c.Ink) }
        side("−", TvKey.VolumeDown)
        Canvas(Modifier.weight(1f).height(48.dp).testTag("tv-regla").pointerInput(Unit) { var rest = 0f; val step = 9.dp.toPx(); detectHorizontalDragGestures(onDragEnd = { shift -= rest; rest = 0f }, onDragCancel = { shift -= rest; rest = 0f }) { ch, dx -> ch.consume(); rest += dx; shift += dx; while (abs(rest) >= step) { go(if (rest > 0) TvKey.VolumeUp else TvKey.VolumeDown); rest -= if (rest > 0) step else -step } } }) {
            val step = 9.dp.toPx(); val mid = size.width / 2; val n = (mid / step).toInt()
            for (i in -n - 5..n + 5) { val x = mid + i * step + shift % (step * 5); val far = 1 - abs(x - mid) / mid; if (far <= 0f) continue; val h = size.height * if (i % 5 == 0) 0.56f else 0.34f; drawLine(c.Ink.copy(alpha = 0.7f * min(1f, far * 1.5f)), Offset(x, size.height / 2 - h / 2), Offset(x, size.height / 2 + h / 2), 1.2.dp.toPx()) }
            drawLine(TvLook.blue, Offset(mid, size.height * 0.13f), Offset(mid, size.height * 0.87f), 2.5.dp.toPx(), StrokeCap.Round)
        }
        side("+", TvKey.VolumeUp); TvLink("Silenciar", "tv-tecla-Mute", c.Ink, small().copy(fontSize = 14.sp, fontWeight = FontWeight.Medium)) { onKey(TvKey.Mute) }; Spacer(Modifier.width(6.dp))
    }
}

/** La cruceta con relieve. Cada dirección y OK son un botón de verdad, también para VoiceOver. */
@Composable
internal fun TvDial(onKey: (TvKey) -> Unit, modifier: Modifier) = BoxWithConstraints(modifier.aspectRatio(1f).testTag("tv-cruceta"), contentAlignment = Alignment.Center) {
    val side = maxWidth; val dark = AllThisColors.isDark; val body = if (dark) Color(0xFF16181E) else Color(0xFF141517); val rim = if (dark) AllEditLook.mix(body, TvLook.blue, 0.55f) else AllEditLook.mix(body, Color.White, 0.62f); val accent = AllThisColors.Sage
    val okTone = if (dark) AllEditLook.mix(Color.White, accent, 0.12f) else Color(0xFFF4F4F2); val moves = LocalVisualPrefs.current.animationsEnabled
    val up = rememberTvPush(true); val down = rememberTvPush(true); val left = rememberTvPush(true); val right = rememberTvPush(true); val ok = rememberTvPush(true)
    // La pieza redonda es una sola: se inclina hacia donde se aprieta, y el OK baja por su cuenta.
    Canvas(Modifier.fillMaxSize()) { dialShade(dark, if (moves) maxOf(up.depth.value, down.depth.value, left.depth.value, right.depth.value) else 0f) }
    Canvas(Modifier.fillMaxSize().graphicsLayer {
        if (moves) { val y = down.depth.value - up.depth.value; val x = right.depth.value - left.depth.value; rotationX = -y * 8f; rotationY = x * 8f; cameraDistance = 18f; val s = 1f - 0.022f * maxOf(abs(x), abs(y)); scaleX = s; scaleY = s }
    }) { dial(body, rim); for ((p, x, y) in listOf(Triple(up, 0, -1), Triple(down, 0, 1), Triple(left, -1, 0), Triple(right, 1, 0))) dialArrow(x, y, p.depth.value.coerceIn(0f, 1f)) }
    Canvas(Modifier.fillMaxSize()) { dialOk(body, okTone, ok.depth.value, moves) }
    @Composable fun zone(k: TvKey, p: TvPush, at: Alignment, w: Dp, h: Dp) = Box(Modifier.align(at).size(w, h).clip(RoundedCornerShape(50)).tvTap(p) { onKey(k) }.semantics { contentDescription = k.label; role = Role.Button }.testTag("tv-tecla-${k.name}"))
    zone(TvKey.Up, up, Alignment.TopCenter, side * 0.5f, side * 0.27f); zone(TvKey.Down, down, Alignment.BottomCenter, side * 0.5f, side * 0.27f); zone(TvKey.Left, left, Alignment.CenterStart, side * 0.27f, side * 0.5f); zone(TvKey.Right, right, Alignment.CenterEnd, side * 0.27f, side * 0.5f)
    Box(Modifier.size(side * 0.43f).clip(CircleShape).tvTap(ok) { onKey(TvKey.Ok) }.semantics(mergeDescendants = true) { contentDescription = "OK"; role = Role.Button }.testTag("tv-tecla-Ok"), contentAlignment = Alignment.Center) { Capped(1.4f) { Text("OK", style = big(23), color = Color(0xFF15161A), maxLines = 1, modifier = Modifier.graphicsLayer { if (moves) { val s = 1f - 0.08f * ok.depth.value; scaleX = s; scaleY = s } }) } }
}
/** La sombra cae abajo a la derecha: la luz viene de arriba a la izquierda. Al hundirse, [push], se acerca y se encoge. */
private fun DrawScope.dialShade(dark: Boolean, push: Float) {
    val r = size.minDimension / 2; val near = 1f - 0.45f * push; val low = Offset(center.x + r * 0.05f * near, center.y + r * 0.13f * near); val wide = r * (1.16f - 0.05f * push)
    drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = if (dark) 0.7f else 0.42f), 0.78f to Color.Black.copy(alpha = if (dark) 0.6f else 0.36f), 0.88f to Color.Black.copy(alpha = if (dark) 0.28f else 0.14f), 0.95f to Color.Black.copy(alpha = if (dark) 0.08f else 0.035f), 1f to Color.Transparent, center = low, radius = wide), wide, low)
}
private fun DrawScope.dial(body: Color, rim: Color) {
    val r = size.minDimension / 2; val m = center
    drawCircle(Brush.linearGradient(listOf(AllEditLook.mix(body, Color.White, 0.16f), body, AllEditLook.mix(body, Color.Black, 0.45f)), Offset(m.x - r, m.y - r), Offset(m.x + r, m.y + r)), r, m)
    drawCircle(Brush.linearGradient(listOf(rim, body.copy(alpha = 0f), body.copy(alpha = 0f), rim.copy(alpha = 0.55f)), Offset(m.x - r * 0.8f, m.y - r * 0.8f), Offset(m.x + r * 0.8f, m.y + r * 0.8f)), r * 0.985f, m, style = Stroke(r * 0.022f))
    drawCircle(Brush.radialGradient(0f to AllEditLook.mix(body, Color.Black, 0.2f), 0.86f to body, 1f to AllEditLook.mix(body, Color.White, 0.05f), center = m, radius = r * 0.94f), r * 0.94f, m)
}
/** Una dirección. Al apretarla, su lado se oscurece y la flecha se apaga un poco. */
private fun DrawScope.dialArrow(x: Int, y: Int, push: Float) {
    val r = size.minDimension / 2; val m = center; val a = r * 0.08f; val far = r * 0.74f; val tip = Offset(m.x + x * (far + a / 2), m.y + y * (far + a / 2))
    if (push > 0f) drawCircle(Brush.linearGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f * push), start = Offset(m.x - x * r, m.y - y * r), end = Offset(m.x + x * r, m.y + y * r)), r * 0.94f, m)
    drawPath(Path().apply { if (x == 0) { moveTo(tip.x - a, tip.y - y * a); lineTo(tip.x, tip.y); lineTo(tip.x + a, tip.y - y * a) } else { moveTo(tip.x - x * a, tip.y - a); lineTo(tip.x, tip.y); lineTo(tip.x - x * a, tip.y + a) } }, Color.White.copy(alpha = 1f - 0.35f * push), style = Stroke(r * 0.018f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
/** El hueco del centro y el botón, que sobresale. Hundido: más pequeño, sin brillo y con la sombra del borde encima. */
private fun DrawScope.dialOk(body: Color, ok: Color, push: Float, moves: Boolean) {
    val r = size.minDimension / 2; val m = center; val p = push.coerceIn(0f, 1f); val k = if (moves) 1f - 0.055f * push else 1f; val tone = AllEditLook.mix(ok, Color.Black, 0.14f * p)
    drawCircle(Brush.linearGradient(listOf(Color.Black, AllEditLook.mix(body, Color.White, 0.2f)), Offset(m.x - r * 0.4f, m.y - r * 0.45f), Offset(m.x + r * 0.4f, m.y + r * 0.5f)), r * 0.48f, m); drawCircle(Color.Black, r * 0.462f, m)
    drawCircle(Brush.linearGradient(listOf(AllEditLook.mix(Color.White, tone, p), tone, AllEditLook.mix(tone, Color.Black, 0.16f)), Offset(m.x - r * 0.3f, m.y - r * 0.43f), Offset(m.x + r * 0.3f, m.y + r * 0.43f)), r * 0.43f * k, m); drawCircle(tone, r * 0.405f * k, m)
    if (p > 0f) drawCircle(Brush.linearGradient(0f to Color.Black.copy(alpha = 0.42f * p), 0.42f to Color.Transparent, start = Offset(m.x - r * 0.3f, m.y - r * 0.32f), end = Offset(m.x + r * 0.3f, m.y + r * 0.32f)), r * 0.43f * k, m)
}

// --- Herramientas ---

@Composable
internal fun ColumnScope.TvToolsPanel(onTool: (TvTool) -> Unit) {
    Capped(1.3f) { Text("Herramientas", style = big(30), color = TvLook.over, modifier = Modifier.padding(start = 3.dp, top = 4.dp, bottom = 14.dp)) }
    val one = large(); TvTool.entries.take(6).chunked(if (one) 1 else 2).forEachIndexed { n, two -> Row(Modifier.fillMaxWidth().padding(top = if (n == 0) 0.dp else 8.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) { two.forEach { t ->
        val back = if (t == TvTool.Capture) TvLook.slab else if (t == TvTool.Record) TvLook.tint else AllThisColors.Surface; val ink = if (t == TvTool.Capture) TvLook.onSlab else AllThisColors.Ink
        Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = if (one) 96.dp else 122.dp).clip(CARD).background(back).tvButton(early = false) { onTool(t) }.semantics(mergeDescendants = true) { role = Role.Button }.testTag("tv-${t.name}").padding(15.dp), verticalArrangement = Arrangement.SpaceBetween) { Icon(t.icon, null, tint = ink, modifier = Modifier.size(24.dp)); Text(t.label, style = name(), color = ink, modifier = Modifier.padding(top = 14.dp)) } } } }
    Column(Modifier.fillMaxWidth().padding(top = 9.dp).clip(CARD).background(AllThisColors.Surface).padding(horizontal = 16.dp, vertical = 4.dp)) {
        val rest = TvTool.entries.drop(6); rest.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).tvButton(early = false) { onTool(t) }.semantics(mergeDescendants = true) { role = Role.Button }.testTag("tv-${t.name}").padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(17.dp)) { Icon(t.icon, null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp)); Text(t.label, style = name(), color = AllThisColors.Ink, modifier = Modifier.weight(1f)); Icon(Icons.Outlined.ChevronRight, null, tint = AllThisColors.Ink, modifier = Modifier.size(20.dp)) }
            if (i < rest.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(AllThisColors.Outline)) }
    }
}
