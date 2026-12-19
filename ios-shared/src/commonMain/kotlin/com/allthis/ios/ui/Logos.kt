package com.allthis.ios.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allthis.ios.res.Res
import androidx.compose.ui.graphics.graphicsLayer
import com.allthis.ios.res.logo_icono_1
import com.allthis.ios.res.logo_icono_2
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.FitText
import com.allthis.core.designsystem.component.SubtleButton
import com.allthis.core.designsystem.component.pressable
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.ios.data.AppIconSystem
import com.allthis.ios.data.AppLogo
import com.allthis.ios.data.IconChange
import org.jetbrains.compose.resources.painterResource

/** Logo elegido en Ajustes (1 o 2). Lo pone App.kt a partir de los datos; no depende del tema. */
internal val LocalLogo = staticCompositionLocalOf { AppLogo.MAIN }

/**
 * Marca de la cabecera en todos los temas: la «A» suministrada por Bruno y el nombre «AllThis». Con el logo 2, la «A» va dentro
 * de su cuadrado de cristal irisado (así es el logo 2; no se recorta para no estropear su fondo).
 */
/** Letra del nombre en la cabecera: la de la 0.16.0 (30 sp, o 26 en la variante compacta), sin encoger. */
internal fun brandStyle(fontSize: TextUnit) = TextStyle(fontSize = fontSize, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)

/** Ancho que necesita la marca entera (símbolo y nombre) con la letra que tiene puesta la persona en iOS. */
@Composable
internal fun brandWidth(markSize: Dp, fontSize: TextUnit): Dp {
    val name = androidx.compose.ui.text.rememberTextMeasurer().measure("AllThis", brandStyle(fontSize), softWrap = false, maxLines = 1).size.width
    return markSize + 10.dp + with(androidx.compose.ui.platform.LocalDensity.current) { name.toDp() } + 2.dp
}

@Composable
internal fun LogoBrand(modifier: Modifier = Modifier, markSize: Dp = 38.dp, fontSize: TextUnit = 30.sp) {
    val logo = LocalLogo.current
    val glass = LocalGlass.current
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = "AllThis" }.testTag("marca-logo-$logo"), verticalAlignment = Alignment.CenterVertically) {
        LogoMark(logo, markSize)
        Spacer(Modifier.width(10.dp))
        val base = brandStyle(fontSize)
        if (glass != null && glass.name.size > 1) FitText("AllThis", base.copy(brush = Brush.linearGradient(glass.name)), Color.Unspecified, oneLine = true)
        else FitText("AllThis", base, glass?.name?.firstOrNull() ?: AllThisColors.Heading, oneLine = true)
    }
}

/** Solo el símbolo: la «A» del logo 1 o el icono de cristal del logo 2. */
@Composable
internal fun LogoMark(logo: Int, size: Dp, modifier: Modifier = Modifier) {
    // El icono entero, con sus brillos (revisión de Codex, 18-dic: el recorte de la A dejaba huecos). Se amplía un poco dentro del
    // recorte redondeado para que solo se vea el cristal, sin el margen ni las esquinas de la imagen original.
    val res = if (AppLogo.normalized(logo) == AppLogo.ALT) Res.drawable.logo_icono_2 else Res.drawable.logo_icono_1
    Image(painterResource(res), null, modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).graphicsLayer { scaleX = 1.07f; scaleY = 1.07f })
}

/**
 * Ajustes › Logo: vista previa de los dos, el de la app (se guarda al tocarlo) y, aparte, el icono del iPhone, que solo cambia
 * si iOS lo permite y que iOS confirma con su propio aviso. Volver al 1 deja las dos cosas como venían.
 */
@Composable
internal fun LogoSettings(logo: Int, onLogo: (Int) -> Unit) {
    val current = AppLogo.normalized(logo)
    var systemIcon by remember { mutableStateOf(AppLogo.logoOfIcon(AppIconSystem.current())) }
    var message by remember { mutableStateOf<String?>(null) }
    val supported = remember { AppIconSystem.supported() }
    AllThisCard(Modifier.fillMaxWidth().testTag("ajustes-logo")) {
        Text("Logo de AllThis", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
        Text("El de la cabecera, en todos los temas. El 1 es el principal.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppLogo.all.forEach { l ->
                val chosen = l == current
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) AllThisColors.Sage else AllThisColors.Outline, RoundedCornerShape(18.dp))
                        .pressable { onLogo(l) }.padding(10.dp).testTag("logo-$l")
                        .semantics(mergeDescendants = true) { role = Role.RadioButton; selected = chosen; contentDescription = AppLogo.label(l) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(painterResource(if (l == AppLogo.ALT) Res.drawable.logo_icono_2 else Res.drawable.logo_icono_1), null,
                        Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)))
                    Text(AppLogo.label(l), style = MaterialTheme.typography.labelMedium, color = if (chosen) AllThisColors.Sage else AllThisColors.InkSoft,
                        modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        if (current != AppLogo.MAIN) SubtleButton("Volver al logo 1", { onLogo(AppLogo.MAIN) }, Modifier.padding(top = 8.dp).testTag("logo-volver"))
        // Icono del sistema: otra cosa, con su propio botón, porque iOS pregunta y puede negarse.
        Text("Icono en la pantalla de inicio del iPhone", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.Ink, modifier = Modifier.padding(top = 14.dp))
        if (!supported) Text("Este dispositivo no permite cambiar el icono de la app.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("icono-no-disponible"))
        else {
            Text("Ahora: ${AppLogo.label(systemIcon)}.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("icono-actual"))
            if (systemIcon != current) SubtleButton("Usar el ${AppLogo.label(current).substringBefore(" ·").lowercase()} también como icono", {
                AppIconSystem.set(AppLogo.iconNameOf(current)) { r ->
                    when (r) {
                        IconChange.Done -> { systemIcon = AppLogo.logoOfIcon(AppIconSystem.current()); message = null }
                        IconChange.Unsupported -> message = "Este dispositivo no permite cambiar el icono de la app."
                        is IconChange.Failed -> message = "iOS no ha cambiado el icono: ${r.reason}"
                    }
                }
            }, Modifier.padding(top = 6.dp).testTag("icono-cambiar"))
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AllThisColors.Danger, modifier = Modifier.padding(top = 6.dp).testTag("icono-error")) }
    }
}
