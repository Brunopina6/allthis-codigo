# Editor de fotos y vídeo de AllThis (iPhone): plan persistente

Encargo de Codex, 22-dic-2026 (autorizado por Bruno), ampliado el mismo día:
- Cubrir las capacidades gratuitas **y premium** de las apps de referencia.
- Ampliar las referencias (Lightroom, Darkroom, Snapseed, LumaFusion, VN, KineMaster, Alight Motion, DaVinci Resolve).

Las marcas solo sirven para saber qué capacidad existe: no se copia código, diseño, marcas ni recursos.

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

## Matriz inicial (fuentes oficiales y sosumi, consultadas el 22-dic-2026)

En la columna «Nivel»: G = gratis, P = premium según la página oficial, ¿? = la página no lo dice.

| Capacidad | Referencia (nivel) | iOS 17 (API, versión) | Plan |
|---|---|---|---|
| Proyecto no destructivo + exportar | LumaFusion (G/P), Darkroom (exportar P) | PHPicker 14, PHPhotoLibrary addOnly 14, PHAssetCreationRequest | Propio. **Bloque 1** |
| Recortar, enderezar, perspectiva | Picsart, VN (¿?) | CIFilter por nombre: CIPerspectiveCorrection, CIStraighten | Propio. Bloque 1 (perspectiva en bloque 2) |
| Exposición, color, curvas, color selectivo, gradación | Darkroom (curvas y color selectivo P), Lightroom (G/P) | CIColorControls, CIExposureAdjust, CIToneCurve, CIColorCube | Propio (LUT generadas en Kotlin). Bloques 1–2 |
| Filtros y preajustes, lotes | Darkroom, Lightroom | CIColorCube | LUT propias; preajuste = lista de operaciones. Bloques 1–2 |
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
| Mejorar, superresolución, ruido | Picsart (P), KineMaster | CINoiseReduction, CISharpenLuminance | Clásico; superresolución con IA **pendiente** |
| Plantillas en la nube, créditos IA, nube | CapCut (P), KineMaster (P) | — | **Bloqueado** (servicios); alternativa: plantillas locales |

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
| 1 | **En curso** (ver «Punto de reanudación») |
| 2–8 | Pendientes |

Nada está verificado en un iPhone.

## Punto de reanudación (22-dic-2026, antes del cambio de modelo)

**Hecho, y compila en iPhone y en PC** (`compileKotlinIosArm64` EXIT 0; ArquitecturaTest 3/3):
- `data/PhotoEdit.kt`, módulo nuevo `multimedia` en MODULOS.txt:
  - `PhotoEdit`: giros, enderezar, voltear, proporción, zoom y centro del recorte, exposición, contraste, saturación, temperatura, filtro e intensidad, con `clamped()`.
  - `PhotoGeometry.plan` → `RenderPlan`: matriz afín con origen arriba a la izquierda, `bottomLeft()` para Core Image y tamaño final.
  - `PhotoColor`: una sola matriz de color 4×5.
  - `PhotoFilters`: 8 filtros propios.
  - `EditHistory`: deshacer y rehacer, con un máximo de 100 estados.
- `data/PhotoProjects.kt`:
  - `expect PhotoEngine` (`size`, `render`).
  - Proyecto en `Documentos/editor/<id>/`: `original.jpg`, `proyecto.json` con guardado atómico y `vista.jpg`.
  - Huella SHA-256 de la copia de trabajo.
  - Un proyecto ilegible sale como dañado: no se toma por vacío ni se sobrescribe.
  - `PhotoExport.render`: comprueba el espacio libre, admite cancelar, escribe en un archivo nuevo y verifica tamaño y medidas.
- `desktopMain/PhotoEngineDesktop.kt`: Java2D. Tiene `failWith` para probar fallos.
- `iosMain/PhotoEngineIos.kt`:
  - Core Image con la orientación EXIF aplicada y sin metadatos.
  - Transformación afín con `highQualityDownsample`.
  - CIColorMatrix y CIColorClamp mediante `imageByApplyingFilter`.
  - `writeJPEGRepresentationOfImage` en un archivo `.part` que luego se mueve.
  - Contexto sin gestión de color.
  - **Sin probar en simulador ni en iPhone.**

**Falta, en este orden:**
1. **Pruebas de escritorio** (`EditorFotoTest`):
   - geometría (identidad, giro de 90° con medidas cambiadas, volteo, enderezar sin esquinas, proporción, reducción, `bottomLeft`);
   - matriz de color (identidad, B/N gris, intensidad);
   - historial (deshacer, rehacer, rama nueva, tope);
   - proyectos (crear, guardar, recargar; ilegible = dañado, sin tocarlo);
   - exportación (medidas, cancelar, fallo del motor, falta de espacio con `fakeSpace`; el original no cambia de huella).
   Fase roja de cada una.
2. **Pantallas.**
   - `ui/PhotoEditorHome.kt`: proyectos recientes con miniatura, «Editar una foto» con `Device.photoWithoutLocation` y borrar proyecto con confirmación.
   - `ui/PhotoEditor.kt`: vista previa protagonista (render a 1600 px fuera del hilo principal, con espera breve).
     - Arriba: volver, deshacer, rehacer y «Antes».
     - Abajo: grupos con nombre (Editar, Color, Efectos, Exportar). Solo foto; sin Texto ni Audio hasta que existan.
     - Deslizadores que guardan al soltar.
     - Exportar a Fotos (`MediaSave.toPhotos`, solo añadir) o compartir/Archivos (`Device.share`), con progreso, cancelar y reintento.
3. **Conexión.**
   - `Screen.PhotoEditor` y `Screen.PhotoProject(id)` en App.kt.
   - Nodo propio `tools.editor` en OwnNodes, palabras en GoTo y grupo en Spaces.
   - Que salga en el buscador y en Herramientas, sin botones nuevos en Inicio.
4. **Comprobación final.**
   - Pruebas de interfaz del recorrido abrir → editar → deshacer → reabrir → exportar, cancelar y fallar.
   - Capturas ficticias fuera del repositorio a 320/430 y letra 100/150/200 %, en todos los temas.
   - Consumidores (TodasLasPantallas, Arquitectura, Copias…), iOS, PROGRESS y CHANGELOG, commit.
5. **Después:** bloque 2 y siguientes de esta tabla. Luego, la cola de PROGRESS «Plan del 22-dic»:
   - comparar dos versiones de un contrato o factura;
   - panel de acciones y selección múltiple;
   - menús y recorridos;
   - seguridad y privacidad;
   - reglas;
   - las 20 mejoras.

**Límites conocidos del bloque 1:**
- La copia de trabajo viene del selector ya recodificada (JPEG 92 %, sin GPS): se pierde una generación de calidad.
- El tope de 50 MP está por medir en un dispositivo.
