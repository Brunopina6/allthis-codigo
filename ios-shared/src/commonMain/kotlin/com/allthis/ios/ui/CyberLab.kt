package com.allthis.ios.ui

import androidx.compose.foundation.layout.FlowRow
import com.allthis.core.designsystem.component.WordText
import com.allthis.core.designsystem.component.spokenName
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontFamily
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
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.ios.data.BackupFiles
import com.allthis.ios.data.CharClass
import com.allthis.ios.data.Clipboard
import com.allthis.ios.data.CyberFileKind
import com.allthis.ios.data.CyberReport
import com.allthis.ios.data.FileHasher
import com.allthis.ios.data.Finding
import com.allthis.ios.data.Generated
import com.allthis.ios.data.HashMatch
import com.allthis.ios.data.MagicBytes
import com.allthis.ios.data.PasswordGenerator
import com.allthis.ios.data.QrDevice
import com.allthis.ios.data.Severity
import com.allthis.ios.data.UrlInspector
import com.allthis.ios.data.UrlReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class CyberTab(val label: String) {
    PASSWORDS("Contraseñas"), URL("URL y QR"), FILE("Archivo"), NET("Red"),
    // Plan completo (10-dic): lo mejor de Fing, HE.NET Network Tools, Network Analyzer… para la red y los equipos propios.
    WIFI("Mi Wi-Fi"), LOOKUP("Consultas"), UTIL("Utilidades"),
    HISTORY("Informes"),
}

/** Resultado del análisis de un archivo elegido (no se conoce su nombre: iOS no lo da aquí). */
private data class FileResult(val size: Long, val kind: CyberFileKind, val sha256: String, val sha512: String = "", val sha1: String = "", val md5: String = "")

/** Compara con la huella pegada según su longitud: SHA-512 (128), SHA-1 (40), MD5 (32) o SHA-256 (64 y el resto). */
private fun compareAny(r: FileResult, expected: String): Pair<String, HashMatch> {
    val n = FileHasher.normalize(expected).length
    return when {
        n == 128 && r.sha512.isNotEmpty() -> "SHA-512" to FileHasher.compare(r.sha512, expected)
        n == 40 && r.sha1.isNotEmpty() -> "SHA-1" to FileHasher.compare(r.sha1, expected)
        n == 32 && r.md5.isNotEmpty() -> "MD5" to FileHasher.compare(r.md5, expected)
        else -> "SHA-256" to FileHasher.compare(r.sha256, expected)
    }
}

/** Aviso de las huellas débiles (como en Android). */
internal const val weakHashWarning = "SHA-1 y MD5 son débiles: sirven para comprobar que una descarga coincide con la huella publicada, no para seguridad (se pueden fabricar dos archivos con la misma huella)."

@Composable
private fun CyberSwitch(text: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = ThemeState.current.accent), modifier = Modifier.testTag(tag).spokenName(text))
    }
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, tag: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        WordText(label, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
        SubtleButton("−", { onChange((value - 1).coerceIn(range)) }, Modifier.testTag("$tag-menos"))
        Text("$value", color = AllThisColors.Ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag(tag))
        SubtleButton("+", { onChange((value + 1).coerceIn(range)) }, Modifier.testTag("$tag-mas"))
    }
}

/** Legible en los siete temas (9-dic: el melocotón y el amarillo pastel no se leían sobre la tarjeta blanca). */
private fun severityColor(s: Severity): Color = severityTextColor(s)

@Composable
private fun Field(label: String, value: String, tag: String? = null) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = AllThisColors.InkSoft)
    SelectionContainer {
        Text(value, color = AllThisColors.Ink, modifier = if (tag != null) Modifier.testTag(tag) else Modifier)
    }
}

internal const val STOPPED_BY_LOCK = "Se paró al bloquearse la app o salir de aquí. Vuelve a empezar."

/**
 * Un análisis de red en marcha se para al dejar de verse: con la app en pausa iOS corta las conexiones y daría por ausente lo que sí está.
 * Si estaba [running], [say] lo cuenta en vez de dejar un resultado a medias como si estuviera entero. Con «Volver a bloquear tras…» o sin
 * bloqueo la pantalla no se tapa al salir de la app: ahí lo corta [stop].
 */
