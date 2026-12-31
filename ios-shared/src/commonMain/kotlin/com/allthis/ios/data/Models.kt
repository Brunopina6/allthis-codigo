package com.allthis.ios.data

import kotlinx.serialization.Serializable

@Serializable
data class Note(
    val id: String,
    val title: String,
    val body: String,
    val pinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    /** Dato de ejemplo ([Demo]): se quita con «Eliminar ejemplos» y nunca se mezcla con lo tuyo. */
    val isDemo: Boolean = false,
    // ── Como en Android (revisión de la agenda, 8-dic) ──
    /** Color de la nota (clave de EventPalettes, como `colorKey` en Android). */
    val color: String = "sage",
    /** Carpeta (vacía = sin carpeta). */
    val folder: String = "",
    /** Etiquetas, sin «#». */
    val tags: List<String> = emptyList(),
    val favorite: Boolean = false,
)

@Serializable
data class TaskItem(
    val id: String,
    val title: String,
    /** Fecha límite opcional, AAAA-MM-DD. */
    val due: String? = null,
    val done: Boolean = false,
    val createdAt: Long,
    val doneAt: Long? = null,
    /** Hora opcional (HH:MM); sin ella avisa a la hora general de los avisos. */
    val time: String? = null,
    /** 0 normal, 1 alta, 2 urgente (como en Android). */
    val priority: Int = 0,
    val notes: String = "",
    /** Repetición ([Repeat]) contada desde [anchor] (sin deriva de fechas). */
    val repeat: String = Repeat.NONE,
    val every: Int = 1,
    /** Primera fecha de la serie (AAAA-MM-DD); null = [due]. */
    val anchor: String? = null,
    /** Avisar de esta tarea (además del interruptor general de avisos). */
    val remind: Boolean = true,
    /** Pospuesta hasta (AAAA-MM-DDTHH:MM): solo mueve el aviso, no cambia la fecha ni la repetición. */
    val snoozeUntil: String? = null,
    /** Insistir cada N minutos hasta completarla (null = un solo aviso), como mucho [nagMax] veces. */
    val nagMinutes: Int? = null,
    val nagMax: Int = 3,
    /** Dato de ejemplo ([Demo]). */
    val isDemo: Boolean = false,
    // ── Como en Android (revisión de la agenda, 8-dic) ──
    /** «Recordatorio» en vez de «Tarea» (`kind = REMINDER` en Android): se marca con una campana en lugar de casilla. */
    val reminder: Boolean = false,
    /** Aviso por ubicación: id de un [Place] (null = sin lugar) y si avisa al salir en vez de al llegar. */
    val placeId: String? = null,
    val placeLeave: Boolean = false,
    /** «Dejar de insistir por ahora»: sigue avisando a su hora, pero sin repetir. */
    val nagPaused: Boolean = false,
    // ── Funciones nuevas de la agenda (9-dic) ──
    /** Veces que se ha pospuesto (desde la app o desde el aviso); vuelve a 0 al cambiarle la fecha. Ver [TaskPatterns]. */
    val snoozeCount: Int = 0,
    // ── Cápsula grande del Inicio (10-dic) ──
    /** «Lo más importante»: con fecha, sale en la cápsula grande del Inicio ([HomeLogic.important]). Las copias viejas cargan con false. */
    val pinned: Boolean = false,
)

@Serializable
data class Movement(
    val id: String,
    /** Importe en céntimos, siempre positivo; [income] dice si entra o sale. */
    val cents: Long,
    val income: Boolean,
    val category: String,
    val note: String = "",
    /** AAAA-MM-DD. */
    val date: String,
    val createdAt: Long,
    /**
     * De dónde viene, si no se apuntó a mano: «rec:<id>» (repostaje, pedido…), «sub:<id>:<día>» (cobro de suscripción),
     * «csv:<huella>» (extracto del banco)… Un mismo origen solo crea un movimiento: así nada se duplica.
     */
    val source: String = "",
    /** Comercio tal como viene del banco (para las reglas de categoría). */
    val merchant: String = "",
    /** Dato de ejemplo ([Demo]). */
    val isDemo: Boolean = false,
    /** Tipo ([MoveKind]): vacío = gasto o ingreso según [income]; «refund» = devolución (resta del gasto); «transfer» = entre cuentas propias. */
    val kind: String = "",
    /** Estado ([MoveKind]): vacío = confirmado; «pending», «review»; «cancelled» y «duplicate» no cuentan. */
    val status: String = "",
    /** Moneda si no es el euro (USD, GBP…), como venía de Android. */
    val currency: String = "",
    /** Últimos 4 dígitos de la tarjeta, si el aviso del banco los traía. */
    val card: String = "",
)

