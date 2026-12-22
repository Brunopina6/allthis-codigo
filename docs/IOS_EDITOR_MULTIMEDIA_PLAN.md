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
| 1 | Por empezar (tras cerrar el buscador con operadores) |
| 2–8 | Pendientes |

Nada está verificado en un iPhone.
