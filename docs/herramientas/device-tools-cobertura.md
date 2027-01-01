# Device Tools en el iPhone: cobertura frente a atvTools y «Optimizar mi TV»

16-dic-2026, para la 0.16.0; ampliada el 19-dic con la ficha y el historial oficiales completos de atvTools (hasta la 1.7.1, del 5-dic-2026). **Nada de esto se ha probado en un televisor real**: todo está comprobado contra un TV simulado (`FakeAdbServer`),
que habla el protocolo ADB de verdad. Cada fabricante puede rechazar alguna orden; cuando pasa, la app lo dice.

- **atvTools** (App Store 1661419573): solo se ha leído su ficha pública. No se ha usado su código, sus textos ni sus imágenes.
- **scrcpy** (Genymobile, Apache 2.0): se usa su programa oficial 5.1 para el TV. Ver «Pantalla en directo y ratón».
- **cleanyourtv** (`Gathin23/cleanyourtv`, licencia MIT): se ha estudiado cómo trabaja. No se ha copiado código ni sus listas por modelo.

## Matriz

Estados: **Simulado** = probado contra el TV simulado. **Parcial** = falta algo, y se dice qué. **Bloqueado** = no se puede hacer aquí. **Ninguna función está
probada en un televisor real**, así que ninguna cuenta todavía como igual a atvTools.

