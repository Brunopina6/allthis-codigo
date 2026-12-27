package com.allthis.ios.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Elemento de la bóveda. En los datos de la app solo queda a la vista el identificador y la fecha: el tipo, el título, el texto
 * y el nombre del archivo van cifrados en [meta] (AES-256-GCM) y el archivo, cifrado aparte en [path].
 */
@Serializable
data class VaultItem(
    val id: String,
    /** [VaultMeta] cifrado y en Base64. */
    val meta: String,
    /** Archivo cifrado (relativo a la carpeta de la app), o null si es una nota. */
    val path: String? = null,
    val at: Long = 0,
    /**
     * Día (AAAA-MM-DD) del aviso para renovar un documento de la bóveda, como el recordatorio neutro de Android («Renovar un
     * documento de la bóveda»): solo el día del aviso; el título, la categoría y la caducidad siguen cifrados en [meta].
     */
    val remindOn: String? = null,
)

/**
 * Lo que se ve de un elemento de la bóveda una vez abierta. Desde la revisión de Documentos (8-dic) también guarda, cifrado, lo que
 * tenía el documento en Documentos (categoría, etiquetas, referencia, nota, caducidad, texto leído y enlace), como la bóveda de
 * Android, que cifra el documento entero; así, al moverlo a la bóveda o sacarlo, no se pierde nada. Los elementos antiguos se leen
 * igual (todo vacío).
 */
@Serializable
data class VaultMeta(
    val kind: String, val title: String, val body: String = "", val fileName: String = "", val mime: String = "", val size: Long = 0,
    val category: String = "", val tags: List<String> = emptyList(), val reference: String = "", val note: String = "",
    val expires: String? = null, val remindDays: Int = 30, val noReminder: Boolean = false, val ocr: String = "", val ocrGap: String = "", val url: String = "",
) {
    companion object { const val NOTE = "nota"; const val FILE = "archivo" }
}

/** Clave de la bóveda en el Llavero de iOS (solo en este iPhone y solo con el iPhone desbloqueado; no va a iCloud ni a copias de iOS). */
expect object VaultKeys {
    /** La clave guardada (32 bytes) o null si no hay ninguna. */
    fun load(): ByteArray?
    /** Guarda una clave nueva; false si el Llavero no la acepta. Nunca sustituye una que ya exista. */
    fun save(key: ByteArray): Boolean
}

/** Cifrado de la bóveda: versión (1 byte) + nonce aleatorio (12) + texto cifrado y etiqueta GCM (16). [aad] ata cada bloque a su elemento. */
internal object VaultCrypto {
    private const val VERSION: Byte = 1
    private val CONTEXT = "allthis-boveda-1:".encodeToByteArray()

    fun seal(key: ByteArray, plain: ByteArray, aad: String, random: (Int) -> ByteArray = SecureBytes::next): ByteArray {
        val nonce = random(12)
        return byteArrayOf(VERSION) + nonce + Gcm.encrypt(Aes(key), nonce, CONTEXT + aad.encodeToByteArray(), plain)
    }

    /** null si la clave no es la buena o si los datos se han cambiado. */
    fun open(key: ByteArray, blob: ByteArray, aad: String): ByteArray? {
        if (key.size != 32 || blob.size < 1 + 12 + 16 || blob[0] != VERSION) return null
        return Gcm.decrypt(Aes(key), blob.copyOfRange(1, 13), CONTEXT + aad.encodeToByteArray(), blob.copyOfRange(13, blob.size))
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun b64(b: ByteArray): String = Base64.encode(b)
    @OptIn(ExperimentalEncodingApi::class)
    fun unb64(s: String): ByteArray? = runCatching { Base64.decode(s) }.getOrNull()
}

/**
 * Bóveda cifrada. La clave (32 bytes aleatorios) vive en el Llavero; para usarla hay que pasar Face ID o el código, y se olvida al
 * cerrar la bóveda o al pasar la app a segundo plano. Nada de la bóveda entra en la búsqueda, los avisos, el resumen diario, la
 * copia general ni Google Drive: tiene su propia copia, cifrada con una contraseña que pone la persona.
 */
object Vault {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private const val CHECK = "allthis-boveda"
    private const val CHECK_AAD = "comprobacion"
    const val DIR = "Boveda"

    private var key: ByteArray? = null
    /** Cambia cada vez que se cierra la bóveda: así el trabajo de fondo sabe que tiene que parar. */
    @kotlin.concurrent.Volatile private var turn = 0
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked

    /** Cierra la bóveda: la clave se borra de la memoria. */
    fun lock() { turn++; key?.fill(0); key = null; _unlocked.value = false }

