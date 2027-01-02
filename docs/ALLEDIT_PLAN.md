# AllEdit: foto, vídeo y diseño en un mismo sitio

Encargo de Bruno (28-dic-2026). «AllEdit» es el nombre visible del estudio creativo dentro de AllThis. No cambian `applicationId`,
la firma, los proyectos guardados ni las rutas internas (`tools.editor`, `tools.video`, `tools.design`).
Las siete capturas de referencia son privadas y no están en el repositorio. Reglas, motores y fuentes: `IOS_EDITOR_MULTIMEDIA_PLAN.md`.

**Qué significa cada estado**
- **IPA**: está en la 0.21.0 (24). No quiere decir que se haya validado en un iPhone. **Local**: hecho en el PC después de esa IPA.
- **A medias**: existe una parte; se dice cuál.
- **Pendiente**: no existe. **Depende de…**: no se puede empezar sin eso. **Investigar**: no se sabe si es viable; no lleva botón.

**Límites de lo que ya existe**
- Foto y diseño están probados en el PC, y la foto con capas también en el iPhone simulado. No hay ninguna validación en un iPhone.
- Todo lo que falta, en el apartado 4.
- El vídeo se ha exportado en el simulador con un solo trozo mudo de 0,5 s. Cortes, velocidad, sonido y música no se han ejecutado
  nunca con AVFoundation. Falta el vídeo real de Bruno.

## 1. Matriz: captura → estado → cuándo se da por hecho

### Entrada, proyectos y plantillas

| Captura | Función | Estado | Criterio de aceptación |
|---|---|---|---|
| 2 | Una sola entrada con Nuevo vídeo, Editar foto y Nuevo diseño | Local (E1), sin IPA | Desde AllEdit se llega a los tres en un toque; los enlaces y recientes antiguos siguen abriendo lo mismo |
| 2 | Proyectos recientes juntos, con miniatura, tipo y fecha | Local (E1), sin IPA | Fotos, vídeos y diseños ordenados por fecha; listar no cambia ningún archivo (SHA-256 igual) |
| 2 | Recuperar proyectos | A medias: guardado automático; uno dañado se enseña y no se pisa | El dañado sale con su fecha y su motivo. Papelera propia: entrega E11 |
| 2 | Nombre y duplicar | Local (E1 y E2), sin IPA | También en foto y vídeo; antes de copiar un vídeo se comprueba el espacio |
| 1 | Catálogo visual con búsqueda, categorías y favoritas | IPA para diseño (54 plantillas, 8 categorías); 78 y 9 en el PC | Se abre desde AllEdit y se ve a dos columnas |
| 1 | Foto en una plantilla | Local (E8), sin IPA; va aplanada al hueco más grande | Una foto editada entra en el hueco de una plantilla sin exportar e importar |
| 1 | Plantillas de vídeo o animadas | 14 de vídeo, hechas en el PC (1-ene). Las de diseño animadas, pendientes | Plantilla propia con huecos, editable y exportada igual que se ve |
| 2, 4 | Elegir solo los archivos necesarios | IPA: selector de Apple, sin permiso de fototeca | Nunca se pide acceso total (captura 3: no se copia) |
| 4 | Elegir varios, mezclando fotos y vídeos | A medias: varios vídeos sí; mezcla no | Depende de las fotos como trozo (E10) |

### Editor de vídeo

| Captura | Función | Estado | Criterio de aceptación |
|---|---|---|---|
| 5–7 | Vista previa arriba, línea de tiempo debajo, herramientas con nombre | Local (E3), sin IPA | La vista previa ocupa más que antes a 320 y 430 |
| 5–7 | Reproducir, deshacer, rehacer | IPA | Siempre a la vista con letra grande |
| 5–7 | Exportar siempre accesible | Local (E3), sin IPA | Arriba, a un toque desde cualquier herramienta |
| 5–7 | Pantalla completa | Local (E3), sin IPA | Entrar y salir sin perder el punto de reproducción |
| 5 | Editar: dividir, recortar, ordenar, duplicar, velocidad | IPA; varios trozos, bien en simulador (52462704818) | Vídeo real en iPhone |
| 5 | Silenciar trozo, volumen, fundidos | Bien en simulador (52462704818); la IPA 0.21.0 aún lleva los fallos | Próxima IPA y oírlo en iPhone |
| 5 | Audio: música | A medias: varios sonidos, moverlos, recortarlos y dividirlos (4c; bien en simulador, no en la IPA); repetirlos (4d, en el PC) | Oírlo en iPhone |
| 5 | Audio: grabar voz | Hecho en el PC (4e), sin probar con un micrófono de verdad | Voz en su sitio, con el retardo medido en iPhone |
| 5 | Texto y títulos animados | Hecho en el PC, quieto (4f), animado (5a) y por puntos (5b); todo ello, bien en simulador; en iPhone, pendiente | Lo exportado coincide con la vista previa |
| 6 | Superposición de foto o vídeo | Foto (4f) y vídeo (4g), hechas en el PC | Mover, escalar y tiempo propio; máximo de capas medido |
| 6 | Pegatinas y efectos en vídeo | Pegatinas (4f) y 23 efectos, hechos en el PC; efectos, bien en simulador; en iPhone, pendientes | Usan el catálogo de AllThis |
| — | Transiciones | 15 hechas en el PC (4h) y bien en simulador; en iPhone, pendientes | Solapan y acortan el total, que se enseña |
| 6 | Filtros y Ajustar | IPA; el giro se arregló y se probó en simulador | Vídeo vertical real, con y sin color, en iPhone |
| 7 | Formato (relación de aspecto) | IPA | Lo exportado tiene la medida elegida |
| 7 | Fondo de color o desenfocado | Pendiente (E10) | Se ve igual al exportar |
| 6 | Subtítulos automáticos editables | Investigar (Speech en el propio iPhone) | Español sin red, tiempos medidos, siempre editables; a mano si no se puede |
| 5 | Portada | Pendiente (E11) | Fotograma exacto con su color y encuadre |
| 1, 2 | Montaje automático | Depende de fotos como trozo y transiciones | Reglas propias; deja un proyecto normal y editable |
| — | Croma y fotogramas clave | Croma, hecho en el PC para vídeos de encima (4i), y bien en simulador. Fotogramas clave, hechos en el PC para textos y capas (5b), y bien en simulador; al propio vídeo no se le pueden poner. En iPhone, todo pendiente | Según el plan general |

### Editor de foto (facilidad de CapCut + lienzo de Canva)

| Referencia | Función | Estado | Criterio de aceptación |
|---|---|---|---|
| 2 | Recortar, girar, perspectiva, color, 27 filtros, 17 luces y texturas, 10 marcos | IPA | — |
| 2 | Texto, textos con diseño, pegatinas, iconos, ilustraciones y formas sobre la foto | Local (E5), sin IPA | Se añaden, editan, guardan y exportan sin salir del editor (E4, E5) |
| Canva | Capas, alinear, guías, grupos | Local (E5) en foto: orden, guías, posición, conjuntos y elegir varias. IPA en diseño | Las mismas herramientas en los dos sitios |
| Canva | Fondo: quitar, color, desenfocar, otra foto | Local (E5): botón «Fondo» propio; sin ver con Vision en iPhone | Un toque busca el sujeto y ofrece quitar, color, desenfocar u otra foto |
| Canva | Estilos reutilizables | Local (E7), sin IPA: colores, letras, logos y estilos de objeto | Lo guardado en un sitio sirve en el otro |
| 2 | Retoque | Investigar | No se ofrece hasta medir el resultado |
| — | Exportar siempre accesible | Local (E5), sin IPA | Arriba, a un toque |

### Editor de diseño

| Referencia | Función | Estado | Criterio de aceptación |
|---|---|---|---|
| Canva | Capas, textos, 38 formas, 282 pegatinas, 188 iconos, 32 ilustraciones, páginas, PNG/JPEG/PDF | IPA | — |
| 2 | Portadas y carteles | IPA, con plantillas | — |
| — | Diseño como vídeo o animado (D7) | **En marcha.** Hecho en el PC: páginas a MP4 con su duración, transiciones entre páginas y vista previa. Siguen: objetos animados y seguir en el editor de vídeo. Sin probar en iOS | Lo exportado coincide con la vista previa |

### Inteligencia artificial (investigación aparte, sin botones)

