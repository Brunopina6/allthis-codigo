# Editor de fotos y vídeo de AllThis (iPhone): plan persistente

Encargo de Codex, 22-dic-2026 (autorizado por Bruno), ampliado el mismo día:
- Cubrir las capacidades gratuitas **y premium** de las apps de referencia.
- Ampliar las referencias (Lightroom, Darkroom, Snapseed, LumaFusion, VN, KineMaster, Alight Motion, DaVinci Resolve).

Las marcas solo sirven para saber qué capacidad existe: no se copia código, diseño, marcas ni recursos.

**Desde el 28-dic-2026** foto, vídeo y diseño se unen en «AllEdit». La matriz, las pantallas y el orden de entregas están en
`ALLEDIT_PLAN.md`; este archivo conserva reglas, fuentes, motores y bloques.

## Reglas que no cambian

- **Coste cero.**
  - Sin compras, suscripciones ni APIs de pago.
  - Sin cuentas ni servicios externos.
  - Sin música, fuentes, pegatinas ni modelos sin licencia compatible.
- **Originales intactos.**
  - Proyecto no destructivo (lista de operaciones) con deshacer y rehacer.
  - Recuperación tras un cierre.
  - Guardado atómico.
  - Si falla una exportación o falta espacio, se conservan el proyecto y el original y se puede reintentar.
- **Fluidez.**
  - Vista previa a tamaño de pantalla; el trabajo pesado, fuera del hilo principal.
  - Cancelación real.
  - Nunca se carga un vídeo entero en memoria.
  - Los límites de resolución, duración y pistas se fijan con medidas.
- **Permisos mínimos.**
  - Importar con PHPicker (iOS 14, sin permiso de la fototeca).
  - Guardar con acceso «solo añadir» (`.addOnly`, iOS 14).
  - Nada se sube a terceros.
- **Interfaz.**
  - Todos los temas, letra grande, notch y Dynamic Island, accesibilidad.
  - Que se descubra sin llenar el Inicio de botones.
  - Ningún botón vacío ni función simulada.
- **Arquitectura.**
  - Modelo de proyecto, operaciones, persistencia, motores (Core Image, AVFoundation, Vision, Speech) e interfaz separados, en archivos propios.
  - Lo de iOS va en `iosMain` con las variantes de Objective-C (las APIs solo de Swift no se usan).
- **Pruebas.**
  - Windows no valida AVFoundation ni Core Image.
  - Cada bloque queda «pendiente de simulador/iPhone» hasta probarlo allí, con material ficticio: editar, exportar, cerrar y reabrir, cancelar, disco lleno, orientación, vídeo con audio y tamaños distintos.
  - Compilar Kotlin no basta para llamarlo funcional.

## Menú y recorridos (encargo de Codex del 22-dic; CapCut como referencia de facilidad, con diseño propio)

Se aplica mientras se construye cada bloque, no al final:
- La vista previa es la protagonista.
- **Herramientas abajo, agrupadas por tarea y con nombre:** Editar, Color, Efectos, Texto, Audio y Exportar.
  - Solo salen las que sirven para foto o para vídeo, y solo las que ya funcionan. Nada de grupos vacíos.
  - Acceso rápido a las herramientas frecuentes, sin una barra interminable de iconos sin nombre.
- Al seleccionar un elemento, salen sus opciones.
- Deshacer, rehacer y antes/después siempre a mano.
- Al volver atrás no se pierden los ajustes: el proyecto se guarda solo.
- Los proyectos recientes se pueden recuperar, y exportar se encuentra fácil.
- En vídeo, la línea de tiempo y los controles no compiten por el espacio ni se tapan.
- Todos los temas, notch y Dynamic Island, teclado, VoiceOver y letra grande.
- Los recorridos completos se comprueban a 320 y 430 de ancho con letra grande.

Dirección artística (encargo de Codex del 22-dic, para el editor y el resto de AllThis, sin perder la identidad de cada tema):
- **Sistema visual coherente.**
  - Jerarquía clara.
  - Tipografía y tamaños aprobados.
  - Espaciado constante.
  - Iconos siempre con etiqueta.
  - Buen contraste.
  - El cristal no puede dificultar la lectura.
  - Animaciones discretas que respetan «Reducir movimiento».
- **Estados completos.** Carga, error, cancelación y reintento. Las acciones destructivas piden confirmación. Nada queda tapado por el teclado ni por las zonas seguras.
- **Recorrido que hay que comprobar.** Abrir proyecto → editar → deshacer → guardar → reabrir → exportar, incluido cancelar y fallar una exportación.
- **Condiciones de la comprobación.**
  - Todos los temas.
  - 320 y 430 de ancho.
  - Letra al 100, 150 y 200 %.
  - VoiceOver y teclado.
  - Las capturas son ficticias y quedan fuera del repositorio.
  - Lo que solo se puede ver en un iPhone real se declara pendiente.