| Función de atvTools | AllThis (0.16.0 y lo añadido el 19-dic) | Estado | Prueba |
|---|---|---|---|
| Buscar equipos en la red, también al entrar | Sí, por sus anuncios (Bonjour), con permiso la primera vez. Último conectado, detectados y guardados con su estado. No se barren puertos ni se conecta solo. **Diferencia:** un TV que no se anuncia no sale; hay que poner su IP | Parcial, simulado | `TvEntradaTest`, `CyberlabRevisionTest`, `OptimizarTvTest` |
| Emparejar con código (Android 11+) | Sí, desde antes | Simulado | `AdbPairingTest` |
| Equipos favoritos, editar | Sí: favorito primero; se edita nombre y dirección sin perder la clave | Simulado | `editarFavoritoYOlvidarConCambiosPendientes` |
| Reconectar | Sí: un intento solo tras un corte, sin repetir la orden. Si cambió de puerto, se arregla solo; si cambió de IP, se pregunta | Simulado | `cambioDePuertoSeArreglaSolo`, `cambioDeIpSePregunta`, `corteAMitad…` |
| Mando, cruceta, volumen, siempre a mano desde cualquier pestaña | Sí (19-dic): barra fija que no tapa la lista, cruceta, panel de gestos y ratón | Simulado | `flujoDePantalla`, `mandoSiempreAManoSinTaparLaLista`, `gestosMandanTeclas` |
| Números, canales, fuente, guía, reproducción, encender y apagar pantalla, pulsación larga | Sí. Cada TV decide qué teclas atiende | Simulado (la orden, no su efecto) | Reglas probadas; efecto sin probar |
| Ratón con puntero, como uno físico (1.4.0 y 1.5.0) | Sí (19-dic), en el mando: mover, clic, clic secundario, rueda, banda lateral y arrastrar. Necesita que el TV deje usar `/dev/uhid` | Simulado | `ratonSinVideoYSinPerderMovimiento`, `panelDelRatonYToquesEnLaImagen` |
| Ratón: arrastrar con el botón apretado (1.6.0) | Sí: «Arrastrar» o dejar el dedo quieto. Al salir se suelta solo | Simulado | `panelDelRatonYToquesEnLaImagen`, `alSalirSeSueltaElBotonYElDedo` |
| Tocar un punto de la última captura | Sí | Simulado | `tocarBorrarDatosYVaciarTemporales` |
| Leer y cambiar el texto que ya hay en el TV (1.4.3) | Sí (19-dic), el campo que tiene el cursor. Antes de cambiarlo se vuelve a mirar. Las contraseñas no se leen. Con un vídeo en marcha, Android puede no dejar leer | Simulado | `leerYCambiarElTextoDelTv`, `lasContrasenasNoSeLeen` |
| Teclado y pegar texto, con tildes, ñ y emojis | Sí (19-dic). Lo especial se pega con scrcpy por el portapapeles del TV, que se vacía después. Android 7 o posterior; una letra cada vez mientras se escribe, no | Simulado | `textoConTildesSePegaYElPortapapelesQuedaVacio`, `flujoDePantalla` |
| Apps: abrir, cerrar, desinstalar, instalar APK | Sí, con confirmación | Simulado | `flujoDePantalla` |
| Apps: nombre, versión, filtros (en marcha, desactivadas, del sistema), tamaños | Sí. El nombre real lo lee el programa de scrcpy; si no puede, sale el nombre interno. Los iconos, aparte | Parcial, simulado | `aplicacionesPermisosYApk`, `appsConNombreVersionYDelSistema` |
| Permisos de apps | Sí, los que Android deja dar o quitar, uno a uno | Simulado | `aplicacionesPermisosYApk` |
| Desactivar y activar apps | Sí, con historial y marcha atrás | Simulado | `aplicacionesPermisosYApk` |
| Borrar datos de una app | Sí, solo de las instaladas por la persona | Simulado | `tocarBorrarDatosYVaciarTemporales` |
| Copiar la aplicación al iPhone | Sí. Si viene en varias partes sale un APKS con todas (19-dic) | Simulado | `aplicacionesPermisosYApk` |
| Vaciar temporales de todas | Sí; dice cuánto se ha liberado de verdad | Simulado | `tocarBorrarDatosYVaciarTemporales` |
| Archivos: ver, traer, enviar, crear, renombrar, borrar | Sí, en la memoria del TV y USB. Máximo 100 MB al traer. Nunca se escribe encima | Simulado | `archivosVer…`, `enviarNoPisaLoQueHabia` |
| Archivos: copiar y mover entre carpetas | Sí, archivos sueltos (19-dic). Se compara el contenido dos veces antes de borrar el original. Carpetas enteras, no | Parcial, simulado | `copiarYMoverEntreCarpetas`, `moverConCorteConservaElOriginal` y las de cambios a mitad |
| Archivos: raíz del sistema | Sí (19-dic), solo mirar y traer. **Diferencia:** no se puede cambiar nada ahí, a propósito | Parcial, simulado | `elSistemaSoloSeMira` |
| Captura, guardar en Fotos y copiar (1.6.0) | Sí (19-dic), con permiso solo para añadir | Simulado; la parte del iPhone solo compila | `flujoDePantalla`, `guardarCopiarYVibrar` |
| Grabar la pantalla y guardarla en Fotos | Sí: 10, 30 o 60 s, sin sonido. Lo protegido sale negro | Simulado; la parte del iPhone solo compila | `grabacionSeTraeYNoDejaRestos`, `guardarCopiarYVibrar` |
| CPU, memoria, disco, temperatura, red | Sí | Simulado | `DeviceMonitorTest`, `redMedida…` |
| Reiniciar | Sí, con confirmación | Simulado | `flujoDePantalla` (cancelar) |
| Consola libre | Sí (19-dic), apagada en cada conexión: se acepta un aviso, y se enseña y pregunta cada orden. Nada se guarda; al cortarse o cambiar de TV, los avisos abiertos dejan de valer y hay que autorizarla otra vez | Simulado | `laConsolaLibrePreguntaCadaOrdenYSeApagaAlDesconectar`, `unaConfirmacionViejaNoVale…` |
| Duplicar la pantalla en directo (1.7.0) | Sí (19-dic), con toques y sin sonido. **El vídeo compila para iPhone, pero no se ha visto funcionar** | Simulado; la parte del iPhone solo compila | `pantallaDePuntaAPunta`, `trasUnFalloEsperaAlSiguienteCuadroCompleto`, `falloClaro`, `loAtrasadoDeUnTvNoLlegaAlSiguiente`, `cambiosSeguidosDejanSoloElUltimo` |
| XAPK, APKM, APKS y APK por partes | Sí (19-dic): solo las partes del procesador del TV, y los datos OBB. Se instala todo o nada. Los APKM cifrados y los de bundletool, no | Simulado | `xapkInstalaSoloLasPartesDelTvYSusDatos`, `unaParteRechazadaNoDejaNadaAMedias`, `paqueteParaOtroProcesadorODanado` |
| Lista de canales del TV (1.4.0, Android 8+) | Sí (19-dic): leerlos y abrirlos. Muchos TV no dejan leerlos por ADB; entonces se dice | Simulado | `canalesOrdenadosSinRecomendacionesYSalvapantallas` |
| Controlar lo que se está reproduciendo, con título (1.5.0 y 1.6.0) | Sí (19-dic): título, aplicación y si está en marcha, sin pedir acceso a las notificaciones. Se actualiza al pulsar; sin carátula ni barra de tiempo | Parcial, simulado | `queSuenaEnLosDosFormatosDeAndroid` |
| Salvapantallas y dormir (1.6.0) | Sí (19-dic) | Simulado | `canalesOrdenadosSinRecomendacionesYSalvapantallas` |
| Actividad en directo en el iPhone (1.5.0) | **No.** Necesita una extensión con su propio identificador y firma, y dentro de LiveContainer no funcionaría | Bloqueado | — |
| Vibración al pulsar (1.1.0) | Sí, si «Respuesta háptica» está encendida en Ajustes | Simulado | `guardarCopiarYVibrar` |
| Iconos de las aplicaciones | Sí (20-dic): se sacan de cada aplicación trayendo solo los trozos que hacen falta. Los dibujados con vectores se quedan sin imagen | Simulado | `iconoPorCapasConSuColorYLosDibujadosSeQuedanSinImagen` |

