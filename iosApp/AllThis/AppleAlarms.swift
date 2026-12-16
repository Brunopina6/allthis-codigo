import Foundation
import SwiftUI
import AllThisShared
#if canImport(AlarmKit)
import AlarmKit
import ActivityKit
import AppIntents
#endif

/// Alarmas de verdad con AlarmKit (iOS 26 o posterior): suenan con el iPhone en silencio y a pantalla completa, con el botón
/// «Parar» del sistema. La parte Kotlin (AvisosFiables.kt, AlarmLedger.kt y AlarmsIos.kt) decide qué alarmas tocan y cuáles se quitan, y comprueba antes que la app que
/// se ejecuta declara `NSAlarmKitUsageDescription` (dentro de LiveContainer, la de LiveContainer); aquí solo se ponen y se quitan.
/// Solo alarmas de fecha fija (`.fixed`): sin cuenta atrás ni botones propios, que necesitan una extensión o intents.
/// Los avisos a Kotlin pueden ir desde cualquier hilo (Kotlin los pasa al principal).
final class AppleAlarms: NSObject, NativeAlarms {
    /// Registro propio de las alarmas de AllThis (clave del aviso → «uuid|segundos|título»): dentro de LiveContainer,
    /// `AlarmManager.alarms` también devuelve las de otras apps invitadas, y esas no se tocan nunca.
    static let registryKey = "allthis.alarmas.registro"
    /// La última sincronización lanzada (la siguiente la espera) y el cerrojo que protege la variable.
    private let syncLock = NSLock()
    private var lastSync: Task<Void, Never>?

    func available() -> Bool {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) { return true }
        #endif
        return false
    }

    func authorization() -> Int32 {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            switch AlarmManager.shared.authorizationState {
            case .notDetermined: return 0
            case .denied: return 1
            case .authorized: return 2
            @unknown default: return 0
            }
        }
        #endif
        return -1
    }

    func requestPermission(done: @escaping (String?) -> Void) {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            Task {
                do {
                    let state = try await AlarmManager.shared.requestAuthorization()
                    done(state == .authorized ? nil : "No diste permiso para las alarmas. Puedes activarlo en Ajustes del iPhone.")
                } catch {
                    done("iOS no ha dejado pedir el permiso de alarmas.")
                }
            }
            return
        }
        #endif
        done("Las alarmas de verdad necesitan iOS 26 o posterior.")
    }

    func sync(alarms: [AlarmSpec], done: @escaping ([String]) -> Void) {
        #if canImport(AlarmKit)
        if #available(iOS 26.0, *) {
            // Una tras otra (revisión del 10-dic): cada una espera a que acabe la anterior. Si dos corrieran a la vez, las dos verían
            // la misma alarma como nueva y la pondrían dos veces, y solo una quedaría en el registro (la otra no se cancelaría nunca).
            // Kotlin ya las pone en cola (ReminderDelivery); esto lo asegura también aquí.
            syncLock.lock()
            let previous = lastSync
            lastSync = Task {
                _ = await previous?.value
                let keys = await withCheckedContinuation { (c: CheckedContinuation<[String], Never>) in
                    AlarmLedger.shared.sync(door: AlarmKitDoor(), wanted: alarms, done: { c.resume(returning: $0) })
                }
                done(keys)
            }
            syncLock.unlock()
            return
        }
        #endif
        done([])
    }
}

#if canImport(AlarmKit)
/// Metadatos de las alarmas de AllThis: no hacen falta datos (AlarmKit los exige como tipo).
@available(iOS 26.0, *)
struct AllThisAlarmData: AlarmMetadata {}

/// Las llamadas a iOS que pide `AlarmLedger` (Kotlin), que es quien decide: aquí no se quita ni se pone nada por cuenta propia.
@available(iOS 26.0, *)
final class AlarmKitDoor: NSObject, AlarmDoor {
    /// nil = iOS no lo dice ahora. Nunca una lista vacía en su lugar: parecería que no hay ninguna sonando.
    func current() -> [LiveAlarm]? {
        guard let list = try? AlarmManager.shared.alarms else { return nil }
        return list.map { LiveAlarm(id: $0.id.uuidString, ringing: $0.state == .alerting) }
    }

    func allowed() -> Bool { AlarmManager.shared.authorizationState == .authorized }

    func cancel(id: String) -> Bool {
        guard let uuid = UUID(uuidString: id) else { return true }
        do { try AlarmManager.shared.cancel(id: uuid); return true } catch { return false }
    }

    func freshId() -> String { UUID().uuidString }

    func now() -> Int64 { Int64(Date().timeIntervalSince1970) }

    func readRegistry() -> [String: String] {
        UserDefaults.standard.dictionary(forKey: AppleAlarms.registryKey) as? [String: String] ?? [:]
    }

    func writeRegistry(registry: [String: String]) {
        UserDefaults.standard.set(registry, forKey: AppleAlarms.registryKey)
    }

    func schedule(id: String, title: String, epochSeconds: Int64, done: @escaping (String?) -> Void) {
        guard let uuid = UUID(uuidString: id) else { done("id"); return }
        let attributes = AlarmAttributes<AllThisAlarmData>(
            presentation: AlarmPresentation(alert: Self.makeAlert(title), countdown: nil, paused: nil),
            metadata: AllThisAlarmData(),
            tintColor: Color.orange)
        let configuration = AlarmManager.AlarmConfiguration<AllThisAlarmData>.alarm(
            schedule: .fixed(Date(timeIntervalSince1970: TimeInterval(epochSeconds))),
            attributes: attributes,
            stopIntent: nil,
            secondaryIntent: nil,
            sound: .default)
        Task {
            do {
                _ = try await AlarmManager.shared.schedule(id: uuid, configuration: configuration)
                done(nil)
            } catch {
                done("\(error)")
            }
        }
    }

    /// La alerta de la alarma (revisión del 10-dic). `init(title:secondaryButton:secondaryButtonBehavior:)`, con el botón de parar
    /// del sistema, solo existe desde iOS 26.1 (y desde el SDK de Xcode 26.1, Swift 6.2.1); en iOS 26.0 hay que usar el de
    /// `stopButton:`, obsoleto desde 26.1. Así compila con el SDK 26.0 y con el 26.1 o posterior, y funciona en los dos sistemas.
    private static func makeAlert(_ title: String) -> AlarmPresentation.Alert {
        let text = LocalizedStringResource(stringLiteral: title)
        #if compiler(>=6.2.1)
        if #available(iOS 26.1, *) {
            return AlarmPresentation.Alert(title: text, secondaryButton: nil, secondaryButtonBehavior: nil)
        }
        #endif
        return AlarmPresentation.Alert(
            title: text,
            stopButton: AlarmButton(text: "Parar", textColor: .white, systemImageName: "stop.circle"),
            secondaryButton: nil,
            secondaryButtonBehavior: nil)
    }
}
#endif