    /**
     * Clave propia para un trabajo fuera del hilo principal (16-dic). Se pide en el hilo principal ANTES de empezar. Antes, el trabajo de
     * fondo usaba la clave compartida, y [lock] la borraba a la vez: una copia podía salir incompleta sin decirlo, y lo que se cifraba en
     * ese momento podía quedar con una clave a medio borrar. Ahora cada trabajo lleva la suya, comprueba que la bóveda sigue abierta y,
     * si se ha cerrado, para con [Closed] sin dejar nada a medias. Al terminar hay que llamar a [end], que la borra de la memoria.
     */
    class Session internal constructor(internal val key: ByteArray, private val mine: Int) {
        val open: Boolean get() = mine == turn
        internal fun check() { if (!open) throw Closed() }
        fun end() { key.fill(0) }
    }

    /** La bóveda se cerró a mitad de un trabajo de fondo. */
    class Closed : IllegalStateException(CLOSED)
    internal const val CLOSED = "La bóveda se ha cerrado antes de terminar. No se ha cambiado nada: ábrela y vuelve a intentarlo."

    /** En el hilo principal y con la bóveda abierta. */
    fun session(): Session = Session(k().copyOf(), turn)

    /** ¿Está creada (hay una clave anotada en los datos)? */
    fun isSetUp(d: AppData) = d.vaultCheck.isNotBlank()

    /**
     * Pide Face ID o el código y abre la bóveda. La primera vez crea la clave y la guarda en el Llavero. Si la bóveda ya existía y
     * el Llavero no tiene su clave (app borrada y reinstalada, iPhone nuevo…), lo dice claro: sin la clave no se puede abrir.
     */
    fun unlock(store: Store, onResult: (String?) -> Unit) {
        if (Biometrics.kind() == null) { onResult("Pon un código en el iPhone (Ajustes › Face ID y código) para usar la bóveda."); return }
        Biometrics.authenticate("Abrir la bóveda") { ok ->
            if (!ok) { store.countFailedUnlock(); onResult("No se ha abierto la bóveda."); return@authenticate }
            onResult(open(store))
        }
    }

    /** Tras pasar Face ID: carga o crea la clave y la comprueba. Devuelve el error o null. */
    internal fun open(store: Store): String? {
        val d = store.data.value
        val saved = runCatching { VaultKeys.load() }.getOrNull()
        val k = when {
            saved != null -> saved
            isSetUp(d) -> return "No se encuentra la clave de la bóveda en el Llavero de este iPhone (pasa si se borra la app o se cambia de iPhone). " +
                "Lo cifrado no se puede abrir sin ella. Si tienes una copia de la bóveda con contraseña, recupérala abajo. No se ha borrado nada."
            else -> SecureBytes.next(32).also { if (!runCatching { VaultKeys.save(it) }.getOrDefault(false)) return "El Llavero de iOS no ha dejado guardar la clave de la bóveda." }
        }
        if (k.size != 32) return "La clave del Llavero no es válida. No se ha borrado nada."
        if (isSetUp(d)) {
            val check = VaultCrypto.unb64(d.vaultCheck)?.let { VaultCrypto.open(k, it, CHECK_AAD) }
            if (check?.decodeToString() != CHECK) return "La clave del Llavero no es la de esta bóveda. Lo cifrado no se puede abrir con ella; no se ha borrado nada."
        } else {
            store.update { it.copy(vaultCheck = VaultCrypto.b64(VaultCrypto.seal(k, CHECK.encodeToByteArray(), CHECK_AAD))) }
        }
        key = k
        _unlocked.value = true
        // Para el chequeo de seguridad: cuándo se abrió por última vez (solo la hora; nada de lo que hay dentro).
        store.markVaultOpened(Store.now())
        return null
    }

    /** ¿El error de [unlock] es que falta o no vale la clave? Entonces se puede empezar de nuevo (sin borrar lo anterior). */
    fun isKeyProblem(message: String?) = message?.contains("Lo cifrado no se puede abrir") == true

    /**
     * Cuando la clave se perdió: deja de exigir la antigua para poder crear (o usar) otra. Lo cifrado con la antigua se queda tal
     * cual, marcado como «no se puede abrir»; si luego se recupera una copia de la bóveda, esos elementos se sustituyen.
     */
    fun startOver(store: Store) = store.update { it.copy(vaultCheck = "") }

    /** Un cambio más desde la última copia de la bóveda (solo el número: nunca qué cambió). */
    private fun AppData.changed(n: Int = 1) = if (n <= 0) this else copy(vaultChangesSinceBackup = vaultChangesSinceBackup + n)

