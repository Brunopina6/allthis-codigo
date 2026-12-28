# AllEdit: foto, vídeo y diseño en un mismo sitio

Encargo de Bruno (28-dic-2026). «AllEdit» es el nombre visible del estudio creativo dentro de AllThis. No cambian `applicationId`,
la firma, los proyectos guardados ni las rutas internas (`tools.editor`, `tools.video`, `tools.design`).
Las siete capturas de referencia son privadas y no están en el repositorio. Reglas, motores y fuentes: `IOS_EDITOR_MULTIMEDIA_PLAN.md`.

**Qué significa cada estado**
- **IPA**: está en la 0.21.0 (24). Desde esa IPA no ha cambiado ningún editor, así que IPA y local coinciden. No quiere decir que se
  haya validado en un iPhone.
- **A medias**: existe una parte; se dice cuál.
- **Pendiente**: no existe. **Depende de…**: no se puede empezar sin eso. **Investigar**: no se sabe si es viable; no lleva botón.

**Límites de lo que ya existe**
- Foto y diseño están probados en el PC; su motor de iPhone compila, pero no hay ninguna validación en un iPhone.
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
| 1 | Catálogo visual con búsqueda, categorías y favoritas | IPA para diseño (54 plantillas, 8 categorías) | Se abre desde AllEdit y se ve a dos columnas |
| 1 | Plantillas de foto | Pendiente (E8) | Una foto editada entra en el hueco de una plantilla sin exportar e importar |
| 1 | Plantillas de vídeo o animadas | Depende de capas, texto y transiciones de vídeo | Plantilla propia con huecos, editable y exportada igual que se ve |
| 2, 4 | Elegir solo los archivos necesarios | IPA: selector de Apple, sin permiso de fototeca | Nunca se pide acceso total (captura 3: no se copia) |
| 4 | Elegir varios, mezclando fotos y vídeos | A medias: varios vídeos sí; mezcla no | Depende de las fotos como trozo (E10) |

### Editor de vídeo

| Captura | Función | Estado | Criterio de aceptación |
|---|---|---|---|
| 5–7 | Vista previa arriba, línea de tiempo debajo, herramientas con nombre | Local (E3), sin IPA | La vista previa ocupa más que antes a 320 y 430 |
| 5–7 | Reproducir, deshacer, rehacer | IPA | Siempre a la vista con letra grande |
| 5–7 | Exportar siempre accesible | Local (E3), sin IPA | Arriba, a un toque desde cualquier herramienta |
| 5–7 | Pantalla completa | Local (E3), sin IPA | Entrar y salir sin perder el punto de reproducción |
| 5 | Editar: dividir, recortar, ordenar, duplicar, velocidad | IPA, sin ejecutar con varios trozos en iOS | Prueba en simulador con varios trozos y sonido, y vídeo real en iPhone |
| 5 | Silenciar trozo, volumen, fundidos | IPA, sin oír en iOS | Lo mismo |
| 5 | Audio: música | A medias: una, desde 0; ya tiene su fila (E3) | Fila propia (E3); mover, recortar y repetir (4c, 4d) |
| 5 | Audio: grabar voz | Depende de 4c | Voz en su sitio, con el retardo medido en iPhone |
| 5 | Texto y títulos animados | Depende de las capas de vídeo (4f) | Lo exportado coincide con la vista previa |
| 6 | Superposición de foto o vídeo | Pendiente (4f, 4g) | Mover, escalar y tiempo propio; máximo de capas medido |
| 6 | Pegatinas y efectos en vídeo | Dependen de 4f | Usan el catálogo de AllThis |
| — | Transiciones | Pendiente (4h) | Solapan y acortan el total, que se enseña |
| 6 | Filtros y Ajustar | IPA; el giro se arregló y se probó en simulador | Vídeo vertical real, con y sin color, en iPhone |
| 7 | Formato (relación de aspecto) | IPA | Lo exportado tiene la medida elegida |
| 7 | Fondo de color o desenfocado | Pendiente (E10) | Se ve igual al exportar |
| 6 | Subtítulos automáticos editables | Investigar (Speech en el propio iPhone) | Español sin red, tiempos medidos, siempre editables; a mano si no se puede |
| 5 | Portada | Pendiente (E11) | Fotograma exacto con su color y encuadre |
| 1, 2 | Montaje automático | Depende de fotos como trozo y transiciones | Reglas propias; deja un proyecto normal y editable |
| — | Croma, fotogramas clave | Pendiente (4i, bloque 5) | Según el plan general |

