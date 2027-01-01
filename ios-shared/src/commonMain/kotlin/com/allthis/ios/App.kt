package com.allthis.ios

import com.allthis.core.designsystem.component.WordText
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.allthis.core.common.modules.NodeEntry
import com.allthis.core.common.modules.NodeTree
import com.allthis.core.designsystem.component.AllThisCard
import com.allthis.core.designsystem.component.AllThisThemeBrand
import com.allthis.core.designsystem.component.ModuleTile
import com.allthis.core.designsystem.component.Pill
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.CompositionLocalProvider
import com.allthis.core.designsystem.component.ScreenTopBar
import com.allthis.core.designsystem.icon.AllThisIcons
import com.allthis.core.designsystem.theme.AllThisColors
import com.allthis.core.designsystem.theme.AllThisTheme
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.feature.dashboard.nodeStyle
import com.allthis.ios.data.Store
import com.allthis.ios.ui.collectOnUi
import com.allthis.ios.ui.clearBackground
import com.allthis.ios.ui.glassBackground
import com.allthis.ios.data.tickReminders
import com.allthis.ios.data.toggleHabitDay
import com.allthis.ios.data.addRefund
import com.allthis.ios.data.addTransfer
import com.allthis.ios.data.addUserCategory
import com.allthis.ios.data.deleteHeldMovement
import com.allthis.ios.data.expenseCategories
import com.allthis.ios.data.incomeCategories
import com.allthis.ios.data.keepHeldMovement
import com.allthis.ios.data.learnCategory
import com.allthis.ios.data.Notifier
import com.allthis.ios.data.Biometrics
import com.allthis.ios.ui.LockScreen
import com.allthis.ios.data.clearRecent
import com.allthis.ios.data.countFailedUnlock
import com.allthis.ios.data.touchRecent
import com.allthis.ios.data.undoLast
import com.allthis.ios.data.ReminderPlan
import com.allthis.ios.data.Format
import androidx.compose.runtime.LaunchedEffect
import com.allthis.ios.ui.FinanceScreen
import com.allthis.ios.ui.HomeScreen
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlin.math.abs
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import com.allthis.ios.ui.NoteEditScreen
import com.allthis.ios.ui.NotesScreen
import com.allthis.ios.ui.SettingsScreen
import com.allthis.ios.ui.TasksScreen
import com.allthis.ios.ui.TaskEditScreen
import com.allthis.ios.ui.CountdownsScreen
import com.allthis.ios.ui.CountdownEditScreen
import com.allthis.ios.ui.ShoppingScreen
import com.allthis.ios.ui.CalendarScreen
import com.allthis.ios.ui.EntryEditScreen
import com.allthis.ios.ui.RecordsScreen
import com.allthis.ios.ui.RecordEditScreen
import com.allthis.ios.data.checkBudgets
import com.allthis.ios.data.checkKmDue
import com.allthis.ios.data.checkFinanceNotices
import com.allthis.ios.data.updateMovement
import com.allthis.ios.data.setPinnedNode
import com.allthis.ios.data.addDemo
import com.allthis.ios.data.moveRec
import com.allthis.ios.data.setRecordView

/** Pantallas de la app de iPhone. */
sealed interface Screen {
    data object Home : Screen
    data class Area(val id: String) : Screen
    data class Node(val id: String) : Screen
    data object Notes : Screen
    /** Mis páginas (25-dic) y una de ellas. */
    data object Pages : Screen
    data class PageEdit(val id: String) : Screen
    /** A mi alrededor › Tarjetas: prototipo de recarga de la BAT (sin cobro ni recarga). */
    data object BatPrototype : Screen
    data class NoteEdit(val id: String?) : Screen
    data object Tasks : Screen
    data object Finance : Screen
    data object Settings : Screen
    /** Ajustes › Personalizar inicio (modo sencillo, tarjetas y accesos). */
    data object CustomizeHome : Screen
    /** Ajustes › Módulos (apagar lo que no se usa, sin borrar nada). */
    data object Modules : Screen
    /** Ajustes › Diagnóstico (avisos programados y recuentos, sin datos personales). */
    data object Diagnostics : Screen
    /** «¿Qué quieres añadir?» (el «+» de la barra del Inicio). */
    data object QuickAdd : Screen
    /** «Módulos»: todas las áreas (pestaña de la barra del Inicio). */
    data object AllAreas : Screen
    /** «Estadísticas» de la semana (pestaña del tema Esmeralda). */
    data object HomeStats : Screen
    data object Countdown : Screen
    data object Shopping : Screen
    data object Calendar : Screen
    data class TaskEdit(val id: String?) : Screen
    data class CountdownEdit(val id: String?) : Screen
    data class EntryEdit(val id: String?, val date: String?) : Screen
    data object Journal : Screen
    data class Records(val nodeId: String, val tab: Int = 0) : Screen
    /** [date]: día con el que empieza un registro nuevo (el que se toca en el calendario del ciclo). */
    data class RecordEdit(val kind: String, val id: String?, val date: String? = null) : Screen
    data object Clock : Screen
    data object Timers : Screen
    data object TripCalc : Screen
    data object Calc : Screen
    data object Daily : Screen
    data object Fuel : Screen
    data object Chargers : Screen
    data object Finder : Screen
    data object Iptv : Screen
    data object QrGen : Screen
    data object QrRead : Screen
    data object Recorder : Screen
    data object Scanner : Screen
    data object PdfTools : Screen
    data object Places : Screen
    data object Translate : Screen
    data object Assistant : Screen
    data object CyberLab : Screen
    /** Documentos con archivo; [openId] abre uno (desde el buscador). */
    data class Documents(val openId: String? = null) : Screen
    /** Comparar dos versiones de un documento (24-dic). */
    data class DocCompare(val docId: String) : Screen
    data object Vault : Screen
    /** Seguros con su plazo para no renovar (9-dic). */
    data object Insurance : Screen
    /** Plan «He perdido el iPhone» en PDF con contraseña (9-dic). */
    data object LostPhone : Screen
    data object Search : Screen
    // Finanzas, Trabajo y Garaje
    data object FinanceStats : Screen
    data object CsvImport : Screen
    data object Split : Screen
    /** Previsión del mes y de 60 días, y recibos habituales (9-dic). */
    data object Forecast : Screen
    /** Informe del mes en PDF y CSV de los movimientos (9-dic). */
    data object FinanceReport : Screen
    /** Finanzas › «Captura automática de gastos» (10-dic, plan 3.1). */
    data object BankCapture : Screen
    /** Finanzas › «Dónde puedes recortar». */
    data object SpendCuts : Screen
    /** Finanzas › «Huchas y recibos anuales» (0.18). */
    data object SinkingFunds : Screen
    /** Finanzas › «A medias y Bizum» (0.18). */
    data object SharedSpend : Screen
    data object Work : Screen
    data object Garage : Screen
    /** [tab]: pestaña con la que se abre (0 ficha … 4 multas). */
    data class Vehicle(val id: String, val tab: Int = 0) : Screen
    /** Resumen mensual de los trayectos (km, coste, por vehículo y CSV). */
    data object GarageTrips : Screen
    /** Garaje › «Aparcar y trayectos automáticos» con Atajos (10-dic, plan 3.5). */
    data object CarAuto : Screen
    data object CleanThis : Screen
    /** AllEdit (28-dic): crear, herramientas y todos los proyectos de foto, vídeo y diseño. */
    data object AllEdit : Screen
    /** Editor de fotos (22-dic): elegir foto y proyectos; [PhotoProject] abre uno. */
    data object PhotoEditor : Screen
    /** Estudio de diseño (23-dic): lista y tamaños; [Design] abre uno. */
    data object Designs : Screen
    data class Design(val id: String) : Screen
    data object DesignTemplates : Screen
    /** Las plantillas con sitio para una foto, para la del proyecto [photo]. */
    data class PhotoTemplates(val photo: String) : Screen
    data object DesignKit : Screen
    /** «Crear un logo». */
    data object DesignLogo : Screen
    data class PhotoProject(val id: String) : Screen
    /** Editor de vídeo (24-dic): elegir vídeos y proyectos; [VideoProject] abre uno. */
    data object VideoEditor : Screen
    data object VideoTemplates : Screen
    data class VideoProject(val id: String) : Screen
    data object DeviceTools : Screen
    // Captura: tiques, nóminas, Atajos y enlaces allthis://
    data object Receipt : Screen
    data object Payslip : Screen
    /** Trabajo › «Certificado 10-T» (11-dic): lectura, revisión y cuadre con las nóminas del año. */
    data object Cert10T : Screen
    data object Shortcuts : Screen
    /** Capturas inteligentes: capturas de Fotos → tarea, nota, enlace, gasto o documento. */
    data object Screenshots : Screen
    data class Incoming(val item: com.allthis.ios.data.Incoming) : Screen
    /** Repaso semanal del domingo (lo hecho, lo que queda y lo que viene); se abre también desde su aviso. */
    data object WeekReview : Screen
    /** Ajustes › Eliminados recientemente (9-dic). */
    data object Trash : Screen
    /** Ajustes › Chequeo de seguridad (9-dic). */
    data object SafetyCheck : Screen
    /** Precio de la luz (PVPC) por horas (9-dic). */
    data object Electricity : Screen
    /** A mi alrededor (17-dic): lugares cercanos de OpenStreetMap; espacio propio del iPhone en Inicio › Mis espacios. */
    data object Nearby : Screen
    /** «Foto a realidad» (orden 7 de Codex). */
    data class PhotoActions(val sharedPath: String? = null) : Screen
    /** Familia (10-dic, plan 3.3): personas, cumpleaños automáticos, acontecimientos enlazados y próximas fechas. */
    data object Family : Screen
    /** Ficha de una persona de Familia (null = nueva). */
    data class MemberEdit(val id: String?) : Screen
    /** Acontecimiento familiar (null = nuevo; [memberId]: persona con la que empieza). */
    data class FamilyEventEdit(val id: String?, val memberId: String? = null) : Screen
    /** Ajustes › Copia de seguridad › Copia automática (10-dic, plan 3.4): frecuencia, carpeta, Drive y restaurar por bloques. */
    data object AutoBackup : Screen
    /** Bandeja › Recibido (10-dic, plan 3.4): lo compartido desde otras apps que sigue sin organizar. */
    data object Received : Screen
    /** Ajustes › Centro de permisos (10-dic, plan 3.6): estado real de cada permiso, sin volver a pedirlo. */
    data object Permissions : Screen
    /** Asistente de permisos: al empezar y desde «Permisos y diagnóstico». */
    data class PermissionGuide(val auto: Boolean = false) : Screen
    data object AppUpdates : Screen
    data object Licenses : Screen
    /** Ajustes › Widget en la pantalla de inicio con Scriptable (10-dic, plan 3.6). */
    data object Widget : Screen
    /** Centro de automatizaciones (10-dic): catálogo de atajos, recetas y atajos propios de AllThis ([com.allthis.ios.data.OwnNodes.SHORTCUTS]). */
    data object Automations : Screen
    /** Reglas propias (27-dic): «cuando pase esto, haz esto» con datos de AllThis. */
    data object Rules : Screen
    /** Una regla (null = nueva; [sample]: ejemplo de [com.allthis.ios.data.Rules.samples] con el que empieza). */
    data class RuleEdit(val id: String?, val sample: String? = null) : Screen
    /** Compras › Comparar precios (17-dic). */
    data object PriceCompare : Screen
    /** Ciclo menstrual (11-dic): anillo del ciclo, registro de hoy, calendario e historial. Los registros siguen en [Records] («Registros antiguos»). */
    data object Cycle : Screen
    /** Anotar un día del ciclo (AAAA-MM-DD). */
    data class CycleDay(val date: String) : Screen
    /** Ciclo › Avisos y ajustes. */
    data object CycleSettings : Screen
    /** Ciclo › Resumen para la consulta (PDF o texto). */
    data object CycleExport : Screen
}

