# Device Tools en el iPhone: cobertura frente a atvTools y «Optimizar mi TV»

16-dic-2026, para la 0.16.0. **Nada de esto se ha probado en un televisor real**: todo está comprobado contra un TV simulado (`FakeAdbServer`),
que habla el protocolo ADB de verdad. Cada fabricante puede rechazar alguna orden; cuando pasa, la app lo dice.

- **atvTools** (App Store 1661419573): solo se ha leído su ficha pública. No se ha usado su código, sus textos ni sus imágenes.
- **cleanyourtv** (`Gathin23/cleanyourtv`, licencia MIT): se ha estudiado cómo trabaja. No se ha copiado código ni sus listas por modelo.

## Matriz

| Función de atvTools | AllThis (0.16.0 y lo añadido el 19-dic) | Prueba |
|---|---|---|
| Buscar equipos en la red | Sí, por sus anuncios (Bonjour). No se barren puertos | `CyberlabRevisionTest`, `OptimizarTvTest` |
| Emparejar con código (Android 11+) | Sí, desde antes | `AdbPairingTest` |
| Equipos favoritos, editar | Sí: favorito primero; se edita nombre y dirección sin perder la clave | `editarFavoritoYOlvidarConCambiosPendientes` |
| Reconectar | Sí: un intento solo tras un corte, sin repetir la orden. Si cambió de puerto, se arregla solo; si cambió de IP, se pregunta | `cambioDePuertoSeArreglaSolo`, `cambioDeIpSePregunta`, `corteAMitad…` |
| Mando, cruceta, volumen | Sí | `flujoDePantalla` |
| Números, canales, fuente, guía, reproducción, encender y apagar pantalla, pulsación larga | Sí. Cada TV decide qué teclas atiende | Reglas probadas; efecto sin probar |
| Ratón | **Parcial**: se toca un punto de la última captura. No hay puntero en directo | `tocarBorrarDatosYVaciarTemporales` |
| Teclado y pegar texto | Sí, solo letras sin acentos (límite de `input text`) | `flujoDePantalla` |
| Apps: abrir, cerrar, desinstalar, instalar APK | Sí, con confirmación | `flujoDePantalla` |
| Apps: filtros, tamaños, en marcha | Sí | `aplicacionesPermisosYApk` |
| Permisos de apps | Sí, los que Android deja dar o quitar, uno a uno | `aplicacionesPermisosYApk` |
| Desactivar y activar apps | Sí, con historial y marcha atrás | `aplicacionesPermisosYApk` |
| Borrar datos de una app | Sí, solo de las instaladas por la persona | `tocarBorrarDatosYVaciarTemporales` |
| Copiar el APK | Sí. Si viene en varias partes se avisa y no se copia | `aplicacionesPermisosYApk` |
| Vaciar temporales de todas | Sí; dice cuánto se ha liberado de verdad | `tocarBorrarDatosYVaciarTemporales` |
| Archivos: ver, traer, enviar, crear, renombrar, borrar | Sí, en la memoria del TV y USB. Máximo 100 MB al traer. Nunca se escribe encima | `archivosVer…`, `enviarNoPisaLoQueHabia` |
| Archivos: copiar y mover entre carpetas | Sí, archivos sueltos (19-dic). Se compara el tamaño antes de borrar el original. Carpetas enteras, no | `copiarYMoverEntreCarpetas`, `moverConCorteConservaElOriginal` |
| Archivos: raíz del sistema | **No**, a propósito | `rutasNombresYOrdenesCerradas` |
| Captura | Sí | `flujoDePantalla` |
| Grabar la pantalla | Sí: 10, 30 o 60 s, sin sonido. Lo protegido sale negro | `grabacionSeTraeYNoDejaRestos` |
| CPU, memoria, disco, temperatura, red | Sí | `DeviceMonitorTest`, `redMedida…` |
| Reiniciar | Sí, con confirmación | `flujoDePantalla` (cancelar) |
| Consola libre | **No**, a propósito: solo órdenes de una lista cerrada | `rutasNombresYOrdenesCerradas` |
| Duplicar la pantalla en directo | **No**: hace falta un descodificador de vídeo en Swift | — |
| XAPK, APKM y APK por partes | **No** | — |
| Lista de canales, salvapantallas, actividad en directo | **No** | — |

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
1. Conectar, cortar el Wi-Fi del TV y ver si vuelve solo. Apagar y encender la «Depuración inalámbrica» (cambia el puerto).
2. Teclas nuevas, toque sobre la captura y grabación de 10 s.
3. Traer y enviar una foto; crear, renombrar y borrar una carpeta de prueba; copiar y mover una foto de prueba al USB.
4. Optimizar: mirar el diagnóstico, aplicar **un solo cambio** de poco riesgo, reiniciar el TV y restaurarlo.
5. Animaciones: cambiar, comprobar y «Dejarlo como estaba».
