#if targetEnvironment(simulator)
import SwiftUI
import AllThisShared

/// Solo en el iPhone simulado, y solo si la prueba lo pide al abrir la app: en la IPA este archivo queda vacío.
/// Exporta fotos ficticias con capas encima usando el motor de iOS (ver PhotoCheck.kt y PhotoCases.kt) y enseña cómo salen.
struct PhotoCheckView: View {
    static var wanted: Bool { ProcessInfo.processInfo.environment["ALLTHIS_PRUEBA_FOTO"] == "1" }

    private struct Shot: Identifiable { let id: Int; let name: String; let image: UIImage }
    @State private var shots: [Shot] = []
    @State private var lines: [String] = []
    @State private var result = "TRABAJANDO"

    var body: some View {
        ScrollView {
            Text(result).font(.headline).accessibilityIdentifier("foto-resultado")
            Text("Detalle").font(.caption).accessibilityIdentifier("foto-detalle").accessibilityLabel(lines.joined(separator: "\n"))
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 2), spacing: 6) {
                ForEach(shots) { s in
                    VStack(spacing: 2) {
                        // Morado detrás: así se ve qué partes son transparentes.
                        Image(uiImage: s.image).resizable().scaledToFit().background(Color.purple).frame(height: 130)
                        Text(s.name).font(.system(size: 9)).lineLimit(2)
                    }
                }
            }
        }
        .padding(.top, 50)
        .task {
            DispatchQueue.global(qos: .userInitiated).async {
                let bad = PhotoCheck.shared.run(
                    say: { line in NSLog("PRUEBA-FOTO %@", line); DispatchQueue.main.async { lines.append(line) } },
                    show: { name, image in DispatchQueue.main.async { shots.append(Shot(id: shots.count, name: name, image: image)) } }
                )
                DispatchQueue.main.async { result = "FIN \(bad) fallos" }
            }
        }
    }
}
#endif