## Criterios de calidad profesional (encargo de Codex, 22-dic)

Se comprueban en cada bloque. Nunca se dice «el mejor» ni «perfecto»; tampoco «mejor que Canva» antes de demostrarlo.

| Criterio | Qué se exige | Cómo se comprueba |
|---|---|---|
| Fidelidad | Separar archivo original exacto, copia para la vista previa y exportaciones. Conservar bytes, orientación y formato. Quitar la ubicación solo al exportar. RAW, HEIC y HDR se anuncian solo cuando se hayan probado | Huella del original antes y después; fotos de prueba por formato |
| Vista previa = exportación | Las mismas operaciones, en el mismo orden, en los dos motores; el resultado final sale del original, nunca de una miniatura | Patrones de color, orientación, transparencia, máscaras y bordes, con tolerancia justificada |
| Controles precisos | Intensidad editable, restablecer por herramienta, ampliar y mover la vista, antes/después, capas y máscaras editables, historial recuperable | Recorridos de interfaz |
| Efectos y transiciones | Tiempos y bordes correctos, sin fotogramas negros, sin variantes casi iguales, ejemplos propios | Fotogramas exportados comparados |
| Vídeo y audio | Varias pistas, máscaras, fotogramas clave, subtítulos editables, mezcla. Un cambio de velocidad no estropea el audio en silencio | Sincronía, fotogramas variables, orientación y formatos |
| Robustez | Memoria y tiempo medidos, trabajo fuera del hilo principal, cancelar, recuperar y reintentar. Nunca un vídeo entero en memoria | Medidas en un dispositivo |
| Evidencia | Estado separado: PC, simulador, iPhone | Tabla «Estado» |

## Estudio de diseño (encargo de Bruno, 22-dic)

Referencias de uso: canva.com y canva.com/visual-suite. No se copian recursos, marca, plantillas ni servicios. Usa el **mismo** motor
de foto, máscaras y vídeo: no habrá tres editores incompatibles. Sin cuentas, compras ni subidas, y sin botones vacíos.

| Entrega | Contenido completo |
|---|---|
| D1. Lienzo | Tamaños habituales y propios. Texto, imágenes y formas: mover, cambiar tamaño, girar, orden de capas, bloquear, duplicar. Guías y ajuste. Guardado automático, deshacer y recuperación. Exportar PNG (con transparencia), JPEG y PDF |
| D2. Tipografía y color | Fuentes del sistema o con licencia, espaciado y alineación; paletas, degradados y estilos reutilizables; agrupar, alinear y distribuir |
| D3. Plantillas propias | Cartel, invitación, tarjeta, publicación e historia, collage. Favoritas y búsqueda. Cambiar foto y texto sin romper la composición |
| D4. Varias páginas | Documentos y presentaciones, duplicar páginas, PDF de varias páginas. PPTX no se promete sin un motor probado |
| D5. Mi estilo | Logos, colores y fuentes propios, guardados en el iPhone |
| D6. Adaptar formato | Pasar un diseño a otro tamaño con una vista previa que se revisa antes de aceptar |
| D7. Diseño con movimiento | Exportar a vídeo cuando exista el motor de vídeo (bloques 3–5) |

Prueba de cada entrega: abrir plantilla → cambiar texto y foto → alinear → duplicar → cerrar y reabrir → exportar, a 320 y 430 y con
letra grande, comparando el archivo exportado con el lienzo.

Comparación con Canva, con los mismos cuatro trabajos (invitación, cartel, publicación, presentación). Se apunta lo que gana y lo que
falta: número de pasos, precisión de los controles en el iPhone, fidelidad de lo exportado, recuperación del proyecto, uso sin
conexión y reutilización de estilos. **Sin medir todavía.**

## Matriz inicial (fuentes oficiales y sosumi, consultadas el 22-dic-2026)

En la columna «Nivel»: G = gratis, P = premium según la página oficial, ¿? = la página no lo dice.

