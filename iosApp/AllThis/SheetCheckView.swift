#if targetEnvironment(simulator)
import SwiftUI
import AllThisShared

/// Solo en el iPhone simulado y si la prueba lo pide: abre un documento ficticio en la hoja de iOS, para salir de la app y ver si se cierra.
/// `ALLTHIS_PRUEBA_HOJA`: «vista» o «compartir», y «-libre» si no hay nada protegido.
struct SheetCheckView: View {
    static var wanted: String? { ProcessInfo.processInfo.environment["ALLTHIS_PRUEBA_HOJA"] }
    @State private var left: Int32 = -1
    @State private var made: Int32 = -1
    private let clock = Timer.publish(every: 0.5, on: .main, in: .common).autoconnect()

    var body: some View {
        VStack {
            Text("temporales \(left)").accessibilityIdentifier("hoja-detras").padding(.top, 80)
            // La abre la prueba con un toque: una tarea se repetiría sola al volver a verse esta pantalla y abriría otro documento.
            Button("Abrir") {
                let what = Self.wanted ?? ""
                SheetCheck.shared.open(share: what.hasPrefix("compartir"), guarded: !what.hasSuffix("-libre"))
                made = SheetCheck.shared.leftovers()
            }.accessibilityIdentifier("hoja-abrir")
            Text("creadas \(made)").accessibilityIdentifier("hoja-creadas")
            Spacer()
        }
        .onAppear { if left < 0 { SheetCheck.shared.start() } }
        .onReceive(clock) { _ in left = SheetCheck.shared.leftovers() }
    }
}
#endif