    private fun k(): ByteArray = key ?: throw IllegalStateException("La bóveda está cerrada.")
    private fun newId() = "v" + Store.now().toString(36) + SecureBytes.next(4).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    fun meta(item: VaultItem): VaultMeta? = key?.let { meta(item, it) }

    private fun meta(item: VaultItem, kk: ByteArray): VaultMeta? {
        val plain = VaultCrypto.unb64(item.meta)?.let { VaultCrypto.open(kk, it, "meta:" + item.id) } ?: return null
        return runCatching { json.decodeFromString(VaultMeta.serializer(), plain.decodeToString()) }.getOrNull()
    }

    private fun sealMeta(id: String, m: VaultMeta, kk: ByteArray = k()) = VaultCrypto.b64(VaultCrypto.seal(kk, json.encodeToString(VaultMeta.serializer(), m).encodeToByteArray(), "meta:$id"))

    fun saveNote(store: Store, id: String?, title: String, body: String): String {
        val itemId = id ?: newId()
        // Al editar se conserva lo demás (categoría, caducidad, enlace… de un documento movido a la bóveda).
        val old = id?.let { i -> store.data.value.vault.firstOrNull { it.id == i } }
        val m = (old?.let(::meta) ?: VaultMeta(VaultMeta.NOTE, "")).copy(kind = VaultMeta.NOTE, title = title.trim().ifBlank { "Nota" }, body = body)
        val item = VaultItem(itemId, sealMeta(itemId, m), at = Store.now(), remindOn = old?.remindOn)
        store.update { d -> d.copy(vault = if (d.vault.any { it.id == itemId }) d.vault.map { if (it.id == itemId) item.copy(path = it.path) else it } else listOf(item) + d.vault).changed() }
        return itemId
    }

    /** Cifra el archivo y lo guarda en la carpeta de la bóveda. null si no se pudo escribir. */
    fun addFile(store: Store, bytes: ByteArray, fileName: String, id: String? = null, at: Long = Store.now(),
                info: (VaultMeta) -> VaultMeta = { it }, remindOn: String? = null): String? =
        prepareFile(bytes, fileName, id, at, info, remindOn)?.let { commitFile(store, it) }

    /** Archivo ya cifrado y escrito, pendiente de anotar en los datos. */
    class Prepared internal constructor(internal val item: VaultItem)

    /**
     * Cifra y escribe el archivo (se puede hacer fuera del hilo principal). null si no se pudo escribir. [info] completa lo que se
     * guarda cifrado (título, categoría, caducidad…) y [remindOn] es el día del aviso neutro para renovarlo. Fuera del hilo principal,
     * siempre con [s].
     */
    fun prepareFile(bytes: ByteArray, fileName: String, id: String? = null, at: Long = Store.now(),
                    info: (VaultMeta) -> VaultMeta = { it }, remindOn: String? = null, s: Session? = null, path: String? = null): Prepared? {
        val itemId = id ?: newId()
        val name = Docs.safeName(fileName)
        val to = path ?: "$DIR/$itemId.bin"
        val kk = s?.key ?: k()
        s?.check()
        if (!Device.writeBytes(to, VaultCrypto.seal(kk, bytes, "file:$itemId"))) return null
        val m = info(VaultMeta(VaultMeta.FILE, Docs.titleFrom(name), fileName = name, mime = Docs.mime(name), size = bytes.size.toLong()))
        val ready = Prepared(VaultItem(itemId, sealMeta(itemId, m, kk), to, at, remindOn))
        // Si se cerró mientras tanto, nadie va a anotarlo: no se deja el cifrado suelto.
        if (s?.open == false) { runCatching { Device.delete(to) }; throw Closed() }
        return ready
    }

    /** Varios archivos (ruta y nombre) de una vez, fuera del hilo principal. Si la bóveda se cierra a mitad, no deja ninguno suelto. */
    fun prepareFiles(paths: List<Pair<String, String>>, s: Session): List<Prepared> {
        val done = ArrayList<Prepared>()
        try {
            for ((p, name) in paths) FileIo.readBytes(p)?.let { b -> prepareFile(b, name, s = s) }?.let { done += it }
            return done
        } catch (e: Throwable) { drop(done.map { it.item }); throw e }
    }

    /** Nota cifrada con todos sus datos (documento sin archivo: enlace o ficha de Android). */
    fun addNote(store: Store, m: VaultMeta, id: String? = null, at: Long = Store.now(), remindOn: String? = null): String {
        val itemId = id ?: newId()
        val item = VaultItem(itemId, sealMeta(itemId, m.copy(kind = VaultMeta.NOTE)), at = at, remindOn = remindOn)
        store.update { d -> d.copy(vault = listOf(item) + d.vault.filterNot { it.id == itemId }).changed() }
        return itemId
    }

