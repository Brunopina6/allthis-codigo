# Problemas conocidos

- Alarmas, reprogramación, pantalla completa, escáner, lector QR, OCR, dictado y recepción de compartidos **no probados en dispositivo real ni emulador** (sólo compilación y pruebas JVM/Robolectric).
- Escáner de documentos y lector QR requieren Google Play Services (descargan su módulo la primera vez); sin ellos se muestra un mensaje y se puede importar el archivo manualmente.
- OCR: PDF limitado a 15 páginas y 100.000 caracteres; idioma latino (español/inglés).
- Las miniaturas de imagen (Coil) salen en blanco en las capturas Robolectric; pendiente verificar en dispositivo.
- El clasificador de la bandeja no entiende expresiones como «la semana que viene».
- APK universal de 45 MB por el OCR offline empaquetado; usar la APK por ABI (arm64 ≈ 15 MB).
- **IA local:** el motor LiteRT-LM con un modelo real **no se ha probado** (ni en el PC ni en el móvil); las pruebas usan un motor falso. Velocidad, memoria y calidad en español por comprobar en el Redmi. Qwen3 0,6B se equivoca más; Gemma 4 E2B necesita unos 6 GB de RAM. Solo móviles de 64 bits. Los modelos ocupan 0,6–2,4 GB.
- Copias en Google Drive (0.9.4): app publicada en Google Cloud el 5-dic (ver BACKUP_RESTORE.md); solo hay cliente OAuth para la app de prueba `com.allthis.app.debug`. Subida real comprobada en el Redmi el 5-dic; restauración desde Drive aún sin probar. La app de prueba y la real necesitan cada una su ID de cliente Android (paquete + SHA-1). Alternativas reales: copia de Google de Android (≤ 25 MB) y «Exportar copia…» a Drive.
- Huella, bloqueo, bóveda con autenticación real, copias automáticas y copia de Google **no probados en dispositivo** (no hay emulador en el entorno).
- Base de datos sin SQLCipher: evaluado y planificado para la fase 8 con migración segura (ver SECURITY.md).
- Si se pierde la contraseña de recuperación, las copias no se pueden abrir.
- Release firmada con clave debug: sólo para pruebas.
- Marca «AllThis» pendiente de verificación antes de cualquier publicación comercial.
- **Detección de gastos (Kutxabank, KutxabankPay, Google Wallet):** los analizadores se basan en formatos típicos de aviso; **no se han verificado con notificaciones reales**. Si un aviso no trae el comercio, el gasto queda «por revisar». Algunos bancos no ponen el importe en la notificación: entonces no se puede detectar.
- NotificationListenerService, alertas de presupuesto, recordatorios de suscripción y OCR de tickets/nóminas **no probados en dispositivo**.
- OCR de tickets y nóminas: depende del formato de cada comercio/empresa; siempre se muestra para revisar antes de guardar.
- El cálculo de préstamos es una estimación (sistema francés); el banco puede redondear distinto. Las horas extra y la jornada mensual son estimaciones; la nómina manda.
- Widgets: aún no existen (fase 7).
- La comparación de precios solo usa tus propios tickets (sin datos de internet).
- **Gasolineras:** el Ministerio cambió la dirección del servicio en 2026; la antigua responde 503. La app usa `energia.serviciosmin.gob.es` (verificada con una descarga real el 4-12-2026) y la antigua como respaldo. Si ambas fallan se muestran los últimos precios descargados con su fecha, nunca como actuales.
- **Puntos de recarga:** los servidores públicos de Overpass se saturan a menudo (502/504) y pueden tardar ~50 s; se prueban tres servidores y un reintento. Potencia, conectores y precio solo aparecen si están etiquetados en OSM; muchos puntos no publican precio. No hay disponibilidad en tiempo real.
- **Mapa:** teselas de OpenStreetMap (uso moderado según su política, caché local de 60 MB). Requiere Internet; sin conexión solo se ve lo ya cacheado.
- **Geovallas:** dependen de Google Play Services y del permiso «todo el tiempo»; Android puede retrasar el aviso unos minutos y en Xiaomi/HyperOS hay que quitar la restricción de batería. Máximo 100 lugares. **No probadas en dispositivo.**
- La ITV y los mantenimientos son estimaciones; mandan la tarjeta ITV y el libro del vehículo.
- La lista de la compra sugiere por frecuencia solo con 3 compras o más; el coste estimado usa tus tickets.
- **Releases:** desde el 5-dic existe el secreto `ALLTHIS_TEST_KEYSTORE_B64`; el workflow publica la pre-release cuando hay `docs/releases/v<versión>.md`. La clave de pruebas vive en un contenedor efímero: hay que guardarla.
- **Días restantes:** la cuenta muestra días completos de 24 h hasta la hora del acontecimiento (el 4 de diciembre a las 10:00 faltan 141 días y 14 h para el 25 de abril a las 00:00, aunque en el calendario sean 142 fechas). Es intencionado y coincide con el detalle días/horas/min.
- **Cápsula:** al pasar de 366 a 365 días restantes cambia la escala (de 2 años a 1) y el llenado baja de ~50 % a 0 %; es la regla pedida (escala por años completos).
- **Pruebas en Windows (causas comprobadas el 2026-12-05):**
  - `MigrationTest`: falla en `androidx.sqlite.driver.SupportSQLiteDriver.open` (sqlite-framework-android 2.6.1). La librería compara `fileName.substringAfterLast('/')` con el nombre de la base de datos, y Robolectric en Windows da rutas con ``. Error: «This driver is configured to open a database named 'mig5.db' but 'C:…databasesmig5.db' was requested». Es de la librería y del entorno (Android y Linux usan `/`). No se desactiva la prueba; la referencia es la CI de Linux.
  - `BackupEngineTest` (3 casos): **corregido**. `BackupEngine.relativeToFiles` suponía `/` como separador; con rutas `C:…iles…` la foto se descartaba de la copia. Ahora normaliza con `File.separatorChar`, que en Android es `/` (sin cambio de comportamiento). Las 3 pruebas pasan en Windows.
