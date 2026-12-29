import SwiftUI
import AllThisShared

/// App de iPhone: toda la interfaz es la de Compose (ios-shared); aquí solo se abre su ventana.
@main
struct AllThisApp: App {
    // Accesos rápidos del icono (Añadir, Buscar, Leer QR, Traducir), como en Android: ver QuickActions.swift.
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    init() {
        // La traducción de Apple solo existe en Swift: se le pasa a la parte Kotlin al arrancar.
        TranslatorBridge.shared.impl = AppleTranslator()
        // IA local (MLX). En el iPhone simulado no hay GPU Metal compatible: sin motor, el Asistente usa reglas y lo dice.
        // Solo se registra: el modelo no se carga hasta que la persona lo usa en el Asistente.
        #if !targetEnvironment(simulator)
        LocalLlmBridge.shared.engine = MlxLocalLlm()
        #endif
        // Medidor de memoria para recomendar el modelo de IA (plan 3.7): solo mide, no carga nada.
        LocalLlmBridge.shared.memory = AppleMemoryProbe()
        // Alarmas de verdad (AlarmKit, iOS 26+): solo se registran; Kotlin decide cuándo pedir el permiso y qué alarmas poner.
        AlarmsBridge.shared.impl = AppleAlarms()
        // Color de los vídeos: el compositor tiene que ser de Swift. Solo se registra; se usa al ver o exportar un vídeo con color.
        VideoPainterBridge.shared.impl = AppleVideoPainter()
        // Delegado y botones de los avisos («Posponer 10 min», «Posponer 1 h», «Hecho»): iOS lo pide antes de terminar
        // de abrir la app para entregar el botón pulsado aunque la app estuviera cerrada.
        NotifierIosKt.installNotificationActions()
    }

    /// La app. En el iPhone simulado, una prueba puede pedir en su lugar una comprobación con piezas reales de iOS.
    @ViewBuilder private var content: some View {
        #if targetEnvironment(simulator)
        if VideoCheckView.wanted { VideoCheckView() } else if let n = VideoCheckView.scene { VideoSceneView(number: n) } else if PhotoCheckView.wanted { PhotoCheckView() } else if SheetCheckView.wanted != nil { SheetCheckView() } else if FinishCheckView.wanted != nil { FinishCheckView().ignoresSafeArea(.all) } else { ComposeView().ignoresSafeArea(.all) }
        #else
        ComposeView().ignoresSafeArea(.all)
        #endif
    }

    var body: some Scene {
        WindowGroup {
            content
                // Enlaces allthis://capturar?texto=…, allthis://gasto?importe=… y allthis://aparcar (Atajos de Apple, otras apps).
                // Kotlin (IncomingLinks) los valida y la app enseña una vista previa: no se guarda nada sin confirmar,
                // salvo allthis://aparcar, que guarda la ubicación si la hay y enseña siempre lo que ha hecho (con «Deshacer»).
                .onOpenURL { url in
                    _ = IncomingLinks.shared.handle(url: url.absoluteString)
                }
                // Enlaces web compartidos con la hoja de compartir de LiveContainer: LiveContainer no los entrega por openURL, sino
                // como actividad web (NSUserActivityTypeBrowsingWeb; TweakLoader/UIKit+GuestHooks.m, openUniversalLink). Kotlin solo
                // acepta http/https y, si también llega por la escena (QuickActions.swift), lo cuenta una vez.
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    if let url = activity.webpageURL {
                        _ = IncomingLinks.shared.handleWeb(url: url.absoluteString)
                    }
                }
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        // Envuelto para «agitar para deshacer» (Shake.swift).
        ShakeHostController(content: MainViewControllerKt.MainViewController())
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