| Capacidad | Referencia (nivel) | iOS 17 (API, versión) | Plan |
|---|---|---|---|
| Proyecto no destructivo + exportar | LumaFusion (G/P), Darkroom (exportar P) | PHPicker 14, PHPhotoLibrary addOnly 14, PHAssetCreationRequest | Propio. **Bloque 1** |
| Recortar, enderezar, perspectiva | Picsart, VN (¿?) | CIFilter por nombre: CIPerspectiveCorrection, CIStraighten | Propio. Bloque 1 (perspectiva en bloque 2) |
| Exposición, color, curvas, color selectivo, gradación | Darkroom (curvas y color selectivo P), Lightroom (G/P) | CIColorControls, CIExposureAdjust, CIToneCurve, CIColorCube | Propio (LUT generadas en Kotlin). Bloques 1–2 |
| Filtros y preajustes, lotes | Darkroom, Lightroom | CIColorCube | LUT propias; ajustes propios y lotes: hechos en 2c |
| RAW / ProRAW | Darkroom (¿?) | CIRAWFilter 15 | Bloque 2 |
| Antes/después | Darkroom (¿?) | Interfaz | Bloque 1 |
| Ajustes locales por punto o zona | Snapseed (G) | CIRadialGradient + CIBlendWithMask | Bloque 2 |
| Máscaras de sujeto y persona | Darkroom (P) | VNGenerateForegroundInstanceMaskRequest **17**, VNGeneratePersonSegmentationRequest 15 | Bloque 2. Cielo fuera de RAW: **bloqueado** (sin API); alternativa: gradiente o pincel |
| Texto, formas, capas, modos de fusión | Picsart (texto G, recursos P), KineMaster | Core Text / CI*BlendMode | Fuentes del sistema u OFL, formas propias; catálogos de pago **bloqueados**. Bloque 2–5 |
| Retoque: clonar y corregir | Facetune (G/P) | Propio con Core Image | Bloque 6 (calidad inferior al relleno con IA) |
| Piel, dientes, luz del retrato | Facetune (G/P) | VNDetectFaceLandmarksRequest; mates de CIRAWFilter | Bloque 6; nunca automático sobre originales |
| Pelo, ropa o sonrisa generados | Facetune (P) | Sin API | **Bloqueado** (sin modelo con licencia verificada) |
| Quitar o difuminar el fondo | Picsart (P), Lightroom Lens Blur (P) | Vision 17 + CIMaskedVariableBlur | Bloque 2 (sin profundidad: aproximación) |
| Borrar objetos (relleno con IA) | Photoshop, Lightroom (P, en la nube), Picsart (P) | Sin API de Apple | **Pendiente**: MI-GAN (MIT) o LaMa (Apache-2.0) tras revisar los datos de entrenamiento, convertir a CoreML (descarga explícita) y medir la memoria |
| Línea de tiempo: recortar, dividir, unir, reordenar | VN, CapCut | AVMutableComposition, carga asíncrona ObjC | **Bloque 3** |
| Varias pistas, superposiciones, croma, transiciones | LumaFusion (G/P), KineMaster | AVVideoCompositing propio + Core Image | Bloque 4; límites de pistas por medir |
| Fotogramas clave con curvas de aceleración | LumaFusion (G/P), VN, Alight Motion | Compositor propio | Bloque 5 (interpolación en Kotlin común) |
| Velocidad y rampas | VN, LumaFusion (P) | scaleTimeRange + audioTimePitchAlgorithm | Bloque 3 (rampas por tramos en bloque 5) |
| Audio: música propia, voz, volumen, fundidos, EQ, atenuación | KineMaster, LumaFusion (G) | AVMutableAudioMix (setVolumeRamp), AVAudioEngine render manual | Bloque 4; **sin catálogo de música** (solo audio de la persona) |
| Subtítulos automáticos | CapCut, KineMaster | SFSpeechRecognizer en el dispositivo (≤1 min por tarea) | Bloque 7; sin reconocimiento local para el idioma, manual |
| Exportar vídeo | KineMaster (4K, sin marca P) | AVAssetExportSession (ObjC), HEVC | Bloques 3–4, sin marca de agua |
| Lentes y efectos faciales en directo | Snapchat (sin fuente oficial de edición) | ARFaceTrackingConfiguration (A12+ sin TrueDepth desde iOS 14) | Bloque 8, tardío |
| Mejorar, superresolución, ruido | Picsart (P), KineMaster | Código propio, igual en PC y iPhone | Nitidez y ruido: hechos en 2b; superresolución con IA **pendiente** |
| Plantillas en la nube, créditos IA, nube | CapCut (P), KineMaster (P) | — | **Bloqueado** (servicios); alternativa: plantillas locales |

## Investigación adicional (22-dic-2026)

Ideas comprobadas en fuentes públicas. **Ninguna está hecha.** Todas funcionan sin cuenta ni pago. Imp/Esf = impacto y esfuerzo de 1 a 5
(estimación propia). «Red» indica si necesita conexión.

