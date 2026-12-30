import AVFoundation
import AllThisShared

/// Color de los vídeos. AVFoundation crea ella misma el compositor a partir de su clase, y eso solo se puede escribir en Swift.
/// Aquí no se calcula nada: cada fotograma se le pasa a Kotlin (VideoPaintIos.kt), que lo coloca y le pone el color.
final class AppleVideoPainter: NSObject, NativeVideoPainter {
    func instruction(job: VideoJob) -> Any { PaintInstruction(job: job) }

    func install(composition: Any) {
        (composition as? AVMutableVideoComposition)?.customVideoCompositorClass = PaintCompositor.self
    }
}

/// Qué hay que pintar y cuándo. No cambia después de crearse.
final class PaintInstruction: NSObject, AVVideoCompositionInstructionProtocol, @unchecked Sendable {
    let job: VideoJob
    let timeRange: CMTimeRange
    let requiredSourceTrackIDs: [NSValue]?
    let enablePostProcessing = false
    /// Cierto en una transición: la imagen cambia aunque los vídeos no se muevan.
    let containsTweening: Bool
    let passthroughTrackID: CMPersistentTrackID = kCMPersistentTrackID_Invalid

    init(job: VideoJob) {
        self.job = job
        containsTweening = job.moves
        timeRange = CMTimeRange(start: CMTime(value: job.start, timescale: job.scale), duration: CMTime(value: job.length, timescale: job.scale))
        requiredSourceTrackIDs = job.tracks.map { NSNumber(value: $0.int32Value) }
        super.init()
    }
}

final class PaintCompositor: NSObject, AVVideoCompositing, @unchecked Sendable {
    // Sin declarar que admite HDR ni color ancho, AVFoundation entrega los fotogramas ya en color normal (Rec. 709).
    var sourcePixelBufferAttributes: [String: any Sendable]? {
        [kCVPixelBufferPixelFormatTypeKey as String: [kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange, kCVPixelFormatType_32BGRA]]
    }

    var requiredPixelBufferAttributesForRenderContext: [String: any Sendable] {
        [kCVPixelBufferPixelFormatTypeKey as String: [kCVPixelFormatType_32BGRA]]
    }

    func renderContextChanged(_ newRenderContext: AVVideoCompositionRenderContext) {}

    /// Se pinta aquí mismo, en la cola de AVFoundation: nunca queda nada pendiente que cancelar.
    func startRequest(_ asyncVideoCompositionRequest: AVAsynchronousVideoCompositionRequest) {
        guard let instruction = asyncVideoCompositionRequest.videoCompositionInstruction as? PaintInstruction else {
            asyncVideoCompositionRequest.finish(with: NSError(domain: "AllThis.video", code: 2))
            return
        }
        instruction.job.paint(request: asyncVideoCompositionRequest)
    }
}
