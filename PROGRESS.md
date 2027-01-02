# Progreso

## 2-ene-2027 · Fotomontaje: pintar sin arrastrar, al recortar y en las zonas (en el PC)
- **Recorrido:** en «Recortar» (Foto, Diseño y Vídeo) y en el pincel de «Zonas y fondo» (Foto), «Pintar con mandos». Dos deslizadores llevan un círculo por la foto y «Pintar aquí» o «Borrar aquí» deja un punto. Cada punto se deshace aparte. El dedo sigue pintando igual.
- **Al recortar, con la foto ampliada,** la foto se mueve sola para que el círculo no se pierda de vista, y «Acercar» va hacia él.
- **Corregido de paso en «Borrar» y «Clonar»:** si se recortaba la foto después de colocar el círculo, el punto podía caer fuera de lo que se ve.
- **Revisión independiente:** ningún fallo serio, uno medio y cuatro menores, corregidos. Los arreglos no tienen una segunda revisión.
- **Pruebas:** nueve clases, 155 pruebas, bien; cinco son nuevas. Capturas a 320 y 430, con letra al 100 y al 200 %. Compilación de iOS (iPhone y simulador), sin errores.
- **Batería** sobre `7acc6616`: dos fallos, causados por este bloque. El botón nuevo empujaba hacia abajo los atajos de fondo de «Zonas». Corregido el panel, no las pruebas: en «Zonas», los mandos van ahora al final, como en las demás formas. Las 23 clases relacionadas (403 pruebas) pasan. Repetida entera sobre `3c6befc8`: 305 clases y 4.217 pruebas; 4.212 bien, 0 mal y 5 omitidas.
- **Límites:** el lazo sigue siendo solo con el dedo. El arreglo de «Borrar» y «Clonar» no tiene prueba propia. No se ha probado con VoiceOver ni en un iPhone.

## 2-ene-2027 · iPhone simulado: pasa todo, con «Retocar» en una foto puesta encima
- **Ejecución** [53325528642](https://github.com/Brunopina6/allthis-codigo/actions/runs/53325528642) sobre `d6676511`, sin IPA: 1.476 comprobaciones bien, 0 mal y 8 sin probar.
- **Visto por primera vez en el simulador, en Foto:** borrar algo en una foto puesta encima. La original no cambia, lo pintado se vuelve a leer y lo exportado es igual a lo que se ve. Clonar en ella no tiene caso propio allí, ni «Retocar» en Diseño y Vídeo.
- **Memoria, solo orientativa por ser simulador:** hasta 182 MB en ese caso y 1.667 MB en el que más.
- **Sin probar:** los 8 casos del sonido de la vista previa a otra velocidad. Hay que oírlos en un iPhone.
- **No incluye** pintar sin arrastrar, que es posterior. El iPhone 13 Pro Max sigue pendiente.

## 2-ene-2027 · Fotomontaje: clonar y borrar en las fotos puestas encima (en el PC)
- **Recorrido:** en Foto, Diseño o Vídeo se toca una foto puesta encima → «Foto» → «Retocar la foto». Se abre sola, entera, con «Borrar» y «Clonar», los mismos pinceles y mandos que la foto principal. «Ver la original» compara. «Usar los retoques» la deja en su sitio, con su recorte, su luz y su tamaño. Se deshace.
- **Después** se puede corregir desde donde se dejó, con «Corregir los retoques», o volver a la foto original con «Quitar los retoques».
- **Cómo se hace:** en el montaje se ve una copia retocada, hecha siempre desde la original. La original, lo pintado y los rellenos se guardan en la carpeta del proyecto, y van también al duplicar y en «Guardar con capas». La exportación no cambia. Un recorte copiado o guardado se lleva la foto ya retocada.
- **Al salir sin usarlos** no queda nada. Si AllThis se bloquea, lo hecho sigue ahí.
- **Revisión independiente:** ningún fallo serio. Corregidos: «Copiado» seguía saliendo tras retocar una foto cuyo recorte se había copiado, podían quedar archivos sueltos al dejar el guardado a medias, y otros menores. Un aviso sobre la protección de archivos no se confirmó al mirar el código. Los arreglos no tienen una segunda revisión.
- **Pruebas:** `RetocarTest`, 13, y otras 15 clases de Foto, Diseño y Vídeo, bien. Compilación de iOS (iPhone y simulador), sin errores. Capturas a 320, 390 y 430, y con letra al 200 % a 320. Un caso nuevo para el simulador, que pasa (53325528642).
- **Batería** sobre `ab587937`: un fallo, causado por este bloque. Los botones nuevos empujaban los marcos fuera de la vista al abrir «Foto». Corregido el panel, no la prueba. Repetida entera sobre `af50de5f`: 305 clases y 4.212 pruebas; 4.207 bien, 0 mal y 5 omitidas.
- **Límites:** no vale en fotos con transparencia, porque se perdería; se dice. No se puede acercar la foto dentro de «Retocar» (hay lupa y mandos). Cada foto retocada ocupa más, porque se guardan la original y la copia. Como en la foto principal, el relleno se nota en caras, letras y dibujos regulares. Sin ver en un iPhone.

## 2-ene-2027 · iPhone simulado: pasa todo, con la luz igualada entre dos fotos puestas encima
- **Ejecución** [53295945984](https://github.com/Brunopina6/allthis-codigo/actions/runs/53295945984) sobre `3421fd4c`, sin IPA: 1.465 comprobaciones bien, 0 mal y 8 sin probar.
- **Visto por primera vez en el simulador:** igualar la luz entre dos fotos puestas encima. Igualar con un vídeo y el historial por capa en Vídeo no tienen caso propio allí.
- **Memoria al exportar, solo orientativa por ser simulador:** hasta 1.668 MB.
- **Sin probar:** los 8 casos del sonido de la vista previa a otra velocidad. Hay que oírlos en un iPhone. El iPhone 13 Pro Max sigue pendiente.

## 2-ene-2027 · Fotomontaje: igualar la luz con lo de debajo, también en Diseño y Vídeo (en el PC)
- **Recorrido:** se toca una foto puesta encima → «Luz y color» → «Igualar con la foto de debajo» o «Igualar con el vídeo de debajo». Cambia luz, contraste, temperatura y tinte en un solo paso, que se retoca o se deshace. Si debajo no hay foto ni vídeo, el botón no sale.
- **Con qué compara:** con la foto o el vídeo que se ve debajo de al menos media foto; si ninguno llega, con lo que más se vea. Lo que queda tapado del todo no cuenta. Si se ven varias cosas, dice con cuál.
- **En Vídeo** mira el fotograma de la marca, con el color del trozo. Vale también un vídeo de encima u otra foto que esté debajo. Si en la marca la foto no se ve, mira cuando aparece. En una transición, hasta la mitad cuenta el trozo que sale. Un vídeo con el color quitado (croma) no se usa.
- **Lo que se toque mientras compara manda,** y la propuesta se descarta. Los originales no cambian.
- **Revisión independiente:** un fallo serio y tres medios, corregidos y con prueba: un PNG transparente debajo se comparaba como si su hueco fuera blanco; con el vídeo en marcha se rehacía la cuenta en cada fotograma (sin prueba propia); una capa fijada no hacía nada y no lo decía; y en las transiciones elegía el trozo que apenas se veía. También, menores. Los arreglos no tienen una segunda revisión.
- **Pruebas:** `IgualarDebajoTest` 14, `LuzDeCapaTest` 25 y `VideoFotosEncimaTest` 14, bien. Compilación de iOS (iPhone y simulador), sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %.
- **Batería** sobre `00dbfccb`: 304 clases y 4.199 pruebas; 4.194 bien, 0 mal y 5 omitidas.
- **Límites:** es una propuesta y puede no acertar. En Vídeo vale para un solo momento: si la luz del vídeo cambia, la foto no la sigue. No cuenta los efectos del trozo, ni los fondos de color o de textura. El caso «igualar luz» del simulador compara ahora también dos fotos puestas encima y pasa (53295945984); la comparación con un vídeo no tiene caso propio. Sin ver en un iPhone.

## 2-ene-2027 · iPhone simulado: pasa todo, con la foto de fondo girada y las curvas de cada foto
- **Ejecución** [53274820619](https://github.com/Brunopina6/allthis-codigo/actions/runs/53274820619) sobre `33ece308`, sin IPA: 1.462 comprobaciones bien, 0 mal y 8 sin probar. Pasan las 14 pruebas de pantalla.
- **Visto por primera vez en el simulador, en Foto:** la foto nueva de fondo girada, en espejo y enderezada, y las altas luces, sombras y curvas de una foto puesta encima.
- **Memoria al exportar, solo orientativa por ser simulador:** hasta 1.659 MB.
- **Sin probar:** los 8 casos del sonido de la vista previa a otra velocidad. Hay que oírlos en un iPhone.
- **No incluye** el historial de cada capa en Vídeo, que es posterior. El iPhone 13 Pro Max sigue pendiente.

## 2-ene-2027 · Fotomontaje: historial de cada capa, también en Vídeo (en el PC)
- **Recorrido:** en Vídeo se toca algo de lo que va encima → «Historial». Tocar un paso lo deja como estaba entonces, con su momento y su animación, y las demás capas no cambian. En «Capas», debajo, las quitadas, con cuándo se veían. Todo se deshace. El botón «Orden» se llama ahora «Capas», y sale también sin nada elegido.
- **Trozos que cambian:** mover, partir, recortar o acelerar un trozo, o cambiarlo por otro vídeo, no cuenta como cambio de la capa. Lo de antes vuelve donde han quedado las demás. Si su trozo ya no está, al volver atrás se queda donde está ahora, y una quitada se pone en la marca; se avisa.
- **En un grupo** solo vuelve el aspecto: el momento y la animación son de todas.
- **Cómo se hace:** no guarda nada nuevo ni cambia el formato de los proyectos.
- **Revisión independiente:** dos fallos serios, corregidos y con prueba: tras cambiar un vídeo por otro, volver atrás movía la capa a otro momento; y dos capas iguales en momentos distintos se confundían al recuperar una. También, menores: capas puestas en todo el vídeo, avisos que no eran ciertos y tiempos leídos por VoiceOver. Los arreglos no tienen una segunda revisión.
- **Pruebas:** `HistorialVideoTest`, 15, y 80 clases de Foto, Diseño y Vídeo, bien. Compilación de iOS (iPhone y simulador), sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %.
- **Batería** sobre `017a1c8c`: 303 clases y 4.185 pruebas; 4.180 bien, 0 mal y 5 omitidas.
- **Límites:** llega hasta donde llega «Deshacer» (100 pasos) y ofrece las 12 últimas quitadas. Los vídeos de encima y los subtítulos no tienen historial propio. Sin ver en el simulador ni en un iPhone.

## 2-ene-2027 · Fotomontaje: girar, reflejar y enderezar la foto nueva de fondo (en el PC)
- **Qué hay:** al poner otra foto de fondo o dentro de una zona, «Girar a la izquierda», «Girar a la derecha», «Espejo» y «Enderezar», hasta 45° a cada lado. En Foto.
- **Siempre llena el marco,** hasta las esquinas y con cualquier ángulo: al enderezar se amplía lo justo. El dedo la lleva derecha por la pantalla aunque esté inclinada.
- **Proyectos:** los de antes se abren igual. Uno con la foto girada, reflejada o enderezada pide esta versión, porque una AllThis anterior la enseñaría mal.
- **Pruebas:** `EditorOtraFotoTest` 26, `CambiarFotoTest` 13 y `CasosDeFotoTest`, bien; antes de retocar los textos y las pruebas, también `ClonarTest` 29 y `FotoCapasTest` 21. Compilación de iOS (iPhone y simulador), sin errores. Dos casos nuevos para el simulador, sin ejecutar allí.
- **Capturas** a 320 y 430, con la letra al 100, 150 y 200 %: los botones enseñan el texto entero.
- **Batería** sobre `80ef9b0c`: 302 clases y 4.170 pruebas; 4.165 bien, 0 mal y 5 omitidas.
- **Límites:** con dos dedos se amplía, pero no se gira. En un marco que no es cuadrado, al girar un cuarto de vuelta la parte que se ve es parecida, no idéntica. Sin ver en un iPhone.

## 2-ene-2027 · iPhone simulado: pasa todo, con las 14 plantillas
- **Ejecución** [53252810771](https://github.com/Brunopina6/allthis-codigo/actions/runs/53252810771) sobre `e17c7542`, sin IPA: 1.400 comprobaciones bien, 0 mal y 8 sin probar. Pasan las 14 pruebas de pantalla.
- **Plantillas:** las 14 coinciden con la vista previa y suenan, con planos de un segundo. En «Antes y después» ya se comprueban sus letras.
- **Memoria al exportar en 4K, solo orientativa por ser simulador:** hasta 1.691 MB con dos vídeos, una foto y una forma encima.
- **Sin probar:** los 8 casos del sonido de la vista previa a otra velocidad. Hay que oírlos en un iPhone.
- **No incluye** las altas luces, sombras y curvas de las fotos puestas encima, que son posteriores. Ritmo sigue sin caso propio. El iPhone 13 Pro Max sigue pendiente.

## 2-ene-2027 · Fotomontaje: altas luces, sombras y curvas en cada foto puesta encima (en el PC)
- **Qué hay:** en «Luz y color» de una foto puesta encima, también altas luces, sombras, blancos, negros y curvas, una general y otra para cada color. Es el mismo editor de curvas que el de la foto principal. En Foto, Diseño y Vídeo.
- **Color:** sale como en la foto de debajo con los mismos ajustes; en las pruebas, 2 niveles de 255 de diferencia como mucho. Lo transparente sigue igual de transparente.
- **«Igualar con la foto de debajo»** cambia solo luz, contraste, temperatura y tinte. Lo demás se queda como estaba y se dice.
- **En Vídeo,** con la curva abierta la línea de tiempo cede el sitio. Cabe entera a 375 × 667, y a 320 × 568 con la letra al 200 %.
- **Corregido, y venía de antes:** al deshacer con el dedo todavía en un punto de la curva, el cambio deshecho volvía a ponerse. Pasaba también en la foto principal.
- **Pruebas:** `LuzDeCapaTest` 25, `EditorColorPantallaTest` 11, `VideoFotosEncimaTest` 14 y `CasosDeFotoTest`, bien. Compilación de iOS (iPhone y simulador), sin errores. Caso nuevo para el simulador, «luz de capa con curvas», sin ejecutar allí.
- **Batería** sobre `1a0c4678`: 302 clases y 4.167 pruebas; 4.161 bien, 1 mal y 5 omitidas. Falló `SepararSonidoPantallaTest.elSonidoDeOtroVideo`: miraba el mensaje un momento antes de que llegase a la pantalla. Ahora lo espera. Con el equipo cargado fallaba 5 de 1.560 veces; ahora, ninguna de 2.400. Solo cambia la prueba. Repetida sobre `08fabb51`: 4.162 bien, 0 mal y 5 omitidas.
- **Límites:** sin viveza, sin ajustes por color y sin tinte de sombras y luces en las capas. Si se oscurece mucho una foto y luego se aclara con una curva fuerte, un cielo puede salir a franjas antes que en la foto principal. Sin ver en un iPhone.

## 2-ene-2027 · iPhone simulado: todo bien menos una comprobación de plantillas
- **Ejecución** [53228283587](https://github.com/Brunopina6/allthis-codigo/actions/runs/53228283587) sobre `480634bd`, sin IPA: 1.399 comprobaciones bien, 1 mal y 8 sin probar. Pasan 12 de las 13 pruebas.
- **La que falla:** «Antes y después». Ninguno de los puntos que se miran cayó en sus letras, que en el iPhone son otras, así que lo de encima quedó sin comprobar. No señala un fallo de la app: esa plantilla pasó en 53202895159 con sus planos de verdad.
- **Plantillas:** entre las dos ejecuciones han pasado las 14 en el simulador: 7 con sus planos de verdad y 7 con planos de un segundo.
- **Memoria al exportar en 4K, solo orientativa por ser simulador:** hasta 1.693 MB con dos vídeos, una foto y una forma encima.
- **Arreglo, solo en la prueba:** se busca la altura en la que caen más puntos en las letras, y en las plantillas cortas se miran todos los fotogramas. En el PC «Antes y después» pasa de 16 puntos tapados a 37, y las 14 pasan. `CasosDeVideoTest`, 4 bien; compilación de iOS (iPhone y simulador), sin errores. Falta repetir la ejecución.
- **Sin probar:** sobre todo, el sonido de la vista previa a otra velocidad. El iPhone real sigue pendiente.
- **Batería** sobre `c932d01b`: 4.155 bien, 1 mal y 5 omitidas. Falló `DisenoVideoTest.exportarDesdeLaPantalla`, que ya había fallado alguna vez.
- **Causa, de la prueba:** la espera que debía retener la exportación a PNG no actuaba con los diseños, así que a veces terminaba antes de que la prueba la mirase. La exportación salía bien. `DisenoPantallaTest` usaba la misma espera.
- **Arreglo, solo en las pruebas y en el motor del PC:** la espera retiene de verdad el archivo, y las dos pruebas confirman que se cambia algo mientras se exporta. Con el equipo cargado, la primera fallaba 251 de 360 veces; ahora, entre las dos, ninguna de 360.
- **Batería repetida** sobre `a7bdc48e`: 302 clases y 4.161 pruebas; 4.156 bien, 0 mal y 5 omitidas.

## 2-ene-2027 · iPhone simulado: nada mal, pero una prueba se quedó sin tiempo
- **Ejecución** [53202895159](https://github.com/Brunopina6/allthis-codigo/actions/runs/53202895159) sobre `c04fb5f0`, sin IPA: 1.373 comprobaciones bien, ninguna mal y 9 sin probar. Sale en rojo porque a una de las 12 pruebas se le acabó el tiempo.
- **Pasan en el simulador:** las máscaras, el fotograma exacto, «Reencuadrar» en los tres formatos, «Cambiar vídeo» y 7 de las 14 plantillas, con sus planos de verdad.
- **No se llegó a mirar:** las otras 7 plantillas ni, en esa prueba, la página de Diseño más larga y qué pasa sin sitio. Las dos últimas pasaron en la anterior, 53137706948.
- **Sin probar:** sobre todo, el sonido de la vista previa a otra velocidad. Hay que oírlo en un iPhone.
- **Arreglo:** las plantillas van en una prueba aparte, con planos de un segundo. En el PC pasan las 14, y los defectos a propósito se detectan. Falta repetir la ejecución.
- **Batería** sobre `24e43eb0`: 4.155 bien, 1 mal y 5 omitidas. Falló `FotoMasTest`: el mensaje «Leyendo la foto…» seguía en pantalla aunque el dato ya era otro.
- **Causa:** la prueba del PC pulsa en un hilo y la pantalla se pinta en otro. Si coinciden, Compose 1.9.3 puede perder el aviso en una lista; pasa también en una lista mínima sin nada de AllThis. En el iPhone las dos cosas van en el hilo principal, así que esa coincidencia no se da.
- **Arreglo, solo en la prueba:** se pulsa en el hilo que pinta. Con el equipo cargado fallaba 194 de 960 veces; ahora, ninguna de 960. Otras pruebas que pulsan así podrían fallar alguna vez por lo mismo.
- **Batería repetida** sobre `35d4b0c8`: 302 clases y 4161 pruebas; 4156 bien, 0 mal y 5 omitidas.

## 1-ene-2027 · Casos para el iPhone simulado: reencuadrar, cambiar vídeo y plantillas (pasan en el PC; en el simulador, arriba)
- **Reencuadrar:** tres formatos y cuatro colocaciones, una en espejo y otra con franjas. Cada punto se compara con una cuenta aparte, en la vista previa y en el archivo.
- **Cambiar vídeo:** por uno con otro sonido, uno mudo y uno más corto. Los demás siguen en su sitio.
- **Plantillas:** las 14 enteras, con vídeos inventados. En «Antes y después» los textos se bajan un poco, porque ningún punto de los que se miran caía en ellos.
- **En el PC,** `CasosDeVideoTest`, 4 bien: con un motor ideal no hay fallos, y los defectos metidos a propósito se detectan en las 14 plantillas y en los tres formatos. Compilación de iOS (iPhone y simulador), sin errores.
- **Batería completa** sobre `600fedff`: 302 clases y 4161 pruebas; 4156 bien, 0 mal y 5 omitidas.
- **Simulador:** la validación [53186244685](https://github.com/Brunopina6/allthis-codigo/actions/runs/53186244685) no llegó a empezar. GitHub no tenía Mac libres en tres intentos.
- **Límites:** vídeos pequeños, de 320 × 240. Ritmo sigue sin caso propio. Ni el aspecto real ni la fluidez se prueban aquí.

## 1-ene-2027 · Batería completa en el PC
- **Resultado** sobre `8ad1c017`: 302 clases y 4.161 pruebas; 4.156 bien, ninguna mal y 5 omitidas (necesitan red o archivos de fuera). Incluye Ritmo, máscaras, plantillas de vídeo y «Reencuadrar».
- **Antes**, sobre `fe1b2bca`, falló una: el recorrido completo se cortó al minuto. No era de la app: Compose 1.9.3 no aplica el límite que se le pide. Corregido; con el equipo cargado tardó 84 segundos y pasó las ocho veces.
- **Simulador:** hay casos propios de máscaras y del fotograma exacto que usa «Reencuadrar». Ritmo, plantillas, «Cambiar vídeo» y la pantalla de «Reencuadrar» no tienen caso propio allí. El iPhone 13 Pro Max sigue pendiente.

## 1-ene-2027 · Vídeo: reencuadrar un montaje a otro formato (hecho en el PC; falta el simulador y el iPhone)
- **Recorrido:** en Vídeo, Formato, «Reencuadrar trozo a trozo». Eliges la forma y ves todos los trozos ya recortados. Cada uno se coloca con el dedo o con mandos, y hay «Llenar todos», «Enteros todos» y «Como estaba». Nada cambia hasta «Aplicar», que es un solo paso de deshacer.
- **Al cambiar de forma**, lo que estaba en el centro sigue en el centro, si cabe. Se puede mirar el principio, el medio y el final de cada trozo.
- **Avisa** de lo que ahí no se ve: filtros, textos, lo de encima y, en el trozo que lo lleve, su efecto. Salir con algo a medias pregunta. Un bloqueo de la app no pierde lo colocado.
- **Pruebas:** `ReencuadreTest`, 13; con el fallo del arrastre metido otra vez a propósito, la suya lo detecta. También bien otras 14 clases cercanas; tras el último arreglo se repitieron 2. Compilación de iOS (iPhone y simulador), sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %, con bandas de colores.
- **Revisión independiente:** dos pasadas, sin fallos graves. De la primera se corrigieron, entre otros, el movimiento que se perdía al arrastrar deprisa y los fotogramas de fuera del trozo. De la segunda, un salto al tocar una imagen pegada al borde, que no tiene otra pasada.
- **Límites:** lo coloca quien lo usa; AllThis no busca caras ni personas. La colocación es la misma en todo el trozo: no sigue a lo que se mueve. Una imagen entera, ampliada y casi pegada a un borde puede acabar en el otro al cambiar de forma; se ve antes de aplicar. Falta medir en el iPhone 13 Pro Max la fluidez, el tiempo en abrir cada fotograma y la memoria.

## 1-ene-2027 · Vídeo: plantillas para reels e historias, y cambiar un vídeo por otro (hecho en el PC; falta el simulador y el iPhone)
- **Recorrido:** en AllEdit, «Más», plantillas de vídeo; también desde el editor de vídeo y desde las plantillas de Diseño. Hay 14, verticales: 11 reels (viaje, receta, antes y después, novedad, cumpleaños, tres consejos, un día, entreno, se vende, recuerdos y top tres) y 3 historias (evento, frase y «¿esto o eso?»). Se buscan, se ven en movimiento y se prueban con otros colores o con «Mi estilo».
- **Al elegir los vídeos** se abre un proyecto normal, con sus tiempos, transiciones, efectos y textos, y todo se puede cambiar. Con menos vídeos que huecos, se repiten. Si sobran o alguno no se puede leer, se dice y se ofrece «Abrir el vídeo».
- **«Cambiar vídeo»**, en cualquier proyecto: pone otro en el lugar de un trozo, de Fotos o de Archivos. Conserva la duración si llega, la transición, el efecto, el color, los textos y los subtítulos. El encuadre vuelve a empezar y los puntos de volumen se quitan, y se dice. Se deshace de una vez.
- **Pruebas:** `PlantillasVideoTest`, 19: tiempos, rato para leer cada texto, contraste con todas las combinaciones de colores, márgenes, vídeos cortos o de menos, guardado y pantallas. También bien otras 22 clases cercanas; tras los últimos arreglos se repitieron 4. Compilación de iOS (iPhone y simulador), sin errores. Capturas de 320 a 430 con letra del 100 al 200 %, con dibujos inventados.
- **Revisión independiente:** dos pasadas. La primera encontró tres fallos serios, todos en «Cambiar vídeo»: cambiaba la forma del montaje, acortaba textos en otros trozos y hacía volver subtítulos escondidos. La segunda, uno mediano y seis menores. Corregido casi todo; los arreglos de la segunda no tienen otra pasada.
- **Límites:** los huecos son para vídeos, no para fotos. Sin música. La muestra usa paisajes dibujados y no enseña los efectos. Aún no se puede guardar una plantilla propia. Al cambiar el primer vídeo de un montaje en 4:3 o muy panorámico, la forma pasa a la más parecida de la lista. Si mientras llega el vídeo se quita ese trozo y se divide otro del mismo archivo, puede cambiarse esa mitad; se deshace. Falta ver en el iPhone 13 Pro Max la fluidez, las letras y el resultado exportado.

## 1-ene-2027 · Vídeo: máscaras con forma (hecho en el PC; falta el simulador y el iPhone)
- **Recorrido:** en Vídeo, elige un vídeo de encima y «Máscara». Hay círculo, rectángulo, franja, mitad, corazón y estrella. Se ve solo lo de dentro o, con «Ver lo de fuera», solo lo de alrededor.
- **Se ajusta** con el dedo sobre su imagen (con dos, tamaño y giro) o con mandos: borde suave, tamaño, anchura, giro y sitio. Cada gesto se deshace de una vez.
- **Con lo que ya había:** el marco sigue la forma. Va junto con quitar un color, filtros, opacidad, mezcla y esquinas. «Espejo» y «Girar un cuarto» se la llevan con la imagen.
- **Cómo:** una sola cuenta para el panel, la vista previa y el archivo. No cambia el vídeo original.
- **Pruebas:** `MascaraTest`, 12, y `CasosDeVideoTest`, con 13 casos de máscara que también pasará el simulador; sus cinco defectos metidos a propósito se detectan. También bien otras 8 clases cercanas. Compilación de iOS (iPhone y simulador), sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** dos pasadas. La primera encontró un fallo serio (con borde suave, un marco fino se extendía como una mancha) y cinco medianos. La segunda, tres detalles menores. Corregido, salvo la memoria, que hay que medir.
- **Límites:** solo en los vídeos de encima, no en los de abajo. La máscara está quieta: no se anima ni sigue a nadie. En el PC la vista previa no la dibuja, así que el aspecto final está sin ver. Los casos del simulador usan un vídeo pequeño: no prueban las máscaras en tamaño grande. En el iPhone 13 Pro Max hay que medir la fluidez al arrastrar y la memoria: las hojas pueden ocupar entre 42 y 75 MB, por cuentas.

## 1-ene-2027 · Vídeo: marcas de ritmo puestas a mano (hecho en el PC; falta el simulador y el iPhone)
- **Recorrido:** en Vídeo, Audio, elige un audio tuyo y «Ritmo». Pones el vídeo en marcha y tocas el botón con cada golpe; también se puede marcar parado. «Llevar los cortes a las marcas» alarga o acorta cada trozo para que el corte caiga en la más cercana. Después se deshace todo de una vez.
- **También encajan en ellas** los bordes de un trozo al recortarlo, los textos, los subtítulos, los vídeos de encima y los demás audios al moverlos.
- **Van con su audio:** si lo mueves, lo cortas o lo repites, cada marca sigue en lo que sonaba. Si lo cambias por otro, se quitan. Ni se oyen ni salen en el vídeo.
- **Si llegas tarde al tocar:** «Todas antes» y «Todas después» las corren un fotograma.
- **Pruebas:** `RitmoTest`, 18. También bien otras 21 clases del editor de vídeo; tras los últimos arreglos se repitieron las 9 más cercanas. Compilación de iOS (iPhone y simulador), sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %, con datos inventados.
- **Revisión independiente:** dos pasadas. La primera encontró un fallo grave, que tocando con los dos pulgares se perdían golpes, y cinco medianos. La segunda, dos medianos y seis menores. Está todo corregido; los arreglos de la segunda no tienen otra pasada.
- **Límites:** AllThis no busca el ritmo por su cuenta ni genera música. Caben 400 marcas por audio. Un corte se queda donde está si su trozo no da para llegar o si cambiaría una transición. Falta ver en el iPhone 13 Pro Max si la marca cae donde se oye el golpe, sobre todo con auriculares sin cable, y probarlo con VoiceOver.

## 1-ene-2027 · «Borrar» e «Igualar luz», bien en el iPhone simulado (falta el iPhone)
- **Simulador:** ejecución [53137706948](https://github.com/Brunopina6/allthis-codigo/actions/runs/53137706948) sobre `e76c6861`, sin IPA ni release: 1.287 comprobaciones bien, 0 mal y 8 sin probar (el sonido de la vista previa a otra velocidad: hay que oírlo en un iPhone).
- **Tiempo y memoria de «Borrar» en el simulador:** rellenar una esquina grande tarda 17 s en una foto de 1 MP y 27 s en una de 12 MP, con hasta 277 MB. Es una app sin optimizar en una máquina de GitHub: no dice lo que tardará en el iPhone 13 Pro Max. Hay que medirlo allí; si pasa de unos segundos, habrá que aligerarlo.
- Sobre `74b7bafe`, en el PC: 298 clases descubiertas y ejecutadas, 4.099 pruebas, 4.094 bien, 0 mal y 5 omitidas (`redReal`, de la red; `archivosReales`, sin archivos; y tres de capturas).
- Casos nuevos para el iPhone simulado: borrar (también con perspectiva, a 12 MP y desde su `.alledit`) e igualar la luz. Pasan en el PC y en el simulador. El iPhone 13 Pro Max sigue pendiente.

## 1-ene-2027 · Fotomontaje: borrar algo y rellenar el hueco (hecho en el PC y bien en el simulador; falta el iPhone)
- **Recorrido:** en Foto, Retoque, «Borrar». Pintas lo que sobra, lo corriges con «Desmarcar» y pulsas «Borrar lo marcado». Es un solo paso: se deshace, se recupera con el pincel o entero, sale al exportar y va dentro del `.alledit`. También con mandos, sin arrastrar. El original no cambia.
- **Cómo lo hace:** decide en pequeño qué trozos de alrededor encajan y los copia de la foto con su detalle. Lo calcula AllThis en el móvil, sin modelos ni internet.
- **Qué tal queda:** visto en el PC con unos 15 fondos de Windows. Bien en agua, roca, bambú, arena y árboles; a veces repite un trozo de la orilla. Mal donde el hueco corta curvas grandes, y en un degradado muy liso puede quedar una mancha suave. No reconoce lo que había detrás. Tarda de 2 a 3 segundos por hueco en fotos de 9 MP, en el PC.
- **Mientras rellena:** hay «Cancelar» y lo marcado no se pierde. Si cambias algo entretanto, manda lo tuyo y se dice.
- **Con «Clonar»:** son cosas aparte. Copiar desde un sitio borrado copia el relleno, no lo que quitaste, y «Recuperar» en cada uno solo toca lo suyo.
- **Pruebas:** `BorrarTest`, 21; con tres de los fallos metidos otra vez a propósito, sus pruebas los detectan. También bien `ClonarTest`, `CambiarFotoTest`, `HistorialCapaTest`, `LuzDeCapaTest`, `CasosDeFotoTest`, `BloqueoBandejaTest`, `ArchivoCapasTest` y `ArquitecturaTest`. Compilación de iOS (iPhone y simulador), sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** dos pasadas, sin fallos graves. De la segunda salieron dos medianos, ya corregidos: lo borrado podía volver al clonar si antes era algo clonado, y un relleno abandonado podía pisar lo marcado después. Estos últimos cambios no tienen otra pasada.
- **Límites:** solo en la foto principal y no en RAW. Caben 20 arreglos por foto entre borrados y clonados. En fotos muy grandes, un hueco enorme queda algo menos nítido. Falta medir tiempo y memoria en el iPhone 13 Pro Max.

## 1-ene-2027 · Fotomontaje: igualar la luz con la foto de debajo (hecho en el PC; falta el simulador y el iPhone)
- **Recorrido:** en Foto, toca una foto puesta encima, «Luz y color», «Igualar con la foto de debajo». Cambia sus mandos de luz, contraste, calidez y tinte en un solo paso; la saturación no la toca. Se retoca o se deshace, sale al exportar y los originales no cambian.
- **Cómo lo hace:** compara el brillo, la variación y el color general de las dos fotos enteras, también lo que el recorte esconde. Lo calcula AllThis en el móvil, sin modelos ni internet.
- **Qué tal acierta:** medido en el PC con un prototipo de la misma cuenta, con 10 fotos reales partidas en dos mitades y una de ellas con la luz cambiada (240 casos): la diferencia media baja de 41 a 24, y en 26 casos queda peor. Cuando las dos mitades ya eran iguales, en 6 de 20 propone un cambio que se nota. Por eso es una propuesta y no se aplica sola.
- **Si tocas algo mientras compara**, manda lo tuyo: la propuesta se descarta y se dice. También se dice cuando ya se parecen, cuando una foto no se puede leer y cuando es casi toda transparente.
- **Pruebas:** `LuzDeCapaTest`, 21; sin el arreglo de lo anterior, la suya falla. Con una versión casi final, también bien `CambiarFotoTest`, `HistorialCapaTest`, `DisenoPantallaTest`, `LazoYBordeTest` y `BloqueoBandejaTest`; `ArquitecturaTest`, con la final. Compilación de iOS (iPhone y simulador), sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** dos pasadas. La primera encontró que la propuesta pisaba lo hecho mientras comparaba y podía perder «Rehacer»: corregido. De la segunda, arreglado el aviso que se borraba con el dedo en un mando; eso y cuatro pruebas añadidas no tienen otra pasada.
- **Límites:** no sabe de dónde viene la luz ni hace sombras. No está en Vídeo ni en Diseño. Falta pasar la batería completa, el simulador y verlo con fotos reales en el iPhone.

## 1-ene-2027 · Fotomontaje M1–M6, bien en el iPhone simulado; clonar va más rápido (falta el iPhone)
- **Simulador:** ejecución [53107253173](https://github.com/Brunopina6/allthis-codigo/actions/runs/53107253173) sobre `9491bfd8`, sin IPA ni release: 1.254 comprobaciones bien, 0 mal y 8 sin probar (el sonido de la vista previa a otra velocidad: hay que oírlo en un iPhone). Del motor de fotos, 250, con los casos nuevos de fotomontaje. Sale igual que en el PC; un `.alledit` abierto de nuevo, sin un punto distinto.
- **Memoria en el simulador:** hasta 157 MB en los casos de fotomontaje pequeños, 217 MB al clonar a 12 MP y 803 MB con 49 MP. Orienta; no dice si cabe en un iPhone.
- **No lo cubre:** buscar personas y objetos; un recorte puesto en Vídeo o en Diseño (allí solo se ha probado el collage y los motivos); el historial por capa; las pantallas del fotomontaje, y cómo queda con fotos reales.
- **Clonar, más rápido (después de esa ejecución):** se miraba la foto entre dos sitios pintados lejos, aunque ahí no hubiera nada. Ahora se salta. Peor caso medido en el PC, 20 distancias muy separadas a 12 MP: de 2,8 a 0,2 s. El dibujo es el mismo, comparado punto por punto con la cuenta directa en 36 formas, también con perspectiva. En el iPhone, sin medir.

## 1-ene-2027 · Casos de fotomontaje para el iPhone simulado (hechos y pasados en el PC; falta el simulador y el iPhone)
- **Qué se comprueba:** se exporta de verdad y se miran los colores en sitios calculados: recorte y borde limpio; luz de una capa igual que la de la foto de abajo; sombra, apoyo y reflejo; perspectiva; clonar (girada, en espejo, con perspectiva, a 12 MP y en la vista al 100 %); cambiar la foto de abajo; collage; guardar y abrir un `.alledit`; guardados; seis marcos, dos texturas y ocho motivos. Son los mismos casos en el PC y en el simulador.
- **Resultado en el PC:** 234 comprobaciones bien en el motor de fotos, ninguna mal. Compilación de iOS para el simulador, sin errores.
- **Revisión independiente:** una pasada. Corregido: el clonado a 12 MP no llegaba a ir a tiras en iOS, que es lo que tenía que probar; la muestra de un guardado y su contorno daban bien aunque no se dibujaran; un trozo corrido unos puntos no se notaba. Los arreglos no tienen una segunda pasada.
- **Sin probar aquí:** lo que busca solo el iPhone (personas y objetos), porque las fotos son cuadros de color.
- **Finanzas:** la batería sobre `6ae097fe` dio 4.058 bien, 1 mal y 5 omitidas. La que fallaba leía mal la posición de un botón que queda justo fuera de la pantalla, según lo largo que sea el nombre del mes. Era la prueba, no la pantalla: corregida.
- **Batería completa del PC sobre `0eac9808`:** 297 clases y 4.064 pruebas: 4.059 bien, 0 mal y 5 omitidas (red real, archivos reales y tres de capturas con fotos de muestra que no están en el repositorio). Es la primera limpia con M1–M6.

## 1-ene-2027 · Fotomontaje M6, tercera parte: más fondos, texturas y marcos (hecho en el PC; falta el iPhone)
- **Recorrido:** en Diseño, «Fondo»: once fondos hechos y ocho motivos o texturas nuevos (ladrillos, espiga, escocés, renglones, madera, mármol, corcho y vaquero), con su color, intensidad, tamaño y, donde toca, otra disposición. En Foto: seis marcos (sello, paspartú, costura, esquinas talladas, pincelada y madera) y dos texturas (papel arrugado y pared vieja).
- **Cómo se hace:** todo lo calcula AllThis; no hay imágenes de nadie. Los nuevos van detrás de los que había, así que lo ya guardado no cambia de dibujo.
- **Mirado a ojo y rehecho:** el corcho parecía camuflaje, el papel arrugado parecía barro seco, los dientes del sello no se veían y el mármol tenía rayas rectas que no eran veta.
- **Pruebas:** `DisenoFondosTest`, 15, y `EditorEfectosTest`, 14: que cada uno se vea, que no deje trozos lisos en lienzos normales y muy alargados, que no se note la junta de las texturas, letras legibles encima, marcos iguales en la vista al 100 % y en la foto entera, colores casi negros, fotos mínimas y tiempo. Tanda del editor: 88 clases bien y compilación de iOS (iPhone y simulador) sin errores. Después de ella, tres retoques pequeños: repetidas sus pruebas, las nueve clases sueltas y la compilación para iPhone, sin fallos. Capturas a 320 y 430 con letra al 100 y al 200 %, con una foto inventada.
- **Revisión independiente:** dos pasadas. Corregido lo de la primera: la madera se calculaba también en el centro de la foto, para nada; el mármol podía dejar una esquina lisa; en negro, la costura, el sello y el paspartú perdían su dibujo; y la espiga hacía cuentas de más en lienzos muy alargados. La segunda, sin fallos críticos, altos ni medios; de sus avisos menores queda algún borde del marco de madera y del paspartú sin suavizar.
- **Límites:** los marcos son de Foto; en Diseño no hay un marco de página. Un marco de madera en una foto de 48 MP tarda 1,3 s en el PC; en el iPhone, sin medir. En un lienzo muy alargado, mover el tamaño de un motivo puede ir a tirones: falta verlo allí.

## 1-ene-2027 · Fotomontaje M6, segunda parte: recortes, fotos y fondos guardados (hecho en el PC; falta el iPhone)
- **Recorrido:** se toca una foto puesta en Foto, Diseño o Vídeo → «Recortar» → «Guardar para otros montajes». Después sale en «Guardados», donde se añaden cosas, y se pone con su contorno, sombra, luz y perspectiva. En Diseño, «Fondo» → «Guardar este fondo», y sale en «Tus fondos». Se quitan en «Mi estilo», con confirmación.
- **Cómo se hace:** cada guardado tiene su copia de la foto y del recorte, y cada proyecto lleva la suya: quitar uno de aquí no cambia ningún montaje. Caben 40 guardados y 20 fondos; se dice lo que ocupan. Para la lista se hace una muestra pequeña de cada uno, una vez.
- **Si algo falla:** una lista que no se puede leer no se toma por vacía ni se pisa; se dice en todas las pantallas y se puede volver a leer. Con «Mi estilo» dañado, lo guardado se sigue viendo.
- **Pruebas:** `GuardadosTest`, 12: poner en los tres editores, repetidos, restos, archivos dañados o cambiados a propósito, sin sitio, muestras, fondos y pantallas. Tanda del editor: 86 clases bien y una con dos fallos, `DisenoPantallaTest`: el botón nuevo empujaba los colores del fondo fuera de la vista. Movido debajo de ellos y repetidas esa clase y las del fondo, sin fallos. Compilación para iPhone repetida después, salida 0; la del simulador, antes de mover el botón. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** dos pasadas, sin fallos graves. Lo principal corregido: la lista habría abierto las fotos enteras; un fallo de lectura no se decía en todas partes; los fondos no se podían quitar desde «Mi estilo»; lo que ocupan contaba lo recién quitado. Los arreglos de la segunda no tienen una tercera.
- **Límites:** no van en las copias de AllThis. Un PNG o WebP de más de 16 megapíxeles solo cabe en una foto, y se avisa. Una foto guardada que se pone en un proyecto y se vuelve a guardar desde allí sale repetida. Si se sale mientras se guarda, el aviso puede verse al volver. La primera muestra de un PNG muy grande abre la foto entera: hay que medir la memoria en el iPhone.

## 1-ene-2027 · Fotomontaje M6, primera parte: collage que se reparte solo (hecho en el PC)
- **Recorrido:** AllEdit → «Más» → «Collage», o «Collage con varias fotos» en el Estudio de diseño. Se eligen hasta 20 fotos y se abre un diseño de 1080 × 1350 con ellas colocadas. También en cualquier diseño con dos fotos o más: «Editar» → «Repartir las fotos», todas o solo las elegidas.
- **Qué se cambia:** seis estilos (mosaico, filas, columnas, una grande, iguales y sueltas), hasta seis colocaciones de cada uno, qué foto va en cada sitio, separación, margen, esquinas y medida. Todo se deshace.
- **Cómo se hace:** busca el reparto que menos recorta según las medidas de cada foto; no mira lo que hay en ellas. No crea otro tipo de proyecto: son fotos normales de Diseño. El diseño se escribe una sola vez, al final, y si alguna foto no entra se dice cuántas y por qué.
- **Pruebas:** `CollageTest`, 12: ninguna se sale ni se pisa con 1 a 20 fotos, separar no cambia la colocación, originales idénticos, cancelar, fotos dañadas, deshacer y volver a abrir. Aparte, las cinco clases del fotomontaje que no van en la tanda, el bloqueo y la arquitectura, sin fallos. Tanda del editor: 86 clases bien y compilación de iOS (iPhone y simulador) sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %, con paisajes inventados.
- **Revisión independiente:** dos pasadas. Corregido lo serio de la primera: al mover la separación podía saltar a otra colocación, y tras deshacer o volver a abrir el panel enseñaba valores que no eran. La segunda, sin fallos graves; sus ocho avisos, corregidos sin una tercera pasada.
- **Límites:** lo fijado, lo recortado y lo puesto en perspectiva no se mueve. Las fotos ocupan toda la página y pueden tapar un texto: se avisa. Un RAW entra en su versión normal. En páginas de pocos píxeles con muchas fotos pueden pisarse. Si iOS cierra la app justo mientras se guarda puede quedar un diseño que no se abre; las fotos originales no se tocan. Falta ver en el iPhone el selector de varias fotos, las de iCloud, el tiempo y la memoria con 20 fotos.

## 1-ene-2027 · Fotomontaje M5, segunda parte: un archivo con las capas (hecho en el PC; falta el iPhone)
- **Recorrido:** en AllEdit, «…» de una foto o de un diseño → «Guardar con capas» → un aviso de lo que lleva → la hoja de compartir con un archivo `.alledit`. En otro iPhone: carpeta de arriba → «Un proyecto de AllEdit», o abrirlo con AllThis desde otra app y «Abrir en AllEdit» en Recibido. Se puede cancelar.
- **Qué lleva:** el proyecto como está ahora, con sus fotos enteras (también lo recortado o tapado, y su ubicación), los recortes y las letras propias. **Va sin cifrar**, y se avisa antes. No lleva los pasos anteriores ni las fotos ya quitadas.
- **Al abrirlo:** siempre se crea un proyecto nuevo; no se pisa nada. Como viene de fuera, se vuelve a mirar todo: nombres, tamaños, huellas, medidas, letras y número de objetos. Si algo no cuadra se dice y no queda nada. La misma comprobación se hace al guardarlo, para no dar un archivo que luego no se abra.
- **Pruebas:** `ArchivoCapasTest`, 18: ida y vuelta de foto y diseño, archivos cortados, estropeados y trucados a propósito, 120 con números cambiados al azar, sin sitio, cancelar, el iPhone bloqueado a medias y las pantallas. 85 clases afectadas bien en el PC (1-ene) y compilación para iPhone y simulador con salida 0. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente de seguridad:** dos pasadas. La primera encontró un fallo crítico y dos altos, todos con archivos trucados que entraban y después cerraban AllEdit o lo dejaban parado cada vez que se abría: un grosor de letra imposible, una proporción de recorte que no es un número y un diseño con cientos de miles de objetos. También que una letra de fuera podía ocupar el nombre de otra. Corregidos y con pruebas; quitando a propósito los arreglos del grosor y de la proporción, las pruebas fallan. La segunda los dio por cerrados y dejó tres detalles leves, ya corregidos pero sin una tercera pasada.
- **Límites:** los vídeos no se pueden guardar así. Como mucho, 500 objetos en cada página, 2.000 en total y 3,8 GB; lo que llega con «Abrir con», hasta 2 GB. Un RAW que ese iPhone no sepa revelar no se abre, y se dice. Las huellas detectan un archivo estropeado, no dicen quién lo hizo. No se abre en Photoshop ni en otras apps. Sin probar en el simulador ni en el iPhone: compartir por AirDrop, abrirlo desde Archivos y lo que tarda con fotos de 48 MP.

## 1-ene-2027 · Fotomontaje M5, primera parte: historial de cada capa (hecho en el PC; falta el iPhone)
- **Recorrido:** en Foto y en Diseño se toca una capa → «Historial». Salen sus cambios con una miniatura; tocar uno deja esa capa como estaba entonces y las demás no cambian. En «Capas», debajo, las quitadas: tocar una la vuelve a poner en su puesto. Las dos cosas son un paso más y se deshacen.
- **Cómo se hace:** no guarda nada nuevo ni cambia el formato de los proyectos. Sale de los pasos de «Deshacer», así que también vale para los proyectos ya hechos.
- **Pruebas:** `HistorialCapaTest`, 19: nombres de cada cambio, números de capa reutilizados, capas recuperadas, ida y vuelta entre dos recortes de la foto, diseño adaptado, varias páginas, cien pasos con cien capas y las pantallas de Foto y Diseño. 85 clases afectadas bien en el PC (1-ene) y compilación para iPhone y simulador con salida 0. En un iPhone, sin probar. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** dos pasadas, sin fallos graves. Corregido lo que encontraron: tras cambiar el recorte de la foto y volver, una capa devuelta medía distinto que las demás; en un diseño adaptado a otra medida, volver a un paso anterior podía deformar la capa; una capa llevada a otra página salía como quitada; algunos avisos se quedaban puestos sin ser ciertos. Los arreglos de la segunda pasada tienen sus pruebas, pero no una tercera revisión.
- **Límites:** llega hasta donde llega «Deshacer» (100 pasos). Lo deshecho no sale. Se ofrecen las 12 últimas quitadas. Una quitada antes de adaptar el diseño vuelve entera y centrada en la medida nueva, no adaptada. El caso más exagerado (100 pasos con 100 capas) tarda 0,12 s en el PC; en el iPhone, sin medir. En Vídeo todavía no está. Falta la segunda parte de M5: un archivo con las capas para llevárselo.

## 1-ene-2027 · Fotomontaje M4: pincel de clonar (hecho en el PC; falta el iPhone)
- **Recorrido:** Foto → Retoque → «Clonar». Se toca la parte que se quiere copiar y se pinta encima de lo que sobra. Una lupa enseña lo que tapa el dedo y una cruz, de dónde se copia. «Recuperar» devuelve la foto por donde se pase. También se hace entero con mandos, sin arrastrar. Se deshace y se quita.
- **Cómo se hace:** no crea ningún archivo. Donde se pinta se ve la misma foto desplazada, así que la vista previa, la vista al 100 % y lo exportado salen de la misma cuenta. Va antes que las zonas y las capas.
- **Pruebas:** `ClonarTest`, 28: punto por punto, giros, espejo, recorte, cuatro esquinas, perspectiva, RAW imitado, memoria, guardado y pantalla. Tanda del editor: 85 clases bien y compilación de iOS (iPhone y simulador) sin errores. Capturas a 320 y 430 con letra al 100 y al 200 %, con un prado inventado.
- **Visto en las capturas y corregido:** con la primera pincelada el panel crecía y la foto se movía debajo del dedo.
- **Revisión independiente:** dos pasadas, sin fallos graves en la segunda. Lo más serio corregido: un trazo que sí copiaba algo se borraba al soltar en fotos verticales o apaisadas; una distancia rechazada se quedaba puesta; con las 20 distancias ocupando toda la foto se repintaba todo en cada cambio; en el iPhone se dibujaba la copia entera y no solo el trozo. Ahora la prueba del PC falla si se lee fuera de ese trozo. Para no repintar se guardan hasta unos 100 MB en el peor caso, solo con el editor abierto: hay que medirlo en el iPhone.
- **Límites:** hasta 20 distancias distintas por foto. Solo copia de la foto principal, no de textos ni de fotos puestas encima; y siempre de la original, así que si la cruz pasa por algo ya clonado copia lo que había debajo. No rellena solo ni ajusta la luz. No se ha podido probar en el PC qué pasa si una llamada corta el trazo. Falta ver en el iPhone cómo va al pintar y cuánto tarda y ocupa una foto de 48 MP o RAW con muchas distancias.

## 31-dic-2026 · Fotomontaje M3, segunda parte: perspectiva de cada foto (hecho en el PC; M3 completo salvo el iPhone)
- **Recorrido:** se toca una foto puesta encima, en Foto, Diseño o Vídeo → «Perspectiva». Se inclina con dos mandos o se arrastran sus cuatro esquinas, para encajarla en una pared, una mesa o una pantalla. Cada esquina tiene también sus mandos, para quien no pueda arrastrar. Se deshace y se quita.
- **Cómo se hace:** reutiliza la cuenta de cuatro esquinas del escáner. Solo se inclina la foto; el contorno, la sombra y el suelo salen de ella ya inclinada. Posición, guías y alineación cuentan con lo que se ve. No cambia ningún archivo de foto.
- **Fallo corregido de paso:** Compose 1.9.3 dibuja en punta la primera línea de esquinas redondas de cada lienzo. Un contorno, un trazo o la firma podían verse distintos en pantalla y en lo exportado.
- **Pruebas:** `PerspectivaDeCapaTest`, 23, y una nueva en `VideoFotosEncimaTest`; ampliada la de puntos clave con fotos inclinadas. Tanda de AllEdit: 84 clases sin fallos, y compila para iOS (iPhone y simulador). Aparte, recorte, lazo, lupa, cambiar foto, perspectiva y arquitectura, también sin fallos. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** dos pasadas. La primera, once avisos, corregidos. Los principales: los mandos de una esquina podían saltar al lado contrario; quitar el recorte después de inclinar movía la foto; y una foto agrandada por las esquinas salía borrosa. La segunda encontró un fallo serio en esos arreglos: en un vídeo con puntos clave, una foto inclinada se veía en un sitio al editar y en otro al exportar. Corregido, con prueba para una foto sola y en grupo. Los otros cinco avisos, menores, también están corregidos, pero sin una prueba propia para cada uno.
- **Límites:** solo fotos, no textos ni formas. Hasta 45° en cada sentido; más, con las esquinas. Al quitar un recorte ya inclinado, la foto entera puede cambiar de forma; el centro de lo que se veía no se mueve. En un vídeo, si la foto va por puntos, las esquinas se cambian solo con los mandos. No busca sola la pared ni la pantalla. Falta verlo en iOS y medir la fluidez en el iPhone.

## 31-dic-2026 · Fotomontaje M3, primera parte: luz, color, sombras y reflejo de cada foto (hecho en el PC)
- **Recorrido:** se toca una foto puesta encima, en Foto, Diseño o Vídeo. «Luz y color»: luz, contraste, saturación, temperatura y tinte solo de ella. «Suelo»: sombra tumbada, sombra de apoyo bajo los pies y reflejo, con su fuerza, dirección, difuminado y la altura del suelo. Todo sigue la silueta del recorte, se deshace y se quita.
- **Cómo se hace:** las cuentas de color son las mismas que las de la foto de debajo. El suelo sale del propio dibujo y queda recto aunque la foto esté girada. Se pisa donde acaba lo recortado, no donde acaba su marco. No cambia ningún archivo de foto ni hace falta otra versión del proyecto.
- **Pruebas:** `LuzDeCapaTest`, 8, y `SueloTest`, 14; con ellas, las 82 clases que toca AllEdit y las cinco del fotomontaje que van aparte, sin fallos, y compilación de iOS correcta (dispositivo y simulador). La batería completa, sin pasar todavía. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** once avisos, corregidos. Los principales: en un vídeo, la sombra asomaba antes que la persona al entrar desde un lado y la cortina la cortaba con la foto girada; y en recortes pequeños los pies no tocaban el suelo.
- **Límites:** todo a mano; nada adivina de dónde viene la luz. Altas luces, sombras y curvas siguen siendo solo de la foto de debajo. En un PNG con margen transparente hay que subir el suelo a mano. Se comprobó en el PC, no en iOS; en el iPhone falta medir la fluidez, porque con todo encendido la foto se dibuja cuatro veces.
- **Faltaba de M3:** la perspectiva de cada foto, ya hecha (arriba).

## 31-dic-2026 · Fotomontaje M2, tercera parte: cambiar la foto de abajo (hecho en el PC; M2 completo salvo el iPhone)
- **Recorrido:** en una foto, «Capas» o «Retoque» → «Cambiar foto». La nueva llena el mismo marco, se coloca con el dedo o con los mandos, y los recortes, textos y demás capas se quedan donde estaban. Pintando se recupera la de antes por partes. Se deshace o se quita. En una capa recortada, «Cambiar la foto» avisa de que la nueva entra entera.
- **Cómo se hace:** la foto original del proyecto no cambia. La nueva es una zona que la tapa, con lo que ya había: no hace falta otra versión del proyecto.
- **Pruebas:** `CambiarFotoTest`, 13, y 82 clases afectadas de AllEdit, bien. Compila para iPhone y simulador. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** ocho avisos, corregidos. El principal: si la foto llegaba mientras se dibujaba, el trazo se perdía.
- **Límites:** el marco sigue teniendo la forma de la primera foto. La nueva no se gira, ni se refleja, ni se endereza, y buscar personas u objetos solo funciona con la primera. Cuenta como una de las 8 zonas. En Diseño ya se podía cambiar cada foto; en vídeo, el trozo de debajo no se cambia así.

## 31-dic-2026 · Fotomontaje M2, segunda parte: lupa, pincel fino y color del borde (hecho en el PC)
- **Recorrido:** al pintar o rodear sale una lupa redonda en la esquina donde no está el dedo. El pincel baja hasta el 0,4 % de la foto. En «Borde», «Limpiar el color» tapa el color del fondo antiguo con los colores de dentro.
- **Cómo se hace:** la foto original no cambia. Limpiar el color es un paso que se deshace, se guarda con la máscara, y vale al exportar, en vídeo y al copiar y pegar el recorte. Los recortes de antes se abren igual.
- **Pruebas:** `LupaYColorTest`, 14, y 82 clases afectadas de AllEdit, bien. Compila para iPhone y simulador. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** siete avisos, corregidos. Los dos principales: al soltar el dedo no siempre se limpiaba el borde nuevo en la pantalla, y al pintar se veía una mancha de color en vez de la foto.
- **Límites:** no quita el fondo encerrado en un hueco estrecho, como entre una mano y el pantalón: eso se borra con el pincel. No reconoce el pelo por sí solo. En el PC tarda unos 0,23 s por foto; tiempo y memoria en el iPhone, sin medir. La lupa y el pincel no tienen alternativa con VoiceOver.
- **Falta de M2:** cambiar la foto o el fondo sin perder el montaje.

## 31-dic-2026 · Fotomontaje M2, primera parte: lazo y borde (hecho en el PC)
- **Recorrido:** «Recortar» → Pincel, Lazo o Borde. Con el lazo se rodea con el dedo para añadir o quitar, y se cierra solo al soltar. En «Borde», un mando lo mete hacia dentro o lo saca, y otro lo suaviza.
- **Cómo se hace:** todo cambia la máscara, nunca la foto. Un borde suave, como el del pelo, se mueve sin endurecerse. Los ajustes seguidos del borde son un solo paso al deshacer, y lo que se pinte después no se mueve con ellos.
- **Pruebas:** `LazoYBordeTest`, 10, y 82 clases afectadas de AllEdit, bien. Compila para iPhone y simulador. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** ocho avisos, corregidos. El principal: un solo toque dejaba duro un borde suave.
- **Límites:** en el PC, mover y suavizar el borde a la vez en el tamaño más grande tarda alrededor de 1,1 s al guardar; mientras se arrastra se calcula con menos detalle. Tiempo y memoria en el iPhone, sin medir. El lazo no tiene alternativa con VoiceOver; los mandos del borde, sí.
- **Falta de M2:** quitar el color de fondo que se queda en el borde, pincel fino con lupa y cambiar la foto o el fondo sin perder el montaje.

## 31-dic-2026 · Fotomontaje M1, segunda parte: llevar un recorte a otra foto, vídeo o diseño (hecho en el PC)
- **Recorrido:** tocar una foto recortada → «Recortar» → «Copiar el recorte». En otro proyecto, o en el mismo: «Añadir» → «Pegar recorte» (en vídeo, en la bandeja de lo de encima). Entra en el centro, con su giro, contorno, sombra y opacidad, y se puede seguir corrigiendo. Con Deshacer se quita.
- **Qué se guarda:** una copia de la foto y de su máscara dentro de AllThis, no en el portapapeles del iPhone. Vale un día y solo la última; al copiar otra se borra la de antes, y pasado el día se borra al abrir AllThis o al ir a añadir algo. Borrar o cambiar el proyecto de origen no afecta a lo pegado.
- **Revisión independiente:** un fallo grave y seis menores, corregidos. El grave: si el iPhone estaba bloqueado y no dejaba leer lo copiado, se borraba.
- **Pruebas:** `PegarRecorteTest`, 10, con los tres editores, y 81 clases afectadas de AllEdit, bien. Compila para iPhone y simulador. Falta la batería completa y el simulador con M1. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Límites:** solo recortes, no cualquier capa. No lleva la animación que tuviera en un vídeo, y allí la mezcla entra en Normal. Una foto PNG o WebP de más de 16 megapíxeles no se puede pegar en Diseño ni en Vídeo, igual que al añadirla. Sin probar en el iPhone.

## 31-dic-2026 · Fotomontaje M1, primera parte: recortar una foto puesta encima (hecho en el PC)
- **Recorrido:** en Diseño, encima de una foto o encima de un vídeo: tocar la foto → «Recortar» → «Recortar la foto». Persona, Objeto o Lo principal (lo busca el iPhone), Pintar y Borrar con el dedo, «Al revés», acercar con dos dedos o con botones, «Ver cómo queda», deshacer y rehacer → «Usar el recorte». Después, «Corregir el recorte» o «Quitar el recorte».
- **Cómo se guarda:** la foto original no cambia. Lo que se ve es una máscara aparte en la carpeta del proyecto; cada corrección escribe otra, así que deshacer siempre encuentra la anterior. Va con las copias del proyecto. Si falta o está dañada, se avisa y no se exporta la foto entera sin decirlo.
- **Contorno y sombra** siguen la silueta. Al recortar, lo que queda no se mueve ni cambia de tamaño.
- **Formato:** sin subir versión: las de ahora (diseño 8, foto 5, vídeo 16) no han salido en ninguna IPA.
- **Pruebas:** `RecortarFotoTest`, 14, y las 80 clases afectadas de AllEdit, bien. Compila para iPhone y simulador. Falta la batería completa y el simulador con esta parte. Capturas a 320 y 430 con letra al 100 y al 200 %, con dibujos inventados.
- **Revisión independiente:** un fallo grave y varios menores, corregidos: cancelar una búsqueda estropeaba la siguiente, un bloqueo borraba lo marcado, «Repartir» cortaba la silueta, cancelar mientras se juntaban objetos no cancelaba, y un trozo mínimo se daba por vacío.
- **Límites:** en el PC la búsqueda es de ejemplo; cómo recorta de verdad, la memoria (con recorte se abren a la vez la foto y su copia recortada) y la fluidez hay que verlas en el iPhone 13 Pro Max. Tocar un hueco del recorte elige el recorte. Pintar con el dedo no tiene alternativa con VoiceOver, salvo lo que busca el iPhone. Las prisas de cancelar justo mientras se juntan objetos no tienen prueba propia.
- **La segunda parte de M1**, llevar un recorte a otro proyecto, está arriba.

## 31-dic-2026 · Pedidos nuevos de Bruno, en los planes
- **AllEdit:** fotomontaje avanzado, lo primero de lo nuevo, y después vídeo profesional. En `docs/ALLEDIT_PLAN.md`, §5 y §6: qué hay, qué está a medias, qué falta y qué hay que investigar.
- **Device Tools:** archivos, aplicaciones y control; detrás, salud. En `docs/herramientas/device-tools-cobertura.md`. Va detrás del fotomontaje.

## 31-dic-2026 · Diseño como vídeo: transiciones entre páginas (D7, segunda entrega) (hecho en el PC; en el simulador, en parte)
- **Recorrido:** Diseño → Páginas → una página desde la 2 → «Cómo entra en el vídeo»: las 15 transiciones del editor de vídeo, hacia dónde y cuánto dura → «Ver la transición» → Exportar → «Vídeo». «Igual en todas» la pone en las demás.
- **Tiempo:** las dos páginas se ven a la vez, así que el vídeo dura menos; el panel dice cuánto. Si no cabe, se acorta y se avisa.
- **Cómo se hace:** cada página va pegada a su trozo de vídeo y se cruza con él. Los vídeos normales siguen igual.
- **Guardado:** sigue en la versión 8, que aún no ha salido en ninguna IPA. Se deshace, se duplica y se mueve con la página.
- **Pruebas en el PC:** 80 clases afectadas, bien. `DisenoTransicionesTest`, 6: una compara la vista previa punto a punto con la descripción de cada transición. Capturas a 320 y 430, con letra al 100 y al 200 %. Compila para iPhone y simulador.
- **Batería completa sobre `ae4d7b1`:** 284 clases y 3.864 pruebas descubiertas; 3.859 bien, 0 mal y 5 omitidas (una necesita Internet, otra archivos reales y tres solo sacan muestras).
- **Fallo intermitente sin causa conocida:** `DisenoVideoTest.exportarDesdeLaPantalla` falló una vez al exportar un PNG (no llegó a empezar) y pasó 11 veces después. Esa parte no ha cambiado en esta entrega.
- **Revisión independiente:** dos avisos graves, corregidos: el caso del simulador esperaba mal los fotogramas y la vista previa copiaba páginas enteras en cada fotograma. También se ha evitado volver a cargar las fotos al cambiar de página.
- **Simulador ([52963623344](https://github.com/Brunopina6/allthis-codigo/actions/runs/52963623344), sobre `a908f33`), en rojo por tiempo:** 1.086 comprobaciones bien, 0 mal y 8 sin probar. Del diseño como vídeo, todo bien: cada página en su fotograma, y Disolver, Empujar y Círculo coinciden en 2.159 de 2.160 puntos. Pero 31 s a 1080p tardaron 1.002 s, de 126 a 526 MB, y la prueba agotó su límite antes de medir la memoria en 4K. El primer intento lo canceló GitHub por falta de Macs.
- **Arreglo:** una página quieta se pinta una vez y sus demás fotogramas usan esa misma imagen. El caso largo pasa a la primera parte de la prueba. Compila para iOS.
- **Simulador repetido ([52988585763](https://github.com/Brunopina6/allthis-codigo/actions/runs/52988585763), sobre `3ddaa64`), en verde:** 1.086 bien, 0 mal y 8 sin probar (sonido a otra velocidad en la vista previa, que hay que oír en un iPhone). Los 31 s a 1080p tardan ahora 105 s en vez de 1.002, de 123 a 423 MB. En 4K, 1 s con dos vídeos, una foto y una forma encima llega a 1.692 MB: es la memoria del simulador, y hay que medirla en el iPhone 13 Pro Max. El primer intento lo canceló GitHub por falta de Macs. No incluye el fotomontaje.
- **Batería completa sobre el arreglo (`de339f5`):** 284 clases y 3.864 pruebas; 3.859 bien, 0 mal y las mismas 5 omitidas. Después solo cambian esta nota y los planes.
- **Límites:** sin sonido y las páginas quietas. En la vista previa el desenfoque se parece al del archivo, no es idéntico.
- **Pendiente:** simulador, e iPhone 13 Pro Max: fluidez de la vista previa, tiempo y memoria.

## 31-dic-2026 · Diseño como vídeo: páginas a MP4 (D7, primera entrega) (hecho en el PC; simulador, en la entrega siguiente)
- **Recorrido:** Diseño → Páginas → «Duración en el vídeo» (de 1 a 30 s por página; 5 si no se toca) → «Ver el vídeo» → Exportar → «Vídeo», a 720p o 1080p → Guardar en Fotos o compartir. Todas las páginas o solo la que se ve.
- **Cómo se hace:** con el motor de los demás vídeos. Debajo va un vídeo negro que crea la app una vez, y encima cada página dibujada como en la pantalla.
- **Guardado:** los diseños pasan a la versión 8 por la duración. Los anteriores se abren igual, con 5 s por página. Se deshace, se duplica y se copia con la página.
- **Pruebas en el PC:** 79 clases afectadas, bien. `DisenoLogosTest` falló primero porque esperaba la versión 7 y se ha repetido. `DisenoVideoTest`, 9. Capturas a 320 y 430, con letra al 100 y al 200 %. Compila para iPhone y simulador.
- **Caso nuevo para el simulador, sin ejecutar:** cuatro páginas (una transparente, de otra forma, y una con foto), en qué fotograma cambia cada una, y una página de 30 s a 1080p con su memoria.
- **Revisión independiente:** ningún aviso grave y dos medios, corregidos: una foto que no se lee se dice antes de empezar y con su página, y «Ver el vídeo» enseña las mismas páginas que salen.
- **Límites:** sin sonido, con corte seco y las páginas quietas. La forma es la de la primera; las que tienen otra llevan negro alrededor. Sin 4K hasta medirlo. No es equivalente a Canva.
- **Pendiente:** simulador, e iPhone 13 Pro Max: tiempo y memoria con fotos grandes.

## 31-dic-2026 · iPhone simulado, en verde: ecualizador, transiciones, efectos, animaciones, y Diseño y foto
- Ejecución [52925853828](https://github.com/Brunopina6/allthis-codigo/actions/runs/52925853828) sobre `c4ef6ae`, coste cero. Las pruebas de Ubuntu, bien.
- **1.057 comprobaciones bien, ninguna mal y 8 sin probar** (el sonido de la vista previa a otra velocidad: ahí no se puede leer, hay que oírlo en un iPhone).
- **La exportación con ecualizador ya no se para:** mono seguido de estéreo, seis veces seguidas, acaba siempre y suenan los dos. Lo que se hace si iOS no contesta (cancelar o rendirse) no se ha llegado a ejecutar, porque no se ha vuelto a parar.
- **Probado en iOS por primera vez:** ecualizador en lo de encima; transiciones, efectos y los dos juntos; animaciones y movimiento por puntos; en una foto, mezclas, código QR (sus 37 × 37 cuadros, iguales) y raya a mano.
- **Memoria al exportar en 4K:** de 979 MB (vídeo solo) a 1.722 MB (dos vídeos, una foto y una forma encima); con efectos y transición, 1.688 MB. En fotos, 283 MB con 12 MP y 801 MB con 49 MP. Orienta; no dice si cabe en un iPhone.
- **Lento en 4K:** dos segundos de vídeo con efectos tardan 156 s en el simulador, que no usa la gráfica de un iPhone. Hay que medirlo en el de verdad.
- **La prueba de vídeo va ahora en dos partes,** con los mismos casos: tardó 1.565 s de los 1.680 que tenía. La parte de Kotlin compila; la de Swift y las dos pruebas se verán en la próxima ejecución.
- **Pendiente:** iPhone 13 Pro Max.

## 31-dic-2026 · Batería entera sobre `e573f2e`, con Diseño y foto (F4), antes del iPhone simulado
- 282 clases descubiertas y ejecutadas; 3.849 pruebas: 3.844 bien, ninguna mal, 5 omitidas.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Después solo cambia esta nota. Sin IPA ni versión publicada; iPhone 13 Pro Max, pendiente.

## 31-dic-2026 · Diseño y foto: mezclas, código QR, dibujo a mano y estilo por palabra (F4, segunda parte) (hecho en el PC, sin ejecutar en iOS)
- **Mezclas:** ocho maneras de mezclar una capa con lo de debajo, en diseños y fotos. Sobre la parte transparente de una foto no se mezcla con nada.
- **Código QR:** Añadir → «Código QR», con un texto, un enlace o una wifi. Se crea sin internet y avisa si los colores o el tamaño pueden dar problemas.
- **Dibujo a mano:** Añadir → «Dibujar», con rotulador o subrayador. Deshacer y rehacer van trazo a trazo; al acabar, el dibujo es una capa más.
- **Estilo por palabra:** color, negrita, cursiva, subrayado y resaltado en parte de un texto.
- **Guardado:** sin versión nueva. Siguen la 7, la 5 y la 16, que aún no han ido en ninguna IPA.
- **Pruebas en el PC:** las 78 clases afectadas, bien; `DisenoTrazoTest`, 29. Tres fallaban y se han repetido: dos por la prueba (bajar hasta las formas y buscar la raya en su sitio) y una por declarar que Diseño usa el código QR de Herramientas. Capturas a 320 y 430 y letra al 100 y al 200 %. Compila para iPhone y simulador. Hay un caso nuevo de mezclas, QR y raya para el simulador.
- **QR leído de verdad:** otro lector (ZXing, en el PC) ha leído igual las cuatro imágenes: enlace, texto con emojis, wifi con signos raros y 300 letras. Falta probarlo con la cámara de un móvil.
- **Revisión independiente:** 16 avisos leyendo el código, cuatro de ellos graves: partir un emoji al dar estilo, trazos cortados por el borde de su caja, mezclas que contaban con la cuadrícula de lo transparente y correos convertidos en enlaces. 14 corregidos; los otros dos quedan abajo o en «Guardado».
- **Límites:** en vídeo no hay mezclas para estas capas ni dibujo a mano. Con dibujos enormes, Deshacer guarda menos pasos. No es equivalente a Canva.
- **Pendiente:** simulador e iPhone 13 Pro Max.

## 31-dic-2026 · iPhone simulado con ecualizador, transiciones y Device Tools: en rojo; la exportación se quedaba parada
- Ejecución [52902505402](https://github.com/Brunopina6/allthis-codigo/actions/runs/52902505402) sobre `8116255`, coste cero. Las pruebas de Ubuntu, bien.
- **837 comprobaciones bien, ninguna mal y 8 sin probar** (el sonido de la vista previa a otra velocidad). El resto de pruebas de pantalla pasan, pero la de vídeo no llegó al final.
- **Fallo real:** al exportar con ecualizador un trozo en mono seguido de otro en estéreo, iOS dejó de entregar el sonido y la app se quedó esperando. La misma exportación sin ecualizador acabó.
- **Arreglo, sin ejecutar aún en iOS:** cada tipo de sonido va en su propia pista. Además, el sonido se pide aparte: si iOS no contesta, se puede cancelar, y a los dos minutos se para y lo dice.
- **Sin probar por el corte:** ecualizador en lo de encima, transiciones, efectos, animaciones y la exportación sin sitio y en 4K.
- **Memoria al exportar fotos, en el simulador:** 277 MB con 12 MP y 800 MB con 49 MP. Orienta; no dice si cabe en un iPhone.

## 31-dic-2026 · Diseño: logos editables, texto en curva y más plantillas (F4, primera parte) (hecho en el PC, sin ejecutar en iOS)
- **Recorrido del logo:** AllEdit → «Más» → «Crear un logo» (o desde Diseño o Plantillas) → nombre, lema, icono y colores → tocar un modelo → editor normal, con cada pieza suelta → PNG, o «Guardar como logo en Mi estilo».
- **Texto en curva:** mando «Curva» en cualquier texto de un diseño, una foto o un vídeo. Se guarda, se deshace en un paso por gesto y se exporta igual que se ve.
- **Plantillas:** 78 (eran 54): 12 logos, 4 postales, 4 invitaciones y 4 carteles más.
- **Guardado:** los diseños pasan a la versión 7; las fotos a la 5 y los vídeos a la 16, solo si llevan texto en curva. Lo anterior se abre igual.
- **Pruebas en el PC:** las 77 clases afectadas, bien; `DisenoLogosTest`, 17. Cuatro pruebas esperaban la versión 6 del formato de diseño y ahora esperan la 7. Capturas a 320 y 430 y letra al 100 y al 200 %. Compila para iPhone y simulador.
- **Revisión independiente:** ocho avisos leyendo el código, los ocho corregidos. Los dos importantes: «Recto» no devolvía el texto a su sitio, y en vídeo se ofrecían animaciones por letras que en curva no hacían nada.
- **Límites:** en curva, una sola línea y hasta 120 letras; en vídeo se mueve entero, no letra a letra. Sin fondo, un logo oscuro no se verá sobre algo oscuro. No comprueba si una marca está registrada.
- **Sin medir en iPhone:** lo que cuesta dibujarla en marcha. En el PC, el caso extremo (120 letras con contorno y sombra) tarda unos 43 ms por fotograma: con textos así, un vídeo podría ir a saltos en la vista previa.
- **Pendiente:** batería entera, simulador e iPhone 13 Pro Max. Quedan mezclas entre capas de foto, dibujo a mano, código QR y estilo por palabra. No es equivalente a Canva.

## 31-dic-2026 · Batería entera sobre `66a4517`, con el ecualizador y Device Tools, antes del iPhone simulado
- 280 clases descubiertas y ejecutadas; 3.802 pruebas: 3.794 bien, **3 mal**, 5 omitidas.
- **Las tres malas son el mismo fallo real** (`MedidaMenusTest`, en tres medidas): la pantalla nueva de Device Tools no tenía encabezado, y VoiceOver no podía saltar a su título. Ahora lo llevan la entrada y el nombre del equipo conectado. A la vista no cambia nada.
- Después del arreglo pasan `MedidaMenusTest` (6) y las 11 clases que tocan Device Tools; una comprueba ya el encabezado conectado, que la batería no miraba. **La batería entera no se ha repetido:** solo cambian esa marca, su prueba y esta nota.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Sin IPA ni versión publicada; iPhone 13 Pro Max y TV de Bruno, pendientes.

## 31-dic-2026 · Vídeo: ecualizador (4j, tercera y última parte) (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** «Ecualizador» en un trozo, en un vídeo de encima o en un audio → uno ya hecho (Voz clara, Más graves, Más agudos, Menos retumbe, Suave, Teléfono) o cinco bandas a mano, de −12 a +12 dB. Se guarda, se deshace en un paso por gesto y se exporta.
- **Guardado:** versión 15 solo si se usa.
- **Pruebas en el PC:** las 66 clases afectadas, bien; `EcualizadorTest`, 16, con capturas a 320 y 430 y letra al 100 y al 200 %. Después de corregir el volumen y el color de abajo se han repetido solo las siete que lo tocan, también bien. Compila para iPhone y simulador.
- **Caso «ecualizador» para el simulador:** trozos seguidos con tono distinto, al doble de velocidad, dividido, en mono y a 44.100 muestras, en un audio y en un vídeo de encima.
- **Revisión independiente:** siete avisos leyendo el código, todos atendidos. El que más se oía: al dividir un trozo o un audio, el filtro volvía a empezar y dejaba un chasquido en el corte. Ahora sigue; y donde el tono cambia, pasa de uno a otro en una centésima de segundo. Además, si iOS no puede ponerlo o no entrega el sonido, se dice y no se da por buena la exportación.
- **Cambio que toca lo anterior:** un audio dividido y sin mover va ahora en una sola pista, lleve o no ecualizador.
- **Límites:** si al subir una banda no cabe, los picos se aprietan, aunque el audio esté bajo de volumen. Sin medir en iOS: lo que cuesta mientras suena y si hay microcortes al mover el mando reproduciendo. iPhone 13 Pro Max, pendiente.

## 31-dic-2026 · iPhone simulado con croma, sonido separado y puntos de volumen: en rojo, con las causas encontradas
- Ejecución [52878541568](https://github.com/Brunopina6/allthis-codigo/actions/runs/52878541568) sobre `5196931`, coste cero. GitHub no tuvo máquina la primera vez y se repitió ese trabajo. Las pruebas de Ubuntu, bien.
- **1.020 comprobaciones bien, 5 mal y 6 sin probar** (el sonido a otra velocidad en la vista previa: ahí no se puede leer, hay que oírlo en un iPhone). 11 de las 12 pruebas pasan.
- **Bien:** croma en vista previa y exportado, sonido separado y movido, puntos de volumen al exportar, Latido y Temblor.
- **Fallo real (2 de las 5):** lo que empieza a mitad del vídeo callado, o subiendo poco a poco, sonaba unos 10 ms a todo volumen, como un clic. iOS aplica el volumen un poco tarde. Ahora la pista lleva ese volumen desde antes.
- **Color tocado en el croma (2):** el vídeo de prueba no decía sus colores, y los del iPhone sí. Ahora se prueba con uno que los dice, y la imagen se pasa siempre a los colores de la pantalla. En un vídeo sin esa etiqueta, el color elegido puede salir algo distinto.
- **De la prueba (1):** juzgaba el sonido a otra velocidad en la vista previa. Pasa a «sin probar».
- **Memoria al exportar en 4K, en el simulador:** hasta 1.721 MB. Orienta; no dice si cabe en un iPhone.
- **Pendiente:** repetir en el simulador con los arreglos. iPhone 13 Pro Max, pendiente.

## 31-dic-2026 · Device Tools: pantalla nueva con el diseño aprobado (hecho en el PC, sin ejecutar en iOS ni con un TV real)
- **Recorrido:** elegir o buscar el TV → Estado, Mando y Herramientas. En Mando: cruceta redonda, touchpad o ratón; ruleta de volumen con −, + y Silenciar; reproducción, dictado, teclado y aplicaciones.
- **Al pulsar:** una vibración breve por toque. La cruceta y el OK se hunden mientras el dedo sigue puesto; los demás se oscurecen. Respeta «Respuesta háptica», «Animaciones» y «Reducir movimiento».
- **Fondo:** azul y naranja, atardecer o blanco, en los Ajustes de Device Tools. El tema de AllThis no cambia.
- **Estado:** solo lo medido, con su hora. Va por otra conexión, para que el mando no espere; lo que el TV no deja leer se dice.
- **Pruebas en el PC:** las 18 clases afectadas, 284 pruebas, bien; de ellas `DeviceToolsPantallaTest`, 13. Capturas de los tres fondos, con tema claro y oscuro, a 320 y 430; las pantallas principales, también con letra al 200 %. Compila para iPhone y simulador.
- **Fallos vistos al probar, ya corregidos:** con más de un TV guardado, la entrada se cerraba al ordenarlos; al soltar vibraba otra vez y el hundimiento volvía demasiado pronto; un TV conectado salía también como «Sin comprobar»; y con letra grande se partían los nombres de los fondos.
- **Revisión independiente:** once avisos leyendo el código, diez corregidos. El que queda viene de antes: dos órdenes enviadas en el mismo instante podrían no ir en fila.
- **Límites:** el nivel de volumen no se puede leer; el asistente de voz del TV no se abre desde aquí; el historial solo guarda lo desactivado y activado; la búsqueda mira la Wi-Fi, no la red del punto de acceso del iPhone.
- **Compilación:** el compilador de Kotlin se quedaba sin sitio con 2 GB; ahora tiene 3.
- **Pendiente:** batería entera, iPhone 13 Pro Max y el TV de Bruno. Sin IPA.

## 31-dic-2026 · Batería entera sobre `9ec2123`, con el sonido, antes del iPhone simulado
- 278 clases descubiertas y ejecutadas; 3.773 pruebas: 3.766 bien, **2 mal**, 5 omitidas.
- **`recorridoCompleto`:** pasó del minuto que Compose da por defecto; con el equipo libre ya tarda más o menos eso. Ahora tiene cuatro minutos y las mismas comprobaciones.
- **`laHojaSaleDeFrente`:** no pudo mover un archivo recién escrito, y había sitio de sobra. Lo más probable, sin demostrar, es que Windows lo tuviera cogido en ese momento. En el PC, mover un archivo ahora reintenta, como ya hacía borrar. En el iPhone no cambia nada.
- Repetidas después de los dos arreglos, sus dos clases pasan (3 y 15 pruebas). **La batería entera no se ha repetido:** solo cambian esa prueba, el mover del PC y esta nota.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Sin IPA ni versión publicada; iPhone 13 Pro Max, pendiente.

## 31-dic-2026 · Vídeo: puntos de volumen (4j, segunda parte) (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** «Puntos de volumen» en un trozo, en un vídeo de encima o en un audio → llevar el vídeo a un momento → mover «Volumen aquí». Entre dos puntos, el volumen va solo. En los audios se ve la línea en su barra. Se guarda, se deshace en un paso y se exporta.
- **Guardado:** versión 14 solo si se usan. Cada punto va con el sonido: al recortar, dividir, separar o cambiar la velocidad sigue en lo que sonaba ahí.
- **Pruebas en el PC:** `PuntosVolumenTest`, 14 bien, con capturas a 320 y 430 y letra al 100 y al 200 %.
- **Caso «puntos de volumen» para el simulador:** en un trozo, al doble de velocidad con un fundido a la vez, en un audio, en un vídeo de encima y sin nada más que cambie el volumen.
- **Revisión independiente:** nueve avisos. Corregidos siete: un punto en lo recortado no se podía quitar; en una transición se cambiaba el trozo que no era; una voz callada con puntos bajaba igual la música; los puntos recortados ocupaban sitio; el volumen no era exacto al coincidir con «bajar al hablar»; un vídeo de encima podía ir un fotograma corrido; y VoiceOver leía solo números. Dos se quedan como están, igual que los fundidos: el vídeo separado conserva sus puntos, y cambiar un archivo perdido los mantiene si llega al mismo momento.
- **Límites:** hasta 40 puntos en cada sonido; un audio que se repite no los lleva; cambiar el audio por otro los quita; en los trozos y en los vídeos de encima no se dibuja la línea. iPhone 13 Pro Max, pendiente.

## 31-dic-2026 · Vídeo: separar el sonido y usar el de otro vídeo (4j, primera parte) (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** «Editar» → «Separar sonido», o lo mismo en un vídeo de encima; y «Audio» → «Sonido de un vídeo». Se puede cancelar y seguir montando mientras tanto. Se guarda, se deshace y se exporta.
- **Guardado:** sin cambios en el formato; sigue en la versión 13 como mucho.
- **Pruebas en el PC:** `SepararSonidoTest`, 10 bien; `SepararSonidoPantallaTest`, 7 bien, con capturas a 320 y 430 y letra al 100 y al 200 %.
- **Caso «sonido separado» para el simulador:** recortado, entrando tarde, al doble de velocidad, movido, con fundidos, transición y vídeo encima, y el sonido de otro vídeo en mono y por un solo lado.
- **Revisión independiente:** nueve avisos leyendo el código, los nueve atendidos. Dos cambiaban lo que se oye: alargar un trozo acelerado mientras se separaba perdía sonido sin decirlo, y los fundidos se corrían si el sonido entraba tarde o acababa antes que la imagen.
- **Límites:** el sonido separado no sigue al trozo; tiempo y memoria, sin medir. iPhone 13 Pro Max, pendiente.

## 31-dic-2026 · Croma en el iPhone simulado: la ejecución no llegó a empezar
- Ejecución [52857435960](https://github.com/Brunopina6/allthis-codigo/actions/runs/52857435960) sobre `3b72e46`, coste cero: en rojo antes del simulador. El compilador se quedó sin memoria en Ubuntu, con un límite de 2 GB. No es un fallo de la app, pero el croma sigue sin comprobarse en iOS.
- El límite sube a 5 GB solo en ese paso. Se repite con el bloque del sonido.

## 30-dic-2026 · Batería entera sobre `c2c9c72`, con el croma, antes del iPhone simulado
- 275 clases descubiertas y ejecutadas; 3.742 pruebas: 3.737 bien, 0 mal, 5 omitidas.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Después de la batería solo cambia esta nota. Sin IPA ni versión publicada; iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Vídeo: quitar un color, o croma (4i) (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** «Encima» → un vídeo de encima → «Quitar color» → «Quitar el fondo», o tocar otro color → tres mandos para afinar. Se guarda, se deshace y se exporta.
- **Guardado:** versión 13 solo si se quita algún color.
- **Pruebas en el PC:** `QuitarColorTest`, 11 bien. Las 65 clases de vídeo, foto, diseño y AllEdit, bien. Capturas a 320 y 430, con letra al 100 y al 200 %.
- **Caso «quitar un color» para el simulador:** derecho, girado, con marco, un gris y con más brillo; y que el color tocado en la imagen sea el que se grabó. Con un motor de mentira nota si no se quita, si se quita de más, si falta el marco o si el color llega convertido dos veces.
- **Revisión independiente:** ocho avisos leyendo el código, ninguno grave, los ocho atendidos. Al subir «Cuánto quita» la ropa blanca, gris o negra se transparentaba; una pared crema recién tocada se llevaba la piel; abierto mientras se reproduce, el panel no encontraba el fondo; al arrastrar la línea de tiempo se acumulaban lecturas; y dos casos de prueba pasaban sin mirar lo importante. La unión del marco en las esquinas se ha cambiado y el color tocado tiene su caso, pero las dos cosas solo se ven en iOS.
- **Límites:** solo vídeos de encima; una pared marrón claro no se separa de la piel; memoria y tiempo, sin medir. iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Movimiento por puntos en el iPhone simulado: bien; un caso en rojo, por la prueba
- Ejecución [52833121970](https://github.com/Brunopina6/allthis-codigo/actions/runs/52833121970) sobre `530823e`, coste cero. Sin IPA ni versión publicada.
- **Bien:** las cinco maneras de ir de un punto a otro (98 a 100 %), «Mosaico», «Colores separados» y «música más baja», que en la anterior tuvo un fotograma corrido y no se ha repetido; su causa sigue sin saberse.
- **«Latido», mal por la prueba:** coincidía el 36 % de 30 puntos. Mueve la imagen dos píxeles como mucho, y ahí iOS mezcla los píxeles vecinos. Imitándolo en el PC salen los mismos números. Ahora la cuenta mezcla igual y el latido cae dentro de su trozo: 105 puntos, 100 % en el PC. La app no cambia. Falta repetirlo en el simulador.
- **Sin probar:** el sonido de la vista previa a otra velocidad, seis casos.
- **Memoria máxima al exportar 4K en el simulador:** un vídeo, 940 MB; dos trozos, 1.152; con efectos, 1.525; con transición, 1.606; efectos y transición, 1.634; con dos vídeos, una foto y una forma encima, 1.682. No dice cómo irá en el iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Batería entera sobre `b642555`, con movimiento por puntos, antes del iPhone simulado
- 274 clases descubiertas y ejecutadas; 3.731 pruebas: 3.726 bien, 0 mal, 5 omitidas.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Después de la batería solo cambia esta nota. Sin IPA ni versión publicada; iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Vídeo: movimiento por puntos en textos y capas (5b) (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** capa → «Animación» → «Puntos» → «Poner punto» → otro momento → arrastrar la capa o usar los mandos → «Ver». Sitio, tamaño, giro y opacidad, con cinco maneras de ir de un punto a otro. Se guarda, se deshace y se exporta.
- **Guardado:** versión 12 solo si hay puntos.
- **Pruebas en el PC:** `PuntosClaveTest`, 18 bien. Las 65 clases de vídeo, foto, diseño y AllEdit, bien. Quitando a propósito los arreglos del arrastre, del conjunto y de coger la capa donde se ve, fallan sus tres pruebas.
- **Revisión independiente:** ocho avisos leyendo el código, los ocho corregidos. El serio: al arrastrar solo contaba el primer movimiento del dedo. Los otros: puntos a los que su botón no llegaba; «Todo el vídeo» y juntar capas movían o perdían el camino; parte de un conjunto se dibujaba movida dos veces; el tamaño al colocar no era el del archivo; y un archivo estropeado podía romper la cuenta. El de los dientes al reducir una capa muy ampliada solo se ve en iOS: cambiado, sin comprobar.
- **Aparte:** una capa movida por sus puntos se veía en un sitio y se tocaba en otro. Ahora se coge donde se ve.
- **Pestañas:** al tocar una con el dedo podía quedarse sin su fondo de elegida. Corregido en `pressable`, que usan los botones de toda la app; prueba fija `PestanaTocadaTest`. No se sabe si pasaba en un iPhone.
- **iOS:** compila para iPhone y simulador, sin ejecutar allí. Batería entera, simulador e iPhone 13 Pro Max, pendientes.

## 30-dic-2026 · Efectos y animaciones en el iPhone simulado: casi todo bien, en rojo
- Ejecución [52791275812](https://github.com/Brunopina6/allthis-codigo/actions/runs/52791275812) sobre `ca1fc0c`, coste cero. Sin IPA ni versión publicada.
- **Bien:** «Píxeles» corregido (97 %), las demás transiciones, efecto con transición, animaciones y 21 de los 23 efectos.
- **«Mosaico» y «Colores separados», mal por la prueba:** miraba justo en el filo del dibujo. Contando en el PC píxeles enteros, como iOS, sale lo mismo (0 % de 72 y 50 % de 48). Ahora mira el centro del píxel y «Mosaico» va con una fuerza que no cae en el filo. Mismos umbrales; la app no cambia. Falta repetirlo en el simulador.
- **Abierto:** «música más baja», vista previa: 89 fotogramas de 90 y uno corrido (1.533 ms). Bien en las dos ejecuciones anteriores; causa desconocida.
- **Sin probar:** el sonido de la vista previa a otra velocidad, seis casos.
- **Memoria máxima al exportar 4K en el simulador:** un vídeo, 934 MB; dos trozos, 1.114; con efectos, 1.537; con transición, 1.604; con dos vídeos, una foto y una forma encima, 1.636. Entre 122 y 182 s para 1 a 2 s de vídeo en los tres últimos. No dice cómo irá en el iPhone 13 Pro Max, pendiente.
- **En el PC, tras el arreglo:** `CasosDeVideoTest` 4, `EfectosVideoTest` 12, `TransicionesTest` 18 y `AnimacionesTest` 16, bien. Compila para iPhone y simulador. Batería entera, sin repetir.

## 30-dic-2026 · Batería entera sobre `f53a063`, con efectos y animaciones, antes del iPhone simulado
- 272 clases descubiertas y ejecutadas; 3.711 pruebas: 3.706 bien, 0 mal, 5 omitidas.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Después de la batería solo cambian esta nota y el plan de Device Tools. Sin IPA ni versión publicada; iPhone 13 Pro Max, pendiente.
- **Device Tools:** auditoría y plan en `docs/herramientas/device-tools-cobertura.md`. La pantalla nueva es solo una muestra: no se aplica hasta que Bruno la apruebe.

## 30-dic-2026 · Vídeo: animaciones de textos y capas (5a) (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** capa → «Animación» → Entrada, Continua o Salida → duración o ritmo → «Ver» → «Igual en todo». Dieciséis para entrar y salir y siete continuas. Se guarda, se deshace y se exporta.
- **Guardado:** versión 11 solo si hay alguna animación.
- **Pruebas en el PC:** `AnimacionesTest`, 16 bien. Las 65 clases de vídeo, foto, diseño y AllEdit, bien; una se repitió tras ajustar una exigencia de la propia prueba. Capturas a 320 y 430, con letra al 100 y al 200 %, y una lámina con todas en seis momentos.
- **Caso «animaciones» para el simulador:** compara el archivo con lo que dibuja la pantalla. Con un motor de mentira nota si faltan, si giran al revés o si se pierde media parte de las letras.
- **Revisión independiente:** cinco avisos leyendo el código, los cinco corregidos. El serio: con «Cortina» y «Ola» juntas, el archivo salía con la mitad de las letras. Los otros: al cambiar el formato, lo que entra de lado aparecía a media imagen; la vista previa repetía trabajo por cada letra; agrupar podía borrar la animación; y el tope de memoria no contaba el tramo siguiente. El de la vista previa y el de la memoria no están medidos en un iPhone.
- **iOS:** compila para iPhone y simulador, sin ejecutar allí. El código de Swift no se compila en Windows. iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Transiciones en el iPhone simulado: 14 bien y una mal, corregida
- Ejecución [52752996704](https://github.com/Brunopina6/allthis-codigo/actions/runs/52752996704) sobre `bb05144`, coste cero. Acaba en rojo. Sin IPA ni versión publicada.
- **«Píxeles», mal:** los cuadros salían corridos media casilla respecto a la pantalla (coincidía el 47 %). Repetido en el PC con ese desplazamiento da justo el 47 %. Corregido, también en el efecto «Mosaico», y con prueba fija. Falta verlo en el simulador.
- **Las otras catorce,** en todas sus direcciones, y el cruce del sonido: bien en vista previa y en archivo.
- **Sin acabar:** se quedó sin tiempo midiendo memoria. 4K solo: 932 MB en el simulador. 4K con dos vídeos encima, sin medir esta vez. El tiempo ya está ampliado.

## 30-dic-2026 · Vídeo: 23 efectos, grano y bordes oscuros (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** «Efectos» → elegir → intensidad, ritmo, otra disposición → «Igual en todos». Al elegir uno que se mueve, se reproduce su trozo y se para solo. Se guarda, se deshace y se exporta.
- **Guardado:** versión 10 solo si hay algún efecto.
- **Pruebas en el PC:** `EfectosVideoTest`, 12 bien; las de vídeo, transiciones y efectos de foto, también. Capturas a 320 y 430, con letra al 100 y al 200 %, y una lámina con todos en cuatro momentos.
- **Caso «efectos» para el simulador:** compara la imagen con la que debería salir en los 23. Con un motor de mentira nota si faltan los doce más visibles; los de puntos finos (nieve, lluvia, destellos) cambian pocos puntos y ahí la prueba es más floja.
- **Revisión independiente:** ocho fallos leyendo el código y varias dudas. Corregidos los ocho. El más serio: «Película vieja» hacía parpadear toda la imagen más de tres veces por segundo, lo que puede hacer daño a personas con epilepsia fotosensible. Ahora hay una prueba que mide el parpadeo de todos los que se mueven. También: al probar efectos al final del vídeo, la reproducción volvía al primer trozo y el cambio siguiente caía en él.
- **iOS:** compila para iPhone y simulador, sin ejecutar allí. iPhone 13 Pro Max, pendiente, también cuánto cuesta cada efecto.

## 30-dic-2026 · Batería entera sobre `b58f254`, con las transiciones, antes del iPhone simulado
- 270 clases descubiertas y ejecutadas; 3.683 pruebas: 3.678 bien, 0 mal, 5 omitidas.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Después de la batería solo cambia esta nota. Sin IPA ni versión publicada; iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Vídeo: transiciones (4h) (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** botón en cada corte, o Editar → «Transición». Quince, con muestra, dirección y duración; «Ver», «Igual en todos», deshacer y exportar. Los dos trozos coinciden, así que el vídeo se acorta y se dice cuánto queda. El sonido se cruza.
- **Guardado:** versión 9 solo si hay alguna transición.
- **Pruebas en el PC:** `TransicionesTest`, 18 bien, y las de vídeo y subtítulos afectadas. Capturas a 320 y 430, con letra al 100 y al 200 %.
- **Caso «transiciones» para el simulador:** compara la imagen con la que debería salir en las quince y mide el sonido. Con un motor de mentira nota si falta la transición en cada una de las quince, si va al revés o si el sonido no se cruza.
- **Revisión independiente:** diez avisos leyendo el código. Corregidos los diez, el último a petición de Codex: la marca saltaba a otro trozo al moverlo; dividir junto a una transición cambiaba la duración sin decirlo; un subtítulo podía desaparecer; no se podía tocar un trozo corto; «Ver» podía no pararse tras deshacer; el blanco del Destello salía gris, según la documentación de Apple; las miniaturas se hacían en el hilo de la pantalla; el trozo se corría bajo el dedo al recortarlo; y la vista sin el pintor propio. Los tres primeros y el del trozo corto tienen prueba; los demás, no.
- **Pedido por Codex antes de subir:** un trozo que pasa al primer puesto ya no pierde su transición. No se aplica mientras sea el primero y vuelve al moverlo o deshacer, también tras cerrar y abrir. Con prueba de ese recorrido.
- **iOS:** compila para iPhone y simulador, sin ejecutar allí. iPhone 13 Pro Max, pendiente. Cuántos vídeos lee a la vez con dos encima (serían cuatro), sin medir.

## 30-dic-2026 · Subtítulos en el iPhone simulado: bien
- Ejecución [52733052012](https://github.com/Brunopina6/allthis-codigo/actions/runs/52733052012) sobre `decefbc`, coste cero. Sin IPA ni versión publicada.
- 783 comprobaciones bien, 0 fallos y las 6 «SIN PROBAR» de siempre (el sonido de la vista previa a otra velocidad).
- Caso «subtítulos», en el archivo exportado: se ven en 45 de 45 fotogramas de su rato y nada fuera; imagen y sonido de cada trozo, en su sitio.
- Memoria al exportar fotos en el simulador: hasta 325 MB con 12 MP y 801 MB con 49 MP. No sirve como medida de un iPhone. iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Batería entera sobre `51cadfe`, con los subtítulos, antes del iPhone simulado
- 269 clases descubiertas y ejecutadas; 3.665 pruebas: 3.660 bien, 0 mal, 5 omitidas.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Después de la batería solo cambia esta nota. Sin IPA ni versión publicada; iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Subtítulos, paso 4: la pantalla (hecho en el PC, sin ejecutar en iOS)
- **Recorrido:** AllEdit, vídeo, «Subtítulos». Escribir donde va el vídeo, volver a oír ese trozo y pasar al siguiente; mover y recortar con el dedo o con mandos; lista para corregir, dividir, juntar y quitar; tamaño, sitio, fondo, negrita y color, iguales para todos.
- **Archivos:** abre SRT y WebVTT y dice lo que no ha entrado; si ya hay subtítulos, pregunta antes de cambiarlos. Saca SRT, VTT y TXT. El archivo elegido no se toca.
- **Límites:** 1.000 por vídeo, uno a la vez y 500 letras cada uno. No son automáticos: hay que escribirlos o abrirlos.
- **Pruebas en el PC:** antes de la revisión, 265 de vídeo y subtítulos en 19 clases, todas bien. Después, las afectadas otra vez, con tres pruebas más. Capturas a 320, 430 y en horizontal, y con letra al 200 %; miradas las de 320, las de 430 al 200 % y alguna de las otras.
- **Revisión independiente:** nueve fallos encontrados leyendo el código, los nueve corregidos. Los de datos: un tiempo mal escrito en un SRT se pegaba al subtítulo de antes; uno justo antes del corte de un trozo lento se perdía; al dividir, uno escondido por un recorte se quedaba en el lado que no era; al cambiar la velocidad, duraba mal el que pasaba al trozo siguiente. Los de pantalla: pasar al siguiente mientras sonaba, un bloqueo con Archivos abierto, qué queda elegido al deshacer (dos casos) y oír uno en el último fotograma. Con pruebas nuevas para los de datos y para los dos primeros de pantalla; en los tres últimos no hay prueba propia.
- **Primera batería, sobre `8cc32a8`:** 269 clases, 3.665 pruebas: 3.659 bien, 1 mal y 5 omitidas. La mala, `ArquitecturaTest`: los subtítulos usaban de Finanzas la lectura de textos antiguos. Ese código pasa tal cual a `TextBytes`, en la base, y lo usan los dos.
- **iOS:** compila para iPhone y simulador. Caso «subtítulos» añadido a la prueba del simulador, sin ejecutar allí. iPhone 13 Pro Max, pendiente.

## 30-dic-2026 · Subtítulos, paso 3: se ven y salen en el vídeo (solo en el PC; aún sin pantalla)
- Con fondo, con borde o sin nada; arriba, en medio o abajo. Van encima de todo lo demás y uno muy largo se encoge hasta caber.
- La vista previa y el archivo usan el mismo dibujo. Si no se pueden dibujar, la exportación falla y lo dice: nunca sale un vídeo sin ellos.
- `SubtitulosDibujoTest` 7 bien, en horizontal, vertical y cuadrado; preparar 1.000 tarda 0,4 s en este PC (una medida). El motor de la prueba es de mentira: el archivo real falta por ver en iOS.
- Sin compilar aún para iPhone y sin batería.

## 30-dic-2026 · Subtítulos, paso 2: en el montaje y en el proyecto (solo en el PC; aún sin pantalla)
- Poner, corregir, mover, recortar, dividir, juntar y quitar, sin que uno pise a otro. Siguen a su imagen al cortar, mover, dividir o acelerar el vídeo.
- Un proyecto con subtítulos pasa a la versión 8: una AllThis anterior no lo abre y no lo toca. Sin subtítulos se guarda igual que antes.
- Tope: 1.000 por vídeo (el paso 1 decía 2.000). Con muchos, el archivo guarda menos pasos de «deshacer» (con 1.000, los 10 más cercanos); el de ahora está siempre.
- `VideoSubtitulosTest` 8 bien, y también las demás de vídeo que tocan el montaje. Sin compilar aún para iPhone y sin batería.

## 30-dic-2026 · Subtítulos, paso 1: archivos SRT, WebVTT y TXT (solo en el PC; aún sin pantalla)
- `Subtitles` lee y escribe los tres formatos con código propio. Entiende archivos antiguos en Windows-1252, sin números, sin líneas vacías o con ellas dentro.
- Los que se pisan se acortan o se juntan, y se cuenta lo que no entra tal cual: mal escritos, demasiado largos (500 letras) o más de 2.000.
- Se pierde a propósito: colores, posición y nombre de quien habla.
- `SubtitulosTest`: 7 bien. Sin compilar aún para iPhone y sin batería: irán con el bloque entero. No va en la IPA 0.22.0 (25).

## 30-dic-2026 · IPA 0.22.0 (25) lista para probar en el iPhone; Inicio y AllEdit, vistos en iOS simulado
- Ejecución [52637011328](https://github.com/Brunopina6/allthis-codigo/actions/runs/52637011328) sobre `617ab09`. Hicieron falta tres intentos: en el primero la máquina de la IPA no pudo descargar un complemento de Gradle, y en los dos primeros no hubo Mac arm64 libre para el simulador. El código no cambió entre ellos.
- **IPA:** sin firmar y sin publicar, SHA-256 `be334722c5b39112aa4a87f1462d9092457ed00ec9e0de0e956463cbe0b461a5`.
- **iPhone simulado (iOS 26):** las 12 pruebas pasan; 770 comprobaciones bien, 0 mal y 6 «SIN PROBAR» (el sonido de la vista previa a otra velocidad, que hay que oír en un iPhone).
- **Acabado:** Inicio en menta y en Perla naranja y AllEdit en carbón salen como en el PC, también con letra grande (un 150 %) y al volver de AllEdit. Capturas miradas una a una. La fluidez no se puede juzgar ahí.
- **Memoria al exportar en 4K:** con dos vídeos, una foto y una forma encima baja de 2.204 a 1.653 MB (un 25 % menos), en 52 s para un vídeo de prueba muy corto. Un vídeo solo: 878 MB (antes 930), en 13 s; ahí casi todo es del motor de Apple. Es una sola medida de cada.
- 1.653 MB sigue siendo mucho. Si en un iPhone no cabe, la exportación debería pararse y decirlo; en el simulador se ha comprobado con memoria agotada de mentira, sin archivo a medias.
- **Pendiente en el iPhone 13 Pro Max:** todo lo anterior.

## 30-dic-2026 · Batería entera sobre `d9265df`, antes de la IPA 0.22.0 (25)
- 265 clases descubiertas y ejecutadas; 3.628 pruebas: 3.623 bien, 0 mal, 5 omitidas.
- Omitidas y por qué: `redReal` (necesita Internet), `archivosReales` (necesita archivos reales) y tres que solo hacen capturas de muestra.
- Después de la batería solo cambia esta nota. Sin ejecutar aún en iOS.

## 29-dic-2026 · Memoria al exportar en 4K y prueba visual de Inicio y AllEdit (hecho en el PC, sin ejecutar en iOS)
- **Causa probable, sin medir todavía:** los objetos de iOS de cada fotograma (12 a 33 MB cada uno en 4K) siguen vivos hasta que Kotlin recoge, y Kotlin no sabe lo que pesan. Lo dice su documentación; que ahí estén los 2.204 MB lo dirá la próxima ejecución, que vuelve a medir lo mismo.
- `VideoWaste`: cuenta lo pintado y pide recoger cada 192 MB. Vale también para la vista previa.
- `VideoRoom`: con menos de 199 MB libres en 4K (150 en tamaños pequeños) se recoge y se espera hasta 2 s; si no basta, la exportación se para y lo dice. No quita capas ni cambia el tamaño. Si iOS no dice cuánta memoria queda, no se para nunca.
- No baja lo que gastan el lector y el codificador de Apple: un vídeo 4K solo, sin nada encima, llegó a 930 MB en el simulador y ahí no pinta AllThis.
- **Pruebas en el simulador, añadidas:** memoria agotada de mentira pasado el 40 % (se para, lo dice y no deja archivo a medias) y `FinishTests`: Inicio en menta y en Perla naranja, AllEdit en carbón, volver de AllEdit y letra grande, con capturas y el color del fondo. Los datos son ficticios y van en un archivo aparte.
- Con «[ios-ipa] » se ejecuta también el trabajo `pantalla`: la próxima IPA y la prueba visual salen de la misma ejecución. La IPA no espera a las pruebas: hay que mirar que `pantalla` esté en verde antes de instalarla.
- **PC:** `VideoCimientosTest` 11 y `AcabadoTest` 9, bien. Kotlin para iPhone y simulador compila. El Swift nuevo solo se compila en GitHub.
- **Pendiente en el iPhone 13 Pro Max:** memoria y tiempo de una exportación 4K de verdad, si la vista previa va igual de fluida recogiendo más a menudo, y el aspecto y la fluidez del acabado.

## 29-dic-2026 · Lo puesto encima del vídeo, bien en el iPhone simulado; el acabado solo se ha compilado
- Ejecución [52617150957](https://github.com/Brunopina6/allthis-codigo/actions/runs/52617150957) sobre `2136a02`, iOS simulado: las 7 pruebas pasan; 767 comprobaciones bien, 0 mal y 6 «SIN PROBAR» (el sonido de la vista previa a otra velocidad, que hay que oír en un iPhone).
- Comprobado por primera vez en iOS: foto encima, vídeo encima, y su mezcla y marco, en la vista previa y en el archivo.
- **El acabado no se ha visto en iOS.** Se compila y la app arranca, pero ninguna de esas pruebas abre el Inicio ni AllEdit. Falta una que los abra y los capture.
- Memoria al exportar en 4K en el simulador: hasta 930 MB con un vídeo solo y hasta 2.204 MB con dos vídeos, una foto y una forma encima. Es mucho: en un iPhone el sistema podría cerrar la app. No se sabe hasta medirlo en el 13 Pro Max.

## 29-dic-2026 · Batería entera sobre `05a587a`, antes de probar en el iPhone simulado
- 265 clases descubiertas y ejecutadas; 3.626 pruebas: 3.621 bien, 0 mal y 5 omitidas.
- Omitidas: `redReal` (usa internet), `archivosReales` (no hay archivos reales) y tres que solo hacen capturas (`capturas`, `capturasDePlantilla` y `capturasDeLetraYVarias`).
- La anterior, sobre `8e156a4`, dio 1 fallo: una prueba de documentos que se fiaba de que un archivo grande tardase en llegar. Ahora no depende del tiempo; 100 vueltas sin fallos.
- La ejecución 52570962925 (`85fabf0`) no llegó a probar nada en iOS: GitHub no dio máquina. Esta vale para lo de encima del vídeo y para el acabado.
- Este apunte es lo único que cambia después de esa batería.

## 29-dic-2026 · Acabado aprobado por Bruno (hecho en el PC, sin ver en iOS)
- Inicio en cristal menta (tema Esmeralda, solo en el iPhone; Android no cambia), tema nuevo «Perla naranja» y AllEdit entero en carbón con cristal, incluidos su inicio, diseño y plantillas. Son 16 temas: los 15 de antes, en su orden y con sus colores, y el nuevo. Sin parallax.
- En los demás temas que no son de cristal, tarjetas y barra pasan a cristal sobre una luz de su propio color. En los oscuros se bajó esa luz: con la primera versión el texto suave perdía contraste.
- Cápsula: se mide todo lo escrito, también el número con «días», y queda a 3 puntos de lo más alto de la ola. Con un nombre corto mide lo de siempre, 150. Con letra grande y sin sitio para el número, el icono va arriba y el texto debajo, entero.
- Letra al 200 %: enteros los nombres de «Seguir donde lo dejaste», el resumen del día, las notas y el saldo (a 320 perdía el «€» incluso al 100 %).
- Revisión aparte: cinco fallos corregidos. El acabado se rehacía en cada cambio y obligaba a redibujar toda la pantalla (también en cada fotograma del teclado); al entrar en AllEdit desde un atajo podía vaciarse lo que se estaba rellenando dentro de una tarjeta; la pantalla que se iba se veía un momento con los colores de la otra; los nombres de varias líneas perdían una esquina; y «Seguir donde lo dejaste» tenía filas demasiado bajas para el dedo.
- Coste de pintar el Inicio en el PC, sin gráfica: 29–32 ms, frente a 23–24 de los temas de cristal que ya había. Es orientativo, no dice cómo irá en el iPhone.
- Pruebas en Windows: `AcabadoTest` 9 (contraste, líquido, nombres, carbón solo en AllEdit, tarjetas y capturas) y las de Inicio, AllEdit, foto, vídeo y diseño de alrededor. Capturas revisadas a 320 y 430, al 100 y 200 %, y con los 16 temas. Kotlin compila para iPhone y simulador.
- Cambiaron cuatro pruebas que fijaban el aspecto anterior: el número de temas, el carbón solo dentro de los editores, el fondo sin nada de verde junto a la foto y el color de los accesos de AllEdit. La foto y el vídeo siguen sin teñirse.
- **Pendiente:** verlo en el iPhone 13 Pro Max, sobre todo si las sombras y el relieve van fluidos.

## 29-dic-2026 · Batería entera sobre `151a25f`, antes de probar lo puesto encima del vídeo en el iPhone simulado
- 264 clases descubiertas y ejecutadas; 3.617 pruebas: 3.612 bien, 0 mal y 5 omitidas.
- Omitidas: `redReal` (usa internet), `archivosReales` (no hay archivos reales) y tres que solo hacen capturas (`capturas`, `capturasDePlantilla` y `capturasDeLetraYVarias`).
- Este apunte es lo único que cambia después de esa batería.

## 29-dic-2026 · Foto: el trazo a medias se guarda antes de soltarse
- La batería sobre `c387ab0` dio 1 fallo en 3.617: `EditorSujetoTest.noCortaElTrazoQueSeEstaPintando`. No era lentitud: repetida 180 veces falló 3, y en 2 se perdía el trazo.
- Causa: al levantar el dedo se soltaba el trazo y después se guardaba. En la prueba, el dedo y la búsqueda del sujeto van en hilos distintos y la búsqueda se colaba en medio. En el iPhone los dos van en el hilo principal, así que ahí no se espera que ocurra; no se ha visto en ninguno.
- Arreglo: primero se guarda y luego se suelta. Alargando a propósito ese hueco, antes fallaba siempre y ahora no falla; otras 180 vueltas, 0 fallos.

## 29-dic-2026 · Caso «foto encima» para el iPhone simulado (hecho en el PC, sin ejecutar en iOS)
- Una foto que tapa todo el vídeo medio segundo después de empezar, y otra pequeña al final: tienen que salir en sus fotogramas, enteras, del derecho, en su sitio y con su luz, sin tocar lo demás.
- La prueba del simulador exige ahora también «foto encima», «vídeo encima» y «mezcla y marco». Además anota la memoria al exportar en 4K, sin nada encima y con dos vídeos 4K, una foto y una forma. Es un dato orientativo: no dice si cabe en un iPhone.
- `CasosDeVideoTest` 3 y `ArquitecturaTest` 3, bien; el caso nota una foto que llega tarde o del revés. Kotlin compila para iPhone y simulador; el Swift cambiado, sin compilar.

## 29-dic-2026 · Vídeo 4g, tercera parte: mezcla y marco de los vídeos encima (hecho en el PC, sin ver en iOS)
- «Encima» → un vídeo → «Mezcla»: normal, multiplicar, trama, superponer, luz suave, oscurecer, aclarar y diferencia, cada una con su explicación y con la opacidad al lado. → «Marco»: grosor, color y esquinas redondas. «Restablecer» devuelve el sitio y no toca la mezcla ni el marco.
- El marco va por dentro, así que no cambia lo que ocupa; con giro, gira con él. Se guarda con el proyecto. La vista previa y el archivo usan el mismo dibujo.
- Pruebas en Windows: `VideoEncimaTest` 28, `CasosDeVideoTest` 3 (detecta a propósito un motor sin mezcla, sin marco o con esquinas rectas) y las de vídeo, foto y AllEdit de alrededor (23 clases en total), bien. Capturas de los dos paneles a 320 y 430 y con letra al 200 %. Kotlin compila para iPhone y simulador.
- **Pendiente:** el paso «mezcla y marco» y el de «vídeo encima» no se han ejecutado en el iPhone simulado; tampoco se ha visto en el iPhone 13 Pro Max. La batería entera no se ha repetido desde `9acd9de`.

## 29-dic-2026 · Acabado visual: muestras, nada aplicado
- Bruno descarta el parallax y elige cinco imágenes: cristal menta y perla con naranja para el Inicio, y carbón con cristal y verde para AllEdit, con la cápsula de siempre y todos los temas.
- Hay muestras hechas con las pantallas reales y datos inventados, fuera del repositorio. No se aplica nada hasta su visto bueno.
- Fallos que ya estaban y se han visto al hacerlas, sin corregir: con la cápsula muy llena el líquido roza la fecha y «días»; con letra al 200 % se corta el nombre en «Seguir donde lo dejaste».

## 29-dic-2026 · Vídeo 4g, segunda parte: la pantalla de los vídeos encima (hecho en el PC, sin ver en iOS)
- «Encima» → «Vídeo», de Fotos o de Archivos. Se ve desde la marca y se coloca con el dedo: mover, ampliar y girar. Tiene «Cuándo se ve», tamaño y sitio, dividir, velocidad, volumen, filtros, ajustes, orden, duplicar y quitar.
- Tiene su fila bajo el vídeo. Si llega con otro panel abierto o escribiendo, se pone sin cambiar lo que se está editando; con el editor cerrado, va al proyecto guardado.
- Límites: dos a la vez además del de abajo y 12 por proyecto; no alarga el vídeo; va siempre por debajo de textos y fotos. Si al traerlo no cabe entero antes de juntarse tres, acaba antes. Si al quitar o mover un trozo de abajo se juntan más, no se quita ninguno y se avisa.
- Pruebas en Windows: `VideoEncimaTest` 26, y las de vídeo, foto y diseño de alrededor (39 clases), bien. Capturas revisadas a 320 y 430 y con letra al 200 %. Kotlin compila para iPhone y simulador.
- Revisión aparte, antes de guardar: dos fallos serios corregidos (un vídeo que llegaba tarde podía quedarse con los cambios de otro, y al pellizcar el tamaño podía aplicarse dos veces) y cinco menores.
- **Pendiente:** el cambio en Swift no se ha compilado; el caso «vídeo encima» no se ha ejecutado en el iPhone simulado; no se sabe cuántos vídeos 4K puede leer a la vez el iPhone 13 Pro Max, ni la memoria que ocupan; y verlo en él. Después, modos de fusión y marco.
- La batería entera no se ha repetido desde `9acd9de`.

## 29-dic-2026 · Repetir, bajar al hablar y encima, bien en el iPhone simulado
- Ejecución [52516579242](https://github.com/Brunopina6/allthis-codigo/actions/runs/52516579242) sobre `eda210f`, iOS 26.5 simulado: las 6 pruebas pasan; 700 comprobaciones bien, 0 mal y 6 «SIN PROBAR» (el sonido de la vista previa a otra velocidad, que hay que oír en un iPhone).
- Repetir: cada vuelta empieza a 1 ms de su sitio, en la vista y en el archivo.
- Bajar al hablar: el volumen medido es el calculado, con 0,1 dB de diferencia como mucho, y ponerlo no obliga a preparar otra vez el vídeo.
- Encima: cada dibujo aparece y desaparece en su fotograma y en su sitio, sin girar; donde no hay nada el vídeo no cambia. Los grises puestos (32, 64, 128, 192 y 230) se ven con 1 de diferencia como mucho: la tabla de tono se queda como está.
- Memoria al exportar fotos en el simulador: hasta 281 MB con 12 MP y hasta 800 MB con 49 MP. La del vídeo con capas no se ha medido.
- No incluye las fotos encima del vídeo (`a307cd2`, posterior). El vídeo real en el iPhone 13 Pro Max sigue pendiente.

## 29-dic-2026 · Vídeo 4f, segunda parte: fotos y logos encima (hecho en el PC, sin ver en iOS)
- «Encima» → «Foto», o un logo de «Mi estilo». Se copia en la carpeta del proyecto y se ve desde donde iba el vídeo al pedirla. Tiene marco, encuadre, giro, efectos y tiempo, como en Foto; se cambia por otra sin perder su sitio.
- Si llega con el editor cerrado, se pone en el proyecto guardado. Si llega grabando la voz, viendo el vídeo o en otro panel, no interrumpe.
- Al exportar se abre solo la foto que toca en cada momento y se suelta después. Donde coinciden varias muy grandes se reducen, y se dice cuánto. Si falta una, no se exporta y se dice.
- Límites: un PNG o WebP, hasta 16 MP; los demás, hasta 50 MP; 40 capas en total.
- Pruebas en Windows: `VideoFotosEncimaTest` 12, y las de vídeo, foto y diseño de alrededor, bien. Capturas a 320 y 430 y con letra al 200 %. Compila para iPhone y simulador.
- Revisión aparte, antes de guardar: sin fallos graves ni fotos perdidas; siete puntos corregidos.
- **Pendiente:** ninguna prueba en iOS lleva todavía una foto encima; la memoria en 4K y el color de fotos Display P3 están sin medir; y verlo en el iPhone 13 Pro Max.

## 29-dic-2026 · Batería entera sobre `9acd9de`, antes de probar repetir, bajar al hablar y encima en el iPhone simulado
- 262 clases descubiertas y ejecutadas; 3.577 pruebas: 3.572 bien, 0 mal, 5 omitidas.
- Omitidas: `BuscadorArchivosTest.redReal` (necesita red), `RecorridosTest.archivosReales` (necesita archivos reales) y tres de capturas de `FotoCapasPantallaTest`, que solo se piden a mano.
- El commit que se sube solo añade este apunte. Ejecución `[ios-pantalla]`, sin IPA ni publicación.

## 29-dic-2026 · Vídeo 4f, primera parte: textos, pegatinas y formas encima (hecho en el PC, sin ver en iOS)
- Texto, pegatinas, iconos, ilustraciones, formas y textos con diseño encima del vídeo, cada cosa con su tiempo. Es el mismo dibujo y las mismas herramientas de Foto y Diseño. Hasta 40.
- Van con la imagen: si se mueve, se recorta o se acelera el trozo, siguen en su momento. «Todo el vídeo» no depende de ningún trozo. Al quitar un trozo se va lo que llevaba encima, con aviso, y Deshacer trae las dos cosas.
- Tienen su fila bajo el vídeo: se arrastran y se recortan con el dedo, o con «Cuándo se ve», por fotogramas.
- La vista las dibuja la pantalla sobre el reproductor; en el archivo las pone el compositor propio. Si no se pueden dibujar, no se exporta: nunca un vídeo sin su texto. Un proyecto con capas pasa a la versión 6: una versión anterior dice que no puede abrirlo y no lo toca.
- Pruebas en Windows: `VideoCapasTest` 16, `CasosDeVideoTest` 3 con el caso nuevo «encima», y las de vídeo, foto y diseño de alrededor, bien. Capturas revisadas a 320 y 430 y con letra al 200 %. Compila para iPhone y simulador.
- Revisión aparte, antes de guardar: sin pérdida de datos; dos fallos serios corregidos (un texto puesto en un corte podía ir con el trozo anterior, y «Todo el vídeo» dependía del primero) y otros seis menores.
- **Pendiente:** el caso en el iPhone simulado (orientación, tono y fotograma exacto en el que aparecen); la memoria con capas en 4K, estimada en 130–160 MB más al cambiar de capa y sin medir; y verlo en el iPhone 13 Pro Max. Foto encima del vídeo: segunda parte.

## 29-dic-2026 · Batería entera sobre `38acbbf`: un fallo, corregido
- 261 clases y 3.561 pruebas: 3.555 bien, 1 mal, 5 omitidas (dos necesitan red o archivos reales; tres son capturas de Foto que solo se piden a mano).
- El fallo: `ArquitecturaTest.ningunCruceNuevoEntreModulos`. El vídeo usaba una pieza de las copias de seguridad para pedir a iOS un rato para terminar. Pasa a la base común en `7e9e606`, sin relajar la prueba.
- La batería entera no se ha repetido sobre `7e9e606`; toca sobre el commit que se suba.

## 29-dic-2026 · Vídeo 4e, segunda parte: bajar la música al hablar (hecho en el PC, sin oír en iOS)
- «Lo demás, al hablar»: la música y el sonido de los vídeos bajan al tanto por ciento elegido mientras se habla, y vuelven a subir. Baja un quinto de segundo antes de la primera palabra y sube en medio segundo; respirar no la hace subir.
- Dónde se habla sale de medir la grabación: lo que destaca de su propio ruido de fondo. No distingue una voz de otro sonido fuerte. Un audio traído también vale: «Es una voz».
- Se oye al momento, sin preparar otra vez el vídeo, y la vista previa y el archivo usan las mismas cuentas. Un proyecto que lo use pasa a la versión 5: una versión anterior dice que no puede abrirlo y no lo toca.
- Límite: no se mira si se habla dentro de los propios vídeos, solo en los audios de voz.
- Pruebas en Windows: `VideoVozTest` 11, `CasosDeVideoTest` 3 con el caso nuevo «bajar al hablar», y las de vídeo de alrededor, bien. Capturas a 320 y 430 y con letra al 200 %. Compila para iPhone y simulador.
- Revisión aparte, antes de subir: diez fallos encontrados y corregidos. Los más serios: a pantalla completa la grabación podía seguir con el micrófono abierto; con poca voz en una grabación larga la música no bajaba; y una voz sin guardar podía perderse al grabar en otro proyecto. «Repetir la toma» ya no quita la anterior hasta tener la nueva.
- **Pendiente:** el caso en el iPhone simulado, y oírlo en el iPhone 13 Pro Max.

## 29-dic-2026 · Vídeo 4e, primera parte: grabar la voz (hecho en el PC, sin probar con un micrófono de verdad)
- Audio → «Grabar voz»: se habla viendo el vídeo, desde la marca, y la voz queda en su fila donde se dijo. Se escucha, se repite la toma, se quita, y se mueve, recorta y exporta como cualquier otro audio.
- Para que encaje, se mira a la vez por dónde van la grabadora y el vídeo, y se quita lo que sobra del principio, contando lo que iOS dice que tarda el micrófono. Si el vídeo se para a medias, se avisa.
- Sin auriculares, el vídeo va callado mientras se graba; con ellos, también Bluetooth, se oye. El permiso se pide al pulsar «Grabar».
- Lo grabado se guarda si acaba el vídeo, si se sale, si la app pasa a segundo plano o si una llamada lo corta. Si el proyecto no se deja guardar, la voz se conserva mientras no se cierre AllThis, para reintentarlo.
- Límites: sin cuenta atrás; si iOS cierra la app a mitad de la grabación, esa toma se pierde. La grabadora de notas de voz funciona como antes.
- Pruebas en Windows, con una grabadora de mentira: `VideoVozTest` 6, las de vídeo (117) y `TodasLasPantallasTest` 3, bien. Capturas a 320 y 430 y con letra al 200 %. Compila para iPhone y simulador.
- **Pendiente en el iPhone 13 Pro Max:** oír si la voz encaja con la imagen, con altavoz y con auriculares, y una llamada en medio.

## 29-dic-2026 · Vídeo 4d, segunda parte: un archivo que falta (hecho en el PC)
- Antes, si faltaba la copia de un vídeo o de un audio, el proyecto no se podía abrir. Ahora se abre una pantalla que dice cuál falta y dónde se usa, y deja elegir otro en su lugar o quitarlo del montaje.
- El nuevo va a los mismos sitios, también en los pasos de deshacer, con su recorte, velocidad, volumen y color. Si es más corto, lo que no llega se acorta y se avisa.
- Tanto al cambiar como al quitar se guarda antes una copia de cómo estaba el montaje, en la carpeta del proyecto. Todavía no hay un botón para volver a ella, y mientras exista no se limpian los archivos que sobran. Quitar pregunta antes. El único vídeo de un proyecto solo se puede cambiar.
- Hasta que se pulsa algo no se escribe nada, y si la copia vuelve mientras tanto, se queda la de siempre: «Volver a mirar».
- Pruebas en Windows: `VideoFaltaTest` 12, y las de vídeo de alrededor (127 en ocho clases) y `TodasLasPantallasTest` 3, bien. Capturas a 320 y 430 y con letra al 200 %. Compila para iPhone y simulador.
- Revisión aparte, antes de subir: siete fallos encontrados y corregidos. El más serio, que al elegir un archivo equivocado se perdían los recortes sin copia. También: un proyecto borrado mientras se arreglaba podía volver; sin ningún vídeo no se podía arreglar el audio; y «No repetir» en medio audio lo alargaba encima del otro medio.
- **Pendiente:** no se ha ejecutado en iOS, ni en el simulador ni en el iPhone. No hay prueba con el disco lleno.

## 29-dic-2026 · Vídeo 4d, primera parte: repetir la música (hecho en el PC, sin oír en iOS)
- Audio → «Repetir»: el audio vuelve a empezar hasta el final del vídeo, aunque el vídeo cambie después de duración, o hasta donde se diga. Se elige qué parte se repite. Se mueve, se recorta y se divide a media vuelta,
  y se deshace como lo demás. En su fila se ve dónde empieza cada vuelta. Una sola subida y una sola bajada para todo.
- Un proyecto con algo repetido pasa a la versión 4: una versión anterior dice que no puede abrirlo y no lo toca. Los demás se guardan como antes.
- Límites: lo que se repite dura al menos un segundo; entre vuelta y vuelta no hay fundido, así que si la canción no casa consigo misma se nota el salto.
- Pruebas en Windows: `VideoSonidosTest` 22 y `CasosDeVideoTest` 3 (con dos defectos nuevos provocados, que se notan), bien. Capturas a 320 y 430 y con letra al 200 %. Compila para iPhone y simulador.
- **Pendiente:** el caso «repetido» en el iPhone simulado y oírlo en el iPhone 13 Pro Max.

## 29-dic-2026 · El volumen por trozos y varios sonidos a la vez, bien en el iPhone simulado
- Ejecución [52462704818](https://github.com/Brunopina6/allthis-codigo/actions/runs/52462704818) sobre `d3bf6ae` (código de `8edc0bb`), iOS 26.5: **las seis pruebas pasan**. `VideoCutsTests`: 384 bien, 0 mal y
  6 «SIN PROBAR» (el sonido de la vista previa a otra velocidad, que solo se puede oír en un iPhone).
- Volumen por trozos, vista previa y archivo: cada trozo a lo suyo de punta a punta. Tras un corte tarda entre 20 y 30 ms en llegar.
- Varios sonidos (4c), vista previa y archivo: movidos, recortados y divididos entran y salen a 3 ms o menos de su sitio, sin hueco donde se dividen; 12 a la vez, cada uno a su volumen y sin saturar (63 %).
- **Lo que no sabemos:** la causa exacta del fallo anterior. En la prueba mínima, con dos tramos y un solo sonido, iOS respeta también un salto directo; en el montaje de cuatro trozos no lo hacía (52439141952). El arreglo
  está medido; la explicación «iOS no hace caso del valor inicial» no vale para todos los casos.
- Memoria al exportar fotos, simulador: 12 MP, hasta 281 MB; 49 MP, hasta 798 MB. **Pendiente:** todo esto en el iPhone 13 Pro Max.

## 29-dic-2026 · Batería entera antes de la tercera validación del volumen en el iPhone simulado
- Sobre el commit `8edc0bb`: 259 clases y 3.535 pruebas descubiertas; 3.530 bien, 0 mal y 5 omitidas (`BuscadorArchivosTest.redReal` y `RecorridosTest.archivosReales`,
  que necesitan red o archivos reales, y tres de `FotoCapasPantallaTest` que solo hacen capturas).
- La anterior, sobre `5f93e49`, dio un fallo: `CapturasDisenoTest.miEstilo`, «Index 2, size 2». Repetida sola no volvió a salir. Causa probable, por la traza y el código: la escena de capturas del PC deja que una lista leída
  en segundo plano cambie a mitad de un dibujo; en el iPhone esos cambios van en el hilo principal. Las diez pruebas que usaban esa escena sola van ahora en un solo hilo (`Escena`, con su prueba). La app no cambia.

## 29-dic-2026 · Vídeo en el iPhone simulado, segunda vuelta: lo acelerado ya suena; el volumen por trozos, todavía no
- Ejecución [52439141952](https://github.com/Brunopina6/allthis-codigo/actions/runs/52439141952) sobre `9462fbd` (código de `10d4e41`), iOS 26.5: **fallida**. `VideoCutsTests`: 325 bien y 13 mal, sin contar lo
  que el propio caso marca «SIN PROBAR» (el sonido de la vista previa a otra velocidad). Las otras cinco pruebas de vídeo, foto y bloqueo de hojas, bien.
- **Arreglado y comprobado en el simulador:** un trozo acelerado o lento conserva su sonido y su tono al exportar.
- **Sigue mal, segundo intento:** el volumen distinto en cada trozo. Causa: si un tramo de volumen empieza justo donde acaba otro, iOS no hace caso de su valor inicial y se desliza desde el anterior. El motor
  de mentira del PC ahora hace lo mismo y da los mismos números que iOS (−2,5, −12 y −6 dB).
- Arreglo nuevo: cada salto se hace en 5 ms y ningún tramo empieza con un valor distinto del que acaba (`VideoPlan.joined`). Vale también para los audios añadidos. **Pendiente** de repetir en el simulador; si el volumen
  volviera a fallar sería la tercera vez y habría que parar y replantearlo.
- Revisión de solo lectura: la explicación encaja con las medidas de las dos ejecuciones, pero falta medir que iOS respete un tramo tan corto como 5 ms. La próxima ejecución lo mide aparte, con saltos de
  0 a 100 ms y huecos de 1 a 20 ms, y apunta el volumen justo después de cada corte: son datos, no cambian lo que aprueba o suspende.
- Fila de audios: mantener pulsado uno con el vídeo en marcha ahora lo para al levantarlo (la fila corría bajo el dedo), y el principio de un audio pegado al elegido ya se puede levantar. `VideoSonidosTest`, 19 bien;
  las dos pruebas nuevas fallan con el código anterior.
- Memoria al exportar fotos en esa ejecución: 12 MP, hasta 281 MB; 49 MP, hasta 800 MB. Es del simulador, no de un iPhone.

## 29-dic-2026 · Vídeo 4c: varios sonidos a la vez (hecho en el PC, sin oír en iOS)
- Hasta 12 audios, cada uno en su sitio: se añaden en la marca, se mueven, se recortan por los dos lados, se dividen, se duplican, se cambian y se quitan, con el dedo o con botones. Los que suenan
  a la vez van en filas distintas. Cada uno tiene su volumen, su subida y su bajada. La vista previa y el archivo usan la misma mezcla.
- Los proyectos con una sola música desde el principio se guardan como antes. Con varios sonidos el proyecto pasa a la versión 3: una versión anterior dice que no puede abrirlo y no lo toca.
- Revisión de solo lectura, corregido: estirar el final de una canción más larga que el vídeo la cortaba; arrastrar sobre la fila vacía abría Archivos; con el editor abierto, la fila cerrada no acertaba al pasar
  de una fila a dos; un audio lejos de la marca quedaba fuera del alcance de VoiceOver; devolver un borde a su sitio perdía parte de una subida cortada; dos dedos a la vez podían llenar el historial.
- Pruebas en Windows: `VideoSonidosTest` 17 y `CasosDeVideoTest` 2 (con tres defectos nuevos provocados, que se notan), bien. Compila para iPhone y simulador.
- **Pendiente:** el caso «varios sonidos» en el iPhone simulado, con 12 tonos a la vez y sin huecos donde se divide; oírlo y arrastrar con el dedo en el iPhone 13 Pro Max. Límites: sin forma de onda, la línea de tiempo no se
  desplaza sola al arrastrar hasta el borde y varios audios fuertes a la vez pueden saturar.

## 29-dic-2026 · Batería entera con el arreglo del sonido, antes de repetirlo en el iPhone simulado
- Sobre el commit `10d4e41`: 257 clases y 3.513 pruebas descubiertas; 3.508 bien, 0 mal y 5 omitidas (`BuscadorArchivosTest.redReal` y `RecorridosTest.archivosReales`,
  que necesitan red o archivos reales, y tres de `FotoCapasPantallaTest` que solo hacen capturas).

## 29-dic-2026 · Vídeo con varios trozos en el iPhone simulado: dos fallos reales de sonido y su arreglo (sin repetir aún en iOS)
- Ejecución [52423345514](https://github.com/Brunopina6/allthis-codigo/actions/runs/52423345514) sobre `00f38d2`, iOS 26.5: **fallida**. `VideoCutsTests`: 261 bien y 20 mal, sin saltarse ningún apartado.
  Las otras seis pruebas, bien (giro y tono, foto con capas, bloqueo de hojas, vídeo en pantalla).
- Fallo 1: con volúmenes distintos en cada trozo, iOS lo deslizaba de un corte al siguiente, en la vista previa y en el archivo. Ahora todo el volumen va en tramos seguidos que cubren cada trozo.
- Fallo 2: un trozo acelerado salía en silencio en el archivo. El mezclador de iOS se adelanta al leer fuera de tiempo real. Ahora ese sonido se prepara antes, con su tono, en un archivo temporal
  (`VideoStretchIos.kt`) que se borra al acabar, al cancelar o al fallar. Pide más sitio libre: 192.000 bytes por segundo.
- No era un fallo: a cámara lenta iOS no repite fotogramas (120 de 150). La prueba mira ahora que no falte imagen.
- Una revisión aparte encontró que la pantalla podía apagarse mientras se preparaba el sonido: ahora se mantiene encendida y la barra avanza también ahí.
- Casos nuevos: ×4 y ×0,25, velocidad con volumen, con fundidos, con sonido que entra tarde y con sonidos de un canal y de 44,1 kHz; la exportación acelerada se repite cuatro veces.
- **La IPA 0.21.0 (24) lleva los dos fallos.** El arreglo pasa en el PC contra un motor ideal y compila para iOS; falta ejecutarlo en el simulador.
- Sin probar: el sonido de la vista previa a otra velocidad, que solo se puede oír en un iPhone, la memoria con vídeo y cualquier cosa en el iPhone 13 Pro Max.

## 29-dic-2026 · Batería entera antes de probar el vídeo con varios trozos en el iPhone simulado
- Sobre el commit `9d10257`: 257 clases y 3.512 pruebas descubiertas; 3.507 bien, 0 mal y 5 omitidas (`BuscadorArchivosTest.redReal` y `RecorridosTest.archivosReales`,
  que necesitan red o archivos reales, y tres de `FotoCapasPantallaTest` que solo hacen capturas). El commit que sigue solo cambia este documento.
- La ejecución en el iPhone simulado se pide con ese commit; su resultado se anotará aparte.

## 29-dic-2026 · Colores del mapa y repaso de la prueba de vídeo

- **Fallo real en `MapIos.kt`:** buscaba el color de cada línea y círculo con `===`. En Kotlin/Native cada objeto que entrega iOS llega en un envoltorio nuevo, así que nunca coincidía y todos salían con el color general. Ahora usa `==`. Compila para iOS; **falta verlo en el simulador o en un iPhone**.
- **Prueba de vídeo con varios trozos:** la misma comparación habría dado un error en falso, y en la prueba del color daba siempre por bueno que la vista se había recuperado. Corregidas las dos.
- Además era demasiado permisiva. Ahora exige el fotograma exacto a velocidad normal, mira los dos lados del sonido y comprueba antes sus propios vídeos de prueba. En el PC detecta también tres fallos puestos a propósito: recorte corrido un fotograma, fotogramas repetidos y sin sonido a la derecha.
- Evidencia: `CasosDeVideoTest` 2 de 2; Kotlin para iPhone y para simulador compilado, código 0. **Sin ejecutar todavía en iOS.**
- **Dispositivo objetivo:** el iPhone de Bruno es un **iPhone 13 Pro Max**. Las medidas que falten (memoria con fotos grandes, tiempos, pantalla) se toman ahí; las del simulador no las sustituyen.

## 29-dic-2026 · AllEdit E6: la foto con capas, bien en el iPhone simulado (iOS 26.5)
- Ejecución 52408403960 sobre `b1107da`: 6 pruebas de 6, ninguna omitida. La de foto dio 72 comprobaciones bien y 0 fallos: capas, guardada tumbada, girada, en espejo y
  recortada, transparente, otra foto detrás, letra propia, plantilla, 12 y 49 MP. Lo que se ve y el archivo difieren como mucho en el 0,1 % de los puntos.
- Tiempo y memoria al exportar, en esa máquina: 12 MP, 4,6 s y hasta 314 MB; 49 MP, 13,3 s y de 602 a 799 MB (la prueba ya ocupaba mucho antes de empezar). «Otra foto
  detrás» tardó 9 s con 4 MP: es lo más lento y habrá que medirlo en un iPhone. Son datos del simulador; no dicen lo que tarda ni si cabe en un iPhone de verdad.
- Sin comprobar: fotos reales, HEIC, RAW, HDR y un iPhone. No se ha hecho IPA ni publicado nada.

## 29-dic-2026 · AllEdit E9, primera parte: prueba de vídeo con varios trozos, sonido y música (sin ejecutar en iOS)
- `VideoCases.kt`: orden y recortes, trozos mudos, volumen por trozo, velocidad, sonidos de distinto formato, subidas y bajadas (también dividiendo dentro), música y color
  solo en el trozo del medio. Cada fotograma ficticio lleva su número y cada vídeo su tono, así que se mide qué se ve y qué se oye en cada momento, en el montaje de la
  vista previa y en el archivo exportado.
- En PC, EXIT 0 contra un motor ideal: sin fallos si hace lo que dice el plan, y nueve defectos puestos a propósito se notan. Eso prueba las cuentas, no AVFoundation.
- `VideoCutsCheck.kt` y `VideoCutsTests.swift` van solo en la app del simulador; Kotlin compila (EXIT 0) y Swift no se ha compilado. No añade funciones a AllEdit.
- Fuera de esta parte: giros y tamaños distintos en un mismo montaje, el recorrido completo de un proyecto y reproducir cruzando un corte. Que se oiga por el altavoz y un
  vídeo real siguen necesitando un iPhone.

## 29-dic-2026 · Batería entera antes de probar la foto con capas en el iPhone simulado
- Sobre el commit `d9d1e46`: 256 clases y 3.510 pruebas descubiertas; 3.505 bien, 0 mal y 5 omitidas (`BuscadorArchivosTest.redReal` y `RecorridosTest.archivosReales`,
  que necesitan red o archivos reales, y tres de `FotoCapasPantallaTest` que solo hacen capturas). El commit que se sube solo añade documentos.
- Antes se endureció la prueba común: «otra foto detrás» usa una foto distinta y pasa por dos tiras, en las grandes se mira el texto y la memoria se mide solo al exportar.
- En cola, detrás de AllEdit: para CyberLab, estudiar ideas defensivas de Decepticon (diagnóstico, informes claros y seguimiento de correcciones) comparándolas con lo que
  ya hay. No se instala ni se integra, y cualquier código exigiría revisar antes versión, dependencias y licencia.
- En cola, pedido por Bruno (29-dic): Device Tools/TV más visual. Dice que le funciona en su uso real; eso no valida todas las funciones del TV. Botones claros, cruceta y panel táctil; accesos con icono
  y etiqueta a aplicaciones, archivos, enviar/instalar, capturas y herramientas; estado de conexión siempre a la vista; con los temas de AllThis. Se conservan emparejamiento, permisos, confirmaciones y funciones.
  Primero, una propuesta con datos ficticios. Han llegado cinco referencias aprobadas (solo en local, no se suben):
  - Entrada: Fire TV, Google TV o Android TV con sus pasos, «Buscar mi TV» destacado, IP a mano y estados de búsqueda. Conectado: nombre, cambiar de equipo y conexión siempre a la vista; secciones Estado, Mando y Herramientas.
  - Mando: cruceta circular con OK, o panel táctil; Volver, Inicio, Menú, volumen, reproducción, teclado y aplicaciones. Micrófono, solo si hay una función real comprobada.
  - Herramientas en tarjetas, sin perder ninguna de las actuales. Estado con memoria y almacenamiento medidos y su hora, sin puntuación de «salud» inventada, y sin cerrar ni limpiar nada al entrar.
  - Sin Pro, compras ni funciones ficticias. Las confirmaciones siguen atadas a la conexión; reiniciar la clave ADB va aparte. Capturas de propuesta en un tema claro y otro oscuro, a 320/430 y con letra grande, antes de extenderlo.
  - Bruno pide fidelidad a las cinco fotos: misma distribución, proporciones y organización, con la cruceta en relieve y las tarjetas; textos en español y acentos del tema. Las capturas, comparables con ellas, al cerrar el audio de AllEdit.
- También en cola, propuestos por Bruno (29-dic) y sin instalar ni descargar nada; lo que son lo ha mirado Codex en sus README:
  - `Ray-lea/Argus`: ideas para un historial de recursos en los diagnósticos. Es para Windows y AGPL-3.0: no se copia código.
  - `kalil0321/reverse-api-engineer`: solo si aparece una fuente pública o autorizada concreta sin API oficial. Sin saltar accesos ni usar sesiones personales. No resuelve BAT ni las tiendas.
  - `cinetic` y `GNM` son de AllEdit: están en `docs/ALLEDIT_PLAN.md`, apartado 4. UI UX Pro Max ya se evaluó.

## 28-dic-2026 · AllEdit E6: prueba común de la foto con capas (falta ejecutarla en el iPhone simulado)
- `PhotoCases.kt` lleva los mismos casos al PC y al iPhone simulado, con fotos ficticias: capas (texto, formas, dibujo y otra foto), guardada tumbada, girada, en espejo y
  recortada, con partes transparentes, otra foto detrás, letra propia, plantilla y fotos grandes. Mira colores y sitios, y compara lo que se ve con el archivo.
- En PC, EXIT 0 con 12 MP. Allí la foto tumbada no se prueba, porque ese motor no lee el giro apuntado; en el iPhone simulado sí, y además 49 MP con tiempo y memoria.
- `PhotoCheck.kt`, `PhotoCheckView.swift` y `PhotoLayersTests.swift` solo van en la app del simulador. Kotlin de iOS compila (EXIT 0); lo de Swift y la prueba, sin ejecutar
  hasta la próxima subida a GitHub. La memoria del simulador orienta, pero no dice si 49 MP caben en un iPhone.

## 28-dic-2026 · AllEdit: batería entera y diez fallos de la revisión
- Sobre el commit `a12a04a`: 255 clases y 3.503 pruebas descubiertas; 3.498 bien, 0 mal y 5 omitidas (`BuscadorArchivosTest.redReal` y `RecorridosTest.archivosReales`, que
  necesitan red o archivos reales, y tres de `FotoCapasPantallaTest` que solo hacen capturas cuando se piden).
- Una revisión del código encontró diez fallos que las pruebas no veían. Corregidos:
  - Foto en una plantilla: el diseño se guardaba antes de tener la foto y se podía abrir a medias; ahora se escribe una vez, con ella. El fallo se dice en la lista de
    plantillas, no en otra plantilla ni en el estudio. Si se sale antes de acabar, ya no se abre solo: se dice en la lista. La vista previa respeta lo transparente.
  - Un estilo guardado con una letra propia se queda con su copia: borrar el diseño o la foto de donde salió ya no lo deja sin ella.
  - Eligiendo varias capas: «Elegir las N» completa el grupo en vez de quitarlo, mover otra capa no suelta las elegidas, al quitar la última se cierra su panel y el aviso
    no se queda puesto en Exportar.
- En PC, EXIT 0: 20 clases afectadas y Kotlin de iOS para iPhone y simulador. Quitando los arreglos de la letra, lo transparente, el grupo, el aviso y el arrastre, sus
  pruebas fallan. La batería entera se repetirá sobre el commit final. Sin ver en un iPhone.

## 28-dic-2026 · AllEdit E8, segunda parte: una foto en una plantilla
- Foto › Exportar › «Usar en una plantilla»: salen solo las plantillas con sitio para una foto, ya con ella puesta. Al elegir una se crea un diseño con una copia de lo
  que se ve (capas y ajustes incluidos), de hasta 2048 píxeles de lado. Cambiar después la foto no cambia el diseño.
- La foto va en el hueco más grande de la primera página que tenga alguno; los demás se quedan vacíos. Si algo falla, se dice y no queda un diseño a medias.
- Pantalla nueva `PhotoTemplates`, protegida con la sección de AllEdit. La batería de menús avisó de que faltaba en su lista; añadida.
- En PC, EXIT 0: 13 clases y Kotlin de iOS para iPhone y simulador. Capturas a 320 (letra al 200 %) y 430. Sin ver en un iPhone.

## 28-dic-2026 · AllEdit E8, primera parte: elegir varias capas y editar lo recibido
- Foto: «Varias» permite elegir capas a mano, en la foto o en la fila, y cambiarlas, duplicarlas, fijarlas o quitarlas juntas; un grupo entra y sale entero.
- Recibido: «Editar en AllEdit» crea un proyecto con una copia igual de la imagen. Si no se puede leer, se dice y sigue en Recibido.
- En PC, EXIT 0: las 12 clases de las pantallas afectadas y Kotlin de iOS para iPhone y simulador (con las letras propias incluidas). Capturas a 320 (letra al 200 %) y 430.
- Falta de E8: llevar una foto a una plantilla. Compartir desde otra app y todo lo demás, sin probar en un iPhone.

## 28-dic-2026 · AllEdit E7, segunda parte: letras propias en la foto
- Un texto sobre la foto puede llevar una letra de «Mi estilo», y desde el mismo panel se trae otra. El archivo se copia a la carpeta del proyecto, también el de los
  pasos de deshacer: quitarla de «Mi estilo» o duplicar la foto no la deja sin ella. Una foto sin guardar también cuenta antes de borrar un archivo de letra.
- Si el archivo no se puede leer, se exporta con la letra del sistema y se dice. Un nombre de archivo que lleve fuera del proyecto no se abre ni se toca.
- En PC, EXIT 0: 48 clases de diseño, foto, vídeo y AllEdit. Sin ver en un iPhone.

## 28-dic-2026 · Batería entera sobre AllEdit y un nombre partido en su inicio
- Sobre el commit `23efded`: 255 clases y 3.490 pruebas descubiertas; 3.486 bien, 1 mal y 3 omitidas (`BuscadorArchivosTest.redReal`, `RecorridosTest.archivosReales`, que
  necesitan red o archivos reales, y `FotoCapasPantallaTest.capturas`, que solo hace fotos cuando se piden y se pasó aparte).
- La que falló (`MedidaMenusTest.normal`) tenía razón: en el inicio, «Plantillas» se partía en dos a 390 puntos y en casi todos los anchos de iPhone. Ahora se mide si la
  palabra cabe al lado del icono y, si no, va debajo. Prueba nueva en nueve anchos y seis tamaños de letra: falla con el código anterior y pasa con este.
- Repetidas después, en PC, EXIT 0: `MedidaMenusTest` 6, `AllEditPantallaTest` 12, `FotoCapasPantallaTest` 26, `ArquitecturaTest` 3. La batería entera se repetirá sobre
  el commit final antes de la próxima IPA.

## 28-dic-2026 · AllEdit, E7 (primera parte): otra foto y logos encima de la foto
- En Elementos y en «Añadir»: **Foto** (selector de Apple, una) y **Logo** (solo si hay alguno en «Mi estilo»). Se mueven, giran, recortan con marco, encuadran, ordenan y
  duplican como en Diseño. La foto elegida llega aunque el editor se cierre o la app se bloquee; se puede cancelar y deshacer.
- El proyecto guarda una copia propia; la original no se toca. Lo que ningún paso usa se quita solo; duplicar copia también esas fotos. Un proyecto con ellas pasa a la
  versión 4 y las versiones anteriores de AllThis dicen que es más nuevo, sin tocarlo; los demás siguen con la suya.
- Si falta una de esas fotos se avisa y no se exporta con un hueco. Al exportar se abren hasta 16 millones de píxeles de fotos puestas; si no caben se reducen y se dice.
- Falta de E7: letras propias en foto (antes hay que contar las fotos al limpiar letras).
- En PC, EXIT 0: 11 pruebas nuevas y las clases consumidoras de foto, diseño y bloqueos; el Kotlin de iOS compila. **Sin probar en simulador ni iPhone**, en especial la
  memoria con fotos de 48 MP y varias encima. Batería completa, pendiente.

## 28-dic-2026 · AllEdit, E5: el editor de foto con el aspecto aprobado
- Bruno aprueba con una imagen el fondo oscuro **solo en los editores de foto y de vídeo** (`StudioTheme`, antes `VideoStudioTheme`); el inicio y lo demás siguen igual.
- Abajo, una bandeja con botones redondos y cinco secciones que reúnen lo que ya funcionaba, sin repetir nada: Filtros (filtros, efectos, marcos), Retoque (fondo,
  zonas, detalle), Ajustar (recortar, luz y color, perspectiva), Elementos (texto, pegatinas, formas, textos con diseño, iconos, ilustraciones) y Capas. Con una capa
  elegida salen sus herramientas y la fila de capas. Tocar la sección ya elegida, o arrastrar, la esconde; un panel largo se puede hacer más alto.
- «Fondo» busca el sujeto directamente, o va al ya encontrado; solo sale donde el sistema sabe separarlo. El nombre del proyecto se cambia desde arriba (a 320 o con letra
  grande no cabe: se cambia desde la lista). Mejorar, iluminación, borrar, ampliar y editar con IA **no existen y no se enseñan**: siguen en la matriz del plan.
- El brillo son degradados fijos, sin desenfoque; no se ha medido su coste en un iPhone. No cambian los proyectos ni la exportación.
- `BloqueoAsistenteTest` tenía dos pruebas con la navegación anterior y no se pasó en la entrega de antes: corregidas.
- En PC, EXIT 0: 29 clases de foto, vídeo, diseño, AllEdit y bloqueos, con 5 pruebas nuevas (320/430/tumbado, letra 100/150/200 %, 15 temas). El Kotlin de iOS
  compila. **Sin probar en simulador ni iPhone.** Batería completa, pendiente.

## 28-dic-2026 · AllEdit, E5: textos, pegatinas y formas sobre la foto
- La foto ya admite texto, textos con diseño, pegatinas, iconos, ilustraciones y formas **desde su editor**, con las mismas piezas que Diseño: mover, ampliar y girar con
  los dedos (con guías), letra, color, tamaño, posición, efectos, opacidad, estilo, orden, fijar, duplicar y quitar. Se ven en la vista previa, al 100 % y en la miniatura.
- Pantalla (`ui/PhotoStudio.kt`): arriba cerrar, medida real y Exportar; bajo la imagen, Antes, Deshacer y Rehacer; las capas en su fila con «Añadir» siempre a la vista; abajo,
  herramientas con nombre o las de la capa elegida. Conserva los temas claros. Con letra grande los nombres ya no desaparecen, tampoco en Diseño.
- Volver va paso a paso: cierra el panel, suelta la capa y sale. Las letras propias y las fotos sueltas aún no van en una foto: no se ofrecen ni se guardan (E7). Tope: 100 capas.
- En PC, EXIT 0: `FotoCapasPantallaTest` 16 (nueva; lo exportado coincide con lo que se ve, 320/430/tumbado, letra 100/150/200 %) y 38 clases más de foto, diseño, vídeo y
  bloqueos. El Kotlin de iOS compila. **Sin probar en simulador ni iPhone. El aspecto espera el visto bueno de Bruno.** Batería completa, pendiente.

## 28-dic-2026 · AllEdit, E3 en vídeo: el editor con el aspecto aprobado
- Fondo carbón neutro **solo en el editor de vídeo** (`VideoStudioTheme`), con el acento de cada tema aclarado lo justo para leerse (4,5 a 1, comprobado en todos).
  Al salir, o con la sección cerrada, vuelve el tema elegido.
- Arriba: cerrar, medida real con su calidad, y Exportar. Bajo la imagen: pantalla completa, fotograma, reproducir, deshacer y rehacer. La música tiene su fila.
  «+» añade al final; «Añadir detrás» sigue estando en Editar. Abajo, herramientas con nombre: todas, las del trozo o las del audio; un panel abierto ocupa su sitio.
- La forma del vídeo pasa de Encuadre a **Formato**; principio y final por fotogramas, a **Recortar**. No se quita ninguna función ni cambia el archivo del proyecto.
- No se enseñan texto, efectos, superposición, subtítulos, pegatinas, fondo ni portada: no existen todavía.
- En PC, EXIT 0: seis clases de vídeo (105 pruebas, 6 nuevas, a 320 y 430 con letra 100/150/200 %) y siete consumidoras. En las capturas, la imagen del vídeo es un
  paisaje puesto encima: el PC no reproduce vídeo. **Sin probar en simulador ni iPhone**, en especial pantalla completa y girar. Batería completa, pendiente.

## 28-dic-2026 · AllEdit, E1: el inicio ya está en la app
- Herramientas enseña una sola entrada, **AllEdit**: nuevo vídeo, editar foto, nuevo diseño, plantillas, herramientas que abren el editor ya en su sitio
  y todos los proyectos juntos (filtrar, buscar, nombre, duplicar, otro tamaño, borrar). Los tres editores siguen en el buscador y en los enlaces de antes.
- Aspecto aprobado por Bruno con una imagen: `ui/AllEditLook.kt`, solo para AllEdit; los colores salen de cada tema y la letra de los dos accesos
  principales mantiene 4,5 a 1. Se puede proteger entero con Face ID. La limpieza no enseña nombres de proyectos (los archivos se llaman igual en todos).
- Visto en capturas a 320 y 430, letra 100, 150 y 200 % y 15 temas; corregidos una raya al acabar la luz y «Proyectos» partido a 320.
- En PC, EXIT 0: `AllEditPantallaTest` 11, `ArquitecturaTest` 3, `MisEspaciosTest` 10 y 16 clases consumidoras (342 pruebas). El Kotlin de iOS compila. **Sin probar en
  simulador ni iPhone**; falta la batería completa sobre el commit final. La primera imagen de un vídeo se saca cada vez: pendiente guardarla.

## 28-dic-2026 · AllEdit, E2 (parte sin pantalla): nombre y duplicar en foto y vídeo
- `PhotoProjects` y `VideoProjects` ya saben cambiar el nombre y duplicar (`ProjectCopy`). La copia lleva el estado de ahora, sin los pasos anteriores, y solo los
  archivos que usa. Antes mira el espacio; si falta sitio o un archivo, lo dice, no deja nada a medias y el original no cambia. **Aún no hay botón.**
- Una copia de vídeo queda sin la protección de pantalla bloqueada, como el original: así puede exportarse con el iPhone bloqueado (sin probar en iPhone).
- `AllEditCopiarTest` 6, `AllEditListaTest` 5, `ArquitecturaTest` 3 y los consumidores (Editor, Diseño y Vídeo, 139 pruebas), EXIT 0. El Kotlin de iOS compila.

## 28-dic-2026 · AllEdit: tercera propuesta y qué hay dentro de cada menú
- Bruno rechaza las dos propuestas anteriores y los cinco materiales, y **fija la distribución**: inicio con dos accesos grandes, herramientas en rejilla y
  proyectos debajo; editor con la imagen arriba, pistas o capas, y una fila de herramientas. El aspecto sigue parado hasta que vea las muestras.
- `MuestrasAllEdit3Test` (3 pruebas, EXIT 0) la dibuja a 320 y 430, letra 100 y 200 %, y otros cuatro temas. **Solo son imágenes: la app no ha cambiado.** Las dos
  que enseñan algo que no existe (vídeo con todas las herramientas, foto con capas) lo dicen dentro de la imagen. Se retiran las pruebas de las propuestas rechazadas.
- `docs/ALLEDIT_PLAN.md`, apartado 2: árbol de navegación, controles de cada menú, sobre qué actúan, recorrido y qué falta, leído del código.

## 28-dic-2026 · AllEdit, E4 (segunda parte): las capas salen en el archivo exportado
- Exportar una foto con capas ya las dibuja, con el mismo código que Diseño, en todas las medidas, en JPEG y en PNG con el fondo quitado. También al
  exportar varias. Van encima de todo (efectos y marco incluidos) y por tiras de 4 MP, para no doblar la memoria. Si falta un dibujo, avisa y no exporta.
- **Todavía no hay botón para añadirlas a una foto, ni se ven en la vista previa ni en la miniatura**: es E5 y espera a que Bruno elija el aspecto.
- Pruebas en PC, EXIT 0: `FotoCapasTest` 11 (sitio y color en cada medida, transparencia, tiras y ventana iguales salvo el suavizado del canto, sin costuras,
  mismas cuentas para iPhone y PC), `EditorLotesTest` 26, `EditorFotoPantallaTest` 21 y los consumidores del motor (Editor, Diseño y Vídeo). El Kotlin de iOS compila.
  Sin probar: Core Image con capas en simulador o iPhone, y la memoria a 48 MP. No he repetido la batería completa.

## 28-dic-2026 · AllEdit: segunda propuesta y cinco materiales, a la espera de Bruno
- `MuestrasAllEdit2Test` (5 pruebas, EXIT 0) dibuja la segunda propuesta (inicio, foto con objeto elegido, añadir, capas, efectos, vídeo horizontal y
  vertical; 320 y 430, letra 100/150/200 % y otros cinco temas) y cinco acabados sobre la misma pantalla. **Solo son imágenes: la app no ha cambiado.**
- **El acabado queda parado hasta que Bruno elija**, y es solo para AllEdit. Inicio, Ajustes y el resto de AllThis no se tocan.
- En las muestras, son propuesta y no existen todavía: capas en foto desde la pantalla, buscador de efectos y de elementos, onda de sonido, botón «Ampliar»
  de la línea de tiempo y la entrada común. Las fotos son paisajes calculados por ordenador, sin imágenes de nadie.

## 28-dic-2026 · AllEdit, E4 (primera parte): la foto guarda sus capas
- Un proyecto de foto ya puede guardar textos, pegatinas y formas encima (`PhotoLayers`, hasta 100). **Todavía no se añaden desde la pantalla ni
  se dibujan al exportar**: mientras falte, exportar una foto con capas da un error claro en vez de una foto sin ellas.
- Los proyectos sin capas se escriben igual que antes; los que las tienen piden la versión 3. Un archivo dañado o de una versión más nueva se
  avisa y no se toca. Al cambiar la forma de la foto, las capas siguen en su sitio; al copiar el aspecto a otra foto, no se copian.
- Pruebas en PC: `FotoCapasTest` 6 (el tamaño de letra solo se compara en los textos: en una pegatina no se usa), `EditorFotoTest` 31, `EditorFotoPantallaTest` 20,
  `EditorPerspectivaTest` 14, `EditorEsquinasTest` 15, `EditorPincelTest` 20, `EditorZonasTest` 9, `VideoColorTest` 13, `EditorEfectosTest` 12, `EditorLotesTest` 25 y
  `ArquitecturaTest` 3, todas EXIT 0. El Kotlin de iOS compila. Sin probar en iPhone. Falta E4, segunda parte: dibujarlas y exportarlas.

## 28-dic-2026 · AllEdit, entrega E0: matriz y muestras

- `docs/ALLEDIT_PLAN.md`: cada función de las capturas con su estado real, su criterio de aceptación y el orden E0–E11.
- Muestras de inicio, foto y vídeo con un proyecto inventado: `MuestrasAllEditTest` (3 pruebas, EXIT 0). Son imágenes para decidir: **AllEdit
  no está todavía en la app**. Usan las piezas reales (lienzo, línea de tiempo, paneles y temas) a 320 y 430, al 100 y 200 %, y en todos los
  temas. Las imágenes quedan fuera del repositorio.
- En la app solo cambia la visibilidad interna de `Transport` y `CutPanel` en `ui/VideoEditor.kt`; no cambia nada de lo que se ve.
- Tras la revisión de Codex, las muestras cambian: la vista previa sigue la forma del vídeo, el recorte va en un panel aparte, las capas y lo
  elegido están siempre a un toque en foto, y los nombres de arriba se ven también al 200 %. En la app, `EditorAction` aún los quita.
- E1, parte sin pantalla: `data/Studio.kt` junta fotos, vídeos y diseños por fecha sin escribir nada (un proyecto dañado sale por la fecha de
  su identificador). `tools.alledit` es la sección de los tres editores, sus proyectos, plantillas y «Mi estilo»: protegida, ninguna entrada
  enseña nada sin Face ID. **Aún no se puede activar desde Ajustes**: el nodo se añade con la pantalla de inicio.
  `AllEditListaTest` (5, EXIT 0): orden, SHA-256 y fechas de archivo iguales, ocho entradas con y sin bloqueo. 150 proyectos en unos 160 ms
  en este PC; en un iPhone, sin medir.
- Pendiente: visto bueno de Bruno a las muestras y su prueba de un vídeo real. La batería completa hay que repetirla sobre el commit final
  antes de la próxima IPA.

## Revisión independiente de los cinco bloques del 28-dic (hecho en el PC)
- 11 hallazgos, todos confirmados al releer el código. Ocho se reprodujeron con pruebas en rojo antes de arreglarlos.
- **Préstamos:** la fecha de fin podía salir un mes antes (días de cuota distintos, o mirarlo el mismo día de la cuota). Una amortización recién apuntada no bajaba el pendiente hasta la cuota siguiente, **tampoco en la ficha del préstamo, donde ya pasaba antes**. Corregido.
- **Luz:** un archivo con días repetidos sumaba dos veces en el total de arriba (el coste estaba bien); «1.234» en Wh se leía como 1,234; se rechazaba un archivo contado desde 0 con el día de 25 horas. Corregido.
- **Sobres:** en meses futuros decía que había sobrado dinero, y con el sobre vacío no saltaban los avisos por encima del 100 %. Corregido.
- **Turnos:** al quitar a quien tenía el turno, volvía a la primera persona; y la número 13 se quedaba fuera sin decirlo. Corregido. **Queda un límite:** si se marca hecha, se cambia la lista ese mismo día y luego se deshace, el turno puede quedar en otra persona; se corrige con «Pasar el turno».

## Tareas de casa por turnos (28-dic-2026, hecho en el PC)
- En «¿Cuándo fue la última vez?», una actividad admite «Turnos entre» con varios nombres. Al marcarla hecha le toca a la siguiente persona; deshacer lo devuelve, y hay «Pasar el turno». Se dice a quién le toca en la lista, en el aviso y en el resumen.
- El turno sale del historial. Cambiar la lista de nombres no se salta a nadie.
- `TurnosTareasTest` 4 de 4 (320 y 430, letra al 200 %). Repetidas 9 clases de agenda, registros, avisos, importación y arquitectura, bien.
- Todas las pruebas del PC sobre `282f770`: 248 clases, 3.404 pruebas, 3.401 bien, 2 omitidas (las de siempre) y **1 mal**, `TablaTest.horasNumerosEIconos`: el nombre del campo llevaba «(opcional)» y salía en el título de la columna. Corregido el nombre. La batería entera no se ha repetido después; toca antes de la próxima IPA.
- Límites: solo en este iPhone, no avisa a las demás personas. Dos veces el mismo día cuentan como una. Sin probar en un iPhone. No va en la IPA 0.21.0 (24).
- De la lista del 22-dic ya existían el mantenimiento de la casa (Inventario), los trámites (Gestiones) y el ánimo (Diario). Siguen sin hacer: peso, entrenamientos, botiquín (revisar qué cubre Medicación), informe de síntomas en PDF, libros, tarjetas de estudio, patrimonio, ayuda para el IRPF y kit de 72 h.

## Presupuestos como sobres (28-dic-2026, hecho en el PC)
- Cada presupuesto tiene «Acumular desde». Con una fecha, lo que sobra o falta pasa al mes siguiente desde ese mes, y Finanzas dice cuánto viene de antes. Vacío, todo sigue como estaba.
- El Inicio y los avisos usan la misma cuenta. Un sobre que empieza el mes vacío no avisa hasta que se gasta algo.
- `SobresTest` 5 de 5 (320 y 430, letra al 200 %). Repetidas las clases de finanzas, plan de gastos, inicio y arquitectura, bien. De paso, la categoría ya no se parte en trozos con letra grande.
- Límites: usa el límite de ahora para los meses pasados, porque AllThis no guarda los anteriores (la ficha lo dice). No reparte los ingresos entre sobres ni mueve dinero de uno a otro. Sin probar en un iPhone. No va en la IPA 0.21.0 (24).

## Tu consumo de la luz con el PVPC (28-dic-2026, hecho en el PC)
- En «Precio de la luz» se abre el CSV de consumo por horas y se ve cuánto habría costado esa energía con el PVPC de cada hora, el reparto en punta, llano y valle, y la diferencia con el precio propio (uno o tres).
- No se guarda el archivo, ni el CUPS, ni los precios escritos. A REE solo se le piden fechas, en tramos de 30 días (no admite más de 744 horas) y dos años como mucho.
- Periodos según la tabla del artículo 7.3 de la Circular 3/2020 (BOE-A-2020-1066). Lleva los días de 23 y 25 horas.
- `ConsumoLuzTest` 8 de 8 y `ConsumoLuzPantallaTest` 4 de 4 (320 y 430, letra al 200 %), con datos inventados. Repetidas `FuncionesInicioTest` y `ArquitecturaTest`, bien.
- **Sin confirmar:** los nombres exactos de las columnas de cada distribuidora; no se ha encontrado un archivo de muestra público. Se reconocen por el nombre y, si algo es dudoso (hora, varios suministros, cuartos de hora), se dice y no se calcula. **Falta probarlo con un archivo real y en un iPhone.** No va en la IPA 0.21.0 (24).
- Límites: solo la energía, sin potencia, impuestos ni bono social. Precios de la península.

## Pagar antes varios préstamos (28-dic-2026, hecho en el PC)
- Con dos préstamos o más, en «Préstamos e hipotecas» sale una tarjeta: se escribe un extra al mes y dice cuánto se ahorra y cuándo se termina, empezando por el más pequeño o por el de más interés. No guarda ni paga nada, y avisa de que no lleva las comisiones del banco.
- `data/PayoffPlan.kt` usa el interés mensual del cuadro de siempre. `PlanDeudasTest` 6 de 6: sin extra da los mismos meses e intereses que el cuadro, y un caso hecho a mano. `PlanDeudasPantallaTest` 4 de 4, a 320 y 430 y con letra al 200 %.
- Límites: no lleva los cambios de tipo futuros (lo dice), y las deudas entre personas no entran. Sin probar en un iPhone. No va en la IPA 0.21.0 (24).

## Caducidades de los documentos en el calendario de AllThis (28-dic-2026, hecho en el PC)
- El día que caduca un documento sale en mes, semana, día y agenda, y al tocarlo se abre. Antes solo llegaba al Calendario de Apple. Con Documentos cerrada no sale. Los de la bóveda no salen.
- `CalendarioCaducidadesTest`: 2 de 3 fallaban antes; ahora 3 de 3. Repetidas 9 clases de agenda, calendario y arquitectura, bien.
- No va en la IPA 0.21.0 (24).
- iOS 27.0, segundo intento de 52259231888: GitHub volvió a no tener un Mac libre y no empezó. No se repite por ahora.

## IPA 0.21.0 (24) hecha: 52259231888, commit `c228412` (28-dic-2026)
- 43.798.946 bytes, SHA-256 `7861b2bd835bc258e82021f566879bca766e2d91fd5041693b4e1be3b39c1d40`, igual al publicado por la ejecución. Contenido revisado: versión, iOS 17.0 como mínimo, arm64, sin firmar, sin código de pruebas ni claves. Sin publicar.
- `pantalla` (iOS 26.5), 5 de 5: color exacto con y sin ajustes (diferencia máxima 3 de 255), orientación, tildes y las 3 de hojas.
- Entre `a1eb75c` (todas las pruebas del PC) y `c228412` solo cambian este archivo y `VideoCheck.kt`, que no va en la IPA.
- `simulador` (iOS 27.0): no empezó, GitHub no tenía un Mac libre. **iOS 27.0 y el recorrido completo de la app siguen sin comprobar con esta versión.**
- **Sin probar en un iPhone:** vídeo real, sobre todo HDR; fluidez; exportar.

## Prueba más estricta en iOS 26.5: 52248110264 (28-dic-2026)
- El primer intento no llegó a empezar: GitHub no tenía un Mac libre. En el segundo pasaron 4 pruebas de 5.
- **Tildes, fallo confirmado:** iOS devuelve «Nómina» con la tilde separada aunque se guarde junta. Con el arreglo de `6443b5c`, CleanThis lo reconoce como el mismo archivo.
- `testElColorNoGiraElVideo` falló en 3 comprobaciones de contraste e intensidad (hasta 9 de 255). **La cuenta mal hecha era la de la prueba:** usaba valores de pantalla (sRGB) y los ajustes actúan sobre los guardados (Rec. 709). Rehecha con los 60 valores medidos, la diferencia máxima es 3. El motor no se ha cambiado; el margen de la prueba baja de 8 a 5.
- Límite: por esa misma razón, un ajuste en un vídeo puede quedar unos pocos puntos distinto que en una foto.

## Todas las pruebas del PC antes de la IPA 0.21.0 (24) (28-dic-2026)
- **Commit `a1eb75c`: 241 clases descubiertas y ejecutadas, 3.370 pruebas, 3.368 bien, 0 mal, 2 omitidas:** `BuscadorArchivosTest.redReal` (necesita internet) y `RecorridosTest.archivosReales` (necesita archivos reales). Incluye las de desbloqueo y privacidad. Alcance: `desktopTest` de `ios-shared`.

## CleanThis podía tirar documentos en uso (28-dic-2026, hecho en el PC)
- **Fallo real, reproducido:** CleanThis solo protegía notas de voz, escaneos y PDF propios. Los archivos de Documentos, las fotos de cuentas atrás y aparcamientos y la foto de perfil se podían elegir, y «Buscar duplicados» marcaba el documento guardado si había una copia más antigua. Iban a la papelera de AllThis, de donde se pueden restaurar a su sitio.
- Arreglo: `CleanThis.inUse` usa la misma lista que la copia de seguridad (`IPhoneBackup.filePaths`).
- Sospecha S5, reproducida y corregida: con Documentos cerrada, CleanThis enseñaba los nombres de sus archivos, también en la papelera y en los temporales de compartir. Los de la bóveda no se enseñan nunca ahí.
- `LimpiezaEnUsoTest`: 4 de 4 fallaban antes; ahora 6 de 6. Las dos últimas (tildes y archivos recién creados) se escribieron con el arreglo ya hecho: no se ha visto su fallo.
- Revisión independiente: 1 alta sin confirmar y 3 medias. Corregidas: las tildes se comparan igual aunque iOS las devuelva separadas, no se puede elegir lo recién creado ni lo que se está compartiendo, y con alguna sección cerrada no se enseña ningún nombre de los temporales.
- Quedan así a propósito: las descargas de File Finder y lo de «Recibido» se pueden elegir y restaurar. La copia de un archivo elegido hace más de una hora también.
- S4 (algo recibido con la app bloqueada se copia a «Recibido»): mirado en el código, es a propósito y no enseña nada. S6 (certificado del televisor, como hace adb): leído, sin comprobar.

## Vídeo: poner color lo aclaraba (28-dic-2026)
- **Fallo real, confirmado en 52231590266** (iOS 26.5 simulado, `79904fb`): con el compositor propio y todos los mandos a cero, el brillo guardado en el archivo pasaba de 109 a 124, y lo mismo en la vista previa. Está en las IPA 0.18.0, 0.19.0 y 0.20.0. En esa ejecución las comprobaciones de orientación y las tres pruebas de hojas pasaron; solo falló el tono.
- Arreglo: el compositor trabaja sin gestión de color de Core Image (`NSNull` en el fotograma y en el contexto, destino sin espacio de color). Los ajustes actúan sobre los valores Rec. 709 que entrega AVFoundation.
- La prueba compara ahora también rojo, verde y azul en cinco sitios, y añade un vídeo etiquetado como Rec. 709.
- **Demostrado en el simulador (iOS 26.5), 52239102483, commit `9356658`:** con los mandos a cero, brillo guardado 109 y 108 (antes 109 y 124), luz 118 y 118, y los mismos rojo, verde y azul con un margen de 1, en la vista previa y exportado, en tres vídeos. `testElColorNoGiraElVideo`, `testEnPantallaNoSeGira` y las 3 de `SheetLockTests`, bien.
- Tras la revisión, la prueba añade un vídeo con matriz 601 y compara los ajustes de verdad (con y sin tabla de color) con la cuenta común.
- **Pendiente:** un vídeo real (también HDR) en un iPhone.
- iOS 27.0 en GitHub se atascó dos veces sin ejecutar ninguna prueba (52199583273 y 52219325367): la 0.20.0 no está comprobada ahí.

## 28-dic-2026 · El simulador de iOS 27.0 se atasca; el tono se mide en iOS 26.5

- Ejecución 52219325367, commit `04a0965`. `pantalla` (iOS 26.5): PASA por segunda vez, con el mismo resultado.
- `simulador` (iOS 27.0): se atascó otra vez al abrir la app, antes de cualquier prueba, y tardó 18 minutos en subir 100 KB. **No se ha comprobado nada en iOS 27.0 con la 0.20.0 (23).** Todo apunta a la máquina, sin demostrar; no se relanza igual.
- La medición del tono y las tres pruebas de hojas y bloqueo pasan a hacerse también en `pantalla`. Queda fuera el recorrido completo de la app.

## 28-dic-2026 · IPA 0.20.0 (23) hecha; el simulador de iOS 27.0, sin comprobar

- **IPA de la ejecución 52199583273, commit `f074769`:** 43.808.166 bytes, SHA-256 `17f57f50428e62880f49eb3f50ba683315006ed6db6548f217b3e53da8a290f6`. Versión, identificador, arm64 e iOS 17 como mínimo, bien; sin claves ni código de prueba dentro; sin firmar, como siempre. No publicada y **sin probar en un iPhone**.
- **`simulador` NO vale como comprobado:** agotó las 2 h 30 min. Xcode se quedó parado antes de la primera prueba y la máquina tardó 17 minutos en subir 521 bytes. No se ejecutó ni una prueba y no dice nada de la app. La causa no está demostrada; ese trabajo no esperaba a que bajara la carga y `pantalla` sí. Ahora espera igual. Las pruebas no cambian.
- Hojas, bloqueo y recorrido completo pasaron en ese simulador por última vez con la 0.19.0 (22) (52154209507).

## 28-dic-2026 · Vídeo en pantalla en VERDE, y una sospecha nueva: el tono

- **Ejecución 52199583273, commit `f074769`, trabajo `pantalla` (iOS 26.5): PASA.** Las cuatro escenas salen derechas sin color, con color, al quitarlo, al ponerlo otra vez y al recuperarse. Miradas a ojo las 20 fotos: al quitar el color vuelve exactamente la primera.
- La escena 0 (horizontal, sin girar) falla una vez con el compositor de Apple (-19230) y se ve con el propio: el cambio de compositor funciona. Las otras tres, 0 reintentos.
- **SOSPECHA, sin demostrar:** sin color, el mismo gris se ve a 108 con el compositor de Apple y a 127 con el propio. Poner color podría aclarar el vídeo además de lo pedido, también al exportar. Vendría de la 0.18.0 (21). La prueba solo pedía «más claro» y no lo vigilaba. Puede ser solo cómo lo enseña el simulador.
- `VideoCheck.kt` mide ahora los dos compositores sin ningún ajuste, en la vista previa y en el archivo, también el brillo guardado sin convertir. Compila (EXIT 0). PENDIENTE de ejecutar cuando acabe la IPA; no se toca el motor hasta medirlo.

## 28-dic-2026 · Batería entera antes de la IPA 0.20.0 (23)

- **Commit `6ba8821`: 240 clases descubiertas y ejecutadas, 3.364 pruebas, 3.362 bien, 0 mal, 2 omitidas.** Incluye las de desbloqueo y privacidad. La lista sale de las clases compiladas, no de un archivo escrito a mano. Alcance: `desktopTest` de `ios-shared`, en el PC.
- Omitidas: `BuscadorArchivosTest.redReal` (necesita internet) y `RecorridosTest.archivosReales` (necesita archivos reales que no se guardan aquí).
- Este commit solo añade esta nota. PENDIENTE: simulador, vídeo en pantalla e IPA en GitHub, y todo en un iPhone.

## 28-dic-2026 · Vista previa del vídeo: por qué fallaba siempre la primera escena

- Ejecución 52183399716, commit `3376121`, iOS 26.5, en ROJO. La app ya se abre. **Las escenas 1, 2 y 3 (vertical a 90°, horizontal a 270° y vertical en espejo) pasan enteras:** sin color, con color, al quitarlo y al recuperarse de un fallo provocado.
- Falla la 0 (horizontal, sin giro), las dos veces que se abrió: -19230 con el compositor de Apple, y repetir lo mismo tres veces no sirve. **No era cosa de la primera apertura**, como se dijo antes. Es la única que no hay que girar ni ajustar.
- **Corrección:** se dijo que en 52154209507 esa escena salió «derecha con color y al quitarlo». Las dos fotos son el mismo archivo: al quitar el color se quedó el último fotograma. Sin color no se ha visto nunca en ese simulador; con nuestro compositor, sí.
- Arreglo: si falla sin color con el compositor de Apple, la vez siguiente dibuja el nuestro, y al revés. Donde el de Apple funciona no cambia nada. La exportación no cambia. Kotlin para iPhone y simulador compila (EXIT 0).
- PENDIENTE: demostrarlo en el simulador y ver un vídeo horizontal sin color en un iPhone. No se sabe si allí falla; Bruno vio vídeos sin color en la 0.18.0 (21).

## 28-dic-2026 · Reglas: segunda revisión

- 1 alto, 5 medios y 7 bajos confirmados; atendidos todos. `ReglasTest` 39 y `ReglasPantallaTest` 18, bien. Con el código anterior, 12 de las 13 pruebas nuevas o cambiadas fallan; la otra vigila que una regla vacía no se tape.
- Alto: una regla a medio escribir seguía enseñando la categoría y el comercio después de cerrarse Finanzas. Ahora se tapa y al abrirla con Face ID sigue lo escrito.
- Lo deshecho no se repite aunque la tarea llevara meses atrasada, pase por la papelera o vuelva con una copia. Una copia en pausa no para las reglas de aquí. La pausa dice qué cuenta y qué no.
- 11 clases que usan esto (copias, bóveda, buzón, bloqueo, páginas), 144 pruebas, bien.
- Tercera revisión, sobre `f3d86ae`: vídeo sin hallazgos; en reglas, 1 medio y 2 bajos, arreglados con 3 pruebas que fallan con el código anterior. El medio lo metió la segunda ronda: con un buzón preparado, las reglas se miraban dos veces por visita y se superaba el tope. `ReglasTest`, 41 bien; Kotlin de iPhone compila (EXIT 0).
- Batería entera sobre `ba16f80`: 240 clases, 3.362 pruebas, 3.358 bien, 3 omitidas y 1 mal, `RegistrosTerceraTest.diaDelCalendarioSinTocarNoSeGuarda`: el 28 cae en la quinta semana, fuera de la ventana de prueba. Se corrige la prueba (`f3d86ae`); la app no cambia. Se repite entera sobre el commit final antes de la IPA.

## 28-dic-2026 · Revisión independiente de las reglas y de la vista previa del vídeo

- 0 críticos, 1 alto, 6 medios, 6 bajos y 2 sospechas; atendidos todos, con prueba donde el PC puede comprobarlo.
- Alto: deshacer «pasar a hoy» se volvía a hacer solo si entretanto se había vuelto a la app. Ahora la regla recuerda un mes las fechas de cada tarea pendiente.
- Reglas: las de una copia llegan apagadas a un iPhone con datos; con una sección cerrada no se ve ni lo que busca la regla; lo borrado definitivamente o pasado a la bóveda sale del historial, que se puede vaciar; deshacer no quita lo ya enlazado; los gastos del buzón cuentan en la misma vuelta.
- LÍMITE: proteger una sección después no borra lo que una regla sacó antes de ella; Ajustes dice cuántas cosas siguen a la vista.
- Vídeo: si iOS falla mientras la vista va a otro momento, vuelve a ese momento y no al de antes. La prueba en pantalla dice cuántas veces ha fallado iOS por su cuenta. PENDIENTE de ejecutar en el simulador con este commit.

## 28-dic-2026 · Reglas dentro de la app (punto 7 del plan del 22-dic)

- El apartado previsto «Reglas CUANDO · SI · ENTONCES» pasa a funcionar en el iPhone: `data/Rules.kt` (motor puro) y `ui/RulesScreen.kt`. Android no cambia.
- No repite: cada regla recuerda lo atendido y lo que crea lleva siempre el mismo identificador (tampoco vuelve lo que la persona borró y sigue en «Eliminados recientemente»). Lo anterior a encenderla no cuenta como nuevo.
- «Deshacer» solo devuelve lo que sigue como lo dejó la regla; lo tocado después se queda, y se dice.
- Si una sección que usa la regla está protegida con Face ID, la regla se para y su historial no enseña nombres hasta abrirla.
- No duplica las reglas de categoría por comercio de Finanzas, que ya existían.
- Evidencia en el PC: `ReglasTest` 24, `ReglasPantallaTest` 9, y las de arquitectura, copias, bloqueo, todas las pantallas y áreas, en verde; Kotlin de iPhone compila (EXIT 0). Capturas ficticias a 320/430 con letra al 100/150/200 % y en los 15 temas, fuera del repositorio.
- PENDIENTE: usarlo en un iPhone.

## 27-dic-2026 · Vídeo en pantalla: la app no llegó a abrirse

- Ejecución 52178035992, commit `e4e0655`, en ROJO: Xcode agotó su minuto para abrir la app y no hay ni una línea suya en el registro. No dice nada del arreglo de la vista previa, que sigue PENDIENTE de probar con el reproductor real.
- Causa probable, sin demostrar: máquina ahogada. Ahora se cierra Gradle tras compilar, se espera a que baje la carga y se abre la app una vez antes de la prueba. La prueba no cambia. A cambio, ya no se mide la primera apertura tras arrancar, que fue donde iOS falló al dibujar; ese aviso se provoca a propósito.

## 27-dic-2026 · La vista previa del vídeo podía quedarse en blanco sin decir nada

- Ejecución 52172047365, commit `a2480e9`, iOS 26.5, en ROJO. **En pantalla salen derechos, sin color, con color y al quitarlo:** vertical a 90°, horizontal a 270° y vertical en espejo. El horizontal normal salió derecho con color en 52154209507.
- La primera escena se quedó en blanco. El registro dice por qué: iOS no pudo dibujar (-19230, sin color, con el compositor de Apple) y avisó, pero la app lo trataba como «ha terminado». No se sabe por qué falla iOS; solo pasó en la primera apertura tras arrancar el simulador.
- **Es una debilidad de la app, también en la 0.19.0 (22).** Ahora prepara la vista otra vez en el mismo punto, hasta 3 veces, conservando el color; en segundo plano espera a volver. Si no puede, lo dice. No se ha visto en un iPhone.
- Pruebas: `VideoReintentoTest` (2) y 5 clases más, 66 en total, bien. Kotlin para iPhone y simulador compila (EXIT 0). La prueba en pantalla provoca ahora el aviso de iOS: PENDIENTE de ejecutar.
- El cierre de la app en la vuelta anterior no se ha repetido; su causa sigue sin demostrar.

## 27-dic-2026 · Simulador en verde y vídeo en pantalla, a medias

Ejecución 52154209507, commit `56bf353`. GitHub canceló varios intentos por falta de máquinas, sin empezar.

- **`simulador` (iOS 27.0), en VERDE:** 6 pruebas pasan y 1 se omite. Pasan la orientación con el compositor real, las tres de hojas (también la que se quedó colgada), «Alrededor» con 49 lugares y el uso completo. Omitida: vídeo en pantalla, por el error -12784.
- **`pantalla` (iOS 26.5), en ROJO, pero el vídeo se reproduce.** Vídeo horizontal: derecho con color y al quitarlo.
- La foto «sin color» salió en blanco: se hizo antes de que apareciera el primer fotograma. Ahora «LISTO» espera a que esté puesto (`readyForDisplay`, iOS 4).
- La app se cerró en la escena 1, mientras fabricaba el vídeo de prueba. Hipótesis, sin demostrar: la prueba añadía un fotograma con el grabador sin sitio. La exportación de la app sí lo comprueba. Ahora la prueba también, y se guarda el informe de cierre.
- Las escenas 1 a 3 (vertical, girado y en espejo) siguen SIN COMPROBAR en pantalla. La marca nueva `[ios-pantalla] ` lanza solo ese trabajo.

## 27-dic-2026 · IPA 0.19.0 (22): compilada y comprobada, sin probar en un iPhone

- Ejecución 52128297314, commit `1ae5f3e`: pruebas y IPA, bien; simulador, en ROJO por los tres casos anotados abajo. La orientación con el compositor real pasó.
- Comprobado en el archivo: 0.19.0 (22), `com.allthis.ios`, arm64, iOS 17 o posterior, Xcode 26.6 (SDK 26.5), sin firmar, 43,6 MB. Sin pantallas de prueba y sin claves de los formatos buscados.
- SHA-256 `56bfab58015ef73c154e2c7fc238130fd542540229a940c0b17a1f4d56db3f3a`.
- No se publica. **Falta Bruno:** cambiar el color de un vídeo real en su iPhone.

## 27-dic-2026 · Batería por descubrimiento sobre `0f1187f`

- 237 clases descubiertas y ejecutadas, todas con EXIT 0. 3.303 pruebas: 3.301 bien, 0 fallos, 2 omitidas, 0 ignoradas. Sin cambios sin guardar en `ios-shared`.
- Omitidas, con motivo: `BuscadorArchivosTest.redReal` (sale a internet) y `RecorridosTest.archivosReales` (necesita archivos reales).
- La primera pasada, sobre `1ceb836`, dio 1 fallo: `ArquitecturaTest`, porque la protección de documentos dependía del módulo de fotos. Corregido en `0f1187f` sin tocar la regla.
- Kotlin para iPhone y simulador compila en `0f1187f` (EXIT 0).
- Alcance: pruebas de PC de `ios-shared`. No incluye Android ni Swift. Nada de esto va en la 0.19.0 (22).

## 27-dic-2026 · Repaso antes de la siguiente IPA (hecho en el PC)

Revisión independiente de los documentos antiguos, las plantillas y el flujo: 0 críticos, 0 altos, 3 medios, 6 bajos. Corregidos:

- Ajustes prometía proteger todos los documentos, pero se quedaban fuera los antiguos de otros tipos (texto, zip, audio, sin extensión) y las fotos RAW. Ya entran.
- Si iOS abría la app con el iPhone bloqueado, no se repetía hasta cerrarla del todo. Ahora se intenta cada vez que se vuelve, hasta acabar. Si algo falla, Diagnóstico lo dice.
- El simulador avisa si el vídeo en pantalla queda sin comprobar, y publicar exige también el trabajo `pantalla`.
- Pruebas más estrictas: la caja entera del texto cabe en su placa y la búsqueda de plantillas da la lista exacta. El teléfono de ejemplo es 000 000 000.
- Cinco clases afectadas, 38 pruebas, bien. Kotlin para iPhone y simulador compila (EXIT 0). El Swift no se ha compilado. La protección real solo se ve en un iPhone.

## 27-dic-2026 · Resultado del simulador para la 0.19.0 (22)

Ejecución 52128297314, commit `1ae5f3e`. El trabajo del simulador acabó en ROJO. Siete casos:

- **PASAN:** `testElColorNoGiraElVideo` (compositor real; segunda vez), `testVistaPreviaProtegidaSeCierraAlSalir`, `testCompartirProtegidoSeCierraAlVolver` y `testUsoCompleto`.
- **`testZAlrededorConRedReal`, fallo de la prueba:** el vídeo enseña la app bien, con unos 50 lugares de Mapas de Apple. La prueba subía 12 veces como mucho y no llegaba al principio. Ahora, hasta 40; exige lo mismo.
- **`testSinProteccionSigueAbierta`, sin resultado válido:** la comprobación ya había pasado; la captura de pantalla de después tardó unos 850 s y agotó el plazo. Causa sin conocer. No se ha cambiado: hay que repetirla.
- **`testEnPantallaNoSeGira`, sin conclusión:** error -11800 / -12784, también sin color. En el foro de Apple hay un caso con los mismos códigos (hilo 837179): montaje con compositor propio, falla con Xcode 27 y va con el 26. Encaja, pero no demuestra que sea la misma causa.
- Para salir de dudas, el trabajo nuevo `pantalla` hace esa prueba en iOS 26 y no admite que se omita. En iOS 27, solo ese error sale como omitida y «SIN COMPROBAR».
- Los cambios de las pruebas están **PENDIENTES de ejecutar** en un Mac. **La vista previa en un iPhone con iOS 27 no se ha comprobado.**

## 27-dic-2026 · Catálogo creativo, entrega 5: plantillas ilustradas (hecho en el PC)

- 22 plantillas propias en `data/DesignTemplatesArt.kt`, repartidas en las ocho categorías. Ahora son 54.
- Pasan las reglas de las antiguas en 8 combinaciones y 21 estilos propios: caben, se leen, no se pisan y aguantan textos largos. `DisenoPlantillasArteTest` añade: los dibujos existen y no se deforman, ningún texto va suelto sobre un motivo o un dibujo, y se guardan y se abren iguales.
- Hojas revisadas a ojo en dos combinaciones; tres retoques. 10 clases que usan plantillas, 130 pruebas, bien.
- NO va en la 0.19.0 (22). Sin probar en simulador ni en un iPhone. No es paridad con Canva.

## 27-dic-2026 · Protección para los documentos ya guardados (hecho en el PC)

- Al abrir la app, `OldFiles` pone la protección completa de iOS a los documentos, fotos y archivos de la bóveda guardados con versiones anteriores. No mueve ni reescribe nada. Con el iPhone bloqueado espera a otra vez.
- Fuera, a propósito: descargas, notas de voz, vídeos, copias y los buzones de los atajos.
- Prueba con archivos ficticios: cuáles sí, cuáles no, contenido intacto, iOS que no deja con uno y iPhone bloqueado. Fueron bien 10 clases (3 del cambio y 7 que usan ese código). Kotlin para iPhone y simulador compila (EXIT 0).
- **NO va en la 0.19.0 (22)**, que ya se estaba compilando. Sin probar en un iPhone.

## 27-dic-2026 · Versión de prueba 0.19.0 (22): preparación

- Batería por descubrimiento sobre `4bf02d8`, sin cambios sin guardar: 236 clases descubiertas y ejecutadas, todas con EXIT 0. 3.298 pruebas: 3.296 bien, 0 fallos, 2 omitidas, 0 ignoradas.
- Omitidas, con motivo: `BuscadorArchivosTest.redReal` (sale a internet) y `RecorridosTest.archivosReales` (necesita archivos reales).
- Alcance: pruebas de PC de `ios-shared`. No incluye Android ni Swift; Swift se prueba en el Mac de GitHub.
- Después de `4bf02d8` solo cambia este archivo. IPA y simulador, PENDIENTES. Sin probar en un iPhone.

## 27-dic-2026 · El color no gira el vídeo: demostrado en un Mac, no en un iPhone

- Ejecución 52115575262, commit `c83713c`, en ROJO por otras 3 pruebas.
- **Orientación, PASA:** `testElColorNoGiraElVideo`, 159 comprobaciones y 0 fallos con el compositor real de Swift. Horizontal y vertical, giros 0, 90, 180 y 270, espejo; tal cual, girado, ampliado y con bandas. Con color, sin color y al quitarlo: misma orientación, encuadre y medidas, en los fotogramas del montaje y en lo exportado. Con el ajuste antiguo sale del revés, como en el iPhone de Bruno.
- **Vídeo en pantalla, ROJO y sin conclusión:** el reproductor del simulador no carga el montaje ni sin color. La app no guardaba el motivo; ahora apunta el código del error en el registro técnico y la prueba lo enseña.
- **Vista previa protegida, ROJO por la prueba:** el documento se cierra y su copia se borra. La pantalla de prueba volvía a abrirlo sola y contaba además la copia de la prueba anterior: la captura dice 1 y un segundo después 2. Ahora lo abre un toque, una vez, empieza sin copias y exige que la copia se haya creado.
- **Sin nada protegido, ROJO por la prueba:** la app tardó 35 s en arrancar y la hoja ya tapaba el texto buscado. La abre el mismo toque.
- **Compartir protegido, PASA.**
- El resto de la ejecución, PASA: `testUsoCompleto` y `testZAlrededorConRedReal`, 2 de 2.
- Las tres pruebas corregidas están PENDIENTES de ejecutar. **Nada de esto está validado en un iPhone.**

## 27-dic-2026 · Batería por descubrimiento sobre `451bbbd`

- 235 clases descubiertas en lo compilado y ejecutadas, todas con EXIT 0. 3.293 pruebas: 3.291 bien, 0 fallos, 2 omitidas, 0 ignoradas.
- Omitidas: `BuscadorArchivosTest.redReal` (sale a internet) y `RecorridosTest.archivosReales` (necesita archivos reales).
- Alcance: solo las pruebas de PC de `ios-shared`. No cuenta Android ni Swift. Hay código posterior: se repite sobre el commit final antes de la IPA.

## 27-dic-2026 · Privacidad: segunda entrega (hecho en el PC)

- Los archivos que creas o eliges (escaneos, PDF, fotos, contactos, códigos QR, tiques por leer) llevan la protección completa de iOS. Los vídeos, las descargas y las notas de voz no, a propósito: siguen con la pantalla bloqueada.
- El Asistente con un modelo de tu red no sigue redirecciones: el texto no acaba en otro servidor. `Http.request` no cambia.
- Una copia comprimida que declara un tamaño imposible se rechaza antes de reservar memoria.
- Textos exactos sobre la copia del iPhone en iCloud y el uso de la ubicación.
- Pruebas: `PrivacidadRestoTest` (3) y 13 clases que usan ese código, 251 en total, bien. Kotlin para iPhone y simulador compila (EXIT 0). La protección con el iPhone bloqueado solo se puede comprobar en un iPhone.
- Revisión independiente de lo pendiente: 0 críticos, 0 altos, 3 medios, 5 bajos. Corregidos: Ajustes prometía cifrado para todo (ahora dice qué queda fuera), el buzón del coche guardaba sin proteger lo ilegible, una prueba no detectaba si se volvía a seguir redirecciones, la memoria al abrir un ZIP (tope de 512 MB por entrada), los avisos si iOS no aplica la protección, y los textos sobre motivos de varios tonos.
- Una foto o un QR que se comparten nada más hacerlos usan `completeUnlessOpen` (iOS 5): si la otra app ya los leía al bloquear, puede acabar. Sin probar en un iPhone.
- **Pendiente:** los documentos guardados con versiones anteriores no cambian de protección; solo los nuevos.

## 27-dic-2026 · Catálogo creativo, entrega 4: fondos y textos (hecho en el PC)

- 25 motivos y texturas, 28 fondos hechos y 32 composiciones de texto. Todo propio, dibujado por cálculo; inventario en `docs/IOS_CATALOGO_CREATIVO.md`.
- `DisenoFondosTest`, 11 pruebas: cada motivo se ve y sale igual al exportar, texturas sin junta, cada composición en 8 combinaciones y 4 fondos (cabe, se lee, no se sale de su placa) y las placas no se confunden con el fondo. Capturas revisadas a 320 y 430 con letra al 100 y 200 %, en un tema claro y uno oscuro.
- Las capturas enseñaron defectos que las pruebas no veían (rayas finas estiradas, texto fuera de su placa, placas del color del fondo, degradado cortado en las muestras). Corregidos y con prueba.
- Una revisión independiente de las entregas 1 a 3 encontró fallos ya corregidos: versión del formato (6 en diseños, 2 en fotos), sombra de algo desenfocado, contorno por dentro, esquinas tapadas por el marco, margen de «Señal rota», estilos antiguos.
- Kotlin para iPhone y simulador compila (EXIT 0). Sin probar en simulador ni en un iPhone. La legibilidad se calcula con el color del fondo de la página, no con una foto que haya debajo.
- Repaso tras otra revisión independiente (0 críticos, 0 altos, 4 medios, 4 bajos): el motivo no desaparece al cambiar de color, las muestras llevan el fondo entero, las texturas grandes salen suaves, el tamaño mínimo no bloquea la app, los estilos guardan los efectos y un proyecto de foto dice qué versión necesita. `DisenoFondosTest` pasa a 13 pruebas.
- Con un motivo de mucho contraste, como estrellas doradas sobre noche, ningún color se lee sobre todo a la vez. Se garantiza sobre el fondo liso y se elige el mejor posible sobre el motivo.

## 27-dic-2026 · Corrección: lo que se llamó «batería completa» no lo era

- Las pasadas de los días 22 a 27 de diciembre usaban una lista de clases escrita a mano. Llegó a 117 y dejaba fuera 114, entre ellas las de desbloqueo y privacidad. Donde este archivo dice en esas fechas «batería completa», «113 clases» o «105 de 105», se lee «todas las de la lista».
- Las 114 se han ejecutado sobre el código de `6ca3ce1`: 110 bien y 4 con 5 pruebas en rojo (`FormulariosTest`, `MapaElegirTest`, `RecargaFiltrosTest`, `RecordsTest`). No era un fallo de la app: las listas habían crecido y esas pruebas buscaban algo que ya no estaba a la vista. Ahora se desplazan hasta ello y comprueban lo mismo; pasan.
- Desde ahora las clases se descubren en lo compilado, y se anotan el commit, los fallos y las omisiones. Pendiente de pasar entera antes de otra IPA.

## 27-dic-2026 · Catálogo creativo, entrega 3: efectos y marcos de foto (hecho en el PC)

- 27 filtros (antes 8), 17 luces y texturas, grano y 10 marcos (`data/PhotoFx.kt`, `ui/PhotoFxPanel.kt`). Se dibujan con cálculo propio: sin imágenes de terceros y con el mismo código en la vista previa, la exportación, el PC y el iPhone.
- `EditorEfectosTest` (9 pruebas) y `EditorEfectosPantallaTest` (4): vista previa igual que el archivo, un paso por cambio y deshacer, grupos, y todo a la vista a 320 y 430 con letra al 100, 150 y 200 %. Repetidas las clases del editor de fotos y del color del vídeo, sin fallos. Kotlin para iPhone y simulador compila.
- Cálculo de efecto, grano y marco en una foto de 12 megapíxeles, en este PC: entre 0,7 y 1,1 s. En un iPhone, sin medir.
- Límites: el marco tapa el borde de la foto; en un vídeo solo se aplican los filtros, no las luces, el grano ni los marcos; si la foto tiene el fondo quitado, el efecto y el marco también se recortan. Sin probar en un iPhone.

## 27-dic-2026 · Catálogo creativo, entrega 2: efectos de los objetos (hecho en el PC)

- Sombra, resplandor, contorno por fuera y desenfoque en textos, formas, dibujos y fotos del estudio de diseño (`data/DesignEffects.kt`, `ui/DesignEffectsPanel.kt`, `ui/EffectPaint.kt`). Las medidas van en proporción al objeto: al ampliarlo, crecen con él.
- `DisenoEfectosTest`, 8 pruebas sobre los puntos pintados: dirección de la sombra con giro y espejo, bordes sin corte, contorno en las 38 formas y en los tres tipos de dibujo, texto a media opacidad, tamaño al 200 %, límites, estilos, exportar y panel con deshacer.
- Kotlin para iPhone y simulador compila. El difuminado lo hace Skia, que en el iPhone usa la gráfica: aspecto y fluidez al arrastrar, sin probar allí.
- Con varios objetos elegidos, los efectos solo se ponen a la vez desde un estilo guardado, y no en las fotos.

## 27-dic-2026 · Catálogo creativo, entrega 1: elementos (hecho en el PC)

- Bruno reclama un catálogo como el de Canva. La IPA 0.18.0 solo tiene 6 formas y ningún dibujo. Inventario, procedencia y licencias: `docs/IOS_CATALOGO_CREATIVO.md`.
- 38 formas, 282 pegatinas, 188 iconos y 32 ilustraciones en la pantalla nueva «Elementos» (`ui/DesignArtScreen.kt`, `data/DesignArt.kt`).
- `DisenoDibujosTest`, 13 pruebas: se leen los 502 dibujos, ninguno sale vacío ni repetido, búsqueda, guardar, deshacer, espejo, colores, opacidad, catálogo que no se abre, dibujo desconocido, y el archivo exportado igual que lo pintado. Las 9 clases anteriores del estudio, bien. Capturas revisadas a 320 y 430 con letra al 100 y 200 %, y en un tema oscuro.
- `DisenoMiEstiloTest`: la regla «las esquinas quedan fuera» solo vale para las 6 formas antiguas; las nuevas se comparan con lo pintado, punto por punto, en la clase nueva.
- Kotlin para iPhone y simulador compila. Sin probar en simulador ni en un iPhone.
- Sigue: efectos de los objetos, efectos y superposiciones de fotos, fondos y composiciones de texto. No es paridad con Canva.

## 27-dic-2026 · Vídeo del revés: resultado en el iPhone simulado

- Ejecución 52092848130, en ROJO: 14 fallos, todos de la vista previa.
- **Causa demostrada:** con el ajuste antiguo de Core Image (`flipped=false`) el fotograma sale del revés; con el nuevo, derecho.
- **Exportar, bien en lo probado:** 7 casos (horizontal, giros 0 y 90), con y sin color, misma orientación, encuadre y medidas.
- **Vista previa, sin demostrar:** la prueba no recibió ninguna imagen, tampoco sin color. Al enganchar la lectura de fotogramas, el reproductor del simulador da el error -12784. Por eso tampoco llegaron a probarse 180, 270, espejo ni los vídeos verticales.
- La prueba ahora saca el fotograma del mismo montaje y compositor que lleva el reproductor (`AVAssetImageGenerator.videoComposition`, iOS 4). Otra prueba nueva hace fotos de la vista previa del editor en pantalla, con 4 vídeos, sin color, con color y al quitarlo. PENDIENTE de ejecutar.
- Sin probar en un iPhone.

## 27-dic-2026 · Seguridad y privacidad: primera entrega (hecho en el PC)

Revisión independiente de solo lectura: 14 fallos y 6 sospechas. Ninguno se da por cierto solo por leerlo.

| Hallazgo | Impacto | Estado |
|---|---|---|
| 1. Documento a la vista tras el bloqueo | Alto | Reproducido y corregido (entrada siguiente) |
| 2. El .ics exportado lleva lo protegido | Medio | Reproducido y corregido |
| 3. Suscripciones enseña movimientos de Finanzas cerrada | Medio | Reproducido y corregido |
| 4. Documentos y escaneos cerrados se abren desde otra sección | Medio | Reproducido y corregido en multa, pedido y escaneos. El botón del 10-T lleva el mismo arreglo, sin prueba propia |
| 5. Algunos archivos sin la protección completa de iOS | Medio | Pendiente. Solo leído: se comprueba en un iPhone |
| 6. Una copia preparada puede señalar la bóveda o los datos | Medio | Reproducido y corregido. Que una carpeta no cuente como archivo solo se puede probar en iOS |
| 7. ZIP descifrado que se queda en tmp | — | Descartado: `MainViewController` ya llama a `BlockRestore.sweepTemp()` al arrancar |
| 8. Copias temporales de archivos elegidos | Bajo | Pendiente. Solo leído |
| 9. El número de un elemento de la bóveda se usa como ruta | Bajo | Reproducido y corregido |
| 10. Avisos de gasto ilegibles sin caducidad | Bajo | Pendiente. Solo leído |
| 11. Fórmulas en dos CSV | Bajo | Reproducido y corregido |
| 12. Fichajes cerrados pasan a Trabajo | Bajo | Reproducido y corregido |
| 13. «Solo en este iPhone» no menciona la copia de iCloud | Bajo | Pendiente. Solo leído |
| 14. El texto del permiso de ubicación se queda corto | Bajo | Pendiente. Solo leído |
| Sospecha: Face ID que responde tarde | Medio | Reproducida y corregida (entrada siguiente) |
| Otras 5 sospechas | Bajo | Sin comprobar |

- Pruebas: `SeccionesCerradasTest` fallaba en 9 de 9 antes del arreglo; ahora 9 de 9. Se repitieron las clases de agenda, finanzas, trabajo, compras, documentos y copias. Una detectó que mi primera regla habría dejado fuera, al restaurar, documentos sin extensión; se cambió. iPhone compila la parte Kotlin (EXIT 0). Falta la batería completa con todo junto.
- Otra lectura independiente (27-dic) encontró 7 huecos en estos arreglos. Los 7 se reprodujeron con una prueba que fallaba y se corrigieron: una carpeta entera pasaba por documento al restaurar una copia cifrada (al borrarlo se habría perdido), justificante de una ausencia, movimiento enlazado a un pedido, nota de una ausencia protegida en el CSV, comillas que escondían una fórmula, ajustes `.json` señalados desde una copia y la bóveda que se cierra mientras descifra. `SeccionesCerradasTest` 15 de 15 y `HojasBloqueoTest` 10 de 10.
- (Corrección del 27-dic: era una lista a mano, no todas las clases.) La batería completa pasó antes de estos últimos cambios (113 clases, 1.830 pruebas). Después se han repetido 36 clases afectadas; hay que volver a pasarla entera antes de la próxima IPA.
- Decisiones y límites: con algo protegido, la hoja de compartir se cierra al volver aunque lo compartido no lo estuviera (se puede perder un correo a medias). Mientras tanto se puede ver en el selector de apps si «Ocultar en el selector» está apagado.

## 27-dic-2026 · Documentos a la vista tras el bloqueo (hecho en el PC; prueba en el simulador pendiente)

- La vista previa y la hoja de compartir son de iOS y quedan por encima de nuestra pantalla de bloqueo. `data/SystemSheets.kt` decide cuándo cerrarlas, y todas las hojas de compartir salen ahora de `SystemSheetsIos.kt`.
- La vista previa se cierra al salir. La de compartir, al volver: cerrarla antes podría cortar un guardado.
- Con «Volver a bloquear tras…» se decide al volver, según el tiempo fuera.
- `SheetGuard.intime` descarta un «sí» de Face ID pedido antes de salir, en todos los sitios que lo piden.
- Pruebas: `HojasBloqueoTest` fallaba en 6 de 9 antes del arreglo; ahora 9 de 9. Repetidas 21 clases de bloqueo, bóveda y archivos, todas bien. iPhone compila la parte Kotlin (EXIT 0).
- `SheetLockTests.swift` abre las hojas reales de iOS con un documento ficticio. **Sin ejecutar todavía.**
- **Límites:** los selectores de fotos, archivos y contactos, la cámara y el escáner no se cierran: enseñan cosas de iOS, no de AllThis. **Sin probar en un iPhone:** Face ID real y la miniatura del selector de apps.

## 27-dic-2026 · Vídeo del revés al cambiar el color (arreglo escrito; prueba en Mac pendiente)

- Fallo visto por Bruno en la IPA 0.18.0 (21).
- Causa probable: `VideoPaintIos.kt` pedía a Core Image `flipped = false`. Según la cabecera de Apple (`CIRenderDestination.h`), así la primera fila de memoria es la de abajo; en un fotograma es la de arriba. Sin color no pasa porque pinta el compositor de Apple. Ahora es `true`.
- Prueba nueva con el compositor real (`VideoCheck.kt`, `VideoCheckView.swift`, `VideoColorTests.swift`), solo en la app del simulador; la IPA no la lleva. Vídeos con «ARRIBA» y cuatro esquinas distintas, en horizontal y vertical, giros de 0, 90, 180 y 270, espejo y un archivo sin desplazamiento. Compara sin color, con color y al quitarlo, en vista previa y exportado, y mide también el valor antiguo de `flipped` para demostrar la causa.
- **Pendiente:** ejecutarla en el Mac de GitHub y probar un vídeo real en un iPhone.

## 27-dic-2026 · Menús y recorridos (hecho en el PC)

- `MedidaMenusTest` abre 495 pantallas y mide títulos, papeles para VoiceOver, tamaño de lo que se toca y palabras partidas, a 430 y 320 puntos y con letra al 200 %. La medida de «antes» era algo menos exigente que la de «después».

| Qué se mide | Antes | Después |
|---|---|---|
| Pantallas sin título | 479 | 0 (64 más son combinaciones que la app nunca abre) |
| Cosas que se tocan sin decir qué son | 1.651 | 0 (2 son del mapa de prueba del PC) |
| Difíciles de acertar a 430 | 47 | 0 (3 son del mapa de prueba del PC) |
| Difíciles de acertar a 320 | 155 | Solo los días de los calendarios: 36–39 puntos de ancho por 44 de alto, porque son 7 columnas |
| Palabras partidas con letra al 200 % | 167 | 19, apuntadas una a una en la prueba |

- Revisión independiente: 1 grave, 7 medianos y 5 leves. Corregidos, salvo lo de «Límites». Los arreglos no han tenido otra lectura.
- Pruebas: iPhone compila la parte Kotlin (EXIT 0), 111 clases y 1.812 pruebas en el PC. La última batería dio 110 de 111: en «PDF e imágenes» el aviso «Escribe páginas entre 1 y 3» quedaba fuera de la pantalla. Ahora sale fijo arriba; se repitieron las 6 clases afectadas y la compilación de iPhone, todo bien. La app de Android compila (`:app:assembleDebug`, EXIT 0); no se ha probado en un móvil. Fallos provocados: 25; 24 detectados (uno tras añadir su prueba) y 1 que no cambia nada.
- Capturas ficticias: 252. Miradas Inicio y Agenda en los 15 temas y una selección a 320 y 430 con letra al 100 y 200 %. Las del 150 % están hechas, pero no se han mirado.
- **Límites:** la primera vez, una palabra larga puede verse un instante antes de encogerse. Algunas filas son un poco más altas. Queda por comprobar en Android si la pantalla de sección cerrada se mete bajo las barras del sistema.
- **Sin probar en un iPhone:** VoiceOver, el tacto y la letra grande de iOS.
- Sigue: seguridad defensiva y privacidad.

## 27-dic-2026 · Vista de tabla de solo lectura (hecho en el PC)

- Aporte de la propuesta «Qotion»: otra vista sobre los mismos datos, sin copiarlos. Solo se guarda qué vista se prefiere. Sin servidor ni servicios nuevos.
- No la tienen los días del ciclo, el aparcamiento ni la ficha de emergencia.
- Revisión independiente: 0 graves, 4 medianos y 8 leves. Corregidos los 4 medianos y 7 leves. Una segunda lectura dio 4 leves más, también corregidos.
- **Queda igual (leve):** al restaurar una copia hecha con la tabla puesta, vuelve la tabla aunque después se eligiera la lista. El tablero ya lo hacía. No afecta a los registros.
- **Límite:** al ordenar por cantidad solo se igualan gramos, kilos y litros; otras unidades van por su número.
- Pruebas: iPhone compila la parte Kotlin (EXIT 0), 110 de 110 clases y 1.805 pruebas en el PC. Capturas ficticias en los 15 temas y a 320 y 430 puntos con texto al 100, 150 y 200 %. Los 4 últimos arreglos son posteriores a esa batería: después se repitieron las 11 clases que usan estas listas (TablaTest, 12 pruebas) y la compilación de iPhone, todo bien. Fallos provocados: 33. Uno no se nota (ordenar importes por su texto da el mismo orden). Los 4 últimos arreglos tienen pruebas, pero no se han provocado fallos en ellos.
- **Sin probar en un iPhone:** el gesto de deslizar a los lados y VoiceOver.

## 27-dic-2026 · Asistente, diseño, ciclo, equipos, permisos y editores conservan lo escrito (hecho en el PC)

- Revisión independiente: 0 graves, 3 medianos y 5 leves, todos corregidos. Los arreglos no han tenido otra lectura.
- **A propósito no se conservan:** los permisos por confirmar, «Pagos que faltan» y «Deshacer» del ciclo. Si los datos cambian con la pantalla tapada, se podría apuntar algo dos veces o pisar un cambio.
- Pruebas: iPhone compila la parte Kotlin (EXIT 0), 109 de 109 clases y 1.794 pruebas en el PC. En la primera pasada falló ArquitecturaTest porque se añadió código del bloque siguiente a mitad; repetida solo con este, bien. Fallos provocados: 95. En 21 las pruebas no notan nada: casi todos son avisos y opciones menores de los editores que no se comprueban uno a uno.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** el modelo de IA real, los permisos de iOS, un TV real, Face ID y VoiceOver.

## 27-dic-2026 · CleanThis, Limpiar Fotos y Foto a realidad conservan lo elegido (hecho en el PC)

- Revisión independiente: 2 graves, 4 medianos y 3 leves. Corregidos 8. Los arreglos no han tenido otra lectura.
- **Queda sin corregir (leve):** el análisis de Fotos sigue al salir de la pantalla. Si después borras en Fotos justo la foto que se iba a conservar, AllThis podría ofrecer borrar las copias que quedan. iOS pide confirmación y se pueden recuperar 30 días.
- Pruebas: iPhone compila la parte Kotlin (EXIT 0), 108 de 108 clases y 1.773 pruebas en el PC. Después se añadieron 2 pruebas más a BloqueoLimpiezaTest (21, todas bien). Fallos provocados: 64; al principio 9 no se detectaban. En 4 no cambia nada visible; para los otros 5 se añadieron comprobaciones, que pasan, pero no se ha vuelto a provocar el fallo.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** Fotos y su permiso, cámara, lectura de texto, Face ID y VoiceOver.

## 27-dic-2026 · A mi alrededor, Transporte, File Finder e IPTV conservan lo escrito (hecho en el PC)

- Primero se probó el fallo: las 11 pruebas iniciales fallaban.
- Revisión independiente en dos vueltas: 0 graves, 9 medianos y 10 leves. Corregidos, salvo una excepción aceptada: la vista previa de una lista IPTV sigue en memoria tras un bloqueo, con las claves tapadas en pantalla. Los últimos arreglos no han tenido otra lectura.
- Se descartó recordar «Buscar en esta zona del mapa»: al volver, el mapa se crea con el encuadre de lo buscado y el botón hablaría de otra zona.
- Pruebas: iPhone compila la parte Kotlin (EXIT 0), 107 de 107 clases y 1754 pruebas en el PC. Fallos provocados: de 121, las pruebas detectan 111; 8 se aceptan porque otra comprobación hace lo mismo o llegan demasiado tarde para reproducirlos, 1 era de un código que se ha quitado y 1 tiene prueba nueva sin volver a provocarlo. Una de esas pruebas encontró un fallo real, ya corregido: el mapa dejaba de refrescarse tras una actualización muy rápida.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** ubicación, mapa, red real, Face ID, cámara y VoiceOver.
- Sigue: los formularios que quedan (vídeos y fotos de CleanThis, acciones de foto, diseño, TV, automatizaciones, captura del banco, inicio, asistente, ciclo y calendario) y la tabla de solo lectura.

## 27-dic-2026 · Versión de prueba 0.18.0 (21)

- Reúne lo acumulado desde la 0.17.1 (20). Bruno autorizó subirla para compilar la IPA y probar en el iPhone simulado. No es una publicación.
- Es la primera vez que se compilan en un Mac `VideoPainter.swift` y el exportador de vídeo. Resultado del primer intento (commit 1ea63af, ejecución 52033205319):
  - Simulador (iPhone 18 Pro Max, Xcode 27.1): compila sin errores y pasan sus 2 pruebas completas. Que el exportador compile no dice que exporte bien: falta probarlo con vídeos reales en un iPhone.
  - IPA: falló. «The hosted runner lost communication with the server», tras 91 minutos enlazando Kotlin. Lo más probable es falta de memoria, sin demostrar: el registro se perdió. En las cuatro IPA anteriores que se han mirado ese paso tardó entre 54 y 99 minutos.
  - Segundo intento: optimiza por tamaño (`smallBinary`, experimental), devuelve memoria sin usar, apunta la memoria cada 2 minutos y limita el paso a 115 minutos. La app puede ir algo más lenta: hay que mirarlo en el iPhone.
  - Resultado del segundo intento (commit 3bb66c0, ejecución 52045489449): falló. «The action 'Enlazar el framework de Kotlin antes de Xcode' has timed out after 115 minutes». La memoria aguantó (Java entre 6 y 8 GB, hasta 3 GB de intercambio) y el enlace seguía trabajando. No se llegó a compilar Swift ni a crear la IPA.
  - Tercer intento: hasta 240 minutos para ese paso y 330 para el trabajo (gratis en un repositorio público), y el registro dice cuánto tarda cada fase del compilador.
  - Resultado del tercer intento (commit 78ce925, ejecución 52059498388): falló a los 6 minutos, antes de enlazar, por la red de la máquina de GitHub: «Failed to connect to github.com port 443 after 75009 ms» mientras Homebrew compilaba XcodeGen. El cuarto usa el binario oficial de XcodeGen 2.49.1 con su huella comprobada y reintentos.
  - Resultado del cuarto intento (commit 974aa1c, ejecución 52061429291): el enlace de Kotlin terminó en 2 h 3 min y quedó guardado, pero la máquina de GitHub se perdió en el paso de Xcode a los 57 minutos («The hosted runner lost communication with the server»). Causa sin demostrar.
  - **Quinto intento (commit 01cc652, ejecución 52080981990): IPA creada.** Limita Xcode a 2 tareas a la vez y Gradle a 5 GB. Xcode tardó 19 minutos con un 86 % de memoria libre.
- **IPA comprobada en el PC:** 0.18.0 (21), `com.allthis.ios`, arm64, iOS 17 o posterior, 42.945.842 bytes, SHA-256 `53eec4f6bab162b19167d7cae4eb47d98939d768d308b51b805ac56d0c2870cb`. Sin firmar y sin archivos de claves. El código de la app es el mismo que pasó en el simulador. El artefacto «AllThis-ios» caduca el 10-ene-2027.
- **Sin validar en un iPhone.** No es una publicación. No incluye los menús y recorridos.

## 27-dic-2026 · Taller de red (CyberLab) conserva lo escrito (hecho en el PC)

- Primero se probó el fallo: las 13 pruebas iniciales fallaban.
- Las consultas sueltas terminan aunque la app se bloquee. Los análisis de la red (ping, ruta, puertos, latencia, Bonjour e inventario) se paran y lo dicen, porque iOS corta la red con la app en pausa.
- Revisión en dos vueltas: 4 graves, 6 medianos y 3 leves. Corregidos. Los últimos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila la parte Kotlin (EXIT 0), 106 de 106 clases y 1.727 pruebas en el PC. En la batería falló una prueba de la Agenda porque era domingo y el día siguiente caía bajo la ventana de prueba; la app estaba bien. Corregida la prueba y repetida su clase. Fallos provocados: van 101 de 151; 79 detectados a la primera, 15 tras reforzar las pruebas y 7 pendientes de reforzar.
- La prueba de la huella de un archivo falló una vez en las primeras 8 pasadas de la clase y ninguna en 240 sola. Causa sin conocer; si se repite, el fallo dirá qué se veía.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** red local real, Face ID, lector de códigos, selector de archivos y VoiceOver.
- Sigue: terminar la fase roja; A mi alrededor, Transporte, File Finder e IPTV; después, la tabla de solo lectura.

## 26-dic-2026 · Gasolineras, recarga y comparador conservan lo elegido (hecho en el PC)

- Primero se probó el fallo: 7 de las 8 pruebas iniciales fallaban.
- En el comparador cada petición lleva su número: manda lo último que se pide o se escribe, llegue cuando llegue lo anterior.
- En gasolineras, la descarga en curso se comparte y una vieja que falla no tapa la nueva. El criterio de 30 minutos no cambia.
- En iPhone cada foto elegida va a su propia carpeta temporal, que se quita con la última foto.
- Revisión en dos vueltas: 3 graves, 5 medianos y 6 leves, además de otros que ya existían. Corregidos. Los últimos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 105 de 105 clases y 1.706 pruebas en el PC. La batería completa (corrección del 27-dic: era una lista a mano, no todas las clases) dio 1.704; las 2 últimas se añadieron después y se pasaron con su clase. 79 fallos provocados: 62 detectados a la primera, 14 tras reforzar pruebas y 3 en código que sobraba o no compensaba, ya quitado.
- Prueba intermitente, explicada: en el PC, Compose avisa de los cambios desde otro hilo y la lista se quedaba a veces con el dato anterior (unas 44 de 240 repeticiones con el equipo cargado). En un solo hilo, como en el iPhone, 0 de 240. Esta clase usa `enUnHilo`; las demás clases siguen como estaban y podrían tener el mismo problema.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** ubicación real, cámara, fotos de iCloud, borrado de las carpetas temporales, Face ID y VoiceOver.
- Sigue: taller de red (CyberLab) y demás formularios; después, la tabla de solo lectura.

## 26-dic-2026 · Herramientas, fichaje, códigos QR y compra conservan lo escrito (hecho en el PC)

- Primero se probó el fallo: las 15 pruebas iniciales fallaban, una de ellas por el cierre de la app en Fichaje.
- Los campos pasan a `rememberField`. Fichaje y temporizadores editan el dato de ahora, no una copia, y dicen si ya no existe.
- Qué es privado lo decide `QrInfo.isPrivate`: redes con contraseña, códigos de verificación, direcciones con usuario y clave o con un parámetro que es una clave.
- Excepción anotada: si una red con contraseña llega de una foto con la pantalla tapada, espera en memoria hasta que se vuelve a ver.
- Si se escriben los minutos de pausa mientras Atajos termina una pausa, manda lo escrito.
- Revisión en dos vueltas: la primera encontró 3 fallos graves y la segunda otro, además de medianos y leves. Corregidos con prueba. Los últimos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 104 de 104 clases y 1682 pruebas en el PC. Se provocaron 89 fallos a propósito, uno a uno: las pruebas detectaron 84 y, tras reforzarlas, los otros 5.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** Face ID, cámara, fotos de iCloud, Atajos de verdad y el gesto de volver.
- Sigue: gasolineras y puntos de carga, comparador de precios, taller de red y demás formularios; después, la tabla de solo lectura.

## 26-dic-2026 · Documentos, tareas y notas conservan lo escrito (hecho en el PC)

- Primero se probó el fallo: las 12 pruebas iniciales fallaban.
- Importar documentos acaba aunque se bloquee la app o se salga. Se cuentan las importaciones en marcha y se dicen todos los problemas; si ya se salió de Documentos, el aviso sale abajo.
- Los campos de la ficha siguen a lo guardado si cambia en otro sitio, salvo los que se han tocado. «Salir sin guardar» los deja como estaban, también al ir a comparar.
- La edición de una tarea y la de una nota ya aguantaban el bloqueo; no se han cambiado. Lo elegido en una lista con «Seleccionar» se sigue olvidando al bloquearse, como se decidió.
- Revisión: 5 hallazgos, ninguno grave, corregidos con prueba. Los arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 103 de 103 clases y 1660 pruebas en el PC. Se provocaron 38 fallos a propósito: las pruebas detectaron 34 y, tras reforzarlas, los otros 4.
- En «Elegir de AllThis», el gesto de volver regresa a Documentos; no tiene prueba propia.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** Face ID, fotos de iCloud, escáner, lectura real, PDF con contraseña y el gesto de volver.
- Sigue: herramientas y los demás formularios; después, la tabla de solo lectura.

## 26-dic-2026 · Bandeja, enlaces, capturas y grabadora (hecho en el PC)

- Primero se probó el fallo: 21 de las 23 pruebas iniciales fallaban.
- Grabar y dictar: al salir o bloquearse se para y se guarda el audio antes de transcribir. Cada medio segundo se mira si iOS ha cortado la grabación (una llamada).
- `data/Transcripts.kt`: un solo turno para transcribir en toda la app, con cola. Si iOS no contesta en 10 minutos, lo dice y pasa a la siguiente; se mira cada minuto con la app abierta.
- `Store.lastImportWhole`: dice si la última restauración entró entera y quedó guardada. Solo entonces se quita lo recibido.
- Restaurar una copia: la contraseña mal escrita no borra la copia traída; «Cancelar» no hace nada mientras se añade; al abrir la app se borra cualquier copia descifrada que quedara a medias.
- Importar audios de un ZIP comprueba el CRC de cada uno. Las copias `.allthis` ya se comprobaban con SHA-256.
- Dos peticiones de ubicación a la vez ya no se pisan (solo compilado: esa parte es de iPhone).
- Revisiones: 19 hallazgos en la primera, 7 en la segunda y 7 en la tercera, corregidos. Uno de los últimos (cerrarse al parar una grabación vacía) es solo una sospecha: lleva protección, pero no se ha podido comprobar sin un iPhone. Los arreglos de la tercera no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 102 de 102 clases y 1.642 pruebas en el PC. 70 fallos provocados, 68 detectados (8 después de reforzar las pruebas); los otros dos, según el código, no cambian nada para quien usa la app.
- Si una foto de algo que está en «Eliminados recientemente» no cupo al restaurar, repetir la restauración no la recupera.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** micrófono, llamada que corta la grabación, transcripción real, Face ID, cámara, fotos de iCloud, compartir y dos ubicaciones a la vez.
- Sigue: documentos, tareas, herramientas y los demás formularios; después, la tabla de solo lectura.

## 26-dic-2026 · Finanzas y tarjetas de las fichas conservan lo escrito (hecho en el PC)

- Primero se probó el fallo: 15 de las 16 pruebas iniciales fallaban por perder lo escrito; la otra tenía mal el nombre de un botón.
- `ui/LateRead.kt`: un papel que se lee mientras se escribe a mano. Solo se enlaza al primer formulario abierto desde que se eligió; si ya se guardó algo o puede ser de otro, se ofrece revisarlo aparte. Lo usan tiques, nóminas, 10-T y multas.
- `Format.today()` avisa a las pantallas cuando cambia el día (al volver a la app y cada minuto con ella abierta). El estado se crea al dibujar la app: creado en otro hilo, leerlo podía cerrar la app (comprobado con una prueba).
- Editar un 10-T, una parada o un mantenimiento que cambia en otra pantalla recoge lo nuevo en lo que no se ha tocado; si se borra, no se vuelve a crear.
- Una lectura se da por acabada después de guardar su texto. Antes, quien esperaba podía encontrarlo vacío y leer otra vez.
- Un papel pedido para leer que no llegó a abrirse por el bloqueo se olvida.
- Revisiones: 13 hallazgos en la primera y 3 en la segunda, corregidos con prueba. Los últimos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 101 de 101 clases y 1.591 pruebas en el PC. 62 fallos provocados, 61 detectados (4 después de reforzar las pruebas); el otro no cambia nada, porque ya lo cubre otro efecto.
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** Face ID, teclado, cámara, fotos de iCloud, lectura real y medianoche con el teléfono dormido.
- Encontrado, sin arreglar aún: si la app se bloquea durante un dictado en la bandeja, se pierde el botón de parar y la grabación seguiría en marcha. Es lo siguiente.
- Sigue: bandeja y dictado, los demás formularios y la tabla de solo lectura.

## 25-dic-2026 · Garaje y trabajo conservan lo escrito (hecho en el PC)

- Primero se probó el fallo: 9 de las 11 pruebas iniciales fallaban por perder lo escrito.
- `rememberField` admite de qué es el campo (un vehículo, un día, un empleo): si cambia, empieza otro, también con la tarjeta fuera de la vista. `card(...)` guarda las tarjetas de una lista con la pantalla, porque la lista olvida las que no se ven al bloquearse. `rememberOpenScope` deja terminar una lectura aunque se bloquee.
- `Format.clock`: reloj que las pruebas pueden mover para comprobar el cambio de día. En la app es el del sistema.
- Revisiones: 8 fallos en la primera y 4 en la segunda, corregidos con prueba. El más serio: al cambiar de empleo, lo de uno podía guardarse en otro. Los arreglos de la segunda no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 100 de 100 clases y 1.558 pruebas en el PC. 44 fallos provocados, los 44 detectados (5 después de reforzar las pruebas).
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** Face ID, teclado, cámara y lectura reales.
- Sigue: finanzas y los demás formularios que aún usan la forma antigua. Después, tabla de solo lectura.

## 25-dic-2026 · Los formularios conservan lo escrito al bloquearse (hecho en el PC)

- Antes se probó el fallo: los cinco formularios perdían el texto con el bloqueo de la app y con el de la sección.
- `ui/FormState.kt` (nuevo): `rememberField` guarda cada campo por pantalla abierta, `AtScreenEnd` limpia solo al salir de verdad y `IfStillExists` avisa si el dato ya no existe. `ui/KeepScroll.kt` da un número a cada apertura: salir y abrir otra igual no comparte nada, aunque la primera aún se esté yendo.
- Usado en cita, cuenta atrás, persona, acontecimiento y ficha general.
- Revisiones: 5 fallos distintos en la primera y 2 en la segunda, corregidos con prueba. Al reforzar las pruebas salió otro: «Cada cuántas semanas» seguía con el número viejo si cambiaba en otro sitio. Una tercera lectura, solo de los últimos arreglos, no encontró más.
- Pruebas: iPhone compila (EXIT 0), 99 de 99 clases y 1.538 pruebas en el PC. 44 fallos provocados, los 44 detectados (3 después de reforzar las pruebas).
- **Límites:** solo en memoria; se pierde si iOS cierra la app. **Sin probar en un iPhone:** Face ID, teclado y selector de fotos reales.
- Sigue: garaje, trabajo, finanzas y los demás formularios, que aún usan la forma antigua y probablemente pierden lo escrito (visto en el código, sin probar). Después, tabla de solo lectura.

## 25-dic-2026 · Mis páginas (hecho en el PC; tercera parte de la propuesta de vistas)

- `data/Pages.kt` y `ui/PagesScreen.kt`. Una página guarda su texto y solo referencias a datos que ya existen; se buscan al enseñarlas en los datos visibles. Límites: 100 páginas, 100 elementos por página y 20.000 letras por texto.
- Está en Mente, en el buscador (también `tipo:páginas`), en recientes, en «Eliminados recientemente» y en la copia de seguridad. Las copias antiguas se abren igual. Borrar una página no toca lo que reúne.
- Un dato protegido, borrado o en la bóveda dice lo mismo en los tres casos: «Elemento no disponible». Lo escrito en la página solo queda protegido si se protege «Mis páginas», y así se avisa al editar.
- Dos revisiones independientes (borrador y código compilado): 10 fallos distintos, corregidos. Los más serios: al restaurar una copia o sacar un documento de la bóveda, la página dejaba de encontrarlo; y al añadir un texto, el teclado seguía en el campo anterior. Los arreglos de la segunda no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 98 de 98 clases y 1.524 pruebas en el PC. De 42 fallos provocados se detectan los 42, cinco tras reforzar las pruebas. Capturas a 320 y 430 con letra al 100, 150 y 200 %, y en todos los temas, vistas.
- **Sin probar en un iPhone:** VoiceOver, teclado real y rendimiento con páginas largas.
- Sigue: que los formularios de calendario, cuentas atrás y familia no pierdan lo escrito al bloquearse; después, tabla de solo lectura.

## 25-dic-2026 · «Relacionado» en notas y tareas (hecho en el PC; segunda parte de la propuesta de vistas)

- La tarjeta «Relacionado» que ya había en las fichas sale al final de la nota y de la tarea, solo si ya están guardadas.
- Si la nota o la tarea cambia por otro lado mientras está abierta, lo no tocado sigue a lo guardado y lo escrito se respeta. Una tarea borrada mientras tanto no se vuelve a crear al guardar.
- El bloqueo de la app y el de una sección conservan lo escrito en una tarea. Solo en memoria: si iOS cierra la app, se pierde. Una nota nueva tiene su id desde el principio.
- Dos revisiones independientes: 6 fallos distintos, corregidos y con prueba. La segunda releyó los arreglos de la primera; los suyos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 97 de 97 clases y 1.503 pruebas en el PC. De 37 fallos provocados se detectan los 37: 2 tras reforzar las pruebas y otro tras rehacerlo, porque no compilaba. Capturas a 320 y 430 con letra al 100, 150 y 200 %, y en todos los temas, vistas.
- **Sin probar en un iPhone:** VoiceOver y Face ID de verdad.
- Pendiente, visto en el código y sin probar: los formularios de calendario, cuentas atrás y familia guardan lo escrito con `remember`, así que un bloqueo a medias lo perdería.
- Sigue: páginas y, después, tabla de solo lectura.

## 25-dic-2026 · Tablero en Gestiones y Pedidos (hecho en el PC; primera parte de la propuesta de vistas)

- `data/RecordBoard.kt` y `ui/RecordBoardView.kt`. Agrupa los mismos registros, sin copiarlos; solo se guarda la vista preferida (`recordViews`). Mover da el mismo registro que cambiar el estado en su ficha (historial, espera, entrega y plazos) y «Deshacer» lo deja idéntico.
- Una gestión marcada con el interruptor «Resuelta» sale en «Resuelta», y al reabrirla desde el tablero se desmarca. Un estado desconocido sale en «Otros estados» y no se reescribe.
- Los demás tipos no lo tienen: usan el estado para otra cosa, y las multas tienen su propio pago con fecha e importe.
- Revisión independiente: 3 fallos distintos, corregidos y con prueba (al plegar, la lista volvía arriba; VoiceOver no habría dicho el nombre del estado; la barra «Deshacer» seguía al apuntar algo en el historial). Esos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 96 de 96 clases y 1.492 pruebas en el PC. 42 de 42 fallos provocados detectados. Capturas a 320 y 430 con letra al 100, 150 y 200 %, y en todos los temas, vistas.
- **Sin probar en un iPhone:** VoiceOver, agitar y rendimiento con muchos registros.
- Sigue: «Relacionado» en notas y tareas; después, páginas y tabla.

## 25-dic-2026 · Elegir varias notas (hecho en el PC, 4.ª entrega de 4: bloque cerrado en el PC)

- «Seleccionar» en Notas: carpeta (una de las que hay, nueva o ninguna), favoritas y borrar (`data/NoteLots.kt`, `ui/NoteLotDialog.kt`). Una escritura y un solo «Deshacer». Borrar 11 o más pregunta. Mover de carpeta no cambia la fecha ni el orden.
- Con una nota abierta, agitar deshace el cambio de varias y el editor sigue a lo guardado en lo que no se haya tocado: guardar el texto ya no devuelve la carpeta deshecha.
- La barra se retira también al recuperar o borrar para siempre, una a una, lo que tenía (tareas, notas y compra).
- Revisión independiente: 5 fallos distintos, corregidos y con prueba. El más serio: una carpeta de más de 60 letras se habría duplicado, recortada. Esos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 95 de 95 clases y 1.477 pruebas en el PC. De 37 fallos provocados se detectan los 37, uno tras reforzar la prueba. Capturas a 320 y 430 con letra al 100, 150 y 200 %, y en todos los temas, vistas.
- **Sin probar en un iPhone:** VoiceOver y agitar.
- Pendiente del encargo: historial de operaciones, borrar varios documentos (pide una papelera que conserve los archivos) y unir la barra de selección del editor de fotos con esta.

### Propuesta de Bruno (Qotion): vistas y páginas. Estudio

- Qotion no se instala ni se integra: es web, con servidor y cuenta. Colaboración y MCP, aparte.
- Falta de verdad: tablero y tabla sobre los mismos datos, y páginas que reúnan tareas, notas y documentos. El calendario y los enlaces entre elementos ya existen.
- Orden propuesto: 1) tablero en Gestiones y Pedidos, agrupado por su estado real, con «Cambiar estado» y sin depender de arrastrar; 2) tarjeta «Relacionado» también en notas y tareas; 3) páginas con texto y referencias vivas, no copias; 4) tabla de solo lectura.
- Condiciones: lo protegido y cerrado no aparece en una página ni con su título; la copia de seguridad va y vuelve igual y las antiguas se abren sin pérdida; borrar una página no toca los originales.

## 25-dic-2026 · Elegir varios documentos y enlaces (hecho en el PC, 3.ª entrega de 4)

- «Seleccionar» en Documentos: categoría, favoritos, «Listo» y compartir (`data/DocLots.kt`, `ui/DocLotDialog.kt`). Una sola escritura y un solo «Deshacer», que guarda solo lo cambiado: el texto que se lea después no se pierde ni lo impide.
- **Borrar varios no se ofrece:** hoy borrar un documento elimina su archivo sin vuelta atrás. Hace falta antes una papelera que conserve los archivos; queda pendiente. Tampoco mover varios a la bóveda.
- Compartir abre la hoja de iOS con los archivos. Los enlaces no se mezclan con ellos: solos, van como texto. Lo que no va se dice.
- La barra «Deshacer» sale donde se hizo y en el buscador. Con un documento abierto espera, para no taparlo ni salir en «Enseñar».
- Si un cambio de uno en uno deja la barra sin nada que deshacer, la barra se retira.
- Revisión independiente: 5 fallos distintos (ninguno pierde datos ya guardados), corregidos y con prueba. Esos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 94 de 94 clases y 1.457 pruebas en el PC. De 51 fallos provocados se detectan los 51, cinco de ellos tras reforzar las pruebas. Capturas a 320 y 430 con letra al 100, 150 y 200 %, y en todos los temas, vistas.
- La etiqueta redondeada (`Pill`) es común con Android y ahora admite dos líneas si se le pide; por defecto queda igual. Ese módulo compila en Android (EXIT 0); no se ha probado la app de Android.
- **Sin probar en un iPhone:** la hoja de compartir con varios archivos, VoiceOver y agitar.
- Skills de diseño que envió Bruno: leídas en versión fija, ninguna instalada (dos traen hooks). Los criterios de auditoría nativa de Impeccable 4.13.21 y el guion de revisión de Ponytail 5.4.0 se usarán en el bloque de menús y recorridos, sin cambiar los temas.

## 25-dic-2026 · Actuar desde los resultados del buscador (hecho en el PC, 2.ª entrega de 4)

- «⋯» en cada resultado con acciones de verdad (`data/HitActions.kt`, `ui/HitPanel.kt`). Tarea: hecha, fecha, borrar. Compra: comprado, borrar. Nota: favorita, fijar, borrar. Cuenta atrás: fijar, borrar. Movimiento: borrar. Documento: favorito y «Listo»; enlace: copiar la dirección.
- No se ofrece borrar documentos (se llevaría el archivo sin vuelta atrás) ni la cuenta atrás de un cumpleaños de Familia. Fichas, QR y archivos no llevan panel.
- El panel guarda solo qué es, no una copia: vuelve a mirarlo en los datos al dibujar y justo antes de actuar.
- «Quitar comprados» pasa por «Eliminados recientemente», en una sola escritura y con un solo «Deshacer».
- Dos resultados con el mismo identificador ya no comparten clave en la lista: podía cerrar la app. Es una corrección preventiva, no hay constancia de que le pasara a nadie.
- Revisión independiente: 1 fallo de datos y 6 de pantalla, corregidos. Esos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 93 de 93 clases y 1.432 pruebas en el PC. De 31 fallos provocados se detectan los 31, tres de ellos tras reforzar las pruebas. Capturas a 320 y 430 con letra al 100, 150 y 200 %, y en todos los temas, vistas.
- **Sin probar en un iPhone:** VoiceOver y la vibración.
- Límite: al tocar un movimiento, un producto, un QR o un archivo, el buscador abre su lista, no el elemento exacto. Las citas del calendario no salen en el buscador.

## 25-dic-2026 · Elegir varias tareas y «Deshacer» común (hecho en el PC, 1.ª entrega de 4)

- Orden del bloque «selección múltiple y panel de acciones»: 1 Tareas (esta), 2 panel de acciones en los resultados del buscador, 3 Documentos y enlaces, 4 Notas. Un historial general de operaciones sigue pendiente, no descartado.
- «Seleccionar» en Tareas: hechas, cambiar la fecha o borrar. Una sola escritura para todas; si no se puede guardar, no cambia nada y lo elegido sigue marcado. Nunca se actúa sobre algo que no se ve. Borrar 11 o más pregunta.
- «Deshacer» (`data/Lots.kt`, `UndoCenter`): devuelve el lote entero, también la serie de una tarea que se repite y su copia hecha. Lo que se haya cambiado después no se pisa, y se dice. Con la sección protegida y cerrada, ni la barra ni agitar tocan nada.
- La barra se queda en Tareas y en el repaso hasta usarla o cerrarla; vuelve al regresar. Sustituye a las barras locales, que salían dobles y dejaban la tarea también en «Eliminados».
- Una tarea que se repite no se adelanta desde aquí: al completarla, la siguiente volvería a ser la de su día.
- Recuperar de «Eliminados» ya no dice «recuperada» si no se ha podido guardar. La casilla, el lote y el botón «Hecho» de los avisos usan la misma función.
- De paso: los avisos de abajo son opacos en los temas de cristal y el campo de fecha no parte palabras con letra grande.
- Diseño revisado antes de programar. Después, revisión independiente: ningún fallo de datos y 5 de pantalla, corregidos y con prueba. Esos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 92 de 92 clases y 1.419 pruebas en el PC. De 53 fallos provocados se detectan los 53, cinco de ellos tras reforzar las pruebas. Capturas a 320 y 430 con letra al 100, 150 y 200 %, y en todos los temas, vistas.
- **Sin probar en un iPhone:** cómo lo lee VoiceOver, el gesto de agitar y la vibración. `Shake.swift` solo cambia un comentario.
- Límite: «Deshacer» vive en la sesión. Cerrada la app, lo borrado se recupera en «Eliminados recientemente» de una en una; las hechas y las fechas cambiadas, a mano.

## 25-dic-2026 · Editor de vídeo, bloque 4r: tamaño y peso al exportar (hecho en el PC)

- Se elige el tamaño por su lado corto: 720p, 1080p, 1440p (QHD) y 2160p (4K), en horizontal, vertical o cuadrado, además de Original. Aparte, la calidad: Alta, Normal o Ligera. De entrada, Original y Alta; la elección no se guarda.
- Antes de exportar salen las medidas exactas, el peso estimado (dicho como estimado) y, si algo se agranda, que no gana detalle y si es por el tamaño o por el encuadre. Al terminar, el peso real. Un tamaño cuyo lado largo pasaría de 3840 no se ofrece, y se dice por qué.
- El motor del iPhone ya no usa `AVAssetExportSession`, que no deja elegir el peso. Lee el montaje con `AVAssetReader` y lo escribe con `AVAssetWriter` en HEVC, pidiendo una media de bits por segundo. Es una media, no un límite: por eso el peso es siempre estimado.
- Nunca hay dos exportaciones a la vez: tras cancelar, la siguiente espera a que la anterior suelte la memoria.
- Cambia respecto a antes: «1080p» es ahora el lado corto (un 4:5 sale a 1080 × 1350, no a 1536 × 1920); «Original» no pasa de 3840 × 2160 (4000 × 3000 sale a 2880 × 2160); el sonido sale en estéreo, y se dice.
- Las cuentas están en `data/VideoSizes.kt`; el panel, en `ui/VideoExportPanel.kt`. Las bases de calidad, el exponente y el margen de espacio son decisión propia, con las tablas públicas de Apple (HLS) y YouTube como guía.
- Diseño revisado antes de escribir el código (corrigió un cierre posible y dos exportaciones a la vez). Después, revisión independiente: 1 fallo, confirmado y corregido (el vídeo ya no se podía empezar a ver en una web sin bajarlo entero). Ese arreglo no ha tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 91 de 91 clases y 1.390 pruebas en el PC. De 40 fallos provocados se detectan los 40, dos de ellos tras reforzar la prueba. Capturas a 320 y 430 con letra al 100, 150 y 200 %, y en varios temas, vistas.
- **Sin probar en un iPhone, y no se puede dar por bueno:** que el motor nuevo exporte; 1440p y 4K en cada modelo; lo que se acerca el peso estimado al real; tiempos, calor y memoria; el color con el pintor propio; los huecos de sonido entre trozos; cancelar al final; quedarse sin espacio; y salir de la app a mitad. En el PC el motor es ficticio.
- Primera prueba recomendada en el iPhone: 10 s a 1080p sin color, luego con color, luego un trozo mudo entre dos con sonido, y por último a 4K.

## 25-dic-2026 · Documentos: decir qué no se ha leído (hecho en el PC)

- La ficha del documento y la de la bóveda dicen qué falta en su texto: páginas que han fallado, las que pasan de 60, las que llevan una imagen sin leer y las que no se han podido mirar. También lo dicen el tique, la nómina, el 10-T, las multas, el traductor y las acciones de una foto. Se guarda con el documento (`DocItem.ocrGap`) y pasa a la bóveda y vuelve.
- Volver a leer a medias ya no borra lo que se leyó mejor antes: se conserva y se dice.
- Una página con poco texto propio y algo dibujado se lee también como imagen, y se juntan las dos cosas sin perder un sello, una cifra ni un «no». Entra lo escrito en los campos de un formulario PDF. Los TIFF de varias hojas se leen enteros y derechos.
- Las copias de Android avisan de que allí solo se leían 15 páginas.
- En la ficha, «Copiar texto» salía en vertical en un iPhone estrecho y desaparecía con letra grande. Ahora los botones saltan de línea.
- Revisión independiente en cuatro vueltas: 7, 6, 3 y 3 fallos. Se confirmaron 18 y están corregidos; el otro (una marca de agua en diagonal que tapa el escaneo) no se pudo demostrar, pero se ha reducido el riesgo. Los últimos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 90 de 90 clases y 1.378 pruebas en el PC. De 43 fallos provocados se detectan los 43. Capturas a 320 y 430 con letra al 100 y al 200 %, vistas.
- **Sin probar en un iPhone:** todo lo que hacen Vision y PDFKit con archivos reales (letra pequeña, formularios, escaneos con sello, TIFF girados), la memoria y los tiempos.
- Límites: siguen sin leerse más de 60 páginas, pero ahora se dice. Un documento leído antes de este cambio no lo dice hasta «Volver a leer».

## 24-dic-2026 · Comparar documentos: el cambio sobre la página original (hecho en el PC, 3.ª entrega)

- En «Originales» se elige Texto o Página. En Página sale la hoja tal como es, con el cambio en un recuadro verde, y se amplía con los dedos o con botones; «Ir al cambio» vuelve a él. Los originales no cambian y la imagen no se guarda.
- La marca no promete de más. Se avisa si la página no se ha leído entera, si solo está marcada una parte, si el cambio sigue en otra página, si cae en el margen recortado, si el sitio es aproximado o si es un pie que se repite (se marca una de las veces, que puede no ser la que cambia).
- El sitio de cada palabra leída de una imagen se pide a Vision (`boundingBox(for:)`, iOS 13). Si no lo da, se calcula por el número de letras y se dice.
- La cuenta del zoom y qué se puede marcar están en `data/PageZoom.kt`; la vista, en `ui/DocComparePage.kt`.
- Revisión independiente en tres vueltas: 5, 5 y 3 fallos. Se confirmaron 12 y están corregidos; el otro (que Vision dé el sitio en una lectura y no en la otra) no se pudo demostrar y queda para mirar en un iPhone. Los tres últimos arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 90 de 90 clases y 1.373 pruebas en el PC. De 52 fallos provocados se detectan los 52. Capturas a 320 y 430, con texto al 200 % y en un tema claro y otro oscuro, vistas.
- La primera batería dio 89 de 90: la lectura de archivos del PC fallaba si el archivo se borraba mientras se abría. En iOS devuelve null; ahora en el PC también. Repetida entera después.
- **Sin probar en un iPhone:** que la marca caiga en su sitio en PDF reales (girados, con margen recortado), la precisión de Vision, los gestos, la memoria y el tiempo de cada página, y VoiceOver. En el PC las páginas son inventadas.
- Con la letra al 200 % en una pantalla de 320, los botones de ampliar quedan debajo de la página: hay que desplazar la pantalla.

## 24-dic-2026 · Comparar documentos: escaneados y fotos (hecho en el PC, 2.ª entrega)

- También se comparan los PDF escaneados y las fotos (no TIFF ni GIF). La otra versión se puede traer con la cámara, de Fotos o de Archivos. El texto se lee en el propio iPhone con Vision; nada sale de él.
- Cada imagen se lee dos veces, con y sin corrección de idioma. Donde no dicen lo mismo, la línea queda en duda y se enseña la otra lectura. Solo se dan por iguales tildes, mayúsculas, signos y espacios.
- Un cambio dudoso dice «Puede que no sea un cambio». Una línea dudosa sin cambio, algo dibujado que queda sin leer o una página que falla también se dicen. En una foto no se mira si queda algo sin leer, y se avisa.
- Si el PDF escaneado trae su propia capa de texto, se comprueba con otra lectura. Se distingue de un contrato digital con membrete siguiendo lo que pinta la página (`data/PdfPaint.kt`).
- El orden (columnas, tablas, hojas torcidas) se calcula en `data/DocPicture.kt`. Un renglón del borde de las columnas que no está claro queda en duda.
- Una foto de iCloud que tarda se anuncia; si llega cuando ya se está en otra cosa, no quita nada y se dice.
- Revisión independiente en cuatro vueltas, cada una con otro agente que intentaba rebatir los fallos: 18, 12, 6 y 4 fallos, todos confirmados y corregidos. Los últimos cuatro arreglos no han tenido otra lectura.
- Pruebas: iPhone compila (EXIT 0), 89 de 89 clases y 1.357 pruebas en el PC. De 76 fallos provocados se detectan los 76. Capturas a 320 y 430, y con texto al 200 %, vistas.
- **Sin probar en un iPhone:** todo lo que hace Vision (aciertos, esquinas, letra pequeña), la capa de texto de escáneres reales, las fotos de 48 megapíxeles y HEIC, la memoria, los tiempos, la cámara, Fotos con iCloud y VoiceOver. En el PC los trozos leídos son inventados.
- Límite conocido: una capa de texto hecha transparente por otros medios, o escrita visible encima de la foto, puede pasar por texto del PDF.
- Ver el sitio marcado sobre la imagen del original: hecho en la 3.ª entrega, arriba.

## 24-dic-2026 · Comparar dos versiones de un contrato o factura (hecho en el PC, 1.ª entrega)

- En la ficha de un documento y en «Recibido»: «Comparar con otra versión». Se elige la otra (de Documentos o de Archivos), se dice cuál llegó
  después y salen los cambios: cifras, fechas, plazos y negaciones primero; después partes añadidas o quitadas, texto, lo cambiado de sitio y la numeración.
- De momento, PDF con texto (también con contraseña) y .txt. No cambia los originales ni guarda el resultado: vive en memoria mientras la pantalla está abierta.
- Regla del motor, comprobada con 1.500 textos al azar: toda palabra de los dos documentos acaba con su pareja o dentro de un aviso.
- Si una página no se ha leído (un escaneo) o tiene una imagen grande, sale «Comparación incompleta», y lo que falta se da como «no se ha encontrado», no como quitado.
  Los tachados, notas y campos rellenables del PDF también se comparan.
- No dice si un cambio es bueno o malo ni si el documento es válido. Si cambia una cuenta bancaria, recomienda comprobarla por otra vía.
- 100 páginas se comparan en unos 0,2-0,5 s en este PC, sin contar la lectura del PDF.
- Revisión independiente en tres vueltas, con otro agente que intentaba rebatir cada fallo. Corregidos, entre otros: «(850 €)» igual que «850 €»,
  «Página 1 de 5» frente a «1 de 8» callado y un importe pequeño pegado como imagen sin avisar.
- La tercera lectura encontró 15 fallos más (intervalos «850 €-900 €» restados al revés, frases quitadas dadas por seguras): corregidos con su prueba.
- Pruebas: iPhone compila (EXIT 0), 88 de 88 clases y 1.337 pruebas en el PC. De 83 fallos provocados se detectan 81; los otros dos son defensas
  que un resultado no distingue (cancelar antes en una lista enorme y una segunda barrera contra lo que llega tarde).
- **Sin probar en un iPhone:** la lectura con PDFKit (orden, posición de las palabras, giro, campos y tachados), la detección de imágenes en PDF reales, los tiempos, la memoria y VoiceOver.
- Escaneados y fotos: hechos en la 2.ª entrega, arriba. El sitio marcado sobre el original, en la 3.ª.
- Aparte: la lectura de texto de los documentos (`Ocr`) se paraba en 60 páginas sin decirlo. Hecho el 25-dic: ahora lo dice.

## 24-dic-2026 · Vídeo: lo que ocupan los proyectos y la copia del iPhone (hecho en el PC)

- La lista del editor de vídeo dice cuánto ocupan todos los proyectos. De entrada van en la copia del iPhone, como pidió Bruno; se pueden
  dejar fuera, y antes se pregunta explicando qué se pierde. No se borra nada.
- Se marca la carpeta `video` con `NSURLIsExcludedFromBackupKey`. Apple dice que es una indicación para iOS, no una garantía.
  Lo que enseña el interruptor se lee siempre del disco. Si iOS no acepta el cambio, se dice.
- La revisión encontró un fallo anterior: CleanThis (archivos grandes y duplicados) podía llevarse a la papelera los vídeos de un proyecto. Ya
  los protege, como los de fotos y diseños. No llegó a publicarse.
- Pruebas: VideoPantallaTest (22), VideoMusicaTest (17) y capturas a 320 y 430 con letra al 100, 150 y 200 %. Batería: iOS compila, 86 de 86 clases, 1.289 pruebas, EXIT 0. **Sin probar en un iPhone:**
  que la marca se ponga y se conserve, y que una copia de verdad la respete.

## 24-dic-2026 · Editor de vídeo, bloque 4b: música (hecho en el PC; no se ha oído en ningún iPhone)

- Una música de Archivos por proyecto, desde Montaje o Sonido: volumen, subir al empezar, bajar al acabar, cambiarla y quitarla, con deshacer.
- Suena desde el principio y nunca alarga el vídeo; la bajada acaba donde acaba el vídeo. Detrás de un vídeo con sonido empieza al 50 %.
- El volumen cambia sin parar la reproducción. Vista y exportación usan la misma mezcla (`VideoPlan.heard`).
- La copia va en la carpeta del proyecto (`audio-…`). Un proyecto con música se guarda como versión 2, para que un AllThis anterior no la
  pierda; sin música se guarda exactamente como antes.
- Falta, en 4c y 4d: ver la música en la línea de tiempo, moverla, recortarla, varias a la vez, repetirla y cambiar una que falte. Si falta su
  copia, el proyecto no se abre y se dice.

Pruebas, con el motor ficticio:
- Batería de 86 clases (1.287 pruebas), EXIT 0, y compilación de Kotlin para iPhone, EXIT 0. Nueva: VideoMusicaTest (16).
- Revisión independiente: 2 defectos leves, corregidos: un aviso hablaba de vídeos al traer música, y la copia temporal de un archivo
  rechazado no se borraba (esto último solo se ha compilado).
- Fase roja: 31 cambios metidos; 30 detectados a la primera y uno tras reforzar la prueba.
- Capturas a 320 y 430 con letra al 100, 150 y 200 %: el volumen se ve entero sin deslizar.

**Parada acordada antes de 4c:** compilar el Swift en macOS y, en un iPhone, traer, ver y exportar un vídeo con color y con música (MP3, M4A y WAV).

## 24-dic-2026 · Editor de vídeo, bloque 4a: cimientos (hecho en el PC; ningún vídeo de verdad todavía)

- Diseño del bloque 4 en `docs/IOS_EDITOR_MULTIMEDIA_PLAN.md`, en entregas pequeñas y con dos críticas aplicadas antes de escribir código.
- Datos: si al abrir un proyecto hay trozos que no se entienden, se quitan, se avisa y queda una copia de cómo estaba (`antes-….json`); mientras
  exista, no se borra ningún vídeo suyo. Antes se podían borrar al abrirlo por segunda vez. La versión se lee antes que lo demás.
- Lo que quedó sin guardar deja de contar en cuanto se guarda algo más nuevo: podía pisarlo.
- Memoria: las tablas de color (4 MB cada una) llegaban a 208, unos 870 MB según las cuentas; ahora, 4 por montaje. Sin medir en un iPhone.
- Pantalla: el primer mando de cada grupo se ve entero a 320 × 568 con letra al 200 %. La línea de tiempo conserva la ampliación y las
  miniaturas al cambiar de grupo.

Pruebas, con el motor ficticio:
- Batería de 85 clases (1.271 pruebas), EXIT 0, y compilación de Kotlin para iPhone, EXIT 0. Nueva: VideoCimientosTest (9), con un proyecto de hoy
  guardado como muestra fija.
- Revisión independiente: 3 defectos; segunda lectura: 2 leves. Corregidos.
- Fase roja: 21 cambios metidos; 19 detectados a la primera, uno tras reforzar la prueba y otro sin efecto que se pueda comprobar. Uno más,
  para lo corregido tras la segunda lectura, detectado.
- Dos pruebas antiguas fallaban a veces. La de duplicar un diseño leía el archivo antes de estar escrito. La de borrar un proyecto de vídeo, que en
  el bloque 3b se dio por arreglada, chocaba con que Windows no deja borrar un archivo abierto: 1 fallo de 12 forzándolo, 0 de 60 después.
- El disco C: del ordenador se llenó con restos de pruebas y estropeó una tanda, que se repitió entera. Las pruebas usan ahora una carpeta
  en D: que se quita al acabar.

## 24-dic-2026 · Editor de vídeo, bloque 3b (2 de 2): color (hecho en el PC; la pieza de Swift, sin compilar)

- Color por trozo: los filtros de las fotos con su muestra, los ajustes finos (luz, curvas, por color, sombras y luces) y «Mis ajustes».
- Los ajustes guardados valen para fotos y vídeos. La nitidez, el ruido y la viñeta no se ponen a los vídeos: se avisa, y los que solo llevan
  eso salen como «Solo para fotos».
- «Igual en todos» y «Verlo sin el color», que no cambia el montaje. El color cambia sin parar el vídeo.
- Los proyectos de antes se abren igual. Si el color guardado no se entiende, el proyecto no se abre y no se toca.

Pruebas, con el motor ficticio:
- Batería de 84 clases (1262 pruebas), EXIT 0, y compilación de Kotlin para iPhone, EXIT 0. Después se quitó un código que sobraba: se repitieron
  VideoColorTest, EditorLotesTest, ArquitecturaTest y la compilación, EXIT 0. Nueva: VideoColorTest (13).
- Dos revisiones independientes: la primera confirmó 7 defectos, entre ellos guardar el color de otro trozo con el vídeo en marcha; la segunda,
  uno. Todos corregidos. Los dos del motor de iPhone no tienen prueba, porque solo existen allí. Lo cambiado tras la segunda no ha tenido otra lectura.
- Fase roja: 34 cambios metidos; 30 detectados a la primera y los otros 4 tras reforzar las pruebas. De 3 más, 2 detectados; el otro era el
  código que sobraba.
- Una prueba antigua (borrar un proyecto de vídeo) falló una vez en la batería: miraba la lista antes de que se refrescara. Ahora espera.
- Capturas a 320, 430 y tumbado con letra 100, 150 y 200 %, y en todos los temas.

Sin comprobar: `VideoPainter.swift` no se puede compilar en Windows; hace falta la compilación de macOS. En un iPhone, todo: que el color se vea
y se exporte igual, el cambio entre el compositor de Apple y el propio, velocidad y memoria en 4K, vídeos HDR, girados o con píxeles no cuadrados.

## 24-dic-2026 · Editor de vídeo, bloque 3b (1 de 2): velocidad, sonido y encuadre (hecho en el PC; ningún vídeo de verdad todavía)

- Velocidad por trozo, de ×0,25 a ×4, con aviso si se va a ver a saltos. Al cambiarla se sigue viendo el mismo momento.
- Sonido: volumen de 0 a 100 %, silenciar, subir al empezar y bajar al acabar. Dividir dentro de una subida no cambia lo que se oye.
- Encuadre: forma del vídeo (9:16, 4:5, 1:1, 16:9, 3:4, 2:3), entero o llenar, ampliar, colocar con los dedos, girar y espejo.
- «Igual en todos» copia la velocidad, el sonido o el encuadre al resto. Sonido y encuadre cambian sin parar el vídeo.
- También en el editor de fotos: un toque que tiembla al recortar ya no crea un paso, y arrastrar desde el borde ya no cierra el editor.

Pruebas, con el motor ficticio:
- Batería de 83 clases (1248 pruebas), EXIT 0. Después se añadió una prueba y se quitó un código que sobraba: se repitieron seis clases (las
  del vídeo, una de fotos, arquitectura y todas las pantallas) y la compilación para iPhone, EXIT 0. Nueva: VideoAspectoTest (25).
- Dos revisiones independientes: la primera confirmó 13 observaciones (dos eran pruebas incompletas) y la segunda 5. La más seria: mover el volumen
  mientras el vídeo pasaba de un trozo a otro cambiaba los dos. Corregidas, salvo una de la segunda que resultó no ser un fallo al probarla.
  Lo cambiado tras la segunda no ha tenido otra lectura.
- Fase roja: 46 cambios metidos; 41 detectados a la primera, 4 tras reforzar las pruebas, y el otro era el código que sobraba, ya quitado.
- Capturas a 320 y 430 con letra 100, 150 y 200 %, y Sonido en todos los temas.

Sin probar en iPhone: cómo se ve y se oye todo esto (giros, espejo, cambios de volumen, voz al cambiar la velocidad), los gestos y VoiceOver.
La parte 2, el color, está arriba.

## 24-dic-2026 · Editor de vídeo, bloque 3a: unir, recortar, ordenar y exportar (hecho en el PC; ningún vídeo de verdad todavía)

- «Editor de vídeo», en Herramientas › Fotos, vídeo y diseño. Se eligen uno o varios vídeos de Fotos o de Archivos y se ponen en ese orden.
- Línea de tiempo con miniaturas: arrastrar mueve, pellizcar amplía, tocar lleva ahí y los bordes recortan. Botones para dividir, empezar o
  acabar aquí, mover, duplicar y quitar, siempre sobre el trozo que se ve. Deslizadores que van fotograma a fotograma.
- Se guarda solo, con deshacer y rehacer. Se puede seguir montando mientras llegan más vídeos.
- Exporta a Fotos o para compartir, hasta en 4K; avisa de cómo va, se puede cancelar y lo escrito se comprueba al acabar.

Pruebas, con un motor ficticio porque AVFoundation no existe en el PC:
- Batería de 82 clases (1224 pruebas), EXIT 0. Nuevas: VideoMontajeTest (16) y VideoPantallaTest (21). Compila para iPhone (EXIT 0).
- Dos revisiones independientes: la primera encontró 9 defectos distintos, y uno podía cerrar la app en el iPhone al abrir un proyecto; la
  segunda, uno. Todos corregidos, con prueba salvo lo que solo existe en iOS. Lo cambiado tras la segunda no ha tenido otra lectura:
  parar la línea de tiempo con el dedo y guardar el recorte a medias al salir de la app.
- Fase roja: 47 fallos metidos y 47 detectados, diez de ellos después de reforzar las pruebas.
- Capturas a 320 y 430 con letra 100, 150 y 200 %, tumbado y en todos los temas; miradas unas quince.

Sin probar en iPhone: todo lo que hace AVFoundation. Ver y oír el montaje, traer vídeos (también de iCloud), miniaturas, exportar, vídeos HDR,
girados o de distinto tipo juntos, llamadas a mitad, tiempo, memoria y batería; además, tocar con el dedo y VoiceOver.

Límites: el HDR sale con color normal; si se sale de AllThis, iOS puede cortar la exportación; las copias de los vídeos entran en la copia de
iCloud del iPhone (decidido: se quedan; pendiente poder dejarlas fuera avisando antes).

## 24-dic-2026 · Editor de fotos, bloque 2h: elegir un objeto tocándolo (hecho en el PC; sin ver lo que encuentra Vision)

- En Zonas, «Objeto»: el iPhone separa lo que destaca, cada cosa con su contorno y su número. Se tocan una o varias y «Usar» las convierte
  en una zona. Vale todo lo que ya había: ajustar, desenfocar o quitar el fondo, poner otra foto y corregir con el pincel.
- También se eligen con botones que dicen dónde está cada una, sin tocar la foto. Hasta «Usar» no cambia nada.
- Funciona con la foto recortada, girada, en espejo o con perspectiva; lo que queda fuera del recorte no se ofrece.
- Lo encontrado se recuerda mientras el editor está abierto: elegir otro no vuelve a buscar. Se enseñan hasta doce, los más grandes, y se dice si hay más.

Pruebas, con objetos ficticios porque Vision no existe en el PC:
- Batería de 80 clases (1187 pruebas), EXIT 0. Nueva: EditorObjetoTest (19). Después solo se han ampliado tres de esas pruebas, y vuelve a pasar.
  Compila para iPhone (EXIT 0).
- Dos revisiones independientes: la primera encontró 4 defectos, corregidos y con prueba; la segunda, ninguno. Después se quitaron tres
  comprobaciones que sobraban, y eso no ha tenido otra lectura.
- Fase roja: 36 fallos metidos y 34 detectados, cinco de ellos después de reforzar las pruebas. Los otros dos quitan una protección contra
  resultados que llegan justo al cancelar, y las pruebas no llegan a provocar ese momento.
- Capturas a 320 y 430 con letra 100, 150 y 200 % y en todos los temas; miradas cinco tras el último cambio de aspecto.

Sin probar en iPhone: qué separa Vision de verdad y si junta a varias personas en una, el tiempo y la memoria con doce objetos, tocar con el dedo y VoiceOver.

## 23-dic-2026 · Editor de fotos, bloque 2g: RAW (hecho en el PC; ningún RAW de verdad revelado todavía)

- Se abre un RAW desde Fotos o con «Abrir desde Archivos», que también sirve para fotos normales. El archivo se guarda tal cual.
- En Color, «Revelado»: luz, temperatura en kelvin, tinte, sombras, contraste por zonas y ruido. Parte de lo que propone cada foto y solo
  enseña lo que esa foto admite. Va antes que los demás ajustes y se hace siempre desde el RAW.
- Si Fotos no entrega el RAW, o el iPhone no lo sabe abrir, se abre la versión normal si la hay y se dice por qué.
- El revelado es de cada foto: copiar los ajustes a otra no lo lleva. Los proyectos de antes se abren igual.

Pruebas, con un revelado ficticio porque el PC no tiene otro:
- Batería de 79 clases: 78 bien y 1 mal (EditorTonoTest). Era la prueba, que confundía un campo nuevo con otro de igual nombre; precisada, pasa.
  Desde la batería solo han cambiado pruebas. Nueva: EditorRawTest (15). Compila para iPhone (EXIT 0).
- La vista reducida y lo exportado se diferencian menos de 0,5 niveles de 255 de media. Cambiar otros ajustes no vuelve a revelar.
- Dos revisiones independientes: 3 y 1 defectos, corregidos y con prueba, salvo la parte que solo existe en iOS. La corrección del último no ha
  tenido otra lectura.
- Fase roja: 38 fallos metidos y 38 detectados, dos de ellos después de reforzar las pruebas.
- Capturas a 320 y 430 con letra 100, 150 y 200 % y en todos los temas; miradas doce.

Sin probar en iPhone: el revelado real y sus colores, qué cámaras admite, que Fotos entregue el RAW (hay desarrolladores que dicen que a veces no),
el selector de Archivos, el tiempo de cada cambio y la memoria con 48 megapíxeles.

## 23-dic-2026 · Editor de fotos, bloque 2f (2 de 2): cuatro esquinas (hecho en el PC)

- En Perspectiva, «Marcar cuatro esquinas»: se pone un punto en cada esquina de una hoja, un cuadro o una pantalla y al enderezar se ve de
  frente, con sus proporciones. Se arrastra con lupa o se afina con botones. Se puede cambiar, quitar y deshacer.
- «Buscar la hoja» propone los puntos con Vision, en el iPhone. No se aplica nada hasta tocar «Enderezar».
- Las esquinas cruzadas, diminutas o casi de canto no se aceptan. Un proyecto dañado se abre con la foto entera.
- Las zonas, los giros, la perspectiva y el recorte funcionan encima. Copiar los ajustes a otra foto no copia las esquinas.

Pruebas:
- Batería de 78 clases (1151 pruebas), EXIT 0. Nueva: EditorEsquinasTest (13 en la batería; después se añadieron 2 y vuelve a pasar).
  Compila para iPhone (EXIT 0).
- Proporciones recuperadas en seis hojas ficticias inclinadas: menos de un 3 % de diferencia. El trozo al 100 % y lo exportado son idénticos en
  los 16 trozos probados.
- Una revisión independiente, con dos revisores: 4 defectos, corregidos y con prueba. Esas correcciones no han tenido otra lectura.
- Fase roja: 35 fallos metidos y 34 detectados, diez de ellos después de reforzar las pruebas. El otro quita una comprobación repetida al
  cancelar la búsqueda y no se notó.
- Capturas a 320 y 430 con letra 100, 150 y 200 % y en todos los temas; miradas seis tras las correcciones.

Sin probar en iPhone: la búsqueda real de la hoja, el dibujo con CIPerspectiveTransform, arrastrar los puntos, la lupa y VoiceOver.

## 23-dic-2026 · Editor de fotos, bloque 2f (1 de 2): perspectiva con mandos (hecho en el PC)

- En Editar, «Perspectiva»: dos mandos de hasta 25° en cada sentido, con botones de grado en grado. Pone rectas las líneas de un edificio o un
  cuadro, como si se girase la cámara. No deja esquinas vacías y recorta poco.
- Las zonas, lo pintado y las fotos puestas siguen en su sitio, y se pueden mover y girar con la perspectiva puesta. Al girar la foto o ponerla
  en espejo, la perspectiva va con ella. Copiar los ajustes a otra foto no la copia.
- Es una sola matriz para la vista, el trozo al 100 % y la exportación. Sin perspectiva, el dibujo usa el mismo camino de antes.

Pruebas:
- Batería de 77 clases (1136 pruebas), EXIT 0. Nueva: EditorPerspectivaTest (12 en la batería; después se añadieron 2 y vuelve a pasar).
  Compila para iPhone (EXIT 0).
- El trozo al 100 % y lo exportado son idénticos en los cuatro casos probados. La vista reducida se diferencia menos de 0,2 niveles de 255 de media.
- Vista de 1600 píxeles de una foto de 12 megapíxeles en el PC: unos 176 ms (95 ms sin perspectiva).
- Dos revisiones independientes: 1 defecto (girar una zona con dos dedos), corregido y con prueba.
- Fase roja: 21 fallos metidos y 21 detectados, seis de ellos después de añadir pruebas.
- Capturas a 320 y 430 con letra 100, 150 y 200 % y en todos los temas; miradas siete, y otras tres tras acortar el botón de restablecer.

La distancia de la cámara se supone la de la principal de un móvil (26 mm). Con un gran angular o un teleobjetivo las líneas también quedan
rectas, pero las proporciones pueden variar algo. Sin probar en iPhone: el dibujo con CIPerspectiveTransform, su borde, nitidez y tiempo.

## 23-dic-2026 · Editor de fotos, bloque 2e (3 de 3): otra foto de fondo (hecho en el PC)

- «Otra foto de fondo» con el sujeto o la persona encontrados, y «Poner otra foto» en cualquier zona. Se coloca con el dedo o con mandos, se
  amplía hasta 5 veces y llena siempre el marco. El color, el filtro y los efectos de toda la foto también le llegan.
- La foto elegida se copia al proyecto. Mientras llega se puede seguir editando o cancelar: va a la zona que la pidió aunque cambie de sitio, y
  si esa zona ya no está, se avisa y no se pone en otra. Con el editor cerrado, llega igual.
- Las copias que ningún paso del historial usa se quitan al guardar o al abrir el proyecto; nunca durante una exportación ni mientras llega una foto.

Pruebas:
- Batería de 76 clases (1124 pruebas), EXIT 0. Nueva: EditorOtraFotoTest (23). Compila para iPhone (EXIT 0).
- La vista previa y lo exportado se diferencian menos de 4,4 niveles de 255 de media. Vista de 1600 píxeles en el PC: unos 335 ms (la primera, 652).
- Tres lecturas independientes: 10, 2 y 3 defectos, corregidos y con prueba. Las correcciones de la tercera no han tenido otra lectura.
- Fase roja: 33 fallos metidos y 32 detectados, cuatro de ellos después de reforzar las pruebas. El otro no cambia el comportamiento (quita una
  comprobación redundante).
- Capturas miradas: 320 y 430 con letra 100 y 200 %, y los 15 temas.

Sin probar en iPhone: el dibujo por franjas de la segunda foto, memoria y tiempo con 48 megapíxeles, los gestos y VoiceOver.

## 23-dic-2026 · Editor de fotos, bloque 2e (2 de 3): quitar el fondo y guardar en PNG (hecho en el PC)

- Con el sujeto o la persona encontrados, «Quitar el fondo» en un toque. Cualquier otra zona también puede dejarse transparente.
- Lo transparente se ve sobre cuadros, también al 100 %. Al exportar se guarda en **PNG**; sin nada transparente sigue siendo JPEG.
- Lo quitado del todo no queda escondido en el archivo: esos píxeles se guardan vacíos.
- El borde se limpia del color del fondo que había, también al cambiarlo por un color liso. La nitidez no saca el contorno del fondo quitado.
- Los archivos de más de 80 MB pasan a Fotos como archivo, sin cargarlos enteros en memoria.

Pruebas:
- Batería de 75 clases (1101 pruebas), EXIT 0. Nueva: EditorRecorteTest (19); después de la batería se reforzaron tres de sus pruebas y vuelve a
  pasar. Compila para iPhone (EXIT 0).
- Resto del color del fondo en el borde, en la foto de prueba: 3 niveles de 255 como mucho (sin limpiar, 64).
- Vista previa de 1600 píxeles en el PC: unos 275 ms (190 ms con un color liso). Es más lento que antes de limpiar el borde (130 y 115 ms).
- Dos revisiones independientes: 6 y 2 defectos, corregidos y con prueba. Las correcciones de la segunda no han tenido otra lectura.
- Fase roja: 21 fallos metidos y 21 detectados, tres de ellos después de reforzar las pruebas.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, y los 15 temas.

Falta: poner otra foto de fondo. Lo que ya era transparente en la foto original sale en blanco. Sin probar en iPhone: el PNG que escribe
Core Image, Fotos con archivos grandes, tiempo, memoria y pelo o bordes finos de verdad.

## 23-dic-2026 · Editor de fotos, bloque 2e (1 de 3): desenfocar o cambiar de color el fondo (hecho en el PC)

- **Desenfoque**, un mando más en todas las zonas, y **rellenar con un color** liso (los mismos colores que en Diseño).
- Con el sujeto o la persona encontrados, dos atajos: «Desenfocar el fondo» y «Fondo de un color». Si la zona ya tiene ajustes se respeta y el
  fondo va en otra; si el fondo ya está hecho, se cambia ese.
- El color del sujeto no entra en el desenfoque del fondo, así que no deja cerco (`data/PhotoBlur.kt`). La vista al 100 % dibuja el margen que
  pide el desenfoque.

Pruebas:
- Batería de 74 clases (1081 pruebas), EXIT 0; después se añadió una prueba más y su clase pasa. Nueva: EditorFondoTest (15). Compila para
  iPhone (EXIT 0).
- Comparado con el desenfoque gaussiano calculado píxel a píxel: 6 niveles de 255 como mucho. Un trozo da lo mismo que la imagen entera (1
  nivel). La vista previa se parece de media en menos de 4 niveles, con una foto de prueba llena de grano.
- En el PC, unos 130 ms por vista previa de 1600 píxeles.
- Revisión independiente: 3 defectos, corregidos y con prueba; sin segunda lectura.
- Fase roja: 15 fallos metidos y 14 detectados. El otro solo calcula de más: la foto sale igual.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, y los 15 temas; después se subió el mando de desenfoque al primer sitio en los fondos.

Falta: poner otra foto de fondo y guardar con fondo transparente. Es un desenfoque uniforme: no imita la profundidad ni los círculos de luz de
un objetivo. Sin probar en iPhone: tiempo y memoria.

## 23-dic-2026 · Editor de fotos, bloque 2d (3 de 3): sujeto y personas (hecho en el PC; sin ver el resultado real)

- **Sujeto** y **Persona**, dos zonas que busca el propio iPhone con Vision, sin red. Los ajustes actúan solo ahí o, con «Actuar en el
  fondo», en el resto. Se corrige pintando lo que falte o borrando lo que sobre, con el mismo pincel.
- Mientras busca se puede seguir editando y cancelar. Si no encuentra nada lo dice y deja reintentar. Donde no hay Vision no se ofrece.
- La selección se guarda en el proyecto, comprimida y una sola vez (`data/PhotoAreas.kt`, hasta 2048 cuadros de lado): al reabrir no se busca
  otra vez. Si ese dato se daña, no se aplica, se avisa y no se borra.
- iPhone: `PhotoFinderIos.kt`, con VNGenerateForegroundInstanceMaskRequest (iOS 17) y VNGeneratePersonSegmentationRequest (iOS 15).

Pruebas:
- Batería de 73 clases (1067 pruebas), EXIT 0. Nueva: EditorSujetoTest (16), con una silueta de ejemplo en lugar de Vision. Compila para
  iPhone (EXIT 0).
- Vista previa frente a lo exportado: 4 niveles de 255 de diferencia como mucho en los puntos medidos.
- Dos revisiones independientes: 8 defectos y luego 1 más, corregidos. El último, por lectura y con las pruebas pasando, sin una prueba propia.
- Fase roja: 22 fallos metidos y 21 detectados. El otro quita la comprobación de que no se ha cancelado justo al llegar el resultado: es un
  instante que no se puede provocar de forma fiable.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, buscando y con error, y los 15 temas.

**Falta un iPhone** para saber lo bien que recorta, si la silueta cae en su sitio, cuánto tarda, la memoria con una exportación a la vez y qué
dice VoiceOver. Con varios objetos los toma todos: elegir uno tocándolo no está hecho. Tampoco cambiar o quitar el fondo.

## 23-dic-2026 · Editor de fotos, bloque 2d (2 de 3): pincel (hecho en el PC)

- **Pincel**, tercera clase de zona: se pinta con el dedo dónde actúan los ajustes y con «Borrar» se quita. Tamaño y borde suave. Cada trazo
  se deshace por separado; hasta 200 trazos por pincel.
- Lo pintado va anclado a la foto y se convierte en una máscara de 1024 cuadros de lado mayor, la misma para la vista previa y para exportar
  (`data/PhotoBrush.kt`). En una foto de 8000 píxeles, cada cuadro son unos 8: no sirve para bordes de un píxel.
- En el archivo del proyecto cada trazo se escribe una sola vez, aunque haya 100 pasos. Los proyectos de antes se abren igual.
- Lo que hace otro dedo mientras se pinta (Deshacer, Quitar, un mando) manda sobre el trazo. Deshacer con un trazo a medias quita solo ese.
- Pintar o mover una zona desde el borde izquierdo de la foto ya no cuenta como gesto de volver. Desde fuera de la foto sigue igual.
- Las máscaras guardadas se sueltan al cerrar el editor y tras las miniaturas y los lotes.

Pruebas:
- Batería de 72 clases (1051 pruebas): 71 a la primera. Falló una prueba de descargas ajena al editor, que miraba la cola un instante antes de
  vaciarse. Ahora espera la misma condición y la clase pasa. Nueva: EditorPincelTest (20). Compila para iPhone (EXIT 0).
- Vista previa y trozo al 100 % frente a lo exportado: como mucho 5 y 3 niveles de 255 de diferencia en los puntos medidos.
- Velocidad de la máscara en el PC: 6,5 ms por movimiento con 199 trazos; 4,6 ms con el pincel más grande y 400 puntos.
- Dos revisiones independientes: 12 hallazgos (uno repetido) y luego 2 más, corregidos. Los 2 últimos los comprueban pruebas, sin otra revisión.
- Fase roja: 18 fallos metidos y 16 detectados. Los otros dos son el texto de pincel lleno, porque el cambio metido dejaba igual la parte que
  se comprueba, y un punto de más dibujado sobre la foto, que no tiene prueba.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, y, antes de los arreglos (que solo cambiaron textos), los 15 temas.

Falta del 2d: sujeto y persona con Vision. Sin probar en simulador ni en iPhone: pintar con el dedo, tiempo y memoria, el gesto de volver
del propio iOS mientras se pinta, y VoiceOver (con VoiceOver no se puede pintar; el óvalo y el degradado sí se manejan con mandos).

## 23-dic-2026 · Editor de fotos, bloque 2d (1 de 3): ajustes por zonas (hecho en el PC)

- **Zonas**, grupo nuevo del editor: un óvalo o un degradado donde cambian solo ahí la luz, el contraste, las altas luces, las sombras, la
  saturación y la temperatura. Hasta 8 por foto; se duplican, se invierten y se quitan.
- Se mueven con un dedo y, con dos, cambian de tamaño y giran. Todo se puede hacer también con deslizadores y botones.
- Van ancladas a la foto: recortarla o girarla después no las mueve. Copiar los ajustes a otra foto no las lleva.
- La cuenta está en `data/PhotoZones.kt`, fila a fila, igual en iPhone y en PC. Actúan después del color y del filtro de la foto entera y
  antes de la nitidez y la viñeta. En iPhone la imagen pasa por memoria, como en 2b, solo si hay alguna zona. Panel: `ui/PhotoZonesPanel.kt`.

Pruebas:
- Batería de 71 clases (1031 pruebas), EXIT 0. Nuevas: EditorZonasTest (9) y EditorZonasPantallaTest (8). Compila para iPhone (EXIT 0).
- Vista previa y trozo al 100 % frente a lo exportado: como mucho 3 niveles de 255 de diferencia en los puntos medidos.
- Dos revisiones independientes: 5 defectos y luego 2 más, corregidos. El peor: con la foto girada, «Izquierda o derecha» la movía hacia
  abajo. El último arreglo (dos zonas iguales al rehacer) lo comprueba una prueba, sin otra revisión.
- Fase roja: 18 fallos metidos y 17 detectados. El otro quita una protección que está dos veces: lo movido se guarda igual.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, y los 15 temas.

Falta del 2d: pincel, y sujeto y persona con Vision. Sin probar en simulador ni en iPhone: gestos reales, tiempo y memoria con fotos
grandes, y VoiceOver.

## 23-dic-2026 · Editor de fotos, bloque 2c: mis ajustes y varias fotos a la vez (hecho en el PC)

- **Mis ajustes**, en Efectos: guarda con nombre el color, el filtro y los efectos de una foto (hasta 50), cópialos y pégalos en otra.
  El recorte y los giros no entran. Un archivo de ajustes que no se puede leer se dice y no se pisa.
- **Seleccionar**, en la lista: pon unos ajustes o quítalos en varias fotos, y expórtalas juntas a Fotos o a la hoja de compartir.
  Si una falla, las demás siguen y se dice cuál. «Deshacer en todas» respeta las que se hayan editado después.
- El aviso del lote va fijo bajo la lista: dentro de ella no se veía con la lista bajada.
- Piezas: `data/PhotoLooks.kt`, `data/PhotoLots.kt`, `ui/PhotoLooksPanel.kt`. La cola de exportación sigue siendo una sola.
- Si Fotos falla a mitad, ahora se apuntan las que sí se guardaron.

Pruebas:
- Batería de 69 clases (1014 pruebas), EXIT 0. Nueva: EditorLotesTest (25). Compila para iPhone (EXIT 0). Después solo se amplió una
  prueba, que pasa.
- Dos revisiones independientes. La primera confirmó unos 20 defectos, algunos el mismo por dos caminos; los peores: ajustes y exportación
  a la vez podían pisarse, una foto borrada a mitad se guardaba igual y «Deshacer en todas» se perdía al abrir una foto. La segunda,
  sobre las correcciones, encontró 3 más. Corregidos todos; los 3 últimos no han tenido otra revisión.
- Fase roja: 22 fallos metidos y 21 detectados, uno de ellos con una comprobación añadida. El otro no cambia el resultado: solo prepara
  de más una foto ya borrada.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, y la selección en los 15 temas.

Sin probar en simulador ni en iPhone: compartir y guardar varias fotos de verdad, memoria con lotes grandes, el teclado y VoiceOver.

## 23-dic-2026 · Editor de fotos, bloque 2b: nitidez, ruido y viñeta (hecho en el PC)

- **Efectos** tiene tres partes: Filtros, Detalle (nitidez y quitar ruido) y Viñeta (oscurecer o aclarar, centro libre y suavidad).
- **Ver al 100 %:** un píxel de la foto, uno de la pantalla. Se mueve con el dedo o con acciones de VoiceOver, y «Antes» enseña el
  mismo trozo sin editar. Pieza propia: `ui/PhotoCloseUp.kt`.
- La cuenta está en `data/PhotoDetail.kt`, fila a fila, y es la misma en iPhone y en PC: Apple no publica la fórmula de sus filtros.
  En iPhone la imagen pasa por memoria (4 bytes por píxel: unos 200 MB con 50 MP) solo si se usa algo de esto.

Pruebas:
- Batería de 68 clases (988 pruebas), EXIT 0; después se añadió una prueba más, que pasa. Nuevas: EditorDetalleTest (7) y
  EditorDetallePantallaTest (7). Compila para iPhone (EXIT 0).
- En la foto de prueba, la vista previa se aparta de lo exportado 1,2 niveles de 255 de media (27,5 sin aplicar el detalle).
- Exportar un recorte de 1538 × 2308 con todo puesto tarda cerca de 1 s en el PC.
- Fase roja: 10 fallos metidos. Uno escapó (la escala del ruido en fotos grandes); con una prueba nueva se detectan los 10.
- Revisión independiente: 9 defectos confirmados, algunos el mismo por dos caminos, y corregidos. Los peores: dos arrastres seguidos
  contaban doble y la nitidez no hacía nada en imágenes de menos de 600 px. Las correcciones no han tenido una segunda revisión.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, y la viñeta en los 15 temas.

Sin probar en simulador ni en iPhone: tiempo y memoria con fotos grandes, el paso de Core Image a memoria y vuelta, y VoiceOver.

## 23-dic-2026 · Editor de fotos, bloque 2a: color avanzado (hecho en el PC)

- **Ajustes nuevos:** altas luces, sombras, blancos, negros, viveza y tinte, junto a los cuatro que ya había.
- **Curvas** general, roja, verde y azul (hasta 10 puntos), con el dedo o con fichas, deslizadores y botones, y cinco curvas de partida.
- **Por color:** tono, saturación y luminosidad de ocho colores. **Sombras y luces:** un color para cada una.
- `data/PhotoTone.kt` calcula una tabla de color de 64 × 64 × 64 que leen igual la vista previa y la exportación; en iPhone, con
  CIColorCube. El panel está en `ui/PhotoColorPanel.kt`. Los proyectos de antes se abren igual.
- Un filtro puesto encima de otros ajustes actúa ahora sobre colores ya recortados: con mucha luz puede verse distinto que en el bloque 1.

Pruebas:
- Batería de 66 clases (975 pruebas), con todas las del editor y las que usan lo cambiado: EXIT 0. Nuevas: EditorTonoTest (9) y EditorColorPantallaTest (10).
- Precisión de la tabla frente a la cuenta exacta: con un solo mando al máximo, menos de 3 niveles de 255. Con 200 ediciones al azar, casi
  todas exageradas: media 0,08, y 126 de 1.200.000 valores se apartan más de 8; el peor, 33. El límite que se puso primero para el peor
  caso era 22 y no se cumple: se dejó en 40 y se añadieron los otros dos. Calcular la tabla tarda unos 16 ms en el PC.
- Fase roja: 12 fallos metidos; 11 detectados. El otro (consumir solo el primer toque sobre la curva) no hizo fallar nada; otro más fuerte en el
  mismo sitio sí se detecta, pero al añadir un punto: que el panel se desplace desde la curva se comprueba, sin un fallo que lo demuestre.
- Revisión independiente: 7 defectos confirmados (5 de la app y 2 de las pruebas) y corregidos. El peor: con un filtro y mucha luz, tocar
  una curva cambiaba el brillo de golpe. Las correcciones no han tenido una segunda revisión.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, y la curva en los 15 temas. Compila para iPhone (EXIT 0).

Sin probar en simulador ni en iPhone: el resultado de CIColorCube, la fluidez al arrastrar y VoiceOver.

## 23-dic-2026 · Estudio de diseño: llevar objetos a otra página (hecho en el PC)

- **«Llevar a otra página»** con uno o varios elegidos: mover o copiar, a una página que ya existe (se ven en miniatura) o a una nueva.
  Quedan en el mismo sitio, los grupos siguen siendo grupos y se deshace de una vez (`DesignHistory.carry`). Lo fijado solo se copia.

Pruebas: las 10 clases del estudio y ArquitecturaTest (144 pruebas), EXIT 0. Fase roja: 8 reglas rotas a propósito, detectadas. El diálogo
se mide en ventanas de 320 y 430 con letra 100, 150 y 200 %, y se han mirado sus capturas y los 15 temas. Compila para iPhone (EXIT 0).
Sin revisión independiente. Sin probar en simulador ni en iPhone.

## 23-dic-2026 · Estudio de diseño, entrega D6: «Otro tamaño» (hecha en el PC)

- **Pasar un diseño a otra medida**, desde la lista o desde Páginas. Se ve antes y después, página a página, y nada cambia hasta aceptar:
  una copia (el original no se toca) o el mismo diseño, con deshacer. Valen los tamaños habituales o una medida propia.
- **Dos formas** (`data/DesignAdapt.kt`): «Repartir» ocupa todo el lienzo nuevo; «Tal cual» lo deja junto y centrado.
- Círculos, grupos, logos y objetos girados no se deforman, y lo que llevan dentro va con ellos. Lo que tocaba un borde sigue en él.
- Avisa si un texto queda muy pequeño, si algo se sale o se pisa, o si una pieza no puede encoger más.
- La escala elegida para exportar baja sola si ya no cabe en la medida nueva.

Pruebas:
- 64 clases (952 pruebas), con todas las del estudio y las que usan lo cambiado: EXIT 0. Nueva: DisenoFormatoTest (13).
- Las 32 plantillas, con todas sus páginas, en los 7 tamaños y de las dos formas: nada que antes estuviera separado se pisa ni se sale.
- Fase roja: 27 reglas rotas a propósito. Tres escaparon al principio; se reforzaron las pruebas y ahora se detectan las 27.
- Dos revisiones independientes. La primera confirmó 10 defectos y la segunda, sobre las correcciones, 8 más. Corregidos. Los peores: un
  texto se salía de su círculo, «Tal cual» engordaba las tiras finas del borde y, con el disco lleno, la vista previa no dejaba volver.
- Capturas miradas: 320 y 430 con letra 100 y 200 %, los 15 temas y las 32 plantillas (primera página) en todos los tamaños.
- Compila para iPhone (compileKotlinIosArm64, EXIT 0).

Sin probar en simulador ni en iPhone. Tampoco tiene prueba que la copia acabe justo mientras se cierra la pantalla (0,3 s): está protegido
en el código. Límites: un grupo que toca dos bordes opuestos se centra, y lo que tocaba un solo borde puede despegarse; la vista previa lo enseña.

## 23-dic-2026 · Estudio de diseño, D5b: letras propias (hecha en el PC)

- **Traer archivos .ttf y .otf** desde «Mi estilo» o desde el panel de letra del editor. Hasta 10 letras y 10 MB por archivo. Se elige
  con el selector de Archivos de iOS (`LetterPicker`); el original no se toca. No se añade ninguna librería.
- La normal, la negrita y la cursiva de una misma letra **se juntan**. Un archivo variable da también su negrita.
- Avisa de los signos del español que le falten a una letra («ñ», «€»…): esos salen con otra.
- **Cada diseño lleva su copia** (`data/DesignLetters.kt`): quitar la letra de «Mi estilo» no cambia los diseños ni los estilos guardados.
  El archivo se borra cuando ya no lo necesita nadie.
- Si falta el archivo, el panel lo dice, y el texto se ve y se exporta con la letra del sistema.
- El proyecto pasa a la versión 5. Los anteriores se abren igual.

Pruebas:
- 63 clases (931 pruebas), con todas las del estudio y las que usan lo cambiado: EXIT 0. Nueva: DisenoLetrasTest (9).
- Archivos cortados y estropeados al azar: se rechazan o se leen, sin fallar.
- Fase roja: 17 fallos metidos. A la primera se detectaron 15; se reforzaron las pruebas y los otros 2 también se detectan.
- Revisión independiente: 9 hallazgos confirmados (algunos, el mismo por dos caminos) y corregidos. El peor: quitar una letra podía
  dejar sin ella a un estilo guardado.
- Capturas miradas: «Mi estilo» en 320 y 430 con letra 100 y 200 % y en los 15 temas, una plantilla y un diseño.
- Compila para iPhone (compileKotlinIosArm64, EXIT 0).

Sin probar en simulador ni en iPhone: el selector de letras de iOS, la carga de la letra allí y la memoria con archivos grandes. No se
admiten colecciones (.ttc) ni letras web (.woff). AllThis no comprueba la licencia: se pide usar solo letras con permiso.

## 23-dic-2026 · Estudio de diseño, entrega D5: «Mi estilo» (hecha en el PC, menos los archivos de letra propios)

- **Mi estilo:** hasta 12 colores, una letra para los títulos y otra para el resto, y hasta 10 logos. Se guarda en el iPhone
  (`data/DesignKit.kt`). Si el archivo no se puede leer, se dice y no se pisa.
- **En las plantillas:** «Mi estilo» sale como una combinación más de colores en las 32.
- **En un diseño hecho:** «Poner mi estilo en todo el diseño» cambia colores y letras en todas las páginas, con deshacer. Los textos se
  siguen leyendo, salvo encima de una foto, donde no se comprueba. Lo fijado no cambia.
- **Logos:** entran en la esquina, con su transparencia. Cada diseño lleva su copia: quitar el logo del estilo no lo toca.
- Un color de un diseño se guarda en «Mi estilo» desde el propio editor.

Pruebas:
- 59 clases (909 pruebas), con todas las del estudio y las que usan lo cambiado: EXIT 0. ArquitecturaTest, TodasLasPantallasTest,
  CapturasDisenoTest y CapturasEditorTest: EXIT 0.
- Lectura: 21 juegos de colores en las 32 plantillas y 300 diseños al azar con degradados, formas y un texto fijado.
- Fase roja: 10 fallos metidos, 10 detectados.
- Revisión independiente: 8 defectos confirmados y corregidos. Los peores: un texto en la esquina vacía de una elipse podía quedar del
  color del fondo, y con letra grande no se llegaba a «Quitar este color».
- Capturas miradas: la pantalla, una plantilla y «Añadir» en 320 y 430 con letra 100 y 200 % (no todas las combinaciones), y 8 de los
  15 temas.
- Compila para iPhone (compileKotlinIosArm64, EXIT 0).

Sin probar en simulador ni en iPhone. Los archivos de letra propios se añadieron después (D5b, arriba). «Mi estilo» no va en
las copias de AllThis, como los diseños.

## 23-dic-2026 · Estudio de diseño, entrega D4: varias páginas (hecha en el PC)

- **Hasta 50 páginas por diseño.** Panel con miniaturas: ver, añadir, duplicar, ordenar y quitar. Todo se deshace con el mismo botón,
  y deshacer algo de otra página la enseña.
- **PDF con todas las páginas**, o solo la que se ve. En PNG o JPEG sale una imagen por página, a Fotos o a la hoja de compartir.
- **Memoria:** al exportar solo hay una página dibujada a la vez y el PDF se escribe por partes (`PdfPages.Writer`, `AppDisk.append`).
- **8 plantillas originales de varias páginas** (`data/DesignTemplatesPages.kt`): 4 presentaciones y 4 documentos A4. Son 32 en total.
- El mismo fondo en todas las páginas con un toque.
- Una foto que tarda en llegar va a la página donde se pidió. Al volver tras el bloqueo se sigue en la página que se veía.
- El proyecto pasa a la versión 4 (`data/DesignPages.kt`). Los anteriores se abren igual, con su historial.

Pruebas:
- Estudio: DisenoTest 10, DisenoProyectosTest 15, DisenoEstiloTest 12, DisenoPlantillasTest 6, DisenoPaginasTest 7,
  DisenoPantallaTest 35 y CapturasDisenoTest 5: EXIT 0. Otras 52 clases que usan lo cambiado (810 pruebas),
  ArquitecturaTest y CapturasEditorTest: EXIT 0.
- Calidad de cada página de las 32 plantillas en las 8 combinaciones: contraste, márgenes y textos que no se pisan.
- Fase roja: 16 fallos metidos, 15 detectados. El otro no cambia el resultado, porque el tamaño del PDF se comprueba además al final.
- Revisión independiente: 12 defectos confirmados y corregidos. Los peores: una foto tardía podía sustituir la de otra página, y borrar
  un diseño no paraba el guardado de sus páginas en Fotos.
- Capturas miradas: las 8 plantillas nuevas; páginas y exportar en 320 y 430 con letra 100 y 200 %, y el panel en 5 de los 15 temas.
- Compila para iPhone (compileKotlinIosArm64, EXIT 0).

Sin probar en simulador ni en iPhone: memoria con muchas páginas, compartir varios archivos y guardar varias imágenes en Fotos.
Falta: pasar objetos de una página a otra (hoy se duplica la página). No hay PPTX. No se ha hecho la comparación con Canva.

## 23-dic-2026 · Estudio de diseño, entrega D3: plantillas propias (hecha en el PC)

- **24 plantillas originales**, cuatro por tipo: cartel, invitación, tarjeta, publicación, historia y collage. Están dibujadas en el
  código (`data/DesignTemplates.kt`), sin imágenes de otros ni descargas, y cada una admite las 8 combinaciones de color.
- **Buscar** con frases normales («invitación de boda»), filtrar por tipo y marcar favoritas. Mirar una no crea nada.
- **Rellenar:** una lista con todos los textos y fotos, sin buscarlos en el lienzo.
- **Fotos en su marco:** llenan el hueco sin deformarse, con forma, acercamiento y encuadre. Cambiar la foto conserva el marco.
- **Textos que encajan:** si se escribe más, la letra baja y no pisa lo demás. Se puede quitar o poner en cualquier texto.
- **Duplicar un diseño** con sus fotos. Un hueco sin foto no sale al exportar, y se avisa.
- El proyecto pasa a la versión 3. Los anteriores se abren igual.

Pruebas:
- Estudio: DisenoTest 10, DisenoProyectosTest 15, DisenoEstiloTest 12, DisenoPlantillasTest 6, DisenoPantallaTest 26 y
  CapturasDisenoTest 4 (73): EXIT 0. Otras 22 clases que usan lo cambiado (365 pruebas): EXIT 0.
- Calidad de las 24 plantillas en las 8 combinaciones: contraste de 3 (letra grande) o 4,5, sin textos encimados ni fuera de margen.
  Al principio fallaban 5 plantillas y se corrigieron.
- Fase roja: 10 fallos metidos, 10 detectados.
- Revisión independiente: 12 defectos, los 12 corregidos (duplicar no llevaba lo que quedó sin guardar, una foto que llegaba durante un
  arrastre se perdía, el buscador fallaba con «de»...).
- Capturas miradas: las 24 plantillas, 320 y 430 con letra 100 y 200 %, y el catálogo en los 15 temas. Son anteriores a las últimas
  correcciones, que añaden un aviso y un botón.
- `compileKotlinIosArm64` EXIT 0. **Sin probar en simulador ni en iPhone:** el aspecto con las letras del iPhone (en el PC se
  sustituyen varias), la fluidez del catálogo, la memoria con fotos acercadas y VoiceOver.

## 23-dic-2026 · Estudio de diseño, entrega D2 (hecha en el PC)

- **Letras:** hasta 13 del sistema (solo salen las que tiene el aparato; no se incluye ninguna), hueco entre letras y entre líneas.
- **Color:** degradado de dos colores con dirección en textos, formas y fondo; 8 combinaciones propias y los colores del propio diseño.
- **Estilos** con nombre para cualquier diseño, en `Documentos/disenos/estilos.json`. Si no se puede leer, se dice y no se escribe encima.
- **Varios objetos:** elegir tocando o en Capas, agrupar, alinear, repartir, mover con guías, ampliar y girar, también con controles
  exactos. Si uno está fijado, no se mueve ninguno.
- El proyecto pasa a la versión 2. Los de D1 se abren igual.

Pruebas:
- DisenoTest 10, DisenoProyectosTest 15, DisenoEstiloTest 12, DisenoPantallaTest 22, CapturasDisenoTest 3: EXIT 0.
- Consumidores: EditorFotoTest 31, EditorFotoPantallaTest 20, CapturasEditorTest 2, TodasLasPantallasTest 3, MisEspaciosTest 10 y
  ArquitecturaTest 3: EXIT 0. No se han repetido las otras 21 clases de D1.
- Fase roja: 10 fallos metidos, 10 detectados.
- Revisión independiente: 8 defectos distintos, los 8 corregidos (el degradado tapaba los emojis, cambiar un color de varios mezclaba
  los demás, grupos de un solo objeto, sin controles exactos para un grupo...). Las pruebas encontraron otro: al arrastrar algo fijado se
  movía lo de debajo.
- Capturas de los paneles nuevos miradas a 320 y 430, letra 100 y 200 %.
- `compileKotlinIosArm64` EXIT 0. **Sin probar en simulador ni en iPhone:** qué letras salen de verdad, gestos con varios objetos,
  VoiceOver y fluidez al arrastrar.

## 23-dic-2026 · Estudio de diseño, entrega D1 (hecha en el PC)

Está en Herramientas › Fotos y diseño y en el buscador.

- **Lienzo:** 7 tamaños habituales y medida propia. Textos, fotos y formas. Mover con guías, ampliar y girar con tiradores o dos dedos,
  capas, fijar, duplicar, opacidad, colores con nombre o en hexadecimal. Todo se puede hacer también con controles exactos, sin gestos.
- **Guardado:** `Documentos/disenos/<id>/`, atómico al soltar, con 100 pasos de historial. Un diseño dañado o de una versión posterior se
  enseña y no se toca. Lo que no se pudo guardar y el texto a medio escribir vuelven tras el bloqueo de la app. CleanThis no lo ofrece.
- **Fotos:** copia exacta. PNG y WebP conservan la transparencia; un TIFF transparente sale en blanco y se avisa.
- **Exportar:** PNG, JPEG o PDF al 50, 100 o 200 % (hasta 16 MP). Usa el mismo dibujo que la pantalla y la misma cola que las fotos.
  Si falta una imagen no se exporta. El PDF lleva la página como imagen: su texto no se puede seleccionar, y se dice.

Pruebas:
- DisenoTest 10, DisenoProyectosTest 15, DisenoPantallaTest 17, CapturasDisenoTest 2: EXIT 0.
- Consumidores: el editor de fotos y las pantallas (6 clases, 69 pruebas) y otras 21 clases (351 pruebas), EXIT 0.
- Fase roja: 20 fallos metidos, 19 detectados (uno se escapó al principio y se reforzó su prueba). El otro era redundante: el modelo ya
  impide mover un objeto fijado.
- Tres lecturas independientes: 21 defectos. 20 corregidos; queda comprobar en un iPhone el color de los PNG en Display P3.
- Capturas miradas a 320 y 430, letra 100 y 200 %, y en los 15 temas.
- `compileKotlinIosArm64` EXIT 0. **Sin probar en simulador ni en iPhone:** gestos, VoiceOver, memoria, HEIC, Fotos y compartir.

Límites: las fotos que se quitan de un diseño ocupan sitio hasta borrarlo (así deshacer siempre las encuentra). Los diseños no van en las
copias de AllThis. Sin agrupar, alinear varios, plantillas ni varias páginas: son las entregas siguientes.

## 22-dic-2026 · Estudio de diseño, base de la entrega D1

- Modelo del lienzo, dibujo único para pantalla y exportación, PNG, JPEG y PDF propio. Las pantallas llegaron el 23-dic.
- DisenoTest 10/10. El lienzo capturado y el archivo exportado difieren menos de 2 niveles de 255 de media. El PDF se abre con un
  lector ajeno.
- Fase roja: 9 fallos metidos, 7 detectados. Para otro se añadió una comprobación; el último cambia por igual pantalla y archivo.
- `compileKotlinIosArm64` EXIT 0. Sin probar en simulador ni en iPhone.

## 22-dic-2026 · Editor de fotos, bloque 1b (fidelidad del original)

- **Original exacto.** `PhotoPicker` (PHPicker, representación actual) copia el archivo elegido sin abrirlo: mismos bytes, formato y
  metadatos. Admite JPEG, HEIC/HEIF, PNG, WebP y TIFF. RAW y animaciones se rechazan con una explicación. HDR: no se conserva al exportar.
- **Tres archivos separados:** original, copia reducida de 2400 px en Caché (solo para la vista previa) y exportación, que siempre sale
  del original. Si el recorte pide más detalle del que tiene la copia, la vista previa vuelve al original.
- Las medidas se miran antes de descodificar. La foto que baja de iCloud lo dice y se puede cancelar.
- La copia conserva la ubicación dentro de AllThis y la pantalla lo dice; al exportar se quita.
- Lo transparente sale en blanco en el JPEG, y se avisa al exportar. PNG con transparencia: entrega D1.
- Los proyectos sin el campo nuevo se abren igual.

Pruebas:
- EditorFotoTest 31/31 y EditorFotoPantallaTest 20/20. Vista previa y exportación comparadas con un patrón de 3600 × 2400 y 4
  ediciones: diferencia media menor de 3 niveles de 255.
- Fase roja: 7 fallos metidos. Al principio se escaparon 2; se reforzaron sus pruebas y ahora se detectan los 7.
- Consumidores: 9 clases, 129 pruebas, EXIT 0. `compileKotlinIosArm64` EXIT 0.
- **Sin probar en simulador ni en iPhone:** el selector, HEIC, orientación EXIF, Display P3, iCloud y la memoria.

## 22-dic-2026 · Editor de fotos, bloque 1 (proyectos, edición básica y exportar)

Está en Herramientas › Fotos y en el buscador; no añade botones al Inicio. Plan, criterios de calidad, estudio de diseño e ideas
investigadas: `docs/IOS_EDITOR_MULTIMEDIA_PLAN.md`.

Qué hace:
- Recortar con proporciones, girar, espejo, enderezar, luz, contraste, saturación, temperatura y 8 filtros propios con intensidad.
- Antes/después, deshacer y rehacer. Se guarda solo al soltar cada control.
- Exporta un JPEG nuevo a Fotos o a la hoja de compartir, con tamaño, calidad, cancelar y reintentar.

Cómo está hecho:
- `PhotoEdit` (geometría y color), `PhotoProjects` (disco), `PhotoEngine` (Core Image en iPhone, Java2D en el PC).
- `PhotoRenders`: los dibujos van en cola, de uno en uno.
- `PhotoExporter` y `PhotoShelf`: exportar, crear y borrar siguen aunque la pantalla se cierre o se bloquee la app.
- Lo que el disco no admite se conserva en memoria hasta volver al proyecto. Si AllThis se cierra del todo antes, se pierde.

Dos revisiones independientes del código (22 hallazgos). Corregidos antes del commit, entre otros:
- cancelar y reintentar acumulaba dibujos en memoria;
- salir durante la exportación la cortaba sin avisar;
- reintentar un «Compartir» cancelado guardaba en Fotos;
- la miniatura podía ser de otra edición;
- un borrado confirmado podía no hacerse al salir de la lista;
- el botón «Quitar» de la intensidad la subía al 100 % (ahora dice «Al 100 %»).

Pruebas (22-dic):
- EditorFotoTest 25/25, EditorFotoPantallaTest 19/19, CapturasEditorTest 2/2 y ArquitecturaTest 3/3, sobre el código final.
- Fase roja del motor: 11 fallos metidos a la vez, 14 de 21 pruebas fallan. De recorridos y correcciones: 18 fallos metidos en tres
  tandas; 15 los detecta su prueba, 1 cae en la misma prueba que otro y no se vio por separado, y 2 no cambian el resultado en el PC.
- Consumidores sobre el código final: 20 clases, 309 pruebas, EXIT 0.
- `compileKotlinIosArm64` EXIT 0.
- 46 capturas ficticias fuera del repositorio: 320 y 430, letra 100/150/200 % y los 15 temas.

Pendiente:
- **Nada probado en simulador ni en iPhone:** Core Image, orientación EXIF, fotos Display P3, memoria con 48 MP, VoiceOver y permiso de Fotos.
- El selector que recodificaba la foto se sustituyó en el bloque 1b.

## 22-dic-2026 · Buscador universal con operadores y búsquedas guardadas

`SearchQuery` (módulo asistente) entiende estos operadores:
- `"frase"`;
- `-palabra` (solo al principio de una palabra: «Coca-Cola» se busca entera);
- `a OR b` (OR en mayúsculas, porque «o» es palabra normal);
- `tipo:` (sección);
- `desde:` y `hasta:` (AAAA-MM-DD o D/M/AAAA).

Cómo se aplica:
- `DataSearch.search` los aplica como filtros exactos (sin tolerancia a erratas) sobre la búsqueda de siempre. Una búsqueda sin
  operadores no cambia.
- Si `tipo:` choca con el filtro de la pantalla, no sale nada; no se mezclan secciones.
- Lo que no se entiende se dice en «explicar búsqueda» y no se ignora en silencio.

Búsquedas guardadas:
- `AppData.savedQueries` tiene valor por defecto vacío y entra en las copias.
- Sin repetir y con un tope de 20.

Pruebas:
- BuscadorOperadoresTest 4/4: análisis, filtros, guardadas con ida y vuelta de la copia, y pantalla (explica, guarda, repite y quita).
- Fase roja: sin aplicar los filtros fallan 2 de 4.
- 24 clases consumidoras (asistente, documentos, registros, familia, inicio, herramientas, IA local, copias, todas las pantallas):
  403 pruebas, todas EXIT 0.
- compileKotlinIosArm64 EXIT 0.
- Sin probar en un iPhone.

## 22-dic-2026 · Relaciones entre datos (encargo ampliado de Codex)

Investigación previa: fuentes oficiales de DEVONthink, Obsidian, PDF Expert, Things, Atajos, Raycast y Alfred, y de Paperless-ngx
(GPL-3.0), consultadas el 22-dic. No se ha copiado código ni diseño. Ya existían el buscador universal (con el texto OCR de los
documentos), los atajos propios, unir PDF y los duplicados de archivos. No existía ningún enlace genérico entre datos.

Qué hace:
- `DataLink` en `AppData.links`:
  - Tiene valor por defecto vacío, así que la migración no pierde nada y una copia antigua se lee igual.
  - Guarda los dos lados como «tipo:id».
  - Borrar un dato no borra el enlace: se deja de enseñar y vuelve si el dato se restaura.
- `Relations` (módulo asistente): enlaces propios y motivos deducidos.
  - Vehículo (`extra["vehicle"]`).
  - Persona: el campo Persona coincide con una ficha de Personas o Familia.
  - Mención: palabras enteras de 4 letras o más en el título, la nota, la referencia o el OCR del documento.
  - Sin duplicados, sin enlazar un dato consigo mismo y como mucho 30 enlaces por dato.
  - Nada de `DataSearch.notSearchable` (salud, ciclo, ficha, aparcamiento, trayectos).
  - Recibe los datos ya sin las secciones protegidas (`NodeLock.mask`).
- `ui/Related.kt`: la tarjeta «Relacionado» va al final de la ficha de registro (nuevo `footer` de `RecordEditScreen`) y en la de
  documento. «Enlazar con…» usa `DataSearch`; «Quitar» tiene «Deshacer».
- Fallo propio corregido antes del commit: con la tarjeta en `extra`, el interruptor «Gastado» quedaba fuera de la pantalla y
  `RecordsTest.editarYMarcarComoGastado` fallaba. Se comprobó quitando la tarjeta. Ahora la tarjeta va al final.

Pruebas:
- RelacionesTest 8/8: enlazar sin duplicar, motivos, borrar y restaurar, sección protegida, ida y vuelta de la copia, ficha con
  Deshacer, ficha real y ciclo.
- Fase roja: sin el filtro de privacidad o sin palabras enteras, falla la prueba correspondiente.
- 37 clases afectadas (registros, documentos, copias, familia, formularios, seguridad, todas las pantallas…): 576 pruebas, todas
  EXIT 0.
- compileKotlinIosArm64 EXIT 0.
- Sin probar en el simulador ni en un iPhone.

## 22-dic-2026 · Transporte «no muestra nada y se queda pensando» (rama `codex-claude/transporte`, sin subir)

**Fuentes oficiales medidas hoy desde el PC** (Moveuskadi, sin ubicación): los dos índices responden 301 hacia
`s3.itbatera.euskadi.eus` y luego 200 en 0,2–0,3 s (8,6 y 17 KB; 35 operadores con horario, 28 con algún archivo en directo). ZIP de
Tuvisa 1,3 MB en 0,6 s (stop_times 6 MB descomprimido), AlavaBus 1,9 MB, BilboBus 3,5 MB (15 MB), Bizkaibus 25 MB en 1,1 s (76 MB).
Certificados TLS 1.3 válidos (Izenpe), con SCT. Con esos archivos, en el PC, la cadena entera funciona: Tuvisa da 21 salidas
cerca del centro de Vitoria y las 21 con retraso en directo; 68 posiciones actuales.

**Horario y tiempo real son cosas distintas, por operador:** Tuvisa publica retrasos por parada y posiciones al día (unos 60 s).
Bizkaibus solo da el retraso del viaje entero y su cabecera llega con unos 93 s de antigüedad, así que con el límite de 120 s a menudo
queda como «Horario». El archivo de retrasos de Metro Bilbao llega sin ningún retraso. El de posiciones de BilboBus llegó vacío
(0 bytes). Siete operadores no publican tiempo real.

**Causa en el iPhone de Bruno: no demostrada** (no hay iPhone ni macOS aquí). Defectos demostrados con pruebas rojas, que
encajan con el síntoma:
- Sin plazo total. iOS solo corta tras 60 s sin recibir nada, así que una descarga lenta dejaba «Descargando…» sin fin y sin botón para
  reintentar.
- El ZIP (1–25 MB) se leía en el hilo de la pantalla: la prueba vio `main`.
- «Ver operadores» no decía nada mientras esperaba.
- Un stop_times.txt dañado lanzaba una excepción sin capturar al buscar salidas.
- Un archivo de posiciones vacío se presentaba como «Ningún vehículo a menos de 1 km».

**Cambio:**
- Plazos: lista de operadores 20 s, ZIP 150 s, prepararlo 90 s y cada archivo en directo 20 s. Al agotarse, un mensaje distinto
  para cada caso y «Actualizar».
- La lectura del ZIP, con stop_times incluido, se hace en segundo plano. Si se deja de esperar, «Actualizar» recoge ese mismo
  trabajo.
- Una respuesta que llega tarde se descarta.
- La caché solo guarda horarios leídos enteros.
- El registro técnico apunta cada paso sin ubicación (`transporte · zip tuvisa 1269kb 0s`, `preparado`, `danado`, `zip-plazo`…).

**Pruebas:** TransporteTest 23/23 (5 nuevas, rojas antes), RecorridosTest 12, AlrededorFuentesTest 23, ArquitecturaTest 3 y
RecorridoSimuladorTest 3, todas con EXIT 0. compileKotlinIosArm64 EXIT 0. Con los ZIP oficiales reales, el nuevo camino da horarios
válidos de Tuvisa, BilboBus, Bizkaibus y AlavaBus.

**Sin probar:** el simulador, un iPhone real y la velocidad de Kotlin/Native al leer los ZIP grandes.

**Revisión de Codex (segundo commit, mismo día).** Defectos que quedaban, cada uno con prueba roja antes del cambio (8 rojas):
- La pantalla esperaba los retrasos y luego las posiciones, uno detrás de otro, antes de enseñar horarios ya calculados: hasta 40 s
  sin ver nada. Ahora los horarios salen en cuanto están y el estado dice «Consultando el tiempo real…». Los dos archivos en directo
  se piden a la vez. Si fallan, los horarios se quedan como «Horario».
- No había «Cancelar». Ahora lo hay. Corta la descarga de verdad, no solo la ignora. Elegir otro operador o cambiar de zona también
  corta la carga anterior.
- Un error inesperado (de la descarga, del índice o al calcular salidas) dejaba la carga a medias para siempre. Ahora se dice en
  pantalla y se puede reintentar. Una cancelación no se toma por un error.
- Las salidas se calculan fuera del hilo de la pantalla, con plazo de 30 s.
- Con la búsqueda vacía solo se veían 6 de los 35 operadores y Tuvisa no estaba. Ahora hay un botón «Ver los N operadores».
- `TransitRepo.forget()` no cancelaba los horarios que se estaban preparando, así que uno empezado antes podía guardarse después. Ya
  no se guarda, ni borra el trabajo de otra petición.
- `TransitRepo` pasa a `data/TransitRepo.kt`, porque Transit.kt ya era grande.
- No cambia `Http` ni los criterios de frescura del tiempo real.

**Tercer commit: descarga que se corta de verdad.** Codex vio que el comentario «corta la descarga» era falso: `Http.request` no
cancelaba la petición de iOS. Ahora Transporte tiene su propia descarga, `TransitNet` (expect en `TransitRepo.kt`):
- En el iPhone usa `URLSessionTask.cancel()` (iOS 7+, comprobado con sosumi) enlazado a `invokeOnCancellation`.
- Tiene un tope de 64 MB y un plazo total que pone quien llama. La lista de operadores usa `Net.request`, que ya se podía cortar.
- Drive y `Http` no cambian.

Prueba `cancelarCortaLaPeticionDeRed`:
- Hace dos cancelaciones y tres intentos; al final queda 1 petición viva, no 3.
- Las respuestas tardías de las cortadas no cuentan.
- Roja sin `invokeOnCancellation` (quedaba 1 petición viva al cancelar).

Otros cambios:
- El texto «(1–5 MB)» pasa a «(hasta 25 MB)», porque el ZIP de Bizkaibus pesa 25 MB.
- Con una frase más larga, dos pruebas de RecorridosTest a 320 px fallaban porque el botón quedaba fuera de la vista. Por eso la
  frase se ha dejado corta.
- MODULOS.txt: movilidad ya no depende de copias.

Pruebas: TransporteTest 32/32, Recorridos 12, RecorridoSimulador 3, AlrededorFuentes 23 y Arquitectura 3, todas EXIT 0.
compileKotlinIosArm64 EXIT 0. Sin probar en un iPhone.

**Cuarto commit: vehículos en el mapa** (antes solo se contaban). Impacto revisado antes de tocar el mapa común:
- `MapIos` quitaba y volvía a poner todas las anotaciones y círculos en cada cambio. Ahora actualiza por id: el pin con el mismo id
  se desplaza con `setCoordinate` (MKAnnotation.coordinate es observable; MKPointAnnotation, iOS 4+, comprobado con sosumi).
  Cambiar color o globo rehace ese pin; los círculos solo se rehacen si cambian. Lo usan también gasolineras, recarga, lugares y
  aparcamiento: MapasTest 7, MapaElegirTest 8 y RecargaFiltrosTest 15 siguen en verde. **Sin probar en el simulador ni en un iPhone.**
- Globo del vehículo: la línea si tiene 3 letras o menos (`glyphText`, iOS 11+).
- `MapPins.transit` (movilidad): paradas a 500 m y vehículos frescos (2 min) a 1 km con id estable (vehicle.id o, si falta, su
  rótulo); sin id no se pintan. La línea sale de route_id o de su viaje. El destino solo sale si el viaje está en el horario.
- Datos reales de Tuvisa del 22-dic: vehicle.id «v-…», route_id igual que routes.txt y trip_id distinto del horario, así que no
  hay destino.
- `TransitSection`: refresco cada 20 s mientras la tarjeta está compuesta (al salir, otra carga u otra zona se cancela). Hace
  una petición tras otra, como mucho 30 veces (10 min), y luego pide «Actualizar». Si falla, se queda la última posición sin
  moverla y al caducar se quita. Paradas y horarios siguen.
- En este commit todavía no hay trazado (va en el quinto).

Pruebas del cuarto commit:
- TransporteMapaTest 5/5 (nueva): pines, movimiento con el mismo id, caducidad, no solapar con tope y no refrescar fuera de
  pantalla. Roja con el filtro de frescura quitado y sin refresco: fallan 3 de 5.
- TransporteTest 32, Recorridos 12, RecorridoSimulador 3, AlrededorFuentes 23, Arquitectura 3, Mapas 7, MapaElegir 8 y
  RecargaFiltros 15, todas EXIT 0. compileKotlinIosArm64 EXIT 0.

**Quinto commit: trazado oficial (shapes.txt).** Al abrir una salida se dibuja su shape en el mapa.
- `TransitShapes` (movilidad) guarda shapes.txt comprimido y suelto, con `Zip.pack`/`Zip.Packed`, sin retener el ZIP entero. Tope:
  48 MB sin comprimir. Lo lee al pedirlo, en bytes, buscando solo ese shape_id. Recuerda los 6 últimos.
- Se lee fuera del hilo de la pantalla y de uno en uno (`TransitRepo.shape`, Mutex), con el plazo de las salidas.
- Medido en el PC con los archivos reales del 22-dic:
  - Tuvisa: 85 ms la primera vez (267 puntos).
  - Bizkaibus: 454 ms (1.613 puntos; 16,6 MB comprimido).
  - Desde la caché: 0 ms.
  - En el iPhone no está medido.
- Sin shape_id o sin shapes.txt no se dibuja ninguna línea y se dice «no publica el trazado de este viaje».
- El mapa común acepta `lines`. En el iPhone son `MKPolyline(coordinates:count:)` (iOS 4+, copia los puntos) y
  `MKPolylineRenderer` (iOS 7+), comprobados con sosumi.
- Pruebas:
  - TransporteMapaTest 8/8 con 3 nuevas: lectura por bytes, S1 frente a S10, comillas, otro orden de columnas, con y sin trazado.
  - Fase roja: sin dibujar la línea o sin comprobar el id con comillas falla la prueba correspondiente.
  - Además, los mismos consumidores que el cuarto commit, AndroidImport 12 y OptimizarTv 34 (usan Zip): todas EXIT 0.
  - compileKotlinIosArm64 EXIT 0.

**Pruebas del segundo commit:**
- TransporteTest 31/31, con 8 nuevas.
- RecorridosTest 12, RecorridoSimuladorTest 3, AlrededorFuentesTest 23 y ArquitecturaTest 3.
- Todas con EXIT 0. compileKotlinIosArm64 EXIT 0.

## 22-dic-2026 · Espera del asistente en la primera apertura (rama `codex-claude/espera-asistente`, solo prueba)

**Ejecución 50911827092** (`5893d19`, build 20): `testZAlrededorConRedReal` pasa entera (268,9 s). `testUsoCompleto` falla en la
espera del asistente. El registro técnico de la primera apertura solo tiene `asistente · abre`, a las 22:53:51.252, sin ningún otro
código de `PermissionGuideGate`: la puerta no lo bloqueó, abrió tarde. La app ya estaba activa a las 22:52:33.9. Pidió
`getNotificationSettings` a las 22:52:30.1 y a las 22:52:34.0, y la respuesta llegó entre las 22:53:32.6 y las 22:53:33.2, unos 60 s
después. Mientras tanto, SpringBoard no escribió nada durante 56 s y la app registró 37.351 líneas, casi todas consultas de
accesibilidad de XCTest. La última consulta ocupó el hilo principal de la app 16 s y el asistente salió 0,3 s después de rendirse la
prueba. En la segunda apertura salió en 0,9 s. La hipótesis de «arranca detrás» no fue la causa en esta ejecución.

Cambio, solo en la prueba (opción A, revisada por Codex): la espera inicial del asistente en `testUsoCompleto` pasa a `waitSpaced`.
Hace una consulta de existencia cada 3 s, hasta 150 s, y apunta cuánto tardó. Si no aparece, apunta el diagnóstico (tiempo,
consultas, estado de la app, si se ve el Inicio y el marco) y falla. La app no cambia: sigue siendo la build 20. No se añade ningún
marcador, no se abre el asistente a mano y no hay reintentos. Pruebas en el PC: `RecorridoSimuladorTest` 3/3 y `ArquitecturaTest`
3/3, código 0; marcas del flujo 26/26, código 0. Sin compilar el Swift (hace falta macOS).

## 21-dic-2026 · Revisión independiente de la compilación 20

Codex revisó `4e4f5c1`: espera cancelable de permisos, turno de evaluación, comprobación del bloqueo y primer plano al responder, y activaciones separadas en `ui/`. JUnit independiente sobre el árbol final: AsistentePermisos, Arquitectura, RecorridoSimulador, Arreglos014, SeguridadPremium y BovedaCierre, 65 pruebas, 0 fallos (86,701 s), código 0. Marcas del flujo: 26 casos, 0 fallos; diff sin errores. La causa del fallo inicial en iOS sigue sin demostrarse y el diagnóstico debe contrastarse en macOS. Se solicita IPA 0.17.1 (20) y simulador sobre el mismo código; la IPA 19 ya no es equivalente.

## 21-dic-2026 · Asistente en la primera apertura y fila visible (rama `codex-claude/asistente-fila`, sin subir)

**Ejecución 50818565362** (`35ef465`, solo simulador, `xcode-27`): Xcode 27.1 (27A9275), Swift 6.4, SDK 27.1, Metal listo;
compiló (21 min) y arrancó el iPhone 18 Pro Max con iOS 27.0. Dos fallos:

- `testZAlrededorConRedReal`: el recorrido de MapKit funcionó (zona escrita, «Lugares de Mapas de Apple…» en 1 s, 49 lugares). Falló
  la última línea: la primera «cerca-lugar» del árbol era una fila recortada de 7 pt en el borde inferior (y=939 de 956) mientras el
  vídeo enseñaba filas en mitad de la pantalla. Fallo de la prueba. Arreglo: `scrollToVisible` acepta cualquier «cerca-lugar» en la
  franja tocable y, si ninguna llega, apunta los marcos de las candidatas. Fuente de Apple, N > 0 y la captura de la fila se mantienen;
  los botones siguen con `scrollTo`.
- `testUsoCompleto`: en la primera apertura el asistente de permisos no salió en 60 s; en la segunda apertura (en `testZ`) sí salió.
  La app tardó 13 s en pasar a activa. Según Apple (`UIApplication.applicationState`), una app con escenas, como esta (SwiftUI),
  arranca en segundo plano. El asistente solo se volvía a mirar al volver del segundo plano, así que si se miraba con la app aún
  «detrás» (o sin poder leer el entorno) no se volvía a mirar. Reproducido en el PC: `saleCuandoLaAppPasaAActivaTrasArrancarDetras`
  y `siNoSePudoLeerElEntornoSeVuelveAMirarAlActivarse` fallaban antes del arreglo (19 pruebas, 2 fallos). Arreglo mínimo:
  `Biometrics.onActive` (`UIApplicationDidBecomeActiveNotification`) y `PermissionGuideGate` (archivo nuevo, fuera de `App.kt`),
  que vuelve a mirar el asistente cada vez que la app pasa a activa, con las mismas condiciones (`shouldGuide`, Face ID, datos
  legibles, Inicio). Cada motivo para no enseñarlo queda en el registro técnico (`asistente · detras`, `sin-entorno`, `no-inicio`…),
  solo el código y una vez por cambio. Que fuera este el motivo en el simulador NO está demostrado: lo dirá ese registro en la
  próxima ejecución.

**Revisión de Codex de `dd67c61`:** la lectura de permisos es asíncrona y cancelar el `LaunchedEffect` no cancelaba su respuesta, que
podía abrir el asistente tras pasar detrás, bloquearse o empezar otra evaluación. Ahora el efecto espera la respuesta con
`suspendCancellableCoroutine` (si se cancela, no sigue), cada evaluación tiene su turno (`PermissionGuideGate.begin`/`end`; una
respuesta de otro turno da `anticuado`) y, al llegar, `after` vuelve a mirar bloqueo (`AppLockGate.locked` del momento), primer plano,
datos legibles y versión vista antes de abrir. Face ID no cambia. `rememberActivations` pasa a `ui/PermissionGuide.kt`: la puerta de
`data/` queda sin Compose. Regresiones nuevas con la lectura retenida (`PermissionProbe.hold`, solo en el escritorio):
`respuestaTardiaNoLoAbreSiLaAppPasoDetras`, `…SiSeBloqueo` y `respuestaTardiaDeOtraEvaluacionNoLoAbre` fallaban antes del ajuste
(23 pruebas, 3 fallos: el registro decía `asistente · abre`); también `respuestaTardiaNoLoAbreSiYaSeVio` y la prueba pura
`respuestaDeUnaEvaluacionAnteriorNoVale`. Build 20 (`project.yml`) y nota en CHANGELOG.

Pruebas en el PC, en serie: `AsistentePermisosTest` 24/24, `ArquitecturaTest`, `RecorridoSimuladorTest`, `Arreglos014Test`,
`ToquesTest` y las clases consumidoras, todas OK; `compileKotlinIosArm64` código 0 (detalle en el mensaje del commit). Sin probar: la
prueba Swift y el arreglo en iOS (hace falta macOS), Neón. Causa en iOS aún no demostrada.

## 21-dic-2026 · Simulador en otra etiqueta estándar gratuita

Los dos intentos del simulador de `50786264396` se cancelaron sin ejecutar pasos ni asignar máquina por falta de capacidad de macOS arm64. La IPA 0.17.1 (19) pasó y se conserva. Codex revisó `3044f97`: solo cambia el trabajo del simulador a `xcode-27`, con Xcode 27.1 estable seleccionado y comprobaciones tempranas. GitHub documenta esa etiqueta como estándar gratuita en repositorios públicos. Se descartó `macos-15`: su Xcode 26.3 incluye Swift 6.2.3 y mlx-swift 0.33.1 exige Swift 6.3.

Validación independiente: YAML correcto, 16 guiones `bash -n` sin errores, selector real ejecutado con cuatro SDK y selección compatible en 4/4 casos, marcas del flujo 26/26, diff sin cambios de app, paquetes ni IPA. Sigue sin probarse la compatibilidad real de Kotlin/MLX con Xcode 27.1 ni la disponibilidad de máquinas. Se solicita una única ejecución de simulador; si se cancela otra vez por capacidad, se para tras el tercer intento del mismo bloqueo.

## 21-dic-2026 · Revisión independiente de 0.17.1 (19)

Codex revisó `a744e60`, incluida la invalidación previa a cancelar de `119682c` y la separación `build-for-testing` → arranque → `test-without-building`. Sobre el árbol final, `desktopTestClasses` y `compileKotlinIosArm64`: código 0. JUnit independiente: `AlrededorFuentesTest`, `AMiAlrededorTest`, `RecorridoSimuladorTest` y `ArquitecturaTest`, 41 pruebas, 0 fallos (43,99 s), código 0. YAML válido, 15 guiones con `bash -n` sin errores, marcas del flujo 26/26, privacidad del origen 4 categorías correctas. Repositorio público ID 1483085336 verificado, sin ejecuciones activas antes del envío. La IPA de build 18 no es equivalente a esta app; se solicita IPA y simulador de build 19. Sigue pendiente validación macOS, MapKit/CLGeocoder real, toques en iOS y Fire Stick real.

## 21-dic-2026 · Zona escrita sin respuesta y prueba del simulador (rama `codex-claude/zona-0171`, sin subir)

**Ejecución 50764906457** (`3ecc023`, solo simulador): `testUsoCompleto` no llegó a abrir la app («Timed out while launching
application via Xcode» a los 67 s; vídeo: pantalla de inicio sin AllThis; sin informes de fallo). `testZAlrededorConRedReal` tocó
«Buscar zona» y en 16 s la zona no apareció, sin aviso ni error en pantalla; con la evidencia no se distingue un toque perdido de un
CLGeocoder lento. La prueba leyó entonces «cerca-fuente» compuesto fuera de la ventana (y=1611 de 956) con el texto por defecto de
OpenStreetMap y dijo «No contestó Mapas de Apple»: fallo de la prueba de `ff4f828`.

| Cambio | Detalle |
|---|---|
| App: zona escrita | «Buscando la zona «…»…» con «Cancelar» (`cerca-zona-buscando`, `cerca-zona-cancelar`), plazo `NearbyRepo.zoneMs` 20 s con aviso y reintento, `PlaceSearch.find` devuelve cómo cancelar (`CLGeocoder.cancelGeocode`, iOS 5+). Cualquier otra elección de sitio (y salir de la pantalla) invalida antes de cancelar: la respuesta de la petición cancelada se descarta aunque llegue en el acto (revisión de Codex) |
| App: atribución | `cerca-fuente` solo con una fuente real (`source != null`) |
| Prueba Swift | Tras «Buscar zona» exige centro elegido, opciones o error de esa petición (si no, diagnóstico, 2.º toque solo de diagnóstico y fallo); espera a que acabe la búsqueda («Buscar aquí» sin «Cancelar la búsqueda»); lee la atribución dentro de la ventana |
| Flujo iOS | `build-for-testing` (log `xcodebuild-compilar.log`), después `simctl bootstatus -b` y `test-without-building`: el simulador ya no arranca mientras Kotlin compila con 6 GB (revisión de Codex). Sin reintentos. Al final, estado del simulador, apps instaladas y registro de AllThis en `fallos/` |
| Versión | 0.17.1 (19): la app cambia, la IPA (18) no vale como equivalente |

**Pruebas (PC):** `AlrededorFuentesTest` 23/23 (6 nuevas: ver y cancelar, plazo y reintento, segunda pulsación y respuesta tardía,
respuesta en el acto al cancelar —con error y con éxito— en cancelar, plazo, segunda pulsación, ubicación y salida, sin resultados /
sin conexión / varias, atribución), `AMiAlrededorTest` 12/12, `RecorridoSimuladorTest` 3/3, `ToquesTest` 2/2, `ArquitecturaTest` 3/3;
`compileKotlinIosArm64` código 0. Con la pantalla anterior fallan 4 de las 5 primeras nuevas (la de sin resultados ya pasaba); con
`newPick` cancelando antes de invalidar falla la de respuesta en el acto.
`check_ios_workflow_markers.py` 26/26. **Sin probar:** Swift y flujo (solo en GitHub), CLGeocoder real.

## 21-dic-2026 · Revisión de pruebas del simulador 0.17.1

Codex revisó `ff4f828`: solo cambian la prueba Swift y el cruce de nombres de `RecorridoSimuladorTest`; la app es idéntica a `03743c6`, cuya IPA ya compiló. Repetidos `RecorridoSimuladorTest` y `ToquesTest`: 5 pruebas, 0 fallos, código 0 (148,81 s); marcas del workflow: 26 casos, 0 fallos. La atribución de Apple se lee como texto sin exigir zona táctil; siguen siendo obligatorios fuente Apple, número mayor que cero y una fila visible. Si «Aplicar Neón» no responde al primer toque, el segundo sirve solo para diagnóstico y la prueba falla siempre. La causa del toque sin respuesta sigue sin confirmar. Se solicita únicamente otra prueba de simulador, sin recompilar la IPA.

## 21-dic-2026 · Revisión independiente de la integración 0.17.1

Codex verificó `646aec8`: `desktopTestClasses` y `compileKotlinIosArm64`, código 0; nueve clases JUnit de lugares, detección TV, entrada, herramientas, optimización, recorrido del simulador, arquitectura y flujo iOS, 116 pruebas y 0 fallos (84,188 s). Marcas del workflow: 26 casos y 0 fallos; privacidad del origen: 4 categorías correctas. Sin cambios de Codemagic ni archivos ajenos en la integración. GitHub confirma `allthis-codigo`, ID 1483085336, público y sin ejecuciones activas; el workflow usa máquinas estándar. Sigue pendiente compilar y ejecutar Swift/MapKit en macOS, validar la IPA nueva y probar el Fire Stick y el icono en el iPhone real.

## 20-dic-2026 · Integración 0.17.1 (18) (rama `codex-claude/integracion-0.17.1`, sin subir)

Desde `origin/ios` `a372427`: une `codex-claude/alrededor` (`0db6ae1`, `598aa9d`, `801d71e`) y `codex-claude/tv-red-local`
(`c6db3e6`, `1eefe6b`, `dea3fa0`), revisadas por Codex (29/29 y 69/69 en sus ejecuciones). Sube la versión a 0.17.1 (18). Fuera:
diagnóstico NFC, Codemagic, `AGENTS.md` y `CLAUDE.md`. Solo chocaron las notas (CHANGELOG y PROGRESS), resueltas conservando los dos
apartados.

**Pendiente de comprobar de verdad:** en el iPhone de Bruno, que «A mi alrededor» muestre lugares de Mapas de Apple y que Device Tools
encuentre su Fire Stick; la prueba nueva del simulador `testZAlrededorConRedReal` (aún no se ha ejecutado). **Icono antiguo en
Spotlight:** la IPA 0.17.0 solo lleva la «A» nueva (PNG suelto descodificado y nombres del catálogo); el calendario verde es el icono
de la 0.16 y anteriores (`31b0872`, sustituido en `460ede0`). Causa sin confirmar (copia anterior o caché de iOS); no se pide
desinstalar ni borrar datos.

## 20-dic-2026 · A mi alrededor sin resultados en la 0.17.0 (rama `codex-claude/alrededor`, sin subir)

**Causa, medida con red real desde este PC** (centro público de Vitoria, restaurantes, 1 km; sin la ubicación de Bruno): no era su
conexión. `overpass-api.de` contestaba 502 («at capacity») en menos de un segundo casi siempre, y a veces 200 con 177 lugares tras
36–53 s. `overpass.private.coffee` y `overpass.kumi.systems` respondían 200 con una página de error («runtime error: open64…
osm3s_osm_base», base de datos caída), o 429. La app tomaba esa página como «no hay respuesta». Además `NearbyScreen.run` no quitaba el
error anterior al empezar ni apagaba «Buscando…» si algo fallaba.

**Arreglo.** `data/NearbySearch.kt`: Mapas de Apple primero (`NativePlaces`, MapKit: `MKLocalPointsOfInterestRequest`, iOS 14, una
petición por tipo, con categorías de iOS 13; si el radio pasa de `MKPointsOfInterestRequestMaxRadius`, búsqueda por texto en la
región). Se filtra por distancia aquí, porque Apple puede pasarse del radio. Apple no da horario, accesibilidad ni gratuidad: quedan
como «no disponible», se dice y «Completar con OpenStreetMap» los añade, juntando lugares repetidos (mismo tipo y nombre a menos de
120 m). OpenStreetMap: plazo total de 60 s, página de error con 200 reconocida, solo se reintenta con 406/500/502/503/504 y no con
429, y mensajes distintos para sin conexión, saturado y caído. `Net.request` da código HTTP, motivo (plazo, sin conexión, otro) y se
cancela de verdad (`NSURLSessionDataTask.cancel`). El registro técnico guarda solo origen, código y segundos, nunca la zona. Lo de
Apple no se guarda en disco. La pantalla: una búsqueda a la vez, error limpio al empezar, `finally` que no pisa una búsqueda nueva,
botón «Cancelar la búsqueda» y aviso si se cambian tipos o radio.

**Pruebas.** `AlrededorFuentesTest` 16/16 (éxito, cero lugares, Apple falla, tarda o lanza error, página de error con 200, cada
motivo, reintentos por servidor, plazo total, cancelación, servidor HTTP local con códigos, plazo y corte, registro sin zona, juntar
lugares, regresión del error con «Buscando…», respuesta tardía, aviso de cambios y textos a 320/430 con letra al 100 y 200 %).
`AMiAlrededorTest` 12/12, `RecorridoSimuladorTest` 3/3 (nueva `alrededor`), `ArquitecturaTest` 3/3 y 15 clases más que usan la
red; compila para iPhone (`compileKotlinIosArm64`). Con red real (`-Dallthis.red=1`), OpenStreetMap: 502 y 429 al principio y 200
con 177 lugares a los 49 s; otra vez 200 a los 30 y 36 s.

**Revisión de Codex (20-dic).** La ubicación y la zona contestaban sin saber si la persona había elegido ya otro sitio: una respuesta
tardía movía el centro y lanzaba otra búsqueda. Ahora cada elección lleva su número y solo cuenta la última.
`AlrededorFuentesTest.ubicacionOZonaTardiasNoCambianElSitio` (falla sin el arreglo: hacía una tercera búsqueda); 17/17 y otras 13
clases que usan zona o ubicación; compila para iPhone.

**Sin probar:** Mapas de Apple solo funciona en un iPhone; ni este PC ni la CI lo han usado aún. La prueba nueva del simulador
`testZAlrededorConRedReal` (busca en Vitoria-Gasteiz con la red de GitHub) no se ha compilado ni ejecutado, porque aquí no hay Swift.
Tampoco se sabe cuántos lugares da Apple frente a OpenStreetMap. Pendiente: «Recarga eléctrica» (`Chargers.load`) usa los mismos
servidores y tendrá el mismo problema (Apple tiene la categoría `evCharger`).
## 20-dic-2026 · Device Tools: TV sin anuncio Bonjour (rama `codex-claude/tv-red-local`, sin subir)

**Causa.** atvTools encuentra el Fire Stick de Bruno en 1–2 s probando el 5555 en la Wi-Fi; AllThis solo escuchaba Bonjour y el Fire
Stick no se anuncia (vídeo revisado por Codex). Se retira la regla «no barrer puertos» solo para esto, por encargo de Codex.

**Arreglo.** `adb/AdbLanScan.kt`: subred real de `en0` con su máscara (`LanInventory.plan`: solo IPv4 privada; mayor que /24 → la /24
del iPhone, y se dice), sin la IP propia, red ni difusión. Solo abre y cierra TCP al 5555 (`NetProbe.tcp`, sin enviar nada), 32 a la
vez con un semáforo compartido entre búsquedas: el permiso se devuelve cuando el sistema contesta, no al cancelar, así que reiniciar
no suma sockets; si se cancela antes de abrir, se devuelve en el momento. Plazo total 15 s. Fin: hecho, parado, plazo, permiso negado
(la mayoría rechazadas al instante con EHOSTUNREACH/EPERM/EACCES en `connect`, nuevo `TcpOutcome.localDenied`) o sin red privada.
`DeviceToolsController.search`: Bonjour y barrido a la vez; un anuncio confirma y sustituye al candidato de la misma IP:puerto; los
avisos, resoluciones y errores de una búsqueda anterior se descartan (revisión de Codex). Un puerto abierto es «candidato», nunca
«TV confirmado». En el PC, `NetProbe.tcp` sin doble ya no intenta IP privadas.

**Pruebas.** `TvRedLocalTest` 15/15 (Fire Stick sin anuncio, con anuncio, anuncio que sustituye, favorito sin duplicar, cero, permiso
negado y no negado, sin Wi-Fi/CGNAT/pública, máscaras /25 /30 /16, parar con respuestas tardías, reiniciar sin pasar de 32 sockets,
plazo global y permisos devueltos, resolución Bonjour tardía, progreso, pantalla y 320/430 con letra 100/200 %), repetida 3 veces;
batería completa 12 tandas, 2094 pruebas OK; compila para iPhone (`compileKotlinIosArm64`). Fallo encontrado y corregido durante
las pruebas: un permiso del semáforo se perdía si la búsqueda se cancelaba antes de abrir esa conexión.

**Sin probar:** en un iPhone real con el Fire Stick de Bruno. No se ha conectado desde el PC a ningún equipo real.

## 20-dic-2026 · Toques sin respuesta en el iPhone simulado (rama `codex-claude/diagnostico-toques`, sin subir)

| Punto | Resultado |
|---|---|
| «Tareas» tras reabrir (ejecución 50625173742) | Tocar una lista que aún frena solo la para. Con la fórmula de frenado de Compose 1.9.3 para iOS, `ToquesTest` pierde todos los toques hasta unos 3,5 s después de soltar, también con la lista a 1–3 píxeles de pararse. Encaja con el fallo; no está demostrado que fuera eso |
| «Volver» al arrancar (ejecución 50630361630) | Causa sin conocer. En el PC el toque cierra siempre el asistente, también con apoyar y levantar juntos y tarde: los detectores de la raíz no se lo comen. La entrega de toques de iOS no se puede probar aquí |
| Prueba del simulador | Esos dos toques recogen hora, marco y capturas si no abren su pantalla, dan un segundo toque solo de diagnóstico y fallan siempre. Corregido: buscar «12,50» en Finanzas habría fallado con la espera nueva. Sin compilar: necesita macOS |

## 20-dic-2026 · Prototipo BAT (rama `codex-claude/prototipo-bat`, commit local `64774bb`, sin subir)

| Punto | Resultado |
|---|---|
| Firma actual | **Bloquea la lectura NFC.** Apple solo da «NFC Tag Reading» a cuentas de pago (tabla de capacidades de Apple, 20-dic), y LiveContainer no aplica a la app los permisos de la app invitada. Por eso el permiso NFC **no** se añade a la firma: una cuenta gratuita no podría firmar la IPA |
| Diagnóstico en la app | Distingue iPhone sin NFC, firma sin permiso y lectura posible. Solo mira si el perfil lleva el permiso |
| Detección | `NFCTagReaderSession` (iOS 13+), solo si la firma lo permite. Da el tipo estándar de tarjeta; no se conecta a ella, no lee su identificador y no guarda nada |
| Demostración | Importes en múltiplos de 5 (tope de 100 € solo de la demo), cancelar, permiso rechazado, no compatible, tarjeta retirada y reintento. Siempre `isDemo`; no recibe el almacén, así que no toca Finanzas ni saldos |
| Pruebas | `PrototipoBatTest` 10/10. Batería completa de escritorio: 159 clases, 2.077 pruebas, 0 fallos. Kotlin de iPhone (dispositivo y simulador) compilado en Windows. 20 capturas a 320/430, letra al 100 % y 200 % |
| Sin probar | Enlazar CoreNFC en macOS, iPhone real y tarjeta real. Sin conectarse a la tarjeta, iOS no avisa de que se ha retirado: ese caso solo está probado con el doble y la demo |
| Falta para recargar | API o SDK autorizado por el operador, entorno de pruebas oficial y cuenta de Apple de pago. Sin eso no hay cobro ni acreditación |

## 19-dic-2026 · Bloques de hoy (rama `codex-claude/temas-logo`, commits locales, sin subir)

| Bloque | Commit | Pruebas (escritorio) | Estado |
|---|---|---|---|
| Finanzas: barra Gasto / Ingreso en la pantalla | `b37419b` | `FinanzasApuntarTest` 4/4 | Hecho; sustituye a la fila «No hecho» del «+» de más abajo |
| Transporte: medianoche, cambio de hora, directo caducado, zona | `1ad38b2` | `TransporteTest` | Hecho. Límite: en la hora repetida de octubre (02–03 h) la hora local es ambigua |
| Foto a realidad: recuperar un guardado fallido | `52143f9` | `FotoARealidadTest` | Hecho. El fallo inestable de `foto-resultado` no se ha reproducido; causa sin confirmar |
| Cabecera, saludo, cápsula y zona segura | `cbe16e1` | `CabeceraTest` 4/4 y las clases que abren Inicio | Hecho en escritorio |
| Formularios: «Guardar» fijo y error junto al campo en cita, cuenta atrás, registro, nota, persona y acontecimiento | `f9f6082` | `FormulariosTest` 4/4 y las clases que usan esos editores | Hecho en escritorio |
| Device Tools: copiar y mover archivos; pruebas de toque, borrar datos y temporales | (este commit) | `OptimizarTvTest` | Hecho contra un TV simulado |
| Device Tools: mover archivos con cambios a mitad | `586cc2e` y el siguiente a `1727dfe` | `OptimizarTvTest` 34/34 (7 nuevas, las 7 fallaban antes) | Hecho contra un TV simulado. Carpeta provisional única por operación (`mkdir` falla si existe, `rmdir` solo borra vacías) y el archivo definitivo se compara otra vez antes de borrar. El `mv -n` simulado pisaba el destino y tapaba el fallo; ahora se porta como toybox. Queda un instante entre la última comprobación y el borrado que ADB no permite cerrar |
| Device Tools: fallo intermitente de `flujoDePantalla` | `9e2713a` | 12/12 vueltas en el orden que fallaba (antes 6 de 8 mal) | Hecho. Los efectos de la prueba corrían en el hilo de red; la prueba no se ha relajado |
| iPhone: no compilaba (3 `import` del icono) | `7169af7` | `compileKotlinIosArm64` sale 0 en Windows (antes, 6 errores) | Hecho. Enlazar la app necesita macOS |
| Device Tools: pantalla en directo y ratón (scrcpy 5.1) | `91c0065` y `6027a3e` | `TvMirrorTest` 19/19 | Hecho contra TV simulados; vídeo sin ver en un iPhone. Cada sesión va aislada: 2 de las 3 pruebas de cambios rápidos fallaban antes |
| Device Tools: entrada, mando y apps (capturas de Bruno) | `6027a3e` | `TvEntradaTest` 8/8, los 6 consumidores 80/80 y capturas a 320/430 | Hecho contra un TV simulado |
| Device Tools: diferencias con atvTools (formatos, texto, multimedia, canales, consola, Fotos) | `a458c5f` | `TvPlusTest` 13/13, los 8 consumidores 107/107 y Kotlin de iPhone compilado | Hecho contra un TV simulado. Queda sin hacer la actividad en directo (extensión y firma); los iconos se hicieron el 20-dic |
| Device Tools: avisos atados a su conexión y contraseña dudosa (revisión de Codex) | `271e4a7` | `TvPlusTest` 18/18 (5 nuevas, las 5 fallaban antes), 8 clases más, 107/107, y Kotlin de iPhone compilado | Hecho contra un TV simulado. Un aviso abierto (consola, reiniciar, desinstalar, instalar…) ya no vale en otra conexión. La limpieza del volcado la hace el propio TV: sin probar en un TV real |
| Transporte: vigencia, recorrido de cada salida y rutas con transbordo | `ce8f9cc` | `RecorridosTest` 12/12, `TransporteTest` 18/18, `AMiAlrededorTest` 12/12, Arquitectura y Kotlin de iPhone compilado | Hecho en escritorio. Con los zip oficiales de Metro Bilbao (hasta el 18/1/2027) y Euskotren (hasta el 24/1/2027): 171 salidas y rutas de tres días (laborable, Navidad y domingo) iguales a una referencia hecha aparte; la primera vuelta destapó que una ruta se cortaba a las 5 horas, corregido. Límites: un solo operador por ruta, sin retrasos, andando en línea recta hasta 300 m; velocidad sin medir en un iPhone |
| Trabajo: cuadrantes que se repiten, pluses configurables, alarma antes del turno y próximos días libres; la foto del cuadrante va al calendario de Trabajo | `7a2332e` | `CuadrantesTest` 12/12 y 7 clases que lo usan (92/92), Kotlin de iPhone compilado, capturas a 320 (letra al 150 %) y 430 | Hecho en escritorio. Un día ya apuntado no se pisa; se deshace solo lo intacto. Los pluses los pone la persona: no hay convenios. Sin oír la alarma en un iPhone |
| Android: compilación completa | sobre `ce8f9cc` | `:app:assembleDebug --offline`, salida 0, 4 min 10 s, 4 APK de depuración | Hecho. Las pruebas de Android, pasadas el 20-dic. Sin instalar en un móvil |
| Comparador: reconocer un producto en una foto, alertas al actualizar los deseos y precios del tique desde «Foto a realidad»; botón principal que no corta el texto con letra grande | `46b0e2d` | `ProductosYAlertasTest` 12/12, `ComparadorTest` 12/12, `FotoARealidadTest` 18/18, Arquitectura, Kotlin de iPhone compilado, capturas a 320 (letra al 150 %) y 430 | Hecho en escritorio. Vision solo dice qué tipo de cosa es, no la marca: elige la persona; sus nombres en inglés se han traducido sin poder ver la lista real del iPhone. Los precios son los de Open Prices, con fecha. Se corrigió que el comparador enseñara precios de tickets con Finanzas protegida |
| «Guardar» fijo en ocho formularios más; BAT: app oficial en Android y puntos oficiales en iPhone | `7fd32d7` | `FormulariosTest` 12/12 y las 9 clases que usan esos formularios, `TransportCardsTest` 4/4, Kotlin de iPhone y `:app:assembleDebug` compilados, capturas a 320 (150 %, con teclado) y 430 | Hecho en escritorio. Corregido: «Corregir fichaje» y «Editar temporizador» no se podían desplazar |
| Device Tools: carpetas enteras e iconos de las aplicaciones (lo que quedaba viable de atvTools) | (este commit) | `TvCarpetasEIconosTest` 22/22 (seis de cortes y borrados a medias), las 7 clases de la tele 108/108, Arquitectura 3/3, Kotlin de iPhone compilado, capturas a 320 (150 %) y 430 | Hecho contra un TV simulado. Carpetas: hasta 500 archivos y carpetas; se copia y compara archivo a archivo, sin órdenes recursivas, y ante la duda el original se queda; si se corta o se cancela, dice qué hay en cada sitio y cuántos originales se han borrado ya (no se reanuda solo); con enlaces o carpetas ilegibles no empieza. Iconos: se leen por trozos del APK, solo al pulsar «Ver iconos» y solo en memoria; los dibujados con vectores se quedan sin imagen. Los APK de prueba son propios, hechos con aapt2. Sin probar en un TV real (en uno muy antiguo pueden faltar `stat`, `dd` o `ls -A`) |
| Formularios dentro de una tarjeta (Garaje, multas, Trabajo, cuadrante, pluses, grupos, huchas, a medias, gasto rápido, deudas, préstamos, itinerario, mascotas, gestiones e inventario): botón fijo al pie mientras se escribe, si el de la tarjeta no se ve; título en una línea cuando queda poco alto; al guardar, lo guardado sigue a la vista | (este commit) | `FormulariosTarjetaTest` 26/26 (con el botón fijo apagado fallaban 17 de las 18 primeras), `CuadrantesTest` 12/12, `FormulariosTest` 12/12, `CabeceraTest` 5/5, capturas a 320 (150 %, con teclado) | Hecho en escritorio. La prueba recorre 24 formularios, con cuadrante, préstamos, deudas, inventario y crear grupo. El botón discreto de la tarjeta se apaga igual que el del pie. Falta verlo con el teclado real del iPhone |
| «Foto a realidad»: factura del taller al coche (gasto y kilómetros), productos del tique a la despensa, recetas; compartir los días libres desde Trabajo | (este commit) | `FotoMasTest` 13/13 (nuevas), `FotoARealidadTest` 18/18, `CuadrantesTest` 12/12, `ProductosYAlertasTest` 12/12, capturas a 320 (150 %) | Hecho en escritorio con textos ficticios. El coche se elige solo si coincide la matrícula, o si es el único y el papel no trae ni menciona ninguna (revisión de Codex: antes, el único coche sin matrícula guardada se quedaba cualquier factura). Límite: una matrícula extranjera suelta, sin una palabra que la anuncie, puede no reconocerse; por eso el coche propuesto se ve y se puede cambiar, y nada se guarda hasta «Organizar todo». Los productos salen sin marcar: el tique no dice qué es comida ni cuándo caduca. Corregido: el importe se borraba al escribir la coma. Cruce nuevo declarado: herramientas -> garaje. Sin leer fotos reales con Vision |
| Android: pruebas en este PC | (este commit) | `testDebugUnitTest` 295/295 (14 módulos) y `test` de los 10 módulos comunes 395/395 | Hecho por primera vez aquí. Las 14 de migraciones de la base de datos (v1 a v9) no arrancaban en Windows por la barra de la ruta; arreglado solo en la prueba, sin tocar lo que comprueba. Sin instalar en un móvil |
| A mi alrededor: ficha al cambiar de punto y al quitar un filtro | `ed58553` | `AMiAlrededorTest` 12/12 (1 nueva, fallaba antes) | Hecho en escritorio |
| Garaje y Trabajo: un número mal escrito borraba el dato guardado; nota cifrada con «Guardar» fijo | `a91616e`; registros, en el commit siguiente a Device Tools | `NumerosEscritosTest` 4/4 (3 fallaban antes) | Hecho en escritorio. Las tarjetas con formulario dentro de una lista tienen botón fijo desde el 20-dic |

- **Zona segura** (`ui/SafeArea.kt`): la raíz aparta arriba y los lados una vez, y cada pantalla, abajo. Swift no añade margen
  (`ignoresSafeArea`). Probado con recortes simulados. El iPhone está fijado en vertical (`project.yml`), así que los márgenes
  laterales no se dan hoy.
- **Falta en un iPhone:** márgenes reales con notch y con Dynamic Island, teclado abierto, letra grande de iOS y lector de QR.
- **Resplandor de Neón (corregido, `1b7948b`):** la lista de Inicio recortaba el dibujo debajo de la hora. Ahora Neón, Amatista y Azul lo
  pintan en la raíz (`ui/HomeGlow.kt`). `CabeceraTest.resplandorSinCorteEnLaZonaSegura` (fallaba antes) y 24 capturas antes/después: por
  debajo de la hora no cambia ningún píxel, y Salvia, Diamante y Perla salen idénticos.

## 18-dic-2026 · Logos, temas de cristal, A mi alrededor y comparador (rama `codex-claude/temas-logo`, sin subir)

### Segunda tanda (18-dic, sin Codex por falta de créditos; commits locales, sin subir)

| Bloque | Commit | Pruebas (escritorio) | Estado |
|---|---|---|---|
| Capturas de referencia (7 pantallas × 10 temas × 320/430 y letra 100/150 %) | `9d19933` | `CapturasRedisenoTest`; 140 PNG en `ios-shared/build/capturas-rediseno/` (fuera del repo) | Hecho |
| Rediseño 1: filas sin la píldora «En iPhone», atajos de Finanzas plegables, lápiz «Nota rápida» | `ad8e2a8` | IosFlow, MejorasDocumentos, PlanGastos, Records | Hecho |
| Rediseño 2: buscador de Ajustes («alarma», «copia», «tema»… abren el ajuste exacto) | `73f126c` | `AjustesBuscadorTest` 4/4 + 18 clases de Ajustes | Hecho |
| Rediseño 3: Mis espacios (búsqueda fija, favoritos, lista/2/3 columnas, letra grande baja columnas, modo editar) | `215a7a0` | `MisEspaciosTest` | Hecho |
| Rediseño 4: «+» contextual («Sugerido aquí») | `22a725e` | `MasContextualTest` | Hecho |
| Rediseño 5: un único destino abre directo; buscador por función en Herramientas | `2725043` | `MisEspaciosTest` | Hecho (sin categorías plegables) |
| Comparador: botones apilados a 320 o letra ≥ 130 % | `967389d` | Comparador | Hecho |
| Finanzas: movimientos agrupados por día | `1c0b193` | MejorasFinanzas y 14 clases | Hecho |
| Agenda conserva vista y día al volver | `b07f3df` | `MasContextualTest` | Hecho |
| Transporte Moveuskadi + enlaces BAT/Barik/Mugi | `b730eaf` | `TransporteTest` 10/10, AMiAlrededor, Arquitectura | Hecho |
| Comparador: leer la etiqueta sin código (OCR local) | `14a09a7` | `ComparadorEtiquetaTest` | Hecho |
| «Foto a realidad» | `6930901` | `FotoARealidadTest` 15/15, TodasLasPantallas, Arquitectura | Hecho en escritorio |
| «Buscar en esta zona del mapa» al mover el mapa | `564e384` | `AMiAlrededorTest` | Hecho (delegado de MapKit sin compilar) |
| Herramientas por categorías plegables | `38d39b6` | `MisEspaciosTest` | Hecho |
| Formulario de tareas: «Guardar» fijo y error junto al campo | `91e565e` | `FormulariosTest`, Agenda, Cápsula | Hecho en tareas; el patrón (`FormSaveBar`, `FieldError`) falta en los demás formularios |
| Comparador: mensajes informativos sin rojo | `b823a3c` | Comparador | Hecho |
| Comparador: lo que pagaste en tus tickets | `0935aba` | `ComparadorEtiquetaTest` | Hecho (nombres parecidos, no el mismo código) |
| Transporte: «Sal en N min» andando a la parada | (este commit) | `TransporteTest` | Estimación (línea recta × 1,3, 4,5 km/h) |
| «+» en Finanzas: Gasto o Ingreso directo | No hecho | — | La barra con «+» solo sale en las pestañas (Inicio, Agenda, Notas…), nunca en Finanzas: el botón no se alcanzaría. La sugerencia «money» del «+» contextual (`22a725e`) tampoco se alcanza hoy. Decidir: «+» propio en Finanzas o Finanzas como pestaña |

- **Transporte, por separado** (`data/Transit.kt`, `ui/TransitSection.kt`; datos de Moveuskadi · Gobierno Vasco, CC BY 4.0, sin
  clave; se descarga solo al pulsar y se guarda en memoria durante la sesión):
  - **Autobuses** (TUVISA, Bilbobus, Bizkaibus, Dbus, Alavabus…): paradas cercanas y próximas salidas desde el GTFS. Probado con el
    zip real de TUVISA: 368 paradas, 6.572 viajes, carga en 116 ms y salidas en 126 ms en el PC. Bizkaibus pesa 25 MB: en el
    iPhone tardará más (sin medir).
  - **Metro** (Metro Bilbao, Euskotren): mismo lector GTFS; probado el 19-dic con sus zips reales (`RecorridosTest.archivosReales`, solo si se le indica la carpeta).
  - **Horarios:** calendario y excepciones (`calendar_dates`), horas pasadas de las 24:00 y paradas donde no se sube.
  - **En directo (GTFS-RT):** retrasos por parada y del viaje (nunca el de otra parada) y posiciones de vehículos. Con TUVISA real:
    186 de 186 viajes casan con el horario y 67 vehículos. Cada salida dice «En directo» u «Horario».
  - **Recarga BAT por NFC:** solo existe en Android (la app oficial de BAT); en iPhone no hay API ni app oficial que lo permita.
    Solo enlaces: Barik (lista de puntos del CTB, PDF), Mugi (puntos de recarga y su app oficial) y el folleto multimodal de
    Euskadi para BAT (no hay página oficial de recarga). Sin pagos ni escritura de tarjetas.
- **«Foto a realidad»** (`data/PhotoActions.kt`, `ui/PhotoActionsScreen.kt`): desde el «+» central («Foto a realidad») o
  «Compartir › Convertir en acciones». Cámara (escáner) o galería; el texto lo lee Vision en el iPhone; la copia temporal se borra.
  Cinco casos con datos ficticios: cuadrante (pregunta la fila; usa la que lleva tu nombre; M/T/N sin hora inventada; sin fila de
  días no pone fechas), reserva de viaje (fecha, hora y localizador; sin fecha no propone nada), factura de taller (importe y km),
  tique (gasto; repetido con Apple Pay sin marcar) y captura de chat (citas con fecha y compras). «He encontrado N acciones» con
  casillas y campos editables, «Organizar todo (N)», guardado por acción (un fallo no para las demás; «Reintentar» solo rehace lo
  fallido, sin duplicar), «Deshacer lo último» (solo lo creado que siga igual; va a Eliminados recientemente). Con Finanzas o la
  Agenda protegidas, los avisos de repetido no enseñan importes ni títulos. Proponer 200 líneas: 27 ms en el PC (el OCR solo se
  puede medir en el iPhone). Pluses y alarmas, hechos el 19-dic; días libres, vehículo, recetas y despensa, el 20-dic. La caducidad la
  escribe la persona: un tique no la trae. **Sin compilar para iOS ni probar en el iPhone.**

### Antes de distribuir: qué falta comprobar de verdad, por plataforma (20-dic)

Nada de esto se ha visto en un aparato desde la rama `codex-claude/temas-logo`. No está listo para distribuir.

| Plataforma | Probado aquí | Falta |
|---|---|---|
| iPhone | Lógica y pantallas en el PC; el Kotlin de iPhone compila | Enlazar y compilar el Swift (necesita macOS). Después, en un iPhone: instalar encima conservando los datos, márgenes y teclado reales, letra grande de iOS, alarma de los turnos, Vision con fotos reales (tiques, recetas, facturas y productos), cámara, mapa, velocidad de las rutas y Face ID |
| Android | Compila; 690 pruebas, con las migraciones de la base de datos | Instalar encima en un móvil (falta la clave de pruebas en este PC), ver el título en una línea y los botones nuevos, y abrir la app de BAT |
| Tele (Device Tools) | Todo contra una tele simulada | Una tele real: conectar, mando, pantalla en directo, iconos, y mover archivos y carpetas (primero con archivos de prueba). Anotar qué órdenes faltan en teles antiguas |

Alcance sin hacer, por bloqueo: actividad en directo (extensión y firma), ofertas en línea (eBay pide un secreto), notas de películas
(TMDB pide cuenta), cartelera (FilmAgenda, aplazada), avisos de precio con la app cerrada (haría falta un servidor) y planes por
presupuesto (no hay precios fiables).

### Pendiente y bloqueos (matriz única)

| Tema | Estado | Motivo |
|---|---|---|
| Plan del 22-dic (encargos ampliados de Codex) | En curso, por bloques completos | Orden: 1) buscador universal con operadores — hecho `7832f63`; 2) **editor de fotos y vídeo** (bloque 1 hecho en el PC, sin probar en iPhone; 1b, fidelidad del original, hecho en el PC; estudio de diseño D1, hecho en el PC el 23-dic; siguen los bloques 2–8 y D2–D7), capacidades gratuitas y premium de las referencias con medios propios o con licencia compatible, plan y matriz en `docs/IOS_EDITOR_MULTIMEDIA_PLAN.md` (8 bloques; empieza por la base de proyectos y exportación; Windows no valida AVFoundation, así que cada bloque queda pendiente de simulador/iPhone); 3) comparar dos versiones de un contrato o factura; 4) panel de acciones y multiselección; 5) menús y recorridos (hecho en el PC el 27-dic); 6) seguridad defensiva y privacidad; 7) reglas dentro de la app; después, lo pendiente de la lista de 20 (CSV de luz, deudas, sobres…). Hecho: vehículos en el mapa `b881281`, trazado oficial `e59e15a`, relaciones `c193cc6` |
| Enlazar la app y probar en el iPhone todo lo de hoy | Pendiente | El Kotlin de iPhone compila en Windows; enlazar y el Swift necesitan macOS / GitHub Actions; sin gasto ni subida |
| Suite de escritorio completa | Hecha (19-dic, sobre `7fd32d7`) | 154 clases en 12 grupos en serie: 2.004 pruebas, 0 fallos. Antes, sobre `46b0e2d`: 1.996. Antes, sobre `a458c5f`: 151 clases en 12 grupos en serie: 1.955 pruebas, 0 fallos. Antes, sobre `91c0065`: 149 clases en 12 grupos en serie: 1.931 pruebas, 0 fallos (un corte por memoria paró el grupo 1, que se repitió entero). Antes, sobre `1b7948b`: 1.912. Después cambió solo el mover archivos de Device Tools: repetidas las 4 clases que usan el TV simulado y `ArquitecturaTest`. Una omitida a propósito: `BuscadorArchivosTest.redReal` (necesita Internet, `ALLTHIS_RED=1`). Segundos por grupo (0–11): 47, 42, 46, 38, 46, 123, 93, 156, 56, 51, 23, 56 |
| Compilar Android tras tocar archivos compartidos (`HomeDecor.kt`, `Inputs.kt`) | Hecho (19-dic) | `:app:assembleDebug` sin conexión con el botón nuevo y la pestaña Tarjetas, salida 0. Falta verlo en un móvil |
| Código en GitHub | Subido por la dirección (20-dic) | Ramas `ios` y `codex-claude/temas-logo` en `722636e`, repositorio público desde el 20-dic por decisión de Bruno. Sin publicar ninguna versión |
| iPhone simulado (CI) | Falló el 20-dic, corregido sin ejecutar en macOS | Ejecución 50620608888: la app arrancó, pero la prueba buscaba «Nueva nota» y el botón es «Nota rápida» desde `ad8e2a8`. También estaban anticuados el tema (carrusel y «Aplicar») y la bajada hasta Avisos. `RecorridoSimuladorTest` repite el recorrido en el PC a 440 × 956 y avisa si un nombre de la prueba del simulador deja de coincidir |
| Generar la IPA sin gastar | En GitHub, gratis al ser público el repositorio (20-dic) | Marcas: `[ios-ipa] `, `[ios-ipa+simulador] ` y `[ios-simulador] ` (solo Linux y simulador, sin cancelar una IPA). Si volviera a ser privado, **GitHub**: 12 $ al mes incluidos en privado y macOS a 0,062 $/min, unos 190 min; una Release (límite 150 min) gasta casi todo. **Codemagic** (respaldo): 250 min al mes, M2 de 8 GB, 120 min por compilación, Xcode 26.6; solo la Debug, sin medir; pide cuenta, y no dice si bloquea al agotarse, pero cobrar exige activar la facturación con tarjeta. **Bitrise Hobby**: descartado, 6 GB de RAM, 90 min y verificar una tarjeta para activarlo |
| Cartelera de cines | Vía autorizada encontrada; sin integrar | FilmAgenda Partner API (`data.filmagenda.es/docs`, CC BY 4.0): Bilbao, Donostia, Pamplona y otras 13 ciudades; **Vitoria no está**. Pide registro y una clave que no puede ir dentro de la app: cada persona tendría que pegar la suya. Decisión de la dirección (20-dic): queda opcional y aplazada; el flujo principal nunca pedirá una clave personal |
| Valoraciones de películas | Sin integrar | TMDB: API gratuita para uso no comercial, con su logo y aviso, y caché de 6 meses como mucho; pide cuenta y clave. FilmAgenda no incluye valoraciones |
| Ofertas en línea en el comparador | Bloqueado | eBay exige secreto OAuth; no puede ir en la app |
| Alertas de bajada de precio | Hecho al pulsar (19-dic) | «Actualizar precios» en el comparador. Automáticas: bloqueado, iOS no vigila con la app cerrada sin servidor |
| Planes combinados por tiempo y presupuesto | Estudio | Faltan precios fiables de sitios (OSM no los tiene) y rutas a pie; no se inventan |
| Hoja inferior del mapa en A mi alrededor | Hecho (19-dic) | Al tocar un punto se abre su ficha al pie, con rutas y contacto; `AMiAlrededorTest.tocarElMapaAbreLaFichaAlPie` |
| Resto de formularios con «Guardar» fijo | Hecho en las pantallas de edición (19-dic) | Fichaje, temporizador, lugar, tique, nómina, 10-T, ciclo y documento: `FormulariosTest` 12/12 (antes de cambiarlo no se veía «Guardar» con teclado en 5 de los 6 que se pudieron medir). Los que van dentro de una tarjeta en una lista, hechos el 20-dic: `FormulariosTarjetaTest` 26/26 |
| Pluses, alarmas y días libres del cuadrante | Hecho (19-dic) | Tarjetas «Cuadrante y alarmas» y «Pluses» en Trabajo; falta oír la alarma en un iPhone |
| Recarga BAT por NFC en iPhone | Bloqueado; prototipo sin recarga (20-dic, arriba) | No hay app oficial para iPhone (Ayuntamiento de Vitoria, comprobado el 19-dic). Fuentes públicas reunidas por Codex (22-dic): Euskotren dice que BAT NFC usa tecnología del CTB (euskotren.eus/es/node/9609) y el CTB le cedió su uso (ctb.eus); la documentación técnica de BAT la tiene Euskotren; no se ha localizado SDK ni API pública. El CTB sí tiene Barik Mobile para iPhone (ctb.eus/es/barikmobile): demuestra una vía oficial para Barik, **no** que sirva para BAT. La petición técnica iría a Euskotren/AMA y, si procede, al CTB; no se envía ningún correo sin orden de Bruno. Se enlazan los puntos oficiales: tranvía, BEI y cajeros de Kutxabank |
| Recarga BAT en Android | Acceso a la app oficial hecho (19-dic) | Movilidad › Tarjetas abre «BAT NFC» (`eus.ctb.batnfcapp`) o su ficha de Google Play. AllThis no lee la tarjeta, ni el saldo, ni paga. `TransportCardsTest` 4/4; falta verlo en un móvil |

- **Logos y temas (commit propio).** Datos: `Models.logo` (por defecto 1; los datos antiguos sin el campo se leen igual), tema y logo
  independientes. Diseño: `ui/GlassThemes.kt` (8 temas, copias de Neón o Azul con `HomeLayout.EMERALD`), `ui/GlassDecor.kt` (fondo y
  cápsula, estáticos, sin animación), `CardDecor` opcional en `Cards.kt` (Android no lo usa: sin él no cambia nada). Pruebas:
  `TemasCristalTest` 8/8 (contraste WCAG de texto ≥ 4,5 y acento ≥ 3 en los 15 temas, persistencia, carrusel, logos, 23 capturas
  fuera del repositorio). Suite de escritorio completa: 1798 pruebas, solo fallaba `ArquitecturaTest` por `GlassThemes` en `data/`
  (usa colores de Compose); movido a `ui/` y `ArquitecturaTest` pasa 3/3 sin tocar la prueba.
- **A mi alrededor (commit propio).** `data/Nearby.kt` (consulta Overpass `out body center`, lector de nodos y vías, horario OSM,
  filtros, caché en Library/Caches) y `ui/NearbyScreen.kt`; el espacio va en `ui/IosSpaces.kt` sin tocar el árbol compartido con
  Android. Revisión de Codex aplicada: la caché solo cubre si distancia entre centros + radio pedido ≤ radio guardado (mover 450 m
  una búsqueda de 1 km obliga a actualizar), una respuesta antigua no pisa la pantalla ni la caché, una respuesta a medias se avisa y
  no se guarda, y error ≠ «no hay nada». Pruebas: `AMiAlrededorTest` 9/9. **Riesgo:** el servidor público de Overpass desaconseja
  su uso desde apps (wiki de OSM); se consulta solo al pulsar y con caché, como los cargadores. Pendiente con bloqueos:
  - **Transporte (Moveuskadi, CC BY 4.0, sin clave):** GTFS de TUVISA, Euskotren (incluye el tranvía de Vitoria: TG1 y TG2), Alavabus,
    Bizkaibus, Metro Bilbao, Bilbobus, Renfe y Lurraldebus, y GTFS-RT de TUVISA, Euskotren, Alavabus y Bizkaibus
    (`opendata.euskadi.eus/transport/moveuskadi/`). **Hecho (commit `b730eaf`)**, ver «Transporte, por separado» más abajo.
  - **Cines:** hay una vía autorizada con registro y clave, FilmAgenda (ver la matriz); no cubre Vitoria. Sin integrar.
  - **BAT, Barik y Mugi:** sin API pública de saldo ni movimientos, ni lista abierta de puntos de recarga. BAT NFC solo existe en
    Android; Barik NFC y Mugi tienen app propia en iPhone. Sin pagos, sin escritura de tarjetas: enlaces oficiales **hechos**
    (`TransitCards`, commit `b730eaf`).

- **Comparador (commit propio).** `data/PriceCompare.kt`: `Gtin` (dígito de control, ceros a la izquierda, UPC-E → UPC-A, códigos
  internos 20-29), `PriceCompare.compare` (mismo código, euros declarados, mismo origen y estado; en línea por total con envío;
  envío desconocido y agotados aparte; filtra antes de quitar repetidos; media redondeada al céntimo), `OpenPrices` y `FoodSearch`
  (Open Food Facts, sin clave). Nodo propio del iPhone `shopping.compare` justo detrás de la lista de la compra. Pruebas:
  `ComparadorTest` 12/12 (incluye 10 € + 8 € frente a 13 € con envío gratis, la pantalla con datos de ejemplo y sin conexión). Pendiente con bloqueos: ofertas actuales en línea (eBay
  Browse exige un secreto OAuth que no puede ir en la app; sin fuente abierta en España), reconocimiento del producto por foto sin
  código, alertas automáticas de bajada (iOS no deja vigilar en segundo plano sin servidor), tickets. Open Food Facts pide un
  User-Agent con contacto: se envía el de iOS sin datos personales. Open Prices tiene pocos precios de España (1.239 de 358.491).

- **Revisión visual de Codex (18-dic), corregida en commit propio:** el logo usa el icono entero con sus brillos (la A recortada
  tenía huecos; `logo_a_1.png` retirado); los destellos del 100 % van dentro del líquido (`LiquidPill(sparklesInLiquid)`, por defecto
  como siempre, Android no cambia); facetas de Diamante solo abajo en los extremos y brillo superior solo en una franja sobre el
  texto; barras de eventos con el arcoíris de cada tema cuando el evento tiene el color por defecto (un color elegido se respeta);
  borde y grosor propios por tema. Muestras nuevas: título largo a 320 puntos y letra al 150 % a 430 en los 8 temas
  (`TemasCristalTest` 9/9, 39 capturas en `ios-shared/build/temas-cristal`). Queda: a 320 puntos el título de la cápsula se corta
  pronto por el «Hoy» grande (ya pasaba; para el rediseño) y el desenfoque real del cristal se imita con transparencia.
- **Doble enlace:** en la 0.16.0 (ejecución 49898732427, máquina Intel de 4 núcleos, Xcode 26.6) el paso de Xcode tardó 87 min, de
  ellos ~70 en `linkReleaseFrameworkIosArm64`, aunque `compileKotlinIosArm64` salió UP-TO-DATE y el enlace se acababa de hacer.
  El plugin de Kotlin 2.2.21 no cambia la configuración del enlace desde Xcode (revisado en sus clases); la causa exacta solo la
  daría `--info` en GitHub y no se ha visto. Corrección sin depender de la causa: `iosApp/project.yml` salta el enlace con
  `-x :ios-shared:linkReleaseFrameworkIosArm64` solo con `ALLTHIS_KOTLIN_PRELINKED=1`, Release, iphoneos y el binario presente.
  Probado en local: la lógica con un gradlew falso en 5 casos (solo reutiliza en el caso de la CI) y Gradle acepta el nombre de la
  tarea (un nombre erróneo falla). Estimación: de ~3 h a ~1 h 50 min por IPA en GitHub. **Sin medir.**
- **Codemagic (codemagic.io/pricing y docs de facturación, 17-dic):** Free = 250 min/mes de Mac mini M2 (**8 núcleos, 8 GB de
  RAM**), 1 compilación a la vez, 120 min como máximo, caché de 3 GB durante 14 días y artefactos durante 30 días; después
  0,095 $/min. Solo cobra si se activa la facturación; no hay tope de gasto documentado. **No sirve para esta app:** con 8 GB,
  Gradle tendría 4 GB y el enlace Release ya falló con 6. `codemagic.yaml` queda preparado y sin conectar (para en 1 min si falta
  memoria).
- **El código está ahora en un repositorio PRIVADO** (`allthis-codigo`; el público `allthis-android` se creó el 17-dic con
  `main` y las versiones). En un repositorio privado, macOS cuesta 0,062 $/min y se descuenta de lo incluido (Free: 12 $/mes,
  unos 190 min de macOS). Sin método de pago, GitHub **bloquea** al acabarse, sin cobrar (docs.github.com, facturación de
  Actions). Medidas en `ios.yml` (sin subir): solo a mano, pruebas de Kotlin antes en Linux, simulador opcional, límites de 150
  y 60 min. Estimación por IPA sin el doble enlace: ~110 min de macOS ≈ 6,8 $ (sin medir); con el simulador, ~140 min ≈ 8,7 $.
  El consumo real no se puede leer sin el permiso `user` del token. `android.yml` sigue lanzándose al subir a `main` (Linux).
- **Compilar a mano sin tocar main:** «Run workflow» exige `ios.yml` en la rama predeterminada (main) y no está. En `ios.yml` (commit
  local f87da8e) un push a `ios` solo compila si el último commit lleva `[ios-ipa]` o `[ios-ipa+simulador]`; si no, todo se salta
  y no gasta. Un push sin marca no cancela una compilación en marcha (grupo de concurrencia propio). Simulado en 5 casos.
- **Memoria del enlace (para Codemagic, 8 GB):** no se puede medir en Windows (el enlace de iOS necesita macOS). Opciones:
  (1) Para IPAs de prueba, compilar en Debug: el enlace Debug no hace la optimización de todo el programa y gasta mucha menos
  memoria y tiempo, pero la app va más lenta, también la IA local (MLX sin optimizar). El plugin elige Debug o Release solo por
  `CONFIGURATION` (`KOTLIN_FRAMEWORK_BUILD_TYPE` solo cuenta si `CONFIGURATION` no es Debug ni Release; visto en sus clases), así
  que sería toda la app en Debug. (2) `enableReleaseBinaryCache` (Release sin optimizar todo junto) existe desde Kotlin 2.4.20,
  en pruebas; AllThis usa 2.2.21: habría que actualizar Kotlin y comprobar Compose. (3) Compilar fuera del proceso de Gradle
  (`kotlin.native.disableCompilerDaemon`) no baja el total. Ninguna medida sin una compilación de verdad.
- **Por decidir (Bruno):** comprobar en GitHub › Settings › Billing que no hay método de pago o crear un presupuesto de Actions
  con «Stop usage when budget limit is reached»; o compilar en un repositorio público (gratis, pero el código queda a la vista).

## 17-dic-2026 · Prueba real de la 0.16.0 y corrección en Atajos (sin publicar)

- **Superado en el iPhone real (instalada directamente, iOS 27), según Bruno:** la alarma sonó con el iPhone bloqueado.
- **Fallo encontrado:** en «Registrar gasto en AllThis», con Fuente «Transacción», la flecha se desplegaba sin ningún campo. Los metadatos de la IPA
  0.16.0 sí traen los 8 campos tras la flecha (igual que la 0.15.0), así que no es un fallo de compilación; no hay documentación de Apple ni informes
  que lo expliquen. Corrección: Importe y Comercio pasan a la frase principal. `tools/check_ios_actions.py` falla con la IPA 0.16.0 (código 1) y
  pasa con unos metadatos con la frase nueva (código 0).
- **Por comprobar:** que compile en GitHub; en el iPhone, que Importe y Comercio se puedan conectar y que el gasto llegue a Finanzas. También si la
  flecha se despliega vacía en otras acciones (por ejemplo «Apuntar horas extra»): ahí solo quedan campos opcionales.

## 17-dic-2026 · 0.16.0 publicada como versión de prueba (`ios-v0.16.0`, commit `cba9e3f`)

| Comprobación | Resultado |
|---|---|
| GitHub Actions, ejecución 49898732427 | Los dos trabajos pasan sobre el mismo commit (el simulador, en el segundo intento: en el primero no había máquina) |
| iPhone simulado | `testUsoCompleto`, 0 fallos. Swift compila |
| IPA | 0.16.0 (16), arm64, 15 App Intents, manifiesto de privacidad igual al del código, mismos permisos que la 0.15.0 |
| SHA-256, descargada otra vez de la publicación | `6ba7490fe4e07993d8888b09c83706f1a2d67f804184c0b4e2c5d9e34fddcd13` |

- La IPA se compila ahora en `macos-26-intel` (14 GB, gratuita): en `macos-26` (7 GB) el enlace de Kotlin agotó la memoria.
- **Pendiente en GitHub Actions:** dentro de Xcode se repite el enlace de Kotlin (70 min más). Causa sin averiguar; no afecta a la IPA.
- **Sin probar:** iPhone real y televisor real. Las listas de abajo siguen vigentes.

## 16-dic-2026 · Preparación de la 0.16.0

**Revisión de Codex sobre c87b5d6, corregida.** Batería completa: 1.790 pruebas, 0 fallos, 1 omitida (A-H 928, I-Z 862); Kotlin de iPhone compila. `redReal` pasó aparte.
- Buscar archivos: «Reintentar» borraba el aviso al pulsar, con los resultados viejos todavía en pantalla. Ahora aviso y resultados cambian a la vez, cuando el sitio contesta.
- Cancelar un reintento o «Cargar más» perdía los sitios que no habían contestado. Ahora conservan su página (`FinderRound.answered`).
- Tres regresiones en `BuscadorArchivosTest`, que fallaban con el código anterior igual que `pantallaBuscaCompruebaReintentaYCargaMas`. La clase, 8 veces seguidas sin fallos.

**Revisión de Codex sobre 5b36f65, corregida.** Batería completa: 1.787 pruebas, 0 fallos, 1 omitida (A-H 925, I-Z 862); Kotlin de iPhone compila.
- Una consulta fallida del TV se tomaba por lista vacía: una app ya desactivada podía pasar por activa y acabar en «Restaurar». `AdbParsers.packagesOrNull`
  distingue las dos cosas, y `DebloatRunner` comprueba cada app justo antes de tocarla. Con el código antiguo fallan 3 pruebas nuevas.
- Un corte al terminar un cambio no se trataba como corte. Ahora reconecta y el mensaje de lo ocurrido se conserva.
- `BuscadorArchivosTest.redReal` ya no necesita `ALLTHIS_RED_SALIDA` y comprueba resultados, no solo los escribe.

**File Finder, Device Tools y «Optimizar mi TV» (16-dic, tarde).** Batería completa: 1.783 pruebas, 0 fallos, 1 omitida (A-H 925, I-Z 858); Kotlin de iPhone compila.
La omitida es `BuscadorArchivosTest.redReal`, que pregunta a los sitios de verdad: se lanza con `ALLTHIS_RED=1` y pasó aparte ese mismo día.
- File Finder: `FinderSources.kt`, `FinderTerms.kt`, `BuscadorArchivosTest`.
- Device Tools: `TvExtras.kt`, `TvCommands.kt`, `TvParsers.kt`, `TvTune.kt`, `OptimizarTvTest` (24 pruebas contra un TV simulado). Cobertura, lo que no
  se ha hecho y las pruebas con un TV propio: `docs/herramientas/device-tools-cobertura.md`. **Ningún televisor real probado.**

**Revisión independiente, primera vuelta (16-dic, tarde).** Batería completa: 1.747 pruebas, 0 fallos, en dos mitades; Kotlin de iPhone compila.
- Alarmas: `AlarmLedger.kt` decide y `AppleAlarms.swift` obedece. `AlarmasRegistroTest`, también con 10.000 sincronizaciones con fallos al azar. Swift sin compilar.
- Gastos sin importe de la acción: cola `AppData.pendingExpenses`. `GastosSinImporteTest`. Los de Recordatorios siguen en su lista, como antes.
- Bóveda: fallos reproducidos con el código anterior (8 de 60 copias incompletas sin aviso; 6 de 1.900 cambios perdidos) y corregidos. `BovedaCierreTest`.
- Pruebas de pantalla intermitentes, causa demostrada: en las pruebas, Compose deja en el hilo de fondo lo que sigue a `withContext(Dispatchers.Default)` y, 1 vez de
  cada 200-400 con el equipo cargado, la pantalla no se redibuja aunque el trabajo haya terminado. La librería no deja cambiarlo todavía (JetBrains 2960). En
  el iPhone esa continuación vuelve al hilo principal. Puede volver a fallar alguna prueba suelta por esto; no se ha tapado con reintentos.


| Pasada | Resultado |
|---|---|
| Clases de la A a la H | 883 pruebas. Primera vez, 2 fallos en las propias pruebas (`DeviceToolsTest`, `GarajeViajesTest`); corregidas, dos pasadas seguidas con código 0 |
| Clases de la I a la Z | 838 pruebas, 0 fallos, código 0 |
| `:ios-shared:compileKotlinIosArm64` | Código 0 |
| Dependencias en OSV.dev (86 de Kotlin y 3 de Swift) | Sin avisos conocidos. No incluye las dependencias indirectas de Swift |

- **Prueba de la Bóveda que fallaba a veces:** no se ha podido reproducir sola (más de 320 repeticiones), así que **la causa no está demostrada**. Lo que se sabe: cuando
  fallaba, la tarjeta del mensaje sí estaba, y en las pruebas el resultado se escribe desde un hilo de fondo, cosa que en el iPhone no pasa. Ahora esa
  prueba cifra en su mismo hilo y, si vuelve a fallar, dice qué se veía.
- **Sin compilar:** Android, por falta de su SDK. (`AppleAlarms.swift` y `PrivacyInfo.xcprivacy` se comprobaron el 17-dic en GitHub.)
- **Pendiente en el iPhone:** sonido; avisos con la app cerrada o el iPhone bloqueado; alarma que suena con AllThis abierta; contador tras una entrega; cápsulas en
  Cuentas atrás; pagos reales; Agenda, coche, copias y Siri; y los cambios de avisos y permisos hechos después de la 0.15.0.

## 16-dic-2026 · Prueba en el iPhone real (0.15.0 publicada, iPhone 13 Pro Max, iOS 27.0, LiveContainer 3.8.15)

Manejado desde Windows con `pymobiledevice3`, siempre dentro de AllThis y con la app delante.

| Comprobado | Resultado |
|---|---|
| Interruptor general de avisos | Estaba apagado. Encendido, iOS aceptó 4 avisos sin preguntar |
| Aviso de prueba de 10 s | Banner visible, entrega registrada |
| Cuenta atrás para las 10:05 | Banner a las 10:05 |
| Cuenta atrás de un minuto (guardada 10:18:56, para las 10:20) | Banner a las 10:20 |
| Permisos | Todos los que se pueden consultar, concedidos, también Alarmas |
| Diagnóstico | Archivos cifrados (comprobado), 1 copia diaria, ningún fallo de avisos |
| Módulos, Estadísticas, Hogar, Herramientas, Automatizaciones, IA, Versiones | Abren sin cierres |

- Causa más probable de que la cuenta atrás de Bruno no avisara: el interruptor apagado. No se puede demostrar cómo estaba a las 08:24.
- Sin comprobar: sonido, avisos con la app cerrada o el iPhone bloqueado, alarmas, Agenda (puede enseñar citas), pagos, coche, copias, y todo lo posterior a la 0.15.0.
- Sin tocar: en Inicio «papeleo» sale al 88,6 % y en Cuentas atrás su cápsula está casi vacía; «prueba claude» decía «Ahora» con la cápsula a media altura.

## 15-dic-2026 · Operación Premium (iPhone, sin publicar)

Cambios en `CHANGELOG.md`; entrega, compatibilidad y pruebas físicas en `docs/IOS_PREMIUM_ENTREGA.md`. **Nada probado en un iPhone.**

| Pasada | Resultado |
|---|---|
| Suite completa con gastos, cápsula, permisos, avisos, ciclo, versiones y accesibilidad | 1674 pruebas, 0 fallos |
| Con seguridad y rendimiento | 1685 pruebas, 1 fallo (`ToolsParityTest`): el archivo de datos no se creaba si el primer guardado no cambiaba nada. Corregido en `Store.kt` |
| Con lo anterior, licencias y letra grande | 1689 pruebas, 3 fallos, los tres de `ArquitecturaTest`, recién añadida. Corregida; sola pasa (código 0) y falla si se añade un cruce |
| Con todo lo anterior | 1689 pruebas, 0 fallos, código 0 |
| 0.15.0, con la corrección de la Bóveda | **1694 pruebas, 0 fallos**, código 0 |
| `:ios-shared:compileKotlinIosArm64` | Código 0 |

- Android sin compilar: en este equipo falta su SDK, y se tocaron tres archivos de `core-designsystem`.
- La IPA de la 0.15.0 se genera en GitHub Actions (rama `ios`).
- `DeviceToolsTest.flujoDePantalla` ha fallado alguna vez por tiempos; sin causa demostrada.

## 15-dic-2026 · Herramientas de desarrollo

Se añadieron reglas para revisar módulos y validar iOS. Graphify localizó `OrganizerTest` en la línea 9, confirmado con `git grep`. Sin cambios funcionales ni validación física en iPhone.

- En PowerShell, `.\gradlew.bat --offline --no-daemon --max-workers=2 '-Pallthis.iosOnly=true' :ios-shared:desktopTest --rerun --console=plain` terminó con código 1. Pasaron 1625 de 1626 pruebas. En la línea 107 de `AtajoGuiaTest.kt`, la prueba no encontró `guia-captura-grande`.
- Al repetir con `--tests '*AtajoGuiaTest.capturaEnGrandeYCopiar*'` la prueba pasó (código 0). Queda investigar por qué el resultado varía.

Leyenda: ✅ implementado y probado automáticamente · 🟡 implementado, verificado sólo en compilación/capturas · ⏳ pendiente · ⛔ bloqueado

## Fase 1
| Área | Estado | Notas |
|---|---|---|
| Matemática de cuenta atrás y progreso | ✅ | CountdownMathTest |
| Recurrencia (bisiestos, día 31, DST, ciclos perdidos) | ✅ | RecurrenceTest |
| Política de ciclos (detener/posponer/gracia 24 h) | ✅ | EventRepositoryTest con Room real |
| Repositorio de eventos, avisos sin duplicados | ✅ | EventRepositoryTest |
| Búsqueda sin acentos y con meses | ✅ | EventRepositoryTest |
| Tareas (completar reversible) | ✅ | EventRepositoryTest |
| Pantallas Inicio, Cuentas, Detalle, Editor, Calendario, Perfil, Recordatorios | 🟡 | Capturas Roborazzi en `app/screenshots/` |
| Notas | 🟡 | Compila; recorrido manual pendiente |
| Programación de alarmas, receptores, pantalla completa | 🟡 | Compila; **no probado en dispositivo/emulador** |
| Reprogramación tras reinicio/cambio de hora | 🟡 | Igual |
| APK debug | ✅ | `app/build/outputs/apk/debug/app-debug.apk` |
| APK release (minify + shrink) | ✅ | (Fase 1: 2,2 MB; ver Fase 2 para las APK actuales), firmada con clave debug sólo para pruebas; no arrancada en dispositivo |
| Repositorio GitHub | ✅ | Privado: Brunopina6/allthis-android |
| Verificación de marca «AllThis» | ⏳ | Necesaria antes de publicar |

## Fase 2 (0.2.0-fase2)
| Área | Estado | Notas |
|---|---|---|
| Base de datos v2 con migración no destructiva 1→2 | ✅ | MigrationTest (Room MigrationTestHelper) |
| Almacén de archivos: copia por bloques, SHA-256, deduplicado, borrado sólo sin referencias | ✅ | Phase2DataTest |
| Documentos: importar, enlaces, categorías, favoritos, caducidad con tarea «Renovar» | ✅ | Phase2DataTest |
| OCR local (ML Kit empaquetado) en WorkManager, PDF hasta 15 páginas | 🟡 | Estado pendiente/reintento probado; el reconocimiento real **no probado en dispositivo** |
| Escáner de documentos y lector QR (Google Play Services, sin permiso de cámara) | 🟡 | Compila; requiere dispositivo con Play Services |
| QR seguro: nunca se abre solo; sólo http/https tras confirmar, aviso en http | ✅ | Phase2LogicTest (clasificación) |
| Bandeja «Vaciar mi mente»: dividir, clasificar por reglas (fechas/horas en español), convertir a tarea/nota/enlace, archivar | ✅ | Phase2LogicTest + Phase2DataTest |
| Dictado por voz en la bandeja | 🟡 | Usa el reconocedor del sistema; no probado en dispositivo |
| Recibir contenido compartido (ACTION_SEND / SEND_MULTIPLE, máx. 50, sólo content://) | 🟡 | Captura 18; intents reales no probados en dispositivo |
| Calendario: mes, semana, día, agenda, «Hoy» | 🟡 | Capturas 04, 14, 15 |
| Exportar/importar .ics (RFC 5545, sin duplicados al reimportar) | ✅ | Phase2LogicTest + Phase2DataTest |
| Notas con carpetas | 🟡 | Compila; capturas |
| Buscador universal FTS4: por tipo, sin acentos, meses/años, tolerancia a erratas, sugerencias, historial local | ✅ | Phase2DataTest + captura 16 |
| Cuenta atrás de Inicio unificada con la lista (días completos) | ✅ | |
| APK debug | ✅ | `app/build/outputs/apk/debug/` (por ABI + universal) |
| APK release | ✅ | `app/build/outputs/apk/release/app-arm64-v8a-release.apk` (15 MB), universal 45 MB; no arrancada en dispositivo |

## Fase 3 (0.3.0-fase3)
| Área | Estado | Notas |
|---|---|---|
| Cifrado de flujos AES-256-GCM + PBKDF2 (detección de contraseña errónea, alteración, reordenación, truncado) | ✅ | SecureStreamTest (7) |
| Copia completa cifrada y restauración verificada con deshacer | ✅ | BackupEngineTest (6) |
| Restaurar en otro teléfono (bóveda re-cifrada con otra clave) | ✅ | BackupEngineTest |
| Restauración interrumpida → se completa o se descarta | ✅ | BackupEngineTest |
| Migración v2→v3 y v1→v3 | ✅ | MigrationTest |
| Copia manual desde la app (contraseña → copia interna) | ✅ | Phase3ScreenshotTest (captura 20) |
| Copias automáticas (WorkManager), carpeta adicional con rotación | 🟡 | Compila; no probado en dispositivo |
| Exportar / restaurar desde archivo (selector del sistema, Drive) | 🟡 | Lógica probada; selector no probado en dispositivo |
| Copia de Google de Android y oferta de restauración tras reinstalar | 🟡 | Reglas configuradas; requiere prueba real con `bmgr` |
| Bóveda: mover/sacar, cifrado, fuera del buscador, lista tras desbloquear | ✅ / 🟡 | Datos probados (BackupEngineTest); captura 24; huella real no probada |
| Bloqueo de app/módulos con huella, re-bloqueo en segundo plano | 🟡 | Compila; captura 25 (sin bloqueo de pantalla); huella real no probada |
| Nunca bloquear al usuario si el teléfono no tiene bloqueo | ✅ | Phase3ScreenshotTest.appLockedNeverLocksUserOut |
| Centro de permisos ampliado | 🟡 | Compila |
| Inicio de sesión de Google y copias directas a Drive | 🟡 | 0.9.4: `core-cloud` (NODE-NUB) implementado; DriveApiTest (5) con servidor simulado. En el Redmi (5-dic) se abre la pantalla de permiso de Google y cancelar funciona. **Subir y restaurar sin probar de verdad hasta crear el cliente OAuth** del propietario |
| APK release | ✅ | `app/build/outputs/apk/release/app-arm64-v8a-release.apk` (15,8 MB); no arrancada en dispositivo (sin emulador) |

## Fase 4 (0.4.0-fase4)
| Área | Estado | Notas |
|---|---|---|
| Revisión de seguridad: Inicio, buscador y notificaciones sin datos de módulos protegidos | ✅ | Phase4DataTest + capturas 40, 41 |
| Metadatos de la bóveda cifrados + migración de los antiguos | 🟡 | Compila; cubierto por pruebas de copia; sin dispositivo |
| Claves: nunca sustituir una clave ilegible; PBKDF2 600 000 | ✅ | SecureStreamTest, BackupEngineTest |
| Copias formato 2 sin datos sensibles en claro | ✅ | BackupEngineTest |
| SQLCipher | ⏳ | Evaluado; migración segura documentada para fase 8 |
| Google Drive API / OAuth | 🟡 | Implementado en 0.9.4. 5-dic: proyecto `allthis-516813` publicado en producción, clientes Android para `com.allthis.app.debug` y (5-dic) para `com.allthis.app` con la SHA-1 de la clave de pruebas. En el Redmi (app de prueba) se conectó la cuenta del propietario y se subió una copia (15:14, «Última subida» en la app). Restaurar desde Drive sin probar (pide la contraseña de recuperación del propietario) |
| DB v4 y migración 3→4 | ✅ | MigrationTest |
| Finanzas: movimientos, categorías, clasificación aprendida, duplicados | ✅ | MoneyAndNotificationsTest, Phase4DataTest |
| Detección por avisos (Kutxabank, KutxabankPay, Google Wallet, Revolut, genérico) | 🟡 | Analizadores y servicio probados en JVM; 0.9.5: aviso «Gasto anotado», preselección de apps, «Probar un aviso», sugerencia en Finanzas (CaptureNoticeTest, NotificationTesterTest). En el Redmi (5-dic, ADB por Wi-Fi) «Probar un aviso» lee bien un aviso ficticio de Wallet (importe, comercio, tarjeta). Detección activada con consentimiento, Kutxabank y Wallet preseleccionados, acceso a notificaciones concedido por el propietario. 5-dic: un pago real con Wallet + tarjeta Revolut NO se anotó; el formato de ambos avisos se lee bien (MoneyAndNotificationsTest), la causa probable es el lector desconectado por MIUI. Causa confirmada por ADB: el acceso estaba concedido pero Android no tenía el lector conectado (MIUI bloqueaba el autoinicio). Autoinicio y batería sin restricciones activados en las dos AllThis (con permiso del propietario); 0.9.7 pide la reconexión al abrir la app y el lector queda conectado. 5-dic 22:37: detección pasada a la app real com.allthis.app (consentimiento en la app; acceso a notificaciones concedido por el propietario), lector conectado y Kutxabank, Revolut y Google Wallet marcados automáticamente. Pendiente de comprobar con otro pago real. **Formatos sin verificar con avisos reales** |
| Gráficos y estadísticas | 🟡 | CalculationsTest + capturas 28 |
| Presupuestos con cápsulas animadas y alertas | ✅ | Phase4DataTest + captura 30 |
| Tickets con OCR, historial y comparación de precios | 🟡 | OcrParsersTest + captura 31; OCR real sin dispositivo |
| Suscripciones y pagos recurrentes | ✅ | CalculationsTest, Phase4DataTest, captura 32 |
| Préstamos e hipotecas con simulador | ✅ | CalculationsTest + capturas 33, 34 |
| Calendario laboral y turnos | 🟡 | Captura 36 |
| Nóminas con OCR | 🟡 | OcrParsersTest + captura 38; OCR real sin dispositivo |
| Horas extra | ✅ | CalculationsTest + captura 37 |
| Ausencias con motivos, fechas y justificantes | ✅ | Phase4DataTest + captura 39 |
| APK release arm64 | ✅ | `app/build/outputs/apk/release/app-arm64-v8a-release.apk`; no arrancada en dispositivo |

## Fase 5 (0.5.0-fase5)
| Área | Estado | Notas |
|---|---|---|
| Notificaciones antiguas y nuevas ocultas al proteger un módulo | ✅ | ProtectedNotificationsTest, Phase4DataTest; **sin dispositivo** |
| DB v5 y migración 4→5 | ✅ | MigrationTest (v4→v5, v1→v5) |
| Cápsula de cuenta atrás sobre escala de 365 días (2, 3 años si falta más) | ✅ | CountdownMathTest, EventRepositoryTest, captura 03 |
| Textos cortados en Inicio y modos del Calendario (vistos en un Redmi con 0.4.0) | ✅ | capturas 01 y 04; **sin volver a probar en el Redmi** |
| Gasolineras con precios oficiales | 🟡 | Lector probado con un fichero **ficticio** del formato documentado; **la API del Ministerio respondió 503 desde este entorno: sin verificar con una descarga real** |
| Orden por precio y colores verde/amarillo/rojo | ✅ | MobilityTest + captura 43; **sin probar con datos reales en el Redmi** |
| Mapa y filtros por distancia y precio | 🟡 | MobilityTest + captura 43; el mapa (osmdroid) no se ha visto en dispositivo |
| Puntos de recarga, potencia y precio por kWh | 🟡 | MobilityTest + captura 44; Overpass no respondió desde este entorno |
| Calculadora de combustible y recarga | ✅ | MobilityTest + captura 45 |
| Mi garaje, ITV, seguros y mantenimiento | ✅ | Phase5DataTest + capturas 46, 47 |
| Lista de la compra inteligente | ✅ | ShoppingTest, Phase5DataTest + captura 42 |
| Domicilio por GPS o mapa | 🟡 | Captura 48; GPS sin dispositivo |
| Geofencing y aviso al salir de casa | 🟡 | LeaveHomeNotificationTest (lógica y notificación); geovallas reales **sin dispositivo** |
| Recordatorios por ubicación | 🟡 | Phase5DataTest, LeaveHomeNotificationTest; sin dispositivo |
| Finanzas, buscador y copias | ✅ | Phase5DataTest (enlace sin duplicar, búsqueda, demo), tablas en BackupEngine |
| SQLCipher / Google Drive autorizado | ⏳ | Pendientes por indicación del usuario |
| Pre-releases en GitHub | 🟡 | Secreto `ALLTHIS_TEST_KEYSTORE_B64` creado el 5-dic desde el PC del propietario; publicación de v0.9.5 lanzada (workflow_dispatch) |

## 0.5.1-fase5 (correcciones tras probar en un Redmi A7 Pro)
| Área | Estado | Notas |
|---|---|---|
| Prueba de la 0.5.0 en el Redmi: Inicio sin «…», cápsula (141 días → 61 %, «Medidor sobre 365 días (1 año)»), Calendario con 4 modos, Compra, Movilidad, Finanzas, Trabajo, Recordatorios | ✅ | Capturas locales (no versionadas: contienen datos personales). Sin crashes ni ANR de AllThis |
| Gasolineras con precios oficiales | ✅ | Nueva dirección del Ministerio **verificada con descarga real** (11 576 estaciones); en el móvil la 0.5.0 daba «503» |
| Puntos de recarga | ✅ | Overpass **verificado con descarga real** (44 puntos en Madrid); respaldo entre servidores y reintento (en el móvil la 0.5.0 daba «502»). 5-dic: el propietario indica que no funciona; Overpass saturado (502) y servidores alternativos rotos. 0.9.8: 4 rondas con espera creciente y caché por zona en el móvil (Phase5DataTest); 0.9.9 en el Redmi (5-dic): busca sola desde la ubicación y encuentra puntos reales (Zunder, Iberdrola…) con mapa |
| Horizontal: contenido bajo la barra de navegación / Inicio bajo la barra de estado | ✅ | Márgenes seguros; **la APK corregida no se ha instalado en el Redmi**: falta la clave de pruebas en este PC |
| Aviso protegido al proteger Finanzas | ⏳ | Pendiente de autorización del propietario (cambia un ajuste de seguridad) |

## Fase 6, bloque 1 (0.6.0-fase6)
| Área | Estado | Notas |
|---|---|---|
| DB v6 y migración 5→6 | ✅ | MigrationTest (v5→v6, v1→v6 en cadena); en Windows falla por rutas como el resto de MigrationTest (ver KNOWN_ISSUES) |
| Lógica pura (plazos, mantenimiento, tomas, cumpleaños, CSV) | ✅ | OrganizeTest (6) |
| Familia: personas, cumpleaños como cuenta atrás anual, acontecimientos | ✅ | Phase6DataTest + capturas 49, 50 |
| Salud: medicación y avisos de toma (48 h), citas, historial | ✅ | Phase6DataTest + capturas 51, 52; avisos reales **sin dispositivo** |
| Hogar: inventario, garantías, mantenimiento, historial y gasto a Finanzas, CSV | ✅ | Phase6DataTest + capturas 53, 54; guardar el CSV con el selector del sistema **sin dispositivo** |
| Pedidos: plazos de devolución y garantía, gasto sin duplicar, garantías conjuntas | ✅ | Phase6DataTest + capturas 55, 56 |
| Buscador, copias y ejemplos | ✅ | Phase6DataTest (buscador y demo), tablas en BackupEngine |
| Prueba en el Redmi | ⏳ | Falta la clave de pruebas en este PC (no se firma con otra ni se desinstala) |
| Bloques 2 y 3 de la fase 6 (proyectos, objetivos, hábitos, viajes, diario; plantas, electricidad, meteorología, regalos, fidelización, contactos) | ⏳ | Siguientes |

## IA local (0.7.0-ia)
| Área | Estado | Notas |
|---|---|---|
| Catálogo fijado (revisión + SHA-256), recomendación por RAM | ✅ | AiTextTest; tamaños y huellas leídos de la API de Hugging Face |
| Descarga con el gestor de Android, comprobación SHA-256, borrar | 🟡 | Compila; la huella se probó con Qwen3 0,6B descargado en el PC (coincide). Descarga en el móvil **sin probar** |
| Organizar (separar, fechas por reglas, descartar inventos, respaldo sin IA, guardar vía Bandeja) | ✅ | AiTextTest, AiAssistantTest (motor falso) + captura 59 |
| Preguntar con el buscador local y módulos bloqueados | ✅ | AiAssistantTest (motor falso) |
| Mi día (lista sin IA, resumen opcional) | ✅ | AiAssistantTest |
| Pantallas: presentación, modelos, organizar | 🟡 | Capturas 57, 58, 59 |
| **Motor real LiteRT-LM con Qwen3 0,6B en el Redmi** (3,6 GB de RAM, CPU) | 🟡 | Probado a mano el 2026-12-04 en la app de prueba. Carga en ~30 s; la app sube a ~1,7 GB de memoria. **Organizar**: separa bien 3 asuntos en ~90–100 s. **Preguntar**: respuestas correctas en ~45 s con los datos encontrados. **Mi día** sin elementos de hoy no usa la IA. Gemma 4 E2B no probado (2,4 GB; el móvil tiene menos RAM de la recomendada) |
| Avisos de recordatorios en el Redmi | 🟡 | Probado a mano: el aviso llega con «Hecho» y «Posponer 10 min»; «Posponer» quita la notificación y reprograma 10 min después. Sin permiso de alarmas exactas llega con retraso (23:10 → 23:13). Faltaba pedir el permiso de notificaciones al guardar: corregido |
| Hojas en horizontal (recordatorios, bandeja, atención) | ✅ | Se desplazan; comprobado en el Redmi. El selector de hora en horizontal cortaba la esfera (minutos 5–20): corregido en 0.8.0 (entrada por teclado en pantallas bajas), sin probar aún en el Redmi |
| Plantilla de conversación propia para Qwen | ✅ | Visto en el Redmi: la plantilla del archivo dejaba vacíos el sistema y el mensaje y el modelo se negaba («I'm sorry…»). AiCatalogTemplateTest |
| Progreso de descarga en MB, %, velocidad y tiempo restante | ✅ | Visto en el Redmi: se quedaba en «0,0 GB de 0,6 GB» y parecía atascada (Hugging Face servía a 10–50 KB/s). AiProgressTest |

## Arquitectura de nodos (0.7.1-nodos)
| Área | Estado | Notas |
|---|---|---|
| Registro central NodeTree (áreas, subnodos, servicios, estado, versión, dependencias, permisos) | ✅ | NodeTreeTest (9) |
| Inicio por áreas, entrada directa o pantalla de área, fijar subnodos, orden antiguo respetado | ✅ | HomeTilesTest (5) + capturas 60–62 |
| Ajustes › Módulos agrupado por área | ✅ | Captura 63 |
| Diagnóstico por árbol (estado, versión, errores, permisos que faltan) | ✅ | Captura 64 |
| NODE_TREE.md, MODULES, ARCHITECTURE, ROADMAP con toda la ampliación | ✅ | |
| Prueba en el Redmi (Android 16, 3,6 GB de RAM) como app aparte `com.allthis.app.debug` | 🟡 | Arranca; Inicio por áreas, pantalla de Agenda y de Mi garaje, Cuentas atrás y Gasolineras (precios oficiales reales, orden y colores) funcionan. La pantalla de IA detecta la RAM y recomienda el modelo ligero; **el modelo no se ha descargado todavía**. La app normal (0.6.0) no se ha actualizado: falta el secreto de la clave de pruebas |
| «Inicio» volvía a la pantalla abierta desde un área (Agenda → Cuentas atrás → Inicio mostraba Cuentas atrás) | ✅ | Visto en el Redmi; corregido y comprobado en el Redmi; prueba `homeTabReturnsHomeAfterOpeningFromArea` |
| Ampliación integral A1–A11 | 🟡 | A1 hecha (0.8.0, abajo). A2 en parte (0.9.0, abajo). A3 en parte (0.9.1, abajo). A4–A11 pendientes; ver ROADMAP.md. La sección 32 del prompt llegó cortada |

## Ampliación A1 (0.8.0-a1)
| Área | Estado | Notas |
|---|---|---|
| Base de datos v7 (migración 6→7 no destructiva), copias y buscador | ✅ | MigrationTest v6→v7 y v1→v7 en verde en la CI de Linux (dac7b78); Phase7DataTest (buscador). En Windows MigrationTest falla siempre por la ruta (fallo conocido del entorno) |
| Lógica pura: periodos, «última vez», gestiones, horas de descanso, insistencia con límite, días de rutinas | ✅ | PlannerTest (7) |
| «¿Cuándo fue la última vez?»: historial, periodo, «ya toca», aviso y «Hecho» en el aviso | ✅ | Phase7DataTest + captura 66 |
| Gestiones: estados, plazos, avisos (plazo, próxima acción, sin respuesta), historial | ✅ | Phase7DataTest + captura 65 |
| Rutinas: plantillas, pasos del día, siguiente aviso, «Hecho» en el aviso, pausa | ✅ | Phase7DataTest + captura 67 |
| Recordatorios que insisten (repetición con límite, horas de descanso, «Dejar de insistir») | 🟡 | Lógica y datos probados (PlannerTest, Phase7DataTest); alarma `FIRE_NAG` y notificación **sin probar en el Redmi** |
| Resumen diario de mañana y de noche (vista previa, apartados, sin módulos ocultos) | 🟡 | Phase7DataTest + captura 68; notificación diaria **sin probar en el Redmi** |
| Modo sencillo en Inicio | ✅ | NodeTreeTest (3 nuevas) + captura 69 |
| Ejemplos de A1 marcados, sin avisos y eliminables | ✅ | Phase7DataTest |
| «Hecho» desde la notificación de un recordatorio en el Redmi | ⏳ | El aviso pospuesto volvió a sonar a las 00:28, pero el móvil estaba bloqueado: en la pantalla de bloqueo AllThis oculta el contenido y los botones. Falta pulsarlo con el móvil desbloqueado |

## Ampliación A2 (0.9.0-a2)
| Área | Estado | Notas |
|---|---|---|
| Base de datos v8 (migración 7→8 no destructiva) y copias | ✅ | **En el Redmi** (5-dic): la app de prueba pasó de v6 (0.7.1) a v8 conservando sus 7 tareas; integrity_check ok. El SQL de la migración coincide con el esquema exportado por Room (comprobado por script). MigrationTest v7→v8 y v1→v8 escritas; pasan en la CI de Linux (run 47458747995, commit 96f721e); en Windows no se pueden ejecutar (fallo conocido de androidx.sqlite) |
| Generar y leer de vuelta códigos QR (texto, web, Wi-Fi, contacto, correo, teléfono, SMS, evento) | ✅ | QrCodesTest (10): lo generado lo vuelve a leer el lector de ZXing, con acentos y eñes |
| Historial y favoritos de QR (sin duplicados, ajuste para no guardar, vaciar conserva favoritos, sin contenido en los registros) | ✅ | A2DataTest + captura 70 |
| Pantalla del lector: escanear con la cámara real | ⏳ | Usa el mismo escáner de Play Services que Documentos (ya probado en el Redmi en versiones anteriores); **la pantalla nueva no se ha probado en el móvil** |
| Generador de QR (pantalla, compartir imagen) | ✅ | Captura 71 revisada. **En el Redmi** (5-dic): QR de example.org al momento; «Compartir imagen» abre el menú de Android con un PNG válido de 528×528 (cerrado sin enviar) |
| Calculadora, porcentajes, IVA, repartir y unidades | ✅ | CalculatorsTest (8) + capturas 72–74. **Probado en el Redmi** (5-dic): 12×(3+4) = 84 |
| Temporizadores y pomodoro (estado, aviso como tarea con dueño, pausar, +1 min, «Hecho» desde el aviso) | ✅ | TimersTest + A2DataTest + captura 75. **En el Redmi** (5-dic), con alarmas exactas y la app en segundo plano: la alarma saltó a su hora (11:10:18), con notificación «Temporizador: Prueba», importancia alta y solo «Hecho». «Hecho» en la app reinicia el temporizador, quita el aviso y no deja tareas sueltas. Con 0.9.1 no se oyó (canal de recordatorios); **con 0.9.3 (canal de alarmas) el propietario confirma que suena** (5-dic) |
| Leer un código desde una foto (0.9.2) | ✅ | QrImageReaderTest (5): QR dentro de una foto mayor, Wi-Fi con acentos, invertido, EAN-13 y sin código. Captura 70. **Sin probar en el Redmi** |
| Monedas (BCE) y PDF e imágenes | 🟡 | 0.9.14: CurrencyTest (5), PageRangesTest (3), PdfOpsTest (6: unir, sacar páginas, PDF no válido, quitar GPS de un JPEG), capturas 76 y 77. En el Redmi (6-dic) Monedas descarga los tipos reales del BCE del 4-dic (1 EUR = 1,08 USD). **Unir, sacar, comprimir y quitar ubicación sin probar en el Redmi** (necesitan archivos del propietario); comprimir no tiene prueba automática (PdfRenderer no funciona en Robolectric). Grabadora y traductor siguen pendientes |

## Ampliación A3 (0.9.1-a3)
| Área | Estado | Notas |
|---|---|---|
| Etapas de aviso de ITV (6m, 3m, 2m, 1m, 15d, 7d, 2d, 1d, mismo día) y de seguro (desde 1 mes) | ✅ | ExpiryTest (4) |
| Un solo recordatorio por vehículo que avanza de etapa con «Hecho», se recalcula al cambiar la fecha y no suena si ya no quedan etapas | ✅ | A3DataTest (6) + Phase5DataTest (8) |
| Etapas pasadas sin atender avanzan en el mantenimiento periódico | ✅ | A3DataTest (refreshStages) |
| Mantenimiento por km: el aviso se adelanta a menos de 500 km, una sola vez y solo el último de cada tipo | ✅ | A3DataTest (2 nuevas) |
| Etapas en el Redmi | ✅ | 5-dic, «Coche de prueba» (ITV 1-6-2027, seguro 3-1-2027): recordatorios «La ITV … vence en 3 meses» (1-3-2027 10:00) y «El seguro … vence en 15 días» (19-12-2026 10:00), con alarma exacta programada. El sonido de una etapa no se puede forzar hoy (salen a las 10:00) |
| Aparcamiento por Bluetooth, coste por km, documentación con OCR, trayectos | ⏳ | Pendientes (ROADMAP.md) |

| Temas de toda la app (propuestas del 5-dic) | ✅ | 0.9.13: Salvia, Terracota, Esmeralda, Amatista, Azul y Neón (+ Clásico), 4 tonos cada uno, cápsula de líquido animada, nombre y foto, voz, QR, pestañas Módulos/Notas/Tareas/Estadísticas. ThemesScreenshotTest (12 pruebas, 37 capturas en app/screenshots/themes). Aprobado por el diseñador jefe en 3 rondas. Sustituye a la vista previa de 0.9.10–0.9.12 |
| Buscador: voz y QR con cualquier tema; días de la cápsula | ✅ | 0.9.14: probado en el Redmi el 6-dic (Inicio y Estadísticas dicen «50 días»; botones «Buscar por voz» y «Leer un código QR» en Buscar). El escáner de Google se abre desde Herramientas; leer un código real con la cámara sigue sin probar |
| Widget de escritorio «Hoy» (A10) | 🟡 | 0.9.15: WidgetContentTest (4: días de calendario, horas el mismo día, vencidas y límite de 3, bloqueo oculta títulos). En el Redmi (6-dic) el propietario lo puso en el escritorio: está vinculado y pintado, sin errores en el registro. Aspecto comprobado solo por el propietario (no se hacen capturas del escritorio) |
| Traductor sin conexión (ML Kit) | ✅ | 0.9.15: captura 78. En el Redmi (6-dic): detecta inglés, pide descargar español, lo descarga con Wi-Fi y traduce «Where is the train station?» → «¿Dónde está la estación de tren?». Desde una foto sin probar en el móvil |
| Grabadora, atajos del icono y botón de ajustes rápidos (A10) | 🟡 | 0.9.16: VoiceNotesTest (2). En el Redmi (6-dic): los 4 atajos están registrados, «Traducir» abre el traductor y la grabadora se abre. 0.9.17: el propietario avisó de que las notas no se oían; ahora se reproducen como audio multimedia con foco de audio. Transcripción sin conexión (VoiceTranscriberTest, 3). En el Redmi (6-dic, 0.9.18): la nota suena con USAGE_MEDIA/CONTENT_TYPE_SPEECH por el altavoz, con foco de audio y barra de progreso; aparece «Convertir en texto» (reconocimiento local disponible). **La transcripción la prueba el propietario** (no se transcriben sus notas privadas en las pruebas); el botón de ajustes rápidos sin probar |
| Registros personales (A4/A5): objetos prestados, dónde guardé, plantas, mascotas, regalos, dinero prestado, viajes, diario, objetivos y hábitos | 🟡 | 0.9.18: RecordsTest (core-organize: préstamos, riego, saldos, rachas, objetivos, viajes, «tal día como hoy»), RecordsDataTest (8, base de datos en memoria: avisos, «Hecho» en el aviso, borrado en cascada, buscador, ejemplos), NodeTreeTest y 10 capturas (79–88). Como Finanzas, Familia, Salud y Hogar tienen ahora varios subnodos, Phase4ScreenshotTest y Phase6ScreenshotTest entran por el subnodo y sus capturas se han vuelto a grabar. **Sin probar en el móvil** |
| Ciclo menstrual (Salud) | 🟡 | 0.9.18: CycleTest (previsión, media de ciclos, 28 por defecto, ventana fértil, retrasos) y RecordsDataTest (un día por fecha, aviso genérico, nunca en el buscador), captura 85. **Sin probar en el móvil**. En el Redmi (6-dic): se abre desde Salud, calendario, aviso de que no es anticonceptivo, formulario con «Con/Sin protección»; no se guardó ningún dato de prueba |
| Base de datos v9 (migración 8→9) | 🟡 | 0.9.18: esquema 9.json exportado; MigrationTest tiene los casos 8→9 y 1→9, pero no se puede ejecutar en Windows (androidx.sqlite), igual que los anteriores. Pendiente de ejecutarlo en Linux/CI o comprobarlo al instalar encima en el móvil; además, las 8 sentencias de M8_9 coinciden exactamente con el createSql de 9.json (comparado el 6-dic). En el Redmi (6-dic): actualización 0.9.16→0.9.18 sin errores y con los datos del propietario intactos |
| Despensa, lista de deseos, ficha de emergencia, repartos entre varios e itinerario (A4/A5) | 🟡 | 0.9.19: RecordsExtraTest (11: caducidades, deseos, repartos en céntimos con pagos mínimos, itinerario), RecordsDataTest (15: aviso de caducidad, «Hecho» desde el aviso, emergencia fuera del buscador, borrado en cascada del grupo…), NodeTreeTest y capturas 89–92 (81 y 82 regrabadas). Sin cambio de esquema (v9). En el Redmi (7-dic) abren bien despensa (lista vacía y formulario), lista de deseos (formulario), ficha de emergencia (seis apartados) y «Nuevo reparto»; no se guardó nada. **Itinerario sin probar en el móvil** (está dentro de un viaje y no hay ninguno) |
| Firma visual en PDF (A2) | 🟡 | 0.9.19: PdfSignTest (7: posición y márgenes, hueco para la fecha, recorte con fondo transparente, firma en la página elegida conservando el texto, página girada, errores claros). **Firmar un PDF real sin probar en el Redmi** (necesita un PDF del propietario); en el Redmi (7-dic) la tarjeta «Firmar un PDF» aparece en Herramientas › PDF |
| Recetas y menú semanal, suministros y fichaje y horas (A4/A6) | 🟡 | 0.9.20: RecipesSuppliesClockTest (15, core-organize: nombres normalizados y coincidencias con la despensa, «qué puedo cocinar», lo que falta del menú, lecturas y precios sin redondeos, periodos, media y previsión, contador cambiado, fichajes con pausas, abiertos y de medianoche, semana y jornada, comprobaciones y CSV), RecordsDataTest (21: +6 de menú, lecturas, fichar con el reloj, corrección y jornada, buscador y ejemplos), NodeTreeTest y capturas 93–96. Phase4ScreenshotTest entra en Trabajo por su subnodo. Sin cambio de esquema (v9). **Sin probar en el móvil** (compartir el CSV y copiar al portapapeles sin verificar en dispositivo) |
| CleanDroid (Herramientas, NODE-CLN) | 🟡 | Sin publicar: core-cleandroid (PolicyEngineTest 12 con las pruebas negativas, DuplicatesTest 10 con archivos sintéticos —la del enlace simbólico real se salta en Windows—, SizeFormatTest 3, ReviewAndHistoryTest 4), CleanDroidNodeTest y captura 99. Solo análisis; única acción, la papelera del sistema (Android 11+). **Sin probar en el móvil** (permisos, «Acceso de uso», papelera del sistema, lectura de APK por descriptor y rendimiento con muchas fotos sin verificar en dispositivo) |
| IPTV Analyzer (Herramientas, NODE-IPT) | 🟡 | Sin publicar: core-iptv (38 pruebas con datos sintéticos y servidor local del JDK: parser, OCR, secretos, anti-SSRF, diagnóstico, cancelación), IptvNodeTest y capturas 100–101. **Sin probar en el móvil** (SAF, «Abrir con»/«Compartir», OCR real, comprobar una lista real y exportar a un reproductor). Desde 0.9.22 las URL http se comprueban (tráfico en claro permitido con aprobación de la propietaria) |
| Aparcamiento por Bluetooth y trayectos (Mi garaje, NODE-APC/NODE-TRY) | 🟡 | Sin publicar: DrivesParkingTest (18, core-organize: distancia en línea recta, km y cuentakilómetros, comprobaciones, resumen mensual y costes en BigDecimal, reanudar tras reconexión, parquímetro, coordenadas y CSV), CarLogDataTest (8, core-data: aparcar y recoger, aviso del parquímetro, eventos del coche sin duplicados, reanudación, vehículo único, precio, ejemplos con isDemo), CarBluetoothTest (5, core-location), NodeTreeTest y capturas 97–98 (60–64 regrabadas). Sin cambio de esquema (v9, `life_records`). **Sin probar en el móvil** (receptor Bluetooth, ubicación en segundo plano, aviso discreto, foto, CSV y «Cómo llegar» sin verificar en dispositivo) |
| Device Tools (Herramientas, NODE-DEV) | 🟡 | Sin publicar: core-devicetools (31: CommandBuilderTest 8 con inyección de shell, LanAddressTest 4, ParsersTest 6 con salidas sintéticas, AdbKeysAndDevicesTest 2, MiniJsonTest 1, DebloatTest 10 con un ejecutor ADB falso), DeviceToolsNodeTest y captura 101 (sin equipos). ADB clásico por TCP con dadb 2.0.0 (Apache-2.0); emparejamiento con código de Android 11+, IA y Ollama previstos. **Sin probar con el Ugoos SK1 ni con ningún TV** (autorización, mando, apps, envío, captura, `diskstats`, temperatura y catálogo de optimización sin verificar en un equipo real) |
| File Finder (Herramientas, NODE-FND) | 🟡 | Sin publicar: core-finder (VersionsTest 10, SearchTest 6, GitHubTest 10 con JSON sintético, SafeFilesTest 10, FollowAndStoreTest 7; sin red real), FileFinderNodeTest y captura 102. GitHub (API oficial) y enlaces manuales; Reddit, Telegram y web «No disponible». **Sin probar en el móvil ni contra la API real** (búsqueda y límite de GitHub, DownloadManager, carpeta elegida, verificación de APK por descriptor, avisos periódicos y compartir enlaces sin verificar en dispositivo) |
| CyberLab (Herramientas, NODE-CYB) | 🟡 | Sin publicar: core-cyberlab (41 pruebas sin red externa: IP privadas y subredes, lista de la /24, limitador y cancelación, puertos contra ServerSocket en 127.0.0.1, URL, hashes con vectores conocidos, entropía, tipos por bytes, inventarios, informes), CyberLabNodeTest y captura 103. **Sin probar en el móvil** (lectura de red y SSID, ping del sistema, mDNS con NsdManager, barrido real, puertos de un equipo real, certificado TLS, SAF, PackageManager/APK y compartir informes) |

## App de iPhone (rama ios)

| Parte | Estado | Notas |
|---|---|---|
| AllThis para iPhone 0.6 (`:ios-shared`, `iosApp/`) | 🟡 | Todo lo de la 0.5 más: traer los datos de Android (copia `.allthis` cifrada, sin borrar nada), traductor de Apple, asistente sin IA en la nube, CyberLab, firmar PDF y copia en Google Drive (inactiva hasta tener el ID de cliente OAuth de iOS). 110 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. La IPA se genera en GitHub y se guarda solo en el PC (`ipa/`). Pendiente: descargas verificadas y avisos de versión en File Finder, leer listas IPTV con la cámara. Cámara, micrófono, Face ID, traductor y lugares solo se pueden probar en el iPhone real. Ver docs/IOS.md |
| AllThis para iPhone 0.7 | 🟡 | Paridad por bloques con Android: agenda completa, Calendario de Apple, documentos con OCR y bóveda, finanzas (tique con OCR, suscripciones), trabajo (nómina con OCR), garaje, hogar, enlaces de Atajos (`allthis://capturar`, `allthis://gasto`), herramientas de red, File Finder, CleanThis y Device Tools (ADB por la red local). 274 pruebas en Windows: pasan (dos vueltas seguidas); compila para iPhone y simulador. Matriz de paridad en docs/IOS_PARITY_MATRIX.md y decisiones en docs/IOS_TECH_DECISIONS.md. **Nada probado aún en el iPhone real**; falta el ID de cliente OAuth de iOS para Drive y Gmail |
| iPhone: resumen diario y botones en los avisos | 🟡 | Resumen de la mañana y de la noche con hora y apartados configurables (sin datos de salud), documentos que caducan en el resumen y «Posponer 10 min / 1 h / Hecho» en el aviso de una tarea. 285 pruebas en Windows pasan; compila para iPhone. **Sin probar en el iPhone real** (botones del aviso con la app cerrada) |

| AllThis para iPhone, garaje y bóveda (tras la 0.7) | 🟡 | Resumen mensual de trayectos con coste por km y CSV, gráficas de consumo y gasto, enlace `allthis://aparcar` para Atajos y sacar de la bóveda a Documentos. 289 pruebas en Windows: pasan (una ejecución completa limpia; `DeviceToolsTest.flujoDePantalla` falla a veces por tiempo); compila para iPhone. Sin probar en el iPhone real |
| iPhone: mapa propio con MapKit | 🟡 | `AllThisMap` (`expect`/`actual`: MKMapView en `UIKitView`; doble con lista de pines en el ordenador) en gasolineras (precio y color por tercios), aparcamiento sin recoger («Cómo volver») y lugares (con su radio); tarjeta del pin con «Cómo llegar» a Mapas. 307 pruebas en Windows pasan (7 nuevas en `MapasTest`); compila para iPhone. **Sin probar en el iPhone real** |
| iPhone: capturas inteligentes y bloqueo por sección | 🟡 | Capturas de Fotos (una o varias) leídas con Vision y convertidas en tarea, nota, enlace, gasto o documento solo al confirmar (iOS no deja vigilar el carrete). Proteger secciones con Face ID: no salen en el buscador, el Inicio, el asistente ni el resumen hasta desbloquearlas, y sus avisos no enseñan el contenido. 313 pruebas en Windows pasan; compila para iPhone. **Sin probar en el iPhone real** (selector de varias fotos, OCR y Face ID por sección) |
| iPhone: mapa en la recarga y elegir un punto en el mapa | 🟡 | Recarga eléctrica con «Lista / Mapa»: pines con la potencia y tarjeta con operador, conectores, precio y «Cómo llegar». Mantener pulsado el mapa (`onPick`) sirve para buscar gasolineras o recargas alrededor de ese punto y para crear o mover un lugar con su radio. 315 pruebas en Windows pasan (8 nuevas en `MapaElegirTest`) y compila para iPhone. **Sin probar en el iPhone real** |
| iPhone: filtros y favoritos en la recarga eléctrica | 🟡 | Filtros como en Android: conector según los datos, potencia mínima, solo gratis y ocultar acceso restringido. Se guardan (`chargerFilter`) y valen igual para la lista y el mapa. Favoritos de recarga y gasolineras (`mobilityFavs`): sección arriba con distancia (y precio en gasolineras), sin depender de los filtros. 339 pruebas en Windows pasan (11 nuevas en `RecargaFiltrosTest`) y compila para iPhone. **Sin probar en el iPhone real** |
| iPhone: reglas de repetición completas en el calendario | 🟡 | RRULE completa (BYDAY con posición, BYMONTHDAY, BYMONTH, BYSETPOS, COUNT, UNTIL), EXDATE y RDATE al importar y exportar sin perder nada (TZID en las series con hora). Pantalla de la cita con días de la semana, «el 2.º lunes», fin («nunca», «el día…», «tras N veces») y borrar solo una ocurrencia o toda la serie. Campos nuevos con valor por defecto en `CalendarEntry`: `rule`, `exdates`, `rdates`. 345 pruebas en Windows pasan (17 nuevas) y compila para iPhone. **Sin probar en el iPhone real** |
| iPhone: IA local en el Asistente (MLX) | 🟡 | «IA en el iPhone»: Qwen3 0,6B 4 bits de mlx-community (346,9 MB, Apache 2.0) con MLX Swift (mlx-swift-lm 3.33.0). Descarga solo a petición, con tamaño, confirmación, progreso (MB, %, velocidad), SHA-256 fijado por archivo, reintento por archivo y borrado. Organizar, Preguntar y Mi día con el modelo; la salida solo se muestra y se guarda tras confirmar. Se libera al salir o con aviso de memoria. Lógica en Kotlin probada con un motor falso (LocalAiTest, 13); 369 pruebas en Windows pasan y compila para iPhone. La app pide ahora iOS 17 y la CI usa macos-26. **El Swift (MLX) no se ha compilado (solo en la CI de macOS) ni probado en el iPhone real** |
| iPhone: revisión de las secciones de registros frente a Android | 🟡 | Campo a campo (docs/IOS_RECORDS_REVIEW.md): tomas de medicación con aviso, rutinas con días y hora, gestiones con prioridad y «sin respuesta», «última vez» con «toca pronto», cumpleaños que ahora sí avisan, ciclo con días fértiles estimados y aviso opcional, ficha de emergencia en orden con «Llamar». Salud, ciclo, ficha, aparcamiento y trayectos fuera del buscador y del Asistente; «Mi día» sin citas médicas. Campos nuevos con valor por defecto: `cycleReminder`, `cycleReminderSay`. 386 pruebas en Windows pasan (17 nuevas en `RegistrosRevisionTest`) y compila para iPhone. **Sin probar en el iPhone real** (avisos nuevos y `tel:` en LiveContainer) |
| iPhone: registros, lo que quedaba de la revisión | 🟡 | Equipaje con casillas e itinerario por día y hora (aviso opcional por parada), citas médicas con hora y antelación, pasos sueltos e insistencia en rutinas, varias citas por mascota, marca/modelo/serie/tienda en el inventario, «contador cambiado», «última vez» en semanas/meses/años y ciclo por días (síntomas y ánimo). Sin campos nuevos en `AppData`. 406 pruebas en Windows pasan (20 nuevas) y compila para iPhone. **Sin probar en el iPhone real** (avisos nuevos y casillas) |
| iPhone: registros, tercera vuelta de la revisión | 🟡 | Inventario con categoría, fecha de compra, garantía en meses (aviso 30 días antes) y plantillas de mantenimiento en meses; calendario del mes en el ciclo (regla anotada y prevista, días fértiles estimados) con relaciones y protección por día (fuera del buscador y de los resúmenes); «Gas (kWh)» y mes de 365/12 días; despensa «Gastado» o «Tirado»; historial con fecha de las gestiones (con «Creada» y cambios de estado automáticos, y lo importado pasado de la nota); antelación libre de los avisos de citas e itinerario; todo importado de Android. 421 pruebas en Windows pasan (15 nuevas: `RegistrosTerceraTest` y `AndroidImportTest.inventarioGestionesDespensaGasAvisosYCicloDeAndroid`) y compila para iPhone. **Sin probar en el iPhone real** (avisos de garantía y antelaciones libres, calendario del ciclo con el dedo) |
| iPhone: registros, cuarta vuelta de la revisión | 🟡 | Varios mantenimientos por objeto del inventario (plantilla, «cada» en días o meses, última vez, aviso, «Hecho hoy»), migrando al leer el mantenimiento único sin borrar nada; previsión del ciclo con los días con sangrado de «Días» (como `CycleMath.periods`); días anteriores de las rutinas con sus pasos; «Presentada o esperando desde» automática en las gestiones; importados de Android todos los mantenimientos (con días hechos) y los días a medias de las rutinas. 434 pruebas en Windows pasan (13 nuevas: `RegistrosCuartaTest` y `AndroidImportTest.pasosAMediasYMantenimientosHechosDeAndroid`) y compila para iPhone. **Sin probar en el iPhone real** (avisos de los mantenimientos, tarjetas con el dedo) |
| iPhone: Device Tools con «Depuración inalámbrica» (Android 11+) | 🟡 | Emparejamiento con el código de 6 cifras (TLS 1.3, material exportado «adb-label», SPAKE2 de BoringSSL en Kotlin puro, AES-128-GCM y PeerInfo) y conexión cifrada tras STLS con un certificado autofirmado de la clave del Llavero; Network.framework con relevo local porque no hace STARTTLS. Búsqueda Bonjour de `_adb-tls-pairing._tcp` y `_adb-tls-connect._tcp`. Vectores de una referencia validada con BoringSSL e interoperabilidad comprobada con `adb pair` real en el PC. 447 pruebas en Windows pasan (13 nuevas en `AdbPairingTest`) y compila para iPhone. El relevo local acepta una sola conexión de 127.0.0.1 y comprueba que es la del NWConnection propio. Falta probarlo con el iPhone y un TV Android 11+. |
| iPhone: garaje, «Solo mis favoritas» y orden por precio en la recarga | 🟡 | Gasolineras con «Solo mis favoritas» (recordado, sin necesidad de ubicación); recarga con radio guardado, orden por precio por kWh y precio leído como en Android. 450 pruebas en Windows pasan (3 nuevas en `RecargaFiltrosTest`) y compila para iPhone. **Sin probar en el iPhone real** |
| iPhone: accesos rápidos (icono y enlaces) | 🟡 | «Añadir», «Buscar», «Leer QR» y «Traducir» en el icono, como en Android, y enlaces `allthis://nuevo`, `buscar`, `qr`, `traducir` y `abrir?seccion=` para Atajos (también dentro de LiveContainer). Las secciones protegidas siguen pidiendo Face ID. El widget no se porta (LiveContainer no ejecuta extensiones). 463 pruebas en Windows pasan (5 nuevas en `AccesosRapidosTest`) y compila para iPhone; el Swift del icono solo se compila en la CI. **Sin probar en el iPhone real** |
| iPhone: trayectos detectados con Movimiento | 🟡 | Alternativa al inicio y fin por Bluetooth de Android: interruptor «Detectar trayectos con Movimiento» (apagado por defecto, pide permiso), tramos en coche de los últimos 7 días de Core Motion al abrir «Resumen de trayectos» (paradas cortas unidas, cortos y dudosos fuera, sin repetir los guardados ni los descartados), «Guardar» con horas y vehículo por defecto (km a mano) y «No era yo». 458 pruebas en Windows pasan (8 nuevas en `MotionTripsTest`) y compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: ajustes de Android revisados campo a campo | 🟡 | Perfil (nombre del saludo y foto sin ubicación), tono de cada tema, animaciones, burbujas, háptica, segundos en las cuentas atrás, duración de «Posponer» (también en el botón del aviso), Personalizar inicio (tarjetas ordenables y ocultables, orden de accesos, chincheta, modo sencillo), Módulos, «Volver a bloquear tras», «Ocultar en el selector de apps», historial de QR leídos, datos de ejemplo (`isDemo`), Diagnóstico sin textos y botón a Ajustes del iPhone. La copia de Android trae también sus ajustes (solo los que en el iPhone siguen de fábrica). Límites documentados en docs/IOS_PARITY_MATRIX.md (Ajustes). 482 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: agenda revisada función a función | 🟡 | Calendario con «Hoy», día por horas, agenda de 90 días y puntos de color; tareas-recordatorio con aviso por lugar y «Dejar de insistir»; cuentas atrás con pestañas, categoría, foto, «Avisos activos», hora fija y «Urgente» por aviso, fase e historial de ciclos; notas con favoritas, color, carpeta, etiquetas y filtros; etiquetas en el diario; la copia de Android ya no pierde esos campos. Límites (alarmas, widget, sonido por aviso) en docs/IOS_AGENDA_REVIEW.md. 497 pruebas en Windows pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: Herramientas revisadas función a función | 🟡 | QR con historial filtrable, favoritos, nombre y vaciado; calculadora científica, IVA y reparto al céntimo, unidades y monedas sin conexión como Android; temporizadores editables y pomodoro; IPTV con lector, exportación, credenciales, orden, filtros y comprobación como Android; versiones de File Finder; 33 puertos de CyberLab; tamaños, historial y duplicados de CleanThis; hora de las tareas del Asistente. La copia de Android ya no pierde el nombre de los QR ni los pomodoros. Detalle y límites en docs/IOS_TOOLS_REVIEW.md. 535 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: Herramientas, pendientes de la revisión | 🟡 | Device Tools con pestaña «Monitor» (CPU, RAM, /data, temperatura y batería; a mano o cada 5 s solo con la pestaña abierta); PDF: reordenar y quitar antes de unir, comprimir con tres calidades sin guardar si no pesa menos, y ubicación quitada de hasta 30 fotos a la vez; CyberLab: diagnóstico de conexión red → DNS → HTTPS con tiempos, SHA-1 y MD5 con aviso, huellas por bloques con progreso, 200 informes y exportar en Markdown; IPTV: historial de 10 comprobaciones por canal y enlaces del OCR corregidos («hxxp», «h**p»…); Asistente: pruebas de que sin datos no se llama al modelo y de que lo protegido no le llega (corregido «Mi día» sin datos). Detalle en docs/IOS_TOOLS_REVIEW.md. 572 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: Finanzas y Trabajo revisados función a función | 🟡 | Devoluciones, estados, «No cuentan» (duplicados, anulados, transferencias), categorías propias, estadísticas y resumen como `FinanceStats`, presupuesto global y umbrales, suscripciones (anual, pagado desde el alta, prueba, aviso 2 días antes), préstamos con todos los eventos y simulación como `LoanMath`, cesta más económica; turnos tipo, horas extra (cobro o descanso, liquidadas), ausencias con motivo, justificante y protegidas, pagas extra y desglose de la nómina. La copia de Android ya no pierde nada de esto. Detalle en docs/IOS_FINANCE_REVIEW.md. 499 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: Documentos y archivos revisados función a función | 🟡 | Documentos enlace, «Sin aviso», las 16 categorías de Android, filtros con recuento y «Copiar texto» del OCR; la bóveda guarda cifrados todos los datos del documento, con caducidad y aviso neutro; bandeja con «Separar en asuntos», «Archivar», enlace a Documentos y «Archivos recibidos»; grabadora con copiar, compartir y volver a transcribir; buscador con historial y aviso de secciones protegidas. La copia de Android trae documentos, enlaces y toda la bandeja, y su bóveda solo se guarda cifrada. Detalle y límites (Share Extension, búsqueda por voz) en docs/IOS_DOCUMENTS_REVIEW.md. 531 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: Garaje, movilidad y lugares revisados función a función | 🟡 | Ficha con tipo, matriculación, carburante, consumos, depósito y batería; ITV estimada como `ItvRules` e «ITV pasada hoy»; repostajes y recargas aparte en enchufables, gasto medio mensual y otros gastos; gasolineras con orden equilibrado, abiertas, marca y «Desde casa»; calculadora de depósito, desvío y recarga como `TripMath`; parquímetro con aviso como `ParkingMeter`; trayectos con cuentakilómetros, minutos y CSV detallado de Android; tipo de lugar. La copia de Android ya no pierde nada de esto y arregla, sin borrar, los trayectos y aparcamientos mal importados antes. Detalle y límites (Bluetooth, aviso por km, 20 geovallas) en docs/IOS_GARAGE_REVIEW.md. 568 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: Compras, pedidos y garantías revisados función a función | 🟡 | Lista con varios productos a la vez y cantidad en el texto sin duplicar, «Quizá necesites» por frecuencia, coste estimado con tus precios y tienda más barata, «Marcar desde mi último tique», cambiar la cantidad y compartir la lista; pedidos con los siete estados, transportista, seguimiento, fechas, días para devolver y meses de garantía calculados desde la entrega, «Recibido hoy», aviso 3 días antes, garantías de pedidos e inventario y gasto a Finanzas que enlaza el del banco sin duplicar. La copia de Android ya no pierde los pedidos cancelados ni lo comprado retirado de la lista, y completa sin borrar los pedidos importados antes. Detalle y límites (aviso al salir de casa sin enfriamiento ni silencio) en docs/IOS_SHOPPING_REVIEW.md. 603 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: Inicio y navegación revisados función a función | 🟡 | Campana «Necesita tu atención», saludo con nombre de pila y resumen del día, bienvenida con ejemplos (`isDemo`), «Contenido protegido oculto» con Face ID, «Hoy» como Android (más lo sin fecha), destacadas con cápsula, «Gastado este mes» con presupuesto y por revisar, nombres cortos de accesos; barra inferior de cada tema con «¿Qué quieres añadir?», «Módulos» y «Estadísticas». Nada protegido, de la bóveda ni de salud en las tarjetas. Detalle y límites (barra solo en el Inicio, dictado del teclado) en docs/IOS_HOME_REVIEW.md. 612 pruebas en Windows (`:ios-shared:desktopTest`): pasan (`DeviceToolsTest.flujoDePantalla` repetida sola por tiempo); compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone: Copias de seguridad, Google Drive y seguridad revisados función a función | 🟡 | «Exportar copia cifrada» completa (datos y archivos) con el formato `ALLTHIS1` de Android (PBKDF2-SHA256 600 000 + AES-256-GCM, índice SHA-256 comprobado antes de restaurar), contraseña con las reglas de Android y repetida; JSON sin cifrar solo tras aviso; Face ID para exportar con secciones protegidas. Restaurar ya no pierde ningún campo de `AppData` ni los archivos, nunca borra, acepta las copias antiguas y se puede deshacer. Drive sube la copia completa (sigue inactivo sin el ID de cliente OAuth de iOS). Recordatorio de copia en el Inicio y por notificación (iOS no deja copias automáticas con la app cerrada). Detalle en docs/IOS_BACKUP_REVIEW.md. 641 pruebas en Windows (`:ios-shared:desktopTest`): pasan; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| AllThis para iPhone 0.9 (IPA) | 🟡 | IPA sin firmar generada por la CI (`ipa/0.9/AllThis-ios.ipa`, 30,8 MB, SHA-256 fb57bfd4ee76188d5478641a19a56a03fb753b9fddee8108e24ff34a78f267f7, versión 0.9.0, `com.allthis.ios`), con las revisiones de Agenda, Finanzas, Trabajo, Documentos, Herramientas y Garaje (587 pruebas en Windows). Compras, Inicio y Copias van en la 0.10. **Sin probar en el iPhone real** |
| AllThis para iPhone 0.10 (IPA) | 🟡 | IPA sin firmar generada por la CI (`ipa/0.10/AllThis-ios.ipa`, 31,2 MB, SHA-256 bca901a69c40c4e2b087767a56ce41afee14bc5bc86189eb3f32a3f9d8445af6, versión 0.10.0, `com.allthis.ios`, commit 1d262df): añade las revisiones de Compras, Inicio y Copias de seguridad (641 pruebas en Windows). La prueba del simulador se ajustó a la copia cifrada. **Sin probar en el iPhone real** |
| AllThis para iPhone 0.11 (IPA) | 🟡 | IPA sin firmar generada por la CI (`ipa/0.11/AllThis-ios.ipa`, 31,4 MB, SHA-256 87e4331c04e6c9764f7ca5f2f1ed82743371936db799feccc6fcdf1a896b8705, versión 0.11.0, `com.allthis.ios`, commit 6e4c9aa): archivar vehículos, suscripciones en pausa, «Quizá quisiste decir», transferencias, gasto por día, foto y dirección del aparcamiento, IA solo con Wi-Fi, CyberLab, próximos eventos, recordatorios, caché de precios, conectores, justificantes, favoritos y duplicados uno a uno (689 pruebas). La CI la compiló; el simulador falló por un fallo de la prueba (el teclado tapaba el segundo campo de la contraseña), no de la app. **Sin probar en el iPhone real** |
| AllThis para iPhone 0.12 (IPA) | 🟡 | IPA sin firmar generada por la CI (`ipa/0.12/AllThis-ios.ipa`, 31,6 MB, SHA-256 e892faa8a1e00a33a93de6172451ed8c5995a5b97a9526ae606a50db7138ef6f, versión 0.12.0, `com.allthis.ios`, commit 095b657): File Finder por archivos, duplicados con límites, progreso y volumen de las notas de voz, palabras clave del asistente (702 pruebas). CI completa en verde (IPA y simulador). **Sin probar en el iPhone real** |
| iPhone 0.11 (sin publicar): archivar vehículos, suscripciones en pausa y «Quizá quisiste decir» | 🟡 | Archivar y desarchivar vehículos con sección «Archivados» sin avisos, y los archivados de Android traídos marcados; suscripciones «En pausa» que no suman, no avisan ni apuntan el cobro, conservadas al importar; «Quizá quisiste decir: X» en el buscador. Campos en `extra` (copias antiguas intactas). `HuecosParidadTest` (10 pruebas); 651 en Windows; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone 0.11 (sin publicar): transferencias propias, gasto por día, foto del aparcamiento, IA solo con Wi-Fi y CyberLab | 🟡 | Transferencias propias a mano (van a «No cuentan»); gráfico «Gasto por día» (`FinMath.daily`); foto del aparcamiento con el selector de fotos de iOS (sin cámara propia), incluida en la copia; «Descargar solo con Wi-Fi» de la IA con `NWPathMonitor` y sesión sin datos móviles (`AppData.aiWifiOnly`, por defecto sí); CyberLab con avisos de autofirmado, firma débil y RSA corto, puertos cerrados y sin respuesta, banners y aviso de fuera de la subred. `ParidadNueveDicTest` (19 pruebas); 670 en Windows; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone 0.11 (sin publicar): «Próximos eventos», recordatorios del Inicio, caché de precios, conectores, dirección del aparcamiento, justificante enlazado, archivos favoritos y duplicados uno a uno | 🟡 | Inicio con la lista de las 4 próximas cuentas atrás y detalle al tocar, recordatorios con campana aparte en «Hoy»; número de conectores por tipo; precios de gasolineras en disco 30 min con la última descarga sin conexión (`FuelCache`); dirección del aparcamiento con `CLGeocoder` (en `extra`); justificante de una ausencia enlazado a un documento existente; archivos favoritos en File Finder (`AppData.finderFileFavs`); revisión de duplicados uno a uno con deshacer (`DupeReview`). `Paridad9DicTest` y `Herramientas9DicTest` (19 pruebas); 689 en Windows; compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone 0.12 (sin publicar): buscar archivos en File Finder, duplicados con límites, progreso y volumen en la grabadora y palabras clave del Asistente | 🟡 | File Finder busca archivos dentro de las publicaciones de GitHub con coincidencia «Todas las palabras», «Exacta» y «Aproximada», filtros (tipo, fecha de publicación, versión, prereleases), orden, «Cargar más», variantes juntas y búsquedas guardadas (`finderSaved`, en la copia); CleanThis busca duplicados desde 64 KB, con tope de 4000 archivos y 8 GB, ilegibles contados y progreso cancelable (MutableStateFlow); la grabadora enseña la barra de progreso y avisa con el volumen a cero o muy bajo; «Preguntar» usa la pregunta entera y sus palabras clave como Android (prueba de Android portada). Comisión de apertura y moneda de los movimientos: Android solo las guarda, igual que el iPhone (sin cambios). 702 pruebas en Windows (13 nuevas en `HuecosFinalesTest`) y compila para iPhone y simulador. Sin «Enlaces manuales» en File Finder (sin extensión de compartir en LiveContainer). **Sin probar en el iPhone real** (volumen y progreso con `AVAudioSession`/`AVAudioPlayer`, búsqueda real en GitHub) |
| iPhone 0.13 (sin publicar): plan de paridad total en modo doble (10-dic) | 🟡 | AllThis detecta si va dentro de LiveContainer o instalada directamente con SideStore y enciende lo que funciona en cada caso, explicando lo demás. Base común (enlace de lanzamiento de LiveContainer, buzones de Recordatorios, registro técnico, Llavero), gastos automáticos al pagar con Atajos (Wallet, Transacción, Kutxabank; acción propia solo instalada directamente), avisos fiables (cupo de 64, repetitivos, «Dejar de insistir») y alarmas AlarmKit (solo instalada directamente), Familia con cumpleaños enlazados, aparcar y trayectos automáticos por buzón o acción, copia automática al abrir y por bloques, «Recibido», importar audio, barra de pestañas en todas las pestañas, accesos para Atajos, centro de permisos, pantalla privada, widget con Scriptable, tareas en segundo plano (solo instalada directamente), descargas en segundo plano, Qwen3 1,7B, «Limpiar Fotos», búsqueda por voz, catalán y gallego en línea y CyberLab con inventario de la Wi-Fi. Incluye las funciones nuevas del 9-dic (calendario «AllThis», repaso semanal, «¿Llego a fin de mes?», multas, DNI, papelera con deshacer, precio de la luz…) y el Centro de automatizaciones del 10-dic (catálogo de 71 atajos y 10 recetas con fuente, periodo y fecha en cada cifra, RoutineHub y foro de Automators con caché y límites, ficha, instalación que confirma Atajos, «Ya lo tengo», favoritos con avisos, buscador en español, bloqueo de excluidos y 13 acciones propias: enlaces `allthis://accion` en LiveContainer y App Intents solo instalada directamente; docs/IOS_CENTRO_AUTOMATIZACIONES.md). 1419 pruebas en Windows (`:ios-shared:desktopTest`, 105 clases, 0 fallos, 10-dic; arreglado el cierre al abrir que detectó el simulador) y compila para iPhone y simulador; el Swift (App Intents, AlarmKit, segundo plano, acciones del Centro) y los cambios de `project.yml` solo se compilan en la CI. Antes de vender: permiso escrito de RoutineHub, ShareShortcuts y Shortcuts Gallery. Parcial: lugares con la app cerrada, «Desde Contactos», acción del coche, Drive (sin ID de cliente OAuth), traductor ca/gl sin conexión y Wake-on-LAN por difusión. Lista de pruebas en docs/IOS_PROBAR_EN_EL_IPHONE.md. **Sin probar en el iPhone real** |
| iPhone 0.14 (sin publicar): arreglos de seguridad y textos veraces | 🟡 | Face ID siempre al pasar a primer plano tras un arranque en segundo plano (`AppLockGate`, lógica pura con pruebas); «Gastos desde avisos del banco» lleva a la captura automática; «Previsto» en lugar de «En Android»; «Añadir el atajo» abre el enlace de iCloud directamente (pegado o del dueño, hoy vacío), prepara antes el buzón y enseña los pasos de iOS 27; receta a mano plegada con el título `AT|gasto|…`; idioma español en el Info.plist; versión 0.14.0 (14). 1436 pruebas en Windows (17 nuevas en `Arreglos014Test`, 0 fallos) y compila para iPhone y simulador. **Sin probar en el iPhone real** (Face ID tras Wallet o Atajos en modo B, idioma de los textos de iOS, abrir el enlace de iCloud desde LiveContainer) |
| iPhone 0.14: correcciones de la revisión | 🟡 | Avisos de Wallet y Kutxabank en un atajo aparte, no dentro del de Apple Pay; atajo de respaldo con su nombre real y sin los pasos de iOS 27; el historial de notificaciones no promete leer las de otras apps (`OwnNodes.plannedOf`, `iosLimits`); fuera las comparaciones con Android; escáner y CleanThis con las funciones del iPhone; tarjeta de Finanzas en condicional; recetas del coche y NFC con la ruta de iOS 27; botones del enlace en columna. 1442 pruebas en Windows (107 clases, 0 fallos; 6 nuevas en `Revision014Test`) y compila para iPhone y simulador. **Pendiente:** el apartado sigue llamándose «CleanDroid» en las listas (la pantalla ya es «CleanThis»). **Sin probar en el iPhone real** |
| iPhone 0.13 (sin publicar): ronda de mejoras por zonas | 🟡 | Seis zonas (agenda, finanzas y trabajo, documentos y asistente, garaje y compras, herramientas, inicio y ajustes) revisadas contra Android, con revisión escéptica y corrección de los fallos de gravedad media: grabación que se para al salir, tareas repetidas que no se duplican, números con punto en el garaje, categorías que no se pierden al restaurar, salir de un documento sin perder cambios, IPTV con permiso y sin cierres, avisos que se reprograman al volver el permiso, confirmaciones antes de borrar y VoiceOver. 815 pruebas en Windows (`DeviceToolsTest.flujoDePantalla` falla por tiempo con la suite completa y pasa sola) y compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone 0.14 (sin publicar): cápsula grande solo para lo más importante (10-dic) | 🟡 | La cápsula grande del Inicio enseña la cuenta atrás o la tarea destacada más próxima («Lo más importante», con los días que faltan) y, si no hay ninguna, sigue con las tareas de hoy. «Próximos eventos» no la repite y sus cápsulas son el doble de gordas con la misma longitud. Interruptor «Lo más importante» en el editor de tareas (`TaskItem.pinned`, false en las copias viejas) y en el de cuentas atrás. «Ver todos» añade «Tareas con fecha», cada una con su cápsula. Tras la revisión: las tareas que se repiten miden el ciclo actual, a igual fecha gana la hora más temprana y las cápsulas gruesas tienen dibujo propio (`HomeCapsule`, relleno proporcional y pista oscura en Amatista y Neón). 1439 pruebas en Windows (20 en `CapsulaImportanteTest`), 0 fallos. Compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone 0.14 (sin publicar): datos a salvo (hoja de ruta 0.14, puntos 4, 5 y 6) | 🟡 | Fallos al programar avisos apuntados y enseñados en Ajustes › Avisos (cuándo y tipo, sin datos); versión de los datos comprobada antes de abrir (no se guarda encima de datos de una versión más nueva); copia diaria del último archivo bueno (3 huecos, en pausa si hay datos ilegibles); «Recuperar datos» en Diagnóstico › Tus datos (sin borrar nada, se puede deshacer); protección de archivos comprobada en los atributos; «Exportar sin cifrar» no cuenta como copia y no deja el archivo en tmp. 1441 pruebas en Windows (22 nuevas: 17 en `DatosSegurosTest` y 5 en `AvisosFallosTest`; `ToolsParityTest` ajustada a las copias diarias protegidas) y compila para iPhone y simulador. **Sin probar en el iPhone real** (protección real, hoja de compartir, IPA vieja encima; pasos en docs/IOS_PROBAR_EN_EL_IPHONE.md). |
| iPhone 0.14 (sin publicar): Previsión de fin de mes (hoja de ruta 0.16, puntos 3 y 4) | 🟡 | «Previsiblemente acabarás el mes con unos X €» con horquilla y antigüedad del saldo; sin saldo, ingresos menos gastos previstos; saldo final del extracto CSV o Excel propuesto (solo con confirmación; en Norma 43, el del registro 33 si trae una sola cuenta); nómina adelantada si cae en fin de semana o festivo nacional (no autonómico: no hay calendario); la acción «saldo» lo dice. 1432 pruebas en Windows (13 nuevas en `PrevisionFinDeMesTest`; tras la revisión, la pantalla de importar dice si el saldo se propondrá o por qué no y «Usar este saldo» deja vacío el campo «Saldo de hoy»). **Sin probar en el iPhone real** |
| iPhone 0.14 (sin publicar): finanzas avanzadas (hoja de ruta 0.18, puntos 5–7) | 🟡 | «Importar extracto» lee también Excel (.xlsx, .xls BIFF8, «.xls» HTML y XML 2003) y Norma 43 (registros 11/22/23/33/88, con aviso si los totales no cuadran), con la misma revisión y deduplicación que el CSV. «Huchas y recibos anuales»: detecta IBI, seguros, ITV… y propone «aparta X €/mes» (solo apuntes, sin mover dinero). «A medias y Bizum»: propone marcar como devuelto cuando llega el Bizum de esa persona; nunca lo hace solo. 20 pruebas nuevas en `FinanzasAvanzadasTest` con datos inventados; Tras la revisión (11-dic: seguro del coche sin duplicar, fichas «rec:» exactas, Bizum sin nombre ambiguo, tope de lo que te deben) son 23 en `FinanzasAvanzadasTest` y 1442 en Windows, todas pasan (`:ios-shared:desktopTest` por grupos de clases porque la máquina se quedaba sin memoria virtual con el disco C: lleno; `HuecosFinalesTest` también pasa), y compila para iPhone y simulador. **Sin probar con extractos reales ni en el iPhone** |
| iPhone 0.14 (sin publicar): resumen diario con recibos, Calendario del iPhone, ITV y seguros y «Posibles problemas» (hoja de ruta 0.16, puntos 5 y 6) | 🟡 | Apartados nuevos `Charges`, `IPhoneCalendar`, `CarInsurance` y `Problems` (data/SummaryMore.kt), orden por importancia (`SummaryLevel`) en la pantalla y en el aviso, y sin importes ni comercios en el aviso si Finanzas está protegida (ni en la pantalla mientras está cerrada: la revisión del 11-dic vio que la vista previa enseñaba el saldo previsto). «Posibles problemas» usa la previsión, el estado de la copia automática, el registro técnico y el cupo de avisos (aún no hay motor de autodiagnóstico). 1432 pruebas en Windows (`:ios-shared:desktopTest`, 106 clases, 0 fallos, 11-dic; 13 nuevas en `ResumenDiarioMejorasTest`) y compila para iPhone y simulador. **Sin probar en el iPhone real**: lectura de EventKit al preparar los avisos (también en segundo plano) y el aviso diario en sí (punto 7 de la 0.16) |
| iPhone 0.14 (sin publicar): nóminas desde el correo (parte sin contraseñas) y certificado 10-T (11-dic) | 🟡 | «Leer como nómina» y «Leer como certificado 10-T» desde Recibido y desde la ficha de Documentos; PDF con contraseña con PDFKit (`unlockWithPassword`) y «Recordar en el Llavero» apagado por defecto; lector de nóminas sin confundir las bases con la retención y con la cotización de horas extra y MEI; 10-T por etiquetas (AEAT y forales de Álava, Gipuzkoa y Bizkaia), revisión, PDF en Documentos › Nóminas y cuadre con las nóminas del año (nunca «cuadra» con más de 1 € de diferencia). Revisado el mismo día (lector, seguridad e interfaz: importes sin céntimos y con signo, tablas y bloques, abreviaturas, empresas por palabras, contraseña vacía que no pisa la guardada, nota que no se pierde, «Añadir» y abrir un 10-T llevan a su pantalla). NominasDiezTTest con textos inventados (28 pruebas). 1447 pruebas en Windows (106 clases, 11-dic), todas pasan. Compila para iPhone y simulador. **Sin probar en el iPhone real** (PDF cifrados reales, Vision, Llavero). Falta: carpeta vigilada, acción de Atajos «Importar nómina» y la guía del atajo de Mail; el correo por IMAP queda para la 0.18 |
| iPhone 0.14 (sin publicar): guía del atajo de gastos dentro de la app (11-dic) | 🟡 | La guía del atajo de gastos (docs/guia-atajo-gastos: 17 pasos con capturas del iPhone, avisos «Ojo», «Si algo no va» y su PDF) va dentro de la app como tarjeta plegable en Captura automática de gastos (`AtajoGuia.kt`, 6 pruebas en `AtajoGuiaTest`); tras la revisión, una parte abierta cada vez y capturas sin caché global (memoria), aviso de «Detectado» y «Copiado». **Sin probar en el iPhone real** |
| iPhone 0.14 (sin publicar): lámpara de lava en los cumpleaños e integración de la 0.14 (11-dic) | 🟡 | Cápsulas de cumpleaños (`Birthdays.isBirthday`) con gotas de lava por dentro (`LavaCapsules.kt`, `LavaLamp.kt`, `LavaCumpleTest`): en Cuentas atrás (`LavaOrLiquidPill`), en la tarjeta y la fila de «Próximos eventos» (`HorizontalLavaCapsule`, 28 y 24 dp) y en la cápsula grande cuando «Lo más importante» es un cumpleaños. La guía del atajo, enlazada en Captura automática de gastos debajo de «Añadir el atajo». Las nueve tandas de la 0.14 juntas en `integracion-014`: 1577 pruebas en Windows (116 clases, 0 fallos en la última pasada completa) y compila para iPhone y simulador. Tras la revisión de la integración, el saldo final del registro 33 de una Norma 43 de una sola cuenta también se propone en la Previsión (1578 pruebas, 0 fallos). **Pendiente:** la cápsula fina de lava no sigue al tema en la pista (clara en Amatista y Neón) y su relleno tiene como mínimo su altura. **Sin probar en el iPhone real** |
| iPhone 0.14 (sin publicar): ciclo menstrual nuevo (11-dic) | 🟡 | Pantalla propia para «Ciclo menstrual» (la lista de siempre sigue en «Registros antiguos»): anillo del ciclo con Canvas, botón «Ha empezado / Ha terminado» con deshacer, asistente de primer uso, calendario con regla, prevista, fértil y ovulación, anotar un día (flujo, síntomas, ánimo, nota, temperatura basal, flujo cervical, lo íntimo plegado y pastilla), historial con gráfico y estadísticas, confianza de la predicción y aviso de ciclos irregulares, avisos (2 días antes, día antes, día previsto, ventana fértil y pastilla diaria), protección con Face ID, modo embarazo y resumen para la consulta en PDF o texto. Mismos registros «period» y «cycleday» (sin migrar ni borrar nada); todo local y marcado como estimación. Revisión del 11-dic (cálculos, privacidad e interfaz) con los fallos confirmados arreglados: regla «en curso» solo lo que suele durar, avisos neutros con la sección protegida, pastilla con aviso de seguridad, embarazo con el mismo criterio en todo, temperatura que no se borra, vista antigua con la duración típica y anillo, botones y calendario que no se cortan. CicloNuevoTest (26) y CicloPantallaTest (22); 1467 pruebas en Windows (107 clases, 0 fallos, 11-dic) y compila para iPhone y simulador. **Sin probar en el iPhone real** |
| iPhone, después de la 0.15 (sin publicar): avisos automáticos y permisos (16-dic) | 🟡 | El permiso de iOS enciende los avisos de AllThis, resultado de cada permiso junto a su botón, causa en LiveContainer, comprobación de cada cuenta atrás en iOS y prueba de 1 minuto (`AvisosAutomaticosTest`, `AsistentePermisosTest`). Falta comprobarlo en el iPhone: una cuenta atrás de 1 minuto con la app abierta, cerrada y con el iPhone bloqueado. |

## iOS — ampliación en validación
- Cuentas atrás, agenda por fecha y compra manual: código y pruebas añadidos, pendientes de ejecutar; no equivalen aún a los módulos completos de Android.