| Idea | Antes → después | Imp/Esf | iOS y privacidad | Cómo probarla | Fuente |
|---|---|---|---|---|---|
| **Vigilar una baja o devolución** | Pides una baja y te siguen cobrando → al entrar el cargo en Finanzas, avisa | 5/2 | Sin red. Solo sirve si los cargos llegan a Finanzas | Baja con y sin cargo posterior; fecha corregida | Quejas públicas en ocu.org/reclamar («cobros indebidos tras baja») |
| **Tapar datos antes de compartir** | Envías el DNI entero → barras opacas sobre lo que marcas o se detecta | 5/3 | Vision (caras, iOS 11; texto). En el iPhone | Volver a leer el texto de lo exportado: no debe salir | Recomendaciones de la AEPD y la OCU |
| **«Que pese menos de X MB»** y nombre de archivo válido | La web rechaza el PDF → se reduce avisando de lo que se pierde (texto, firma) | 5/3 | Sin red | Límites exactos; PDF firmado | juntaex.es/w/5262 (10 MB), universidades.sede.gob.es (5 MB) |
| **Reclamaciones con plazos**, dentro de «Gestiones» | Notas sueltas → pasos, pruebas y días hábiles | 5/3 | Sin red | Festivos y cambio de año | dsca.gob.es, cómo reclamar |
| **Mi alquiler** | Cálculo a mano → subida con el índice oficial, preavisos, fianza y acta | 5/3 | Red solo para el índice (INE, sin clave) | Contratos antes y después del cambio de ley | BOE-A-1994-26003, INE serie IRAV1 |
| **Faltas de medicamentos** | Te enteras en la farmacia → aviso oficial en Medicación | 4/2 | Red: consulta pública de la AEMPS con el código nacional | Con falta, sin falta, sin red | cima.aemps.es/cima/rest/psuministro |
| **Enderezar la foto de un papel ya hecha** | Repetir la foto → arreglarla desde Documentos | 4/2 | VNDetectDocumentSegmentationRequest, iOS 15. Demanda sin demostrar | Fotos torcidas; ninguna hoja | Documentación de Apple |
| **«Esto no te puede avisar: le falta un dato»** | Aviso que nunca llega → como mucho 3 tarjetas que dicen qué falta | 4/2 | Sin red | Dato puesto: desaparece | Queja en 1password.community |
| **Alertas de alimentos** | Buscar en la web → últimas alertas y tus alérgenos | 4/3 | Red: AESAN | Sin red; formato cambiado | aesan.gob.es/alertas |
| **Golpe con el coche** | Buscar qué hacer → guía paso a paso y PDF | 4/3 | Sin red | Recorrido con letra grande | dgt.es, BOE-A-1980-22501 |
| **Vídeo que quepa** conservando la fecha | Otra app → límite de tamaño | 4/3 | AVAssetExportSession `fileLengthLimit` | Solo en un dispositivo | Documentación de Apple |
| **Foto antes/después con el mismo encuadre** | Fotos que no se pueden comparar → silueta de la primera | 4/3 | Cámara | Solo en un dispositivo | ocu.org, entrega de llaves |
| **Garantía en pausa durante la reparación** | Fecha mal calculada → días añadidos | 3/2 | Sin red | Varias reparaciones | Portal del CEC, garantías |
| **Revisión de la hipoteca** | Esperar a la carta → cuota estimada | 3/2 | Red: Banco de España | Comparar con su ejemplo | clientebancario.bde.es |

Descartadas: medir con una tarjeta en la foto, avisos de ayudas públicas, asistentes de «vendo el coche» y «cambio de banco», y
limpieza de avisos (ya existe).

**Favoritas, en este orden:** 1) vigilar una baja; 2) tapar datos (aprovecha el editor); 3) que pese menos de X MB; 4) faltas de
medicamentos; 5) mi alquiler.

## Bloques

1. **Base de foto y exportación.**
   - Proyecto JSON versionado, con el original copiado en la carpeta de la app y nunca modificado.
   - Deshacer y rehacer; recuperación tras un cierre.
   - Recortar, rotar y enderezar.
   - Exposición, contraste, saturación, temperatura.
   - LUT propias; antes/después.
   - Exportar a Fotos (`.addOnly`) o a Archivos, con tamaño y calidad.
2. Color avanzado, máscaras (Vision), ajustes locales, fondo, RAW, preajustes y lotes.
3. Base de vídeo: una pista, recortar, dividir, unir, reordenar, velocidad, filtros y exportación HEVC.
4. Varias pistas y audio: superposiciones, fusión, croma, transiciones, envolventes, voz y EQ.
5. Fotogramas clave y títulos animados (fuentes OFL).
6. Retoque y retrato.
7. Subtítulos en el dispositivo.
8. Investigación de IA (borrado de objetos) y efectos faciales en directo.