    /** Lo de un documento de Documentos que va cifrado con él a la bóveda. */
    private fun docInfo(doc: DocItem): (VaultMeta) -> VaultMeta = { m ->
        m.copy(title = doc.title.ifBlank { m.title }, category = doc.category, tags = doc.tags, reference = doc.reference, note = doc.note,
            expires = doc.expires, remindDays = doc.remindDays, noReminder = doc.noReminder, ocr = doc.ocr, ocrGap = doc.ocrGap, url = doc.url)
    }

    /** Día del aviso para renovar un elemento con estos datos (null si no caduca o no avisa). */
    fun remindDay(m: VaultMeta): String? = if (m.noReminder) null else m.expires?.let { Days.plus(it, -m.remindDays.coerceIn(0, 365)) }

    /** Cambia la caducidad de un elemento (cifrada) y su día de aviso. */
    fun setExpiry(store: Store, item: VaultItem, expires: String?, remindDays: Int, noReminder: Boolean) {
        val m = meta(item) ?: return
        val nm = m.copy(expires = expires, remindDays = remindDays, noReminder = noReminder)
        val updated = item.copy(meta = sealMeta(item.id, nm), remindOn = remindDay(nm))
        store.update { d -> d.copy(vault = d.vault.map { if (it.id == item.id) updated else it }).changed() }
    }

    /** Anota en los datos un archivo preparado con [prepareFile] (en el hilo principal). */
    fun commitFile(store: Store, p: Prepared): String {
        store.update { d -> d.copy(vault = listOf(p.item) + d.vault.filterNot { it.id == p.item.id }).changed() }
        return p.item.id
    }

    fun rename(store: Store, item: VaultItem, title: String) {
        val m = meta(item) ?: return
        val updated = item.copy(meta = sealMeta(item.id, m.copy(title = title.trim().ifBlank { m.title })))
        store.update { d -> d.copy(vault = d.vault.map { if (it.id == item.id) updated else it }).changed() }
    }

    /** El archivo descifrado, o null si falta, la clave no vale o alguien lo ha cambiado. */
    fun fileBytes(item: VaultItem): ByteArray? = key?.let { fileBytes(item, it) }

    /** Igual, fuera del hilo principal. */
    fun fileBytes(item: VaultItem, s: Session): ByteArray? = fileBytes(item, s.key)

    private fun fileBytes(item: VaultItem, kk: ByteArray): ByteArray? {
        val blob = item.path?.let(FileIo::readBytes) ?: return null
        return VaultCrypto.open(kk, blob, "file:" + item.id)
    }

    /** False si no se ha podido guardar el cambio: el elemento sigue en la bóveda. */
    fun delete(store: Store, id: String): Boolean {
        val path = store.data.value.vault.firstOrNull { it.id == id }?.path
        // Primero los datos y después el archivo: al revés, si no se podía guardar quedaba apuntado un archivo que ya no estaba.
        if (!store.commit { d -> d.copy(vault = d.vault.filterNot { it.id == id }).changed() }) return false
        // Si el archivo cifrado no se deja borrar, se queda sin nada que lo señale: no se puede leer sin la clave.
        if (path != null && !runCatching { Device.delete(path) }.getOrDefault(false)) TechLog.event("boveda", "archivo-sin-borrar", "cifrado")
        return true
    }

    internal const val NOT_SAVED = "AllThis no puede guardar cambios ahora mismo (mira el aviso de Ajustes). No se ha borrado nada."

    internal const val ORIGINAL_LEFT = "Ya está cifrado en la bóveda, pero no se ha podido borrar la copia sin cifrar: sigue en Documentos. Vuelve a moverlo; no se duplicará."