/** Todo lo que guarda la app de iPhone. Se amplía añadiendo campos con valor por defecto (nunca se pierde lo anterior). */
@Serializable
data class AppData(
    val version: Int = 1,
    val themeKey: String = "sage",
    val notes: List<Note> = emptyList(),
    val tasks: List<TaskItem> = emptyList(),
    val movements: List<Movement> = emptyList(),
    val events: List<CountdownEvent> = emptyList(),
    val shopping: List<ShoppingItem> = emptyList(),
    /** Avisos de tareas con fecha y de cuentas atrás (apagados hasta que la persona los activa). */
    val remindersOn: Boolean = false,
    /** Hora del aviso (0–23). */
    val reminderHour: Int = 9,
    /** Registros de las demás secciones (despensa, plantas, viajes…). */
    val records: List<Rec> = emptyList(),
    /** Fichajes: entrada y salida en milisegundos. */
    val clock: List<ClockEntry> = emptyList(),
    /** Jornada semanal para el fichaje, en horas. */
    val weeklyHours: Double = 40.0,
    /** Temporizadores (avisan aunque la app esté cerrada). */
    val timers: List<TimerItem> = emptyList(),
    /** Resumen diario por aviso: apagado hasta que la persona lo activa. */
    val dailyOn: Boolean = false,
    val dailyHour: Int = 8,
    /** Listas IPTV importadas (solo en este iPhone). */
    val playlists: List<Playlist> = emptyList(),
    /** File Finder: proyectos favoritos y últimas búsquedas. */
    val finderFavs: List<String> = emptyList(),
    val finderHistory: List<String> = emptyList(),
    /** Códigos QR leídos y creados (historial y favoritos). */
    val qr: List<QrItem> = emptyList(),
    /** Notas de voz, escaneos y PDF hechos con la app. */
    val files: List<StoredFile> = emptyList(),
    /** Lugares con aviso al llegar o salir. */
    val places: List<Place> = emptyList(),
    /** Pedir Face ID o el código al abrir la app. */
    val lockOn: Boolean = false,
    /** Citas del calendario (propias e importadas de .ics). */
    val calendar: List<CalendarEntry> = emptyList(),
    /** Horas de descanso: los avisos que caen dentro se mueven al final (minutos del día). */
    val quietOn: Boolean = false,
    val quietFrom: Int = 22 * 60,
    val quietTo: Int = 8 * 60,
    /** Documentos con archivo (copia en la carpeta de la app), categorías, caducidad y texto OCR. */
    val docs: List<DocItem> = emptyList(),
    /** Bóveda: todo cifrado con la clave del Llavero. No entra en la búsqueda, los avisos ni la copia general. */
    val vault: List<VaultItem> = emptyList(),
    /** Comprobación cifrada de la clave de la bóveda (vacía = aún no se ha creado). */
    val vaultCheck: String = "",
    // ---- Finanzas, Trabajo, Garaje, Compras y Hogar ----
    /** Reglas de categoría por comercio (importar extractos). */
    val merchantRules: List<MerchantRule> = emptyList(),
    /** Avisos de presupuesto ya dados (50/80/100 % por categoría y mes). */
    val budgetAlerts: List<BudgetAlert> = emptyList(),
    /** Gastos compartidos por grupos. */
    val splitGroups: List<SplitGroup> = emptyList(),
    /** Empleos y días del calendario laboral. */
    val jobs: List<Job> = emptyList(),
    val workShifts: List<WorkShift> = emptyList(),
    /** Mantenimientos de los vehículos (por fecha o por kilómetros). */
    val maintenance: List<Maintenance> = emptyList(),
    /** Días antes de ITV, seguro, impuesto y mantenimiento en que avisar (0 = el mismo día). */
    val garageStages: List<Int> = listOf(180, 30, 7, 0),
    /** Lista de la compra: favoritos e historial para sugerir. */
    val shopFavs: List<String> = emptyList(),
    val shopHistory: List<ShopHist> = emptyList(),
    // ── Herramientas (CyberLab, File Finder, CleanThis y Asistente) ──
    /** CyberLab: informes guardados en el iPhone (los más recientes primero). */
    val cyberReports: List<CyberSaved> = emptyList(),
    /** File Finder: descargas guardadas en la carpeta de la app. */
    val finderDownloads: List<FinderDownload> = emptyList(),
    /** File Finder: límite de tamaño por descarga, en MB. */
    val finderMaxMb: Int = 2048,
    /** File Finder: avisar de versiones nuevas de los favoritos (consulta GitHub al abrir la app; apagado por defecto). */
    val finderNotify: Boolean = false,
    /** Última versión vista de cada favorito («usuario/repo» → etiqueta) y la última publicada que se conoce. */
    val finderSeen: Map<String, String> = emptyMap(),
    val finderLatest: Map<String, String> = emptyMap(),
    val finderCheckedAt: Long = 0,
    /** Versiones nuevas de AllThis (15-dic, [AppUpdates]): buscar sola, cuándo se buscó, la última publicada y la que se dejó pasar. */
    val updateAuto: Boolean = true,
    val updateCheckedAt: Long = 0,
    val updateFound: AppRelease? = null,
    val updateSkipped: String = "",
    /** File Finder: archivos favoritos (como `FinderData.favorites` de Android), los últimos marcados primero. */
    val finderFileFavs: List<FinderFileFav> = emptyList(),
    /** File Finder: búsquedas de archivos guardadas con su modo, filtros y orden (como `FinderData.saved` de Android). */
    val finderSaved: List<FinderSavedSearch> = emptyList(),
    /** Asistente: servidor propio compatible con OpenAI (apagado hasta que la persona lo configura). */
    val aiServer: AiServer = AiServer(),
    /** Device Tools: TV y TV Box guardados (alias, IP privada y puerto). Las claves ADB viven solo en el Llavero. */
    val tvDevices: List<com.allthis.ios.adb.TvDevice> = emptyList(),
    /** Buscar televisores por Bonjour al entrar en Device Tools. null: aún no se ha preguntado. */
    val tvAutoSearch: Boolean? = null,
    /** Fondo de Device Tools: vacío (azul y naranja), «atardecer» o «blanco». No cambia el tema de la aplicación. */
    val tvBackdrop: String = "",
    /** Device Tools: historial de la optimización reversible de cada equipo (para poder restaurar). */
    val tvHistory: List<com.allthis.ios.adb.TvHistory> = emptyList(),
    /** Device Tools: cómo estaban los ajustes del TV antes de «Optimizar mi TV». Se quitan al restaurarlos. */
    val tvSettings: List<com.allthis.ios.adb.TvSettingBackup> = emptyList(),
    // ── Revisión de Herramientas (8-dic) ──
    /** Monedas: últimos tipos del BCE descargados (XML tal cual) y cuándo, para usarlos sin conexión como Android. */
    val ecbCache: String = "",
    val ecbCacheAt: Long = 0,
    /** CleanThis: historial de limpiezas (solo cifras, sin rutas), como el de Android. Como mucho 60. */
    val cleanHistory: List<CleanRecord> = emptyList(),
    // ── Captura y agenda del sistema (tiques, nóminas, suscripciones, Atajos y Calendario de Apple) ──
    /** Precios por producto leídos de los tiques confirmados. */
    val prices: List<PricePoint> = emptyList(),
    /** Comercios que la persona descartó como suscripción (no se vuelven a proponer). */
    val subsDismissed: List<String> = emptyList(),
    /** Enseñar en el calendario los eventos del Calendario de Apple (solo lectura; apagado hasta que la persona lo activa). */
    val appleCalendarOn: Boolean = false,
    /** Citas de AllThis añadidas al Calendario de Apple: id de la cita → identificador del evento en el iPhone. */
    val appleLinks: Map<String, String> = emptyMap(),
    // ── Resumen de la mañana y de la noche (el de la mañana usa [dailyOn] y [dailyHour]) ──
    /** Minuto del resumen de la mañana (0–59), junto con [dailyHour]. */
    val dailyMinute: Int = 0,
    /** Resumen de la noche: apagado hasta que la persona lo activa. */
    val eveningOn: Boolean = false,
    val eveningHour: Int = 21,
    val eveningMinute: Int = 0,
    /** Apartados del resumen apagados (nombres de [SummarySection]). */
    val summaryOff: List<String> = emptyList(),
    // ── Garaje: trayectos ──
    /** Precio por km de los trayectos, en milésimas de euro (260 = 0,26 €/km); null = no calcular costes. */
    val drivePriceMilli: Long? = null,
    /** Detectar trayectos con Movimiento (Core Motion, últimos 7 días): apagado hasta que la persona lo activa. */
    val motionTripsOn: Boolean = false,
    /** Tramos detectados que la persona descartó («No era yo»), como «inicio-fin» en ms: no se vuelven a proponer. */
    val motionDismissed: List<String> = emptyList(),
    // ── Seguridad: bloqueo por nodo ──
    /** Nodos protegidos con Face ID o el código ([NodeLock]): piden autenticación al abrirlos y no se ven en el buscador ni en el resumen. */
    val lockedNodes: List<String> = emptyList(),
    // ── Garaje: recarga eléctrica y gasolineras ──
    /** Filtros de la recarga (conector, potencia mínima, solo gratis, ocultar acceso restringido); se recuerdan entre sesiones. */
    val chargerFilter: ChargerFilter = ChargerFilter(),
    /** Puntos de recarga y gasolineras favoritos ([MobilityFavs]); quitar filtros no los toca. */
    val mobilityFavs: List<MobilityFav> = emptyList(),
    /** Gasolineras: enseñar solo las favoritas, estén donde estén (el «Solo mis favoritas» de Android); se recuerda. */
    val fuelOnlyFavs: Boolean = false,
    /** Gasolineras: carburante elegido (nombre de [FuelProduct]) y radio en km; se recuerdan como en Android. */
    val fuelProduct: String = "G95E5",
    val fuelRadiusKm: Int = 10,
    // ── Salud: ciclo ──
    /** Aviso el día antes de la próxima regla estimada (apagado por defecto, como en Android). */
    val cycleReminder: Boolean = false,
    /** El aviso del ciclo dice de qué es; si no, solo «Recordatorio de AllThis». */
    val cycleReminderSay: Boolean = false,
    // ── Ajustes que venían de Android (perfil, apariencia, avisos, Inicio, módulos y seguridad); ver [Prefs] ──
    /** Nombre para el saludo del Inicio («Buenos días, …»). Solo se guarda en el iPhone. */
    val userName: String = "",
    /** Foto de perfil: copia limpia (sin ubicación) en la carpeta de la app, ruta relativa; vacía = sin foto. */
    val avatarPath: String = "",
    /** Tono elegido para cada tema («tema=tono;…», el mismo formato que Android: ThemeTints del sistema de diseño). */
    val themeTints: String = "",
    /** Logo de la cabecera (17-dic): 1 el principal, 2 el de cristal irisado. Independiente del tema ([AppLogo]). */
    val logo: Int = 1,
    /** Animaciones (líquido, brillos y transiciones); apagadas reducen el movimiento. */
    val animationsOn: Boolean = true,
    /** Burbujas dentro de las cápsulas (solo con las animaciones encendidas). */
    val bubblesOn: Boolean = true,
    /** Respuesta háptica al tocar tarjetas y botones. */
    val hapticsOn: Boolean = true,
    /** Cuentas atrás con horas, minutos y segundos que corren. */
    val showSeconds: Boolean = false,
    /** Minutos de «Posponer» corto (en la tarea y en el botón del aviso). */
    val snoozeMinutes: Int = 10,
    /** Orden de las tarjetas del Inicio (claves de [HomeSections]); vacío = el de siempre. */
    val homeOrder: List<String> = emptyList(),
    /** Tarjetas del Inicio ocultas (claves de [HomeSections]). Ocultar no borra nada. */
    val homeHidden: List<String> = emptyList(),
    /** Módulos apagados (ids de ModuleCatalog, como en Android): se ocultan del Inicio y de su área; sus datos no se tocan. */
    val disabledModules: List<String> = emptyList(),
    /** Apartados fijados en el Inicio (ids de NodeTree), en el orden en que se fijaron. */
    val pinnedNodes: List<String> = emptyList(),
    /** Orden de los accesos del Inicio (ids de NodeTree; también ids antiguos de módulo de Android). */
    val tileOrder: List<String> = emptyList(),
    /** Modo sencillo: el Inicio enseña solo los apartados básicos de [simpleNodes] en vez de las áreas. */
    val simpleMode: Boolean = false,
    /** «Mis espacios» (rediseño, orden 6): 1 = lista; 2 o 3 = columnas. Con letra grande se usan menos columnas. */
    val spacesColumns: Int = 3,
    val simpleNodes: List<String> = Prefs.defaultSimpleNodes,
    /** Guardar en el historial los códigos QR leídos (los creados solo si se pide). */
    val qrHistory: Boolean = true,
    /** Con el bloqueo puesto: segundos en segundo plano antes de volver a pedir Face ID (0 = al salir). */
    val lockAfterSeconds: Int = 0,
    /** Tapar el contenido en el selector de apps de iOS (y mientras están el Centro de control o el de notificaciones). */
    val hideInSwitcher: Boolean = false,
    // ── Revisión de Finanzas y Trabajo (8-dic) ──
    /** Movimientos de Android que no cuentan (transferencias propias, anulados y posibles duplicados): se guardan para revisarlos. */
    val heldMovements: List<Movement> = emptyList(),
    /** Categorías creadas por la persona (o que venían de Android). */
    val userCategories: List<UserCategory> = emptyList(),
    /** Turnos tipo (Mañana, Tarde, Noche…) para rellenar el calendario laboral con un toque. */
    val shiftTypes: List<ShiftType> = emptyList(),
    // ── Revisión de Documentos y archivos (8-dic) ──
    /** Búsquedas recientes del buscador universal (solo en este iPhone; se borran desde el propio buscador). */
    val searchHistory: List<String> = emptyList(),
    // ── Revisión de copias y seguridad (8-dic) ──
    /** Cuándo se preparó la última copia (cifrada, sin cifrar o subida a Drive), en ms; 0 = ninguna en este iPhone. */
    val backupLastAt: Long = 0,
    /** Recordar hacer copia cada tantos días (aviso en el Inicio y, con los avisos activados, notificación); 0 = nunca. */
    val backupRemindDays: Int = 7,
    // ── Huecos de paridad (9-dic) ──
    /** Descargar el modelo de IA solo con Wi-Fi (como Android, activado por defecto). */
    val aiWifiOnly: Boolean = true,
    // ── Funciones nuevas de la agenda (9-dic) ──
    /** Calendario «AllThis» en el Calendario de Apple ([OwnCalendar]): apagado hasta que la persona lo activa. */
    val ownCalOn: Boolean = false,
    /** Identificador del calendario «AllThis» en el iPhone (vacío = aún no se ha creado). */
    val ownCalId: String = "",
    /** Qué se pone en el calendario «AllThis» (claves de [OwnCalendar.kinds]). */
    val ownCalKinds: List<String> = OwnCalendar.defaultKinds,
    /** Eventos que AllThis puso en su calendario: clave del elemento → identificador del evento. Solo se borran estos. */
    val ownCalLinks: Map<String, String> = emptyMap(),
    /** Huella de lo que se escribió en cada evento (para no reescribir lo que no ha cambiado). */
    val ownCalSigs: Map<String, String> = emptyMap(),
    /** Última sincronización correcta del calendario «AllThis», en ms (0 = nunca). */
    val ownCalSyncedAt: Long = 0,
    /** Repaso semanal del domingo ([WeekReview]): apagado hasta que la persona lo activa. */
    val weekReviewOn: Boolean = false,
    val weekReviewHour: Int = 19,
    val weekReviewMinute: Int = 0,
    /** Recordatorios de Apple en Tareas y en «Hoy» (solo lectura y marcar hecho; no se copian): apagado por defecto. */
    val appleRemindersOn: Boolean = false,
    /** Listas de Recordatorios que se ven (identificadores); vacía = todas. */
    val appleReminderLists: List<String> = emptyList(),
    /** Tareas de AllThis enviadas a Recordatorios: id de la tarea → identificador del recordatorio (para no enseñarla dos veces). */
    val appleReminderLinks: Map<String, String> = emptyMap(),
    /** Sugerencias de Tareas descartadas con «No volver a sugerir» (claves de [TaskPatterns]). */
    val taskHintsDismissed: List<String> = emptyList(),
    // ── Funciones nuevas de Finanzas y Trabajo (9-dic) ──
    /** Previsión: saldo de la cuenta que escribió la persona (céntimos) y el día al que se refiere; null = sin saldo. */
    val forecastBalanceCents: Long? = null,
    val forecastBalanceDate: String = "",
    /** Recibos e ingresos habituales silenciados ([ExpectedCharge.key]): no avisan ni cuentan en la previsión. */
    val expectedDismissed: List<String> = emptyList(),
    /** Marcas de gasto fuera de lo normal y de subida de precio descartadas ([SpendFlag.key]). */
    val anomalyDismissed: List<String> = emptyList(),
    /** Avisos de Finanzas ya decididos (falta un recibo, vas camino de pasarte): cada clave se avisa una sola vez. */
    val financeNotices: List<FinanceNotice> = emptyList(),
    /** Aviso el día 1 para ver el informe del mes anterior (apagado hasta que la persona lo activa). */
    val monthReportNotice: Boolean = false,
    // ── Revisión de Finanzas (9-dic) ──
    /** Cuándo se escribió el saldo de la previsión (ms; 0 = antes de esta versión): lo apuntado ese mismo día después se resta. */
    val forecastBalanceAt: Long = 0,
    // ── Funciones nuevas de Documentos (9-dic) ──
    /** Cuándo se preparó la última copia de la bóveda (con contraseña), en ms; 0 = ninguna. Solo la fecha: nada de su contenido. */
    val vaultBackupAt: Long = 0,
    /** Cambios en la bóveda (añadir, renombrar, caducidad, borrar…) desde esa copia. Solo un número, sin decir qué cambió. */
    val vaultChangesSinceBackup: Int = 0,
    /** Última vez que se comprobó que una copia de la bóveda se abre entera («Comprobar copia», sin añadir nada), en ms. */
    val vaultVerifiedAt: Long = 0,
    /** Última vez que una copia general del iPhone se abrió bien con su contraseña (comprobada, aunque no se añadiera), en ms. */
    val backupVerifiedAt: Long = 0,
    /** Datos del plan «He perdido el iPhone» (compañía, banco, IMEI y número de serie escritos a mano) y cuándo se hizo el PDF. */
    val lostPhone: LostPhoneInfo = LostPhoneInfo(),
    // ── Herramientas (9-dic, 2.ª ronda) ──
    /** Segundos que dura en el portapapeles lo sensible que se copia (contraseñas, claves Wi-Fi de un QR, texto de documentos): 30, 60 o 300. */
    val clipboardSeconds: Int = 60,
    // ── Inicio, buscador, Ajustes y seguridad (9-dic) ──
    /** «Eliminados recientemente»: lo borrado, entero, para deshacer o recuperar ([Trash]). Nunca se vacía sola. */
    val trash: List<TrashedItem> = emptyList(),
    /** «Seguir donde lo dejaste»: lo último abierto ([Recent]), como mucho 8; solo qué era y su id, sin textos. */
    val recent: List<RecentRef> = emptyList(),
    /** Precio de la luz (PVPC de REE): tarjeta en el Inicio. Apagado hasta que la persona lo activa (descarga de la red). */
    val lightOn: Boolean = false,
    /** Avisar cuando empieza la hora más barata de cada día (con los precios ya descargados). Independiente de la tarjeta ([lightOn]). */
    val lightNotify: Boolean = false,
    /** Chequeo de seguridad: última vez que se abrió la bóveda (ms; 0 = nunca en este iPhone). De este iPhone: no se restaura ([BackupMerge.never]). */
    val lastVaultOpenAt: Long = 0,
    /** Chequeo de seguridad: desbloqueos con Face ID o el código no completados dentro de AllThis (fallidos o cancelados). De este iPhone: no se restaura. */
    val failedUnlocks: Int = 0,
    // ── Base común (10-dic): LiveContainer, buzones de Recordatorios ──
    /** «Copy Launch URL» de LiveContainer pegado por la persona (sin open-url): qué app y qué contenedor abrir. Vacío = el detectado. */
    val lcLaunchUrl: String = "",
    /**
     * Recordatorios de los buzones ya procesados ([Inboxes]): los últimos 500, cada uno como «huella del id:huella del contenido»
     * (resúmenes SHA-256 recortados: nunca el texto, el importe ni el comercio).
     */
    val inboxSeen: List<String> = emptyList(),
    /** Lista de Recordatorios de cada buzón preparado (clave del buzón → `calendarIdentifier`). Sin preparar = no se lee. */
    val reminderListIds: Map<String, String> = emptyMap(),
    // ── Captura automática de gastos (10-dic, plan 3.1) ──
    /** Ajustes de la captura: pausa, fuentes apagadas, aviso «Gasto anotado» y enlace de iCloud del atajo ([ExpenseCapture]). */
    val capture: CaptureSettings = CaptureSettings(),
    /** Historial de importaciones (los últimos 200): fuente, vía, qué pasó y el movimiento enlazado; sin importes ni comercios. */
    val captureLog: List<CaptureEntry> = emptyList(),
    /** Gastos de la acción de Atajos sin importe, a la espera de la persona ([PendingExpenses]). No cuentan en ningún total. */
    val pendingExpenses: List<PendingExpense> = emptyList(),
    // ── Agenda: avisos fiables (10-dic) ──
    /**
     * «Alarmas de verdad» (AlarmKit, iOS 26+): las cuentas atrás con «Alarma» y los temporizadores suenan como el despertador. Apagado
     * hasta que la persona lo activa y da el permiso; dentro de LiveContainer solo si LiveContainer declara el permiso ([AlarmSupport]).
     */
    val realAlarmsOn: Boolean = false,
    // ── Garaje: aparcar y trayectos automáticos (10-dic, plan 3.5) ──
    /** Qué hace AllThis con los eventos del coche que deja Atajos: guardar el aparcamiento y llevar los trayectos ([CarLog]). */
    val carAuto: CarAutoSettings = CarAutoSettings(),
    /** Historial de los eventos del coche (los últimos 100): evento, vía, qué se hizo y con qué registros; sin coordenadas. */
    val carLog: List<CarLogEntry> = emptyList(),
    /** Ubicación que llegó antes que su evento y espera a unirse a él (como mucho 2 minutos). */
    val carPendingLoc: CarPendingLoc = CarPendingLoc(),
    // ── Documentos, bandeja y copias (10-dic, plan 3.4) ──
    /**
     * Copia automática al abrir AllThis: cada cuánto, cuántas versiones en la carpeta y en Google Drive. La carpeta (marcador) y la
     * contraseña no van aquí: son de este iPhone (archivo local y Llavero).
     */
    val autoBackup: AutoBackupSettings = AutoBackupSettings(),
    // ── Inicio y ajustes (10-dic, plan 3.6) ──
    /** «Pantalla privada»: tapa opaca mientras se graba o se duplica la pantalla ([PrivacyCoverLogic]). */
    val privateScreen: Boolean = false,
    /** Widget de Scriptable: carpeta elegida y último archivo escrito ([WidgetFeed]). De este iPhone: no se restaura. */
    val widget: WidgetSettings = WidgetSettings(),
    /** Última vez que iOS dio un rato en segundo plano ([BackgroundRefresh]). De este iPhone: no se restaura. */
    val bgRefresh: BgRefreshState = BgRefreshState(),
    /** Versión del asistente de permisos ya vista ([PermissionManager.GUIDE_VERSION]). De este iPhone: no se restaura. */
    val permGuide: Int = 0,
    /** Funciones que la persona ha apagado o rechazado a propósito ([PermissionFeatures]): el asistente no insiste. De este iPhone. */
    val featuresOff: List<String> = emptyList(),
    // ── Herramientas (10-dic, plan 3.7) ──
    /** Modelo de IA local elegido ([LlmCatalog]); vacío = el ligero (Qwen3 0,6B), como antes. */
    val aiModelId: String = "",
    /** «Usar la IA local»: apagado, el Asistente usa reglas aunque haya un modelo descargado (no se borra nada). */
    val aiEnabled: Boolean = true,
    /** «Buscar capturas nuevas al abrir» (PhotoKit): apagado hasta que la persona lo activa y da el permiso de Fotos. */
    val shotsAutoCheck: Boolean = false,
    /** Desde cuándo (ms) se miran las capturas nuevas: se fija al activarlo, así no se proponen las de antes. */
    val shotsSince: Long = 0,
    /** Capturas ya propuestas o descartadas (`localIdentifier` de Fotos, las últimas [ShotInbox.MAX_SEEN]); nunca la imagen ni su texto. */
    val shotsSeen: List<String> = emptyList(),
    /** Traductor: catalán y gallego con Apertium en línea (se envía el texto a apertium.org). Apagado por defecto. */
    val translateOnline: Boolean = false,
    // ── CyberLab: Mi Wi-Fi (10-dic, plan completo) ──
    /** Último inventario de los aparatos de la Wi-Fi propia, con los alias que pone la persona ([LanInventory]). */
    val cyberInventory: CyberInventory = CyberInventory(),
    /** Inventarios de las otras Wi-Fi analizadas (una por subred), para no perder sus aparatos ni sus alias al cambiar de red. */
    val cyberOtherInventories: List<CyberInventory> = emptyList(),
    // ── Centro de automatizaciones (10-dic) ──
    /** Favoritos, instalaciones iniciadas, «ya lo tengo», versiones conocidas, cachés de RoutineHub y del foro e historial ([AutomationState]). */
    val automations: AutomationState = AutomationState(),
    // ── Previsión (0.16) ──
    /** Saldo final del último extracto CSV importado (el de fecha más reciente): la Previsión lo propone, nunca lo usa sin confirmar. */
    val csvBalance: CsvBalance? = null,
    // ── Finanzas avanzadas (hoja de ruta 0.18): huchas de recibos anuales y gastos a medias con Bizum ([Provisions], [SharedSpend]) ──
    /** Huchas: lo que la persona dice que aparta para pagos grandes (IBI, seguros…). Solo apuntes: AllThis no mueve dinero. */
    val sinkingFunds: List<SinkingFund> = emptyList(),
    /** Propuestas de hucha descartadas («No me interesa»): claves de [Provision.key]. */
    val sinkingDismissed: List<String> = emptyList(),
    /** Gastos «a medias con…» y si ya se marcaron como devueltos (siempre lo confirma la persona). */
    val sharedExpenses: List<SharedExpense> = emptyList(),
    /** Parejas «gasto|Bizum» que la persona dijo que no eran (no se vuelven a proponer). Como mucho 500. */
    val bizumRejected: List<String> = emptyList(),
    // ── Ciclo: pantalla nueva (11-dic). Los registros siguen siendo «period» y «cycleday»; aquí solo los ajustes ──
    /** Duración típica del ciclo que dijo la persona en el asistente (15–60); 0 = sin indicar. Solo cuenta hasta tener 2 ciclos propios. */
    val cycleTypical: Int = 0,
    /** Duración típica de la regla (1–10); 0 = sin indicar. Solo cuenta hasta tener una regla terminada. */
    val cyclePeriodTypical: Int = 0,
    /** «Ahora no» en el asistente de primer uso del ciclo. */
    val cycleSetupSkipped: Boolean = false,
    /** Aviso 2 días antes de la próxima regla estimada ([cycleReminder] sigue siendo el del día antes). */
    val cycleRemind2: Boolean = false,
    /** Aviso el día previsto de la regla. */
    val cycleRemindDay: Boolean = false,
    /** Aviso al empezar la ventana fértil estimada. */
    val cycleRemindFertile: Boolean = false,
    /** Pastilla diaria: aviso a [cyclePillTime] y casilla «Pastilla de hoy» (se guarda en el día, clave `pill`). */
    val cyclePill: Boolean = false,
    /** Hora de la pastilla (HH:MM). */
    val cyclePillTime: String = "21:00",
    /** Modo embarazo: fecha de la última regla (AAAA-MM-DD); vacía = apagado. Con él no hay avisos de la regla. */
    val cyclePregnancyLmp: String = "",
    /** Anticonceptivo que usa ([CycleMethod.options]); vacío = sin indicar. No cambia las estimaciones. */
    val cycleMethod: String = "",
    /** Tarjeta «Protege esta sección» del ciclo descartada («Ahora no»). */
    val cycleLockTipHidden: Boolean = false,
    /**
     * Enlaces que pone la persona entre dos datos (registro, documento, movimiento, nota, tarea, cuenta atrás), ver [Relations].
     * Borrar uno de los dos no borra el otro; el enlace se deja de enseñar mientras falte (y vuelve si se restaura de la papelera).
     */
    val links: List<DataLink> = emptyList(),
    /** Búsquedas guardadas del buscador universal ([SavedQueries]). */
    val savedQueries: List<SavedQuery> = emptyList(),
    /** Vista preferida de los tipos con tablero ([RecordBoard]): tipo → «tablero». Sin entrada, la lista. */
    val recordViews: Map<String, String> = emptyMap(),
    /** Mis páginas ([Pages]): texto propio y referencias a datos que ya existen. */
    val pages: List<OwnPage> = emptyList(),
    // ── Reglas propias (27-dic), [Rules] ──
    val ownRules: List<OwnRule> = emptyList(),
    /** Pausa de todas las reglas a la vez. */
    val rulesPaused: Boolean = false,
    /** Lo último que hicieron, para verlo y deshacerlo (como mucho [Rules.MAX_RUNS]). */
    val ruleRuns: List<RuleRun> = emptyList(),
)