- **iPhone (19-dic):** el fallo suelto de `FotoARealidadTest` sigue sin reproducirse (320 repeticiones aisladas y 7 pasadas en grupo); si
  vuelve, la prueba escribe qué había en pantalla. En los registros, «6.5» con punto se lee como 65: con coma va bien. En la hora
  repetida del cambio de octubre (02–03 h), la hora local de un autobús es ambigua. Nada del 19-dic está compilado para iOS.
- **iPhone (18-dic):** `RemindersBackupTest` falla si se ejecuta sola (la app activa los avisos al arrancar si ya hay permiso y la
  prueba los apaga); junto al resto pasa. `FotoARealidadTest.pantallaGaleriaPropoponeYOrganiza` falló 1 vez de 6 al buscar el
  mensaje del resultado en la lista; no se ha reproducido. Ninguna de las novedades del 18-dic está compilada para iOS.
- **«Volver» en Movilidad:** una vez no respondió en el Redmi tras usar la calculadora; no se ha podido reproducir.
- **Copias en 0.6.0–0.9.2:** «Exportar copia…» no actualizaba la copia interna. Quien exportaba y luego usaba «Restaurar la copia interna» recuperaba una copia anterior (visto el 5-dic: no volvieron los cumpleaños). Corregido en 0.9.3. Con la versión antigua: restaurar desde el archivo exportado, o pulsar «Hacer copia ahora» antes. «Deshacer la última restauración» devuelve los datos de justo antes de restaurar.
- **Avisos en Xiaomi (MIUI/HyperOS):** comprobado en un Redmi (5-dic). Si la app se cierra a la fuerza o el sistema la mata, MIUI puede impedir que arranque cuando llega la alarma («proc frequent died») y el aviso se pierde. Para que los avisos lleguen siempre: activar «Inicio automático» y quitar la restricción de batería de AllThis. Sin el permiso de alarmas exactas, los avisos llegan entre 40 s y unos minutos tarde. Con el permiso y la app en segundo plano, el aviso llegó a su hora.
