package com.allthis.ios.ui

import com.allthis.ios.Screen

/**
 * Buscador de Ajustes (rediseño, orden 6 de Codex): «alarma» o «copia» llevan al ajuste exacto.
 * Cada entrada va a un apartado de la lista de Ajustes ([anchor], clave de su fila) o a otra pantalla ([screen]).
 * Las palabras se comparan sin tildes ni mayúsculas, por el principio de cada palabra.
 */
data class SettingsEntry(
    val id: String,
    val title: String,
    val where: String,
    val words: List<String>,
    val anchor: String? = null,
    val screen: Screen? = null,
)

object SettingsSearch {
    val all: List<SettingsEntry> = listOf(
        SettingsEntry("perfil", "Tu perfil", "Perfil", listOf("perfil", "nombre", "foto", "avatar", "cumpleaños"), anchor = SettingsAnchor.PROFILE),
        SettingsEntry("inicio", "Personalizar inicio", "Organización", listOf("inicio", "ordenar", "ocultar", "modo sencillo", "accesos", "tarjetas", "espacios"), screen = Screen.CustomizeHome),
        SettingsEntry("modulos", "Módulos", "Organización", listOf("módulos", "activar", "desactivar", "apartados"), screen = Screen.Modules),
        SettingsEntry("lugares", "Lugares y domicilio", "Organización", listOf("lugares", "casa", "domicilio", "ubicación", "salir"), screen = Screen.Places),
        SettingsEntry("avisos", "Avisos de AllThis", "Avisos y automatizaciones", listOf("avisos", "notificaciones", "recordatorios", "hora del aviso", "posponer", "aviso de prueba"), anchor = SettingsAnchor.NOTIFY),
        SettingsEntry("alarmas", "Alarmas de verdad", "Avisos y automatizaciones", listOf("alarma", "alarmas", "despertador", "sonar", "alarmkit"), anchor = "alarmas-de-verdad"),
        SettingsEntry("fichaje", "Fichaje y horas", "Trabajo", listOf("fichaje", "fichar", "horas extra", "jornada"), screen = Screen.Clock),
        SettingsEntry("temporizadores", "Temporizadores", "Herramientas", listOf("temporizador", "cronómetro", "cuenta atrás"), screen = Screen.Timers),
        SettingsEntry("movimiento", "Apariencia y movimiento", "Apariencia", listOf("animaciones", "movimiento", "reducir", "transparencia", "vibración"), anchor = SettingsAnchor.LOOK),
        SettingsEntry("tema", "Tema", "Apariencia", listOf("tema", "temas", "color", "oscuro", "claro", "cristal", "fondo"), anchor = "temas"),
        SettingsEntry("logo", "Logo de la app", "Apariencia", listOf("logo", "icono", "marca"), anchor = "logo"),
        SettingsEntry("bloqueo", "Bloquear AllThis", "Privacidad", listOf("bloquear", "bloqueo", "face id", "touch id", "código", "contraseña", "privacidad"), anchor = SettingsAnchor.SECURITY),
        SettingsEntry("chequeo", "Chequeo de seguridad", "Privacidad", listOf("seguridad", "chequeo", "revisar", "privacidad"), screen = Screen.SafetyCheck),
        SettingsEntry("permisos", "Permisos y diagnóstico", "Privacidad", listOf("permisos", "cámara", "fotos", "ubicación", "micrófono", "calendario"), screen = Screen.Permissions),
        SettingsEntry("copia", "Copia de seguridad", "Copias", listOf("copia", "copias", "seguridad", "backup", "restaurar", "exportar", "importar"), anchor = SettingsAnchor.BACKUP),
        SettingsEntry("copia-auto", "Copia automática", "Copias", listOf("copia", "automática", "backup", "programar"), screen = Screen.AutoBackup),
        SettingsEntry("datos", "Datos", "Datos", listOf("datos", "versiones", "actualizar", "novedades"), anchor = SettingsAnchor.DATA),
        SettingsEntry("papelera", "Eliminados recientemente", "Datos", listOf("papelera", "eliminados", "borrados", "recuperar", "deshacer"), screen = Screen.Trash),
        SettingsEntry("diagnostico", "Diagnóstico", "Sistema", listOf("diagnóstico", "estado", "errores", "avisos programados"), screen = Screen.Diagnostics),
        SettingsEntry("luz", "Precio de la luz", "Sistema", listOf("luz", "electricidad", "pvpc", "precio"), screen = Screen.Electricity),
        SettingsEntry("accesos", "Accesos rápidos", "Sistema", listOf("siri", "atajos", "shortcuts", "centro de control", "tocar atrás", "accesos"), screen = Screen.Shortcuts),
        SettingsEntry("widget", "Widget en la pantalla de inicio", "Sistema", listOf("widget", "scriptable", "pantalla de inicio"), screen = Screen.Widget),
    )

    fun plain(s: String): String = s.lowercase().map {
        when (it) { 'á' -> 'a'; 'é' -> 'e'; 'í' -> 'i'; 'ó' -> 'o'; 'ú', 'ü' -> 'u'; else -> it }
    }.joinToString("")

    /** Coincide si cada palabra buscada empieza alguna palabra del título o de sus claves. Vacío = nada. */
    fun find(query: String): List<SettingsEntry> {
        val wanted = plain(query).split(' ', ',').filter { it.isNotBlank() }
        if (wanted.isEmpty()) return emptyList()
        return all.filter { e ->
            val words = (e.words + e.title).flatMap { plain(it).split(' ') }
            wanted.all { w -> words.any { it.startsWith(w) } }
        }
    }
}