/** Enlace entre dos datos: «tipo:id» de cada lado ([Relations.Ref.key]), en el orden en que se enlazaron. */
@Serializable
data class DataLink(val a: String, val b: String, val at: Long = 0)

@kotlinx.serialization.Serializable
data class ClockEntry(
    val id: String, val start: Long, val end: Long? = null, val pauseMinutes: Int = 0, val note: String = "",
    /** Pausa en curso desde (ms), empezada con «allthis://fichar?accion=pausa» o con «Empezar pausa»; null = sin pausa abierta. */
    val pauseFrom: Long? = null,
)

object Categories {
    val expense = listOf("Comida", "Casa", "Transporte", "Ocio", "Salud", "Ropa", "Regalos", "Suscripciones", "Préstamos", "Otros")
    val income = listOf("Nómina", "Ventas", "Regalos", "Otros")
}

/**
 * Cuenta atrás. [start]: día desde el que se llena la cápsula en el primer ciclo (editar no lo cambia).
 * [date]: fecha del acontecimiento (si se repite, la primera de la serie).
 */
@Serializable
data class CountdownEvent(
    val id: String,
    val title: String,
    val start: String,
    val date: String,
    /** Hora local opcional (HH:MM); sin hora cuenta por días. */
    val time: String? = null,
    /** Claves de [EventIcons] y [EventPalettes] del sistema de diseño. */
    val icon: String = "event",
    val color: String = "sage",
    /** Destacado en el Inicio. */
    val pinned: Boolean = false,
    val repeat: String = Repeat.NONE,
    val every: Int = 1,
    /** Avisos ([Alerts]): «0» en el momento, «1d», «2d», «1w», «1m», «5d»… null = los de siempre (el día antes y el mismo día). */
    val alerts: List<String>? = null,
    val note: String = "",
    /** Dato de ejemplo ([Demo]). */
    val isDemo: Boolean = false,
    // ── Como en Android (revisión de la agenda, 8-dic) ──
    /** Categoría libre («Viajes», «Familia»…). */
    val category: String = "",
    /** Foto: copia sin ubicación en la carpeta de la app (ruta relativa); vacía = sin foto. */
    val photo: String = "",
    /** «Avisos activos»: apagado no borra la lista de avisos ni detiene la repetición. */
    val alertsOn: Boolean = true,
    /** Avisos que en Android eran «Alarma sonora»: en el iPhone llegan como avisos urgentes (ver [Alerts.urgent]). */
    val alarmAlerts: List<String> = emptyList(),
    // ── Historial de ciclos (hueco 22, plan 3.2 e, 10-dic) ──
    /** Ciclos cerrados guardados (los de Android, `event_cycles`, y los que se congelan al cambiar la regla aquí), del más antiguo al más reciente. */
    val cycles: List<CycleLog> = emptyList(),
    /** Marca de agua (AAAA-MM-DD): los ciclos que se calculan con la regla solo cuentan después de este día (cambiar la regla no inventa ciclos). */
    val cyclesFrom: String? = null,
    // ── Familia (hueco 18, plan 3.3, 10-dic) ──
    /** Acontecimiento familiar ([FamilyKind]): vacío = cuenta atrás normal; «BIRTHDAY» = cumpleaños automático de una persona de Familia. */
    val familyKind: String = "",
    /** Persona de Familia (id del registro «member») a la que se refiere; null = ninguna en concreto. */
    val memberId: String? = null,
)

