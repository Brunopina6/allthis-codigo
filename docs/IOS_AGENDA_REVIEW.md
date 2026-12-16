# Revisión de la agenda: Android → iPhone

Hecha el 8-dic-2026 en la rama `ios`. Compara, función a función, el calendario, las tareas y recordatorios, las cuentas
atrás, las notas y el diario de Android (`feature-calendar`, `feature-reminders`, `feature-countdown`, `feature-notes`,
`core-database/.../Entities.kt`, `core-alarms`, `app/.../widget/AllThisWidget.kt`, `core-backup`) con la app del iPhone
(`ios-shared`).

Las pruebas nuevas están en `ios-shared/src/desktopTest/.../AgendaRevisionTest.kt`. La lógica nueva está en
`data/Agenda.kt` (`Alerts`, `Countdowns`, `Tasks`, `AgendaCalendar`) y en `data/AgendaReview.kt` (`NotesLogic`). Las pantallas
están en `ui/Notes.kt`, `ui/CountdownEdit.kt`, `ui/Countdowns.kt`, `ui/Tasks.kt`, `ui/Calendar.kt` y `ui/Journal.kt`.

**Leyenda:** ✅ ya estaba · 🆕 añadido en esta revisión · ⚠️ límite de iOS (con su equivalente) · ➖ tampoco está en Android.
Los datos nuevos son campos con valor por defecto: los archivos antiguos se siguen leyendo, y lo comprueba la prueba
`losDatosAntiguosSeSiguenLeyendo`.

## Calendario (`agenda.calendar`)

| Función de Android | iPhone |
|---|---|
| Vistas Mes, Semana, Día y Agenda | ✅ |
| Botón «Hoy» para volver al día de hoy | 🆕 `ir-a-hoy`; sale solo cuando el día elegido no es hoy |
| Vista Día por horas: «Sin hora», franjas de 8 a 20 (más si hay algo antes o después) y línea de la hora actual | 🆕 `AgendaCalendar.byHour`; antes era una lista sin horas |
| Texto relativo del día («Hoy», «Mañana», «En 3 días», «Hace 2 días») | 🆕 `AgendaCalendar.relative`, en el Día y en la Agenda |
| Agenda de los próximos 90 días | 🆕 `AgendaCalendar.agendaDays = 90`, con cabecera relativa |
| Puntos del mes con el color de cada cuenta atrás | 🆕 hasta 3 puntos por día (antes había uno, del color del tema) |
| Exportar e importar ICS | ✅ |
| Calendarios del sistema | ✅ con EventKit, leer y añadir (Android lee el del sistema) |
| Citas propias con repetición | ✅ más que en Android: RRULE completa, EXDATE y RDATE |
| Sincronización con Google Calendar | ➖ no la hace la app de Android: usa el calendario del sistema |

## Tareas y recordatorios (`agenda.reminders`)

| Función de Android | iPhone |
|---|---|
| Título, notas, fecha, hora, prioridad, avisar, hecha | ✅ |
| Tipo «Tarea» o «Recordatorio» (`kind`); los recordatorios llevan campana en vez de casilla | 🆕 `TaskItem.reminder`, pastillas `tipo-tarea` en el editor |
| Insistir cada 5, 15 o 60 min o cada día, con límite | ✅ ya estaba (5, 10, 15, 30 o 60 min, como mucho 10 veces); 🆕 «Cada día» |
| «Dejar de insistir» (`nagPaused`): avisa a su hora, pero no repite | 🆕 interruptor `pausar-insistir` en el editor; `Tasks.nags` |
| Botón «Dejar de insistir» en el propio aviso | ✅ desde el 10-dic: cuarto botón en la categoría `allthis.task.nag` (solo tareas que insisten) y tarjeta en Tareas (ver «Plan completo (10-dic)») |
| Insistencia que se acelera (`nagEscalate`) | ➖ no se puede elegir en ninguna pantalla de Android |
| Aviso al llegar o al salir de un lugar guardado (`placeId` + `placeTrigger`) | 🆕 tarjeta «Avisarme por ubicación» (`tarea-lugar`); en el plan va como aviso por región (`allthis.task.<id>.place`) con los botones de tarea |
| Que el aviso por lugar no se repita al entrar y salir varias veces (`placeFiredAt`) | ⚠️ iOS vigila la región sin abrir la app: el aviso se repite en cada entrada (o salida) mientras la tarea esté pendiente. Al marcarla hecha deja de avisar |
| Línea de la lista «insiste», «con aviso», «al llegar a Casa» | 🆕 `Tasks.meta` |
| Posponer 10 min / 1 h y «Hecho» desde el aviso | ✅ |
| Horas de descanso | ✅ |
| Vistas Todas, Hoy, Vencidas, Próximas, Sin fecha, Hechas | ✅ |
| Repetición de tareas | ✅ el iPhone la tiene; ➖ en Android no |
| Subtareas (`parentId`) | ➖ la columna existe en Android, pero ninguna pantalla la usa |
| Tareas creadas por otros módulos (caducidades…) | ✅ el iPhone las genera solo; no se importan |

## Cuentas atrás (`agenda.countdown`)

| Función de Android | iPhone |
|---|---|
| Cápsula, icono, color, fijar, varios avisos, repetición y ciclos | ✅ |
| Pestañas «Mis eventos», «Próximos» (30 días) y «Completados» | 🆕 «Mis eventos», «Próximos 30 días» y «Pasados» (`pestanas-cuentas`), cada una con su estado vacío |
| Categoría | 🆕 `CountdownEvent.category`, en el editor y en la tarjeta |
| Foto | 🆕 se elige con el selector de fotos y se guarda **sin ubicación** en la carpeta de la app; al borrar la cuenta atrás se borra la foto |
| «Avisos activos» (`alarmsEnabled`): apagado no borra la lista | 🆕 `alertsOn`; el plan de avisos lo respeta, y en la tarjeta pone «Avisos apagados» |
| Aviso a una hora fija del día («1 día antes a las 09:00», `timeOfDayMinutes`) | 🆕 código `1d@09:00` en `Alerts` (`timeOf`, `withTime`, `label`, `at`), con selector de hora por aviso |
| Modo «Alarma sonora» (pantalla completa, suena con el móvil en silencio) | ⚠️ aviso **urgente** de iOS (`UNNotificationInterruptionLevelTimeSensitive`): no espera al resumen programado y se enseña en las concentraciones que permitan los avisos urgentes. Suena una vez, como los demás; no suena con el interruptor de silencio. Ver «Límites» |
| Sonido y vibración por aviso (`soundUri`, `vibrate`) | ⚠️ los avisos locales usan el sonido y la vibración que el usuario elige en Ajustes de iOS para la app |
| Detalle con días, horas y minutos, porcentaje y fase («Lejos», «En camino», «Cerca», «Muy cerca», «¡Hoy!») | 🆕 `Countdowns.parts`, `percent` y `stage`; detalle en el editor (`detalle-cuenta`) |
| Historial de ciclos (`event_cycles`) | 🆕 `Countdowns.pastCycles`: las ocurrencias anteriores desde que se creó (las 10 últimas) |
| «Desactivar repetición (mantener solo esta fecha)» | 🆕 `Countdowns.keepOnlyCurrent` (`quitar-repeticion`) |
| Inicio de la cuenta atrás (`startAt`) | 🆕 editable; antes se fijaba al crearla |
| Mostrar segundos | ✅ global en Ajustes (en Android es por cuenta atrás); ya estaba |
| Cápsula con escala de 365 días | 🆕 16-dic: igual que Android y que el Inicio (`NextDay.progress`), también en las fases y el porcentaje. Los cumpleaños conservan la suya, desde el inicio del ciclo |
| Widget de Inicio con la cuenta atrás y las tareas de hoy | ⚠️ WidgetKit necesita una extensión de widget dentro de la app firmada; LiveContainer no carga extensiones. El Inicio de la app tiene las cuentas atrás fijadas |

## Notas (`mind.notes`)

| Función de Android | iPhone |
|---|---|
| Título, texto, fijar | ✅ |
| Favoritas | 🆕 estrella en la lista y en el editor (la matriz decía «Hecho», pero no estaban) |
| Color de la nota (`colorKey`) | 🆕 barra de color en la lista y selector en el editor |
| Carpeta y etiquetas | 🆕 campos propios (`nota-carpeta`, `nota-etiquetas`); antes, al importar de Android, iban al final del texto |
| Filtros Todas / Favoritas / carpetas | 🆕 pastillas `filtros-notas` |
| Búsqueda sin tildes en título, texto, carpeta y etiquetas | 🆕 `NotesLogic.visible` con `TextNorm` (antes buscaba solo en título y texto) |
| Orden: fijadas primero y luego la más reciente | ✅ |