| Captura | Función | Situación | Qué haría falta |
|---|---|---|---|
| 2 | Foto de producto | Viable en parte sin IA nueva: quitar el fondo + plantilla propia | Ver el recorte de Vision en un iPhone |
| — | Editar escribiendo («más luz y recorta a cuadrado») | Investigar: órdenes de texto que usan acciones existentes | Explicar cada acción antes de hacerla y poder deshacerla |
| 2 | Texto a imagen | Investigar: solo lo que Apple dé en el iPhone | Comprobar la API, iPhone compatibles y calidad |
| 5 | Avatar | Investigar; sin vía gratuita y local conocida | — |
| — | Subir resolución | Investigar; hoy solo se amplía la medida | Comparación medida contra el escalado normal |
| Editor de foto | Mejorar e iluminación inteligente | No existen. Hay luz, color, curvas y zonas a mano | Mejora automática con reglas propias o filtros de Apple, comparada con el original y con deshacer |
| Editor de foto | Borrar objetos y rellenar el hueco | **Hecho en el PC** (1-ene): «Borrar», en Retoque, con relleno propio a partir del entorno | iPhone (en el simulador, bien: 53137706948); RAW. En las fotos puestas encima, hecho en el PC (2-ene) |
| Editor de foto | Ampliar la foto por fuera | No existe | Lo mismo: sin generación local comprobada no se ofrece |

Nada de esto usará nube, cuentas ni pagos, ni mandará fotos fuera del iPhone.

## 2. Pantallas y menús

La **distribución** está fijada por Bruno (28-dic, capturas 2, 5, 6 y 7), con los colores del tema de AllThis. El **aspecto** está aprobado, con
tres imágenes suyas (privadas, fuera del repositorio), para el **inicio** (luz suave del tema, dos accesos con degradado, tarjetas claras) y
para los **editores de vídeo y de foto** (fondo carbón neutro, entonces solo ahí; en foto, bandeja con botones redondos y secciones abajo).

