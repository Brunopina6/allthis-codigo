# Catálogo creativo del iPhone

Qué hay para añadir en el estudio de diseño y en el editor de fotos, de dónde sale y con qué licencia. Se actualiza en cada entrega.
No es paridad con Canva: su catálogo es de millones de recursos y con servicio en línea. Este va dentro de la app, sin cuenta ni internet.

## Inventario

| | IPA 0.18.0 (21) | Entregas 1 a 4 (0.19.0, sin publicar) |
|---|---|---|
| Formas (37 sirven también de marco de foto) | 6 | 38 |
| Pegatinas en color | 0 | 282 |
| Iconos de un color | 0 | 188 |
| Ilustraciones | 0 | 32 |
| Letras | 13 | 13 |
| Colores con nombre / combinaciones | 20 / 8 | 20 / 8 |
| Filtros de foto, con intensidad | 8 | 27 |
| Efectos de los objetos del diseño | 0 | 3 ajustables (sombra o resplandor, contorno, desenfoque), con 7 aspectos hechos |
| Luces, ambiente, texturas y pantallas sobre la foto | 0 | 17 |
| Grano de foto | no | sí, con tamaño |
| Marcos en el editor de fotos | 0 | 10 |
| Motivos y texturas para el fondo de un diseño | 0 | 25 |
| Fondos hechos | 0 | 28 |
| Composiciones de texto | 0 | 32 |

## Entrega 1: elementos

- Pantalla «Elementos» (Añadir › Pegatinas, Iconos, Ilustraciones o «Ver todas» las formas): buscador en español sin tildes, grupos y, si no hay nada en una colección, las que sí lo tienen.
- Todo es vectorial: no pierde nitidez al agrandar. Se mueve, gira, amplía, vuelve (espejo), agrupa, fija, ordena, duplica y cambia por otro conservando el sitio. Opacidad en todo; color o degradado en formas, iconos y detalles de las ilustraciones; color de las líneas en las ilustraciones. Las pegatinas conservan sus colores.
- Se guarda en el diseño como un identificador. La pantalla y el archivo exportado usan el mismo código. Si el catálogo no se abre o falta un dibujo, se dice y no se exporta un hueco.
- Límites: en el PDF va dentro de la imagen de la página, como el resto. Sin probar en un iPhone.

## Entrega 2: efectos

En «Efectos», para textos, formas, dibujos y fotos: sombra suave, flotando, sombra dura, resplandor, pegatina, contorno y desenfocado, con cada medida ajustable. En textos, formas, iconos e ilustraciones se guardan en los estilos; las fotos y las pegatinas no usan estilos. En una foto, el contorno sigue al marco, no a la silueta de lo que sale en ella.

## Entrega 3: fotos

- Filtros por grupos. Los que llevan curva de tono cambian luces y sombras, no solo el color.
- Luces y texturas: luz cálida, luz rosada, sol, prisma, luces desenfocadas, destellos, niebla, nieve, lluvia, confeti, corazones, polvo y rayas, papel, lienzo, televisor, señal rota y cómic.
- Marcos: con grosor y color. Tapan el borde de la foto; no cambian su tamaño.
- Límites: se aplica un efecto de luz y un marco a la vez. En los vídeos solo hay filtros. Con el fondo de la foto quitado, el efecto y el marco también se recortan.

## Entrega 4: fondos y textos

- Fondo: motivo o textura con color, intensidad y tamaño, encima de un color, un degradado o nada. Va con el diseño y «Mi estilo» le pone sus colores.
- Textos con diseño: titulares, ofertas, citas, fechas, etiquetas, listas y datos, y celebraciones. Son textos y formas normales, agrupados. Los colores salen del diseño, de «Mi estilo» o de las combinaciones, y se eligen para que se lean sobre el fondo de la página.
- Límites: si debajo hay una foto, la legibilidad no se calcula. Sin probar en un iPhone, donde las letras son las del sistema de Apple y no las del PC.
- Con un motivo de mucho contraste, el texto se lee bien sobre el fondo liso, pero puede costar donde cruza el dibujo. Se arregla bajando la intensidad o con una composición con placa.

## Entrega 6: logos, postales, invitaciones y carteles (hecha en el PC)

- 24 plantillas nuevas (54 antes, 78 ahora): 12 logos, 4 postales, 4 invitaciones y 4 carteles. Dibujadas aquí con formas, textos y los mismos dibujos de «Elementos»; no hay recursos nuevos de otros.
- Los logos salen también en «Crear un logo», con el nombre, el lema y el icono de la persona. Son plantillas de partida: el icono puede salir en el logo de otra gente, y nadie ha comprobado que una marca esté libre.

## Entrega 5: plantillas ilustradas

- 22 plantillas nuevas (32 antes, 54 ahora): 4 carteles, 3 invitaciones, 3 tarjetas, 4 publicaciones, 3 historias, 2 collages, 1 presentación de 4 páginas y 2 documentos.
- Usan los dibujos, fondos, formas y efectos de las entregas 1, 2 y 4. Las composiciones son propias. No van en la 0.19.0 (22).

## Procedencia y licencias

| Colección | Origen | Licencia | Qué se ha cambiado |
|---|---|---|---|
| Pegatinas | [Fluent Emoji](https://github.com/microsoft/fluentui-emoji), estilo plano, versión `1ffb34c752ecf5d402f04cfb4b392c77f57c54bc` | MIT, Copyright (c) Microsoft Corporation. | Selección; trazos pasados a números enteros; nombres en español |
| Iconos | [Phosphor](https://github.com/phosphor-icons/core), estilo relleno, versión `2b75f3ad12b420c9504ef05df8d2564a28f8500e` | MIT, Copyright (c) 2023 Phosphor Icons | Igual |
| Ilustraciones | [Open Doodles](https://www.opendoodles.com), de Pablo Stanley | CC0 1.0 | Igual; el color de los detalles se puede elegir |
| Formas, filtros, luces, texturas, grano, marcos, motivos, fondos y composiciones | Propios, dibujados por cálculo | — | — |

Las tres figuran en la app, en Licencias. Descartado: unDraw, porque su licencia no permite repartir sus dibujos como colección dentro de otra app.

Archivos: `ios-shared/src/commonMain/composeResources/files/arte/*.txt`. Una línea por dibujo: identificador, nombre, otras palabras, medidas y trozos (color y trazos).

## Lo siguiente

Lo que falta de contenido, separado de las herramientas, está en `ALLEDIT_PLAN.md`, apartado 4.2.

6. Efectos y elementos encima de los vídeos, cuando su orientación esté comprobada en un Mac y con un vídeo real.
