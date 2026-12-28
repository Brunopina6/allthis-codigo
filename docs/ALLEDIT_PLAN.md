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
| 2 | Una sola entrada con Nuevo vídeo, Editar foto y Nuevo diseño | Pendiente (hoy son tres secciones) | Desde AllEdit se llega a los tres en un toque; los enlaces y recientes antiguos siguen abriendo lo mismo |
| 2 | Proyectos recientes juntos, con miniatura, tipo y fecha | Pendiente (hay tres listas, sin tipo ni fecha) | Fotos, vídeos y diseños ordenados por fecha; listar no cambia ningún archivo (SHA-256 igual) |
| 2 | Recuperar proyectos | A medias: guardado automático; uno dañado se enseña y no se pisa | El dañado sale con su fecha y su motivo. Papelera propia: entrega E11 |
| 2 | Nombre y duplicar | A medias: solo diseños | También en foto y vídeo; antes de copiar un vídeo se comprueba el espacio |
| 1 | Catálogo visual con búsqueda, categorías y favoritas | IPA para diseño (54 plantillas, 8 categorías) | Se abre desde AllEdit y se ve a dos columnas |
| 1 | Plantillas de foto | Pendiente (E8) | Una foto editada entra en el hueco de una plantilla sin exportar e importar |
| 1 | Plantillas de vídeo o animadas | Depende de capas, texto y transiciones de vídeo | Plantilla propia con huecos, editable y exportada igual que se ve |
| 2, 4 | Elegir solo los archivos necesarios | IPA: selector de Apple, sin permiso de fototeca | Nunca se pide acceso total (captura 3: no se copia) |
| 4 | Elegir varios, mezclando fotos y vídeos | A medias: varios vídeos sí; mezcla no | Depende de las fotos como trozo (E10) |

### Editor de vídeo

| Captura | Función | Estado | Criterio de aceptación |
|---|---|---|---|
| 5–7 | Vista previa arriba, línea de tiempo debajo, herramientas con nombre | IPA | La vista previa ocupa más que hoy a 320 y 430 |
| 5–7 | Reproducir, deshacer, rehacer | IPA | Siempre a la vista con letra grande |
| 5–7 | Exportar siempre accesible | A medias: es un grupo más de abajo | Arriba, a un toque desde cualquier herramienta |
| 5–7 | Pantalla completa | Pendiente | Entrar y salir sin perder el punto de reproducción |
| 5 | Editar: dividir, recortar, ordenar, duplicar, velocidad | IPA, sin ejecutar con varios trozos en iOS | Prueba en simulador con varios trozos y sonido, y vídeo real en iPhone |
| 5 | Silenciar trozo, volumen, fundidos | IPA, sin oír en iOS | Lo mismo |
| 5 | Audio: música | A medias: una, desde 0, y no se ve en la línea de tiempo | Fila propia (E3); mover, recortar y repetir (4c, 4d) |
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
| 2 | Texto, textos con diseño, pegatinas, iconos, ilustraciones y formas sobre la foto | Pendiente: existen en diseño, no en foto | Se añaden, editan, guardan y exportan sin salir del editor (E4, E5) |
| Canva | Capas, alinear, guías, grupos | Pendiente en foto; IPA en diseño | Las mismas herramientas en los dos sitios |
| Canva | Fondo: quitar, color, desenfocar, otra foto | IPA, poco visible y sin ver con Vision en iPhone | Acceso con el nombre «Fondo» (E8) |
| Canva | Estilos reutilizables | A medias: ajustes de color y «Mi estilo» en colores | También letras, logos y estilos de objeto (E7) |
| 2 | Retoque | Investigar | No se ofrece hasta medir el resultado |
| — | Exportar siempre accesible | A medias: es una pestaña | Arriba, a un toque (E3) |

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

Nada de esto usará nube, cuentas ni pagos, ni mandará fotos fuera del iPhone.

## 2. Pantallas

**Inicio.** Tres accesos grandes (Nuevo vídeo, Editar foto, Nuevo diseño), Plantillas y Recientes con Todo, Vídeos, Fotos y Diseños.
Cada proyecto lleva miniatura, tipo escrito, nombre y fecha. Un solo botón de opciones por tarjeta. Los lotes, el espacio y «Mi estilo»
siguen en «Más opciones» hasta que estén dentro.

**Vídeo.** Arriba: Volver, Deshacer, Rehacer y Exportar. La vista previa ocupa lo que pide la forma del vídeo, de borde a borde si es
horizontal; lo que sobra es para la línea de tiempo (filas Vídeo y Música) y el panel de la herramienta elegida. «Editar» tiene una sola
fila: Dividir, Recortar, Añadir, Quitar y Más. Recortar abre Principio y Final; Más, el resto. Las filas y grupos nuevos aparecen cuando
su función existe.

**Foto.** Arriba lo mismo, más Antes. La foto en el centro. Al pie: Añadir, Editar, Color, Zonas y Efectos. En «Añadir» hay tres partes
fijas, fuera de lo que se desplaza: Añadir, Capas y Elegido. Así las capas y los ajustes de lo elegido quedan siempre a un toque.

**Letra grande.** Los nombres no desaparecen: crecen hasta donde caben todos. En la app, `EditorAction` todavía los quita desde el 140 %
(también Duplicar, Fijar y Quitar en las capas); se corrige en E3 y E5, con prueba a 320 y 200 %.

Son propuestas pendientes de la valoración de Bruno (revisión de Codex del 28-dic ya aplicada a las muestras).

Temas existentes, sin uno oscuro nuevo. Letra al 200 %, VoiceOver, notch y teclado.

## 3. Orden

| Entrega | Contenido | Necesita |
|---|---|---|
| E0 | Esta matriz y muestras de las tres pantallas | Visto bueno de Bruno antes de extender |
| E1 | Inicio de AllEdit funcionando, con bloqueo por Face ID | E0 |
| E2 | Nombre y duplicar en foto y vídeo, miniatura de vídeo guardada, tira de plantillas, ficha en Inicio | E1 |
| E3 | Exportar arriba en foto y vídeo, fila de música, vista previa según la forma del vídeo, panel de recorte aparte, nombres visibles al 200 % | E0 |
| E4–E5 | Capas en foto (guardado y exportación) y pestaña «Añadir» | E0 |
| E6 | Foto con capas en simulador y iPhone, 12 y 48 MP | E5 |
| E7–E8 | Fotos sueltas, logos y letras propias; «Fondo» visible; foto en plantilla; recibir una imagen de otra app | E5 |
| E9 | Prueba de vídeo con varios trozos, sonido y música; después 4c, 4d y 4e | Vídeo real de Bruno para darlo por bueno |
| E10 | Fotos como trozo, fondo, capas con texto y pegatinas (4f, 4g), transiciones (4h) | E9 |
| E11 | Portada, montaje automático, plantillas de vídeo, papelera | E10 |

Cada entrega lleva pruebas, capturas a 320 y 430 y sus límites. No se dirá «mejor» ni «equivalente»: se medirán pasos, legibilidad,
precisión y resultado exportado.
