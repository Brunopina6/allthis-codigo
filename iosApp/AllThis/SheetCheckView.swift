#if targetEnvironment(simulator)
import SwiftUI
import AllThisShared

/// Solo en el iPhone simulado y si la prueba lo pide: abre un documento ficticio en la hoja de iOS, para salir de la app y ver si se cierra.
/// `ALLTHIS_PRUEBA_HOJA`: «vista» o «compartir», y «-libre» si no hay nada protegido.
struct SheetCheckView: View {
    static var wanted: String? { ProcessInfo.processInfo.environment["ALLTHIS_PRUEBA_HOJA"] }
    @State private var left: Int32 = -1
    private let clock = Timer.publish(every: 0.5, on: .main, in: .common).autoconnect()

    var body: some View {
        VStack {
            Text("temporales \(left)").accessibilityIdentifier("hoja-detras").padding(.top, 80)
            Spacer()
        }
        .onReceive(clock) { _ in left = SheetCheck.shared.leftovers() }
        .task {
            let what = Self.wanted ?? ""
            // La ventana tiene que estar puesta para enseñar algo encima.
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            SheetCheck.shared.open(share: what.hasPrefix("compartir"), guarded: !what.hasSuffix("-libre"))
        }
    }
}
#endif
