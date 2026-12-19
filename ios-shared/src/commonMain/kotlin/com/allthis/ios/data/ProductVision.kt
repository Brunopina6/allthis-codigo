package com.allthis.ios.data

/** Lo que ve Vision en la foto: un código de barras y clases genéricas en inglés («banana», «bottle»), de más a menos segura. */
data class ProductLook(val code: String?, val kinds: List<String>)

/** Reconocimiento de una foto en el propio iPhone (Vision). La foto no sale del teléfono. */
expect object ProductVision {
    /** [path]: imagen. [onResult], en el hilo principal. Si no se puede leer, sin código ni clases. */
    fun look(path: String, onResult: (ProductLook) -> Unit)
}

/**
 * De la foto a algo que buscar (19-dic): manda el código, luego el texto de la etiqueta y por último el tipo de producto. Vision no sabe
 * marcas ni modelos: solo dice qué clase de cosa es, así que siempre elige la persona.
 */
object ProductGuess {
    data class Guess(val code: Gtin.Code?, val names: List<String>)

    /** Clases de Vision que sirven para buscar un producto. Las demás («table», «indoor») no se enseñan. */
    private val spanish = mapOf(
        "apple" to "manzana", "banana" to "plátano", "orange" to "naranja", "lemon" to "limón", "strawberry" to "fresa", "grape" to "uva", "pear" to "pera", "pineapple" to "piña",
        "watermelon" to "sandía", "kiwi" to "kiwi", "avocado" to "aguacate", "tomato" to "tomate", "potato" to "patata", "onion" to "cebolla", "garlic" to "ajo", "carrot" to "zanahoria",
        "lettuce" to "lechuga", "broccoli" to "brócoli", "cucumber" to "pepino", "mushroom" to "champiñones", "corn" to "maíz", "bread" to "pan", "cheese" to "queso", "egg" to "huevos",
        "milk" to "leche", "yogurt" to "yogur", "butter" to "mantequilla", "rice" to "arroz", "pasta" to "pasta", "cereal" to "cereales", "cookie" to "galletas", "chocolate" to "chocolate",
        "candy" to "caramelos", "honey" to "miel", "jam" to "mermelada", "coffee" to "café", "tea" to "té", "juice" to "zumo", "beer" to "cerveza", "wine" to "vino", "soda" to "refresco",
        "meat" to "carne", "chicken" to "pollo", "fish" to "pescado", "sausage" to "salchichas", "ham" to "jamón", "pizza" to "pizza", "ice_cream" to "helado", "nut" to "frutos secos",
        "olive" to "aceitunas", "soap" to "jabón", "shampoo" to "champú", "toothbrush" to "cepillo de dientes", "toothpaste" to "pasta de dientes", "diaper" to "pañales",
    )

    fun from(look: ProductLook, ocr: String): Guess {
        (look.code?.let { Gtin.check(it) } as? Gtin.Check.Ok)?.let { return Guess(it.code, emptyList()) }
        val label = LabelText.guess(ocr)
        if (label.code != null) return Guess(label.code, emptyList())
        return Guess(null, (listOfNotNull(label.name) + look.kinds.mapNotNull { spanish[it.lowercase().replace(' ', '_')] }.take(3)).distinctBy { it.lowercase() })
    }
}
