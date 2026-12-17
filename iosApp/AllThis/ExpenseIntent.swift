import AppIntents
import Foundation
import UserNotifications
import AllThisShared

// Acción de Atajos «Registrar gasto en AllThis» (10-dic, plan 3.1 y docs/IOS_CAPTURA_GASTOS_ENCARGO.md, «Modo doble»).
// Solo sirve con AllThis instalada directamente (SideStore o App Store): dentro de LiveContainer iOS no registra las acciones de
// la app invitada (LiveContainer #1567) y se usa el buzón de Recordatorios.
//
// La acción NO toca los datos de AllThis (con el iPhone bloqueado podrían no poder leerse): deja cada gasto como un archivo JSON en
// «Application Support/BuzonGastos», con el mismo formato que el buzón de Recordatorios ({"v":1,"tipo":"gasto","fuente":…}).
// AllThis lo lee al abrirse o al volver a ella (ExpenseCapture.syncDrop), lo vacía y lo marca como tratado.
// Revisión del 10-dic: antes de escribir, pregunta al lector de AllThis (Kotlin, funciones puras que no leen datos) si es un pago:
//   - si no lo es (un código, OTP, saldo, promoción o ingreso), el archivo lleva solo ese código, nunca el texto;
//   - el aviso «Gasto recibido» sale solo si es un pago que se va a guardar (no en pausa, ni con la fuente apagada, ni rechazado)
//     y, con Finanzas protegida, sin importe ni comercio.
// No se compila en Windows: se comprueba en la CI (macos-26, Xcode 26).

/// De dónde viene el gasto (lo que se elige en la acción). Los valores son los de `CaptureSource` en Kotlin.
enum FuenteGasto: String, AppEnum {
    case walletAviso = "wallet-aviso"
    case transaccion = "transaccion"
    case kutxabank = "kutxabank"
    case banco = "banco"

    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Fuente del gasto"
    static let caseDisplayRepresentations: [FuenteGasto: DisplayRepresentation] = [
        .walletAviso: "Aviso de Wallet",
        .transaccion: "Transacción (al acercar el iPhone)",
        .kutxabank: "Aviso de Kutxabank",
        .banco: "Aviso de otro banco",
    ]
}

/// «Registrar gasto en AllThis»: recibe lo que da la automatización (todo opcional) y lo deja en el buzón de archivos.
struct RegistrarGastoIntent: AppIntent {
    static let title: LocalizedStringResource = "Registrar gasto en AllThis"
    static let description = IntentDescription("Anota en AllThis un pago con Apple Pay a partir de la automatización «Transacción» o del aviso de Wallet o del banco. Entra en Finanzas al abrir AllThis; no abre la app.")

