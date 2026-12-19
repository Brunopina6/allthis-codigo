# AllThis para iPhone 0.15.0: versión candidata (15-dic-2026)

Rama `ios`, versión de prueba. **Nada de lo nuevo se ha probado todavía en un iPhone**: lo que sigue sale de pruebas en Windows y de
compilar el código de iOS. El detalle de cada cambio está en `CHANGELOG.md`, sección «iPhone, en desarrollo».

## 1. Resultados de pruebas
Los resultados de cada pasada están en `PROGRESS.md` («15-dic-2026 · Operación Premium»).

## 2. Incidencias resueltas
| Gravedad | Qué pasaba |
|---|---|
| Alta | (19-dic) Un número que no se entendía («11,99 al mes») borraba el precio, los kilómetros, el sueldo o las tarifas ya guardados |
| Alta | (19-dic) Device Tools: al mover un archivo del televisor, se borraba el original si cambiaba durante la copia o si otra aplicación creaba uno igual en el destino |
| Media | (19-dic) A mi alrededor: la ficha de otro lugar se abría desplazada, sin verse el nombre, y volvía sola al quitar un filtro |
| Baja | (19-dic) Neón, Amatista y Azul: raya en el fondo justo debajo de la hora |
| Alta | (19-dic) Restaurar o importar decía «Importado» sin haber guardado, y recuperar podía acabar pisando las copias diarias buenas |
| Alta | (19-dic) Al cambiar una foto sin espacio libre, se borraba la antigua aunque el cambio no se hubiera guardado |
| Media | (19-dic) Lo añadido a la compra desde Siri con la app cerrada no llegaba al aviso «Al salir de casa» |
| Media | (19-dic) «6.5» con punto se guardaba como 65 en los registros |
| Alta | (19-dic) En «Foto a realidad», un fallo al guardar no se podía recuperar sin riesgo de duplicar |
| Media | (19-dic) Transporte perdía salidas al cruzar la medianoche, fallaba con el cambio de hora y llamaba «En directo» a datos viejos |
| Crítica | Un importe con espacio duro («1,30 €») se leía como «sin importe» y el pago se perdía. Encaja con los pagos que faltaban, pero la causa no está demostrada: falta un pago real |
| Crítica | Un pago se daba por recogido aunque no se hubiera podido guardar |
| Alta | Con el iPhone bloqueado se podían quitar los avisos pendientes o vaciar archivos de acciones sin guardar nada |
| Alta | Con la captura en pausa o sin importe, el recordatorio se completaba sin gasto |
| Alta | La Bóveda podía quitar el original antes de tiempo, anunciar éxito con el original sin borrar o duplicar el elemento al reintentar |
| Media | Deshacer una restauración no pedía Face ID, y un aviso de lugar podía enseñar un título protegido |
| Media | Interruptores sin nombre para VoiceOver |
| Media | En pantalla estrecha con letra grande, la marca y algunos títulos se partían a media palabra y la cápsula cortaba el texto |

## 3. Incidencias pendientes
- `DeviceToolsTest.flujoDePantalla` fallaba alguna vez por tiempos. El 16-dic se corrigió su espera (no se desplazaba hasta lo que buscaba); dos pasadas seguidas bien.
- La miniatura del selector de apps no se tapa de fábrica: es una opción, y el chequeo de seguridad lo avisa.
- Compatibilidad con «VariStore» sin confirmar: no se ha encontrado documentación.
- Vulnerabilidades: el 16-dic, 89 dependencias consultadas en OSV.dev, sin avisos. Faltan las indirectas de Swift.
- Android: se tocaron tres archivos del diseño compartido (`FitText.kt`, `Inputs.kt`, `Brand.kt`) y no se ha podido compilar Android: falta su SDK en este equipo.
- Manifiesto de privacidad (`PrivacyInfo.xcprivacy`) añadido en la 0.16.0; falta comprobar en GitHub que entra en la app. Antes de publicar en la App Store hay que revisar
  sus respuestas, sobre todo «ningún dato recogido».

## 4. Seguridad
- Copias y Bóveda: PBKDF2 (600 000 vueltas) y AES-256-GCM. Claves en el Llavero, solo en este dispositivo.
- Un archivo de datos que no se puede leer no se trata como vacío ni se sobrescribe. Se aparta y se sigue con la copia que elija la persona.
- Registros técnicos sin datos personales. Ningún token de GitHub dentro de la app.
- Las actualizaciones solo se aceptan del repositorio oficial y con su SHA-256. Eso prueba que el archivo llegó entero, **no quién lo hizo**:
  no hay firma propia.