## Estado

| Bloque | Estado |
|---|---|
| 1 | **Hecho en el PC** (22-dic). Compila para iPhone. Simulador: sin probar. iPhone: sin probar |
| 1b. Fidelidad del original | **Hecho en el PC** (22-dic). Compila para iPhone. Simulador: sin probar. iPhone: sin probar |
| 2a–2h | **Hechos en el PC** (22 al 24-dic). Compilan para iPhone. Simulador: sin probar. iPhone: sin probar |
| 3a. Base de vídeo | **Hecha en el PC** (24-dic) con un motor de mentira. Compila para iPhone. Simulador: sin probar. iPhone: sin probar |
| 3b. Velocidad, sonido, encuadre y color | **Hecho en el PC** (24-dic) con un motor de mentira. Kotlin compila para iPhone; el Swift del color, sin compilar. Simulador: sin probar. iPhone: sin probar |
| 4a. Cimientos | **Hecha en el PC** (24-dic). Compila para iPhone. Simulador: sin probar. iPhone: sin probar |
| 4b. Música | **Hecha en el PC** (24-dic). Compila para iPhone. Simulador: sin probar. iPhone: sin oír |
| 4r. Resolución y peso al exportar | **Hecho en el PC** (25-dic). Compila para iPhone. Simulador: sin probar. iPhone: sin probar |
| 4c. Varios sonidos | **Hecho en el PC** (29-dic): `data/VideoSounds.kt`, `ui/VideoSoundTracks.kt`; prueba, `VideoSonidosTest`. Compila para iPhone. Simulador: montaje y archivo, bien (52462704818). iPhone: sin oír |
| 4d. Repetir y archivo que falta | **Hecho en el PC** (29-dic): `ui/VideoMissing.kt`; pruebas, `VideoSonidosTest` y `VideoFaltaTest`. Compila para iPhone. Simulador: repetir, bien (52516579242); archivo que falta, sin probar. iPhone: sin probar |
| 4e. Voz | **Hecho en el PC** (29-dic): `ui/VideoVoice.kt`, `data/VideoTalk.kt`; prueba, `VideoVozTest`. Compila para iPhone. Simulador: bajar al hablar, bien (52516579242); el micrófono, sin probar. iPhone: sin probar |
| 4f. Encima del vídeo | **Hecho en el PC** (29-dic): `data/VideoLayers.kt`, `ui/VideoLayerTracks.kt`; pruebas, `VideoCapasTest` y `VideoFotosEncimaTest`. Compila para iPhone. Simulador: formas con su tiempo, bien (52516579242); fotos, sin probar. iPhone: sin probar. |
| 4g. Vídeo encima | **Motor, pantalla, mezcla y marco hechos en el PC** (29-dic): `data/VideoTops.kt`, `ui/VideoAbove.kt`; pruebas, `VideoEncimaTest` y los casos «vídeo encima» y «mezcla y marco» de `VideoCases.kt`. Kotlin compila para iPhone; el cambio en Swift, sin compilar. Simulador: sin probar. iPhone: sin probar |
| 4h–8 | Pendientes. Bruno levanta la parada antes de 4c (29-dic). El vídeo de verdad en un iPhone sigue pendiente |
| Estudio de diseño D1–D7 | **D1 a D6 hechas en el PC** (23-dic). Compilan para iPhone. Simulador: sin probar. iPhone: sin probar. D7 en marcha: páginas a MP4 con transiciones, hecho en el PC (31-dic) |

Nada está verificado en un iPhone.

## Punto de reanudación (24-dic-2026, bloques 1, 2a–2h y 3, y D1–D6 terminados en el PC)

Lo hecho y sus pruebas están en PROGRESS, «Editor de fotos, bloque 1». Piezas: `data/PhotoEdit.kt`, `PhotoProjects.kt`,
`PhotoExporter.kt` (con `PhotoRenders`), `PhotoShelf.kt`; `ui/PhotoEditor.kt`, `PhotoEditorHome.kt`, `PhotoEditorParts.kt`; los dos
`PhotoEngine`. Pruebas: `EditorFotoTest`, `EditorFotoPantallaTest`, `CapturasEditorTest`.