/**
 * Qué se anota en «Seguir donde lo dejaste» al abrir [s]: solo cosas que ya existen (con id) y secciones; nunca la bóveda, los ajustes
 * ni lo de salud, aparcamiento o trayectos ([com.allthis.ios.data.Recent.privateNodes]).
 */
internal fun recentRefOf(s: Screen, now: Long): com.allthis.ios.data.RecentRef? {
    val R = com.allthis.ios.data.Recent
    fun ref(kind: String, id: String?) = id?.takeIf { it.isNotBlank() }?.let { com.allthis.ios.data.RecentRef(kind, it, now) }
    return when (s) {
        is Screen.NoteEdit -> ref(R.NOTE, s.id)
        is Screen.PageEdit -> ref(R.PAGE, s.id)
        is Screen.TaskEdit -> ref(R.TASK, s.id)
        is Screen.CountdownEdit -> ref(R.EVENT, s.id)
        is Screen.EntryEdit -> ref(R.ENTRY, s.id)
        is Screen.Documents -> ref(R.DOC, s.openId)
        is Screen.RecordEdit -> if (s.kind in com.allthis.ios.data.DataSearch.notSearchable) null else ref(R.REC, s.id)
        is Screen.Records -> if (s.nodeId in R.privateNodes) null else ref(R.SECTION, s.nodeId)
        else -> IosAvailability.ready.entries.firstOrNull { it.value == s }?.key?.takeIf { it !in R.privateNodes }?.let { ref(R.SECTION, it) }
    }
}

/** Qué hay ya en iPhone y qué no puede existir por los límites de iOS. */
object IosAvailability {
    val ready: Map<String, Screen> = mapOf(
        "mind.notes" to Screen.Notes,
        "agenda.countdown" to Screen.Countdown,
        "agenda.calendar" to Screen.Calendar,
        "shopping.list" to Screen.Shopping,
        "agenda.reminders" to Screen.Tasks,
        "finance.main" to Screen.Finance,
        "system.settings" to Screen.Settings,
        "work.clock" to Screen.Clock,
        "tools.timers" to Screen.Timers,
        "garage.calculator" to Screen.TripCalc,
        "tools.calc" to Screen.Calc,
        "agenda.daily" to Screen.Daily,
        "garage.fuel" to Screen.Fuel,
        "garage.charge" to Screen.Chargers,
        "tools.finder" to Screen.Finder,
        "tools.iptv" to Screen.Iptv,
        "tools.qrgen" to Screen.QrGen,
        "tools.qr" to Screen.QrRead,
        "mind.recorder" to Screen.Recorder,
        "files.scanner" to Screen.Scanner,
        "tools.pdf" to Screen.PdfTools,
        "auto.places" to Screen.Places,
        "tools.translate" to Screen.Translate,
        "ai.assistant" to Screen.Assistant,
        "tools.cyberlab" to Screen.CyberLab,
        // En iPhone, CleanThis: solo los archivos de AllThis (iOS no deja tocar los de otras apps; la pantalla lo explica).
        "tools.cleandroid" to Screen.CleanThis,
        // Device Tools: cliente ADB propio por TCP (depuración por red, puerto 5555) con la clave en el Llavero.
        "tools.device" to Screen.DeviceTools,
        // Capturas: se eligen en Fotos (iOS no deja vigilar el carrete en segundo plano; la pantalla lo explica).
        "mind.screenshots" to Screen.Screenshots,
    ) + com.allthis.ios.data.RecordSpecs.nodes.associate { it.nodeId to Screen.Records(it.nodeId) } +
        // Secciones con pantalla propia (sus registros antiguos siguen a un toque desde ella).
        // El diario abre su línea temporal («un día como hoy»); Documentos tiene archivo, OCR y bóveda.
        mapOf("mind.journal" to Screen.Journal, "files.documents" to Screen.Documents(), "work.main" to Screen.Work, "garage.vehicles" to Screen.Garage,
            // Familia (10-dic): la vista con personas y próximos cumpleaños; la lista anterior sigue a un toque desde ella.
            "family.people" to Screen.Family,
            // Ciclo menstrual (11-dic): la pantalla nueva; sus registros de siempre siguen a un toque desde ella.
            "health.cycle" to Screen.Cycle,
            // Centro de automatizaciones (10-dic): nodo solo del iPhone ([com.allthis.ios.data.OwnNodes]).
            com.allthis.ios.data.OwnNodes.SHORTCUTS to Screen.Automations,
            com.allthis.ios.data.Rules.NODE to Screen.Rules,
            // Comparador inteligente (17-dic): nodo solo del iPhone en Compras.
            com.allthis.ios.data.OwnNodes.COMPARE to Screen.PriceCompare,
            com.allthis.ios.data.OwnNodes.PAGES to Screen.Pages,
            // Editor de fotos (22-dic): nodo solo del iPhone en Herramientas.
            com.allthis.ios.data.OwnNodes.ALLEDIT to Screen.AllEdit,
            com.allthis.ios.data.OwnNodes.EDITOR to Screen.PhotoEditor,
            com.allthis.ios.data.OwnNodes.DESIGN to Screen.Designs,
            com.allthis.ios.data.OwnNodes.VIDEO to Screen.VideoEditor,
            // «Gastos desde avisos del banco» (0.14): en el iPhone es la captura automática con Apple Pay y Atajos (antes decía «No en iOS»).
            "finance.bank" to Screen.BankCapture)

    /**
     * Pantalla para un enlace `allthis://`: los accesos rápidos ([com.allthis.ios.data.Incoming.Open]) van directos a su sección
     * (si está protegida, la pide Face ID al dibujarse); el resto, a su vista previa.
     */
    fun screenFor(item: com.allthis.ios.data.Incoming): Screen {
        if (item !is com.allthis.ios.data.Incoming.Open) return Screen.Incoming(item)
        if (item.target == com.allthis.ios.data.IncomingLinks.OPEN_SEARCH) {
            // allthis://buscar?q=… (plan 3.7): abre el buscador con esa búsqueda.
            if (item.query.isNotBlank()) { com.allthis.ios.ui.SearchMemory.query = item.query; com.allthis.ios.ui.SearchMemory.group = "Todo" }
            return Screen.Search
        }
        // allthis://versiones (plan 3.7): File Finder (la comprobación la lanza la app al recibir el enlace).
        if (item.target == com.allthis.ios.data.IncomingLinks.OPEN_VERSIONS) return Screen.Finder
        // Accesos rápidos (10-dic, plan 3.6): «Añadir» y «Hoy».
        if (item.target == com.allthis.ios.data.IncomingLinks.OPEN_QUICK_ADD) return Screen.QuickAdd
        if (item.target == com.allthis.ios.data.IncomingLinks.OPEN_HOME) return Screen.Home
        if (item.target == com.allthis.ios.data.WeekReview.TARGET) return Screen.WeekReview
        return ready[item.target] ?: Screen.Incoming(com.allthis.ios.data.Incoming.Invalid(
            impossible[item.target] ?: "Esa sección no existe o todavía no está en el iPhone. Los accesos rápidos están en Bandeja › Desde Atajos."))
    }

    val shortNames = mapOf("mind.notes" to "Notas", "agenda.reminders" to "Tareas", "finance.main" to "Finanzas", "system.settings" to "Ajustes")

    /**
     * Apartados que iOS no permite, con el motivo. Vacío desde la 0.14: «Gastos desde avisos del banco» ya lleva a la captura
     * automática ([Screen.BankCapture]). Se deja para lo que de verdad no se pueda hacer en un iPhone.
     */
    val impossible: Map<String, String> = emptyMap()

    /**
     * Texto del estado de un apartado: «En iPhone», «No en iOS» o «Previsto». Nunca «En Android»: AllThis para iPhone se vende a
     * quien no tiene Android, y algunos apartados ni siquiera existían allí (historial de notificaciones, reglas, espacio familiar, NFC).
     */
    fun statusLabel(id: String): String = when {
        id in ready -> "En iPhone"
        id in impossible -> "No en iOS"
        else -> "Previsto"
    }

    fun areaHasReady(areaId: String) = com.allthis.ios.data.OwnNodes.children(areaId).any { it.id in ready }
}

/** Nodo al que pertenece una pantalla (para el bloqueo por nodo); null = pantalla general. */
internal fun screenNode(s: Screen): String? = when (s) {
    is Screen.NoteEdit -> "mind.notes"
    is Screen.PageEdit -> com.allthis.ios.data.OwnNodes.PAGES
    is Screen.RuleEdit -> com.allthis.ios.data.Rules.NODE
    is Screen.TaskEdit -> "agenda.reminders"
    Screen.WeekReview -> "agenda.reminders"
    is Screen.CountdownEdit -> "agenda.countdown"
    is Screen.EntryEdit -> "agenda.calendar"
    is Screen.Records -> s.nodeId
    is Screen.RecordEdit -> com.allthis.ios.data.NodeLock.nodeOfKind(s.kind)
    is Screen.MemberEdit, is Screen.FamilyEventEdit -> "family.people"
    // Ciclo (11-dic): con la sección protegida, Face ID también al anotar un día, en sus ajustes y al exportar.
    is Screen.CycleDay, Screen.CycleSettings, Screen.CycleExport -> "health.cycle"
    is Screen.Documents, is Screen.DocCompare, Screen.Insurance, Screen.LostPhone -> "files.documents"
    is Screen.Vehicle -> "garage.vehicles"
    Screen.GarageTrips -> "garage.trips"
    Screen.CarAuto -> "garage.parking"
    Screen.FinanceStats, Screen.CsvImport, Screen.Split, Screen.Receipt, Screen.Forecast, Screen.FinanceReport, Screen.BankCapture, Screen.SpendCuts, Screen.SinkingFunds, Screen.SharedSpend -> "finance.main"
    Screen.Payslip, Screen.Cert10T -> "work.main"
    // AllEdit (28-dic): los tres editores, cada proyecto abierto, las plantillas y «Mi estilo» son una sola sección al protegerla.
    Screen.AllEdit, Screen.PhotoEditor, is Screen.PhotoProject, Screen.VideoEditor, is Screen.VideoProject,
    Screen.Designs, is Screen.Design, Screen.DesignTemplates, Screen.VideoTemplates, is Screen.PhotoTemplates, Screen.DesignKit, Screen.DesignLogo -> com.allthis.ios.data.OwnNodes.ALLEDIT
    // allthis://fichar cambia los fichajes y enseña las horas: con Fichaje protegido, pide Face ID antes (nada se ficha hasta entonces).
    is Screen.Incoming -> when (s.item) {
        is com.allthis.ios.data.Incoming.Clock -> "work.clock"
        // Un evento del coche cambia el aparcamiento y los trayectos: con Aparcamiento protegido, Face ID antes.
        is com.allthis.ios.data.Incoming.Car, is com.allthis.ios.data.Incoming.Park -> "garage.parking"
        // Acciones propias (10-dic): con su sección protegida, Face ID antes de enseñar la vista previa o la respuesta.
        is com.allthis.ios.data.Incoming.Action -> com.allthis.ios.data.OwnActions.nodeOf(s.item.code)
        else -> null
    }
    else -> IosAvailability.ready.entries.firstOrNull { it.value == s }?.key
}

