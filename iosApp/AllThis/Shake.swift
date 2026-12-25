import UIKit
import AllThisShared

/// Contenedor de la interfaz de Compose que escucha el gesto de agitar el iPhone (9-dic): «agitar para deshacer» deshace lo
/// último de esta sesión (Kotlin: ShakeBridge y Store.undoLast). iOS entrega el gesto al primero que responde y,
/// si nadie lo usa, sube por la cadena hasta aquí. No pide ningún permiso (no usa los sensores de movimiento).
final class ShakeHostController: UIViewController {
    private let content: UIViewController

    init(content: UIViewController) {
        self.content = content
        super.init(nibName: nil, bundle: nil)
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) no se usa") }

    override func viewDidLoad() {
        super.viewDidLoad()
        addChild(content)
        content.view.frame = view.bounds
        content.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(content.view)
        content.didMove(toParent: self)
        // Pantalla privada (plan 3.6, 10-dic): avisa a Kotlin cuando empieza o acaba una grabación o duplicación de la escena.
        if #available(iOS 17.0, *) {
            registerForTraitChanges([UITraitSceneCaptureState.self]) { (_: ShakeHostController, _: UITraitCollection) in
                InicioIosKt.screenCaptureChanged()
            }
        }
    }

    override var canBecomeFirstResponder: Bool { true }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        // Si nadie más es el primero en responder (no hay un campo de texto activo), lo es este, para recibir el gesto.
        becomeFirstResponder()
    }

    override func motionEnded(_ motion: UIEvent.EventSubtype, with event: UIEvent?) {
        if motion == .motionShake {
            ShakeBridge.shared.shaken()
        } else {
            super.motionEnded(motion, with: event)
        }
    }

    // La barra de estado y el gesto de inicio los decide la interfaz de Compose.
    override var childForStatusBarStyle: UIViewController? { content }
    override var childForHomeIndicatorAutoHidden: UIViewController? { content }
    override var childForScreenEdgesDeferringSystemGestures: UIViewController? { content }
}
