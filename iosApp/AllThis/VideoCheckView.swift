#if targetEnvironment(simulator)
import SwiftUI
import AllThisShared

/// Solo en el iPhone simulado, y solo si la prueba lo pide al abrir la app: en la IPA este archivo queda vacío.
/// Comprueba con vídeos de verdad que poner color no gira la imagen (ver VideoCheck.kt) y enseña los fotogramas.
struct VideoCheckView: View {
    static var wanted: Bool { ProcessInfo.processInfo.environment["ALLTHIS_PRUEBA_VIDEO"] == "1" }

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
            DispatchQueue.global(qos: .userInitiated).async {
                let bad = VideoCheck.shared.run(
                    say: { line in NSLog("PRUEBA-VIDEO %@", line); DispatchQueue.main.async { lines.append(line) } },
                    show: { name, image in DispatchQueue.main.async { frames.append(Frame(id: frames.count, name: name, image: image)) } }
                )
                DispatchQueue.main.async { result = "FIN \(bad) fallos" }
            }
        }
    }
}
#endif