/**
 * Todos los nodos cuyos datos enseña una pantalla: casi siempre uno ([screenNode]). El plan «He perdido el iPhone» enseña datos de
 * Documentos (IMEI, número de serie, banco) y los contactos de la Ficha de emergencia: pide Face ID si cualquiera de los dos está
 * protegido (9-dic, revisión: antes no pedía nada).
 */
internal fun screenNodes(s: Screen): List<String> = when (s) {
    Screen.LostPhone -> listOfNotNull("files.documents", com.allthis.ios.data.NodeLock.nodeOfKind("emergency")).distinct()
    // Aparcar y trayectos automáticos enseña los dos (10-dic): pide Face ID si cualquiera está protegido.
    Screen.CarAuto -> listOf("garage.parking", "garage.trips")
    else -> listOfNotNull(screenNode(s))
}

/**
 * Lo que hace el gesto de volver (deslizar desde el borde o Esc) cuando una pantalla tiene un paso propio: una ficha abierta dentro
 * de su lista o cambios sin guardar por los que hay que preguntar. Sin esto, el gesto quitaba la pantalla entera sin avisar.
 */
internal class BackOverrides {
    internal val handlers = mutableStateListOf<() -> Unit>()
    /** El dedo está dibujando o moviendo algo dentro de la pantalla: aunque haya empezado en el borde, no es el gesto de volver. */
    internal var busy = false
}

internal val LocalBackOverrides = androidx.compose.runtime.staticCompositionLocalOf { BackOverrides() }