@Composable
internal fun StoppedByLock(running: () -> Boolean, stop: () -> Unit, say: () -> Unit) = DisposableEffect(Unit) {
    val off = com.allthis.ios.data.Biometrics.onBackground { if (running()) { say(); stop() } }
    onDispose { off(); if (running()) say() }
}

/**
 * CyberLab en el iPhone: generador de contraseñas, inspector de URL y QR sin abrirlos, y huella y tipo real de un
 * archivo. Todo se hace en el teléfono; nada se guarda ni se envía.
 */
@Composable
fun CyberLabScreen(store: com.allthis.ios.data.Store? = null, onBack: () -> Unit) {
    var tab by rememberField(CyberTab.PASSWORDS)
    val appData = store?.data?.collectAsState()?.value
    val reports = appData?.cyberReports.orEmpty()
    // Lo sensible (la contraseña generada) se copia con caducidad y solo en este iPhone (9-dic, 2.ª ronda).
    val clipSeconds = appData?.clipboardSeconds ?: com.allthis.ios.data.SensitiveClip.DEFAULT_SECONDS
    var msg by rememberField<String?>(null)

    // Contraseñas
    val generator = remember { PasswordGenerator() }
    var phrase by rememberField(false)
    var length by rememberField(20)
    var classes by rememberField(CharClass.entries.toSet())
    var avoidAmbiguous by rememberField(true)
    var words by rememberField(5)
    var capitalize by rememberField(false)
    var addNumber by rememberField(true)
    var generated by remember { mutableStateOf<Generated?>(null) }
    var check by remember { mutableStateOf("") }

    // URL
    var url by rememberPlain()
    var inspected by rememberField(false)
    val report = remember(url, inspected) { if (inspected && url.isNotBlank()) UrlInspector.inspect(url) else null }
    // Lo leído de una foto que llega con la pantalla tapada espera aquí hasta que se ve.
    var arrived by rememberField<String?>(null)
    var urlChanges by rememberField(0)
    fun setUrl(t: String, inspect: Boolean) { urlChanges++; url = t; inspected = inspect }
    LaunchedEffect(arrived) { arrived?.let { setUrl(it, true); msg = null; arrived = null } }

    // Archivo
    // Sigue aunque la app se bloquee o se mire otra pestaña; al salir de CyberLab se para.
    val scope = rememberScreenWork()
    val cards = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var file by rememberField<FileResult?>(null)
    var busy by rememberField(false)
    var expected by rememberField("")
    var fileName by rememberField("")
    var hashJob by rememberField<kotlinx.coroutines.Job?>(null)
    val progressFlow by rememberField(remember { kotlinx.coroutines.flow.MutableStateFlow<Pair<Long, Long>?>(null) })
    AtScreenEnd { scope.cancel() }
    val here = LocalScreenHere.current
    val hashProgress by progressFlow.collectAsState()

    /** Lo que se escriba o lea después de pedirlo gana. */
    fun readQr(ask: ((String?, String?) -> Unit) -> Unit) { val was = ++urlChanges; ask { text, err -> if (urlChanges == was) { if (text != null) arrived = text else if (err != null) msg = err } } }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar("CyberLab", onBack, icon = AllThisIcons.Vault)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("cyberlab-lista")) {
            item { ChoiceChips(CyberTab.entries.toList(), tab, { it.label }, { tab = it; msg = null }, Modifier.testTag("pestanas")) }
            msg?.let { m -> item { Text(m, color = AllThisColors.InkSoft, modifier = Modifier.testTag("mensaje-cyberlab")) } }
            when (tab) {
                CyberTab.PASSWORDS -> passwordItems(
                    phrase, { phrase = it; generated = null },
                    length, { length = it }, classes, { classes = it }, avoidAmbiguous, { avoidAmbiguous = it },
                    words, { words = it }, capitalize, { capitalize = it }, addNumber, { addNumber = it },
                    generated,
                    onGenerate = {
                        generated = if (phrase) generator.passphrase(words, "-", capitalize, addNumber)
                        else generator.password(length, classes, avoidAmbiguous)
                        msg = null
                    },
                    onCopy = { msg = com.allthis.ios.data.SensitiveClip.copy(it, clipSeconds) },
                    check, { check = it },
                    store,
                )
                CyberTab.URL -> urlItems(
                    url, { setUrl(it, false) },
                    report,
                    onInspect = { if (url.isNotBlank()) { inspected = true; msg = null } },
                    onScan = { readQr(QrDevice::scan) },
                    onPhoto = { readQr(QrDevice::fromPhoto) },
                    onShare = { r -> BackupFiles.shareText(CyberReport.plain("Inspección de URL", r.asciiHost ?: r.host ?: r.input.take(80), UrlInspector.findings(r), listOf("La URL no se abrió: solo se analizó el texto."))) },
                    onSave = store?.let { st -> { r: UrlReport -> msg = com.allthis.ios.data.CyberHistory.savedMessage(com.allthis.ios.data.CyberHistory.add(st, "Inspección de URL", r.asciiHost ?: r.host ?: "(sin servidor)", UrlInspector.findings(r), listOf("La URL no se abrió: solo se analizó el texto."))) } },
                )
                CyberTab.FILE -> fileItems(
                    file, busy, expected, { expected = it }, fileName, { fileName = it },
                    progress = hashProgress,
                    onPick = {
                        if (!busy) com.allthis.ios.data.FileIo.pickAny { paths ->
                            // iOS da copias temporales: las que no se van a leer se borran ya, y la otra al acabar.
                            fun drop(p: String) { runCatching { com.allthis.ios.data.Device.delete(p) } }
                            if (here?.open == false) { paths.forEach(::drop); return@pickAny }
                            paths.drop(1).forEach(::drop)
                            val path = paths.firstOrNull() ?: run { msg = "No se eligió ningún archivo."; return@pickAny }
                            val size = com.allthis.ios.data.AppDisk.size(path) ?: run { drop(path); msg = "No se pudo leer el archivo."; return@pickAny }
                            busy = true; msg = null; file = null
                            progressFlow.value = 0L to size
                            hashJob = scope.launch {
                                try {
                                    // A trozos de 1 MB fuera del hilo de la pantalla; el avance llega por un flujo.
                                    val r = withContext(Dispatchers.Default) {
                                        val ctx = currentCoroutineContext()
                                        val head = com.allthis.ios.data.AppDisk.read(path, 0, 64 * 1024) ?: ByteArray(0)
                                        com.allthis.ios.data.MultiHash.file(path, cancelled = { !ctx.isActive }) { n -> progressFlow.value = n to size }
                                            ?.let { h -> FileResult(size, MagicBytes.detect(head), h.sha256, h.sha512, h.sha1, h.md5) }
                                    }
                                    file = r
                                    if (r == null) msg = "No se pudo leer el archivo."
                                } finally { drop(path); busy = false; hashJob = null; progressFlow.value = null }
                            }
                        }
                    },
                    onCancel = { hashJob?.cancel(); msg = "Cancelado." },
                    onCopy = { Clipboard.copy(it); msg = "Huella copiada" },
                    onShare = { r -> BackupFiles.shareText(CyberReport.plain("Archivo: huella y tipo real", "Archivo de ${MagicBytes.size(r.size)}", fileFindings(r, expected, fileName), fileNotes(r))) },
                    onSave = store?.let { st -> { r: FileResult -> msg = com.allthis.ios.data.CyberHistory.savedMessage(com.allthis.ios.data.CyberHistory.add(st, "Archivo: huella y tipo real", "Archivo de ${MagicBytes.size(r.size)}", fileFindings(r, expected, fileName), fileNotes(r))) } },
                )
                CyberTab.NET -> card(cards, "red") { CyberNetPanel(store) { msg = it } }
                CyberTab.WIFI -> card(cards, "wifi") { CyberWifiPanel(store) { msg = it } }
                CyberTab.LOOKUP -> card(cards, "consultas") { CyberLookupPanel(store, scope) { msg = it } }
                CyberTab.UTIL -> card(cards, "utilidades") { CyberUtilPanel { msg = it } }
                CyberTab.HISTORY -> card(cards, "informes") { CyberHistoryPanel(store, reports) }
            }
            item {
                Text(
                    "Solo para tu red y tus equipos. En «Mi Wi-Fi» se listan los aparatos de tu Wi-Fi (/24 como mucho, tras confirmar que es tuya) y en «Red» se comprueban los puertos de UN equipo tuyo. iOS no deja ver la MAC de otros equipos, capturar tráfico ni inspeccionar otras apps.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, modifier = Modifier.testTag("nota-ios"),
                )
            }
        }
    }
}