    // Respaldo para iOS 17–25 (obsoleto desde iOS 26, donde manda `supportedModes`).
    static let openAppWhenRun: Bool = false

    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .background }

    @Parameter(title: "Fuente")
    var fuente: FuenteGasto?

    @Parameter(title: "Título del aviso")
    var titulo: String?

    @Parameter(title: "Subtítulo del aviso")
    var subtitulo: String?

    @Parameter(title: "Cuerpo del aviso")
    var cuerpo: String?

    @Parameter(title: "Importe")
    var importe: String?

    /// Solo hace falta si el importe llega sin símbolo («12.50»): «EUR», «USD», «€», «$»… Con símbolo manda el del importe.
    @Parameter(title: "Moneda")
    var moneda: String?

    @Parameter(title: "Comercio")
    var comercio: String?

    @Parameter(title: "Tarjeta")
    var tarjeta: String?

    /// La fecha del aviso o del pago. Si iOS ejecuta la automatización con retraso, el gasto queda con esta y no con la de ejecución.
    @Parameter(title: "Fecha del pago")
    var fecha: Date?

    // 17-dic (iPhone real, iOS 27): al desplegar la flecha de la acción no salía ningún campo, así que con «Transacción» no se
    // podían conectar Importe ni Comercio. Van en la frase principal, que se ve siempre; el resto sigue tras la flecha.
    // tools/check_ios_actions.py lo exige en la CI. Los nombres de los parámetros no cambian: los atajos ya creados siguen valiendo.
    static var parameterSummary: some ParameterSummary {
        Summary("Registrar gasto de \(\.$importe) en \(\.$comercio) desde \(\.$fuente) en AllThis") {
            \.$cuerpo
            \.$moneda
            \.$tarjeta
            \.$fecha
            \.$titulo
            \.$subtitulo
        }
    }

    func perform() async throws -> some IntentResult & ReturnsValue<String> {
        var campos: [String: String] = [:]
        campos["fuente"] = fuente?.rawValue ?? ""
        campos["titulo"] = titulo ?? ""
        campos["subtitulo"] = subtitulo ?? ""
        campos["cuerpo"] = cuerpo ?? ""
        campos["importe"] = importe ?? ""
        campos["moneda"] = moneda ?? ""
        campos["comercio"] = comercio ?? ""
        campos["tarjeta"] = tarjeta ?? ""
        let vacio = campos.values.allSatisfy { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        if vacio { return .result(value: "No llegó ningún dato del pago: no se ha anotado nada.") }
        if let f = fecha {
            let dia = ISO8601DateFormatter()
            dia.formatOptions = [.withFullDate]
            dia.timeZone = TimeZone.current
            campos["fecha"] = dia.string(from: f)
            campos["momento"] = String(Int64(f.timeIntervalSince1970 * 1000))
        }
        // Lo que no es un pago no se guarda: solo el código, para el historial de AllThis.
        if let codigo = ExpenseCapture.shared.actionCheck(fields: campos) {
            try BuzonGastos.guardar(["fuente": campos["fuente"] ?? "", "descartado": codigo])
            return .result(value: "No parece un pago: AllThis no guarda el texto del aviso.")
        }
        try BuzonGastos.guardar(campos)
        // Sin importe no se pierde ni se cuenta: espera en AllThis a que la persona lo escriba (16-dic).
        if ExpenseCapture.shared.actionNeedsAmount(fields: campos) {
            return .result(value: "Ha llegado sin importe: AllThis lo guarda aparte, en Captura automática de gastos, para que lo completes.")
        }
        await BuzonGastos.avisarSiToca(campos)
        return .result(value: "Gasto enviado a AllThis. Entrará en Finanzas al abrir la app.")
    }
}

/// Atajos de la app: salen solos en la app Atajos y en Spotlight, sin tener que crearlos. Es el ÚNICO AppShortcutsProvider del target
/// y iOS admite como mucho 10 atajos de app: el de gastos de Wallet y 9 de las acciones propias (AllThisActionsIntents.swift, 10-dic).
/// «Guardar aparcamiento» y «Exportar copia» quedan como acciones dentro de Atajos. Cada frase lleva el nombre de la app.
/// Con SideStore no se cuenta con Siri: las frases sirven para encontrarlos en Atajos y Spotlight. La lista la comprueba
/// AccionesPropiasTest (que no pasen de 10 y que coincidan con OwnAutomations.appShortcutIds).
struct AllThisAtajos: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: RegistrarGastoIntent(),
            phrases: [
                "Registrar gasto en \(.applicationName)",
                "Anotar gasto en \(.applicationName)",
            ],
            shortTitle: "Registrar gasto",
            systemImageName: "eurosign.circle"
        )
        // Revisión 10-dic: el tipo va en la frase como parámetro (un AppEnum, valores fijos), así «Apuntar un Ingreso en AllThis»
        // apunta un ingreso de verdad. Sin tipo en la frase («Apuntar un movimiento…»), Atajos lo pregunta: el parámetro no tiene
        // valor por defecto (antes valía «gasto» y la frase del ingreso apuntaba un gasto). Se comprueba en la CI.
        AppShortcut(
            intent: ApuntarMovimientoIntent(),
            phrases: [
                "Apuntar un movimiento en \(.applicationName)",
                "Apuntar un \(\.$tipo) en \(.applicationName)",
            ],
            shortTitle: "Gasto o ingreso",
            systemImageName: "plusminus.circle"
        )
        AppShortcut(
            intent: ConsultarSaldoIntent(),
            phrases: [
                "Consultar mi saldo en \(.applicationName)",
                "Cuánto llevo gastado en \(.applicationName)",
            ],
            shortTitle: "Saldo y gastos",
            systemImageName: "chart.bar"
        )
        AppShortcut(
            intent: AnadirRecordatorioIntent(),
            phrases: ["Añadir un recordatorio en \(.applicationName)"],
            shortTitle: "Recordatorio",
            systemImageName: "bell"
        )
        AppShortcut(
            intent: CrearCuentaAtrasIntent(),
            phrases: ["Crear una cuenta atrás en \(.applicationName)"],
            shortTitle: "Cuenta atrás",
            systemImageName: "hourglass"
        )
        AppShortcut(
            intent: ApuntarHorasExtraIntent(),
            phrases: ["Apuntar horas extra en \(.applicationName)"],
            shortTitle: "Horas extra",
            systemImageName: "clock.badge.checkmark"
        )
        AppShortcut(
            intent: AnadirCompraIntent(),
            phrases: ["Añadir a la lista de la compra de \(.applicationName)"],
            shortTitle: "Añadir a la compra",
            systemImageName: "cart.badge.plus"
        )
        AppShortcut(
            intent: VerCompraIntent(),
            phrases: ["Ver la lista de la compra de \(.applicationName)"],
            shortTitle: "Lista de la compra",
            systemImageName: "cart"
        )
        AppShortcut(
            intent: CrearNotaIntent(),
            phrases: ["Crear una nota en \(.applicationName)"],
            shortTitle: "Nota",
            systemImageName: "note.text"
        )
        AppShortcut(
            intent: ProximasAlarmasIntent(),
            phrases: ["Próximas alarmas de \(.applicationName)"],
            shortTitle: "Próximas alarmas",
            systemImageName: "alarm"
        )
    }
}