    /**
     * Pasa un documento a la bóveda: se cifra su copia y se borra la copia sin cifrar de AllThis (el original de Archivos no se toca).
     * La copia cifrada se vuelve a leer, se descifra y se compara antes de quitar nada. Entrar en la bóveda y salir de Documentos es una
     * sola escritura. El identificador sale del documento: repetirlo tras un fallo sustituye lo anterior en vez de añadir otro.
     */
    fun moveDoc(store: Store, doc: DocItem): String? {
        if (key == null) return "Abre primero la bóveda."
        if (!store.canSave) return NOT_SAVED
        if (store.data.value.docs.none { it.id == doc.id }) return "Ese documento ya no está en Documentos."
        // Como en Android, va todo: título, categoría, etiquetas, referencia, nota, caducidad, texto leído y enlace (cifrados).
        val info = docInfo(doc)
        val own = "d-" + doc.id
        val before = store.data.value.vault.firstOrNull { it.id == own }
        val item: VaultItem
        if (Docs.isLink(doc)) {
            val m = info(VaultMeta(VaultMeta.NOTE, doc.title, body = listOf(doc.url, doc.note).filter { it.isNotBlank() }.joinToString("\n"))).copy(kind = VaultMeta.NOTE)
            item = VaultItem(own, sealMeta(own, m), at = Store.now(), remindOn = Docs.renewDay(doc))
            if (meta(item) != m) return NOT_CHECKED
        } else {
            val bytes = FileIo.readBytes(doc.path) ?: return "No se pudo leer el documento."
            // Nunca se escribe encima de un cifrado que ya está en la bóveda y guarda otra cosa.
            val id = if (before == null || fileBytes(before)?.contentEquals(bytes) == true) own else newId()
            item = (prepareFile(bytes, doc.fileName, id, info = info, remindOn = Docs.renewDay(doc)) ?: return "No se pudo guardar en la bóveda. Comprueba el espacio libre.").item
            if (meta(item) == null || fileBytes(item)?.contentEquals(bytes) != true) return NOT_CHECKED
        }
        return when (store.removeDoc(doc.id) { d -> d.copy(vault = listOf(item) + d.vault.filterNot { it.id == item.id }).changed() }) {
            DocRemoval.DONE -> null
            DocRemoval.NOT_SAVED -> NOT_SAVED
            DocRemoval.FILE_LEFT -> ORIGINAL_LEFT
        }
    }

    internal const val NOT_CHECKED = "No se pudo comprobar la copia cifrada. El documento sigue en Documentos; no se ha borrado nada."
    internal const val STILL_IN_VAULT = "Ya está en Documentos, pero no se ha podido quitar de la bóveda: está en los dos sitios. Vuelve a intentarlo; no se duplicará."

    /** Resultado de sacar un elemento a Documentos: [docId] del documento (null si no se pudo; entonces sigue en la bóveda). */
    data class OutResult(val docId: String?, val message: String)

    /**
     * Saca un elemento de la bóveda a Documentos, descifrado (las notas, como archivo .txt). El contenido nunca se pierde: primero
     * se escribe en Documentos, se vuelve a leer y se compara su huella SHA-256, y solo entonces se borra de la bóveda. Si algo
     * falla, el elemento se queda en la bóveda tal cual. Si en Documentos ya había un archivo idéntico (misma huella), se usa ese.
     */
    suspend fun toDocuments(store: Store, itemId: String): OutResult {
        if (key == null) return OutResult(null, "Abre primero la bóveda.")
        if (!store.canSave) return OutResult(null, NOT_SAVED)
        val item = store.data.value.vault.firstOrNull { it.id == itemId } ?: return OutResult(null, "Ese elemento ya no está en la bóveda.")
        val m = meta(item) ?: return OutResult(null, "Este elemento no se puede abrir con la clave actual. Sigue en la bóveda.")
        fun restore(doc: DocItem) = doc.copy(title = m.title.ifBlank { doc.title }, category = m.category.ifBlank { doc.category }, tags = m.tags.ifEmpty { doc.tags },
            reference = m.reference.ifBlank { doc.reference }, note = m.note.ifBlank { doc.note }, expires = m.expires ?: doc.expires,
            remindDays = if (m.expires != null) m.remindDays else doc.remindDays, noReminder = m.noReminder)
        // Vuelve con el id que tenía: así sus enlaces y las páginas que lo reúnen lo encuentran.
        val old = if (item.id.startsWith("d-")) item.id.removePrefix("d-").takeIf { o -> store.data.value.docs.none { it.id == o } }.orEmpty() else ""
        // Un enlace que se movió a la bóveda vuelve a ser un enlace (no un .txt).
        if (m.kind == VaultMeta.NOTE && m.url.isNotBlank()) {
            val id = store.saveLinkDoc(m.url, m.title, id = old) ?: return OutResult(null, "La dirección guardada no es válida. Sigue en la bóveda.")
            store.data.value.docs.firstOrNull { it.id == id }?.let { store.saveDoc(restore(it)) }
            if (!store.flush()) return OutResult(null, NOT_SAVED)
            if (!delete(store, item.id)) return OutResult(null, STILL_IN_VAULT)
            return OutResult(id, "«${m.title}» está ahora en Documentos, sin cifrar. Se ha quitado de la bóveda.")
        }
        val isNote = m.kind == VaultMeta.NOTE
        val bytes = if (isNote) m.body.ifBlank { m.title }.encodeToByteArray()
        else session().let { s -> try { withContext(Dispatchers.Default) { fileBytes(item, s) } } finally { s.end() } } ?: return OutResult(null, "El archivo falta o se ha modificado: no se puede descifrar. Sigue en la bóveda.")
        val name = if (isNote) m.title.ifBlank { "Nota" } + ".txt" else m.fileName.ifBlank { m.title }
        val expected = withContext(Dispatchers.Default) { Docs.sha256(bytes) }
        val (doc, added) = when (val r = Docs.import(store, bytes, name, DocSource.APP, id = old)) {
            is Docs.Imported.Added -> r.doc to true
            is Docs.Imported.Duplicate -> r.existing to false
            is Docs.Imported.Failed -> return OutResult(null, r.reason + " Sigue en la bóveda.")
        }
        // Comprobar que lo que hay en Documentos se lee y es idéntico antes de quitarlo de la bóveda.
        val written = withContext(Dispatchers.Default) { FileIo.readBytes(doc.path)?.let(Docs::sha256) }
        if (written != expected) {
            if (added) store.deleteDoc(doc.id)
            return OutResult(null, "No se pudo comprobar la copia en Documentos. Sigue en la bóveda; no se ha borrado nada.")
        }
        if (added) {
            store.saveDoc(restore(doc))
            if (isNote) store.setDocOcr(doc.id, m.body, if (m.body.isBlank()) OcrState.EMPTY else OcrState.DONE)
            // El texto ya leído vuelve con él (no hace falta leerlo otra vez).
            else if (m.ocr.isNotBlank() || m.ocrGap.isNotEmpty()) store.setDocOcr(doc.id, m.ocr, if (m.ocr.isBlank()) OcrState.EMPTY else OcrState.DONE, m.ocrGap)
        }
        if (!store.flush()) return OutResult(null, NOT_SAVED)
        if (!delete(store, item.id)) return OutResult(null, STILL_IN_VAULT)
        return OutResult(doc.id,
            if (added) "«${m.title}» está ahora en Documentos, sin cifrar. Se ha quitado de la bóveda."
            else "Ya estaba en Documentos como «${doc.title}» (archivo idéntico). Se ha quitado de la bóveda.")
    }

