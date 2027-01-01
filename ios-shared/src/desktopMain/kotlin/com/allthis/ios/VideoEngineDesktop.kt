package com.allthis.ios.data

/** Escritorio: AVFoundation no existe y no se ofrece; las pruebas ponen uno de mentira. */
internal interface VideoFake {
    fun info(path: String): Pair<VideoSource?, String?>
    fun sound(path: String): Pair<Long?, String?>
    fun lift(path: String, from: Long, to: Long, long: Long, out: String, go: () -> Boolean): Pair<Long?, String?>
    fun levels(path: String, step: Long): List<Float>?
    fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit)
    fun blank(path: String, long: Long, go: () -> Boolean): String?
    fun export(plan: VideoPlan, dir: String, out: String, bits: Int, draw: VideoDraw?, go: () -> Boolean, progress: (Float) -> Unit): String?
    fun player(onTime: (Long) -> Unit, onEnd: () -> Unit, onError: (String) -> Unit): VideoPlayer
}

internal actual object VideoEngine {
    private const val NO = "Solo se puede en el iPhone."
    var fake: VideoFake? = null
    actual val available: Boolean get() = fake != null
    var painter = true
    actual val paints: Boolean get() = painter
    actual fun info(path: String): Pair<VideoSource?, String?> = fake?.info(path) ?: (null to NO)
    actual fun sound(path: String): Pair<Long?, String?> = fake?.sound(path) ?: (null to NO)
    actual fun lift(path: String, from: Long, to: Long, long: Long, out: String, go: () -> Boolean): Pair<Long?, String?> = fake?.lift(path, from, to, long, out, go) ?: (null to NO)
    actual fun levels(path: String, step: Long): List<Float>? = fake?.levels(path, step)
    actual fun frames(path: String, times: List<Long>, side: Int, go: () -> Boolean, each: (Long, ByteArray) -> Unit) { fake?.frames(path, times, side, go, each) }
    actual fun frameAt(path: String, t: Long, side: Int, go: () -> Boolean): ByteArray? { var b: ByteArray? = null; fake?.frames(path, listOf(t), side, go) { _, x -> b = x }; return b }
    actual fun blank(path: String, long: Long, go: () -> Boolean): String? = fake.let { if (it == null) NO else it.blank(path, long, go) }
    actual fun export(plan: VideoPlan, dir: String, out: String, bits: Int, draw: VideoDraw?, go: () -> Boolean, progress: (Float) -> Unit): String? = fake?.let { return it.export(plan, dir, out, bits, draw, go, progress) } ?: NO
}

internal actual fun keepAwake(who: Any, on: Boolean) { if (on) Awakened += who else Awakened -= who }
/** Quién pide que la pantalla no se apague. */
internal val Awakened = mutableSetOf<Any>()

internal actual fun videoPlayer(onTime: (Long) -> Unit, onEnd: () -> Unit, onError: (String) -> Unit): VideoPlayer = VideoEngine.fake!!.player(onTime, onEnd, onError)

internal actual object VideoPicker {
    /** Lo que se elige; con [hold], «se está trayendo» hasta [deliver] o cancelar. */
    var choice: List<String> = emptyList(); var error: String? = null; var hold = false; var limit = 0
    private var waiting: ((List<String>, String?) -> Unit)? = null
    actual fun pick(limit: Int, onStart: (Int) -> Unit, onResult: (List<String>, String?) -> Unit) { this.limit = limit; if (choice.isEmpty()) return onResult(emptyList(), error); onStart(choice.size); if (hold) waiting = onResult else onResult(choice, error) }
    actual fun pickFile(onResult: (List<String>, String?) -> Unit) = onResult(choice, error)
    actual fun pickSound(onResult: (String?, String?) -> Unit) = onResult(choice.firstOrNull(), error)
    actual fun cancel() { waiting?.invoke(emptyList(), null); waiting = null }
    fun deliver() { waiting?.invoke(choice, error); waiting = null }
}
