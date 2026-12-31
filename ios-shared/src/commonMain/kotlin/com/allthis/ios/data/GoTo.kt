package com.allthis.ios.data

import com.allthis.core.common.modules.NodeKind
import com.allthis.core.common.modules.NodeTree

/**
 * «Ir a» del buscador (9-dic): además de tus datos, el buscador encuentra pantallas, herramientas y ajustes. Al escribir
 * «gasolineras», «tema», «copia», «nómina», «QR» o «aparcar» sale arriba el sitio al que ir. Perdona las erratas
 * ([DataSearch.distance]) y no distingue tildes ni mayúsculas ([TextNorm]).
 *
 * [key]: «nodo:<id>» (una sección de AllThis), «ajuste:<apartado>» (un apartado de Ajustes) o «pantalla:<nombre>» (otra
 * pantalla). La pantalla de cada clave la decide `ui/Search.kt` (`goToScreen`).
 */
object GoTo {
    data class Dest(val key: String, val label: String, val sub: String, val words: List<String>, val node: String? = null)

    /** Apartados de Ajustes (el buscador abre Ajustes en ese apartado). */
    internal val settings: List<Dest> = listOf(
        Dest("ajuste:perfil", "Tu perfil", "Ajustes · nombre y foto", listOf("perfil", "nombre", "foto de perfil", "saludo", "avatar")),
        Dest("ajuste:avisos", "Avisos", "Ajustes · hora, posponer y permiso", listOf("avisos", "notificaciones", "recordatorios", "posponer", "hora del aviso", "permiso de avisos")),
        Dest("ajuste:apariencia", "Apariencia y movimiento", "Ajustes · animaciones, burbujas y háptica", listOf("animaciones", "burbujas", "vibracion", "haptica", "segundos", "movimiento")),
        Dest("ajuste:seguridad", "Seguridad", "Ajustes · Face ID, bloqueo y secciones protegidas", listOf("seguridad", "bloqueo", "bloquear", "face id", "codigo", "proteger secciones", "privacidad", "selector de apps")),
        Dest("ajuste:copia", "Copia de seguridad", "Ajustes · exportar, restaurar, Drive y Android", listOf("copia", "copia de seguridad", "backup", "exportar", "restaurar", "importar", "android", "google drive", "drive")),
        Dest("ajuste:tema", "Tema", "Ajustes · colores y tono de la app", listOf("tema", "temas", "color", "colores", "tono", "modo oscuro", "oscuro", "aspecto")),
        Dest("ajuste:datos", "Datos y ejemplos", "Ajustes · datos de ejemplo e historial de QR", listOf("datos", "ejemplos", "datos de ejemplo", "demo", "historial qr")),
        Dest("pantalla:personalizar", "Personalizar inicio", "Ajustes · tarjetas, accesos y modo sencillo", listOf("personalizar", "inicio", "tarjetas", "modo sencillo", "accesos", "ordenar inicio")),
        Dest("pantalla:modulos", "Módulos", "Ajustes · activar o apagar secciones", listOf("modulos", "activar", "desactivar", "apagar secciones")),
        Dest("pantalla:diagnostico", "Diagnóstico", "Ajustes · avisos programados y estado", listOf("diagnostico", "reprogramar", "avisos programados", "estado")),
        Dest("pantalla:papelera", "Eliminados recientemente", "Ajustes · recuperar lo borrado", listOf("papelera", "eliminados", "borrados", "recuperar", "deshacer", "borrado")),
        Dest("pantalla:chequeo", "Chequeo de seguridad", "Ajustes · repasa si todo está a salvo", listOf("chequeo", "revision de seguridad", "seguridad", "a salvo", "contrasena", "proteccion")),
        Dest("pantalla:luz", "Precio de la luz", "PVPC de hoy y de mañana con las horas más baratas", listOf("luz", "precio de la luz", "pvpc", "electricidad", "tarifa", "hora barata", "lavadora", "kwh", "consumo de luz", "datadis", "distribuidora", "comparar tarifa")),
        Dest("pantalla:boveda", "Bóveda", "Documentos y notas cifrados", listOf("boveda", "cifrado", "secreto", "privado")),
        Dest("pantalla:nomina", "Leer una nómina", "Foto o PDF de la nómina a Trabajo", listOf("nomina", "nominas", "leer nomina", "salario", "sueldo")),
        Dest("pantalla:10t", "Certificado 10-T", "Retenciones del año y cuadre con las nóminas", listOf("10-t", "10t", "certificado de retenciones", "retenciones", "renta", "ingresos a cuenta", "cuadre")),
    )