    // ── Copia de la bóveda con contraseña ──

    @Serializable
    private data class ExportItem(val id: String, val at: Long, val meta: VaultMeta, val data: String? = null)
    @Serializable
    private data class Export(val format: String = FORMAT, val version: Int = 1, val items: List<ExportItem>)
    private const val FORMAT = "allthis-boveda"
    const val MIN_PASSWORD = 8

    /**
     * Copia de la bóveda cifrada con [password] (mismo formato `ALLTHIS1` que las copias de Android: AES-256-GCM con clave
     * PBKDF2-SHA256). Sirve para recuperarla en otro iPhone o si se pierde el Llavero. Nunca se guarda en claro.
     */
    fun exportBytes(store: Store, password: String, iterations: Int = 600_000): ByteArray = exportCopy(store, password, iterations).bytes

    /** Copia de la bóveda ya cifrada y cuántos cambios lleva dentro (los que había al empezar a prepararla). */
    class VaultCopy(val bytes: ByteArray, val changes: Int)

    /**
     * Prepara la copia **sin anotar nada** (9-dic, revisión): se llama fuera del hilo principal y no escribe en los datos. Que la
     * copia existe se anota con [markSaved] solo cuando la persona la ha guardado (la hoja de compartir dice que terminó); si cancela,
     * el contador de cambios y los avisos siguen como estaban. Con la clave de [s] (pedida en el hilo principal; aquí se borra al
     * acabar): si la bóveda se cierra a mitad, lanza [Closed] en vez de dar una copia a la que le faltan cosas.
     */
    fun exportCopy(store: Store, password: String, iterations: Int = 600_000, s: Session = session()): VaultCopy = try {
        require(password.length >= MIN_PASSWORD) { "La contraseña debe tener al menos $MIN_PASSWORD caracteres." }
        // Los cambios que hay ahora quedan dentro de esta copia; los que lleguen mientras se cifra siguen contando.
        val snapshot = store.data.value
        val changesNow = snapshot.vaultChangesSinceBackup
        // Lo que ya no se puede descifrar (clave perdida) no puede ir en la copia.
        val items = snapshot.vault.mapNotNull { item ->
            s.check()
            val m = meta(item, s.key) ?: return@mapNotNull null
            ExportItem(item.id, item.at, m, item.path?.let { fileBytes(item, s.key) ?: throw IllegalStateException("Falta o está dañado el archivo «${m.title}».") }?.let(VaultCrypto::b64))
        }
        val plain = json.encodeToString(Export.serializer(), Export(items = items)).encodeToByteArray()
        s.check()
        VaultCopy(SecureStreamWriter.encrypt(plain, password, SecureBytes::next, iterations), changesNow)
    } finally { s.end() }