## 5. Rendimiento (medido en PC, no en iPhone)
| Operación | Datos de 415 KB | Datos de 2 MB |
|---|---|---|
| Guardar sin cambios, antes | 7,6 ms | 15,9 ms |
| Guardar sin cambios, ahora | 0,02 ms | 0,01 ms |
| Abrir los datos | unos 10 ms | unos 25 ms |

Guardar un cambio pequeño sigue escribiendo el archivo entero (entre 7 y 34 ms, con mucha variación entre pasadas). No se han retrasado las
escrituras para ganar tiempo: un cierre inesperado perdería datos. Arranque, memoria, batería y red en un iPhone: sin medir.

## 6. Compatibilidad
| Qué | Estado |
|---|---|
| iOS mínimo 17.0 (`iosApp/project.yml`); iOS 17 existe para iPhone XS, XR y posteriores | Declarado. Probado en dispositivo: no |
| Solo iPhone, en vertical | Declarado |
| Alarmas de verdad de Apple | iOS 26 o posterior; antes, avisos normales |
| Traductor de Apple | iOS 18 o posterior |
| Modelo de IA local | Depende de la memoria; la app la mira antes de cargarlo |
| Ancho de 320 puntos con letra al 150 % | Unas 465 pantallas abiertas y recorridas sin cierres (en PC). Solo unas pocas miradas en imagen |
| Dentro de LiveContainer | Sin acciones propias en Atajos, alarmas de Apple ni tareas en segundo plano |

No se puede afirmar que funcione en todos los iPhone.

## 7. Preparación comercial
- **Licencias:** Ajustes › Datos › Versiones › Licencias. Apache 2.0, MIT y BSD, con su texto; ninguna obliga a abrir el código. El modelo de
  IA que se descarga tiene su propia licencia y hay que revisarla antes de vender.
- **OpenStreetMap:** datos con licencia ODbL; se citan. Sus servidores públicos no están pensados para una app comercial con muchos usuarios.
- **Privacidad:** los datos viven en el iPhone. Antes de publicar faltan una política de privacidad, el manifiesto de Apple y una revisión legal
  de los datos de salud y de los avisos bancarios.
- **Marca:** falta comprobar que «AllThis» esté libre.
- **Módulos:** `ios-shared/MODULOS.txt` dice de quién es cada archivo de datos y en quién se apoya; `ArquitecturaTest` impide cruces nuevos.
  Todavía hay muchos cruces entre módulos (base incluida), así que no son piezas independientes. Orden propuesto: sacar de `Models.kt` los
  datos de cada módulo y después romper los ciclos de finanzas, inicio y herramientas.

## 8. Recuperación
1. Antes de actualizar: Ajustes › Datos › copia cifrada, y guardarla fuera del iPhone.
2. Instalar encima, **sin borrar la app**: al borrarla, iOS elimina sus datos.
3. Si la versión nueva falla: instalar encima la 0.14.0 (`ios-v0.14.0`). Los campos nuevos no los conoce: conviene restaurar la copia hecha antes.
4. Si los datos no se pueden leer, la app lo dice y no los toca. Se puede volver a la copia diaria o restaurar la copia cifrada.
5. Código: la rama `restore/ios-premium-20261215-1346-46df8f6` guarda el punto de partida.

## 9. Pruebas físicas pendientes
0. Cabecera con notch y con Dynamic Island, letra grande de iOS, y «Guardar» por encima del teclado en una cita, una nota y una tarea.
1. Hacer una copia cifrada e instalar encima. Comprobar que siguen las notas, gastos, documentos y la Bóveda.
2. Primer arranque: asistente de permisos. Aceptar uno y rechazar otro; mirar Ajustes › Permisos y diagnóstico.
3. Inicio: crear dos tareas para hoy a distinta hora. Deben salir dos barras, abrirse al tocarlas y desaparecer a su hora.
4. Un aviso a 5 minutos con el iPhone bloqueado. Después, mirar cuántas entregas comprobadas dice Ajustes › Avisos.
5. Un pago real con Apple Pay: con el iPhone bloqueado, desbloqueado y desde el Apple Watch. Debe llegar a Finanzas una sola vez.
6. «Pagos que faltan»: revisar lo que propone antes de añadir nada.
7. Bóveda: guardar una foto, cerrar la app, abrirla y verla.
8. Ciclo: apuntar una prueba y comprobar que no sale en los avisos.
9. Versiones de AllThis: «Buscar ahora».
10. Letra grande en Ajustes del iPhone y VoiceOver: recorrer Inicio, Agenda y Finanzas.
11. En otro iPhone con menos permisos: repetir el paso 2.