### Historial oficial de atvTools, por versiones

| Versión | Qué añadió | AllThis |
|---|---|---|
| 1.1.0 | Pestaña Apps, captura, vibración, botón de encendido | Sí |
| 1.2.x | Información, archivos, permisos, búsqueda automática, teclado numérico | Sí |
| 1.3.0 | Grabar la pantalla, cruceta | Sí |
| 1.4.0 | Ratón, canales, tamaño y apps en marcha | Sí |
| 1.4.3 | Código de emparejamiento, leer y cambiar texto | Sí |
| 1.4.5–1.4.8 | XAPK y APKM (experimental), copiar, mover y renombrar, carpeta raíz, equipos guardados | Sí; la raíz, solo mirar; carpetas enteras no se copian |
| 1.5.0–1.5.1 | Control multimedia, escribir con el teclado, ratón como uno físico, actividad en directo, buscar la depuración inalámbrica | Sí, menos la actividad en directo |
| 1.6.0 | Guardar en Fotos, copiar captura, filtros, salvapantallas y dormir, gestos | Sí |
| 1.7.0–1.7.1 | Pantalla en directo | Sí, sin probar en aparatos reales |

## Rediseño pedido por Bruno (30-dic): Estado, Mando y Herramientas

Siete fotos de referencia, solo en local. Sustituyen la propuesta del 29-dic. Misma distribución, con textos en español, fondo degradado azul/naranja y claro u oscuro según el tema.
Bruno confirma que Device Tools funciona con su TV; eso no valida cada función.

Aprobado por Bruno el 31-dic, con blanco como tercer fondo, y puesto en la app. Probado contra el TV simulado; en iPhone y en un TV real, pendiente.

| De las fotos | En la app | Límite |
|---|---|---|
| Cruceta, teclas, multimedia, teclado, encendido | Sí | Encender solo funciona si el TV sigue en la red en reposo |
| Volumen | Ruleta de marcas, una pulsación por marca, con −, + y Silenciar. Lo que se gira deprisa se junta en una orden | No enseña nivel: el TV no lo dice |
| Touchpad y ratón | Junto a la cruceta, con la banda lateral | El ratón necesita que el TV admita scrcpy y `/dev/uhid` |
| Micrófono | Dicta con el iPhone y deja el texto para revisarlo y enviarlo | No abre el asistente del TV |
| Milisegundos y aplicación abierta | Medidos al entrar en Estado o al pulsar «Volver a medir» | No se actualizan solos |
| Memoria y almacenamiento | Libre, total y por aplicación, con la hora | Si el TV no lo deja leer, se dice |
| «42/100» | No se ha puesto | Sin notas inventadas |
| Detener una aplicación | En Estado, con confirmación | No se ofrece en lo que el TV necesita |
| Captura, grabar, enviar, instalar, desinstalar | Tarjetas | Como antes |
| Internet desde el móvil | Pasos escritos | iOS no deja encenderlo desde la app. La búsqueda solo mira la Wi-Fi: con el iPhone dando internet hay que escribir la IP |
| Varios TV, emparejar, ajustes, clave ADB | En la lista y en «Equipos», tocando el nombre del TV | — |
| Historial | Aplicaciones desactivadas y activadas | Falta apuntar instalar, desinstalar, archivos y permisos. La pantalla lo dice |
| Pro, comprar, restaurar compra | No | Todo está incluido |