/// La carpeta compartida con la parte Kotlin (ExpenseDropIos.kt): mismos nombres.
enum BuzonGastos {
    static func carpeta() throws -> URL {
        let base = try FileManager.default.url(for: .applicationSupportDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
        let dir = base.appendingPathComponent("BuzonGastos", isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true,
                                                    attributes: [.protectionKey: FileProtectionType.completeUntilFirstUserAuthentication])
        }
        return dir
    }

    /// Escribe `gasto-<ms>-<uuid>.json`. Protección «hasta el primer desbloqueo»: se puede escribir con el iPhone bloqueado.
    static func guardar(_ campos: [String: String]) throws {
        var obj: [String: Any] = ["v": 1, "tipo": "gasto"]
        for (k, v) in campos where !v.isEmpty { obj[k] = String(v.prefix(4000)) }
        let ms = Int64(Date().timeIntervalSince1970 * 1000)
        obj["creado"] = String(ms)
        let data = try JSONSerialization.data(withJSONObject: obj, options: [])
        let url = try carpeta().appendingPathComponent("gasto-\(ms)-\(UUID().uuidString).json")
        try data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    /// Aviso al pagar, solo si la persona lo activó en AllThis (marca `avisar-gasto` que deja Kotlin, con la pausa, las fuentes
    /// apagadas y si Finanzas está protegida), si es un pago que se va a guardar y si hay permiso. El texto lo decide Kotlin.
    static func avisarSiToca(_ campos: [String: String]) async {
        guard let dir = try? carpeta() else { return }
        guard let marca = try? String(contentsOf: dir.appendingPathComponent("avisar-gasto"), encoding: .utf8) else { return }
        guard let aviso = ExpenseCapture.shared.actionNotice(fields: campos, flag: marca) else { return }
        let center = UNUserNotificationCenter.current()
        let settings = await center.notificationSettings()
        guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
        let partes = aviso.split(separator: "\n", maxSplits: 1, omittingEmptySubsequences: false).map(String.init)
        let content = UNMutableNotificationContent()
        content.title = partes.first ?? "Gasto recibido"
        content.body = partes.count > 1 ? partes[1] : "Entrará en Finanzas al abrir AllThis."
        // Identificador propio de AllThis (no lo pisa la reprogramación de avisos, que solo toca los pendientes).
        let request = UNNotificationRequest(identifier: "allthis.captura.\(UUID().uuidString)", content: content, trigger: nil)
        try? await center.add(request)
    }
}
