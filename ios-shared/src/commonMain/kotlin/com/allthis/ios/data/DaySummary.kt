package com.allthis.ios.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** «Resumen del día» del Asistente: hoy y mañana (con [Daily]) y los gastos del mes. Todo se calcula en el iPhone. */
data class DaySummary(
    val today: LocalDate,
    val todayLines: List<String>,
    val tomorrowLines: List<String>,
    val monthSpent: Long,
    val monthIncome: Long,
    val monthCount: Int,
) {
    val tomorrow: LocalDate get() = today.plus(1, DateTimeUnit.DAY)

    /** Texto plano (para compartir o, si la persona lo marca, para enviarlo a su servidor). */
    fun text(): String = buildString {
        appendLine("Hoy, ${Format.longDate(today)}:")
        if (todayLines.isEmpty()) appendLine("- Nada pendiente.") else todayLines.forEach { appendLine("- $it") }
        appendLine("Mañana, ${Format.longDate(tomorrow)}:")
        if (tomorrowLines.isEmpty()) appendLine("- Nada pendiente.") else tomorrowLines.forEach { appendLine("- $it") }
        append("Gastos del mes: ${Format.money(monthSpent)} en $monthCount movimientos; ingresos: ${Format.money(monthIncome)}.")
    }

    companion object {
        fun of(d: AppData, today: LocalDate = Format.today()): DaySummary {
            val month = today.toString().take(7)
            val inMonth = d.movements.filter { it.date.startsWith(month) && it.date <= today.toString() }
            val tomorrow = today.plus(1, DateTimeUnit.DAY)
            // Mañana: sin lo atrasado, la lista de la compra ni los documentos que caducan (ya salen hoy).
            val todaySet = Daily.lines(d, today).toSet()
            val tomorrowLines = Daily.lines(d.copy(tasks = d.tasks.filter { it.due == tomorrow.toString() }), tomorrow)
                .filterNot { it.startsWith("Lista de la compra") || it.startsWith("Versiones nuevas") || it.startsWith("Documento") || (it in todaySet && !it.startsWith("Cita:")) }
                .map { if (it.startsWith("Hoy: ")) "Cuenta atrás: " + it.removePrefix("Hoy: ") else it }
            return DaySummary(
                today,
                todaySet.toList(),
                tomorrowLines,
                inMonth.filter { !it.income }.sumOf { it.cents },
                inMonth.filter { it.income }.sumOf { it.cents },
                inMonth.count { !it.income },
            )
        }
    }
}

/** Servidor propio compatible con OpenAI (p. ej. Ollama en el PC de casa). Apagado hasta que la persona lo configura. */
@Serializable
data class AiServer(val on: Boolean = false, val url: String = "", val model: String = "")

/**
 * Conexión opcional a un servidor propio (`/v1/chat/completions`). Solo https o la red local; siempre se enseña antes lo que
 * se va a enviar y la respuesta solo se muestra: el Asistente nunca ejecuta acciones por sí mismo.
 */
object LocalAi {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    internal const val PATH = "/v1/chat/completions"
    internal const val SYSTEM = "Eres el asistente de AllThis. Responde en español, breve y claro. No puedes ejecutar acciones: solo sugerir."

    /** Dirección completa del punto de conexión, o el motivo por el que no se acepta. */
    fun endpoint(raw: String): Pair<String?, String?> {
        val t = raw.trim().trimEnd('/')
        if (t.isEmpty()) return null to "Escribe la dirección de tu servidor (p. ej. http://192.168.1.10:11434)."
        val scheme = t.substringBefore("://", "").lowercase()
        if (scheme != "http" && scheme != "https") return null to "La dirección debe empezar por http:// o https://."
        val hp = HostInput.parse(t) ?: return null to "La dirección no es válida."
        if (t.substringAfter("://").substringBefore('/').contains('@')) return null to "No pongas usuario ni contraseña en la dirección."
        if (scheme == "http" && !isLocal(hp.host)) return null to "Sin cifrar (http) solo se permite en tu red local. Para Internet usa https."
        val path = t.substringAfter("://").let { if ('/' in it) "/" + it.substringAfter('/') else "" }.substringBefore('?').substringBefore('#')
        val base = "$scheme://" + t.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        val full = when {
            path.endsWith(PATH) -> base + path
            path.endsWith("/v1") -> base + path + "/chat/completions"
            else -> base + path + PATH
        }
        return full to null
    }

    /** Red local: IP privada, ULA, enlace local, «.local» (Bonjour) o nombre sin puntos. */
    fun isLocal(host: String): Boolean {
        val cls = NetPolicy.classify(host)
        if (cls != AddrClass.INVALID) return cls in setOf(AddrClass.PRIVATE, AddrClass.ULA_V6, AddrClass.LINK_LOCAL, AddrClass.LOOPBACK)
        val h = host.lowercase().trimEnd('.')
        return h.endsWith(".local") || h == "localhost" || '.' !in h
    }

    /** Cuerpo JSON que se envía (lo mismo que se enseña en la vista previa). */
    fun body(model: String, question: String, context: String?): String {
        val user = if (context.isNullOrBlank()) question.trim() else "${question.trim()}\n\nMis datos de hoy (resumen):\n$context"
        val o = buildJsonObject {
            put("model", model.trim())
            put("stream", false)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", SYSTEM) })
                add(buildJsonObject { put("role", "user"); put("content", user) })
            })
        }
        return json.encodeToString(JsonObject.serializer(), o)
    }

    /** Texto de la respuesta (choices[0].message.content), o null. */
    fun answer(body: String): String? = runCatching {
        val o = Json.parseToJsonElement(body).jsonObject
        val c = (o["choices"] as JsonArray).first().jsonObject
        ((c["message"] as JsonObject)["content"] as JsonPrimitive).contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun send(server: AiServer, body: String, onResult: (String?, String?) -> Unit) {
        val (url, err) = endpoint(server.url)
        if (url == null) return onResult(null, err)
        Http.postOnly(url, mapOf("Content-Type" to "application/json"), body.encodeToByteArray()) { code, bytes ->
            when {
                code == 0 -> onResult(null, "No se pudo conectar con el servidor. ¿Está encendido y en la misma red?")
                code in 300..399 -> onResult(null, "El servidor quiere pasar la pregunta a otra dirección. No se ha seguido, para que tus datos no salgan de la que pusiste.")
                code !in 200..299 -> onResult(null, "El servidor respondió con el código $code.")
                else -> answer(bytes?.decodeToString().orEmpty())?.let { onResult(it, null) } ?: onResult(null, "La respuesta no tiene el formato esperado.")
            }
        }
    }
}