- **Fondos:** azul y naranja, atardecer (de índigo a naranja) y blanco. Se eligen en Ajustes de Device Tools y no cambian el tema de AllThis. El blanco es blanco también con un tema oscuro.
- **Al pulsar:** una vibración breve por toque; en las listas que se deslizan, al soltar. La cruceta se inclina hacia donde se aprieta y el OK se hunde. Los demás solo se oscurecen.
- **Se respetan** «Respuesta háptica» y «Animaciones» de AllThis y «Reducir movimiento» del iPhone (`UIAccessibilityIsReduceMotionEnabled`, iOS 8 o posterior).
- **Se conservan** las confirmaciones y todas las funciones anteriores: las que no están en las fotos van en Herramientas.

## Pantalla en directo y ratón (scrcpy)

**Cómo funciona.** El iPhone abre una segunda conexión ADB con el mismo equipo y la misma clave, copia el programa en `/data/local/tmp`, lo arranca con
una orden cerrada y habla con él por dos canales: vídeo H.264 y órdenes. El mando sigue por su conexión. Al parar, cambiar de pestaña o salir, se cierra.

**Revisión del programa.**
- Origen: `scrcpy-server-v5.1`, de la publicación oficial de Genymobile en GitHub. 734.514 bytes, SHA-256
  `7adb82c9634e015df3b34d7eef44a2a0fde4cd2a5d302a886e438e47f15c1739`, igual que el de su `SHA256SUMS.txt`. Va sin cambios dentro de la app, que
  comprueba la huella cada vez antes de enviarlo.
- Licencia Apache 2.0 (Genymobile y Romain Vimont), sin archivo NOTICE. El texto y los autores están en Ajustes › Licencias.
- No se ha ejecutado ningún script suyo. El lado del iPhone está escrito de nuevo leyendo su código público.
- En el TV corre con los permisos de ADB, no con los de administrador. No se instala, no se queda en marcha y borra su propio archivo al arrancar.
- El portapapeles automático va apagado: por defecto, scrcpy enviaría lo que se copia en el TV. Solo se escribe en él al enviar texto con tildes, y se vacía.
- Al arrancar enciende la pantalla del TV si estaba apagada.

**Compatibilidad.** Android 5 o posterior en el TV; iOS 17 en el iPhone (`AVSampleBufferVideoRenderer`). Lo protegido sale negro. Si el TV no deja el
ratón, la app lo dice.

**Sin comprobar:** que el vídeo se vea en un iPhone, el retraso y el consumo, y cualquier televisor real.

**Siguiente paso posible:** pantalla completa en horizontal, sonido y pedir menos calidad con mala Wi-Fi.

## «Optimizar mi TV»

1. **Diagnóstico, sin cambiar nada.** Versión de Android, si es un televisor, perfil de usuario y qué está usando ahora: pantalla de inicio, teclado,
   entradas y canales, ajustes, accesibilidad, salvapantallas, voz y notificaciones. El resultado es Compatible, Con límites o No compatible.
2. **Qué se ofrece.** El catálogo de siempre y, si se ha podido comprobar todo, las preinstaladas con icono propio que nada está usando. Lo protegido, lo
   que está en uso y lo desconocido no se puede elegir.
3. **Vista previa** con efecto, riesgo, orden exacta y cómo se deshace.
4. **Un permiso por cambio**, apagado de entrada, y una confirmación final.
5. **Antes de aplicar se vuelve a mirar el TV.** Si algo ha empezado a usarse, o el TV no contesta bien a una consulta, no se cambia nada. Lo que ya estaba desactivado no se apunta como cambio de AllThis.
6. **Cada cambio se guarda en el iPhone antes de hacerlo.** Si no se puede guardar, no se hace. Si se corta a mitad, se ofrece restaurarlo.
7. **Después de cada uno** se comprueba el resultado y que la pantalla de inicio sigue ahí; si no, se deshace y se para.
8. **Animaciones:** tres ajustes de Android. Se guarda el valor original y «Dejarlo como estaba» lo devuelve, también si no tenía ninguno.

Las aplicaciones se desactivan (`pm disable-user --user 0`), nunca se desinstalan. Sin root ni particiones.

**No se puede deshacer** (y se avisa antes): borrar archivos, borrar los datos de una app, desinstalar y vaciar temporales.

