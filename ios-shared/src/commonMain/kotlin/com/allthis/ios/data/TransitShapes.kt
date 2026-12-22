package com.allthis.ios.data

/**
 * Trazado oficial de los viajes (shapes.txt de GTFS). Solo se dibuja lo que publica el operador: sin él no hay ninguna línea, y
 * nunca se unen paradas en línea recta.
 *
 * shapes.txt se guarda comprimido y suelto, sin el resto del ZIP, y se lee al pedir un trazado buscando solo ese shape_id (en
 * bytes, sin pasar el archivo entero a texto). Medido el 22-dic: Tuvisa 0,26 MB comprimido (1,1 MB sin comprimir), Bilbobus 1,2
 * (3,4), Alavabus 1,7 (5,0) y Bizkaibus 16,6 (39). Los últimos [KEEP] trazados se recuerdan. No es seguro entre hilos: quien lo
 * llama ([TransitRepo.shape]) lo hace de uno en uno.
 */
class TransitShapes internal constructor(private val packed: Zip.Packed) {
    private val cache = LinkedHashMap<String, List<LatLon>>()

    /** Puntos del trazado [shapeId] en orden, o vacío si el archivo no lo tiene o está roto. */
    fun of(shapeId: String): List<LatLon> {
        cache.remove(shapeId)?.let { cache[shapeId] = it; return it }
        val pts = runCatching { scan(packed.open(), shapeId) }.getOrDefault(emptyList())
        cache[shapeId] = pts
        while (cache.size > KEEP) cache.remove(cache.keys.first())
        return pts
    }

    companion object {
        /** Sin comprimir, más de esto no se guarda (no hay trazado antes que arriesgar la memoria del iPhone). */
        const val MAX_BYTES = 48 * 1024 * 1024
        /** Más puntos que esto en un trazado se toman por un archivo raro y no se dibujan. */
        const val MAX_POINTS = 20_000
        const val KEEP = 6

        internal fun of(zip: ByteArray, e: Zip.Entry): TransitShapes? =
            if (e.size <= 0 || e.size > MAX_BYTES) null else runCatching { TransitShapes(Zip.pack(zip, e)) }.getOrNull()

        /** Recorre shapes.txt línea a línea y se queda con las de [shapeId], ordenadas por shape_pt_sequence. */
        internal fun scan(b: ByteArray, shapeId: String): List<LatLon> {
            var end = lineEnd(b, 0)
            val head = GtfsCsv.split(b.decodeToString(0, end).removePrefix("\uFEFF").trimEnd('\r')).map { it.trim() }
            val iId = head.indexOf("shape_id"); val iLat = head.indexOf("shape_pt_lat")
            val iLon = head.indexOf("shape_pt_lon"); val iSeq = head.indexOf("shape_pt_sequence")
            if (iId < 0 || iLat < 0 || iLon < 0 || iSeq < 0 || shapeId.isEmpty()) return emptyList()
            val target = shapeId.encodeToByteArray()
            val found = ArrayList<Pair<Int, LatLon>>()
            var p = end + 1
            while (p < b.size) {
                end = lineEnd(b, p)
                if (mayMatch(b, p, end, iId, target)) {
                    val f = GtfsCsv.split(b.decodeToString(p, end).trimEnd('\r')).map { it.trim() }
                    if (f.getOrNull(iId) == shapeId) {
                        val lat = f.getOrNull(iLat)?.toDoubleOrNull(); val lon = f.getOrNull(iLon)?.toDoubleOrNull()
                        val seq = f.getOrNull(iSeq)?.toIntOrNull()
                        if (lat != null && lon != null && seq != null && LatLon(lat, lon).valid) found += seq to LatLon(lat, lon)
                        if (found.size > MAX_POINTS) return emptyList()
                    }
                }
                p = end + 1
            }
            return found.sortedBy { it.first }.map { it.second }
        }

        private fun lineEnd(b: ByteArray, from: Int): Int {
            var i = from
            while (i < b.size && b[i] != '\n'.code.toByte()) i++
            return i
        }

        /** Mira sin crear texto si el campo [col] de la línea puede ser [target]. Con comillas no lo sabe y dice que sí. */
        private fun mayMatch(b: ByteArray, start: Int, end: Int, col: Int, target: ByteArray): Boolean {
            var i = start
            var c = 0
            while (c < col) {
                while (i < end && b[i] != ','.code.toByte()) { if (b[i] == '"'.code.toByte()) return true; i++ }
                if (i >= end) return false
                i++; c++
            }
            var k = 0
            while (i < end && b[i] == ' '.code.toByte()) i++
            if (i < end && b[i] == '"'.code.toByte()) return true
            while (k < target.size) { if (i >= end || b[i] != target[k]) return false; i++; k++ }
            while (i < end && (b[i] == ' '.code.toByte() || b[i] == '\r'.code.toByte())) i++
            return i >= end || b[i] == ','.code.toByte()
        }
    }
}