**Orden a partir de aquí:**
1. **1b. Fidelidad: hecho** (PROGRESS, «bloque 1b»). Añade `data/PhotoPicker.kt` y `PhotoProjects.renderSmall`.
2. **D1 a D6 del estudio de diseño: hechos en el PC** (PROGRESS, 23-dic).
   - Hecho: `data/Design.kt` (objetos, capas, bloqueo, ajuste a guías, historial, tamaños), `ui/DesignDraw.kt` (un solo dibujo para el
     lienzo y para exportar, con Skia en iPhone y PC), `ui/ImageCodec.kt` (PNG y JPEG) y `data/PdfPages.kt` (PDF propio). `DisenoTest`.
   - Decisión: el PDF lleva cada página como imagen, porque Skiko 0.9.22.2 no incluye PDF. El texto no se puede seleccionar y hay que
     decirlo al exportar.
   - Guardado: `data/DesignProjects.kt` y `DesignShelf.kt`. Pantallas: `ui/DesignHome.kt`, `DesignEditor.kt`, `DesignPanels.kt`,
     `DesignCanvas.kt`. Imágenes y archivo: `ui/DesignImages.kt`, `DesignExport.kt`. La cola de exportación es la de las fotos.
   - Por comprobar en un iPhone: un PNG en Display P3 (captura con rojo intenso) puede verse con menos color.
   - Varias páginas: `data/DesignPages.kt` (historial con cada versión de página una sola vez; `pid` es el número propio de la página),
     `ui/DesignPagesPanel.kt` y `data/DesignTemplatesPages.kt`. Pruebas: `DisenoPaginasTest`.
   - Mi estilo (D5): `data/DesignKit.kt` y `ui/DesignKitScreen.kt`. Prueba: `DisenoMiEstiloTest`.
   - Letras propias (D5b): `data/DesignLetters.kt` y los dos `DesignLetters*.kt` de cada plataforma. Prueba: `DisenoLetrasTest`.
   - Otro tamaño (D6): `data/DesignAdapt.kt` y `ui/DesignAdaptScreen.kt`. Prueba: `DisenoFormatoTest`.
   - Llevar objetos a otra página: hecho (`DesignHistory.carry`, `CarryDialog`).
   - Falta: comparar con Canva los mismos trabajos, con medidas. D7 en marcha desde el 31-dic.