    /** Palabras de más para algunas secciones (lo que se escribe de verdad), además de su nombre y funciones. */
    internal val synonyms: Map<String, List<String>> = mapOf(
        "garage.fuel" to listOf("gasolineras", "gasolina", "diesel", "gasoil", "combustible", "repostar", "precio gasolina"),
        "garage.charge" to listOf("recarga", "cargador", "electrico", "enchufe", "coche electrico"),
        "garage.parking" to listOf("aparcar", "aparcamiento", "donde aparque", "parking", "coche aparcado"),
        "garage.vehicles" to listOf("coche", "vehiculo", "itv", "seguro", "moto"),
        "garage.trips" to listOf("trayectos", "kilometros", "km"),
        "tools.qr" to listOf("qr", "codigo qr", "leer qr", "escanear qr", "lector"),
        "tools.qrgen" to listOf("crear qr", "generar qr", "qr wifi"),
        "work.main" to listOf("nomina", "nominas", "turnos", "trabajo", "horas extra"),
        "work.clock" to listOf("fichar", "fichaje", "entrada", "salida"),
        "finance.main" to listOf("gastos", "ingresos", "dinero", "finanzas", "presupuesto"),
        "shopping.list" to listOf("compra", "lista de la compra", "super", "supermercado"),
        "agenda.reminders" to listOf("tareas", "recordatorios", "pendientes"),
        "agenda.countdown" to listOf("cuenta atras", "cuentas atras", "evento", "cumpleanos"),
        "agenda.calendar" to listOf("calendario", "citas", "agenda"),
        "mind.notes" to listOf("notas", "apuntes"),
        OwnNodes.PAGES to listOf("paginas", "pagina", "mis paginas", "dossier", "reunir"),
        "tools.timers" to listOf("temporizador", "pomodoro", "alarma", "cronometro"),
        "tools.translate" to listOf("traducir", "traductor", "idioma"),
        "tools.calc" to listOf("calculadora", "conversor", "divisas", "monedas", "porcentaje"),
        "tools.pdf" to listOf("pdf", "unir pdf", "comprimir pdf", "firmar", "quitar ubicacion"),
        "files.scanner" to listOf("escanear", "escaner", "documento a pdf"),
        "files.documents" to listOf("documentos", "dni", "pasaporte", "carnet", "contrato"),
        "ai.assistant" to listOf("asistente", "ia", "inteligencia artificial", "preguntar"),
        "home.pantry" to listOf("despensa", "nevera", "caducidad", "congelador"),
        "agenda.daily" to listOf("resumen", "resumen diario", "mi dia"),
        "auto.places" to listOf("lugares", "casa", "domicilio", "ubicacion"),
        "tools.cleandroid" to listOf("limpiar", "limpieza", "espacio", "duplicados"),
        OwnNodes.ALLEDIT to listOf("alledit", "all edit", "crear", "estudio", "mis proyectos", "editar"),
        OwnNodes.EDITOR to listOf("editar foto", "editor", "recortar", "enderezar", "girar foto", "filtros", "retocar", "fotos"),
        OwnNodes.DESIGN to listOf("diseno", "disenar", "cartel", "invitacion", "poster", "crear tarjeta", "publicacion", "historia", "felicitacion", "plantilla", "plantillas", "collage", "tarjeta de visita", "logo", "crear logo", "postal"),
        OwnNodes.VIDEO to listOf("editar video", "video", "videos", "cortar video", "recortar video", "unir videos", "montaje", "montar video", "dividir video"),
        OwnNodes.SHORTCUTS to listOf("atajos", "atajos de apple", "automatizaciones", "automatizar", "shortcuts", "routinehub", "recetas"),
        Rules.NODE to listOf("reglas", "regla", "cuando pase", "automatico", "automatizar", "tareas automaticas"),
        "family.people" to listOf("familia", "cumpleanos", "hijos", "pareja", "aniversario", "santo"),
        // 0.14: la captura automática de gastos (Apple Pay y Atajos) es el apartado «Gastos desde avisos del banco».
        "finance.bank" to listOf("captura de gastos", "captura automatica", "apple pay", "wallet", "gasto automatico", "kutxabank"),
    )