/** Mientras esté en pantalla (y [enabled]), el gesto de volver llama a [onBack] en lugar de cerrar la pantalla; manda la última. */
@Composable
internal fun OverrideBack(enabled: Boolean = true, onBack: () -> Unit) {
    val holder = LocalBackOverrides.current
    val current = androidx.compose.runtime.rememberUpdatedState(onBack)
    androidx.compose.runtime.DisposableEffect(holder, enabled) {
        val h: () -> Unit = { current.value() }
        if (enabled) holder.handlers.add(h)
        onDispose { holder.handlers.remove(h) }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AllThisIosApp(store: Store, start: Screen = Screen.Home, guide: Boolean = false) {
    // Bloqueo con Face ID (0.14): antes de leer nada, se vuelve a intentar leer los datos (si iOS arrancó la app en segundo plano
    // con el iPhone bloqueado no se pudieron leer) y la puerta empieza cerrada ([com.allthis.ios.data.AppLockGate]).
    val lockGate = remember {
        store.retryIfUnreadable()
        com.allthis.ios.data.AppLockGate(Biometrics.inForeground()).also { it.settle(store.data.value, store.readable) }
    }
    val data by store.data.collectOnUi()
    val problem by store.problem.collectAsState()
    // Una pila nueva empieza sin pregunta pendiente del Asistente (la memoria es del proceso y podía sobrevivir a la pila).
    // Comparar documentos: lo leído solo vive mientras su pantalla sigue abierta, aunque el bloqueo la tape.
    val stack = remember { Format.watchDay(); com.allthis.ios.ui.AssistantMemory.forget(); mutableStateListOf<Screen>(Screen.Home).apply { if (start != Screen.Home) add(start) } }
    val focus = LocalFocusManager.current
    // Abrir el Asistente hacia delante (desde el Inicio, un enlace…) empieza de cero: la pregunta de «Preguntar» solo vuelve al
    // regresar con «Volver» desde el dato que se abrió. Antes se quedaba guardada y aparecía horas después (9-dic, segunda ronda).
    val go: (Screen) -> Unit = { s ->
        focus.clearFocus(); if (s == Screen.Assistant) com.allthis.ios.ui.AssistantMemory.forget(); stack.add(s)
        recentRefOf(s, Store.now())?.let { runCatching { store.touchRecent(it) } }
    }
    var lastBack by remember { mutableStateOf(0L) }
    val back: () -> Unit = { focus.clearFocus(); if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    // Gestos: un solo paso aunque el gesto de iOS y el propio lleguen a la vez. Si la pantalla tiene su propio «volver»
    // (una ficha abierta, cambios sin guardar), lo decide ella, igual que con la flecha de arriba.
    val overrides = remember { BackOverrides() }
    val gestureBack: () -> Unit = {
        val t = Store.now()
        if (!overrides.busy && t - lastBack > 400) { lastBack = t; focus.clearFocus(); overrides.handlers.lastOrNull()?.invoke() ?: back() }
    }
    // Bloqueo con Face ID: con el bloqueo activado, solo se enseña algo si en esta sesión de primer plano hubo Face ID, también
    // cuando iOS arrancó la app en segundo plano (modo B) y luego pasa delante (0.14). Sin datos legibles se trata como activado.
    // «Volver a bloquear tras» (Ajustes): con 0 se bloquea al salir; si no, al volver tras ese tiempo fuera.
    // La bóveda y las secciones protegidas se cierran siempre al salir.
    val lockOpen by lockGate.open.collectAsState()
    val lockAsks by lockGate.foregroundEntries.collectAsState()
    val locked = lockGate.locked(data, store.readable, Biometrics.kind() != null, lockOpen)
    LaunchedEffect(data.lockOn) { lockGate.settle(store.data.value, store.readable) }
    // Asistente de permisos: una vez por iPhone, con la app delante, desbloqueada y en el Inicio (no tapa un enlace que se acaba de abrir).
    // Se vuelve a mirar también cada vez que la app pasa a activa: una app con escenas arranca en segundo plano (21-dic).
    // La respuesta de iOS llega cuando quiere: si la evaluación ya se canceló no sigue, y si sigue se vuelve a mirar todo (21-dic).
    val activations = com.allthis.ios.ui.rememberActivations()
    if (guide) LaunchedEffect(locked, lockAsks, activations) {
        val gate = com.allthis.ios.data.PermissionGuideGate
        val turn = gate.begin()
        try {
            gate.before(store.data.value, store.readable, locked, Biometrics.inForeground())?.let { gate.note(it); return@LaunchedEffect }
            val s = kotlinx.coroutines.suspendCancellableCoroutine<com.allthis.ios.data.PermSnapshot> { c ->
                com.allthis.ios.data.Permissions.snapshot { if (c.isActive) c.resumeWith(Result.success(it)) }
            }
            val h = runCatching { com.allthis.ios.data.HostEnv.info() }.getOrNull()
            val d = store.data.value
            val r = gate.after(turn, d, store.readable, lockGate.locked(d, store.readable, Biometrics.kind() != null), Biometrics.inForeground(),
                stack.size == 1 && stack.last() == Screen.Home, s, h)
            gate.note(r)
            if (r == gate.OPEN) stack.add(Screen.PermissionGuide(auto = true))
        } finally {
            gate.end(turn)
        }
    }
    var returns by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        val stopBg = Biometrics.onBackground {
            // Lo primero: iOS hace la foto del selector de apps al terminar este aviso, y aún se sabe si la bóveda estaba abierta.
            com.allthis.ios.data.SheetGuard.leave(store.data.value, store.readable, com.allthis.ios.data.Vault.unlocked.value, Biometrics.kind() != null)
            com.allthis.ios.data.Vault.lock(); com.allthis.ios.data.NodeLock.lockAll()
            lockGate.background(store.data.value, store.readable, Store.now())
        }
        val stopFg = Biometrics.onForeground {
            returns++
            Format.newDay()
            // Si iOS arrancó la app en segundo plano con el iPhone bloqueado, ahora se pueden leer los datos (10-dic).
            store.retryIfUnreadable()
            // Después de leerlos: la puerta decide con el bloqueo de verdad (nunca con los datos vacíos del arranque en segundo plano).
            lockGate.foreground(store.data.value, store.readable, Store.now())
            com.allthis.ios.data.SheetGuard.back(lockGate.locked(store.data.value, store.readable, Biometrics.kind() != null))
            // Al volver (p. ej. de Ajustes del iPhone tras dar o quitar el permiso de avisos) se pregunta otra vez a iOS.
            store.checkNotifyPermission()
            // Y se pone al día el calendario «AllThis» (lo cambiado mientras tanto, p. ej. desde un aviso).
            if (store.data.value.ownCalOn) runCatching { com.allthis.ios.data.OwnCalendarSync.run(store) }
            if (com.allthis.ios.data.Electricity.active(store.data.value)) com.allthis.ios.data.Electricity.refresh(Format.nowLocal())
        }
        onDispose { stopBg(); stopFg() }
    }
    // Copia automática (10-dic, plan 3.4): al abrir y al volver a primer plano, si toca, se hace en segundo plano. Se registra antes
    // de [AppTriggers.start] para que también reciba el aviso de «al abrir».
    androidx.compose.runtime.DisposableEffect(store) {
        val stop = com.allthis.ios.data.AppTriggers.add("copia") { s, t -> com.allthis.ios.data.AutoBackupRunner.maybeRun(s, t) }
        onDispose { stop() }
    }
    // Herramientas (10-dic, plan 3.7): descargas en segundo plano, capturas nuevas y versiones de File Finder al abrir y al volver.
    androidx.compose.runtime.DisposableEffect(store) {
        val stop = com.allthis.ios.data.ToolsHooks.install()
        onDispose { stop() }
    }
    // Reglas propias (27-dic): al abrir y al volver a la app, nunca con ella cerrada.
    androidx.compose.runtime.DisposableEffect(store) {
        val stop = com.allthis.ios.data.RuleHooks.install()
        onDispose { stop() }
    }
    // Centro de automatizaciones (10-dic): versiones nuevas de los favoritos al abrir, al volver y en segundo plano (una vez al día).
    androidx.compose.runtime.DisposableEffect(store) {
        val stop = com.allthis.ios.data.AutomationHooks.install()
        onDispose { stop() }
    }
    // La app abierta a medianoche: «hoy» cambia en lo que se está viendo. A ratos cortos: con el iPhone dormido una espera larga no avanza.
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); Format.newDay(); com.allthis.ios.data.Transcripts.check() } }
    val opened = stack.toList()
    LaunchedEffect(opened) { com.allthis.ios.data.SharedHandoff.keepOnly(Screen.CsvImport in opened, Screen.Payslip in opened, Screen.Cert10T in opened) }
    // IA local (plan 3.7): modelo elegido y «Usar la IA local».
    LaunchedEffect(data.aiModelId, data.aiEnabled) { runCatching { com.allthis.ios.data.LocalAiModel.configure(data.aiModelId, data.aiEnabled) } }
    // Base común (10-dic): al abrir, al volver a primer plano y cuando cambia Recordatorios con la app abierta se leen los buzones
    // y se avisa a los oyentes de cada zona ([com.allthis.ios.data.AppTriggers]).
    androidx.compose.runtime.DisposableEffect(store) {
        val stop = com.allthis.ios.data.AppTriggers.start(store)
        onDispose { stop() }
    }
    // «Ocultar en el selector de apps» (Ajustes › Seguridad).
    LaunchedEffect(data.hideInSwitcher) { runCatching { com.allthis.ios.data.PrivacyCover.set(data.hideInSwitcher) } }
    // Bloqueo por nodo: lo protegido y aún sin desbloquear pide Face ID al abrirse y no sale en el Inicio, el buscador, el asistente ni el resumen.
    val unlockedNodes by com.allthis.ios.data.NodeLock.unlocked.collectAsState()
    val lockedNodes = remember(data.lockedNodes, unlockedNodes) { com.allthis.ios.data.NodeLock.locked(data, unlockedNodes, Biometrics.kind() != null) }
    val visible = remember(data, lockedNodes) { com.allthis.ios.data.NodeLock.mask(data, lockedNodes) }
    // AllEdit, con su inicio, va sobre carbón (29-dic); con su sección cerrada, o la app bloqueada, se ve el tema de siempre.
    fun studioOf(s: List<Screen>) = s.lastOrNull()?.let { com.allthis.ios.data.OwnNodes.ALLEDIT in screenNodes(it) } == true && com.allthis.ios.data.OwnNodes.ALLEDIT !in lockedNodes
    val studio = !locked && studioOf(stack)
    // Device Tools (31-dic) lleva su propio fondo, que se elige en sus ajustes; el resto de la aplicación no cambia.
    fun tvOf(s: List<Screen>) = s.lastOrNull()?.let { it == Screen.DeviceTools && screenNodes(it).none { n -> n in lockedNodes } } == true
    val tv = !locked && tvOf(stack)
    val tvBackdrop = com.allthis.ios.ui.TvBackdrop.of(data.tvBackdrop); com.allthis.ios.ui.TvLook.backdrop = tvBackdrop
    val chosenTheme = com.allthis.core.designsystem.theme.ThemeTints.apply(com.allthis.ios.ui.IosThemes.byKey(data.themeKey), data.themeTints)
    ThemeState.current = if (studio) remember(chosenTheme) { com.allthis.ios.ui.StudioTheme.of(chosenTheme) } else if (tv && tvBackdrop == com.allthis.ios.ui.TvBackdrop.White) remember(chosenTheme) { com.allthis.ios.ui.TvLook.paper(chosenTheme) } else chosenTheme
    ApplySystemBars(if (tv) com.allthis.ios.ui.TvLook.darkTop else ThemeState.current.isDark)
    // Avisos: con cada cambio de datos se calcula el plan y se reprograma solo si ha cambiado algún aviso ([ReminderSync]).
    // Antes dependía de una lista de campos a mano y faltaban algunos (la fecha de la última copia, entre otros).
    val reminderSync = remember { com.allthis.ios.data.ReminderSync() }
    // Precio de la luz: al descargarse precios nuevos cambia el aviso de la hora más barata (por eso cuenta [lightVersion]).
    val light by com.allthis.ios.data.Electricity.status.collectAsState()
    // Desde el 10-dic con el cupo real de iOS (64 menos los avisos de otras apps), el aviso de seguridad y las alarmas ([ReminderTick]).
    LaunchedEffect(data, light.version) {
        runCatching { store.tickReminders(Format.nowLocal(), reminderSync) }
    }
    // Avisos fiables (plan 3.2 b y c): al volver a primer plano se recalcula (lo pasado sale, entra lo siguiente) y se vuelven a
    // registrar los botones de los avisos (en LiveContainer otras apps invitadas comparten el registro); al cambiar la hora o la zona
    // horaria, se reprograma todo.
    androidx.compose.runtime.DisposableEffect(store, reminderSync) {
        val stopHook = com.allthis.ios.data.AppTriggers.add("avisos") { s, t ->
            if (t == com.allthis.ios.data.AppTrigger.FOREGROUND) {
                runCatching { com.allthis.ios.data.Notifier.refreshCategories() }
                s.tickReminders(Format.nowLocal(), reminderSync)
            }
        }
        val stopTime = runCatching {
            com.allthis.ios.data.Notifier.onTimeChange {
                com.allthis.ios.data.TechLog.event("avisos", "cambio-hora")
                runCatching { store.tickReminders(Format.nowLocal(), reminderSync, force = true) }
            }
        }.getOrDefault({})
        onDispose { stopHook(); stopTime() }
    }
    // Mantenimiento por km (hueco 15): al cambiar repostajes, trayectos, km o mantenimientos, aviso único a menos de 500 km. También al
    // activar los avisos: con ellos apagados no se apunta nada (revisión del 10-dic).
    LaunchedEffect(data.records, data.maintenance, data.remindersOn) { runCatching { store.checkKmDue() } }
    // Se descargan al abrir la app (y al volver a ella) si la persona lo activó; como mucho una vez por día y fecha ([Electricity.refresh]).
    val lightActive = com.allthis.ios.data.Electricity.active(data)
    LaunchedEffect(lightActive) { if (lightActive) com.allthis.ios.data.Electricity.refresh(Format.nowLocal()) }
    // Deshacer (9-dic): agitar el iPhone deshace lo último de esta sesión, si su sección no está protegida y cerrada.
    // Lo de antes de abrir esta ventana no cuenta (ni los agitados ni la barra de deshacer).
    val shakeBase = remember { com.allthis.ios.data.UndoCenter.reset(); com.allthis.ios.data.ShakeBridge.shakes.value }
    val shakes by com.allthis.ios.data.ShakeBridge.shakes.collectAsState()
    LaunchedEffect(shakes) { if (shakes > shakeBase && !locked) store.undoLast(lockedNodes) }
    val undo by com.allthis.ios.data.UndoCenter.notice.collectAsState()
    // Permiso de avisos de iOS: al abrir la app y al volver del segundo plano. Si acaba de dejar avisar, se programa todo otra vez
    // (lo que se programó sin permiso, iOS lo rechazó).
    val notifyPermission by store.notifyPermission.collectAsState()
    LaunchedEffect(Unit) { store.retryIfUnreadable(); store.checkNotifyPermission() }
    // Un recorte copiado hace más de un día no se queda guardado.
    LaunchedEffect(Unit) { com.allthis.ios.data.CutClip.look() }
    LaunchedEffect(returns) { com.allthis.ios.data.OldFiles.keepTrying() }
    LaunchedEffect(notifyPermission) {
        val p = notifyPermission ?: return@LaunchedEffect
        if (reminderSync.permission(p.allowed)) runCatching { store.tickReminders(Format.nowLocal(), reminderSync, force = true) }
    }
    // Presupuestos: al cruzar el 50, 80 o 100 % del mes se guarda el aviso (y ReminderPlan lo lanza enseguida).
    LaunchedEffect(data.movements, data.records) {
        val t = Format.today()
        runCatching { store.checkBudgets(t.year, t.month.ordinal + 1) }
        // Finanzas (9-dic): recibos que faltan y «vas camino de pasarte», una sola vez cada uno (con Finanzas encendido).
        if (com.allthis.core.common.modules.ModuleIds.FINANCES !in store.data.value.disabledModules) runCatching { store.checkFinanceNotices(t) }
    }
    // File Finder: versiones nuevas de los favoritos al abrir la app (solo si la persona lo activó; como mucho cada 6 h).
    LaunchedEffect(Unit) { runCatching { com.allthis.ios.data.FinderUpdates.check(store) } }
    // Versiones de AllThis (15-dic): solo en la app de verdad ([guide]), nunca en las pruebas de pantalla.
    if (guide) LaunchedEffect(Unit) { runCatching { com.allthis.ios.data.AppUpdates.check(store) } }
    // Calendario «AllThis» en el Calendario de Apple: se pone al día al abrir la app (solo si la persona lo activó).
    LaunchedEffect(Unit) { if (store.data.value.ownCalOn) runCatching { com.allthis.ios.data.OwnCalendarSync.run(store) } }
    // Enlaces allthis:// (Atajos, otras apps): se abre la vista previa; nada se guarda sin confirmar.
    val incoming by com.allthis.ios.data.IncomingLinks.pending.collectAsState()
    LaunchedEffect(incoming) {
        incoming?.let {
            // Herramientas (10-dic, plan 3.7): allthis://versiones comprueba ya los favoritos de File Finder (sin esperar las 6 h).
            if (it is com.allthis.ios.data.Incoming.Open && it.target == com.allthis.ios.data.IncomingLinks.OPEN_VERSIONS) {
                com.allthis.ios.data.ToolsHooks.checkVersionsNow(store)
            }
            // allthis://capturas?nuevas=1: mira ya si hay capturas nuevas (si está activado y hay permiso).
            if (it is com.allthis.ios.data.Incoming.Open && it.target == com.allthis.ios.data.ShotInbox.NODE && it.query == "nuevas") {
                runCatching { com.allthis.ios.data.ShotInbox.check(store, locked = com.allthis.ios.data.ShotInbox.NODE in lockedNodes) }
            }
            val s = IosAvailability.screenFor(it)
            // allthis://hoy vacía la pila, como la pestaña «Inicio» (no se apila otro Inicio encima).
            if (s == Screen.Home) { focus.clearFocus(); stack.removeRange(1, stack.size) } else go(s)
            com.allthis.ios.data.IncomingLinks.consume()
        }
    }
    // Pantalla privada (10-dic, plan 3.6): tapa opaca mientras se graba o se duplica la pantalla.
    LaunchedEffect(data.privateScreen) { runCatching { com.allthis.ios.data.ScreenGuard.set(data.privateScreen) } }
    // Widget de Scriptable: se pone al día al abrir, al volver y al salir (solo si se activó y hay carpeta; si no cambia, no se escribe).
    androidx.compose.runtime.DisposableEffect(store) {
        runCatching { com.allthis.ios.data.WidgetFeed.refresh(store) }
        val stopHook = com.allthis.ios.data.AppTriggers.add("widget") { s, t ->
            if (t == com.allthis.ios.data.AppTrigger.OPEN || t == com.allthis.ios.data.AppTrigger.FOREGROUND) com.allthis.ios.data.WidgetFeed.refresh(s)
        }
        val stopBg = Biometrics.onBackground { runCatching { com.allthis.ios.data.WidgetFeed.refresh(store) } }
        onDispose { stopHook(); stopBg() }
    }
    val comparing = stack.any { it is Screen.DocCompare }; LaunchedEffect(comparing) { if (!comparing) com.allthis.ios.data.DocCompare.close() }
    // Gesto de iPhone: deslizar desde el borde izquierdo para volver (lo da iOS; en el ordenador, la tecla Esc).
    BackHandler(enabled = stack.size > 1 || overrides.handlers.isNotEmpty(), onBack = gestureBack)

    // Apariencia y movimiento (Ajustes): las cápsulas, tarjetas y botones del sistema de diseño los leen.
    val visual = com.allthis.core.designsystem.theme.VisualPrefs(data.animationsOn, data.bubblesOn, data.hapticsOn, data.showSeconds)
    // Nodos protegidos y cerrados que enseña una pantalla (también el registro de un «Hecho hoy» por enlace, 9-dic, 2.ª ronda).
    val guardedOf: (Screen) -> List<String> = { top ->
        val doneNode = ((top as? Screen.Incoming)?.item as? com.allthis.ios.data.Incoming.Done)?.let { com.allthis.ios.data.DoneLinks.nodeOf(data, it.recordId) }
        (screenNodes(top) + listOfNotNull(doneNode)).distinct().filter { it in lockedNodes }
    }
    // Teclado abierto: la barra de pestañas se oculta (plan 3.6).
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    // Temas de cristal (17-dic): el fondo, las tarjetas, la cápsula y la barra los leen. El logo no depende del tema.
    val glass = if (studio || tv) null else com.allthis.ios.ui.GlassThemes.spec(data.themeKey)
    val finish = if (studio || tv) com.allthis.ios.ui.Finish.PLAIN else com.allthis.ios.ui.FinishThemes.of(chosenTheme)
    val bottom = remember { com.allthis.ios.ui.BottomNotice() }
    val cardDecor = remember(glass) { glass?.let { com.allthis.ios.ui.cardDecorOf(it) } }
    androidx.compose.runtime.CompositionLocalProvider(
        LocalBackOverrides provides overrides,
        com.allthis.ios.ui.LocalGlass provides glass,
        com.allthis.ios.ui.LocalFinish provides finish,
        com.allthis.ios.ui.LocalBottomNotice provides bottom,
        com.allthis.ios.ui.LocalLogo provides com.allthis.ios.data.AppLogo.normalized(data.logo),
    ) { AllThisTheme(visualPrefs = visual) { androidx.compose.runtime.CompositionLocalProvider(com.allthis.core.designsystem.component.LocalCardDecor provides (cardDecor ?: com.allthis.ios.ui.finishCards())) {
        val theme = ThemeState.current
        val layout = theme.layout
        // Barra de pestañas del tema (plan 3.6): en la raíz de cada pestaña, fuera de las pantallas para que no se mueva al cambiar.
        val barOn: (Screen) -> Boolean = { top -> com.allthis.ios.data.TabNav.barVisible(layout, top, imeOpen, guardedOf(top).isNotEmpty(), locked) }
        val showBar = stack.isNotEmpty() && barOn(stack.last())
        Box(
            Modifier.fillMaxSize()
                .then(if (tv) Modifier.background(com.allthis.ios.ui.TvLook.sky) else glass?.let { Modifier.glassBackground(it) } ?: if (finish == com.allthis.ios.ui.Finish.CLEAR) Modifier.clearBackground(theme) else Modifier.background(Brush.verticalGradient(listOf(theme.background, theme.backgroundAlt))))
                // Tocar fuera de un campo cierra el teclado (el numérico de iPhone no tiene tecla para cerrarlo).
                .pointerInput(Unit) { detectTapGestures { focus.clearFocus() } }
                // Deslizar desde el borde izquierdo para volver (también si iOS no entrega su propio gesto).
                // Se mide desde donde se apoya el dedo y solo se observa (no se roba el toque a lo de debajo).
                .pointerInput(Unit) {
                    val edge = 30.dp.toPx()
                    val swipe = 80.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (down.position.x > edge) return@awaitEachGesture
                        var dx = 0f
                        var dy = 0f
                        // Si en algún momento el dedo fue de la pantalla, ya no es el gesto de volver, aunque la pantalla lo haya soltado.
                        var taken = false
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                            if (overrides.busy) taken = true
                            dx = change.position.x - down.position.x
                            dy = change.position.y - down.position.y
                            if (!change.pressed) {
                                if (!taken && dx > swipe && dx > 2 * abs(dy)) gestureBack()
                                break
                            }
                        }
                    }
                }
                .windowInsetsPadding(com.allthis.ios.ui.safeArea().only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
        ) {
            // El bloqueo va dentro: si no, al bloquearse la app se perdería lo que estaba a medio escribir en las pantallas de debajo.
            com.allthis.ios.ui.KeepScroll(stack.mapIndexed { i, s -> com.allthis.ios.ui.screenKey(i + 1, s) }) { keep ->
            if (locked) LockScreen(Biometrics.kind() ?: "el código", askKey = lockAsks, canAsk = { lockGate.inForeground },
                onFail = { store.countFailedUnlock() }) { lockGate.authenticated() } else
            AnimatedContent(
                targetState = stack.toList(),
                transitionSpec = {
                    // Sin animaciones: se cambia de pantalla sin deslizar.
                    if (!visual.animationsEnabled) return@AnimatedContent androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
                    // Al entrar en AllEdit o salir cambia todo el aspecto: la pantalla que se va no se queda a la vista con los colores de la otra.
                    if (studioOf(initialState) != studioOf(targetState) || tvOf(initialState) != tvOf(targetState)) return@AnimatedContent fadeIn(tween(200)) togetherWith fadeOut(androidx.compose.animation.core.snap())
                    // Cambio de pestaña: fundido, como Android (se deduce de las dos pilas, sin marcas aparte).
                    if (com.allthis.ios.data.TabNav.isTabSwitch(layout, initialState, targetState)) return@AnimatedContent fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                    val forward = targetState.size >= initialState.size
                    val spec = tween<IntOffset>(320, easing = FastOutSlowInEasing)
                    if (forward) (slideInHorizontally(spec) { it } + fadeIn(tween(200))) togetherWith (slideOutHorizontally(spec) { -it / 4 } + fadeOut(tween(200)))
                    else (slideInHorizontally(spec) { -it / 4 } + fadeIn(tween(200))) togetherWith (slideOutHorizontally(spec) { it } + fadeOut(tween(200)))
                },
                contentKey = { com.allthis.ios.ui.screenKey(it.size, it.last()) },
                label = "pantallas",
            ) { st ->
                // El margen de la barra se calcula con la pantalla de esta pila ([st]), no con la de arriba: así no salta al animar.
                val barHere = barOn(st.last())
                // Con su sección cerrada se cambia de clave: la pantalla guarda lo que tenía a medio escribir y lo recupera al abrirla.
                val guardedAll = guardedOf(st.last())
                val guarded = guardedAll.firstOrNull()
                keep(com.allthis.ios.ui.screenKey(st.size, st.last()).let { if (guarded == null) it else "bloqueo:$it" }) {
                var low by remember { mutableStateOf(false) }
                val lowLimit = with(androidx.compose.ui.platform.LocalDensity.current) { 400.dp.toPx() }
                CompositionLocalProvider(com.allthis.core.designsystem.component.LocalLowScreen provides low) {
                // Device Tools llega hasta abajo: su barra pinta también el hueco del indicador de inicio.
                Box(Modifier.fillMaxSize().then(if (tvOf(st)) Modifier else Modifier.windowInsetsPadding(com.allthis.ios.ui.safeArea().only(WindowInsetsSides.Bottom)))
                    .onSizeChanged { low = it.height < lowLimit }
                    .padding(bottom = if (barHere) com.allthis.ios.ui.tabBarHeight(layout) else 0.dp)) {
                    val top = st.last()
                    // «Hecho hoy» por enlace (9-dic, 2.ª ronda): si el registro es de una sección protegida, también pide Face ID antes.
                    // Un solo Face ID abre todos los nodos protegidos de la pantalla.
                    if (guarded != null) com.allthis.ios.ui.NodeLockScreen(guarded, Biometrics.kind() ?: "el código", back, also = guardedAll.drop(1), onFail = { store.countFailedUnlock() }) else
                    when (val s = top) {
                        Screen.Home -> HomeScreen(visible, go, store::toggleTask, lockedNodes, onDemo = { store.addDemo() }, onClearRecent = { store.clearRecent() },
                            onUnlock = {
                                // Como la tarjeta de Android: un solo Face ID abre lo protegido durante esta sesión.
                                val toOpen = lockedNodes
                                Biometrics.authenticate("Mostrar contenido protegido") { ok -> if (ok) toOpen.forEach(com.allthis.ios.data.NodeLock::unlock) }
                            },
                            // Con los datos completos: los filtrados no tienen los contactos de una Ficha de emergencia bloqueada.
                            lostPhoneWarn = com.allthis.ios.data.LostPhonePlan.shouldWarn(data, com.allthis.ios.data.Store.now()))
                        Screen.QuickAdd -> com.allthis.ios.ui.QuickAddScreen(data, go, back)
                        Screen.AllAreas -> com.allthis.ios.ui.AllAreasScreen(data, go, back, store::setSpacesColumns)
                        Screen.HomeStats -> com.allthis.ios.ui.HomeStatsScreen(visible, lockedNodes, go, back)
                        is Screen.Area -> AreaScreen(s.id, data, store, go, back)
                        is Screen.Node -> NodeInfoScreen(s.id, back)
                        Screen.Notes -> NotesScreen(data.notes, onOpen = { go(Screen.NoteEdit(it)) }, onPin = store::togglePin, onBack = back, onFav = store::toggleNoteFav, store = store)
                        Screen.Pages -> com.allthis.ios.ui.PagesScreen(visible, store, go, back)
                        is Screen.PageEdit -> com.allthis.ios.ui.PageEditScreen(s.id, visible, store, go, back)
                        is Screen.NoteEdit -> {
                            // Una nota nueva tiene su id desde el principio: si se guarda al bloquearse, al volver sigue siendo la misma y no se crea otra.
                            val id = s.id ?: androidx.compose.runtime.saveable.rememberSaveable { com.allthis.ios.data.Store.newId() }
                            val note = data.notes.firstOrNull { it.id == id }
                            val isNew = remember { s.id == null && note == null }
                            NoteEditScreen(
                            note = note,
                            isNew = isNew,
                            onSave = { _, title, body, meta -> store.saveNote(id, title, body, meta) },
                            onDelete = { store.deleteNote(id); back() },
                            onBack = back,
                            footer = { com.allthis.ios.ui.RelatedCard(com.allthis.ios.data.Relations.Ref(com.allthis.ios.data.DataSearch.Target.NOTE, it.id), visible, store, go) },
                            )
                        }
                        Screen.Tasks -> TasksScreen(data, store, { go(Screen.TaskEdit(it)) }, back) { go(Screen.WeekReview) }
                        Screen.WeekReview -> com.allthis.ios.ui.WeekReviewScreen(visible, store, go, back)
                        is Screen.TaskEdit -> TaskEditScreen(data.tasks.firstOrNull { it.id == s.id }, data, store, back, visible, go)
                        is Screen.CountdownEdit -> com.allthis.ios.ui.IfStillExists(s.id, data.events.firstOrNull { it.id == s.id }, back) { CountdownEditScreen(it, data, store, back) }
                        is Screen.EntryEdit -> com.allthis.ios.ui.IfStillExists(s.id, data.calendar.firstOrNull { it.id == s.id }, back) { EntryEditScreen(it, s.date, data, store, back) }
                        Screen.Journal -> com.allthis.ios.ui.JournalScreen(data, go, back)
                        Screen.Finance -> FinanceScreen(data.movements, store::addMovement, store::deleteMovement, back,
                            links = listOf("Suscripciones y presupuestos" to { go(Screen.Records("finance.subscriptions")) }, "Dinero prestado" to { go(Screen.Records("finance.lent")) },
                                "Estadísticas" to { go(Screen.FinanceStats) }, "Previsión" to { go(Screen.Forecast) }, "Informe y exportar" to { go(Screen.FinanceReport) }, "Préstamos e hipotecas" to { go(Screen.Records("finance.subscriptions", 2)) },
                                "Gastos compartidos" to { go(Screen.Split) }, "Importar extracto" to { go(Screen.CsvImport) },
                                "Tique a gasto (foto o PDF)" to { go(Screen.Receipt) }, "Gasto al pagar (Atajos)" to { go(Screen.Shortcuts) },
                                "Captura automática de gastos" to { go(Screen.BankCapture) }, "Dónde puedes recortar" to { go(Screen.SpendCuts) },
                                "Huchas y recibos anuales" to { go(Screen.SinkingFunds) }, "A medias y Bizum" to { go(Screen.SharedSpend) }),
                            onUpdate = store::updateMovement,
                            expenseCats = data.expenseCategories(), incomeCats = data.incomeCategories(),
                            onAddRefund = { c, cat, n, d -> store.addRefund(c, cat, n, d) },
                            onNewCategory = { n, inc -> store.addUserCategory(n, inc) },
                            onLearn = { mer, cat -> store.learnCategory(mer, cat) },
                            held = data.heldMovements, onKeepHeld = { store.keepHeldMovement(it) }, onDeleteHeld = { store.deleteHeldMovement(it) },
                            onAddTransfer = { c, n, d -> store.addTransfer(c, n, d) },
                            rowFlags = { y, m -> com.allthis.ios.ui.flagsByMovement(data, y, m) },
                            monthCards = { y, m ->
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    com.allthis.ios.ui.FinanceFlagsCard(data, store, y, m) { go(Screen.Forecast) }
                                    com.allthis.ios.ui.BizumProposalsCard(data, store)
                                    com.allthis.ios.ui.BudgetCards(data, y, m) { go(Screen.Records("finance.subscriptions", 1)) }
                                    com.allthis.ios.ui.BankInfoCard(onCsv = { go(Screen.CsvImport) }, onCapture = { go(Screen.BankCapture) })
                                }
                            })
                        Screen.FinanceStats -> com.allthis.ios.ui.FinanceStatsScreen(data, back)
                        Screen.CsvImport -> com.allthis.ios.ui.CsvImportScreen(data, store, back)
                        Screen.Split -> com.allthis.ios.ui.SplitScreen(data, store, back)
                        Screen.Forecast -> com.allthis.ios.ui.ForecastScreen(data, store, back)
                        Screen.FinanceReport -> com.allthis.ios.ui.FinanceReportScreen(data, store, back)
                        Screen.BankCapture -> com.allthis.ios.ui.BankCaptureScreen(store, back) { go(Screen.SpendCuts) }
                        Screen.SpendCuts -> com.allthis.ios.ui.SpendCutsScreen(visible, back)
                        Screen.SinkingFunds -> com.allthis.ios.ui.SinkingFundsScreen(data, store, back)
                        Screen.SharedSpend -> com.allthis.ios.ui.SharedSpendScreen(data, store, back)
                        Screen.Work -> com.allthis.ios.ui.WorkScreen(data, store, back, go)
                        Screen.Garage -> com.allthis.ios.ui.GarageScreen(data, store, back, go)
                        is Screen.Vehicle -> com.allthis.ios.ui.VehicleScreen(s.id, data, store, back, s.tab)
                        Screen.GarageTrips -> com.allthis.ios.ui.GarageTripsScreen(data, store, back, go)
                        Screen.CarAuto -> com.allthis.ios.ui.CarAutoScreen(store, back, go)
                        Screen.Countdown -> CountdownsScreen(data, store, { go(Screen.CountdownEdit(it)) }, back, familyLocked = "family.people" in lockedNodes,
                            onOpenTask = { go(Screen.TaskEdit(it)) }, tasksLocked = "agenda.reminders" in lockedNodes)
                        Screen.Shopping -> com.allthis.ios.ui.ShoppingListScreen(data, store, back, store::deleteShopping)
                        Screen.Calendar -> CalendarScreen(visible, store, go, back)
                        Screen.Clock -> com.allthis.ios.ui.ClockScreen(data, store, back)
                        Screen.Timers -> com.allthis.ios.ui.TimersScreen(data, store, back)
                        // Revisión del garaje (8-dic): calculadora de trayecto y de carga completa (`ui/CarCalc.kt`).
                        Screen.TripCalc -> com.allthis.ios.ui.CarCalcScreen(visible, back)
                        Screen.Calc -> com.allthis.ios.ui.CalcScreen(data, store, back)
                        Screen.Daily -> com.allthis.ios.ui.DailyScreen(visible, store, back)
                        Screen.Fuel -> com.allthis.ios.ui.FuelScreen(data, store, back)
                        Screen.Chargers -> com.allthis.ios.ui.ChargersScreen(data, store, back)
                        Screen.Finder -> com.allthis.ios.ui.FinderScreen(data, store, back)
                        Screen.Iptv -> com.allthis.ios.ui.IptvScreen(data, store, back)
                        Screen.QrGen -> com.allthis.ios.ui.QrGenScreen(store, back)
                        Screen.Translate -> com.allthis.ios.ui.TranslateScreen(back, data, store)
                        Screen.Assistant -> com.allthis.ios.ui.AssistantScreen(visible, store, back, go)
                        Screen.CyberLab -> com.allthis.ios.ui.CyberLabScreen(store, back)
                        Screen.CleanThis -> com.allthis.ios.ui.CleanThisScreen(data, store, back)
                        Screen.DeviceTools -> com.allthis.ios.ui.DeviceToolsScreen(store, back)
                        Screen.Receipt -> com.allthis.ios.ui.ReceiptScreen(data, store, back)
                        Screen.Payslip -> com.allthis.ios.ui.PayslipScreen(data, store, back)
                        Screen.Cert10T -> com.allthis.ios.ui.Cert10TScreen(data, store, back)
                        Screen.Shortcuts -> com.allthis.ios.ui.ShortcutsScreen(back, store)
                        is Screen.Incoming -> com.allthis.ios.ui.IncomingScreen(s.item, data, store, go, back)
                        is Screen.DocCompare -> com.allthis.ios.ui.DocCompareScreen(data.docs, store, s.docId, back)
                        is Screen.Documents -> com.allthis.ios.ui.DocumentsScreen(data, store, go, back, s.openId, related = visible)
                        Screen.Vault -> com.allthis.ios.ui.VaultScreen(data, store, back)
                        Screen.Insurance -> com.allthis.ios.ui.InsuranceScreen(visible, go, back)
                        Screen.LostPhone -> com.allthis.ios.ui.LostPhoneScreen(data, store, back)
                        Screen.Search -> com.allthis.ios.ui.SearchScreen(visible, go, back, store, lockedNodes)
                        Screen.Screenshots -> com.allthis.ios.ui.ScreenshotsScreen(data, store, back)
                        Screen.QrRead -> com.allthis.ios.ui.QrReadScreen(data, store, back)
                        Screen.Recorder -> com.allthis.ios.ui.RecorderScreen(data, store, back)
                        Screen.Scanner -> com.allthis.ios.ui.ScannerScreen(data, store, back)
                        Screen.PdfTools -> com.allthis.ios.ui.PdfToolsScreen(data, store, back)
                        Screen.Places -> com.allthis.ios.ui.PlacesScreen(data, store, back)
                        is Screen.Records -> com.allthis.ios.data.RecordSpecs.byNode[s.nodeId]?.let { node ->
                            RecordsScreen(node, data.records, s.tab,
                                onTab = { t -> stack[stack.lastIndex] = s.copy(tab = t) },
                                onOpen = { k, id -> go(Screen.RecordEdit(k, id)) },
                                onAction = store::recAction, onBack = back, onQuickSave = { store.saveRec(it) },
                                board = com.allthis.ios.ui.BoardHooks({ com.allthis.ios.data.RecordBoard.view(data.recordViews, it) }, store::setRecordView) { id, to -> store.moveRec(id, to) },
                                cardExtra = { r -> if (r.kind == com.allthis.ios.data.HabitWeek.KIND) com.allthis.ios.ui.HabitWeekStrip(r, com.allthis.ios.data.Format.today()) { day -> store.toggleHabitDay(r.id, day) } },
                                // 11-dic: el resumen del ciclo con la duración típica (el mismo que la pantalla nueva).
                                summaryOf = { spec, l, t -> if (spec.kind == "period") com.allthis.ios.data.Cycle.summary(l, t, data.cycleTypical, data.cyclePeriodTypical) else spec.summary(l, t) },
                                header = { k ->
                                    com.allthis.ios.ui.RecHeader(k, data, store)
                                    if (k == "cycleday") com.allthis.ios.ui.CycleCalendarCard(data.records, data.cycleTypical, data.cyclePeriodTypical,
                                        !com.allthis.ios.data.CyclePregnancy.active(data.cyclePregnancyLmp, com.allthis.ios.data.Format.today())) { day, id -> go(Screen.RecordEdit("cycleday", id, day)) }
                                    if (k == "debt") com.allthis.core.designsystem.component.SubtleButton("Gastos compartidos (quién paga a quién) ›", { go(Screen.Split) })
                                    if (k == "shift" || k == "payslip") com.allthis.core.designsystem.component.SubtleButton("Calendario laboral e informe ›", { go(Screen.Work) })
                                    if (k == "payslip") com.allthis.core.designsystem.component.SubtleButton("Leer una nómina (PDF o foto) ›", { go(Screen.Payslip) }, Modifier.testTag("leer-nomina"))
                                    if (k == "payslip" || k == com.allthis.ios.data.Cert10TLogic.KIND) com.allthis.core.designsystem.component.SubtleButton("Certificado 10-T y cuadre con las nóminas ›", { go(Screen.Cert10T) }, Modifier.testTag("ir-10t"))
                                    if (k == "inbox") com.allthis.ios.ui.InboxCaptureCard(store, go)
                                    if (k == "subscription") com.allthis.ios.ui.SubSuggestionsCard(data, store)
                                    if (k == "loan") com.allthis.ios.ui.PayoffCard(data)
                                    if (k == "vehicle" || k == "refuel" || k == com.allthis.ios.data.Fines.KIND) com.allthis.core.designsystem.component.SubtleButton("Mi garaje: fichas, mantenimiento y consumo ›", { go(Screen.Garage) })
                                    if (k == "drive") com.allthis.core.designsystem.component.SubtleButton("Resumen del mes, coste por km y CSV ›", { go(Screen.GarageTrips) }, Modifier.testTag("ir-resumen-trayectos"))
                                    // En Aparcamiento, solo sin coche aparcado (con él, la tarjeta del coche y el mapa van primero; se llega también desde Trayectos).
                                    if (k == "drive" || (k == "parking" && com.allthis.ios.data.ParkingMeter.current(data.records) == null)) com.allthis.core.designsystem.component.SubtleButton("Aparcar y trayectos automáticos (Atajos) ›", { go(Screen.CarAuto) }, Modifier.testTag("ir-coche-automatico"))
                                })
                        }
                        Screen.Family -> com.allthis.ios.ui.FamilyScreen(data, store, go, back)
                        is Screen.MemberEdit -> com.allthis.ios.ui.IfStillExists(s.id, data.records.firstOrNull { it.id == s.id && it.kind == com.allthis.ios.data.Family.KIND }, back) { com.allthis.ios.ui.MemberEditScreen(it, data, store, go, back) }
                        is Screen.FamilyEventEdit -> com.allthis.ios.ui.IfStillExists(s.id, data.events.firstOrNull { it.id == s.id }, back) { com.allthis.ios.ui.FamilyEventEditScreen(it, s.memberId, data, store, go, back) }
                        // Una persona de Familia (desde el buscador o la lista) se edita en su ficha, que pone al día su cumpleaños.
                        is Screen.RecordEdit -> if (s.kind == com.allthis.ios.data.Family.KIND) com.allthis.ios.ui.IfStillExists(s.id, data.records.firstOrNull { it.id == s.id }, back) { com.allthis.ios.ui.MemberEditScreen(it, data, store, go, back) }
                        // Un 10-T (desde su lista, el buscador o «Recientes») se abre en su pantalla: «Añadir» lleva al lector y uno guardado a su
                        // cuadre. En el editor genérico se creaba sin año ni importes y la nota se perdía al guardar desde el 10-T.
                        else if (s.kind == com.allthis.ios.data.Cert10TLogic.KIND) com.allthis.ios.ui.Cert10TScreen(data, store, back, openId = s.id)
                        else com.allthis.ios.data.RecordSpecs.kind(s.kind)?.let { base ->
                            // Presupuestos y suscripciones ofrecen también las categorías propias (como Android).
                            // Como las notas: una ficha nueva tiene su id desde el principio, y si se guarda al bloquearse no se crea otra al volver.
                            val id = s.id ?: androidx.compose.runtime.saveable.rememberSaveable { com.allthis.ios.data.Store.newId() }
                            val spec = com.allthis.ios.data.FinanceSpecs.adapt(base, data, data.records.firstOrNull { it.id == id })
                            // Si ya se guardó alguna vez y se borra en otra pantalla, tampoco se crea otra vez.
                            var stored by com.allthis.ios.ui.rememberField(s.id != null)
                            com.allthis.ios.ui.IfStillExists(if (stored) id else null, data.records.firstOrNull { it.id == id }, back) { rec -> RecordEditScreen(spec, rec,
                                onSave = { stored = true; store.saveRec(if (it.id.isBlank()) it.copy(id = id, createdAt = com.allthis.ios.data.Store.now()) else it) }, onDelete = { store.deleteRec(id); back() },
                                onToggleDone = { store.toggleRecDone(id) }, onBack = back,
                                extra = {
                                    com.allthis.ios.ui.RecExtras(it, store, go); com.allthis.ios.ui.DoneShortcutCard(it) { go(Screen.Shortcuts) }
                                }, initialDate = s.date,
                                // Relacionado, al final: con los datos ya sin las secciones protegidas.
                                footer = {
                                    if (it.kind !in com.allthis.ios.data.DataSearch.notSearchable)
                                        com.allthis.ios.ui.RelatedCard(com.allthis.ios.data.Relations.Ref(com.allthis.ios.data.DataSearch.Target.REC, it.id), visible, store, go)
                                }) }
                        }
                        Screen.Settings -> SettingsScreen(data, store, back, go)
                        Screen.CustomizeHome -> com.allthis.ios.ui.CustomizeHomeScreen(data, store, back)
                        Screen.Modules -> com.allthis.ios.ui.ModulesScreen(data, store, back)
                        Screen.Diagnostics -> com.allthis.ios.ui.DiagnosticsScreen(data, back, store)
                        Screen.Trash -> com.allthis.ios.ui.TrashScreen(visible, data, store, lockedNodes, back)
                        Screen.SafetyCheck -> com.allthis.ios.ui.SafetyCheckScreen(data, store, go, back)
                        Screen.Electricity -> com.allthis.ios.ui.ElectricityScreen(data, store, back)
                        Screen.Nearby -> com.allthis.ios.ui.NearbyScreen(back) { go(Screen.BatPrototype) }
                        Screen.BatPrototype -> com.allthis.ios.ui.BatPrototypeScreen(back)
                        is Screen.PhotoActions -> com.allthis.ios.ui.PhotoActionsScreen(store, back, s.sharedPath)
                        Screen.PriceCompare -> com.allthis.ios.ui.PriceCompareScreen(store, go, back)
                        Screen.AllEdit -> com.allthis.ios.ui.AllEditScreen(go, back)
                        Screen.PhotoEditor -> com.allthis.ios.ui.PhotoEditorHomeScreen({ go(Screen.PhotoProject(it)) }, back)
                        is Screen.PhotoProject -> com.allthis.ios.ui.PhotoEditorScreen(s.id, { go(Screen.PhotoTemplates(s.id)) }, back)
                        Screen.VideoEditor -> com.allthis.ios.ui.VideoEditorHomeScreen({ go(Screen.VideoProject(it)) }, back) { go(Screen.VideoTemplates) }
                        Screen.VideoTemplates -> com.allthis.ios.ui.VideoTemplatesScreen({ go(Screen.VideoProject(it)) }, back)
                        is Screen.VideoProject -> com.allthis.ios.ui.VideoEditorScreen(s.id, back)
                        Screen.Designs -> com.allthis.ios.ui.DesignHomeScreen({ go(Screen.Design(it)) }, { go(Screen.DesignTemplates) }, { go(Screen.DesignKit) }, { go(Screen.DesignLogo) }, back)
                        Screen.DesignLogo -> com.allthis.ios.ui.DesignLogoScreen({ go(Screen.Design(it)) }, back)
                        Screen.DesignKit -> com.allthis.ios.ui.DesignKitScreen(back)
                        Screen.DesignTemplates -> com.allthis.ios.ui.DesignTemplatesScreen({ go(Screen.Design(it)) }, back, logo = { go(Screen.DesignLogo) }, video = if (com.allthis.ios.data.VideoEngine.paints) ({ go(Screen.VideoTemplates) }) else null)
                        is Screen.PhotoTemplates -> com.allthis.ios.ui.DesignTemplatesScreen({ go(Screen.Design(it)) }, back, s.photo)
                        is Screen.Design -> com.allthis.ios.ui.DesignEditorScreen(s.id, { go(Screen.Design(it)) }, { if (stack.lastOrNull() == s) { focus.clearFocus(); stack[stack.lastIndex] = Screen.Design(it) } }, back)
                        Screen.AutoBackup -> com.allthis.ios.ui.AutoBackupScreen(data, store, back)
                        Screen.Received -> com.allthis.ios.ui.ReceivedListScreen(data, store, go, back)
                        Screen.Permissions -> com.allthis.ios.ui.PermissionsScreen(data, store, back) { go(Screen.PermissionGuide()) }
                        Screen.Licenses -> com.allthis.ios.ui.LicensesScreen(back)
                        Screen.AppUpdates -> com.allthis.ios.ui.AppUpdatesScreen(data, store, back, go = { go(it) })
                        is Screen.PermissionGuide -> com.allthis.ios.ui.PermissionGuideScreen(store, s.auto, back)
                        Screen.Widget -> com.allthis.ios.ui.WidgetScreen(data, store, back)
                        Screen.Automations -> com.allthis.ios.ui.AutomationsScreen(data, store, back, go)
                        Screen.Rules -> com.allthis.ios.ui.RulesScreen(data, store, go, back)
                        is Screen.RuleEdit -> com.allthis.ios.ui.RuleEditScreen(s.id, s.sample, data, store, back)
                        Screen.Cycle -> com.allthis.ios.ui.CycleScreen(data, store, go, back)
                        is Screen.CycleDay -> com.allthis.ios.ui.CycleDayScreen(s.date, data, store, go, back)
                        Screen.CycleSettings -> com.allthis.ios.ui.CycleSettingsScreen(data, store, go, back)
                        Screen.CycleExport -> com.allthis.ios.ui.CycleExportScreen(data, back)
                    }
                }
                }
                }
            }
            }
            // Barra de pestañas del tema (plan 3.6). «Inicio» vacía la pila; las demás dejan el Inicio debajo (como Android).
            if (!locked) {
                val selectTab: (String) -> Unit = { key ->
                    val next = com.allthis.ios.data.TabNav.select(stack.toList(), key)
                    if (next != stack.toList()) {
                        focus.clearFocus()
                        stack.clear(); stack.addAll(next)
                        recentRefOf(next.last(), Store.now())?.let { runCatching { store.touchRecent(it) } }
                    }
                }
                val current = stack.lastOrNull()?.let { com.allthis.ios.data.TabNav.tabOf(layout, it) }
                val barModifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(com.allthis.ios.ui.safeArea().only(WindowInsetsSides.Bottom))
                if (visual.animationsEnabled) androidx.compose.animation.AnimatedVisibility(showBar, barModifier, enter = fadeIn(tween(180)), exit = fadeOut(tween(120))) {
                    com.allthis.ios.ui.ThemedTabBar(layout, current, selectTab, { com.allthis.ios.ui.QuickAddContext.from = stack.lastOrNull(); go(Screen.QuickAdd) })
                } else if (showBar) com.allthis.ios.ui.ThemedTabBar(layout, current, selectTab, { com.allthis.ios.ui.QuickAddContext.from = stack.lastOrNull(); go(Screen.QuickAdd) }, barModifier)
            }
            val lift0 = if (showBar) com.allthis.ios.ui.tabBarHeight(layout) else 0.dp
            val msg = problem
            // «Nota borrada · Deshacer»: encima de la barra de pestañas y del aviso de problema, si lo hay. La que se queda solo sale donde
            // se hizo; con la sección cerrada o eligiendo varios, espera; lo que solo dice algo sale siempre.
            val u = undo?.takeIf {
                !locked && (!bottom.picking || it.undo == null) && it.undo?.node !in lockedNodes && (!it.sticky || stack.lastOrNull().let { s -> s == Screen.Search || when (it.undo) { is com.allthis.ios.data.Undoable.Docs -> s is Screen.Documents; is com.allthis.ios.data.Undoable.Notes -> s == Screen.Notes; is com.allthis.ios.data.Undoable.PageCut -> s == Screen.PageEdit(it.undo.page); is com.allthis.ios.data.Undoable.Recs -> (s as? Screen.Records)?.nodeId == it.undo.node; else -> s == Screen.Tasks || s == Screen.WeekReview } })
            }
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.foundation.layout.Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp + lift0)
                .windowInsetsPadding(com.allthis.ios.ui.safeArea().only(WindowInsetsSides.Bottom)).onSizeChanged { bottom.height = with(density) { it.height.toDp() } },
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                // Fondo opaco también en los temas de cristal: van encima de la lista y el texto se mezclaba con el de debajo.
                androidx.compose.runtime.CompositionLocalProvider(com.allthis.core.designsystem.component.LocalCardDecor provides null) {
                    if (u != null) com.allthis.ios.ui.UndoBar(u, store)
                    if (msg != null) AllThisCard(Modifier.fillMaxWidth().testTag("aviso"), onClick = store::dismissProblem) {
                        Text(msg, color = AllThisColors.Danger, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    } } }
}

