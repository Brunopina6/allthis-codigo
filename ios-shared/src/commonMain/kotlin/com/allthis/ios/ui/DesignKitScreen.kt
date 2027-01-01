package com.allthis.ios.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.allthis.core.designsystem.component.AllThisTextField
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.Radii
import com.allthis.ios.data.DesignFont
import com.allthis.ios.data.DesignImage
import com.allthis.ios.data.DesignItem
import com.allthis.ios.data.DesignKind
import com.allthis.ios.data.DesignKit
import com.allthis.ios.data.DesignKitData
import com.allthis.ios.data.DesignLetter
import com.allthis.ios.data.DesignPage
import com.allthis.ios.data.DesignShelf
import com.allthis.ios.data.DesignTemplates
import com.allthis.ios.data.Designs

/** «Mi estilo» tal y como está guardado; se vuelve a leer al entrar en cada pantalla. */
@Composable
internal fun rememberKit(): Result<DesignKitData> { remember { DesignKit.load() }; val k by DesignKit.state.collectOnUi(); return k }

/** Colores, letras y logos propios. Cada cambio se guarda al momento. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesignKitScreen(onBack: () -> Unit) {
    val read = rememberKit(); val main = mainContext()
    val shelf by DesignShelf.state.collectOnUi()
    var problem by rememberField<String?>(null)
    /** Color que se está escribiendo; el segundo es el que se cambia, si ya estaba. */
    var writing by rememberField<Pair<String, Long?>?>(null)
    var toDelete by remember { mutableStateOf<DesignImage?>(null) }
    var plain by remember { mutableStateOf<com.allthis.ios.data.KitBack?>(null) }
    var goodbye by remember { mutableStateOf<DesignLetter?>(null) }
    val kit = read.getOrNull()
    /** Lo que ha pasado con un cambio. El aviso de un logo anterior ya no viene al caso. */
    fun did(e: String?) { problem = e; DesignShelf.say(DesignKit.ID, null) }
    DisposableEffect(Unit) { onDispose { DesignShelf.say(DesignKit.ID, null) } }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("Mi estilo", onBack, icon = AllThisIcons.Star)
        (read.exceptionOrNull()?.message ?: problem.takeIf { writing == null } ?: shelf.messages[DesignKit.ID])?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("mi-estilo-problema")) }
        if (kit == null) { SubtleButton("Volver a leer", { DesignKit.load() }, Modifier.padding(horizontal = 12.dp).testTag("mi-estilo-releer"))
            // Lo guardado va en otro archivo: se sigue pudiendo ver y quitar.
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { KeptSection() }; return@Column }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (kit.dresses) Sample(kit)
            else DesignHint("Elige tus colores y tus letras una vez y úsalos en cualquier plantilla o diseño. Todo se queda en este iPhone.")

            Title("Colores")
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                kit.colors.forEach { c ->
                    Box(Modifier.size(48.dp).clip(CircleShape).pressable { writing = Designs.hex(c) to c; problem = null }.semantics { role = Role.Button; contentDescription = "Cambiar ${Designs.colorName(c)}" }.testTag("mi-estilo-color-${Designs.hex(c).drop(1)}").padding(5.dp).clip(CircleShape).background(Color(c)).border(1.dp, AllThisColors.InkMuted, CircleShape))
                }
                if (kit.colors.size < DesignKit.MAX_COLORS) SubtleButton("Añadir color", { writing = "#" to null; problem = null }, Modifier.heightIn(min = 48.dp).testTag("mi-estilo-color-anadir"), icon = AllThisIcons.Add)
            }

            Title("Letra de los títulos"); Fonts(kit, true) { f, own -> did(DesignKit.font(true, f, own)) }
            Title("Letra del resto"); Fonts(kit, false) { f, own -> did(DesignKit.font(false, f, own)) }

            Title("Tus letras")
            kit.letters.forEachIndexed { n, l ->
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}.testTag("mi-estilo-letra-$n")) {
                        Text(l.name, style = MaterialTheme.typography.titleLarge.copy(fontFamily = DesignFonts.family(l)), color = AllThisColors.Ink)
                        Text(l.name + " · " + if (DesignFonts.family(l) == null) "no se puede leer su archivo" else l.variants(), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
                    }
                    SubtleButton("Quitar", { goodbye = l }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar la letra ${l.name}" }.testTag("mi-estilo-letra-quitar-$n"), icon = AllThisIcons.Delete)
                }
            }
            BringLetter(true)
            DesignHint("Archivos .ttf u .otf de tu iPhone, solo de letras que tengas permiso para usar. Si traes también la negrita y la cursiva, se juntan.")

            Title("Logos")
            if (shelf.adding == DesignKit.ID) Arriving(shelf.receiving)
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                kit.logos.forEachIndexed { n, l ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LogoView(l, Modifier.size(96.dp).semantics { contentDescription = "Logo ${n + 1}" }.testTag("mi-estilo-logo-$n"))
                        SubtleButton("Quitar", { toDelete = l }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar el logo ${n + 1}" }.testTag("mi-estilo-logo-quitar-$n"), icon = AllThisIcons.Delete)
                    }
                }
            }
            if (kit.logos.size < DesignKit.MAX_LOGOS) SubtleButton("Añadir logo", { problem = null; DesignShelf.pickLogo(main) }, Modifier.padding(horizontal = 12.dp).heightIn(min = 48.dp).testTag("mi-estilo-logo-anadir"), icon = AllThisIcons.Add, enabled = shelf.adding == null)
            DesignHint("Un PNG conserva el fondo transparente. Cada diseño lleva su copia: quitar un logo de aquí no cambia lo que ya has hecho. Mi estilo no va en las copias de AllThis.")

            Title("Tus fondos")
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                kit.backs.forEachIndexed { n, b ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        DesignPreview(remember(b) { b.on(DesignPage(400, 400)) }, { null }, Modifier.size(96.dp).clip(RoundedCornerShape(Radii.md)).border(1.dp, AllThisColors.Outline, RoundedCornerShape(Radii.md)).semantics { contentDescription = "Fondo ${n + 1}: ${b.says}" }.testTag("mi-estilo-fondo-$n"))
                        SubtleButton("Quitar", { plain = b }, Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Quitar el fondo ${n + 1}: ${b.says}" }.testTag("mi-estilo-fondo-quitar-$n"), icon = AllThisIcons.Delete)
                    }
                }
            }
            DesignHint("Se guardan en «Fondo», dentro de un diseño. Caben ${DesignKit.MAX_BACKS}.")
            KeptSection()
        }
    }

    writing?.let { (text, old) ->
        val c = Designs.parseHex(text)
        fun done(f: () -> String?) { did(f()); if (problem == null) writing = null }
        AlertDialog(
            onDismissRequest = { writing = null; problem = null },
            title = { Text(if (old == null) "Añadir un color" else "Cambiar el color") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Designs.colors.forEach { (name, v) ->
                            val on = v == c
                            Box(Modifier.size(48.dp).clip(CircleShape).pressable { writing = Designs.hex(v) to old; problem = null }.semantics { role = Role.Button; selected = on; contentDescription = name }.testTag("mi-estilo-propuesto-${name.lowercase().replace(' ', '-')}").padding(5.dp).clip(CircleShape).background(Color(v)).border(if (on) 3.dp else 1.dp, if (on) AllThisColors.SageDeep else AllThisColors.InkMuted, CircleShape), contentAlignment = Alignment.Center) {
                                if (on) Icon(AllThisIcons.Check, null, tint = if (Designs.dark(v)) Color.White else Color.Black, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    AllThisTextField(text, { writing = it.take(7) to old; problem = null }, "Código del color", Modifier.testTag("mi-estilo-codigo"), supporting = problem ?: "Seis cifras o letras de la A a la F, como #3F6E46.", isError = problem != null)
                    Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(Radii.md)).background(c?.let { Color(it) } ?: AllThisColors.SurfaceSubtle).border(1.dp, AllThisColors.Outline, RoundedCornerShape(Radii.md)))
                    if (old != null) SubtleButton("Quitar este color", { done { DesignKit.removeColor(old) } }, Modifier.heightIn(min = 48.dp).testTag("mi-estilo-color-quitar"), icon = AllThisIcons.Delete)
                }
            },
            confirmButton = { TextButton({ done { DesignKit.color(c!!, old) } }, Modifier.testTag("mi-estilo-color-ok"), enabled = c != null) { Text("Guardar") } },
            dismissButton = { TextButton({ writing = null; problem = null }) { Text("Cancelar") } },
        )
    }
    goodbye?.let { l ->
        AlertDialog(
            onDismissRequest = { goodbye = null },
            title = { Text("¿Quitar «${l.name}»?") },
            text = { Text("No se puede deshacer. Los diseños y los estilos guardados que ya la usan no cambian.") },
            confirmButton = { TextButton({ goodbye = null; did(DesignKit.removeLetter(l)) }, Modifier.testTag("mi-estilo-letra-quitar-si")) { Text("Quitar") } },
            dismissButton = { TextButton({ goodbye = null }) { Text("Cancelar") } },
        )
    }
    plain?.let { b ->
        AlertDialog(
            onDismissRequest = { plain = null },
            title = { Text("¿Quitar este fondo?") },
            text = { Text("No se puede deshacer. Los diseños que ya lo llevan no cambian.") },
            confirmButton = { TextButton({ plain = null; did(DesignKit.removeBack(b)) }, Modifier.testTag("mi-estilo-fondo-quitar-si")) { Text("Quitar") } },
            dismissButton = { TextButton({ plain = null }) { Text("Cancelar") } },
        )
    }
    toDelete?.let { l ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("¿Quitar este logo?") },
            text = { Text("No se puede deshacer. Los diseños que ya lo llevan no cambian, y tu fototeca tampoco.") },
            confirmButton = { TextButton({ toDelete = null; did(DesignShelf.removeLogo(l, main)) }, Modifier.testTag("mi-estilo-logo-quitar-si")) { Text("Quitar") } },
            dismissButton = { TextButton({ toDelete = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Title(s: String) = Text(s, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })

/** Cómo queda en una plantilla de verdad. */
@Composable
private fun Sample(kit: DesignKitData) {
    val m = rememberTextMeasurer(cacheSize = 16)
    val p = remember(kit) { DesignDraw.fitted(kit.on(DesignTemplates.get("tres-pasos")!!).first(), m) }
    DesignPreview(p, { null }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(max = 260.dp).aspectRatio(1f, matchHeightConstraintsFirst = true).semantics { contentDescription = "Muestra de una plantilla con tu estilo" }.testTag("mi-estilo-muestra"))
}

@Composable
private fun Fonts(kit: DesignKitData, head: Boolean, pick: (DesignFont?, DesignLetter?) -> Unit) {
    val now = if (head) kit.title else kit.body; val own = kit.letter(if (head) kit.titleOwn else kit.bodyOwn); val tag = if (head) "titulo" else "texto"
    val fonts = remember { DesignFonts.available() }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FontChip("La del diseño", null, now == null && own == null, "mi-estilo-$tag-ninguna") { pick(null, null) }
        kit.letters.forEachIndexed { n, l -> FontChip(l.name, DesignFonts.family(l), l == own, "mi-estilo-$tag-propia-$n") { pick(null, l) } }
        fonts.forEach { f -> FontChip(f.label, DesignFonts.family(f), own == null && now == f, "mi-estilo-$tag-${f.name.lowercase()}") { pick(f, null) } }
    }
    if (now != null && now !in fonts) DesignHint("«${now.label}» no está en este aparato: se ve con la del sistema.")
}

/** Qué trae una letra. */
private fun DesignLetter.variants() = listOfNotNull("Normal".takeIf { faces.any { !it.italic && it.weight < 600 } }, "negrita".takeIf { faces.any { !it.italic && (it.weight >= 600 || it.axis) } }, "cursiva".takeIf { faces.any { it.italic && it.weight < 600 } }, "negrita cursiva".takeIf { faces.any { it.italic && (it.weight >= 600 || it.axis) } }).joinToString(", ").replaceFirstChar(Char::uppercase)

/** Un logo de «Mi estilo», entero y con cuadros donde es transparente. */
@Composable
internal fun LogoView(l: DesignImage, modifier: Modifier) {
    val p = remember(l) { DesignPage(l.width, l.height, null, listOf(DesignItem(1, DesignKind.IMAGE, l.width / 2f, l.height / 2f, l.width.toFloat(), l.height.toFloat(), file = l.file, fileW = l.width, fileH = l.height))) }
    val pics = rememberDesignPictures(DesignKit.ID, p, 200)
    Box(modifier.clip(RoundedCornerShape(Radii.md)).background(AllThisColors.Surface).border(1.dp, AllThisColors.Outline, RoundedCornerShape(Radii.md)).padding(6.dp), contentAlignment = Alignment.Center) {
        if (pics.missing.isNotEmpty()) Icon(AllThisIcons.Warning, "No se puede leer este logo", tint = AllThisColors.InkMuted) else DesignPreview(p, pics.bitmaps::get, Modifier.fillMaxSize())
    }
}