## Ampliación pedida por Bruno el 31-dic: archivos, apps y control primero

En cola, detrás de la validación en marcha y del fotomontaje de AllEdit. Es un plan: **nada de lo que falta está hecho**, ni promete entrar en la próxima IPA.
«Hecho» quiere decir en el código y contra el TV simulado, no en cualquier TV.

### Regla de diseño (31-dic, pedida por Bruno)

**El diseño aprobado no se toca:** cruceta, touchpad, Ratón, ruleta de volumen con −, + y Silenciar, la forma de pulsar y los tres fondos. Lo nuevo va en Herramientas, en pantallas secundarias o en ajustes avanzados; el mando principal no se recarga.
Las funciones de ahora siguen igual de a mano, y no hay botón hasta que haya función. Lo que cambie algo en un TV real necesita que Bruno lo elija y lo confirme.

**Accesibilidad (1-ene):** las entregas A1 a A4 de `docs/ALLEDIT_PLAN.md` valen también aquí. Solo actúan con el ajuste del iPhone puesto; sin él, el mando y sus tres fondos quedan como están.

### Repaso de los encargos

**Hecho**, **Parcial** (existe una parte), **Pendiente** (se sabe cómo) o **Investigar** (no se sabe si se puede en cada TV). Los límites de cada uno, en las tablas de abajo.

| Encargo | Estado | Entrega | Dónde irá |
|---|---|---|---|
| Diseño aprobado, tres fondos, vibración y pulsaciones | Hecho | — | Mando |
| Dictar un texto para el TV | Hecho | — | Mando |
| Buscar, emparejar, equipos favoritos, una reconexión controlada | Hecho | — | Equipos |
| Archivos: progreso | Hecho | — | Herramientas |
| Archivos: cancelar uno solo | Parcial | T1 | Herramientas |
| Archivos: cola y reintentar | Pendiente | T1 | Herramientas |
| Registro de cambios | Parcial | T1 | Historial |
| Recuperarse de un fallo | Parcial | T1, T2 | Herramientas |
| Apps: búsqueda, versión, permisos y confirmaciones | Hecho | — | Herramientas |
| Comprobar un APK antes de instalarlo | Parcial | T2 | Herramientas |
| Guardar el APK antes de desinstalar o actualizar | Pendiente | T2 | Herramientas |
| Explicar por qué no se instala o no se abre | Pendiente | T2b | Tras el fallo, y en Herramientas |
| Historial de conexiones | Parcial | T3 | Equipos |
| Carpetas favoritas | Pendiente | T3 | Herramientas |
| Elegir los accesos rápidos | Parcial: ya hay aplicaciones favoritas | T3 | Ajustes de Device Tools. Tal como se aprobó hasta que alguien lo cambie; cruceta, touchpad, Ratón y ruleta no se pueden quitar |
| Enviar enlaces | Pendiente | T3 | Herramientas |
| Portapapeles con botones | Parcial; traer lo copiado en el TV, investigar | T3 | Herramientas |
| Capturas con anotaciones | Parcial | T3 | Herramientas, con el editor de AllEdit |
| Macros con confirmación | Pendiente | T4 | Pantalla propia |
| Velocidad de animaciones | Hecho | T5 | Ajustes avanzados |
| Tamaño de letra, densidad, resolución y frecuencia | Investigar, por modelo | T5 | Ajustes avanzados |
| Rendimiento | Parcial; más opciones, investigar por modelo | T5 | Ajustes avanzados |
| Aplicaciones de fábrica: desactivar con vuelta atrás | Hecho; dependencias de cada modelo, investigar | T5 | Optimizar mi TV |
| Overclock | Investigar, solo en papel | T5 | Sin botón |
| Salud: memoria, almacenamiento, temperatura, red y respuesta | Hecho, si el TV lo da | T6 | Estado |
| Informe, recomendaciones y perfiles de ajustes | Pendiente | T6 | Herramientas |
| Anuncios: ajustes de privacidad oficiales | Investigar | Después | Ajustes avanzados |
| Abrir el asistente de voz del TV, ver su nivel de volumen, actividad en directo | No se puede | — | — |

### Qué hay y qué falta