## Diario (`mind.journal`)

| Función de Android | iPhone |
|---|---|
| Entradas por día, ánimo, línea temporal, «hace 1, 2 y 5 años» | ✅ |
| Etiquetas | 🆕 campo «Etiquetas» del registro y «#…» en la línea temporal |

## 🆕 9-dic: fallos corregidos y huecos cerrados

Segunda pasada sobre la agenda, los hábitos y las notas de voz, comparando otra vez con el código de Android
(`RemindersScreen.kt`, `NotesScreens.kt`, `CountdownComponents.kt`, `MindRecords.kt` y `RecorderScreen.kt`). Cada punto tiene
su prueba en `ios-shared/src/desktopTest/.../MejorasAgendaTest.kt`, que falla con el código anterior. La lógica nueva está en
`data/AgendaMejoras.kt` (`CalendarText`, `TaskUndo`, `TaskLists`, `HabitWeek`, `VoiceNotesList`) y la pantalla nueva en
`ui/AgendaMejoras.kt` (`HabitWeekStrip`). No hay campos nuevos en `AppData` (la copia y la importación de Android no cambian).

| Qué pasaba | Ahora |
|---|---|
| **Notas de voz:** salir de la Grabadora mientras grababa dejaba el micrófono encendido y la grabación no aparecía en la lista (se quedaba suelta en el iPhone) | 🆕 al salir se para y se guarda, como Android; también deja de sonar la nota que se estaba escuchando, y si se borra la que suena, se para |
| Notas de voz en orden de grabación (la más antigua arriba) y sin aviso al parar | 🆕 las más recientes primero, como Android, y «Nota de voz guardada (0:04).» |
| **Tareas que se repiten:** desmarcar por error la copia hecha dejaba dos tareas pendientes (la copia y la serie ya adelantada) | 🆕 si es la última hecha, la serie vuelve a esa fecha y la copia desaparece (`TaskUndo`); una copia antigua se desmarca como antes |
| En «Todas» salían todas las tareas hechas (una por cada ciclo de las que se repiten) | 🆕 las 20 últimas y «Ver las N hechas ›»; en «Hechas» siguen todas (Android enseña las 50 últimas) |
| **Cuentas atrás:** «Desactivar repetición» y después «Guardar» volvía a poner la repetición y la fecha antigua | 🆕 el botón cambia también lo que hay en el editor |
| Un nombre largo sacaba de la cápsula lo que falta y la fecha | 🆕 una línea con «…», como Android (en «Pasados», dos) |
| **Temas oscuros (Amatista, Neón):** el texto claro sobre el líquido pastel de la cápsula llena no se leía (contraste 1,9:1) | 🆕 velo del color de la tarjeta detrás del texto (más de 3:1 en cualquier fase); en los temas claros no cambia nada |
| Elegir una foto y salir sin guardar (o cambiarla dos veces) dejaba copias sueltas en la carpeta de la app | 🆕 al salir se borran las copias de esta edición que no se guardaron; la foto guardada y la que ya tenía no se tocan |
| Al borrar una cuenta atrás no se decía qué más se borraba | 🆕 «Se borran también sus avisos (y su foto). No se puede deshacer.», como Android |
| **Calendario:** al cambiar de año no se sabía de qué año era el día («Viernes, 1 de enero») y la semana del 28-dic al 3-ene salía como «28 dic – 3 ene 2027» | 🆕 «Viernes, 1 de enero de 2027» (solo si no es este año) y «28 dic 2026 – 3 ene 2027» (`CalendarText`) |
| VoiceOver leía los días del mes como «Jueves, 10 de diciembre, 2» | 🆕 «…, hoy, elegido, 2 cosas» |
| Una cita podía guardarse «de 10:00 hasta las 08:00» o terminando un día antes de empezar | 🆕 aviso en rojo y «Guardar» desactivado hasta corregirlo (si termina al día siguiente, se elige el día de fin) |
| **Hábitos:** solo se podía marcar hoy; un día olvidado rompía la racha sin remedio | 🆕 la tira de Android con los últimos 7 días bajo cada hábito: tocar un día lo marca o lo desmarca; nada en el futuro ni de hace más de una semana. Cada día dice a VoiceOver su fecha y si está hecho |
| **Notas:** solo se podía fijar desde la lista, y VoiceOver leía una fila de «Fijar» iguales | 🆕 botón «Fijar la nota» en el editor, como Android; en la lista, «Fijar: Compra» |

Sin cambios de iOS por hacer en esta tanda: todo es Compose común y funciona igual dentro de LiveContainer.

## 🆕 Funciones nuevas (9-dic)

Tercera tanda de la agenda: funciones que Android no tiene o que en el iPhone hay que hacer de otra manera porque AllThis vive dentro de
LiveContainer (sin extensiones, sin widgets y sin App Intents propias). Pruebas en `ios-shared/src/desktopTest/.../FuncionesAgendaTest.kt`.
Lógica en `data/OwnCalendar.kt`, `data/WeekReview.kt`, `data/AppleReminders.kt`, `data/Haptics.kt` y `data/TaskPatterns.kt`; pantallas en
`ui/AgendaFunciones.kt`. Lo nativo va detrás de `expect` con su versión real en `iosMain` (EventKit y UIKit) y un doble en `desktopMain`.

### Fallo pendiente de la ronda anterior

| Qué pasaba | Ahora |
|---|---|
| Desmarcar la copia hecha de una tarea que se repite, después de cambiar la fecha o la repetición de la serie, devolvía la serie a la fecha vieja (antes de su ancla nueva) y se perdía la fecha elegida | `TaskUndo.reopen` solo devuelve la serie si la copia cae en su regla actual y no es anterior a su ancla (`TaskUndo.onRule`). Si no, la copia se queda pendiente y la serie no se toca. Cambiar solo el título sigue dejando deshacer |

### Funciones