### Editor de foto (facilidad de CapCut + lienzo de Canva)

| Referencia | Función | Estado | Criterio de aceptación |
|---|---|---|---|
| 2 | Recortar, girar, perspectiva, color, 27 filtros, 17 luces y texturas, 10 marcos | IPA | — |
| 2 | Texto, textos con diseño, pegatinas, iconos, ilustraciones y formas sobre la foto | Local (E5), sin IPA | Se añaden, editan, guardan y exportan sin salir del editor (E4, E5) |
| Canva | Capas, alinear, guías, grupos | Local (E5) en foto: orden, guías, posición y conjuntos ya hechos; falta elegir varias a mano. IPA en diseño | Las mismas herramientas en los dos sitios |
| Canva | Fondo: quitar, color, desenfocar, otra foto | Local (E5): botón «Fondo» propio; sin ver con Vision en iPhone | Un toque busca el sujeto y ofrece quitar, color, desenfocar u otra foto |
| Canva | Estilos reutilizables | A medias: ajustes de color y «Mi estilo» en colores | También letras, logos y estilos de objeto (E7) |
| 2 | Retoque | Investigar | No se ofrece hasta medir el resultado |
| — | Exportar siempre accesible | Local (E5), sin IPA | Arriba, a un toque |

### Editor de diseño

| Referencia | Función | Estado | Criterio de aceptación |
|---|---|---|---|
| Canva | Capas, textos, 38 formas, 282 pegatinas, 188 iconos, 32 ilustraciones, páginas, PNG/JPEG/PDF | IPA | — |
| 2 | Portadas y carteles | IPA, con plantillas | — |
| — | Diseño como vídeo o animado (D7) | Depende del motor de vídeo validado | Lo exportado coincide con la vista previa |

### Inteligencia artificial (investigación aparte, sin botones)

| Captura | Función | Situación | Qué haría falta |
|---|---|---|---|
| 2 | Foto de producto | Viable en parte sin IA nueva: quitar el fondo + plantilla propia | Ver el recorte de Vision en un iPhone |
| — | Editar escribiendo («más luz y recorta a cuadrado») | Investigar: órdenes de texto que usan acciones existentes | Explicar cada acción antes de hacerla y poder deshacerla |
| 2 | Texto a imagen | Investigar: solo lo que Apple dé en el iPhone | Comprobar la API, iPhone compatibles y calidad |
| 5 | Avatar | Investigar; sin vía gratuita y local conocida | — |
| — | Subir resolución | Investigar; hoy solo se amplía la medida | Comparación medida contra el escalado normal |
| Editor de foto | Mejorar e iluminación inteligente | No existen. Hay luz, color, curvas y zonas a mano | Mejora automática con reglas propias o filtros de Apple, comparada con el original y con deshacer |
| Editor de foto | Borrar objetos y rellenar el hueco | No existe. «Quitar el fondo» no rellena | Investigar un relleno local; medir calidad y memoria |
| Editor de foto | Ampliar la foto por fuera | No existe | Lo mismo: sin generación local comprobada no se ofrece |

Nada de esto usará nube, cuentas ni pagos, ni mandará fotos fuera del iPhone.

## 2. Pantallas y menús