    /** La copia [copy] se ha guardado: se anota la fecha y se descuentan los cambios que lleva dentro. En el hilo principal. */
    fun markSaved(store: Store, copy: VaultCopy, at: Long = Store.now()) =
        store.update { it.copy(vaultBackupAt = at, vaultChangesSinceBackup = (it.vaultChangesSinceBackup - copy.changes).coerceAtLeast(0)) }

    /** Resultado de «Comprobar copia»: cuántos elementos tiene y cuántos no se pueden abrir. [error]: no se pudo abrir la copia. */
    data class Verified(val items: Int, val files: Int, val notes: Int, val broken: Int, val error: String? = null) {
        val ok: Boolean get() = error == null && broken == 0
        val message: String get() = error ?: buildString {
            append(if (items == 0) "La copia se abre con esa contraseña, pero está vacía."
            else "Copia comprobada: $items elemento${if (items == 1) "" else "s"} ($files archivo${if (files == 1) "" else "s"} y $notes nota${if (notes == 1) "" else "s"})")
            if (items > 0) append(if (broken == 0) ", y todos se pueden abrir." else ". $broken no se puede${if (broken == 1) "" else "n"} abrir: haz otra copia.")
            append(" No se ha añadido nada.")
        }
    }

    /**
     * «Comprobar copia» (9-dic): abre una copia de la bóveda con su contraseña y comprueba que cada elemento se puede abrir, **sin
     * añadir nada ni abrir la bóveda** (no hace falta la clave del Llavero). Tarda como abrirla (PBKDF2): llamar fuera del hilo principal.
     */
    fun verifyBytes(bytes: ByteArray, password: String): Verified {
        val plain = try { SecureStreamReader.decrypt(bytes, password) } catch (e: AndroidImportException) {
            return Verified(0, 0, 0, 0, if (SecureStreamReader.isAllThis(bytes)) "Contraseña incorrecta o copia dañada." else "Ese archivo no es una copia de la bóveda.")
        } catch (e: Throwable) { return Verified(0, 0, 0, 0, "No se pudo leer la copia.") }
        val export = runCatching { json.decodeFromString(Export.serializer(), plain.decodeToString()) }.getOrNull()
            ?.takeIf { it.format == FORMAT } ?: return Verified(0, 0, 0, 0, "Ese archivo no es una copia de la bóveda.")
        var files = 0; var notes = 0; var broken = 0
        for (e in export.items) {
            if (e.data == null) { notes++; if (e.meta.kind == VaultMeta.FILE) broken++; continue }
            files++
            val b = VaultCrypto.unb64(e.data)
            // Un archivo que no se descodifica, o cuyo tamaño no es el anotado, no se podría recuperar.
            if (b == null || (e.meta.size > 0 && b.size.toLong() != e.meta.size)) broken++
        }
        return Verified(export.items.size, files, notes, broken)
    }

    /** Anota que una copia de la bóveda se comprobó bien (solo la fecha). */
    fun markVerified(store: Store, at: Long = Store.now()) = store.update { it.copy(vaultVerifiedAt = at) }

    /**
     * «Rellenar» lo encontrado en el texto del documento ([DocFields]) en un elemento de la bóveda: referencia, caducidad y aviso,
     * cifrados con él. Solo se llama cuando la persona lo confirma.
     */
    fun applyFound(store: Store, item: VaultItem, reference: String?, expires: String?, remindDays: Int?, category: String?) {
        val m = meta(item) ?: return
        val nm = m.copy(reference = reference ?: m.reference, expires = expires ?: m.expires, remindDays = remindDays ?: m.remindDays,
            noReminder = if (expires != null) false else m.noReminder, category = category ?: m.category)
        val updated = item.copy(meta = sealMeta(item.id, nm), remindOn = remindDay(nm))
        store.update { d -> d.copy(vault = d.vault.map { if (it.id == item.id) updated else it }).changed() }
    }

    /** «Deshacer lo rellenado»: vuelve a poner (cifrados) los datos de antes de [applyFound]. */
    fun restoreMeta(store: Store, itemId: String, m: VaultMeta) {
        val item = store.data.value.vault.firstOrNull { it.id == itemId } ?: return
        val updated = item.copy(meta = sealMeta(item.id, m), remindOn = remindDay(m))
        store.update { d -> d.copy(vault = d.vault.map { if (it.id == itemId) updated else it }).changed() }
    }

