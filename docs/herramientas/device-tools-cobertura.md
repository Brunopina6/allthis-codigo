# Device Tools en el iPhone: cobertura frente a atvTools y «Optimizar mi TV»

16-dic-2026, para la 0.16.0; ampliada el 19-dic con la ficha y el historial oficiales completos de atvTools (hasta la 1.7.1, del 5-dic-2026). **Nada de esto se ha probado en un televisor real**: todo está comprobado contra un TV simulado (`FakeAdbServer`),
que habla el protocolo ADB de verdad. Cada fabricante puede rechazar alguna orden; cuando pasa, la app lo dice.

- **atvTools** (App Store 1661419573): solo se ha leído su ficha pública. No se ha usado su código, sus textos ni sus imágenes.
- **scrcpy** (Genymobile, Apache 2.0): se usa su programa oficial 5.1 para el TV. Ver «Pantalla en directo y ratón».
- **cleanyourtv** (`Gathin23/cleanyourtv`, licencia MIT): se ha estudiado cómo trabaja. No se ha copiado código ni sus listas por modelo.

## Matriz

| Función de atvTools | AllThis (0.16.0 y lo añadido el 19-dic) | Prueba |
|---|---|---|
| Buscar equipos en la red, también al entrar | Sí, por sus anuncios (Bonjour), con permiso la primera vez. Último conectado, detectados y guardados con su estado. No se barren puertos ni se conecta solo. **Diferencia:** un TV que no se anuncia no sale; hay que poner su IP | `TvEntradaTest`, `CyberlabRevisionTest`, `OptimizarTvTest` |
| Emparejar con código (Android 11+) | Sí, desde antes | `AdbPairingTest` |
| Equipos favoritos, editar | Sí: favorito primero; se edita nombre y dirección sin perder la clave | `editarFavoritoYOlvidarConCambiosPendientes` |
| Reconectar | Sí: un intento solo tras un corte, sin repetir la orden. Si cambió de puerto, se arregla solo; si cambió de IP, se pregunta | `cambioDePuertoSeArreglaSolo`, `cambioDeIpSePregunta`, `corteAMitad…` |
| Mando, cruceta, volumen, siempre a mano desde cualquier pestaña | Sí (19-dic): barra fija que no tapa la lista, cruceta, panel de gestos y ratón | `flujoDePantalla`, `mandoSiempreAManoSinTaparLaLista`, `gestosMandanTeclas` |
| Números, canales, fuente, guía, reproducción, encender y apagar pantalla, pulsación larga | Sí. Cada TV decide qué teclas atiende | Reglas probadas; efecto sin probar |
| Ratón con puntero, como uno físico (1.4.0 y 1.5.0) | Sí (19-dic), en el mando: mover, clic, clic secundario, rueda, banda lateral y arrastrar. Necesita que el TV deje usar `/dev/uhid` | `ratonSinVideoYSinPerderMovimiento`, `panelDelRatonYToquesEnLaImagen` |
| Ratón: arrastrar con el botón apretado (1.6.0) | Sí: «Arrastrar» o dejar el dedo quieto. Al salir se suelta solo | `panelDelRatonYToquesEnLaImagen`, `alSalirSeSueltaElBotonYElDedo` |
| Tocar un punto de la última captura | Sí | `tocarBorrarDatosYVaciarTemporales` |
| Leer y cambiar el texto que ya hay en el TV (1.4.3) | **No** | — |
| Teclado y pegar texto | Sí, solo letras sin acentos (límite de `input text`) | `flujoDePantalla` |
| Apps: abrir, cerrar, desinstalar, instalar APK | Sí, con confirmación | `flujoDePantalla` |
| Apps: nombre, versión, filtros (en marcha, desactivadas, del sistema), tamaños | Sí. El nombre real lo lee el programa de scrcpy; si no puede, sale el nombre interno. Sin iconos | `aplicacionesPermisosYApk`, `appsConNombreVersionYDelSistema` |
| Permisos de apps | Sí, los que Android deja dar o quitar, uno a uno | `aplicacionesPermisosYApk` |
| Desactivar y activar apps | Sí, con historial y marcha atrás | `aplicacionesPermisosYApk` |
| Borrar datos de una app | Sí, solo de las instaladas por la persona | `tocarBorrarDatosYVaciarTemporales` |
| Copiar el APK | Sí. Si viene en varias partes se avisa y no se copia | `aplicacionesPermisosYApk` |
| Vaciar temporales de todas | Sí; dice cuánto se ha liberado de verdad | `tocarBorrarDatosYVaciarTemporales` |
| Archivos: ver, traer, enviar, crear, renombrar, borrar | Sí, en la memoria del TV y USB. Máximo 100 MB al traer. Nunca se escribe encima | `archivosVer…`, `enviarNoPisaLoQueHabia` |
| Archivos: copiar y mover entre carpetas | Sí, archivos sueltos (19-dic). Se compara el contenido dos veces antes de borrar el original. Carpetas enteras, no | `copiarYMoverEntreCarpetas`, `moverConCorteConservaElOriginal` y las de cambios a mitad |
| Archivos: raíz del sistema | **No**, a propósito | `rutasNombresYOrdenesCerradas` |
| Captura | Sí. Se comparte con el menú de iOS, que ofrece guardar en Fotos y copiar | `flujoDePantalla` |
| Grabar la pantalla | Sí: 10, 30 o 60 s, sin sonido. Lo protegido sale negro | `grabacionSeTraeYNoDejaRestos` |
| CPU, memoria, disco, temperatura, red | Sí | `DeviceMonitorTest`, `redMedida…` |
| Reiniciar | Sí, con confirmación | `flujoDePantalla` (cancelar) |
| Consola libre | **No**, a propósito: solo órdenes de una lista cerrada | `rutasNombresYOrdenesCerradas` |
| Duplicar la pantalla en directo (1.7.0) | Sí (19-dic), con toques y sin sonido. **El vídeo compila para iPhone, pero no se ha visto funcionar** | `pantallaDePuntaAPunta`, `trasUnFalloEsperaAlSiguienteCuadroCompleto`, `falloClaro`, `loAtrasadoDeUnTvNoLlegaAlSiguiente`, `cambiosSeguidosDejanSoloElUltimo` |
| XAPK, APKM y APK por partes | **No** | — |
| Lista de canales del TV (1.4.0, Android 8+) | **No** | — |
| Controlar lo que se está reproduciendo, con título (1.5.0 y 1.6.0) | **Parcial**: teclas de reproducción; no se lee qué suena, porque exige acceso a las notificaciones del TV | Reglas de teclas |
| Salvapantallas y dormir (1.6.0) | **Parcial**: encender y apagar la pantalla desde el mando. No hay botón de salvapantallas | — |
| Actividad en directo en el iPhone (1.5.0) | **No** | — |

