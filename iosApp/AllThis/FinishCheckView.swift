#if targetEnvironment(simulator)
import SwiftUI
import AllThisShared

/// Solo en el iPhone simulado y si la prueba lo pide: Inicio o AllEdit de verdad, con datos ficticios en un archivo aparte (ver FinishCheck.kt).
/// `ALLTHIS_PRUEBA_ACABADO`: la clave del tema, y «+alledit» detrás para abrir AllEdit.
struct FinishCheckView: UIViewControllerRepresentable {
    static var wanted: String? { ProcessInfo.processInfo.environment["ALLTHIS_PRUEBA_ACABADO"] }

    func makeUIViewController(context: Context) -> UIViewController {
        let what = Self.wanted ?? ""
        return FinishCheck.shared.controller(theme: what.replacingOccurrences(of: "+alledit", with: ""), studio: what.hasSuffix("+alledit"))
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
#endif