    /** Lo de una copia, ya cifrado con la clave de este iPhone y pendiente de anotar ([commitImport]). [error]: no se pudo leer. */
    class ImportReady internal constructor(internal val items: List<VaultItem>, internal val failed: Int, internal val error: String? = null)

    /**
     * Primera mitad de «Recuperar una copia», fuera del hilo principal: la abre y cifra lo que falta. **No escribe en los datos** (16-dic:
     * antes lo hacía desde el hilo de fondo, y un cambio hecho a la vez en cualquier parte de AllThis se podía perder). Lo que ya se puede
     * abrir se deja; lo que no (cifrado con una clave perdida) se sustituye, pero su archivo nuevo va con otro nombre hasta que se anota.
     */
    fun prepareImport(store: Store, bytes: ByteArray, password: String, s: Session): ImportReady {
        val done = ArrayList<VaultItem>()
        try {
            val plain = try { SecureStreamReader.decrypt(bytes, password) } catch (e: AndroidImportException) {
                return ImportReady(emptyList(), 0, if (SecureStreamReader.isAllThis(bytes)) "Contraseña incorrecta o copia dañada. No se ha cambiado nada." else "Ese archivo no es una copia de la bóveda.")
            }
            val export = runCatching { json.decodeFromString(Export.serializer(), plain.decodeToString()) }.getOrNull()
                ?.takeIf { it.format == FORMAT } ?: return ImportReady(emptyList(), 0, "Ese archivo no es una copia de la bóveda.")
            val have = store.data.value.vault.associateBy { it.id }
            var failed = 0
            for (item in export.items) {
                s.check()
                // El número da nombre al archivo: uno con otra cosa podría salirse de la carpeta. Se le pone otro y no se pierde.
                val e = if (item.id.length in 1..64 && item.id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }) item else item.copy(id = newId())
                val old = have[e.id]
                if (old != null && meta(old, s.key) != null) continue
                if (e.data == null) { done += VaultItem(e.id, sealMeta(e.id, e.meta, s.key), at = e.at, remindOn = remindDay(e.meta)); continue }
                val path = if (old?.path == null) null else "$DIR/${e.id}-${newId()}.bin"
                val ready = VaultCrypto.unb64(e.data)?.let { b -> prepareFile(b, e.meta.fileName.ifBlank { e.meta.title }, e.id, e.at,
                    info = { m -> e.meta.copy(kind = m.kind, title = e.meta.title.ifBlank { m.title }, fileName = m.fileName, mime = m.mime, size = m.size) },
                    remindOn = remindDay(e.meta), s = s, path = path) }
                if (ready == null) failed++ else done += ready.item
            }
            s.check()
            return ImportReady(done, failed)
        } catch (e: Throwable) { drop(done); throw e } finally { s.end() }
    }

    private fun drop(items: List<VaultItem>) { for (i in items) i.path?.let { p -> runCatching { Device.delete(p) } } }

    /** Segunda mitad, en el hilo principal: lo anota todo de una vez, o nada. Devuelve el mensaje para la persona. */
    fun commitImport(store: Store, r: ImportReady): String {
        r.error?.let { return it }
        if (key == null) { drop(r.items); return CLOSED }
        // Algo pudo entrar mientras se cifraba: lo que ya se puede abrir se queda como está.
        val now = store.data.value.vault.associateBy { it.id }
        val (skip, fresh) = r.items.partition { i -> now[i.id]?.let(::meta) != null }
        drop(skip.filter { i -> now[i.id]?.path != i.path })
        if (fresh.isNotEmpty()) {
            val ids = fresh.map { it.id }.toSet()
            if (!store.commit { d -> d.copy(vault = d.vault.filterNot { it.id in ids } + fresh).changed(fresh.size) }) { drop(fresh); return NOT_SAVED }
            // El cifrado con la clave perdida, ya sustituido.
            for (i in fresh) now[i.id]?.path?.takeIf { it != i.path }?.let { p -> runCatching { Device.delete(p) } }
        }
        val added = fresh.size
        return (if (added == 0) "La copia no tenía nada nuevo: ya estaba todo en la bóveda." else "Recuperado: $added elemento${if (added == 1) "" else "s"}. No se ha borrado nada.") +
            if (r.failed > 0) " ${r.failed} no se pudo guardar." else ""
    }

    /** Las dos mitades seguidas, en el mismo hilo. */
    fun importBytes(store: Store, bytes: ByteArray, password: String): String =
        if (key == null) "Abre primero la bóveda." else commitImport(store, prepareImport(store, bytes, password, session()))
}