3. **Bloque 2** y el resto de las dos tablas.
   - 2a, color avanzado: hecho en el PC. `data/PhotoTone.kt`, `ui/PhotoColorPanel.kt`; `EditorTonoTest`, `EditorColorPantallaTest`.
   - 2b, nitidez, ruido, viñeta y vista al 100 %: hecho en el PC. `data/PhotoDetail.kt`, `ui/PhotoDetailPanel.kt`, `ui/PhotoCloseUp.kt`;
     `EditorDetalleTest`, `EditorDetallePantallaTest`.
   - 2c, ajustes propios, copiar y pegar, y lotes: hecho en el PC. `data/PhotoLooks.kt`, `data/PhotoLots.kt`, `ui/PhotoLooksPanel.kt`;
     `EditorLotesTest`.
   - 2d (1 de 3), zonas en óvalo y en degradado: hecho en el PC. `data/PhotoZones.kt`, `ui/PhotoZonesPanel.kt`; `EditorZonasTest`,
     `EditorZonasPantallaTest`.
   - 2d (2 de 3), pincel: hecho en el PC. `data/PhotoBrush.kt`; `EditorPincelTest`.
   - 2d (3 de 3), sujeto y personas con Vision: hecho en el PC, sin ver su resultado real. `data/PhotoAreas.kt`, `PhotoFinder*.kt`;
     `EditorSujetoTest`. Vision devuelve el búfer del sujeto con CF_RETURNS_RETAINED: hay que soltarlo.
   - 2e (1 de 3), desenfocar el fondo o cambiarlo por un color: hecho en el PC. `data/PhotoBlur.kt`; `EditorFondoTest`.
   - 2e (2 de 3), quitar el fondo y guardar en PNG: hecho en el PC. `PhotoZone.CLEAR`, `ZoneMap.cut`, `BlurGrid.Edge`; `EditorRecorteTest`.
   - 2e (3 de 3), otra foto de fondo o en cualquier zona: hecho en el PC. `data/PhotoBack.kt`, `ui/PhotoBackPanel.kt`; `EditorOtraFotoTest`.
   - 2f (1 de 2), perspectiva con mandos: hecho en el PC. `data/PhotoTilt.kt`; `EditorPerspectivaTest`.
   - 2f (2 de 2), cuatro esquinas de una hoja o un cuadro: hecho en el PC, sin ver el resultado real de la búsqueda con Vision.
     `data/PhotoSheet.kt`, `ui/PhotoCornersPanel.kt`; `EditorEsquinasTest`.
   - 2g, RAW con `CIRAWFilter` (iOS 15): hecho en el PC, sin haber revelado ninguno de verdad. `data/PhotoRaw.kt`, `ui/PhotoRawPanel.kt`,
     `PhotoRaw*.kt`; qué se trae de Fotos, en `PhotoArrival`; `EditorRawTest`.
   - 2h, elegir uno o varios objetos tocándolos: hecho en el PC, sin ver lo que encuentra Vision. `data/PhotoThings.kt`,
     `ui/PhotoThingsPanel.kt`, `PhotoFinder.things`; `EditorObjetoTest`. La rejilla va sobre lo que se ve: tocar, contorno y número salen de ella.
   - Bloque 3 (base de vídeo), 3a hecho en el PC sin haber visto, traído ni exportado ningún vídeo de verdad. Decidido:
     - Tiempo en 1/240000 de segundo: los fotogramas habituales (23,976 a 240 por segundo) son enteros.
     - Una pista de trozos, uno detrás de otro; recortar o quitar corre los de detrás.
     - Motor: AVMutableComposition con el compositor de Apple e instrucciones de capa. Cambia lo decidido antes (un compositor propio,
       AVVideoCompositing): escrito en Kotlin no se puede comprobar desde Windows, y para colocar trozos no hace falta. Llegará con el color.
     - Un solo `VideoPlan` dice qué se ve y cuándo; la vista previa y la exportación salen de él.
     - El tamaño y la forma del resultado son los del primer trozo; los demás van enteros sobre negro hasta que llegue el formato (3b).
     - Las herramientas valen siempre para el trozo que está bajo la marca: no hay que seleccionar antes.
     - Entregas: 3a, proyecto, traer vídeos, ver, recortar, dividir, ordenar y exportar en HEVC (hecha); 3b, velocidad, volumen, formato y color.
     - Piezas: `data/VideoEdit.kt`, `VideoEngine.kt`, `VideoPicker.kt`, `VideoProjects.kt`, `VideoShelf.kt`, `VideoStrip.kt`; `ui/VideoDesk.kt`
       (el estado), `VideoTimeline.kt`, `VideoEditor.kt`, `VideoEditorHome.kt`, `VideoSurface.kt`; en iOS `Video*Ios.kt` y `AwakeIos.kt`.
       Pruebas: `VideoMontajeTest`, `VideoPantallaTest` y `VideoAspectoTest`, con el motor de mentira de `VideoFicticio.kt`.
     - Decidido (Bruno, 24-dic): las copias de los vídeos se quedan en la copia de iCloud del iPhone, para recuperar los proyectos al restaurar.
       Pendiente: enseñar cuánto ocupan y una opción para dejarlas fuera que explique la consecuencia antes de confirmar. Sin borrados automáticos.
     - 3b va en dos partes: primero velocidad, sonido y encuadre, con lo que ya da el compositor de Apple; después el color. La vía sencilla de Apple
       para el color (`applyingCIFiltersWithHandler`) solo procesa la primera pista de vídeo y no sirve al mezclar vídeos de distinto tipo.
     - Apple solo admite el volumen de 0 a 1: no se ofrece subirlo por encima del 100 %.
     - 3b (1 de 2), velocidad, sonido y encuadre: hecho en el PC. `VideoAspectoTest`. Cambiar el aspecto o el sonido no rehace la composición
       (`VideoPlan.sameCuts` y `VideoPlayer.look`): se ve y se oye al momento, también reproduciendo.
     - Dividir dentro de una subida o una bajada del sonido reparte su tramo (`VideoSlope`): se oye igual que antes de dividir.
     - Color (2 de 2): hecho en el PC. `VideoColorTest`. Es el `PhotoEdit` de las fotos, solo con color y filtro (`paint()`), por trozo.
       `ui/VideoColorPanel.kt`; en iOS `VideoPaintIos.kt` (el dibujo) e `iosApp/AllThis/VideoPainter.swift` (la clase que pide AVFoundation).
       Si falta el pintor, el grupo Color no sale y no se exporta sin su color. Cómo es: un compositor propio (AVVideoCompositing, iOS 7) escrito en Swift y registrado al arrancar, como ya se hace con
       el traductor de Apple. Solo se usa si algún trozo lleva color; los demás proyectos siguen con el compositor de Apple.
       El Swift no se compila en Windows: hará falta la compilación de GitHub en macOS y verlo en un iPhone.
   - Bloque 4 (pistas, superposiciones, croma, transiciones y audio). Diseño del 24-dic, con dos críticas ya aplicadas:
     - Entregas: **4a** cimientos (datos, memoria del color y sitio en pantalla), hecha en el PC; **4b** una música de Archivos con volumen, subida y bajada, hecha en el PC;
       **parada**: compilar el Swift en macOS y ver un vídeo de verdad en un iPhone; **4c** pista a la vista, varios sonidos, mover y recortar;
       **4d** repetir la música y cambiar un archivo que falta; **4e** grabar voz, y después bajar la música al hablar; **4f** foto encima;
       **4g** vídeo encima y, después, fusión; **4h** transiciones; **4i** quitar un color (croma); **4j** separar el sonido de un trozo,
       puntos de volumen y tono (ecualizador).
     - **4r. Resolución y peso al exportar** (pedido de Bruno, 24-dic). **Hecho en el PC el 25-dic** (`data/VideoSizes.kt`, `ui/VideoExportPanel.kt`; prueba: `VideoPesoTest`).
       - Resolución: 720p, 1080p, 1440p (QHD) y 2160p (4K). El número es el **lado corto**, y el otro sale del formato: 1080p es
         1920 × 1080 en horizontal, 1080 × 1920 en vertical y 1080 × 1080 en cuadrado. Medidas pares. «Original» sigue estando.
       - Calidad y peso, aparte de la resolución: se puede pedir menos peso con el mismo tamaño, o más tamaño sin más peso.
       - Ampliar se permite, y se dice antes de exportar que no recupera detalle: solo hace la imagen más grande.
       - Se ven las medidas exactas y el peso estimado, dicho como estimado; al acabar, el peso real del archivo. El original no se toca.
       - Decidido: `AVAssetReader` y `AVAssetWriter` con una media de bits por segundo (`AVVideoAverageBitRateKey`), que no es un límite.
         `fileLengthLimit` solo pone un tope. Solo HEVC. El lado largo no pasa de 3840; lo que no cabe no sale como opción.
       - 1440p y 4K, la ampliación, el peso estimado y los tiempos solo se dan por buenos al medirlos en un iPhone.
     - `clips` sigue siendo la pista base y manda en la duración; lo demás va en listas nuevas y nunca alarga el vídeo.
     - La música va a la hora del resultado. Lo de encima, la voz y los efectos se enganchan a un momento del archivo de un trozo. Una sola función
       recoloca los enganches al dividir (lo de después del corte pasa a la segunda mitad), recortar, duplicar, quitar y leer.
     - `version` se calcula al guardar, mirando todo el historial: la más baja que entienda lo que hay. Se lee antes que lo demás. Hasta que haya
       algo nuevo que guardar es siempre 1. Los campos nuevos no se escriben si no se usan.
     - `VideoHistory.files` tiene que nombrar cada archivo nuevo, y `VideoFicticio` comprobar cada lista nueva del plan: si no, `tidy` borraría
       copias en uso y las pruebas no lo verían.
     - Lo de encima y las transiciones usan siempre el pintor propio. Si falta, ni se ofrece, ni se exporta, ni se enseña una vista sin ello.
     - Antes de 4f: una tabla de color no puede borrar la transparencia (`ToneMap.table` pone alfa 1), y la reserva de tablas (4 hoy) tiene que
       cubrir el fotograma con más piezas.
     - Antes de 4h: distinguir cuándo empieza un trozo de desde dónde se le elige; si no, tras una orden se tocaría el trozo de al lado.
     - Arrastrar siempre mueve la línea de tiempo; una pieza se mueve manteniéndola pulsada o con «Traer a la marca». Todo gesto tiene su botón.
     - Un solo «Añadir», el de Montaje. No hay séptimo grupo abajo.
     - Decidido (24-dic, por Codex): las transiciones solapan los trozos y acortan el total, sin recuperar lo recortado; se enseña la duración
       resultante y el solape no pasa de lo disponible. Al quitar un trozo se va lo que lleva encima, con aviso y un solo Deshacer; las pistas
       independientes se conservan y ajustan sus tiempos.
     - Fuera del bloque 4: forma de onda, efectos de sonido incluidos, detectar voz dentro de un vídeo y una foto como trozo principal. Por esto
       último, un vídeo con fondo verde tendrá que ir encima de otro vídeo.
4. **Cola de PROGRESS «Plan del 22-dic»:** comparar dos versiones de un documento, panel de acciones y selección múltiple, menús y
   recorridos, seguridad y privacidad, reglas y las 20 mejoras.

**Límites conocidos del bloque 1:**
- Se exporta en sRGB: JPEG, o PNG si hay partes quitadas. No se conservan el HDR ni lo que ya era transparente en la foto. El RAW se revela en sRGB, sin HDR, y no se puede poner en una zona ni en un diseño.
- El tope de 50 MP está por medir en un dispositivo.
- Mientras se exporta, la vista previa espera su turno.