@Composable
private fun AreaScreen(areaId: String, data: com.allthis.ios.data.AppData, store: Store, go: (Screen) -> Unit, back: () -> Unit) {
    val area = NodeTree.byId(areaId)
    // Los apartados de módulos apagados en Ajustes › Módulos no se ven (sus datos siguen ahí). Con los nodos solo del iPhone (10-dic).
    // Los tres editores están dentro de AllEdit: aquí sale una sola entrada. Siguen en el buscador y en los enlaces de siempre.
    val all = com.allthis.ios.data.OwnNodes.children(areaId).filter { it.id !in com.allthis.ios.data.OwnNodes.inAllEdit }
    val children = all.filter { it.moduleId == null || it.moduleId !in data.disabledModules }
    // Rediseño (orden 6): las áreas largas (Herramientas) se buscan por nombre o por lo que hacen.
    var query by androidx.compose.runtime.saveable.rememberSaveable(areaId) { androidx.compose.runtime.mutableStateOf("") }
    // Plegadas: se guardan como texto (se conservan al volver, como el resto del rediseño).
    var closedText by androidx.compose.runtime.saveable.rememberSaveable(areaId) { androidx.compose.runtime.mutableStateOf("") }
    val closedGroups = closedText.split(',').filter { it.isNotEmpty() }.toSet()
    val shown = if (query.isBlank()) children else children.filter { n ->
        com.allthis.ios.ui.SpacesLayout.matches(n.name, query) || com.allthis.ios.data.OwnNodes.functionsOf(n).any { com.allthis.ios.ui.SpacesLayout.matches(it, query) }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(area?.name ?: "", onBack = back)
        if (children.size > 8) com.allthis.core.designsystem.component.AllThisTextField(query, { query = it }, "Buscar por nombre o función",
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("area-buscar"), leading = AllThisIcons.Search)
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (shown.isEmpty()) item(key = "nada") {
                Text("Nada coincide con «${query.trim()}».", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.testTag("area-sin-resultados"))
            }
            @Composable
            fun row(node: NodeEntry) {
                // Chincheta, como en Android: fija el apartado en el Inicio (solo los que ya están en el iPhone).
                // Los nodos solo del iPhone no se fijan en el Inicio (las tarjetas del Inicio son las del árbol de Android).
                val canPin = node.id in IosAvailability.ready && node.usable && node.kind == com.allthis.core.common.modules.NodeKind.SUBNODE && NodeTree.byId(node.id) != null
                NodeRow(node, pinned = if (canPin) node.id in data.pinnedNodes else null, onPin = { store.setPinnedNode(node.id, node.id !in data.pinnedNodes) }) {
                    go(IosAvailability.ready[node.id] ?: Screen.Node(node.id))
                }
            }
            // Herramientas por categorías plegables (al buscar se ve la lista plana con lo que coincide).
            if (areaId == com.allthis.core.common.modules.NodeIds.AREA_TOOLS && query.isBlank()) {
                com.allthis.ios.ui.ToolGroups.split(shown) { it.id }.forEach { (g, nodes) ->
                    val open = g.key !in closedGroups
                    item(key = "grupo-${g.key}") {
                        Row(Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = if (open) "Plegar" else "Abrir") { closedText = (if (open) closedGroups + g.key else closedGroups - g.key).joinToString(",") }
                            .heightIn(min = 44.dp).padding(vertical = 6.dp).testTag("grupo-${g.key}"), verticalAlignment = Alignment.CenterVertically) {
                            WordText("${g.title} (${nodes.size})", style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink, modifier = Modifier.weight(1f))
                            Text(if (open) "Plegar ▴" else "Abrir ▾", style = MaterialTheme.typography.labelLarge, color = AllThisColors.InkSoft)
                        }
                    }
                    if (open) items(nodes, key = { it.id }) { row(it) }
                }
            } else items(shown, key = { it.id }) { row(it) }
            if (children.size < all.size) item(key = "ocultos") {
                Text("Algunos apartados están ocultos porque apagaste su módulo en Ajustes › Módulos. Sus datos no se han borrado.",
                    style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkMuted)
            }
        }
    }
}