| Función | Dónde | Qué hace | Límites |
|---|---|---|---|
| Calendario «AllThis» en el Calendario de Apple (sustituto del widget) | Ajustes › Agenda y apps de Apple › «Mantener mi calendario «AllThis»» (`calendario-allthis`) | Crea un calendario propio («AllThis», en iCloud si lo hay; si no, en el iPhone) con las cuentas atrás (las que se repiten, con su `EKRecurrenceRule`), los turnos y vacaciones, ITV, seguro, impuesto y mantenimientos, documentos que caducan, fin de garantías y cobros de suscripciones (de 7 días atrás a 120 adelante). Un interruptor por tipo. Se pone al día al abrir la app, al volver a ella y con «Sincronizar ahora»: lo cambiado se reescribe (huella por evento) y lo borrado se quita. Si la persona borra el calendario en la app Calendario, se vuelve a crear | Nunca entra lo protegido con Face ID (aunque esté desbloqueado), nada de salud, ni las bajas, ausencias o permisos, ni los datos de ejemplo. Solo cambia y borra eventos del calendario «AllThis» que AllThis apuntó como suyos (`ownCalLinks`) o que llevan su marca en la URL (ver «Revisión» más abajo). No sale dos veces en el calendario de AllThis (`AppleMerge.visible`). Con iCloud, Apple lo copia a los otros dispositivos (lo dice la tarjeta). Usa el permiso de calendarios que ya había y necesita «Acceso total» (con «Solo añadir eventos» iOS no deja crear calendarios: se explica). Antes de pedir el permiso se comprueba que la app que aloja a AllThis (LiveContainer) declara la clave; si no, no se pide y se dice por qué. **Sin probar en el iPhone**: crear calendarios con EventKit dentro de LiveContainer |
| Repaso semanal del domingo | Ajustes › «Repaso semanal del domingo» (`repaso-semanal`), Tareas › «Repaso de la semana ›» y el aviso «Tu semana» | Lo hecho (tareas completadas, rutinas cumplidas de las que tocaban y gasto frente a la media de las 8 semanas anteriores), lo que queda colgando (vencidas y sin fecha) con «Al lunes», «Algún día» y «Quitar» (con «Deshacer»), y lo que llega la semana que viene (citas, cuentas atrás, tareas, ITV y demás, garantías, documentos y cobros) | Un solo aviso programado (el del próximo domingo, por el límite de 64 de iOS), con un texto que no enseña datos. Tocarlo abre `allthis://abrir?seccion=agenda.week` desde el delegado de avisos (no depende de que LiveContainer reenvíe enlaces). Sin salud ni secciones protegidas |
| Recordatorios de Apple y Siri | Ajustes › «Ver mis Recordatorios en Tareas y en «Hoy»» (`recordatorios-apple`), con las listas que se ven; Tareas (apartado «De Recordatorios»); tarjeta «Hoy» del Inicio; editor de la tarea › «Enviar a Recordatorios» | Lee los recordatorios pendientes (también lo dictado a Siri), los enseña marcados «de Recordatorios» sin copiarlos y deja marcarlos como hechos. Una tarea de AllThis se puede mandar a una lista (título, fecha, hora y notas), y entonces no sale dos veces | Permiso nuevo `NSRemindersFullAccessUsageDescription` (y `NSRemindersUsageDescription`). Dentro de LiveContainer iOS mira el Info.plist de LiveContainer, no el de AllThis: `HostApp` (iosMain) busca la app que aloja a AllThis entre las librerías cargadas (LiveContainer cambia `mainBundle` y los argumentos del proceso) y, si no declara `NSRemindersFullAccessUsageDescription` o no se puede comprobar, AllThis no pide el permiso (iOS cerraría la app) y lo explica. Hecho en un sitio no se marca solo en el otro. **Sin probar en el iPhone** |
| Gestos de deslizar con háptica | Tareas (cada fila, `fila-tarea-<id>`) y Calendario (`calendario-gestos`) | En Tareas, a la derecha «Hecho» y a la izquierda posponer o borrar (con «Deshacer»). La fila vuelve a su sitio antes de aplicar la acción (si no, al pasar a «Hechas» la lista no llegaba a quedarse quieta). En el Calendario, de lado cambia de mes, semana o día; no empieza en el borde izquierdo, que es el gesto de volver. Vibración ligera con `UIImpactFeedbackGenerator` y `UINotificationFeedbackGenerator` solo con «Respuesta háptica» encendida (ahora sí hace algo en el iPhone) | Los botones de siempre siguen (VoiceOver). La vibración depende también de Ajustes › Sonidos y vibraciones del iPhone |
| Tareas atascadas y repeticiones | Tareas › tarjeta «Sugerencias» (`sugerencias-tareas`) | Cuenta las veces que se pospone una tarea (`TaskItem.snoozeCount`, también desde el botón del aviso) y desde 3 propone partirla (primer paso para hoy), ponerle otro día o quitarla. Propone hacer repetitiva una tarea que se crea a mano a intervalos regulares (con el método de `SubDetect`) y la hora a la que se suele completar (mediana de `doneAt`, redondeada a 5 min) | Sin IA ni red. Nada cambia hasta tocar un botón; «No volver a sugerir» se guarda (`taskHintsDismissed`). Cambiar la fecha pone el contador a 0 |

Campos nuevos (todos con valor por defecto y al final; entran en la copia, y `CopiasSeguridadTest` los recorre solos): `TaskItem.snoozeCount` y,
en `AppData`, `ownCalOn`, `ownCalId`, `ownCalKinds`, `ownCalLinks`, `ownCalSigs`, `ownCalSyncedAt`, `weekReviewOn`, `weekReviewHour`,
`weekReviewMinute`, `appleRemindersOn`, `appleReminderLists`, `appleReminderLinks` y `taskHintsDismissed`. La importación de Android no cambia.

**No posible dentro de LiveContainer (no se simula):** widget propio, Live Activities, AlarmKit y atajos o App Intents propios de AllThis.
El calendario «AllThis» es la alternativa para ver la agenda en el widget de Calendario, en el Apple Watch y en Siri.

Pendiente de probar en el iPhone real: crear el calendario «AllThis» y sus repeticiones, el permiso de Recordatorios dentro de LiveContainer,
abrir el repaso tocando su aviso con la app cerrada, y la vibración.

### Revisión de las funciones nuevas (9-dic)

Dos revisores repasaron esta tanda. Pruebas en `ios-shared/src/desktopTest/.../RevisionFuncionesAgendaTest.kt`: las 15 fallaban antes del
arreglo y ahora pasan. Se cambiaron dos pruebas de `FuncionesAgendaTest` porque su resultado cambia a propósito: la media del repaso ya no
cuenta la semana del primer movimiento, y el recordatorio enlazado a una tarea solo se esconde mientras esa tarea exista.

| Qué pasaba | Ahora |
|---|---|
| `ownCalLinks` y `ownCalSigs` vuelven con una copia o con «Deshacer la última restauración», y `OwnCalendar.plan` se fiaba de ellos. Con una copia restaurada, una cuenta atrás no volvía al calendario porque tenía un enlace viejo con la misma huella. Al deshacer, el evento creado se quedaba huérfano para siempre | Cada evento de AllThis lleva una marca en su URL (`allthis://abrir?seccion=agenda&evento=<clave>`, `OwnCalendar.tagUrl`). Antes de escribir, `AppleCalendar.ownState` lee lo que hay de verdad en el calendario: qué enlaces apuntados siguen ahí y qué eventos llevan la marca (de 8 días atrás a 400 adelante). `OwnCalendar.plan` olvida los enlaces sin evento y vuelve a crear esos eventos. También adopta los eventos marcados que no tienen enlace y quita los marcados que sobran. Así se arregla además que la persona borre un evento en la app Calendario. Nunca toca un evento sin marca que no esté apuntado (lo que la persona apunte a mano en ese calendario) |
| «Al lunes» en el repaso cambiaba el día de toda la serie de una tarea que se repite | `moveTask` solo mueve esta vez: guarda el ancla y, al completarla, la siguiente vuelve a su día. El mensaje lo dice |
| Al quitar la última lista de Recordatorios quedaba una lista vacía, que significa «todas», y se volvían a ver todas | La última no se puede quitar. `setAppleReminderList` devuelve `false` y la tarjeta explica que, para no ver ninguna, hay que apagar «Ver mis Recordatorios» |
| El calendario «AllThis» solo se buscaba por `calendarIdentifier`, que Apple dice que es propio de cada dispositivo y se pierde con una sincronización completa. En otro iPhone, tras reinstalar o tras esa sincronización se creaba un segundo «AllThis» en iCloud y todo salía dos veces. «Quitar» decía «quitado» sin haber quitado nada | `ensureOwnCalendar` busca antes uno que se llame «AllThis» y se pueda cambiar (el de iCloud primero) y adopta sus eventos marcados. `removeOwnCalendar` busca también por el nombre y devuelve `OwnCalRemoved`: si no lo encuentra, dice «No estaba el calendario «AllThis»…» y no que lo ha quitado. Sin acceso total, explica el permiso. `AppleMerge.visible` también esconde los eventos de cualquier calendario que se llame «AllThis» |
| El texto del permiso de calendarios (`NSCalendarsFullAccessUsageDescription`) no dice que AllThis crea y mantiene su propio calendario | **No se cambia aquí**: las reglas de esta ronda prohíben cambiar claves que ya existen en `iosApp/project.yml`. Dentro de LiveContainer, iOS enseña el texto de la app que aloja a AllThis, no este. Como arreglo parcial, antes de que iOS pida el permiso, la tarjeta explica qué hará AllThis con él: crear el calendario (en iCloud si lo hay), poner, cambiar y quitar sus eventos al abrir la app, y no tocar los demás calendarios (`calendario-allthis-explicacion`). **Queda para quien coordina** (con el visto bueno del propietario), antes de instalarla como app propia, cambiar el texto, por ejemplo a: «AllThis lee tus calendarios si activas «Ver aquí los eventos del iPhone», añade una cita cuando tú lo pides y, si activas «Mantener mi calendario «AllThis»», crea ese calendario y pone en él tus cuentas atrás, turnos, vencimientos y cobros. No cambia tus otros calendarios.» |
| El interruptor del repaso semanal no pedía el permiso de avisos: sin él, el aviso del domingo no llegaba y nada lo decía | `enableWeekReview` pide el permiso, como el resumen diario. Si iOS no lo da, se queda apagado y lo explica (`repaso-permiso`) |
| «Aplicar» la hora habitual movía el ancla de la serie (31 → 28 para siempre) y ya no se podía deshacer la última completada | `saveTask` solo pone un ancla nueva si cambian la fecha o la repetición. Cambiar la hora ya no mueve la serie (vale también para el editor) |
| `appleReminderLinks` no se limpiaba: el recordatorio de una tarea borrada no volvía a salir | `ReminderFeed.visible` solo esconde los recordatorios de tareas que siguen en AllThis. No se borra el enlace (así «Deshacer» el borrado lo vuelve a esconder) |
| Las cuentas atrás mensuales desde un día 29, 30 o 31 y las anuales del 29-feb iban con una `EKRecurrenceRule` sencilla. EventKit se salta los meses cortos y AllThis los recorta al último día | Esas repeticiones se ponen una por una, con las fechas de AllThis (`OwnCalendar.clamps`, `cd.<id>.<fecha>`). Solo las de la ventana de 120 días. Las demás siguen con su regla |
| La media del repaso contaba como entera la semana del primer movimiento. Abierto entre semana, comparaba unos pocos días con semanas enteras | Solo cuentan las semanas que empiezan el día del primer movimiento o después. Entre semana se compara con los mismos días de las semanas anteriores («a estas alturas sueles llevar…») |