/**
 * Un ciclo cerrado de una cuenta atrás que se repite (como `EventCycleEntity` de Android). [date]: día del acontecimiento de ese ciclo;
 * [closedAt]: cuándo se cerró (ms; 0 si no se sabe); [reason]: «STOPPED» (detenido), «AUTO» (pasó solo) o «COMPLETED» (completado).
 */
@Serializable
data class CycleLog(val date: String, val closedAt: Long = 0, val reason: String = "AUTO")

/** Motivos de cierre de un ciclo ([CycleLog.reason]), con los mismos nombres que Android. */
internal object CycleReason {
    const val AUTO = "AUTO"
    const val STOPPED = "STOPPED"
    const val COMPLETED = "COMPLETED"
}

/** Cita del calendario (creada en el iPhone o importada de un archivo .ics). */
@Serializable
data class CalendarEntry(
    val id: String,
    /** UID del .ics (para no duplicar al importar otra vez). */
    val uid: String,
    val title: String,
    /** AAAA-MM-DD. */
    val date: String,
    val time: String? = null,
    val endDate: String? = null,
    val endTime: String? = null,
    val repeat: String = Repeat.NONE,
    val every: Int = 1,
    /** Último día de la serie (de UNTIL o COUNT). */
    val until: String? = null,
    val note: String = "",
    val place: String = "",
    val alerts: List<String> = emptyList(),
    val createdAt: Long = 0,
    /**
     * Regla de repetición completa (RRULE de RFC 5545, con UNTIL como fecha local AAAAMMDD) cuando no basta con
     * [repeat]/[every]/[until]: días de la semana, «el 2.º lunes», COUNT, BYSETPOS… Vacía = repetición sencilla.
     * [repeat], [every] y [until] se siguen rellenando para que se lea igual en versiones anteriores.
     */
    val rule: String = "",
    /** Ocurrencias borradas de la serie (EXDATE), AAAA-MM-DD. */
    val exdates: List<String> = emptyList(),
    /** Fechas sueltas añadidas a la serie (RDATE), AAAA-MM-DD. */
    val rdates: List<String> = emptyList(),
)
@Serializable
data class ShoppingItem(
    val id: String,
    val title: String,
    val quantity: String = "",
    val done: Boolean = false,
    /** Pasillo o sección del súper («Fruta y verdura», «Lácteos»…). */
    val aisle: String = "",
    val doneAt: Long? = null,
    /** Dato de ejemplo ([Demo]). */
    val isDemo: Boolean = false,
    /** Nota del producto (la de Android; revisión de compras, 8-dic). */
    val note: String = "",
)