@Composable
private fun NodeRow(node: NodeEntry, pinned: Boolean? = null, onPin: () -> Unit = {}, onClick: () -> Unit) {
    val st = com.allthis.ios.ui.iosNodeStyle(node.id)
    val ready = node.id in IosAvailability.ready
    val stacked = com.allthis.core.designsystem.component.stacked()
    AllThisCard(Modifier.fillMaxWidth().testTag("apartado-${node.id}"), onClick = onClick) {
        val words: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                WordText(node.name, style = MaterialTheme.typography.titleMedium, color = AllThisColors.Ink)
                val functions = com.allthis.ios.data.OwnNodes.functionsOf(node)
                if (functions.isNotEmpty()) WordText(functions.take(3).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = AllThisColors.InkSoft, maxLines = if (stacked) 4 else 2)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.allthis.core.designsystem.component.IconBadge(st.icon, st.container, st.accent, size = 40.dp)
            if (stacked) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) else words(Modifier.weight(1f).padding(start = 12.dp))
            if (pinned != null) androidx.compose.material3.IconButton(onPin, Modifier.testTag("fijar-${node.id}")) {
                androidx.compose.material3.Icon(AllThisIcons.Pin, if (pinned) "Quitar del Inicio: ${node.name}" else "Fijar en Inicio: ${node.name}",
                    tint = if (pinned) AllThisColors.Sage else AllThisColors.InkMuted)
            }
            // Rediseño (orden 6): lo que ya funciona no lleva etiqueta, solo la flecha; la etiqueta queda para «Previsto» o «No en iOS».
            // Así el nombre tiene sitio y no se parte a media palabra a 320 puntos.
            if (ready) androidx.compose.material3.Icon(AllThisIcons.ChevronRight, null, tint = AllThisColors.InkMuted)
            else Pill(IosAvailability.statusLabel(node.id), container = AllThisColors.SurfaceSubtle, content = AllThisColors.InkSoft)
        }
        // Con la letra muy grande, el nombre va debajo y a todo el ancho: al lado del icono se partía a media palabra.
        if (stacked) words(Modifier.padding(top = 8.dp))
    }
}