private fun LazyListScope.passwordItems(
    phrase: Boolean, onPhrase: (Boolean) -> Unit,
    length: Int, onLength: (Int) -> Unit,
    classes: Set<CharClass>, onClasses: (Set<CharClass>) -> Unit,
    avoidAmbiguous: Boolean, onAvoid: (Boolean) -> Unit,
    words: Int, onWords: (Int) -> Unit,
    capitalize: Boolean, onCapitalize: (Boolean) -> Unit,
    addNumber: Boolean, onAddNumber: (Boolean) -> Unit,
    generated: Generated?,
    onGenerate: () -> Unit,
    onCopy: (String) -> Unit,
    check: String, onCheck: (String) -> Unit,
    store: com.allthis.ios.data.Store?,
) {
    item { ChoiceChips(listOf(false, true), phrase, { if (it) "Frase de palabras" else "Contraseña" }, onPhrase) }
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            if (!phrase) {
                Stepper("Longitud", length, 8..128, "longitud", onLength)
                CharClass.entries.forEach { c ->
                    CyberSwitch(c.label.replaceFirstChar { it.uppercase() }, c in classes, "clase-${c.name.lowercase()}") { on ->
                        val next = if (on) classes + c else classes - c
                        if (next.isNotEmpty()) onClasses(next)
                    }
                }
                CyberSwitch("Evitar caracteres que se confunden (l, I, O, 0, 1)", avoidAmbiguous, "evitar-ambiguos", onAvoid)
            } else {
                Stepper("Palabras", words, 3..12, "palabras", onWords)
                CyberSwitch("Mayúscula inicial", capitalize, "mayuscula", onCapitalize)
                CyberSwitch("Añadir un número", addNumber, "numero", onAddNumber)
            }
        }
    }
    item { PrimaryButton("Generar", onGenerate, Modifier.fillMaxWidth().testTag("generar"), icon = AllThisIcons.Key) }
    generated?.let { g ->
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                SelectionContainer {
                    Text(g.value, style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace, color = AllThisColors.Ink, modifier = Modifier.testTag("contrasena"))
                }
                val s = PasswordGenerator.strength(g.entropyBits)
                Text("${g.entropyBits.roundToInt()} bits de entropía · ${s.label}", color = AllThisColors.InkSoft, modifier = Modifier.testTag("entropia"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Copiar", { onCopy(g.value) }, Modifier.testTag("copiar-contrasena"), icon = AllThisIcons.Copy)
                    SubtleButton("Otra", onGenerate, icon = AllThisIcons.Refresh)
                }
            }
        }
    }
    item {
        AllThisCard(Modifier.fillMaxWidth()) {
            Text("Comprobar una contraseña", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
            AllThisTextField(check, onCheck, "Contraseña", Modifier.fillMaxWidth().testTag("comprobar"))
            if (check.isNotEmpty()) {
                val bits = PasswordGenerator.estimate(check)
                Text("Unos ${bits.roundToInt()} bits · ${PasswordGenerator.strength(bits).label}", color = AllThisColors.Ink, modifier = Modifier.testTag("estimacion"))
            }
            Text("Estimación orientativa, calculada en el iPhone. No se guarda.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
            // 9-dic (2.ª ronda): ¿aparece en filtraciones? Solo se envían 5 caracteres de su SHA-1, y solo al pulsar.
            if (check.isNotEmpty()) PwnedCheckPanel(check)
        }
    }
    if (store != null) item { IptvLeakCard(store) }
}

private fun LazyListScope.urlItems(
    url: String, onUrl: (String) -> Unit,
    report: UrlReport?,
    onInspect: () -> Unit,
    onScan: () -> Unit,
    onPhoto: () -> Unit,
    onShare: (UrlReport) -> Unit,
    onSave: ((UrlReport) -> Unit)? = null,
) {
    item { AllThisTextField(url, onUrl, "URL o texto de un QR", Modifier.fillMaxWidth().testTag("url"), singleLine = false, minLines = 2) }
    item { PrimaryButton("Inspeccionar", onInspect, Modifier.fillMaxWidth().testTag("inspeccionar"), icon = AllThisIcons.Search) }
    item {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SubtleButton("Escanear un QR", onScan, Modifier.testTag("escanear-qr"), icon = AllThisIcons.Qr)
            SubtleButton("QR de una foto", onPhoto, Modifier.testTag("qr-foto"))
        }
    }
    report?.let { r ->
        item {
            AllThisCard(Modifier.fillMaxWidth().testTag("informe-url")) {
                Text("Riesgo máximo: ${r.maxSeverity.label}", style = MaterialTheme.typography.titleMedium, color = severityColor(r.maxSeverity), modifier = Modifier.testTag("riesgo-url"))
                r.unicodeHost?.let { Field("Servidor", it) } ?: r.host?.let { Field("Servidor", it) }
                r.asciiHost?.takeIf { it != r.unicodeHost }?.let { Field("Forma real", it, "forma-real") }
                r.registeredDomain?.let { Field("Dominio registrado", it, "dominio-registrado") }
                r.port?.let { Field("Puerto", "$it") }
                if (r.warnings.isEmpty()) Text("Sin avisos. Aun así, ábrela solo si confías en quien te la envió.", color = AllThisColors.Ink)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Compartir informe", { onShare(r) }, Modifier.testTag("compartir-url"), icon = AllThisIcons.Share)
                    if (onSave != null) SubtleButton("Guardar informe", { onSave(r) }, Modifier.testTag("guardar-url"), icon = AllThisIcons.History)
                }
            }
        }
        r.warnings.sortedByDescending { it.severity.rank }.forEachIndexed { i, w ->
            item {
                AllThisCard(Modifier.fillMaxWidth().testTag("aviso-$i")) {
                    Text("${w.severity.label} · ${w.title}", fontWeight = FontWeight.SemiBold, color = severityColor(w.severity))
                    Text(w.detail, color = AllThisColors.Ink, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    item {
        Text("AllThis no abre la URL ni consulta Internet: solo analiza el texto.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}

private fun fileFindings(r: FileResult, expected: String, fileName: String): List<Finding> {
    val out = ArrayList<Finding>()
    out += Finding("Tipo real: ${r.kind.label}", "Detectado por los primeros bytes del archivo, sin fiarse del nombre.", if (r.kind.risky) Severity.MEDIUM else Severity.INFO, confirmed = true)
    if (r.kind.risky) out += Finding("Es un programa o un script", "No se puede ejecutar en el iPhone, pero no lo pases a un ordenador si no confías en su origen.", Severity.MEDIUM, confirmed = true)
    if (fileName.isNotBlank() && MagicBytes.extensionMismatch(fileName.trim(), r.kind))
        out += Finding("La extensión no coincide con el contenido", "El nombre termina en «.${fileName.trim().substringAfterLast('.', "").lowercase()}» pero el contenido es: ${r.kind.label}.", Severity.HIGH, confirmed = true)
    if (expected.isNotBlank()) {
        val (algo, m) = compareAny(r, expected)
        when (m) {
            HashMatch.MATCH -> out += Finding("La huella $algo coincide", "El archivo es idéntico al publicado.", Severity.INFO, confirmed = true)
            HashMatch.MISMATCH -> out += Finding("La huella $algo NO coincide", "El archivo no es el publicado: puede estar dañado o modificado.", Severity.HIGH, confirmed = true)
            HashMatch.INVALID -> Unit
        }
    }
    return out
}

private fun fileNotes(r: FileResult): List<String> = listOfNotNull(
    "SHA-256: ${r.sha256}",
    "SHA-512: ${r.sha512}".takeIf { r.sha512.isNotEmpty() },
    "SHA-1 (débil): ${r.sha1}".takeIf { r.sha1.isNotEmpty() },
    "MD5 (débil): ${r.md5}".takeIf { r.md5.isNotEmpty() },
)

private fun LazyListScope.fileItems(
    file: FileResult?,
    busy: Boolean,
    expected: String, onExpected: (String) -> Unit,
    fileName: String, onFileName: (String) -> Unit,
    progress: Pair<Long, Long>?,
    onPick: () -> Unit,
    onCancel: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (FileResult) -> Unit,
    onSave: ((FileResult) -> Unit)? = null,
) {
    item { PrimaryButton(if (busy) "Calculando…" else "Elegir archivo", onPick, Modifier.fillMaxWidth().testTag("elegir-archivo"), icon = AllThisIcons.Attach) }
    if (busy) item {
        AllThisCard(Modifier.fillMaxWidth().testTag("progreso-huella")) {
            val (done, total) = progress ?: (0L to 0L)
            androidx.compose.material3.LinearProgressIndicator(
                progress = { if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth(), color = ThemeState.current.accent,
            )
            Text("${MagicBytes.size(done)} de ${MagicBytes.size(total)}", color = AllThisColors.InkSoft, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("progreso-texto"))
            SubtleButton("Cancelar", onCancel, Modifier.testTag("cancelar-huella"), color = AllThisColors.Danger)
        }
    }
    file?.let { r ->
        item {
            AllThisCard(Modifier.fillMaxWidth().testTag("resultado-archivo")) {
                Field("Tipo real", r.kind.label, "tipo-real")
                if (r.kind.risky) Text("Es un programa o un script: no lo abras en un ordenador si no confías en su origen.", color = AllThisColors.Danger, modifier = Modifier.testTag("aviso-ejecutable"))
                Field("Tamaño", MagicBytes.size(r.size), "tamano")
                Field("SHA-256", r.sha256, "huella")
                if (r.sha512.isNotEmpty()) Field("SHA-512", r.sha512, "huella-512")
                if (r.sha1.isNotEmpty()) Field("SHA-1 (débil)", r.sha1, "huella-sha1")
                if (r.md5.isNotEmpty()) Field("MD5 (débil)", r.md5, "huella-md5")
                if (r.sha1.isNotEmpty() || r.md5.isNotEmpty()) Text(weakHashWarning, style = MaterialTheme.typography.bodySmall, color = warningTextColor(), modifier = Modifier.testTag("aviso-debiles"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Copiar SHA-256", { onCopy(r.sha256) }, icon = AllThisIcons.Copy)
                    if (r.sha512.isNotEmpty()) SubtleButton("Copiar SHA-512", { onCopy(r.sha512) }, Modifier.testTag("copiar-512"), icon = AllThisIcons.Copy)
                }
                if (r.sha1.isNotEmpty() || r.md5.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.sha1.isNotEmpty()) SubtleButton("Copiar SHA-1", { onCopy(r.sha1) }, Modifier.testTag("copiar-sha1"), icon = AllThisIcons.Copy)
                    if (r.md5.isNotEmpty()) SubtleButton("Copiar MD5", { onCopy(r.md5) }, Modifier.testTag("copiar-md5"), icon = AllThisIcons.Copy)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SubtleButton("Compartir informe", { onShare(r) }, Modifier.testTag("compartir-archivo"), icon = AllThisIcons.Share)
                    if (onSave != null) SubtleButton("Guardar informe", { onSave(r) }, Modifier.testTag("guardar-archivo"), icon = AllThisIcons.History)
                }
            }
        }
        item {
            AllThisCard(Modifier.fillMaxWidth()) {
                AllThisTextField(expected, onExpected, "Huella publicada (SHA-256, SHA-512, SHA-1 o MD5; opcional)", Modifier.fillMaxWidth().testTag("huella-esperada"))
                if (expected.isNotBlank()) {
                    val (algo, m) = compareAny(r, expected)
                    val (text, color) = when (m) {
                        HashMatch.MATCH -> "Coincide ($algo): el archivo es idéntico al publicado." to AllThisColors.SageDark
                        HashMatch.MISMATCH -> "No coincide ($algo): el archivo no es el publicado (dañado o modificado)." to AllThisColors.Danger
                        HashMatch.INVALID -> (FileHasher.guessAlgo(expected)?.let { "Parece una huella $it, pero no tiene la forma correcta." }
                            ?: "No parece una huella SHA-256 (64 caracteres), SHA-512 (128), SHA-1 (40) ni MD5 (32).") to AllThisColors.InkSoft
                    }
                    Text(text, color = color, modifier = Modifier.testTag("comparacion"))
                }
                AllThisTextField(fileName, onFileName, "Nombre del archivo (opcional)", Modifier.fillMaxWidth().testTag("nombre-archivo"))
                if (fileName.isNotBlank()) {
                    val mismatch = MagicBytes.extensionMismatch(fileName.trim(), r.kind)
                    Text(
                        if (mismatch) "La extensión no coincide con el contenido real (${r.kind.label}). Posible engaño." else "La extensión es coherente con el contenido.",
                        color = if (mismatch) AllThisColors.Danger else AllThisColors.InkSoft, modifier = Modifier.testTag("extension"),
                    )
                }
            }
        }
    }
    item {
        Text("El archivo se lee en el teléfono a trozos de 1 MB (sirve para archivos grandes) y no se envía a ningún sitio. iOS no da aquí su nombre: si quieres comprobar la extensión, escríbelo.", style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft)
    }
}