Pendiente de probar en el iPhone real: que la URL marcada se lee bien al volver a abrir la app, también tras una sincronización de iCloud,
y que buscar el calendario por su nombre encuentra el de iCloud en otro iPhone.

## Importar la copia de Android (pérdidas de datos arregladas)

Nada se borra: los campos nuevos se rellenan, y lo que se importó antes se arregla al abrir la app solo cuando no hay duda.

| Antes | Ahora |
|---|---|
| Carpeta y etiquetas de las notas pegadas al final del texto («Carpeta: Casa», «#hogar #ideas»); color y favorita perdidos | Cada cosa en su campo. Las notas importadas antes (`a-notes-…`, sin carpeta ni etiquetas) se arreglan al leer los datos (`NotesLogic.fromImportedBody`) |
| Primera línea de las notas de la tarea pegada al título («Llamar al banco — antes de las 14») | Título y notas tal cual. Las tareas importadas antes no se tocan: no se puede saber con seguridad dónde acababa el título |
| Tipo, lugar y «Dejar de insistir» de las tareas perdidos | `reminder`, `placeId` (si el lugar está en la copia), `placeLeave` y `nagPaused` |
| Hora fija del aviso perdida («1 día antes a las 9» pasaba a «1 día antes») | `1d@09:00` |
| «Avisos activos» apagado: la lista de avisos se perdía | Lista conservada y `alertsOn = false` |
| Modo «Alarma sonora» perdido | `alarmAlerts` (aviso urgente) |
| Categoría y foto de la cuenta atrás perdidas | `category` y la foto (`files/photos/…` de la copia), guardada en la carpeta de la app |
| Etiquetas del diario perdidas | `Rec.tags` |

La prueba antigua `AndroidImportTest.leeLaCopiaYColocaCadaCosa` comprobaba el formato con pérdidas («#casa» en el texto y
«— antes de las 14» en el título). Se ha cambiado para que compruebe que cada cosa va a su campo, sin perder nada.

## Límites de iOS y equivalentes

- **Alarmas a pantalla completa o que suenan con el iPhone en silencio.** Una app normal no puede hacerlo con
  notificaciones locales. La alternativa es el aviso **urgente** (time-sensitive), que no espera al resumen programado y
  atraviesa las concentraciones que lo permitan. Para que iOS lo respete, la app tiene que estar firmada con la capacidad
  «Time Sensitive Notifications» (`com.apple.developer.usernotifications.time-sensitive`), y el usuario puede apagarlo en
  Ajustes. Sin esa capacidad, o con ella apagada, llega como aviso normal; nunca se pierde. No se ha cambiado la firma, y
  queda sin comprobar si LiveContainer lo respeta. Las alarmas de verdad existen desde iOS 26 con **AlarmKit**, comprobado en la documentación de
  Apple (*AlarmKit*, *Scheduling an alarm with AlarmKit*). Con AlarmKit suenan aunque el iPhone esté en silencio o en una
  concentración, pero:
  - es una API solo de Swift (no se llama desde Kotlin/Native sin un puente Swift);
  - necesita la clave `NSAlarmKitUsageDescription` en el Info.plist de la app;
  - para la presentación de cuenta atrás necesita una extensión de widget (Live Activity).

  Dentro de LiveContainer no hay ni la clave ni la extensión. **Actualizado el 10-dic:** AllThis ya trae AlarmKit con un puente Swift
  (`AppleAlarms.swift`), solo alarmas de fecha fija con el «Parar» del sistema (sin cuenta atrás, que es lo que necesitaría la
  extensión) y la clave en `project.yml`. Funciona instalada directamente; dentro de LiveContainer solo si la app anfitriona declara la
  clave (3.8.0 no). Ver «Plan completo (10-dic)».
- **Sonido y vibración por aviso.** iOS usa los ajustes de sonido de la app.
- **Avisos que suenan en bucle o vibran repetidamente.** No se hace. La insistencia de las tareas son avisos sueltos con
  límite (como mucho 10), y el aviso urgente suena una sola vez.
- **Widget de Inicio.** Necesita WidgetKit, que va en una extensión, y LiveContainer no carga extensiones.
- **Botón «Dejar de insistir» en el aviso.** ✅ Hecho el 10-dic (cuarto botón y tarjeta en Tareas).
- **Aviso por lugar una sola vez.** iOS repite el aviso de región en cada entrada o salida mientras esté programado.

## 🆕 Plan completo (10-dic): avisos fiables y alarmas (modo doble)

Sección 3.2 de `docs/IOS_PARIDAD_TOTAL_PLAN.md` (apartados a, b, c y d) y hueco 15 (aviso por km). Pruebas en
`ios-shared/src/desktopTest/.../PlanAvisosTest.kt` (17). Lógica en `data/AvisosFiables.kt` (`RepeatRule`, `RepeatingReminders`,
`ReminderQuota`, `Watchdog`, `ReminderTick`, `ReminderDelivery`, `AlarmPlan`, `AlarmSupport`, `NotifyCheck`, `Nagging`, `KmDue`) y cambios
en `data/Reminders.kt` (`ReminderPlan.planFull`), `data/RecordLogic.kt` (tomas y rutinas) y `data/NotificationActions.kt`. Pantallas en
`ui/AvisosFiables.kt`. Lo nativo va detrás de `Notifier` (ya existía) y del nuevo `expect object SystemAlarms`: la versión real está en
`iosMain/NotifierIos.kt` y `iosMain/AlarmsIos.kt` (con el puente Swift `iosApp/AllThis/AppleAlarms.swift`), y hay dobles deterministas en
`desktopMain/NotifierDesktop.kt` y `desktopMain/AvisosDesktop.kt`.

### Qué hay en cada modo

| Función | (A) Dentro de LiveContainer 3.8.0 | (B) Instalada directamente con SideStore |
|---|---|---|
| Comprobar que los avisos llegan (aviso de prueba a +10 s) | Sí. Si iOS lo rechaza o no lo guarda, dice que hay que activar «Fix Local Notification» | Sí |
| Avisos que se repiten solos (tomas sin fecha de fin y rutinas) | Sí, si llegan los avisos (con «Fix Local Notification») | Sí |
| Cupo real (64 − avisos ajenos − 1) y «Abre AllThis…» | Sí. Cuenta los avisos de otras apps invitadas que vea iOS | Sí |
| Recalcular al volver y al cambiar la hora | Sí (con la app abierta o al abrirla; LiveContainer no despierta la app) | Sí |
| «Dejar de insistir» en el aviso y en Tareas | Sí. Tocar el aviso con AllThis cerrada abre LiveContainer: por eso está también la tarjeta en Tareas | Sí |
| Alarmas de verdad (AlarmKit) | **No**: LiveContainer 3.8.0 no declara `NSAlarmKitUsageDescription` y pedir el permiso cerraría la app. Ajustes lo explica y deja el interruptor desactivado. Con la nightly 3.8.7 o posterior (que sí lo declara), con condiciones | Sí (iOS 26 o posterior) |

### Funciones

| Función | Dónde | Qué hace | Límites |
|---|---|---|---|
| Aviso de prueba («Fix Local Notification» comprobado) | Ajustes › Avisos › «Que los avisos lleguen» (`avisos-fiables`, `avisos-probar`, `avisos-prueba-resultado`) y Diagnóstico | Programa `allthis.prueba` a +10 s y mira con `getPendingNotificationRequests` si iOS lo guardó. Dice el permiso, el error de iOS (dominio y código) y cuántos avisos hay de AllThis y de otras apps. Dentro de LiveContainer, si falla, explica cómo activar «Fix Local Notification» | En LiveContainer, la opción solo cambia el `bundleIdentifier` del centro de avisos si está activada (o con el SideStore integrado) ([Notification.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/TweakLoader/Notification.m)). **Sin probar en el iPhone** qué contesta iOS con la opción apagada (error o aviso no guardado): se cubren los dos casos |
| Error del permiso de avisos | Ajustes › «Avisar de tareas y cuentas atrás» | `Notifier.requestPermissionDetailed` devuelve también el `NSError` (antes se descartaba). El mensaje lo enseña y, dentro de LiveContainer, apunta a «Fix Local Notification». Queda en el registro técnico (solo dominio y código) | — |
| Tomas sin fecha de fin y rutinas que se repiten solas | Automático | `PlannedReminder.repeat` (`RepeatRule`: hora, minuto y día de la semana) → `UNCalendarNotificationTrigger` con `repeats = true`. Tomas: una regla diaria por hora, solo sin fecha de fin y si el tratamiento ya ha empezado (con fecha de fin, avisos sueltos hasta esa fecha, como antes). Rutinas: diaria si es todos los días; si no, una semanal por día (`RoutineDays.options`). Si hoy ya está hecha y su hora no ha pasado, se mantiene el bucle de 3 días de avisos sueltos. Las horas de descanso mueven también la regla (hora y, si pasa la medianoche, el día). La regla entra en la firma del plan | Un aviso repetitivo cuenta como uno en el tope de 64 ([foro de Apple](https://developer.apple.com/forums/thread/106829), [UNCalendarNotificationTrigger](https://developer.apple.com/documentation/usernotifications/uncalendarnotificationtrigger)). La insistencia de las rutinas sigue con avisos sueltos (solo la próxima vez) |
| Cupo real de iOS | Automático; cifras en «Que los avisos lleguen» (`avisos-cupo`) | `Notifier.otherPending` cuenta los avisos pendientes que no empiezan por `allthis.`. El plan lleva `64 − ajenos − 1` (uno para el aviso de seguridad); si iOS no contesta, 47 + 1 = 48. Orden: repetitivos, lugares (como mucho 20) y sueltos, los más próximos antes | iOS conserva los últimos añadidos si se pasan de 64 ([foro de Apple](https://developer.apple.com/forums/thread/860039)): por eso se recorta antes de enviar |
| Aviso de seguridad «Abre AllThis» | Automático (`allthis.watchdog`); `avisos-seguridad` dice cuándo llegará | Solo si hace falta: a la hora del primer aviso suelto que no cupo (los lugares y repetitivos que no caben no lo disparan: se avisa en la tarjeta), o 5 min después del último aviso suelto de algo que sigue (tomas con fecha de fin más allá de la ventana de 2 días, rutina ya hecha hoy). Nunca antes de 15 min y fuera del descanso. Texto sin datos | Tocarlo dentro de LiveContainer abre LiveContainer (hay que elegir AllThis) |
| Recalcular | Al cambiar los datos, al volver a primer plano (disparador de la base `AppTriggers`, oyente «avisos»), con `UIApplicationSignificantTimeChangeNotification` y `NSSystemTimeZoneDidChangeNotification` (siempre, aunque el plan no cambie) y tras un botón de un aviso (`NotificationActions.handle` pasa por `ReminderTick.run`). «Reprogramar todos los avisos» de Diagnóstico también | `ReminderTick` | Nada con la app cerrada: lo que no quepa espera a que se abra AllThis. Pulsar un aviso con AllThis cerrada abre LiveContainer, no AllThis ([LCBootstrap.m](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/LiveContainer/LCBootstrap.m)) |
| `allthis://reprogramar` | «Que los avisos lleguen» › «Copiar el enlace» (`avisos-enlace-reprogramar`) | Para la automatización opcional «Hora del día» de Atajos: abre AllThis (en LiveContainer, con el enlace de lanzamiento) y, al abrirse, se recalculan los avisos; enseña Tareas | Con el iPhone bloqueado puede no abrirse ([Apple Community](https://discussions.apple.com/thread/255525435)) |
| «Dejar de insistir» en el aviso | Botón del aviso | Categoría `allthis.task.nag` con un cuarto botón (el máximo de iOS), solo para las tareas que insisten. Pone `nagPaused` (no completa ni borra), quita del centro de notificaciones el aviso y sus insistencias `.n1`–`.n10` y reprograma. Las categorías se vuelven a registrar al volver a primer plano (en LiveContainer otras apps comparten el registro) | El aviso por lugar no cambia de categoría |
| «Dejar de insistir» en la app | Tareas › tarjeta `insistiendo` (`insistiendo-<id>`, `dejar-insistir-<id>`) | Según los datos (pendiente, insiste, ya avisó y le quedan insistencias), no según los avisos entregados: vale también si la pulsación se perdió al abrir en frío | — |
| Identificadores propios | Todo el plan | Solo se quitan y reponen los avisos `allthis.*` del plan (`NotifyCheck.managed`); el de prueba se respeta hasta que llegue y los de otras apps no se tocan nunca | — |
| Alarmas de verdad (AlarmKit) | Ajustes › Avisos › «Alarmas de verdad» (`alarmas-reales`, `alarmas-explicacion`) | Las cuentas atrás con «Alarma» (avisos urgentes) y los temporizadores suenan como el despertador, también en silencio y a pantalla completa, con el «Parar» del sistema. Solo `.fixed` (fecha fija), sin cuenta atrás ni botones propios. Como mucho 20 en los próximos 30 días. AllThis llama a la sincronización **siempre** (vacía si el ajuste está apagado, para cancelar) y el aviso normal va sin sonido solo en las alarmas que AlarmKit confirmó; el resto, aviso normal. El ajuste entra en la firma del plan. Las cuentas atrás respetan las horas de descanso (suena al acabar); los temporizadores, no; el parquímetro sigue con aviso normal. Antes de pedir el permiso se comprueba que la app que se ejecuta declara `NSAlarmKitUsageDescription` (patrón de `AppleRemindersIos.kt`/`HostApp`) | Modo (A) con 3.8.0: no (se explica). iOS 27 tiene fallos de AlarmKit en todas las apps ([foro 846063](https://developer.apple.com/forums/thread/846063), [foro 844479](https://developer.apple.com/forums/thread/844479)). Botones «Posponer» y «Hecho» en la alarma: no (necesitan intents o una extensión) |
| Aviso de mantenimiento por km (hueco 15) | Garaje › mantenimiento (`aviso-km-<tipo>`) | Como `checkKmDue` de Android: al cambiar repostajes, trayectos, km o mantenimientos, si los km (el del vehículo o la lectura más alta) llegan a menos de 500 km del «próximo», un aviso único a +1 min (`allthis.garage.km.<id>`). Se apunta en el mantenimiento (`kmAlertFor`, `kmAlertAt`) para no repetirlo; al hacer el mantenimiento cambia el «próximo» y se vuelve a vigilar. La insignia de 1.000 km sigue aparte | Lo comprobé antes: el garaje no lo tenía (solo la fecha prevista por km de `KmPace`) |

### Código Swift y `project.yml` (se comprueba en la CI)

- `iosApp/AllThis/AppleAlarms.swift`: `AppleAlarms: NSObject, NativeAlarms`, todo dentro de `#if canImport(AlarmKit)` y `@available(iOS 26.0, *)`.
  Revisado contra la documentación de Apple (iOS 26):
  [`AlarmManager`](https://developer.apple.com/documentation/alarmkit/alarmmanager) (`shared`, `authorizationState`, `requestAuthorization() async throws`,
  `schedule(id:configuration:) async throws`, `cancel(id:) throws`, `alarms`),
  [`AlarmManager.AlarmConfiguration.alarm(schedule:attributes:stopIntent:secondaryIntent:sound:)`](https://developer.apple.com/documentation/alarmkit/alarmmanager/alarmconfiguration),
  [`Alarm.Schedule.fixed(Date)`](https://developer.apple.com/documentation/alarmkit/alarm/schedule-swift.enum),
  [`AlarmPresentation(alert:countdown:paused:)`](https://developer.apple.com/documentation/alarmkit/alarmpresentation),
  `AlarmPresentation.Alert` (**corregido en la revisión del 10-dic**, ver más abajo: el init sin `stopButton` es solo de iOS 26.1),
  [`AlarmAttributes(presentation:metadata:tintColor:)`](https://developer.apple.com/documentation/alarmkit/alarmattributes) y
  [`AuthorizationState`](https://developer.apple.com/documentation/alarmkit/alarmmanager/authorizationstate-swift.enum).
  `AlarmManager.alarms` se lee con `try?` porque en alguna beta fue `throws`; así compila en los dos casos.
  Registro propio en `UserDefaults` (`allthis.alarmas.registro`: clave → «uuid|segundos|título»), porque dentro de LiveContainer
  `AlarmManager.alarms` incluye las de otras apps invitadas.
- `AllThisApp.swift`: `AlarmsBridge.shared.impl = AppleAlarms()`.
- `project.yml`: clave nueva `NSAlarmKitUsageDescription` y `-weak_framework AlarmKit` (como `Translation`). No se cambia ninguna clave existente,
  ni el bundle ID, ni la firma.
- `InstallModes.built` ya incluye «alarmas»: Diagnóstico dice «Sí» (instalada directamente) o «Con condiciones» (LiveContainer nightly) en vez de
  «Todavía no». `PlanBaseTest.funcionesPorModo` cambia a propósito por eso.

Campos nuevos (con valor por defecto y al final; entran en la copia y `CopiasSeguridadTest` los recorre solos; la importación de Android no
cambia): `AppData.realAlarmsOn` y `Maintenance.kmAlertFor` / `kmAlertAt`; en la revisión, `CountdownEvent.cycles` / `cyclesFrom` (la importación de
Android lee además `event_cycles`). Pruebas cambiadas a propósito: `ResumenAvisosTest.avisosDeTareasLlevanLosBotones`
(la tarea que insiste va con la categoría nag) , `PlanBaseTest.funcionesPorModo` (AlarmKit ya está), `RegistrosListasTest.insistenciaDelAvisoDeLaRutina` y
`RegistrosRevisionTest.rutinaSoloLosDiasQueTocaYConRacha` (las rutinas ya se repiten solas).

Otras fuentes: ventana de 30 días y tope prudente de alarmas ([foro de Apple 825427](https://developer.apple.com/forums/thread/825427));
cuenta atrás y `.custom` necesitan widget o intents, que no funcionan en LiveContainer ([LC #1567](https://github.com/LiveContainer/LiveContainer/issues/1567),
[Scheduling an alarm with AlarmKit](https://developer.apple.com/documentation/alarmkit/scheduling-an-alarm-with-alarmkit));
permisos de LiveContainer ([entitlements.xml](https://github.com/LiveContainer/LiveContainer/blob/5e25b29094b47cce3112de078d5cf63ac363bb8d/entitlements.xml)).

**No posible (no se simula):** alarmas con LiveContainer 3.8.0; botones propios o cuenta atrás en la alarma; despertar AllThis con la app
cerrada para reprogramar (en el modo directo, `BGAppRefreshTask` queda para la zona de segundo plano: no lo trae esta tanda).

Pendiente de probar en el iPhone real: el aviso de prueba con «Fix Local Notification» apagado y encendido; que `getPendingNotificationRequests`
vea los avisos de otras apps invitadas; avisos repetitivos con AllThis cerrada 4 días; el cuarto botón dentro de LiveContainer; AlarmKit en modo
directo (permiso, alarma a 2 min en silencio y bloqueado, cancelar al apagar) y en LiveContainer nightly; tras la renovación de 7 días de SideStore.

### Revisión del plan completo (10-dic): lo que encontraron los dos revisores

Pruebas nuevas en `ios-shared/src/desktopTest/.../AvisosRevisionTest.kt` (9) y `CiclosCuentasAtrasTest.kt` (4). Con el código anterior
(dándole solo las funciones nuevas que usan las pruebas, sin cambiar su comportamiento) fallaban 7 de las 8 primeras de `AvisosRevisionTest`;
la de la copia antigua pasaba ya, porque el fallo era de la prueba, no del código. Con el arreglo pasan todas.

| # | Hallazgo | ¿Real? | Qué se ha hecho | Prueba |
|---|---|---|---|---|
| 1 | Rutina hecha hoy antes de su hora cuyo siguiente día cae fuera de los 3 días: sin avisos ni aviso de seguridad | **Sí** | Sin repetitivos (hoy ya hecha), si no vuelve a tocar en 2 días se busca el siguiente día que toca dentro de una semana (`RecordLogic.kt`, bucle `0..7`). Ese aviso suelto activa también «Abre AllThis» 5 min después | `rutinaHechaHoyQueNoTocaHastaDentroDeVariosDias` (L-X-V hecha el viernes → lunes 18:00 y seguridad a las 18:05; «Fines de semana» hecha el domingo → sábado siguiente) |
| 2 | Toma que empieza después de mañana: ninguna toma ni aviso de seguridad | **Sí** | Si el tratamiento empieza más tarde, la ventana de 2 días empieza ese día (tomas sueltas del día de inicio y el siguiente) y, si sigue después, «Abre AllThis» tras la última | `tomaQueEmpiezaDespuesDeManana` |
| 3 | Un lugar que no cabe programaba «Abre AllThis» a +15 min en cada recálculo | **Sí** | `cutAt` solo cuenta los avisos **sueltos** que no caben (entran cuando pasan los primeros). Los lugares y repetitivos que no caben (`TickStatus.cutFixed`) no disparan el aviso de seguridad; «Que los avisos lleguen» lo dice aparte, en rojo (`avisos-no-caben`), con qué hacer (pausar un lugar o rutina; en LiveContainer, quitar avisos de otras apps) | `lugaresQueNoCabenNoDisparanElAvisoDeSeguridad` |
| 4 | `losCamposNuevosVanEnLaCopia` no leía ninguna copia antigua | **Sí (de la prueba)** | La prueba importa ahora con `importJson` un JSON sin `realAlarmsOn`, `kmAlertFor` ni `kmAlertAt`; y hay otra aparte | `copiaAntiguaSinLosCamposNuevos` y `PlanAvisosTest.losCamposNuevosVanEnLaCopia` |
| 5 | `KmDue.mark` apuntaba «Avisado» con los avisos apagados | **Sí** | Con `remindersOn = false` no se apunta nada. Se comprueba también al activar los avisos (`LaunchedEffect` con `data.remindersOn` en `App.kt`), así que el aviso de los 500 km sale entonces con ese mismo «próximo» | `avisoDeKmNoSeApuntaConLosAvisosApagados` |
| 6 | `AlarmPresentation.Alert(title:secondaryButton:secondaryButtonBehavior:)` es solo de iOS 26.1 | **Sí (grave: rompía la compilación en la CI)** | Comprobado en la documentación de Apple: ese init es «iOS 26.1.0 –» ([init nuevo](https://developer.apple.com/documentation/alarmkit/alarmpresentation/alert-swift.struct/init(title:secondarybutton:secondarybuttonbehavior:))) y el de `stopButton:` es «iOS 26.0.0 – 26.1.0», obsoleto pero no retirado ([init con stopButton](https://developer.apple.com/documentation/alarmkit/alarmpresentation/alert-swift.struct/init(title:stopbutton:secondarybutton:secondarybuttonbehavior:))). `AlarmSync.makeAlert` usa el nuevo dentro de `#if compiler(>=6.2.1)` y `if #available(iOS 26.1, *)`, y si no, el de `stopButton:` con «Parar». Xcode 26.1 trae Swift 6.2.1 y el SDK de iOS 26.1 ([notas de Xcode 26](https://developer.apple.com/documentation/xcode-release-notes/xcode-26-release-notes)), así que compila con el SDK 26.0 y con el 26.1 o posterior. **Se comprueba en la CI** | — (Swift) |
| 7 | `AlarmSync.run` sin serializar: alarmas dobles y huérfanas | **Sí** | Dos capas: en Kotlin, `ReminderDelivery` pone las entregas en cola (la siguiente espera a que AlarmKit conteste; si no contesta en 30 s, esa entrega va sin alarmas y se sigue, y su respuesta tardía no pisa el plan nuevo). En Swift, `AppleAlarms.sync` encadena cada `Task` con la anterior (`await previous?.value`, protegido con `NSLock`). **Lo de Swift se comprueba en la CI** | `lasSincronizacionesDeAlarmasVanUnaTrasOtra` y `siAlarmKitNoContestaSeSigue` (doble de AlarmKit que contesta más tarde) |
| 8 | El parquímetro (urgente) sonaba como alarma aunque Ajustes dice que no | **Sí** | `AlarmPlan.mark` solo convierte en alarma los avisos urgentes de cuentas atrás (`allthis.event.…`) y los temporizadores. El parquímetro sigue como aviso urgente normal; el texto de Ajustes ya era correcto | `elParquimetroNoVaComoAlarma` |

Comprobado además contra la documentación de Apple el resto del Swift de `AppleAlarms.swift`: `AlarmManager.alarms` es `{ get throws }`
([alarms](https://developer.apple.com/documentation/alarmkit/alarmmanager/alarms)), `cancel(id:) throws`,
`schedule(id:configuration:) async throws -> Alarm`, `requestAuthorization() async throws`, `AlarmButton(text:textColor:systemImageName:)`
([AlarmButton](https://developer.apple.com/documentation/alarmkit/alarmbutton)) y
`alarm(schedule:attributes:stopIntent:secondaryIntent:sound:)` con valores por defecto, iOS 26.0
([alarm(…)](https://developer.apple.com/documentation/alarmkit/alarmmanager/alarmconfiguration/alarm(schedule:attributes:stopintent:secondaryintent:sound:))).

## 🆕 Plan completo (10-dic): lo que faltaba de la sección 3.2

**e) Historial de ciclos de cuentas atrás (hueco 22): hecho.** Campos nuevos al final de `CountdownEvent` (con valor por defecto; van en la
copia): `cycles: List<CycleLog>` (`CycleLog(date, closedAt, reason)`, como `EventCycleEntity` de Android) y `cyclesFrom` (marca de agua).
- `Countdowns.pastCycles` / `cycleHistory`: los ciclos guardados y, solo después del último guardado y de la marca de agua, los calculados con
  la regla actual. El historial de la ficha enseña el motivo (« · detenido», « · completado»; `historial-ciclos`, `ciclo-<n>`).
- `Countdowns.freeze`: al cambiar la regla (fecha, hora, repetición o intervalo) en `saveCountdown` o la fecha en `saveEvent`, y en
  «Desactivar repetición», se guardan los ciclos calculados y la marca pasa a hoy. Pasar de anual a mensual ya no inventa meses pasados.
- Importar de Android: se lee `event_cycles` **ordenado por `targetAt`** (no por `cycleIndex`, que Android reinicia), uno por día.
- `CycleImportFix` (encadenado en `Store.mergeIn`): al volver a importar, los ciclos que falten se unen por fecha a las cuentas atrás ya traídas;
  si el mismo día viene de los dos lados, gana «STOPPED»/«COMPLETED» sobre «AUTO». No borra nada. El mensaje dice «Añadido(s) N ciclo(s)…»
  aunque no haya ningún elemento nuevo.
- Pruebas: `CiclosCuentasAtrasTest` (anual → mensual, quitar la repetición, unir por fecha e importar dos veces).

**f) Lugares (hueco 14): parcial.** El plan pide **primero** comprobar en el iPhone que `UNLocationNotificationTrigger` salta con AllThis
cerrada dentro de LiveContainer; sin eso no tiene sentido montar encima la regla de 3 h ni la concentración. Lo que no depende de esa prueba:
- Con más de 20 avisos por lugar, se juntan en uno los de un mismo sitio (mismo punto, radio y llegada/salida) en vez de perder los que
  sobraban sin decir nada (`PlaceGroups.fit`). Con 20 o menos, igual que antes (cada tarea con «Hecho» y «Posponer»).
- Lugares › «iOS vigila X de 20 zonas como mucho» (`lugares-vigilando`), con cuántas no caben si pasa.
- Prueba: `AvisosRevisionTest.masDeVeinteAvisosPorLugarSeJuntanPorSitio`.
- **Pendiente** (tras probarlo en el iPhone): título de Android «Lista de la compra: N productos», `AppData.lastFix` para ordenar por
  cercanía, regla de 3 h con `leaveFiredAt` y la concentración propia de 23 a 7.

## 🆕 Plan completo (10-dic): Familia, cumpleaños y salud (sección 3.3)

Hecho **sin depender de importar los datos de Android** (no los hay): las personas y sus fechas se apuntan a mano en el iPhone.
`AndroidImport.kt` no cambia: lo que trae (fechas en «Personas y acontecimientos») sigue llegando igual y se puede pasar a Familia.

### Qué hay en cada modo

| | A) Dentro de LiveContainer | B) Instalada directamente (SideStore) |
|---|---|---|
| Personas, cumpleaños, acontecimientos, vista «Familia» | Sí | Sí |
| Avisos de los cumpleaños | Sí (notificaciones locales; al tocarlas se abre LiveContainer y hay que elegir AllThis) | Sí (abren AllThis) |
| «Desde Contactos» | Por probar en el iPhone: si no se abre, se escriben los datos a mano | Por probar en el iPhone (no pide permiso; debería funcionar) |
| Foto del carrete | Por probar en el iPhone (es el mismo selector de fotos que el de las cuentas atrás, que tampoco se ha probado en LiveContainer) | Por probar en el iPhone |

Nada de esta tabla se ha probado todavía en el iPhone real: lo de la fila 1 y 2 está probado con las pruebas de escritorio (lógica y
pantallas); los selectores del sistema (Contactos y fotos) solo se pueden comprobar en el teléfono.

### Funciones

- **Personas de la familia** (tipo de registro `member`, en el nodo `family.people`): nombre, parentesco (Pareja, Hijo/a, Madre/padre…),
  fecha de nacimiento opcional **con o sin año** (sin año se guarda «MM-DD» en `Rec.extra["md"]` y no se dice la edad), foto opcional
  (carrete, guardada sin ubicación en `photos/member-…jpg`, entra en la copia), teléfono y nota. Ficha: `MemberEditScreen`
  (`persona-*`); desde el buscador o la lista, una persona abre su ficha.
- **Desde Contactos**: `CNContactPickerViewController` (`ContactPicker` en `ContactsIos.kt`; doble en `ContactsDesktop.kt`). No pide
  permiso: AllThis solo recibe el contacto elegido. Se comprueba `isKeyAvailable` antes de leer cada dato (leer uno que no vino lanza una
  excepción de Objective-C). Trae nombre, cumpleaños (con o sin año), el primer teléfono y la miniatura.
- **Cumpleaños automático**: al guardar una persona con fecha se crea o pone al día una cuenta atrás anual enlazada
  (`CountdownEvent.familyKind = "BIRTHDAY"`, `memberId`), «Cumpleaños de X», tarta, color melocotón, categoría Familia, avisos el día
  antes a las 09:00 y el mismo día (como `FamilyRepository.syncBirthday` de Android). Empieza hoy (no se inventan ciclos pasados, hueco 22);
  al corregir la fecha se congela el historial (`Countdowns.freeze`). El 29-feb se celebra el 28 en años no bisiestos (también sin año:
  la serie se ancla en el último 29-feb). Quitar la fecha manda la cuenta atrás a «Eliminados recientemente»; si se vuelve a poner (o se
  toca «Crearla»), vuelve de allí con su historial en vez de crear otra.
- **Edad que cumple**: en el aviso («Cumpleaños de Lucía (cumple 9)»), en la tarjeta de Cuentas atrás («Cumple 9 · Hijo/a»,
  `familia-cuenta-<id>`) y en Familia.
- **Familia protegida** (Ajustes › Seguridad, nodo `family.people`): sus cumpleaños y acontecimientos son cuentas atrás, pero se tratan
  como de Familia: no salen en el resumen diario, el calendario «AllThis» de Apple, el buscador, el Inicio ni lo reciente
  (`NodeLock.mask`); Cuentas atrás no los enseña (ni el parentesco ni la edad) y dice cuántos hay ocultos (`cuentas-familia-protegida`);
  su aviso dice solo «Cuenta atrás»; en «Eliminados recientemente» se ocultan con Familia. El Calendario de AllThis (pantalla) aún no
  aplica ningún bloqueo por nodo (pasa igual con el resto de secciones; anterior a Familia).
- **Sin avisar dos veces**: la persona no avisa (solo su cuenta atrás). Se enlaza en vez de crear otra una cuenta atrás sin enlazar del
  mismo día y mes, que diga «cumple…» y el nombre como palabras enteras («Cumpleaños de Ana», «Cumple de Ana García»; **no** «Santa Lucía»
  ni «Cumpleaños de Luisa» para Luis), y que sea anual o de una sola vez aún por llegar (si hay varias, primero la del nombre exacto). Las
  fechas «Cumpleaños» de la lista anterior de la misma persona (mismo día y mes, el mismo año si las dos lo tienen, y un nombre que
  contenga al otro como palabras enteras: «Ana» y «Ana García») se marcan al guardarla (`extra["familia"]`, insignia «En Familia»); las
  que lleguen después (importadas o apuntadas) no avisan aunque no estén marcadas (`Family.coveredLegacy`) y «Pasar a Familia» las enlaza
  a la persona que ya hay. Nunca hay dos cuentas atrás enlazadas al mismo cumpleaños: la borrada vuelve de la papelera, y si se recupera
  otra, vuelve sin enlazar y con «Avisos activos» apagado; si una copia trae dos, solo avisa la primera. **No se borra nada.**
- **Acontecimientos enlazados**: aniversario, santo, cita, colegio, vacaciones u otro, de una persona o de todos (`FamilyEventEditScreen`,
  `acontecimiento-*`). Aniversario y santo se repiten cada año; el aniversario dice cuántos años hace. Son cuentas atrás normales (salen en
  Cuentas atrás y en el Calendario) y «Más opciones» abre su ficha completa.
- **Vista «Familia»** (`FamilyScreen`, `familia-*`): próximas fechas del año (cumpleaños con la edad y acontecimientos), pestañas
  Personas / Acontecimientos, «Pasar a Familia» para las fechas antiguas (Cumpleaños → persona; Aniversario/Santo → acontecimiento anual;
  la original se conserva marcada) y enlaces a la lista anterior y a «Regalos y relaciones». Se abre desde su sección (`family.people`).
- **Borrar una persona**: va a «Eliminados recientemente» con su cuenta atrás; sus otros acontecimientos se quedan. Al recuperarla vuelve
  también su cuenta atrás y los acontecimientos vuelven a estar enlazados.
- **Ciclo, manchado (hueco 27)**: en el calendario del ciclo, un «Manchado» solo se pinta como regla si cae dentro de una regla (inicio
  apuntado o días con sangrado), como `CycleScreen` de Android; uno suelto entre reglas ya no. El historial de ciclos (hueco 22) ya estaba.
  Lo que depende de reimportar Android (arreglo del manchado al importar) no se hace: no hay datos que importar.

### Límites

- «Desde Contactos» no se ha probado dentro de LiveContainer; si el selector no aparece, los datos se escriben a mano (lo dice la ficha).
- Los contactos no se sincronizan: se copian una vez al elegirlos. AllThis no lee la agenda entera.
- Sin datos de ejemplo: las personas no tienen `isDemo` y no se crea ninguna de muestra.
- Dos personas distintas con el mismo nombre de pila y el mismo día (p. ej. «Ana» y una fecha antigua «Ana Belén» del mismo día y sin
  año en la persona) se toman por la misma: la fecha antigua deja de avisar. Si pasa, se ve en la lista anterior («Ya avisa su cuenta
  atrás de Familia») y basta con poner el año a la persona.
- «Sé el año» con un cumpleaños sin año: hay que volver a elegir la fecha con su año (lo dice la ficha, `persona-falta-anio`); si no, se
  guarda sin año. Nunca se guarda el 2000 de relleno.

### Código Swift y `project.yml` (se comprueba en la CI)

- Sin Swift nuevo. `iosApp/project.yml`: se añaden `-framework Contacts -framework ContactsUI` a `OTHER_LDFLAGS` (el framework de Kotlin
  es estático). **No hay claves nuevas en Info**: el selector de contactos no pide permiso (no hace falta `NSContactsUsageDescription`).

### Fuentes

- https://developer.apple.com/documentation/contactsui/cncontactpickerviewcontroller (no pide acceso a Contactos; solo el contacto elegido)
- https://developer.apple.com/documentation/contacts/cncontact/iskeyavailable(_:) (comprobar cada dato antes de leerlo)
- https://developer.apple.com/documentation/contacts/cncontact/birthday (cumpleaños sin año: `year` vacío)

Pruebas: `PlanFamiliaTest` (lógica y recorridos de pantalla); `RegistrosTerceraTest` ajustada al manchado suelto.

### Revisión de Familia (dos revisores, 10-dic)

Comprobado uno a uno. Lo real se ha corregido con prueba en `PlanFamiliaRevisionTest` (las 13 fallaban antes del arreglo y pasan después).

| Hallazgo | ¿Real? | Qué se ha hecho |
|---|---|---|
| Con Familia protegida, sus cumpleaños salían en el resumen, el calendario «AllThis», el buscador, el Inicio y lo reciente | Sí | `NodeLock.mask` quita las cuentas atrás con `familyKind` si `family.people` está protegido (`familiaProtegidaNoSaleEnResumenCalendarioNiBuscador`) |
| La tarjeta de Cuentas atrás enseñaba parentesco y edad de la ficha protegida | Sí | Cuentas atrás no enseña las de Familia hasta abrirla con Face ID y dice cuántas hay (`cuentasAtrasNoEnsenaLasDeFamiliaProtegida`) |
| «Santa Lucía» o «Cumpleaños de Luisa» se adoptaban y se renombraban | Sí | `Family.isBirthdayOf`: «cumple…» y el nombre como palabras enteras; primero el nombre exacto (`unSantoDelMismoDiaNoSeEnlaza`, `gemelosCadaUnoConSuCuentaAtras`) |
| Una cuenta atrás de una sola vez del próximo cumpleaños no se enlazaba | Sí | Se enlaza si aún no ha pasado (pasa a anual, conserva sus avisos) (`cuentaAtrasDeUnaSolaVezDelProximoCumpleanosSeEnlaza`) |
| Fechas antiguas que llegan después seguían avisando; «Pasar a Familia» duplicaba la persona | Sí | `Family.coveredLegacy` en `ReminderPlan` y en el resumen del día; `moveToFamily` enlaza a la persona que ya hay (`fechaAntiguaQueLlegaDespuesNoAvisaYSeEnlazaALaPersona`) |
| `legacyDuplicates` exigía el nombre idéntico (no coincidía con lo documentado) | Sí | Mismo criterio de nombre que las cuentas atrás (palabras enteras, uno dentro del otro) y mismo año si los dos lo tienen |
| Dos cuentas atrás enlazadas al mismo cumpleaños (papelera) | Sí | `syncBirthday` recupera la de la papelera; al recuperar otra vuelve sin enlazar y sin avisos; `ReminderPlan` solo avisa una por persona (`laCuentaAtrasBorradaVuelveDeLaPapeleraEnVezDeCrearOtra`, `recuperarOtraCuentaAtrasDelMismoCumpleanosNoAvisaDosVeces`, `dosEnlazadasDeUnaCopiaSoloAvisaUna`) |
| 29-feb sin año anclado en un 28 (y aviso el 28 en bisiestos); `age` sin la regla del 28 | Sí (los dos hallazgos iguales) | Ancla en el último 29-feb; `age` usa el 28 en años no bisiestos (`veintinueveDeFebreroSinAnioCoincideConLaVista`, `edadDeUnNacido29DeFebrero`) |
| «Sé el año» guardaba el 2000 de relleno | Sí | Hasta volver a elegir la fecha se guarda sin año y la ficha lo dice (`seElAnioSinElegirLaFechaNoGuardaElAnio2000`, `contactoSinAnioYConFoto`) |
| Pruebas que no comprobaban lo que decían | Sí | `recorridoDeFamilia` comprueba que el cumpleaños no sale como acontecimiento; nueva `elCumpleanosNoSeEditaComoAcontecimientoLlevaASuFicha`; `personaDesdeElBuscadorAbreSuFicha` pasa por el buscador de verdad; `laListaAntiguaPasaAFamiliaDesdeLaVistaYDejaDeAvisar` comprueba la marca y el aviso; foto de Contactos y «Sé el año» probados |
| Tabla «Qué hay en cada modo» con «Sí» sin probar | Sí | Corregida: Contactos y fotos «Por probar en el iPhone» en los dos modos |
| CHANGELOG, PROGRESS e `IOS_PARITY_MATRIX` sin actualizar | No en esta rama | El encargo de esta ronda prohíbe tocarlos (los actualiza quien junta las ramas). Lo que deben decir: fila `family.people` con personas, cumpleaños enlazado y vista Familia (hueco 18, parcial: sin widget ni Contactos probado); fila de ciclo con el manchado del calendario (hueco 27) |

## Pendiente de probar en el iPhone real

- «Desde Contactos» en Familia, dentro de LiveContainer e instalada directamente (y que llegue la foto y el cumpleaños sin año).
- Aviso de un cumpleaños de Familia con la edad, y que no llegue dos veces si había una fecha en la lista anterior.
- Foto de una persona de Familia (carrete) en los dos modos.
- Con Familia protegida: que el resumen de la mañana y el calendario «AllThis» no digan de quién es el cumpleaños.
- Aviso urgente con una concentración activa (y si llega como urgente sin la capacidad en la firma).
- Aviso por ubicación de una tarea (con el permiso de ubicación «Siempre»).
- Elegir la foto de una cuenta atrás dentro de LiveContainer.