/** Textos de la ficha de un apartado que aún no está en el iPhone (0.14: sin «En Android» ni «llegará al iPhone»). */
internal object NodeInfoTexts {
    const val planned = "Este apartado todavía no está en AllThis para iPhone. Está previsto, pero aún no tiene fecha."
    const val functionsTitle = "Qué incluirá"
}

@Composable
private fun NodeInfoScreen(id: String, back: () -> Unit) {
    val node = NodeTree.byId(id)
    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(node?.name ?: "", onBack = back)
        // Con la letra grande no cabía entero y lo de abajo no se veía.
        Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AllThisCard(Modifier.fillMaxWidth()) {
                val reason = IosAvailability.impossible[id]
                // 0.14: sin «solo en Android» ni «llegará»: quien compra AllThis para iPhone no tiene Android, y no se promete fecha.
                Text(if (reason != null) "No disponible en iPhone" else "Previsto", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = AllThisColors.Ink,
                    modifier = Modifier.testTag("nodo-estado"))
                Text(reason ?: NodeInfoTexts.planned, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
                // Lo que iOS no deja hacer en este apartado (revisión de la 0.14): no se promete.
                if (reason == null) com.allthis.ios.data.OwnNodes.iosLimits[id]?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 6.dp).testTag("nodo-limite"))
                }
            }
            // Lo que hace el apartado o, si aún no existía en ninguna parte, lo que se tiene previsto (en el iPhone, si es distinto).
            val functions = node?.let { n -> com.allthis.ios.data.OwnNodes.functionsOf(n).ifEmpty { com.allthis.ios.data.OwnNodes.plannedOf(n) } }.orEmpty()
            if (functions.isNotEmpty()) AllThisCard(Modifier.fillMaxWidth()) {
                Text(NodeInfoTexts.functionsTitle, style = MaterialTheme.typography.titleSmall, color = AllThisColors.Ink)
                functions.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = AllThisColors.InkSoft, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
    }
}