**De dónde sale cada cosa.** Lo que hay en AllThis se ha leído en el código. De CapCut solo se sabe lo que enseñan las siete capturas y
tres artículos suyos (leídos el 28-dic): no se ha recorrido su app. Esos artículos nombran pocos menús del móvil, y lo que cuentan de
PC y web no se usa aquí:
- [Edición de vídeo](https://www.capcut.com/resource/free-video-edit): «New video», elegir clips, tocar uno para recortarlo por los bordes, «Split»,
  «Text» → «Auto captions», «Audio» (música o voz grabada) y exportar arriba. No detalla Efectos, Filtros, Ajustar, Pegatinas, Formato ni Fondo.
- [AutoCut](https://www.capcut.com/resource/capcut-autocut): elegir fotos o vídeos → montaje con plantilla → cambiar música, plantilla, cortes u orden → «Export».
- [Retoque de foto en iPhone](https://www.capcut.com/resource/how-to-retouch-a-photo-for-free): «Retouch», o «All tools» si no está a la vista → elegir retrato → «Adjust»,
  «Face» (suavizado de 0 a 100), «Filters» → visto → «Export».

Lo que sigue es, por tanto, un diseño propio, no una copia de sus submenús.

### 2.1 Árbol de navegación

El inicio ya está en la app (E1). En los editores, esto es el **objetivo**; las marcas dicen qué falta:
✔ la función existe, ◐ existe en Diseño y se puede reutilizar, ○ no existe.

```
AllEdit
├─ Nuevo vídeo ✔ → selector de Apple (solo vídeos) → editor
├─ Editar foto ✔ → selector de Apple (una) → editor
├─ Nuevo diseño ✔ → medida → editor · Plantillas ✔
├─ Herramientas: abren el selector y después el editor en esa herramienta ✔
│    Recortar · Filtros · Efectos · Quitar fondo (o Zonas, si no hay Vision) · Velocidad · Marcos · Varias fotos · Más
└─ Proyectos: juntos, con filtro y búsqueda ✔ → abrir · nombre · duplicar · borrar con confirmación ✔

Editor de vídeo
├─ Arriba: Cerrar ✔ · medida (Original, 720p, 1080p, 1440p, 4K) y calidad (Alta, Normal, Ligera) ✔ · Exportar ✔
├─ Bajo la imagen: Pantalla completa ✔ · Antes ✔ (solo quita el color) · fotograma atrás / reproducir / adelante ✔ · Deshacer · Rehacer ✔
├─ Pistas: Vídeo ✔ · Audio ✔ · Texto ○ · Superposición ○ · + al final ✔
├─ Nada elegido: Editar · Audio · Texto ○ · Efectos ○ · Superposición ○ · Subtítulos ○ · Filtros · Ajustar · Pegatinas ○ · Formato · Fondo ○
├─ Trozo elegido: ‹ · Dividir · Empezar aquí · Acabar aquí · Velocidad · Volumen · Encuadre · Duplicar · Quitar · Mover antes · Mover después ✔
├─ Audio elegido: ‹ · Volumen · Subir al empezar · Bajar al acabar · Cambiar · Quitar ✔ · Mover · Recortar ○
└─ Texto o capa elegidos ○: ‹ · Contenido · Letra · Color · Tamaño y giro · Posición · Efectos · Opacidad · Duplicar · Quitar

Editor de foto
├─ Arriba: Cerrar · nombre del proyecto · medida (Original, 2048, 1080) · Exportar ✔
├─ Bajo la imagen: Antes · Deshacer · Rehacer ✔
├─ Secciones de abajo ✔
│    Filtros: Filtros · Efectos · Marcos          Retoque: Fondo · Zonas · Detalle
│    Ajustar: Recortar · Luz y color · Perspectiva          Capas: Foto · cada capa · Añadir · Ordenar
│    Elementos: Texto · Pegatinas · Formas · Textos con diseño · Iconos · Ilustraciones · Foto · Logo (si hay)
└─ Capa elegida: la fila de capas y ‹ · Texto o dibujo · Letra · Color · Tamaño y giro · Posición · Efectos · Opacidad · Estilo · Duplicar · Orden · Fijar · Quitar ✔
```

En la app no saldrá ningún botón marcado con ○ hasta que su función guarde, deshaga y exporte.

### 2.2 Qué hay dentro de cada menú

**Vídeo.** El historial de cada editor guarda 100 pasos; un deslizador cuenta como un paso al soltarlo.

| Menú | Se abre en | Disponible hoy | Reutilizable de Diseño | Pendiente o condicionado | Deshacer | Cómo se comprueba |
|---|---|---|---|---|---|---|
| Editar | Fila de abajo, o tocando un trozo | Dividir, empezar y acabar aquí, principio y final por fotogramas, mover, duplicar, quitar; velocidad ×0,25–×4; volumen; encuadre (entero o llenar, ampliar 100–400 %, posición, girar, espejo) | — | Curvas de velocidad, marcha atrás, congelar, recorte libre | Sí | Duración y orden de lo exportado, con varios trozos y sonido |
| Audio | Fila de abajo, o su pista | Hasta 12 audios desde Archivos: mover, recortar, dividir, duplicar, volumen, subida y bajada (0–5 s), repetir, cambiar, quitar. Sonido de cada trozo | — | Forma de onda (V1). Sin catálogo de canciones | Sí | Niveles y tiempos medidos en el archivo |
| Texto | Fila de abajo, o su pista | Hecho en el PC, sin animar (4f) | Letra, tamaño, color, contorno, sombra, alineación, textos con diseño | Capas de vídeo con tiempo propio (4f); animaciones después | Sí, al hacerlo | El fotograma exportado coincide con la vista previa |
| Efectos | Fila de abajo | Nada en vídeo (en foto, 17 luces y texturas, 10 marcos, grano, viñeta) | — | Necesita 4f y medir velocidad en iPhone | Sí, al hacerlo | Lo mismo, y tiempo de exportación |
| Superposición | Fila de abajo | Foto, logo y vídeo, hecho en el PC (4f, 4g) | Tamaño, giro, posición, opacidad | Modos de fusión para las fotos | Sí, al hacerlo | Máximo de capas medido en iPhone |
| Subtítulos | Fila de abajo | Nada | Estilos de texto | A mano, tras Texto. Automáticos: investigar Speech en el iPhone | Sí, al hacerlo | Errores y tiempos medidos en español, sin red |
| Filtros | Fila de abajo | 27 filtros por grupos con intensidad, por trozo o igual en todos | — | — | Sí | Color de lo exportado; falta vídeo real en iPhone |
| Ajustar | Fila de abajo | Luz, contraste, altas luces, sombras, blancos, negros, saturación, viveza, temperatura, tinte; curvas; por color; sombras y luces; mis ajustes | — | Nitidez, ruido y viñeta en vídeo | Sí | Lo mismo |
| Pegatinas | Fila de abajo | Hecho en el PC (4f) | 282 pegatinas, 188 iconos, 32 ilustraciones, 38 formas | Capas de vídeo (4f) | Sí, al hacerlo | Como Texto |
| Formato | Fila de abajo | Como el primero, 9:16, 4:5, 1:1, 16:9, 3:4, 2:3; para todo el vídeo | — | — | Sí | Medida del archivo |
| Fondo | Fila de abajo | Nada: las bandas de «Entero» no se pueden cambiar | Colores y degradados | Color y desenfoque (E10) | Sí, al hacerlo | El archivo coincide con la vista previa |

**Foto.**

| Menú | Disponible hoy | Pendiente o condicionado |
|---|---|---|
| Recortar | 7 formas, ampliar 100–500 %, posición, girar, espejo, enderezar ±45°, perspectiva y cuatro esquinas (Enderezar o Cancelar) | Proporción libre |
| Ajustar | Lo mismo que en vídeo, y revelado si es RAW | — |
| Filtros, Efectos, Marcos, Detalle | 27 filtros, 17 luces y texturas, grano, viñeta, 10 marcos con grosor y color, nitidez y ruido con vista al 100 % | Buscador dentro del catálogo |
| Zonas y Fondo | Sujeto, persona, objeto, óvalo, degradado y pincel, hasta 8; quitar, desenfocar, color u otra foto de fondo | Sin ver en un iPhone |
| Texto, Pegatinas, Formas | Todo lo de Diseño sobre la foto, con capas; hasta 100 | Modos de fusión y dibujo a mano (F2) |
| Retoque de piel u objetos | Nada: la sección «Retoque» solo reúne Fondo, Zonas y Detalle | Bloque 6 |
| Varias fotos | Poner y quitar ajustes a varias, con deshacer; exportarlas juntas | — |

### 2.3 Sobre qué actúa cada herramienta

| Elegido | Actúa sobre | Ejemplos |
|---|---|---|
| Nada, en vídeo | Todo el vídeo | Formato, música, exportar |
| Un trozo | Ese trozo («Igual en todos» lo extiende) | Velocidad, volumen, encuadre, filtro, ajustes |
| Nada, en foto | La foto entera | Recortar, ajustar, filtro, efectos, marco |
| Una zona | Lo de dentro o lo de fuera | Luz, desenfoque, quitar el fondo |
| Una capa | Solo ese objeto; la foto no cambia | Letra, color, tamaño, giro, opacidad, orden, fijar |

Se trabaja con el trozo que está bajo la marca del centro. En vídeo, tocarlo (o «Editar») lo marca y cambia la fila de abajo; «‹» o el gesto de
volver regresa a todas las herramientas. Sin elegirlo, sus bordes no recortan.

### 2.4 Recorrido completo

1. **Importar.** El selector de Apple entrega solo lo elegido. El original no se toca: se trabaja con una copia. Se puede cancelar mientras llega.
2. **Elegir** un trozo, el audio, una zona o una capa. Sin elegir nada, se actúa sobre todo.
3. **Editar.** Se ve al momento. El panel se abre bajo la imagen, que se hace más pequeña pero no se tapa.
4. **Confirmar o cancelar.** ✓ cierra el panel; el cambio ya está guardado y Deshacer lo quita. Las cuatro esquinas y «elegir objeto» tienen su
   propio Cancelar, que no cambia nada. **Pendiente:** un cancelar general que devuelva el panel a como estaba al abrirlo.
5. **Exportar.** Medida y calidad arriba. Se crea un archivo nuevo en Fotos o donde se elija al compartir; sigue aunque se salga de la pantalla, y se puede
   cancelar o reintentar. Vídeo en MP4 (HEVC, sin HDR); foto en JPEG, o PNG si se quitó el fondo.

### 2.5 Letra grande y accesibilidad

Los nombres no desaparecen: las filas se deslizan y la opción elegida se coloca sola a la vista. «Añadir», en las capas, queda fuera de lo que se
desliza. A 320 se quita el nombre del proyecto de la barra, no Exportar. Ya es así en vídeo, foto y diseño. Desde el 29-dic el carbón es de todo AllEdit, con su inicio, y el acento es verde con cualquier tema; fuera de AllEdit, los temas de siempre; VoiceOver, notch y teclado.

## 3. Orden

| Entrega | Contenido | Necesita |
|---|---|---|
| E0 | Esta matriz y muestras de las tres pantallas | Visto bueno de Bruno antes de extender |
| E1 | Inicio de AllEdit funcionando, con bloqueo por Face ID | E0 |
| E2 | Nombre y duplicar en foto y vídeo, miniatura de vídeo guardada, tira de plantillas, ficha en Inicio | E1 |
| E3 | Exportar arriba en foto y vídeo, fila de música, vista previa según la forma del vídeo, panel de recorte aparte, nombres visibles al 200 % | E0 |
| E4–E5 | Capas en foto (guardado y exportación) y pestaña «Añadir» | E0 |
| E6 | Foto con capas en simulador y iPhone, 12 y 48 MP. Bien en el simulador con iOS 26.5 (52408403960); falta verla en un iPhone | E5 |
| E7–E8 | Fotos sueltas, logos y letras propias; foto en plantilla; recibir una imagen de otra app (hecho en PC) | E5 |
| E9 | Prueba de vídeo con varios trozos, sonido y música; después 4c, 4d y 4e | Bruno autoriza seguir (29-dic) sin esperar a su prueba; el vídeo real sigue haciendo falta para darlo por bueno |
| E10 | Fotos como trozo, fondo, capas con texto y pegatinas (4f, 4g), transiciones (4h) | E9 |
| E11 | Portada, montaje automático, plantillas de vídeo (hechas en el PC), papelera | E10 |

**Desde el 31-dic, lo primero de las ampliaciones nuevas es el fotomontaje (§5), por delante del vídeo profesional (§6).** Empieza al cerrar la validación en marcha.

Cada entrega lleva pruebas, capturas a 320 y 430 y sus límites. No se dirá «mejor» ni «equivalente»: se medirán pasos, legibilidad,
precisión y resultado exportado.

## 4. Lo que falta frente a CapCut y Canva (29-dic-2026)

**AllEdit tiene bastantes menos capacidades que las dos.** El rediseño y el editor básico no cierran el encargo, y nada de esto es equivalencia.

De dónde sale: el código de `00f38d2` leído por dos lecturas independientes, y páginas públicas oficiales. De Canva solo se pudo leer entera su ficha
de App Store; el resto son extractos de buscador, porque su web no deja leerla. No se han recorrido las apps, así que puede faltar algo.

**Dónde está cada cosa.** «IPA» es la 0.21.0 (24); «Local», hecho en el PC después y sin IPA; «Simulador», ejecutado con el motor de Apple en GitHub.
**En un iPhone real no hay nada comprobado**: el de referencia es el iPhone 13 Pro Max de Bruno, y el simulador no lo sustituye.

| Lo que ya hay | IPA | Local | Simulador | iPhone |
|---|---|---|---|---|
| Vídeo: una pista, cortes, velocidad ×0,25–×4, encuadre, formato, color, una música, volumen y fundidos | Sí | Sí | Color y giro, sí; varios trozos, orden, música y fundidos, sí; sonido a otra velocidad al exportar, sí; volumen por trozos, sí, a la tercera (52462704818). Los dos arreglos de sonido no están en la IPA. Sin probar: el sonido de la vista previa a otra velocidad | No |
| Vídeo: varios sonidos (4c) | No | Sí | Sí: montaje y archivo, hasta 12 a la vez (52462704818); los gestos con el dedo, no | No |
| Vídeo: repetir un audio (4d) | No | Sí | Sí (52516579242) | No |
| Vídeo: cambiar o quitar un archivo que falta (4d) | No | Sí | No | No |
| Vídeo: grabar la voz (4e) | No | Sí | No | No: hay que medir si encaja con la imagen |
| Vídeo: bajar la música al hablar (4e) | No | Sí | Sí (52516579242) | No |
| Vídeo: texto, pegatinas y formas encima, con su tiempo (4f) | No | Sí | Sí (52516579242) | No |
| Vídeo: fotos y logos encima, con su tiempo (4f) | No | Sí | No: sin caso todavía | No |
| Vídeo: aspecto nuevo, Exportar arriba, fila de música, pantalla completa | No | Sí | No | No |
| Foto: recorte, color, filtros, efectos, zonas, fondo, RAW, lotes | Sí | Sí | En parte, dentro de la prueba de capas | No |
| Foto: capas, otra foto, logos, letras propias, plantillas | No | Sí | Sí (52408403960) | No |
| Diseño: capas, páginas, 54 plantillas, Mi estilo, PNG, JPEG y PDF | Sí | Sí | No | No |
| Inicio común, nombre y duplicar | No | Sí | No | No |

### 4.1 Herramientas

| Editor | Falta | Qué se reutiliza | Entrega |
|---|---|---|---|
| Vídeo | Transiciones: probarlas en el simulador y en el iPhone; más tipos | Pintor propio | 4h, hechas en el PC |
| Vídeo | Croma: probarlo en el simulador y en el iPhone; también en fotos de encima | Tabla de color con transparencia | 4i, hecho en el PC para vídeos |
| Vídeo | Separar el sonido y sacar el audio de otro vídeo: probarlo en el simulador y en el iPhone | VideoLift | 4j, hecho en el PC |
| Vídeo | Puntos de volumen: probarlos en el simulador y en el iPhone | VideoLevels | 4j, hecho en el PC |
| Vídeo | Ecualizador | VideoEq | 4j, hecho en el PC; sin ejecutar en iOS |
| Vídeo | Fotogramas clave con aceleración, títulos animados, curvas de velocidad | Encuadre, curvas y textos de Diseño | Bloque 5 |
| Vídeo | Subtítulos a mano, con estilo y siempre editables | Texto de 4f | 4s, tras 4f |
| Vídeo | Foto como trozo, congelar un fotograma, fondo de color o desenfocado | Fotogramas del motor; colores de Diseño | E10 |
| Vídeo | Portada, montaje automático, papelera de proyectos | Huecos y favoritas de Diseño | E11 |
| Vídeo | Marcha atrás, forma de onda | Lector y escritor de la exportación; formas | V1, tras el bloque 5 |
| Vídeo | Estabilizar, cámara lenta suave, reducir ruido del sonido | Nada útil todavía | Investigar (§6) |
| Vídeo | HDR, volumen por encima del 100 % | — | Investigar; hoy el HDR sale con color normal |
| Foto | Retoque de retrato (piel, manchas) | Zonas de persona y pincel | Bloque 6, midiendo el resultado |
| Foto | Collage: elegir varias y repartirlas solas | 6 plantillas de collage; huecos | **Hecho en el PC** (M6, primera parte). El recorte libre, en M2 |
| Diseño | Color, filtros y quitar el fondo de una foto **sin salir del diseño** | Todo el editor de foto | M1 y M3 (§5) |
| Foto y diseño | Goma para borrar parte de un trazo (mezclas, dibujo a mano y QR, hechos en el PC) | Trazos guardados uno a uno | F2 (nueva) |
| Diseño | Listas, y tamaño o letra distinta por palabra (color, negrita, cursiva, subrayado y resaltado por palabra, y texto en curva, hechos en el PC) | Dibujo de texto | F2 (nueva) |
| Diseño | Tablas y gráficos con datos | Formas, grupos y colores de Mi estilo | F3 (nueva) |
| Diseño | Animar objetos y páginas; exportar en vídeo o GIF; vídeo dentro del diseño | Páginas y escritor MP4 | D7: páginas a MP4 con transiciones, hecho en el PC; lo demás, por entregas |
| Diseño | SVG y PDF con texto de verdad | Formas vectoriales | Investigar: Skiko no trae PDF |
| Todos | Llevarse un proyecto a otro iPhone y meterlo en las copias de AllThis | Cada proyecto ya es una carpeta | F3 (nueva) |
| Todos | Trabajar varias personas a la vez, comentarios | — | Fuera: necesita servidor y cuentas |

### 4.2 Contenido de catálogo

No sustituye a ninguna herramienta de arriba: cientos de pegatinas no son una transición.

| Contenido | Hoy | Falta | Entrega |
|---|---|---|---|
| Plantillas | 78 de diseño en el PC (54 en la IPA), 12 de ellas logos editables; y 14 de vídeo en el PC | Animadas y de edición de foto; guardar una propia | F4 (foto y diseño); E11 (vídeo) |
| Transiciones | 15, y algunas con varias direcciones | Verlas en el iPhone | 4h |
| Animaciones de texto y capas | 16 de entrada y salida, 7 continuas y movimiento por puntos (en el PC) | Verlas en el iPhone; puntos en el propio vídeo; animar subtítulos | Bloque 5 |
| Efectos en vídeo | 27 filtros y 23 efectos, con grano y bordes oscuros (en el PC) | Medir la velocidad en el iPhone; puntos de cómic; ponerlos en los vídeos de encima | Tras las transiciones |
| Música y efectos de sonido | 0 | Solo propios o con licencia comprobada | Investigar |
| Fotos y vídeos de archivo | 0 | Lo mismo; pesan mucho dentro de la app | Investigar |
| Pegatinas, iconos, ilustraciones, formas | 282, 188, 32 y 38 | Todas son fijas; animadas, tras el bloque 5 | Sin prisa |
| Letras | 13 (una es la del sistema) y hasta 10 propias | Más, con licencia OFL | F4 |

Canva anuncia más de un millón de plantillas gratis. No se intenta igualar el número: se crece por usos reales.

### 4.3 Inteligencia artificial

Aparte y sin botones. Cada una necesita su evaluación de licencia, compatibilidad, calidad, memoria y tiempo en el iPhone 13 Pro Max. Ninguna está prometida.

| Falta | Situación |
|---|---|
| Subtítulos automáticos | Lo más viable: AllThis ya pasa voz a texto, pero sin tiempos y sin exigir que se haga dentro del iPhone. Las dos cosas son condición |
| Quitar el fondo a una persona en vídeo | Vision ya lo hace en una foto; falta que sea estable y rápido fotograma a fotograma |
| Leer un texto con voz, traducir subtítulos | Investigar las voces de iOS; el traductor ya existe |
| Mejora automática de color | Posible con reglas propias, sin modelo |
| Borrar un objeto y rellenar | **Hecho en el PC**, en Foto |
| Ampliar por fuera | Sin motor. Investigar uno local |
| Más resolución de verdad | Sin motor. Agrandar no recupera detalle, y la app lo dice |
| Generar imágenes o vídeo | Sin motor. No se ha autorizado instalar modelos |
| Avatar o cara 3D | Sin vía conocida. [GNM](https://github.com/google/GNM), propuesto por Bruno, necesita Python y no demuestra funcionar en un iPhone |
| Cambiar la voz, limpiarla, letras de canciones | Investigar, sin prioridad |

### 4.4 Bloque 4c, varios sonidos: hecho, y bien en el simulador (29-dic)

- **Recorrido:** Audio → Añadir → el sonido aparece en su pista, en la marca → moverlo, recortarlo por los dos lados, dividirlo, duplicarlo o quitarlo, con el dedo o con
  botones → deshacer → cerrar y volver a abrir → exportar.
- **Guardado:** los proyectos de hoy se abren igual. Uno con varios sonidos no lo abrirá una versión anterior, que lo dirá en vez de estropearlo.
- **Exportación:** lo que se oye en la vista previa y en el archivo, con la misma mezcla.
- **Límites:** un sonido nunca alarga el vídeo; como mucho 12, hasta medir en un iPhone; varios fuertes a la vez pueden saturar; sin forma de onda; al arrastrar no se
  desplaza sola la línea de tiempo; sin catálogo de canciones.
- **Prueba:** cuentas y pantallas en el PC, a 320 y 430 y con letra al 200 %; varios tonos medidos en el simulador. En el iPhone, pendiente.

Hecho en el PC después: 4d (repetir, y cambiar un archivo que falta), 4e (grabar voz, y bajar lo demás al hablar) y 4f (textos, pegatinas, formas, fotos y logos encima).

Hecho en el PC también: 4g, el motor y la pantalla (vídeos encima del vídeo), con su mezcla y su marco. Falta verlo en el simulador y en el iPhone.

**Orden desde el 30-dic, pedido por Bruno.** Amplía lo que ya había; no son bloques nuevos:
1. Cerrar los subtítulos (4s) en el simulador: hecho (52733052012).
2. Vídeo: transiciones (4h) y efectos (apartado 4.2); después, animaciones de textos y capas (bloque 5), croma (4i) y 4j.
3. Diseño y foto: plantillas y herramientas para postales, invitaciones, carteles y logos editables (F4), con lo que necesiten de F1, F2 y F3. Se reutilizan capas, textos, formas y catálogo. **Primera parte hecha en el PC:** texto en curva, 12 logos con «Crear un logo», 4 postales, 4 invitaciones y 4 carteles. **Segunda parte hecha en el PC:** mezclas entre capas de foto y de diseño, dibujo a mano, código QR y estilo por palabra. Falta probarlo todo en iOS.

Recursos propios o con licencia compatible, sin servicios de pago. Cada entrega tiene que funcionar al guardar, deshacer y exportar, con capturas y límites. AllEdit no se da por equivalente a CapCut o Canva ni por terminado.

#### Diseño de 4g: vídeo encima del vídeo (hecho en el PC y bien en simulador; iPhone, pendiente)

- **Recorrido:** Encima → Vídeo → elegir → colocar con el dedo → «Cuándo se ve» → Exportar. Sus herramientas: recortar, velocidad, volumen, filtros y ajustes, tamaño y giro, opacidad, marco y modo de fusión.
- **Datos:** cada uno es un trozo como los de abajo (archivo, recorte, velocidad, volumen y color) con su sitio (centro, ancho, giro, opacidad) y su enganche a la imagen, igual que un texto. Va siempre
  por debajo de textos, pegatinas y fotos, y se dice. Un proyecto que lo use pasa a la versión 7.
- **Motor:** los que no coinciden comparten pista; los que coinciden, no. El compositor propio pide todas las pistas del momento (`requiredSourceTrackIDs`) y los pone uno sobre otro. Aquí la vista previa y el
  archivo sí usan el mismo dibujo. Los tramos se parten donde aparece o desaparece uno, como con las capas.
- **Sonido:** una pista por cada vídeo de encima que suene, con la mezcla actual y «Lo demás, al hablar».
- **Memoria al exportar:** cada fotograma pintado pasa por objetos de iOS que Kotlin no suelta hasta que recoge, sin saber lo que pesan. Ahora se cuentan y se recoge cada 192 MB. Si a la app le quedan menos de
  seis fotogramas del resultado (199 MB en 4K, nunca menos de 150), recoge, espera hasta dos segundos y, si no basta, se para y lo dice. No quita nada ni cambia el tamaño elegido.
- **Límites:** no alarga el vídeo; dos a la vez además del de abajo, hasta medir en el iPhone 13 Pro Max cuántos vídeos 4K puede leer a la vez.
- **Prueba:** tiempos, orden, posición y guardado en el PC; en el simulador, tonos y colores conocidos con dos vídeos a la vez, orientación y sonido de cada uno. iPhone, pendiente.
- **Orden:** 1) datos, plan y motor con un vídeo encima; 2) pantalla y herramientas; 3) modos de fusión y marco. El marco se pone con el vídeo derecho y después gira todo junto; las mezclas son las de Core Image y su prueba compara con las fórmulas de la norma del PDF.

Referencia para títulos y transiciones: [cinetic](https://github.com/Leonxlnx/cinetic), propuesta por Bruno. Es una guía para crear piezas con código en un ordenador, no un motor
de iPhone. Se estudiará al llegar al bloque 5, mirando antes su licencia y sin usar su música ni sus recursos.

### 4s · Subtítulos a mano, por pasos

1. **Hecho (30-dic):** leer y escribir SRT, WebVTT y TXT (`Subtitles`), con código propio y sin nada de Buzz. Cuenta lo que no entra, para decirlo.
2. **Hecho (30-dic), datos y guardado** (`VideoCaptions`): cada subtítulo va enganchado a la imagen, como las capas, para seguir en su sitio al cortar, mover o acelerar. Un solo estilo para todos. No gastan las 40 capas.
   Si su imagen queda recortada se esconden y vuelven al alargarla. Al acelerar duran menos. Uno no pisa a otro. Hasta 1.000 por vídeo; proyecto en versión 8.
3. **Hecho en el PC (30-dic), dibujo** (`CaptionInk`): con las letras de Diseño, encima de todo. La vista y el archivo usan el mismo dibujo; el motor de iOS no cambia, pero falta verlo allí.
4. **Hecho en el PC (30-dic), pantalla** (`VideoCaptionPanels`): fila «Subtítulos» con su pista; escribir volviendo a oír el trozo y pasando al siguiente; lista para corregir, dividir, juntar y quitar; cómo se ven; abrir SRT o WebVTT y sacar SRT, VTT o TXT.
5. **Pruebas:** tiempos, guardado y pantalla, hechas en el PC. El archivo exportado, en el simulador: caso «subtítulos», bien (52733052012). iPhone, pendiente.

Los automáticos van aparte: solo si iOS puede hacerlo dentro del iPhone, en español y con tiempos.

### 4h · Transiciones (hechas en el PC el 30-dic; bien en simulador; iPhone, pendiente)

- **Recorrido:** botón en cada corte, o Editar → «Transición» → elegir con una muestra dibujada → hacia dónde → cuánto dura → «Igual en todos» → deshacer → exportar.
- **Quince:** Disolver, Por negro, Destello, Desenfoque, Cubrir, Empujar, Barrido, Cortina, Puertas, Persianas, Círculo, Acercar, Girar, Píxeles e Interferencia. Dibujo propio.
- **Tiempo:** los dos trozos se ven a la vez, así que el vídeo se acorta. La pantalla dice cuánto queda. De 0,2 a 3 segundos; si un trozo es corto, la transición se acorta sola.
- **Sonido:** el de un trozo baja mientras sube el del otro.
- **Guardado:** un proyecto con transiciones pasa a la versión 9; una AllThis anterior no lo abre y no lo toca. Sin ellas se guarda igual que antes.
- **Dividir:** no deja partir un trozo tan cerca de una transición que esta ya no quepa entera; «Empezar aquí» y «Acabar aquí» sí.
- **Subtítulos que coinciden en la transición:** se reparten ese rato; ninguno se pierde.
- **Límites:** el trozo que pasa al primer puesto guarda su transición sin usarla, y vuelve a aplicarse al moverlo. Solo entre los trozos de abajo, no en los vídeos de encima. La música y la voz se quedan en su minuto. Con dos vídeos encima se leen cuatro a la vez: sin medir en un iPhone.
- **Prueba:** cuentas, guardado y pantalla en el PC. En el simulador, caso «transiciones»: compara lo que sale con lo que debería salir en cada tipo, y mide el cruce del sonido.

### Efectos de vídeo (hechos en el PC el 30-dic; bien en simulador; iPhone, pendiente)

- **Recorrido:** «Efectos» → grupo → elegir con una muestra → se reproduce el trozo → intensidad, ritmo, otra disposición, grano y bordes oscuros → «Igual en todos» → deshacer → exportar.
- **Veintitrés:** luces (cálida, rosada, sol, prisma, desenfocadas, destellos, sueño), niebla, nieve, lluvia, confeti, corazones, película vieja, papel, lienzo, televisor, señal rota, colores separados, mosaico, temblor, latido, fogonazos, espejo y tres iguales. Las hojas de luces y texturas son las propias de las fotos; en vídeo se mueven.
- **Guardado:** un proyecto con efectos pasa a la versión 10; una AllThis anterior no lo abre y no lo toca.
- **Parpadeos:** ninguno pasa de tres por segundo en toda la imagen ni en un cuarto de ella, tampoco con todo al máximo. Hay prueba de ello en el PC.
- **Límites:** uno por trozo y durante todo el trozo; para un momento, se divide antes. Los vídeos de encima no llevan. Sin medir cuánto cuestan en un iPhone.
- **Prueba:** cuentas, guardado y pantalla en el PC. En el simulador, caso «efectos», que compara lo que sale con lo que debería salir en cada uno.

### Animaciones de textos y capas (bloque 5a, hechas en el PC el 30-dic; bien en simulador; iPhone, pendiente)

- **Recorrido:** tocar un texto, pegatina, forma o foto de encima → «Animación» → Entrada, Continua o Salida → elegir con una muestra → duración o ritmo → «Ver» → «Igual en todo» → deshacer → exportar.
- **Dieciséis para entrar y salir:** Aparecer, Subir, Bajar, Desde la izquierda, Desde la derecha, Crecer, Encoger, Rebote, Giro, Voltear, Cortina, Máquina de escribir, Palabra a palabra, Letra a letra, Letras que caen y Línea a línea.
- **Siete continuas:** Latido, Balanceo, Flotar, Girar, Temblor, Parpadeo y Ola.
- **Letra a letra:** las letras alternas se dibujan en dos hojas, para que ninguna lleve un trozo de la de al lado.
- **Guardado:** un proyecto con animaciones pasa a la versión 11; una AllThis anterior no lo abre y no lo toca.
- **Conjuntos:** un grupo se mueve a la vez. Al agrupar se conserva la animación que hubiera.
- **Límites:** ni en subtítulos ni en vídeos de encima. Los fotogramas clave van aparte (5b). Un texto de más de 80 letras va por palabras o por líneas. Con sombra, desenfoque o contorno, letra a letra puede verse un trozo de la letra vecina mientras se mueve. Si se mueven a la vez varias cosas muy grandes, pierden detalle y se avisa. Sin medir cuánto cuestan en un iPhone.
- **Prueba:** cuentas, guardado y pantalla en el PC. En el simulador, caso «animaciones»: compara el archivo con lo que dibuja la pantalla.

### Puntos: fotogramas clave en textos y capas (bloque 5b, hecho en el PC y bien en simulador el 30-dic; iPhone, pendiente)

- **Recorrido:** tocar un texto, pegatina, forma o foto de encima → «Animación» → «Puntos» → parar el vídeo en un momento → «Poner punto» → ir a otro → arrastrar la capa o usar los controles → «Ver» → deshacer → exportar.
- **En cada punto:** sitio, tamaño, giro y opacidad. Mover la capa donde no hay punto crea uno, y la capa de partida no cambia. También fuera de «Puntos»: una capa que ya los lleva se coge donde se ve, y al arrastrarla queda un punto ahí.
- **De un punto a otro:** Suave, Constante, Frena al llegar, Acelera o De golpe.
- **Con lo demás:** se suma a la entrada, la salida y la continua. Al recortar, dividir, juntar en un conjunto o pasar a «Todo el vídeo», el camino sigue en la misma imagen.
- **Guardado:** un proyecto con puntos pasa a la versión 12; una AllThis anterior no lo abre y no lo toca.
- **Límites:** ni en subtítulos, ni en vídeos de encima, ni en los trozos del vídeo. Hasta 40 puntos por capa. Sin curvas dibujadas a mano. Lo ampliado se dibuja al triple como mucho; de ahí en adelante pierde detalle. Con varias cosas sueltas elegidas a la vez se mueven enteras, sin crear puntos. Al juntar capas, el conjunto lleva un solo camino: el de la primera que tenga. Sin medir cuánto cuesta en un iPhone.
- **Prueba:** cuentas, guardado y pantalla en el PC (`PuntosClaveTest`). En el simulador irá en el caso «animaciones», con un camino por cada ritmo.

### 4j · Sonido (separar el sonido y puntos de volumen, hechos en el PC el 31-dic; bien en simulador; iPhone, pendiente)
- **Separar sonido:** en «Editar» o en un vídeo de encima. El sonido pasa a su propia pista, donde sonaba, con su volumen y sus fundidos, y el vídeo se queda callado. Un solo paso para deshacer.
- **Sonido de un vídeo:** en «Audio», de Fotos o de Archivos. El vídeo no se guarda en el proyecto.
- **Cómo:** se saca una copia en M4A; el original no se toca. A velocidad normal, con hasta un minuto más por cada lado para poder alargarlo; a otra velocidad, solo lo que suena. El formato del proyecto no cambia.
- **Límites:** el sonido separado no sigue al trozo si luego se mueve; cuenta en el máximo de 12 audios; se comprime otra vez (AAC a 192 kb/s).
- **Puntos de volumen:** en un trozo, un vídeo de encima o un audio; hasta 40 en cada uno. No en un audio que se repite.
- **Ecualizador:** hecho en el PC, cinco bandas y seis tonos ya hechos. Con esto 4j queda completo en el PC; falta ejecutarlo en iOS.

### 4i · Quitar un color, o croma (hecho en el PC el 30-dic; bien en simulador; iPhone, pendiente)

- **Recorrido:** «Encima» → un vídeo de encima → «Quitar color» → «Quitar el fondo», o tocar otro color en su imagen o en los botones → «Cuánto quita», «Borde suave» y «Limpiar el reflejo». «Volver a poner el color» lo deshace.
- **Qué hace:** donde estaba ese color se ve lo de debajo. Se puede juntar con el filtro, el marco, el giro, la mezcla y la opacidad de ese vídeo.
- **Cómo:** el color quitado y el filtro van en una sola tabla, la misma en la vista previa y al exportar. Lo blanco, lo gris y lo negro no se transparentan al quitar un color vivo.
- **Guardado:** versión 13 solo si se quita algún color.
- **Límites:** solo vídeos de encima, dos a la vez como mucho; ni fotos ni el vídeo principal. Es un color, no un recorte de la persona: lo que tenga ese mismo color también se va. Una pared marrón claro no se separa de la piel. Pelo fino, sombras fuertes y HDR, sin probar. Lo que cuesta en memoria y tiempo, sin medir.

## 5. Fotomontaje avanzado (pedido el 31-dic; primero de las ampliaciones nuevas)

Recortar a alguien de una foto, ponerlo en otra y que encaje. Es un objetivo, no una promesa de igualar a Picsart, y no tiene que entrar entero en la
próxima IPA. Sin servicios de pago ni envío de fotos. **Nada de esta lista se ha visto todavía en un iPhone.**

### 5.1 Qué hay y qué falta

| Pedido | Ya está en el código | Falta |
|---|---|---|
| Separar persona, objeto o sujeto | **Hecho en el PC**, en la foto principal y en las puestas encima | Ver en el iPhone cómo recorta Vision de verdad |
| Máscara con pincel | **Hecho en el PC**, también en las capas, con pincel fino y lupa | Alternativa al dedo para VoiceOver |
| Recorte libre con el dedo | **Hecho en el PC**: lazo | — |
| Pelo y bordes finos | **Parcial.** A mano: meter o sacar el borde, suavizarlo y limpiar el color del fondo viejo | Pelo automático: investigar |
| Cambiar fondo | **Hecho en el PC**: transparente, color, desenfocado u otra foto, sin mover lo de encima. La foto nueva se gira, se refleja y se endereza; bien en el simulador (53274820619) | Verlo en el iPhone |
| Cambiar una foto y dejar todo igual | **Hecho**: conserva marco, sitio y efectos; el recorte viejo se quita y se avisa | — |
| Varias fotos, tamaño, giro, posición | **Hecho**: hasta 100 capas, con guías y conjuntos | — |
| Contorno, sombra, desenfoque, opacidad | **Hecho** en capas, siguiendo la silueta del recorte | — |
| Modos de fusión | **Hecho**: Normal y 7 más | — |
| Luz y color de una capa | **Hecho en el PC:** luz, contraste, altas luces, sombras, blancos, negros, saturación, temperatura, tinte y curvas (las del color entero y una por canal) | Viveza, por color, y tinte de sombras y luces; verlo en el iPhone (en el simulador, en Foto, bien: 53274820619) |
| Igualar luz y color con el fondo | **Hecho en el PC**: a mano y con un botón que lo propone, en Foto, Diseño y Vídeo | iPhone. En el simulador, bien entre fotos (53295945984); con un vídeo, sin caso propio |
| Perspectiva de una capa | Hecho en el PC (M3): dos inclinaciones y cuatro esquinas | Solo en fotos, no en textos ni formas |
| Sombra en el suelo y reflejo | **Hecho en el PC**, a mano | Colocarla según la luz de la foto: investigar |
| Clonar | **Hecho en el PC** (M4), en la foto principal y en las puestas encima (2-ene) | Medirlo en el iPhone; fotos con transparencia |
| Borrar un objeto y rellenar con el entorno | **Hecho en el PC**, en la foto principal y en las puestas encima (2-ene) | Medirlo en el iPhone; RAW; fotos con transparencia; que marque el objeto solo |
| Collages | **Hecho en el PC**: 6 plantillas, y elegir hasta 20 fotos que se reparten solas en seis estilos, con separación, margen, esquinas y medida | Mira las medidas de las fotos, no lo que hay en ellas; medirlo en el iPhone |
| Letras, pegatinas y formas | **Hecho**: 13 letras y hasta 10 propias; 282 pegatinas, 188 iconos | — |
| Biblioteca de fondos, texturas, marcos | **Hecho en el PC**: 19 luces y texturas, 16 marcos de foto, 39 fondos hechos y 33 motivos, «Mi estilo» para logos, letras y estilos; recortes, fotos y fondos propios guardados (M6) | Probarlo en el iPhone; marco de página en Diseño, sin decidir |
| Guardar con capas para seguir | **Hecho** dentro de la app: el proyecto se reabre entero | Un archivo con las capas para llevárselo a otro iPhone. Formato de Photoshop: investigar |
| Historial | **Hecho en el PC** en Foto, Diseño y Vídeo: ver qué se hizo en cada capa, volver una capa atrás sin tocar las demás y recuperar las quitadas. En Vídeo vuelve también cuándo se ve y cómo se mueve | Hasta 100 pasos; los vídeos de encima y los subtítulos no tienen historial propio; el iPhone |

### 5.2 Entregas

| Entrega | Contenido | Se apoya en |
|---|---|---|
| **M1** | **Hecho en el PC (31-dic):** recortar una foto puesta encima, en Diseño, foto y vídeo: persona, objeto, sujeto o pincel; máscara siempre editable; copiarla y pegarla en otra foto, vídeo o diseño. Bien en el simulador (53107253173) en Foto, sin la búsqueda automática. **Falta:** el iPhone | Zonas, trazos y objetos de la foto; capas |
| **M2** | **Hecho en el PC (31-dic):** lazo con el dedo; borde hacia dentro o fuera, suave y sin el color del fondo antiguo; pincel fino con lupa; cambiar la foto de abajo sin perder el montaje. Bien en el simulador (53107253173) en Foto, sin la búsqueda automática. Girar, reflejar y enderezar la foto nueva, en el PC (2-ene). **Falta:** el iPhone | M1 |
| **M3** | **Hecho en el PC (31-dic):** luz y color por capa; sombra tumbada, de apoyo y reflejo, a mano; perspectiva con mandos y esquinas. Bien en el simulador (53107253173). **Falta:** el iPhone | Color y perspectiva de la foto; sombras |
| **M4** | **Hecho en el PC (1-ene):** pincel de clonar, con recuperar y con mandos. Bien en el simulador (53107253173). **Falta:** el iPhone | Trazos |
| **M5** | **Hecho en el PC (1-ene):** historial por capa, recuperar las quitadas y archivo `.alledit` con capas para llevárselo, en Foto y Diseño. `.alledit`, bien en el simulador (53107253173). Historial por capa en Vídeo, en el PC (2-ene). **Falta:** `.alledit` en Vídeo; el iPhone | Historial del proyecto; va junto a la entrega F3 |
| **M6** | **Hecho en el PC (1-ene):** collage repartido solo; recortes, fotos y fondos propios guardados para otros montajes; más fondos, texturas y marcos. Bien en el simulador (53107253173). **Falta:** el iPhone | Plantillas, huecos, «Mi estilo» |

En todas: el original no se toca, se guarda, se deshace, y lo exportado sale igual que la vista previa. Capturas a 320 y 430, con letra al 100 y al 200 %, y con fotos ficticias.
El recorte se guarda como máscara aparte: quitarlo devuelve la foto entera. Un proyecto con recortes no lo abrirá una AllThis anterior, y tampoco lo tocará.

### 5.3 A mano o automático

- **A mano, viable con lo que hay:** M1 a M6. Buscar persona u objeto ya usa Vision (hace falta iOS 17); cómo recorta de verdad hay que verlo en el iPhone.
- **Automático, por investigar y sin botón hasta medirlo:**
  - Pelo fino: no hemos confirmado ninguna función de Apple que lo haga en una foto cualquiera.
  - Borrar un objeto y rellenar: **hecho en el PC (1-ene)**, en Foto, con cálculo propio a partir del entorno. Se marca a mano. Si corta caras, curvas grandes o dibujos regulares, se nota.
  - Igualar luz y color: **hecho en el PC (1-ene en Foto; 2-ene en Diseño y Vídeo)**, como propuesta que se retoca o se deshace. Medido: mejora la mayoría y empeora 26 de 240 casos.
  - Sombra según la luz de la foto: sin vía conocida; se coloca a mano.
- **Medir en el iPhone 13 Pro Max** antes de darlo por bueno: tiempo de recortar, memoria con 1, 5 y 10 recortes de 12 MP y una foto de 48 MP, fluidez al arrastrar y al pintar, y tiempo de exportar.

## 6. Vídeo profesional y formatos (pedido el 31-dic; después del fotomontaje)

| Pedido | Ya está en el código | Falta |
|---|---|---|
| Plantillas para reels e historias | **Hecho en el PC** (1-ene): 14 de vídeo con huecos, tiempos, transiciones y textos, y «Cambiar vídeo»; además, las de historia en Diseño | Verlas en el iPhone; fotos en los huecos; guardar una propia |
| Reencuadre inteligente entre formatos | **Parcial**: Diseño reparte los objetos; en vídeo se pasan todos los trozos a otro formato colocándolos a mano, en una pantalla (hecho en el PC, 1-ene) | Proponer el encuadre según lo importante. Vision busca caras (iOS 11), personas y zonas que llaman la atención (iOS 13); sin botón hasta probar la calidad en el iPhone |
| Quitar el fondo en vídeo | **Parcial**: quitar un color, en vídeos de encima | Separar a la persona. Vision lo hace desde iOS 15; medir velocidad y parpadeo |
| Máscaras y seguir un objeto | **Parcial**: seis máscaras con forma en los vídeos de encima, hechas en el PC (1-ene); puntos a mano en las capas | Verlas en el iPhone; animarlas; en los vídeos de abajo; después, que una capa siga a un objeto (Vision, iOS 11) |
| Estabilizar | No | Cálculo propio con Vision (iOS 11); recorta los bordes |
| Preajustes de color | **Hecho**: 27 filtros y «Mis ajustes», en foto y vídeo | Verlos en el iPhone |
| Reducir el ruido del sonido | No; hay ecualizador | Probar el aislamiento de voz de Apple (iOS 16) al exportar |
| Montar al ritmo | **Parcial**: marcas a mano, con los cortes y lo de encima encajando en ellas. Hecho en el PC (1-ene) | Verlo en el iPhone; después, buscarlas en un audio propio o autorizado. No se genera música |

Orden: marcas de ritmo a mano y máscaras con forma y plantillas de vídeo y reencuadre a mano (hechos en el PC); y lo que hay que investigar, de uno en uno y midiendo.
Las versiones de iOS salen de la documentación de Apple. Ni la calidad ni la velocidad están probadas.

## 7. Repaso de los encargos de AllEdit (31-dic, pedido por Bruno)

Todo lo acordado, en un solo sitio. El detalle y los límites están en el apartado que se indica; lo que no aparezca aquí no está acordado o se descartó.

- **Hecho**: en el código y con pruebas en el PC. No quiere decir probado en el iPhone. **S**: además, bien en el iPhone simulado.
- **Parcial**: existe una parte. **Pendiente**: no existe y se sabe cómo hacerlo. **Investigar**: no se sabe si saldrá bien; sin botón hasta medirlo.
- **En el iPhone 13 Pro Max de Bruno no hay nada de esto comprobado.** Que esté aquí no promete que entre en la próxima IPA.

| Encargo | Estado | Qué falta o qué límite tiene | Dónde |
|---|---|---|---|
| **Fotomontaje (primero)** | | | §5 |
| Extraer persona u objeto, lazo, máscaras con pincel | Hecho | Calidad de Vision en el iPhone | M1, M2 |
| Copiar un recorte y pegarlo en otra foto, vídeo o diseño | Hecho | Se guarda un día | M1 |
| Tamaño, giro, posición, contornos, desenfoque, modos de fusión | Hecho | — | §5.1 |
| Sustituir fotos y fondos sin perder la composición | Hecho | La foto nueva no se gira ni se refleja | M2 |
| Luz y color de cada foto | Hecho | Con altas luces, sombras y curvas; sin viveza ni ajustes por color | M3 |
| Sombras y reflejos | Hecho | A mano | M3 |
| Perspectiva de cada foto | Hecho | A mano. Solo fotos, no textos ni formas | M3 |
| Pelo y bordes finos | Parcial | A mano, sí; automático, investigar | §5.3 |
| Igualar luz y color con el fondo | Hecho en el PC | A mano y como propuesta; falta el iPhone | §5.3 |
| Clonar | Hecho en el PC | En la foto principal y en las puestas encima sin transparencia; hasta 20 distancias por foto | M4 |
| Borrar objetos y rellenar según el entorno | Hecho en el PC | Puede notarse en caras y dibujos regulares | §5.3 |
| Historial de operaciones por capa | Hecho | En Foto y Diseño, no en Vídeo. Llega hasta donde llega «Deshacer» | M5 |
| Exportar conservando capas | Hecho | Foto y Diseño, en un archivo `.alledit` que abre AllThis en otro iPhone. Vídeo, pendiente. Formato de Photoshop, investigar | M5 |
| Collages | Hecho en el PC | 6 plantillas y reparto solo de hasta 20 fotos; falta el iPhone | M6 |
| Fuentes y pegatinas | Hecho | — | §4.2 |
| Biblioteca de fondos, texturas, marcos y recursos propios | Hecho en el PC | Falta el iPhone | M6 |
| Medir tiempo, memoria y fluidez en el iPhone | Pendiente | Hace falta el iPhone de Bruno | §5.3 |
| **Vídeo profesional (después)** | | | §6 |
| Plantillas para reels e historias | Hecho en el PC | 14 de vídeo, solo con vídeos en los huecos y sin música; falta el iPhone | §6 |
| Reencuadre inteligente | Parcial | A mano, todos los trozos a la vez: hecho en el PC; falta el iPhone. Proponer el encuadre, investigar | §6 |
| Quitar el fondo en foto | Hecho | Vision, sin ver en el iPhone | §5 |
| Quitar el fondo en vídeo | Parcial | Quitar un color, sí (S); separar a la persona, investigar | §6 |
| Máscaras con forma en vídeo | Parcial | En los vídeos de encima, quietas. Hecho en el PC; falta el iPhone | §6 |
| Seguir un objeto | Investigar | Hoy, por puntos a mano | §6 |
| Estabilizar | Investigar | Recorta los bordes | §6 |
| Preajustes de color | Hecho | 27 filtros y «Mis ajustes» | §6 |
| Reducir el ruido del sonido | Investigar | Hoy hay ecualizador (S) | §6 |
| Montar al ritmo de un audio propio | Parcial | Marcas a mano, hechas en el PC; falta el iPhone. Buscarlas solo, por investigar. No se genera música | §6 |
| **Vídeo, encargos del 28 al 30-dic** | | | §4 |
| Varias pistas de sonido, repetir, voz, bajar la música al hablar | Hecho, S | Voz: falta un micrófono de verdad. Hasta 12 audios | 4c–4e |
| Fotos, vídeos, textos y pegatinas encima | Hecho, S | Dos vídeos encima a la vez | 4f, 4g |
| 15 transiciones y 23 efectos | Hecho, S | Efectos: uno por trozo, y no en los vídeos de encima. Velocidad sin medir | 4h, §4 |
| Títulos y capas animados; fotogramas clave | Hecho, S | No en subtítulos, ni en vídeos de encima, ni en el propio vídeo | Bloque 5 |
| Croma | Hecho, S | Solo vídeos de encima | 4i |
| Separar el sonido, puntos de volumen, ecualizador | Hecho, S | Calidad y coste en el iPhone | 4j |
| Subtítulos editables a mano, SRT y VTT | Hecho, S | — | 4s |
| Subtítulos automáticos | Investigar | Solo dentro del iPhone, en español y con tiempos | §4.3 |
| Foto como trozo, congelar, fondo de color o desenfocado | Pendiente | — | E10 |
| Portada, montaje automático, papelera | Pendiente | — | E11 |
| Marcha atrás, curvas de velocidad, forma de onda | Pendiente | — | V1 |
| Cámara lenta suave, HDR, volumen por encima del 100 % | Investigar | — | §4.1 |
| **Diseño y foto, encargos del 28 al 30-dic** | | | §4 |
| Postales, invitaciones, carteles y logos editables | Hecho | Sin caso propio en el simulador. Más plantillas, por usos reales | F4 |
| Dibujo a mano y código QR | Hecho, S | Falta la goma. QR sin leer con un móvil | F2 |
| Texto en curva y estilo por palabra | Hecho | Sin caso propio en el simulador. Faltan listas, y letra o tamaño por palabra | F2 |
| Diseño a vídeo con transiciones | Hecho, S | En el simulador solo se midieron Disolver, Empujar y Círculo. Falta animar objetos, seguir en el editor de vídeo, sonido, 4K y GIF | D7 |
| Tablas y gráficos; llevar un proyecto a otro iPhone | Pendiente | — | F3 |
| Más fuentes; guardar una plantilla propia | Pendiente | Licencia compatible | F4 |
| Retoque de retrato | Investigar | Sin botón hasta medirlo | §4.1 |
| SVG y PDF con texto de verdad | Investigar | — | §4.1 |
| Tipografía animada, con ideas de `Leonxlnx/cinetic` | Pendiente | Solo como referencia; sin su música ni sus recursos | Tras D7 |
| Mejorar, ampliar por fuera, más resolución, generar imágenes, avatar | Investigar | No se ofrecen; sin modelos autorizados | §4.3 |

**Aspecto aprobado, sin cambios:** los temas, la cápsula de AllThis y sus accesos, y las etiquetas junto a los iconos. **Descartado:** parallax, compras, anuncios, nube y trabajo en grupo.

### Referencias propuestas por Bruno el 29-dic, solo para evaluar

Nada instalado ni descargado. Antes de reutilizar algo: versión, licencia y scripts.

| Proyecto | Para qué serviría | Cuándo | Límite |
|---|---|---|---|
| Buzz (`chidiwilliams/buzz`) | Ideas para transcribir y corregir subtítulos, y sacarlos en TXT, SRT y VTT | 4s, el primero | Programa de ordenador, no un motor para iPhone |
| MarkItDown (`microsoft/markitdown`) | Sacar tablas y títulos de documentos de Office, comparado con el lector actual | Documentos, después | Herramienta de Python; sin Azure ni envíos |
| Stirling PDF (`Stirling-Tools/Stirling-PDF`) | Comprimir PDF y tachar de verdad | Documentos, donde falte | Licencias distintas por partes; tapar no es borrar, y una firma dibujada no es digital |
| Humanizer (`blader/humanizer`) | Criterios para textos claros, sin perder hechos ni avisos | Al revisar textos | Pensado para inglés; no se usa para engañar a detectores |
| Handy (`cjpais/Handy`) | Ideas de dictado en el propio aparato | Tras los subtítulos | iOS no deja escribir en otras apps ni usar así el micrófono |

Descartado por ahora: Paperclip, que organiza agentes de empresa y no aporta a AllThis.

### Referencias propuestas por Bruno el 1-ene: accesibilidad y animación

Leídas en GitHub, sin descargar ni instalar nada. Son ayudas para quien desarrolla, no motores de iPhone. Las cuatro son MIT, pero con partes que no lo son.

| Proyecto y versión leída | Qué se aprovecha | Límite |
|---|---|---|
| `erkamyaman/unslop-anything` `cb36b173` | Lista de errores de interacción: un fallo de carga que parece una lista vacía, texto que no crece, teclado que tapa el campo, botones que se mueven o no hacen nada | Su instalador puede añadir hooks: no se usa. Deep Clean es de pago: no. Sus gustos de estilo no cambian los temas |
| `dickwu/apple-design-skill` `1a49b228` | Lista de accesibilidad: contraste, letra al 200 %, tamaño y separación de botones, no depender solo del color, otra forma de hacer cada gesto | Incluye textos de Apple que su licencia MIT no cubre: no se copian. Las API se miran en la web de Apple |
| `artemnovitckii/claude-animation-skills` `e225238a` | Ideas de escena: una línea y una cifra que crecen juntas, una ruta que se dibuja, piezas que se separan con su nombre | HTML y Python para ordenador. Sus estilos imitan marcas y juegos ajenos: no se copian. Solo datos de la persona, nunca inventados |
| `Leonxlnx/cinetic` `07e41b24` | Ya estaba en cola («Tipografía animada», tras D7). Se añade: un solo punto al que mirar en cada cambio y palabras con su tiempo | Python para ordenador. Sin su música, logos ni recursos |

**Accesibilidad: lo que falta, comprobado en el código.** De los ajustes del iPhone, AllThis solo atiende «Reducir movimiento». Ya se prueban el contraste de los temas y la letra al 200 % en las pantallas principales.

| Entrega | Qué cambia | Cómo se comprueba |
|---|---|---|
| **A1 · Aumentar contraste** | Textos apagados y bordes más marcados, solo con el ajuste del iPhone puesto | Contraste medido en todos los temas: 4,5 en texto normal. Con el ajuste quitado, capturas iguales a las de ahora |
| **A2 · Reducir transparencia** | Fondos opacos en lugar de cristal, solo con el ajuste puesto. La cápsula sigue | Igual que A1 |
| **A3 · Texto en negrita** | Letra un paso más gruesa, solo con el ajuste puesto | Nada cortado a 320 y 430, al 100 y al 200 % |
| **A4 · Avisos y estados** | Repasar lo que se va solo (en Ciclo, «deshacer» dura 10 segundos), lo que solo se distingue por el color y los fallos que parecen una lista vacía | Lista de casos y una prueba por cada fallo confirmado |

API de Apple, todas por debajo de nuestro mínimo de iOS 17: `isDarkerSystemColorsEnabled`, `isReduceTransparencyEnabled` e `isBoldTextEnabled` (iOS 8) y `shouldDifferentiateWithoutColor` (iOS 13).
**Orden:** después de la validación en marcha y sin adelantar al fotomontaje. Con los ajustes del iPhone quitados, el diseño aprobado queda igual. Las escenas animadas van con «Tipografía animada», tras D7.
