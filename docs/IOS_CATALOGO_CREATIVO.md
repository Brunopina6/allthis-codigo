# Catálogo creativo del iPhone

Qué hay para añadir en el estudio de diseño y en el editor de fotos, de dónde sale y con qué licencia. Se actualiza en cada entrega.
No es paridad con Canva: su catálogo es de millones de recursos y con servicio en línea. Este va dentro de la app, sin cuenta ni internet.

## Inventario

| | IPA 0.18.0 (21) | Entregas 1 y 2 (sin publicar) |
|---|---|---|
| Formas (también marcos de foto) | 6 | 38 |
| Pegatinas en color | 0 | 282 |
| Iconos de un color | 0 | 188 |
| Ilustraciones | 0 | 32 |
| Letras | 13 | 13 |
| Colores con nombre / combinaciones | 20 / 8 | 20 / 8 |
| Filtros de foto | 8 | 8 |
| Efectos de los objetos del diseño | 0 | 3 ajustables (sombra o resplandor, contorno, desenfoque), con 7 aspectos hechos |
| Texturas, superposiciones y marcos de foto decorados | 0 | 0 |

## Entrega 1: elementos

- Pantalla «Elementos» (Añadir › Pegatinas, Iconos, Ilustraciones o «Ver todas» las formas): buscador en español sin tildes, grupos y, si no hay nada en una colección, las que sí lo tienen.
- Todo es vectorial: no pierde nitidez al agrandar. Se mueve, gira, amplía, vuelve (espejo), agrupa, fija, ordena, duplica y cambia por otro conservando el sitio. Opacidad en todo; color o degradado en formas, iconos y detalles de las ilustraciones; color de las líneas en las ilustraciones. Las pegatinas conservan sus colores.
- Se guarda en el diseño como un identificador. La pantalla y el archivo exportado usan el mismo código. Si el catálogo no se abre o falta un dibujo, se dice y no se exporta un hueco.
- Límites: en el PDF va dentro de la imagen de la página, como el resto. Sin probar en un iPhone.

## Entrega 2: efectos

En «Efectos», para textos, formas, dibujos y fotos: sombra suave, flotando, sombra dura, resplandor, pegatina, contorno y desenfocado, con cada medida ajustable. Se guardan en los estilos. En una foto, el contorno sigue al marco, no a la silueta de lo que sale en ella.

## Procedencia y licencias

| Colección | Origen | Licencia | Qué se ha cambiado |
|---|---|---|---|
| Pegatinas | [Fluent Emoji](https://github.com/microsoft/fluentui-emoji), estilo plano, versión `1ffb34c752ecf5d402f04cfb4b392c77f57c54bc` | MIT, Copyright (c) Microsoft Corporation. | Selección; trazos pasados a números enteros; nombres en español |
| Iconos | [Phosphor](https://github.com/phosphor-icons/core), estilo relleno, versión `2b75f3ad12b420c9504ef05df8d2564a28f8500e` | MIT, Copyright (c) 2023 Phosphor Icons | Igual |
| Ilustraciones | [Open Doodles](https://www.opendoodles.com), de Pablo Stanley | CC0 1.0 | Igual; el color de los detalles se puede elegir |
| Formas | Propias | — | — |

Las tres figuran en la app, en Licencias. Descartado: unDraw, porque su licencia no permite repartir sus dibujos como colección dentro de otra app.

Archivos: `ios-shared/src/commonMain/composeResources/files/arte/*.txt`. Una línea por dibujo: identificador, nombre, otras palabras, medidas y trozos (color y trazos).

## Lo siguiente

3. Fotos: más efectos con intensidad y vista previa, superposiciones (grano, luces, polvo) y marcos.
4. Fondos con textura, motivos y degradados, y composiciones de texto.