| Pedido | Ya está en el código | Falta |
|---|---|---|
| Archivos: progreso | **Hecho**, de uno en uno | — |
| Archivos: cola | No | Elegir varios, ver la fila, quitar o cambiar el orden. Se lee cada archivo entero en memoria: hay que hacerlo por trozos antes de subir los límites (300 MB al enviar, 100 MB al traer) |
| Archivos: cancelar | **Parcial**: «Cancelar» para todo lo que esté en marcha | Cancelar uno solo, y comprobar que no deja un archivo a medias en el TV |
| Archivos: reintentar | No | Botón «Reintentar» que empieza ese archivo de nuevo, sin pisar nada. Automático, como mucho una vez y solo si se cortó la conexión |
| Apps: búsqueda, versión y permisos | **Hecho**: nombre, filtros, tamaño, versión y permisos que Android deja cambiar | — |
| Antes de instalar un APK | **Parcial**: tipo de archivo, tamaño, huella, confirmación y, en paquetes por partes, el procesador | Leer del APK su nombre, versión, Android mínimo y permisos, y compararlo con lo instalado: nueva, actualización o versión anterior. El TV sigue teniendo la última palabra sobre la firma |
| Confirmaciones | **Hecho**, atadas a la conexión en que se pidieron | Llevarlas a lo nuevo |
| Registro de cambios | **Parcial**: activar y desactivar aplicaciones | Instalar, desinstalar, archivos, permisos y ajustes, con hora y resultado. Sin textos escritos ni contraseñas |
| Recuperarse de un fallo | **Hecho** al mover archivos, instalar por partes y optimizar | Ofrecer guardar el APK antes de desinstalar o actualizar. Guarda la aplicación, no sus datos |
| Favoritos | **Hecho**: equipos y aplicaciones | Carpetas favoritas |
| Historial de conexiones | **Parcial**: última vez de cada equipo | Lista de conexiones y cortes, solo en el iPhone y con botón de borrar |
| Reconexión | **Hecho**: un intento tras un corte, sin repetir la orden; si cambia la IP, pregunta | — |
| Mando personalizable | No | En ajustes: elegir y ordenar los botones de la fila de accesos, por equipo, con «Volver al de siempre». Sin tocar nada, queda como se aprobó; cruceta, touchpad, Ratón y ruleta no cambian |
| Accesos rápidos | **Parcial**: aplicaciones favoritas en el mando | Añadir acciones y macros |
| Enviar texto | **Hecho**, con tildes y emojis | — |
| Enviar enlaces | No | Solo http y https; se enseña la dirección entera y se confirma. Lo abre la aplicación que tenga el TV |
| Portapapeles | **Parcial**: solo para escribir texto con tildes, y se vacía | Botones «Enviar lo copiado» y «Traer lo copiado en el TV». Nunca automático. Lo segundo depende de scrcpy: comprobarlo |
| Capturas con anotaciones | **Parcial**: capturar, guardar y compartir | Abrir la captura en el editor de foto de AllEdit, que ya tiene texto, flechas y dibujo |
| Macros | No | Lista de pasos permitidos: tecla, abrir aplicación, texto y espera. Se ven enteras y se confirman antes de empezar; botón de parar siempre visible; se detienen al primer fallo o corte. Sin consola, instalar, borrar ni desinstalar |

### Orden

| Entrega | Contenido |
|---|---|
| **T1 · Archivos** | Registro de cambios común; envío por trozos; cola; cancelar y reintentar uno |
| **T2 · Apps** | Ficha del APK antes de instalar; comparación con lo instalado; guardar el APK antes de desinstalar o actualizar |
| **T2b · «¿Por qué no se instala o no se abre?»** | Diagnóstico de aplicaciones bloqueadas al instalar o al abrir (abajo) |
| **T3 · Control** | Enlaces, portapapeles, captura al editor, mando y accesos a elegir, carpetas favoritas, historial de conexiones |
| **T4 · Macros** | Tras T3, con sus límites |
| **T5 · Personalizar la TV** | Evaluación por modelo y, después, los ajustes que ese equipo admita (abajo). Va antes que salud |
| **T6 · Salud** | Ya hay memoria, almacenamiento, temperatura, red y tiempo de respuesta cuando el TV los da. Falta un informe para compartir, recomendaciones con su motivo, y perfiles de ajustes que guarden antes el valor de cada uno |
| **Evaluar** | Anuncios: solo ajustes oficiales de privacidad y opciones compatibles, por ejemplo un DNS privado elegido por la persona. No quitará todos, y puede romper aplicaciones |