La **distribución** está fijada por Bruno (28-dic, capturas 2, 5, 6 y 7), con los colores del tema de AllThis. El **aspecto** está aprobado, con
tres imágenes suyas (privadas, fuera del repositorio), para el **inicio** (luz suave del tema, dos accesos con degradado, tarjetas claras) y
para los **editores de vídeo y de foto** (fondo carbón neutro, solo ahí; en foto, bandeja con botones redondos y secciones abajo).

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
| Audio | Fila de abajo, o su pista | Una música desde Archivos: volumen, subida y bajada (0–5 s), cambiar, quitar. Sonido de cada trozo | — | Moverla, recortarla, repetirla, varias (4c, 4d); voz grabada (4c). Sin catálogo de canciones | Sí | Niveles y tiempos medidos en el archivo |
| Texto | Fila de abajo, o su pista | Nada | Letra, tamaño, color, contorno, sombra, alineación, textos con diseño | Capas de vídeo con tiempo propio (4f); animaciones después | Sí, al hacerlo | El fotograma exportado coincide con la vista previa |
| Efectos | Fila de abajo | Nada en vídeo (en foto, 17 luces y texturas, 10 marcos, grano, viñeta) | — | Necesita 4f y medir velocidad en iPhone | Sí, al hacerlo | Lo mismo, y tiempo de exportación |
| Superposición | Fila de abajo | Nada | Tamaño, giro, posición, opacidad | Segunda pista de vídeo o foto (4f, 4g) | Sí, al hacerlo | Máximo de capas medido en iPhone |
| Subtítulos | Fila de abajo | Nada | Estilos de texto | A mano, tras Texto. Automáticos: investigar Speech en el iPhone | Sí, al hacerlo | Errores y tiempos medidos en español, sin red |
| Filtros | Fila de abajo | 27 filtros por grupos con intensidad, por trozo o igual en todos | — | — | Sí | Color de lo exportado; falta vídeo real en iPhone |
| Ajustar | Fila de abajo | Luz, contraste, altas luces, sombras, blancos, negros, saturación, viveza, temperatura, tinte; curvas; por color; sombras y luces; mis ajustes | — | Nitidez, ruido y viñeta en vídeo | Sí | Lo mismo |
| Pegatinas | Fila de abajo | Nada | 282 pegatinas, 188 iconos, 32 ilustraciones, 38 formas | Capas de vídeo (4f) | Sí, al hacerlo | Como Texto |
| Formato | Fila de abajo | Como el primero, 9:16, 4:5, 1:1, 16:9, 3:4, 2:3; para todo el vídeo | — | — | Sí | Medida del archivo |
| Fondo | Fila de abajo | Nada: las bandas de «Entero» no se pueden cambiar | Colores y degradados | Color y desenfoque (E10) | Sí, al hacerlo | El archivo coincide con la vista previa |

**Foto.**

| Menú | Disponible hoy | Pendiente o condicionado |
|---|---|---|
| Recortar | 7 formas, ampliar 100–500 %, posición, girar, espejo, enderezar ±45°, perspectiva y cuatro esquinas (Enderezar o Cancelar) | Proporción libre |
| Ajustar | Lo mismo que en vídeo, y revelado si es RAW | — |
| Filtros, Efectos, Marcos, Detalle | 27 filtros, 17 luces y texturas, grano, viñeta, 10 marcos con grosor y color, nitidez y ruido con vista al 100 % | Buscador dentro del catálogo |
| Zonas y Fondo | Sujeto, persona, objeto, óvalo, degradado y pincel, hasta 8; quitar, desenfocar, color u otra foto de fondo | Sin ver en un iPhone |
| Texto, Pegatinas, Formas | Todo lo de Diseño sobre la foto, con capas; hasta 100 | También otra foto, logos y letras propias (E7), y elegir varias a mano (E8) |
| Retoque | Nada | Investigar; sin botón |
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
desliza. A 320 se quita el nombre del proyecto de la barra, no Exportar. Ya es así en vídeo, foto y diseño. El fondo carbón es solo de los editores de foto y vídeo; en lo demás, los temas de siempre; VoiceOver, notch y teclado.

## 3. Orden

| Entrega | Contenido | Necesita |
|---|---|---|
| E0 | Esta matriz y muestras de las tres pantallas | Visto bueno de Bruno antes de extender |
| E1 | Inicio de AllEdit funcionando, con bloqueo por Face ID | E0 |
| E2 | Nombre y duplicar en foto y vídeo, miniatura de vídeo guardada, tira de plantillas, ficha en Inicio | E1 |
| E3 | Exportar arriba en foto y vídeo, fila de música, vista previa según la forma del vídeo, panel de recorte aparte, nombres visibles al 200 % | E0 |
| E4–E5 | Capas en foto (guardado y exportación) y pestaña «Añadir» | E0 |
| E6 | Foto con capas en simulador y iPhone, 12 y 48 MP. Prueba escrita y pasada en PC; falta ejecutarla en el simulador y verla en un iPhone | E5 |
| E7–E8 | Fotos sueltas, logos y letras propias; foto en plantilla; recibir una imagen de otra app (hecho en PC) | E5 |
| E9 | Prueba de vídeo con varios trozos, sonido y música; después 4c, 4d y 4e | Vídeo real de Bruno para darlo por bueno |
| E10 | Fotos como trozo, fondo, capas con texto y pegatinas (4f, 4g), transiciones (4h) | E9 |
| E11 | Portada, montaje automático, plantillas de vídeo, papelera | E10 |

Cada entrega lleva pruebas, capturas a 320 y 430 y sus límites. No se dirá «mejor» ni «equivalente»: se medirán pasos, legibilidad,
precisión y resultado exportado.