    /** Secciones de AllThis que ya están en el iPhone ([ready]), sin las de módulos apagados. */
    fun catalog(ready: Set<String>, disabledModules: List<String>): List<Dest> {
        val nodes = OwnNodes.everything.filter { n ->
            n.id in ready && n.kind == NodeKind.SUBNODE && (n.moduleId == null || n.moduleId !in disabledModules)
        }.map { n -> OwnNodes.functionsOf(n).let { f -> Dest("nodo:${n.id}", n.name, f.take(3).joinToString(" · "), synonyms[n.id].orEmpty() + f, n.id) } }
        return nodes + settings
    }

    /** Puntuación de una palabra de la búsqueda frente a un texto del destino (0 = no casa). */
    private fun wordScore(q: String, candidate: String): Int {
        val words = TextNorm.words(candidate)
        val c = TextNorm.normalize(candidate)
        return when {
            c == q -> 100
            words.any { it == q } -> 80
            q.length >= 2 && c.startsWith(q) -> 70
            q.length >= 3 && words.any { it.startsWith(q) } -> 60
            q.length >= 4 && words.any { w -> DataSearch.distance(q, w, if (q.length >= 7) 2 else 1) <= (if (q.length >= 7) 2 else 1) } -> 40
            q.length >= 4 && words.any { w -> w.length > q.length && DataSearch.distance(q, w.take(q.length), 1) <= 1 } -> 30
            else -> 0
        }
    }

    /**
     * Destinos para [query]: cada palabra tiene que casar con el nombre o con alguna de sus palabras (con erratas). Los mejores
     * primero; como mucho [max].
     */
    fun search(query: String, ready: Set<String>, disabledModules: List<String>, max: Int = 4): List<Dest> {
        val q = TextNorm.words(query).filter { it.length > 1 || query.trim().length == 1 }
        if (q.isEmpty()) return emptyList()
        val whole = TextNorm.normalize(query)
        return catalog(ready, disabledModules).mapNotNull { d ->
            val texts = listOf(d.label) + d.words
            // La frase entera («precio de la luz», «lista de la compra»): mejor que palabra a palabra.
            val phrase = texts.maxOf { t -> TextNorm.normalize(t).let { n -> if (n == whole) 120 else if (whole.length >= 4 && n.startsWith(whole)) 90 else 0 } }
            val perWord = q.map { w -> texts.maxOf { t -> wordScore(w, t) } }
            val score = if (phrase > 0) phrase else if (perWord.all { it > 0 }) perWord.sum() / perWord.size else 0
            if (score == 0) null else d to (score + if (texts.first().let { TextNorm.normalize(it) }.startsWith(q.first())) 5 else 0)
        }.sortedWith(compareByDescending<Pair<Dest, Int>> { it.second }.thenBy { it.first.label }).map { it.first }.distinctBy { it.key }.take(max)
    }
}