### T2b · «¿Por qué no se instala o no se abre?» (Fire TV y TV Box propios)

**El caso de Bruno: la aplicación se instala, pero queda bloqueada al abrirla**, con un aviso que ofrece «Desinstalar» o «Cancelar».

**Causa, según el propio aviso (31-dic):** «App desactivada», en SK Tech. Amazon lo atribuye a contenido sin licencia. Se registra como **bloqueo de ejecución por política de contenido**. No es un problema de permisos, de espacio ni de compatibilidad. AllThis recoge lo que dice Amazon; no lo ha comprobado por su cuenta.

- **Qué hará Device Tools:** decir el motivo con esas palabras y ofrecer la información y el soporte de Amazon.
- **Qué no dirá:** que se arregla vaciando la caché o instalándola otra vez. No ofrece saltárselo, y no cambia nada en el TV.
- **Cómo lo sabrá:** está sin comprobar si el TV deja leer por ADB ese aviso o su motivo. Si no, la persona elige «Me sale este aviso» y ve la misma explicación, sin que la app diga que lo ha detectado.
- **Falta saber:** modelo del equipo y versión de su sistema.
- **La app separa dos preguntas:** si está instalada y si se puede abrir. Que la primera salga bien no dice nada de la segunda.
- **Al abrir se mirará, solo leyendo:** si está desactivada, suspendida u oculta para ese perfil; si tiene una pantalla que se pueda abrir en un TV; qué contesta el TV; qué aplicación enseña el aviso; y si se cierra sola, que es un fallo suyo y no un bloqueo. Qué deja leer cada TV está sin comprobar.
- **El resultado** dice lo observado y, aparte, la causa si se sabe: aplicación desactivada, política de contenido, fallo suyo o «no identificada».

**Al instalar:**

Hoy la app enseña el texto que devuelve el TV, casi siempre un código en inglés. Falta explicarlo. El diagnóstico solo lee; se abre tras un fallo o a mano.

