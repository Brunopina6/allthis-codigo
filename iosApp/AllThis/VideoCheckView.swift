#if targetEnvironment(simulator)
import Combine
import SwiftUI
import AllThisShared

/// Solo en el iPhone simulado, y solo si la prueba lo pide al abrir la app: en la IPA este archivo queda vacío.
/// Comprueba con vídeos de verdad que poner color no gira la imagen (ver VideoCheck.kt) y enseña los fotogramas.
struct VideoCheckView: View {
    static var wanted: Bool { ProcessInfo.processInfo.environment["ALLTHIS_PRUEBA_VIDEO"] == "1" || cuts }
    /// Varios trozos con sonido (ver VideoCutsCheck.kt), en vez del color.
    static var cuts: Bool { part != nil }
    /// Cuál de las dos partes: juntas no caben en el tiempo de una prueba.
    static var part: Int32? { ProcessInfo.processInfo.environment["ALLTHIS_PRUEBA_TROZOS"].flatMap(Int32.init) }
    static var scene: Int? { ProcessInfo.processInfo.environment["ALLTHIS_PRUEBA_ESCENA"].flatMap(Int.init) }

    private struct Frame: Identifiable { let id: Int; let name: String; let image: UIImage }
    @State private var frames: [Frame] = []
    @State private var lines: [String] = []
    @State private var result = "TRABAJANDO"

    var body: some View {
        ScrollView {
            Text(result).font(.headline).accessibilityIdentifier("video-resultado")
            // Todo lo que ha dicho, para que la prueba lo guarde.
            Text("Detalle").font(.caption).accessibilityIdentifier("video-detalle").accessibilityLabel(lines.joined(separator: "\n"))
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 3), count: 6), spacing: 3) {
                ForEach(frames) { f in
                    VStack(spacing: 0) {
                        Image(uiImage: f.image).resizable().scaledToFit().frame(height: 50)
                        Text(f.name).font(.system(size: 5)).lineLimit(3).frame(height: 20)
                    }
                }
            }
        }
        .padding(.top, 50)
        .task {
            let part = Self.part
            DispatchQueue.global(qos: .userInitiated).async {
                let say: (String) -> Void = { line in NSLog("PRUEBA-VIDEO %@", line); DispatchQueue.main.async { lines.append(line) } }
                let bad = part != nil ? VideoCutsCheck.shared.run(part: part!, say: say) : VideoCheck.shared.run(
                    say: say,
                    show: { name, image in DispatchQueue.main.async { frames.append(Frame(id: frames.count, name: name, image: image)) } }
                )
                DispatchQueue.main.async { result = "FIN \(bad) fallos" }
            }
        }
    }
}

/// La vista previa del editor en pantalla, con un vídeo ficticio y un botón para poner y quitar el color.
struct VideoSceneView: View {
    let number: Int
    @State private var scene: VideoCheck.VideoScene?
    @State private var state = "ESPERA"
    @State private var colored = false
    @State private var recovered = false
    @State private var redone = 0
    private let tick = Timer.publish(every: 0.5, on: .main, in: .common).autoconnect()

    var body: some View {
        VStack(spacing: 20) {
            Text(state).accessibilityIdentifier("escena-estado")
            Button(colored ? "Quitar color" : "Poner color") { colored.toggle(); scene?.color(on: colored) }.accessibilityIdentifier("escena-color")
            Button("Fallo de iOS") { recovered = false; scene?.fail() }.accessibilityIdentifier("escena-fallo")
            Text(recovered ? "recuperada" : "sin fallo").accessibilityIdentifier("escena-recuperada")
            Text("\(redone)").accessibilityIdentifier("escena-reintentos")
            if let scene {
                Holder(view: scene.view)
                    .frame(width: number % 2 == 0 ? 320 : 240, height: number % 2 == 0 ? 240 : 320)
                    .accessibilityElement().accessibilityIdentifier("escena-video")
            }
        }
        .task { VideoCheck.shared.scene(n: Int32(number)) { made, why in scene = made; if made == nil { state = "ERROR \(why)" } } }
        .onReceive(tick) { _ in if let scene { state = scene.state; recovered = scene.recovered; redone = Int(scene.redone) } }
    }

    private struct Holder: UIViewRepresentable {
        let view: UIView
        func makeUIView(context: Context) -> UIView { view }
        func updateUIView(_ uiView: UIView, context: Context) {}
    }
}
#endif