### Historial oficial de atvTools, por versiones

| Versión | Qué añadió | AllThis |
|---|---|---|
| 1.1.0 | Pestaña Apps, captura, vibración, botón de encendido | Sí, menos la vibración, que no se ha revisado |
| 1.2.x | Información, archivos, permisos, búsqueda automática, teclado numérico | Sí |
| 1.3.0 | Grabar la pantalla, cruceta | Sí |
| 1.4.0 | Ratón, canales, tamaño y apps en marcha | Sí, menos la lista de canales |
| 1.4.3 | Código de emparejamiento, leer y cambiar texto | Emparejamiento sí; texto no |
| 1.4.5–1.4.8 | XAPK y APKM (experimental), copiar, mover y renombrar, carpeta raíz, equipos guardados | Archivos y equipos sí; XAPK y raíz no |
| 1.5.0–1.5.1 | Control multimedia, escribir con el teclado, ratón como uno físico, actividad en directo, buscar la depuración inalámbrica | Ratón, teclado y búsqueda sí; lo demás, parcial o no |
| 1.6.0 | Guardar en Fotos, copiar captura, filtros, salvapantallas y dormir, gestos | Filtros sí; lo demás, arriba |
| 1.7.0–1.7.1 | Pantalla en directo | Sí, sin probar en aparatos reales |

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
- El portapapeles automático va apagado: por defecto, scrcpy enviaría lo que se copia en el TV.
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

## Pendiente con un TV propio
0. «En directo»: ver la pantalla, tocar un punto, y usar el ratón del mando. Comprobar que en `/data/local/tmp` del TV no queda ningún `allthis-scrcpy-….jar`.
1. Conectar, cortar el Wi-Fi del TV y ver si vuelve solo. Apagar y encender la «Depuración inalámbrica» (cambia el puerto).
2. Teclas nuevas, toque sobre la captura y grabación de 10 s.
3. Traer y enviar una foto; crear, renombrar y borrar una carpeta de prueba; copiar y mover una foto de prueba al USB.
4. Optimizar: mirar el diagnóstico, aplicar **un solo cambio** de poco riesgo, reiniciar el TV y restaurarlo.
5. Animaciones: cambiar, comprobar y «Dejarlo como estaba».