| Motivo | Cómo se sabe | Qué se ofrece |
|---|---|---|
| Depuración o permiso de instalar | No conecta, el TV no autoriza al iPhone, o el código lo dice | Los pasos en los ajustes del TV. En Fire TV, «Depuración ADB» y aplicaciones de origen desconocido, en las opciones de desarrollador ([Amazon](https://developer.amazon.com/docs/fire-tv/installing-and-running-your-app.html)) |
| La aplicación no vale para ese TV | Android mínimo o procesador, leídos del APK y del TV | Decir qué versión hace falta |
| Choca con la instalada | Firma distinta o versión anterior | Explicar que habría que desinstalar la otra y que se pierden sus datos. Nunca se hace solo |
| Falta espacio | Espacio libre y código del TV | Enseñar qué ocupa más; borrar, siempre a mano |
| Perfil o control parental | Restricciones del usuario, si el TV las deja leer | Dónde lo cambia quien administra el TV |
| Lo bloquea el fabricante | El TV lo dice, o lo demás está bien y aun así lo rechaza. En el segundo caso se dice «posible», no «seguro» | Tienda oficial, otra aplicación con licencia o soporte del fabricante. Si no hay vía admitida, se dice |
| El TV no usa Android | No responde como Android | Decir que no puede instalar un APK |
| No se sabe | Código desconocido | El texto original, para copiarlo |

- **Lo que ya se sabe, por prensa y sin comprobar en un equipo:** Amazon [bloquea la instalación de algunas aplicaciones](https://www.androidauthority.com/amazon-fire-tv-piracy-apps-block-installs-3637392/) que relaciona con piratería, y sus modelos con Vega OS no usan Android. Un [fallo de Fire TV](https://www.techradar.com/televisions/streaming-devices/has-downloader-stopped-working-on-your-fire-tv-stick-dont-panic-amazon-isnt-killing-sideloading-on-previous-models-and-a-fix-is-on-the-way) también hizo que la lista de permisos saliera vacía: no todo es un bloqueo.
- **En Android certificado:** Google [exigirá desarrolladores verificados](https://android-developers.googleblog.com/2026/03/android-developer-verification.html), por países y con idea de extenderlo en 2027. Dice que [ADB seguirá sirviendo](https://support.google.com/android-developer-console/answer/16561738) para instalar en equipos propios. No consta cómo afecta a los TV.
- **Límites:** no se salta el bloqueo del fabricante, no se cambia el firmware ni se apagan protecciones, y no se promete evitar bloqueos futuros. Nada se instala ni se ajusta sin que Bruno lo pulse.
- **Registro:** hora, paquete, versión y motivo. Sin IP, número de serie, cuentas ni textos.
- **Pruebas:** un caso por motivo contra el TV simulado. Los códigos de un Fire TV de verdad, con el de Bruno.

### T5 · Personalizar y administrar la TV (evaluación por modelo)

**El objetivo que marca Bruno:** cambiar cosas de su TV o TV Box, no más paneles informativos. Lo que un equipo admite solo se sabe probándolo en ese equipo: primero se lee, y no se ofrece lo que no admita.

| Qué | Ya está | Por evaluar en cada modelo | Clase |
|---|---|---|---|
| Velocidad de animaciones | **Hecho**, con vuelta al valor original | Que el modelo la respete | Reversible |
| Escala: tamaño de letra y densidad | No | Órdenes de Android para la densidad y la letra, y si la pantalla de inicio las aguanta | Reversible, con cuidado: puede dejar la pantalla ilegible |
| Resolución y frecuencia | No | Solo las que el equipo anuncie | Reversible, con cuidado: puede dejarla en negro |
| Rendimiento | **Parcial**: detener una aplicación, vaciar temporales | Límite de procesos en segundo plano y ahorro, si existen y se nota al medir | Reversible, si el valor se puede leer antes |
| Aplicaciones de fábrica | **Hecho**: desactivar con vuelta atrás, protegiendo lo que el TV necesita o usa | Dependencias del modelo concreto; nunca en bloque | Reversible: se desactiva, no se borra |
| Quitar del todo una de fábrica, otro sistema, permisos de administrador | No, a propósito | — | Exige root, desbloqueo o firmware propio: fuera |
| Overclock | No | Solo estudiar si es viable y qué límites de temperatura tiene. No se promete que sea seguro ni se hará algo genérico | Exige root o firmware propio |

- **En cada cambio:** se guarda antes el valor de ese momento, se enseña la orden, Bruno lo elige y lo confirma, y se comprueba después. Si no se puede leer el valor anterior, no se ofrece.
- **Los de pantalla vuelven solos** si no se confirma «Se ve bien» en unos segundos. Hay que resolver antes qué pasa si se corta la conexión justo entonces; hasta tenerlo probado no se ofrecen.
- **Desactivar no es borrar**, y guardar el APK no conserva los datos de la aplicación.
- **Hace falta:** modelo y versión de Android de cada equipo de Bruno.

### Límites que no cambian

- Sin root, sin borrar ni desactivar componentes del sistema y sin cambios ocultos. «Optimizar mi TV» sigue protegiendo lo que el equipo necesita o usa.
- **No se puede deshacer:** los temporales vaciados, los datos borrados de una aplicación ni una desinstalación. Con el APK guardado se puede volver a instalar, pero sin sus datos.
- Lo que un TV no deje leer se dice; no se pone un número inventado.
- Nada se envía ni se reintenta solo al entrar.
- Cada entrega: pruebas contra el TV simulado con cortes a mitad, capturas a 320 y 430 con letra al 100 y al 200 %, y lista de lo que Bruno debe probar en su TV.

## Pendiente con un TV propio
0. «En directo»: ver la pantalla, tocar un punto, y usar el ratón del mando. Comprobar que en `/data/local/tmp` del TV no queda ningún `allthis-scrcpy-….jar`.
1. Conectar, cortar el Wi-Fi del TV y ver si vuelve solo. Apagar y encender la «Depuración inalámbrica» (cambia el puerto).
2. Teclas nuevas, toque sobre la captura y grabación de 10 s.
3. Traer y enviar una foto; crear, renombrar y borrar una carpeta de prueba; copiar y mover una foto de prueba al USB.
4. Optimizar: mirar el diagnóstico, aplicar **un solo cambio** de poco riesgo, reiniciar el TV y restaurarlo.
5. Escribir «ñandú» en un buscador; leer y cambiar ese texto; ver qué suena, los canales y el salvapantallas.
6. Instalar un XAPK de confianza, guardar una captura en Fotos y probar `ls /` en la consola libre.
7. Animaciones: cambiar, comprobar y «Dejarlo como estaba».
