import XCTest

/// El acabado aprobado, dibujado por iOS: Inicio en cristal menta y en Perla naranja, y AllEdit en carbón. Datos ficticios (FinishCheck.kt).
/// Comprueba que las pantallas se abren, que lo principal está a la vista y que el fondo es el suyo; si queda bonito se mira en las capturas.
/// Es un iPhone simulado: no dice nada de la fluidez en uno de verdad.
final class FinishTests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() { continueAfterFailure = false }

    private func open(_ what: String, large: Bool = false) {
        app = XCUIApplication()
        app.launchEnvironment["ALLTHIS_PRUEBA_ACABADO"] = what
        if large { app.launchArguments += ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityL"] }
        app.launch()
    }

    private func el(_ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }

    /// Está y cae dentro de la pantalla a lo ancho; `top`, además, entero y sin tener que bajar.
    private func see(_ id: String, top: Bool = true) {
        let e = el(id)
        XCTAssertTrue(e.waitForExistence(timeout: 60), "No aparece: \(id)")
        let screen = app.windows.firstMatch.frame, f = e.frame
        XCTAssertTrue(f.width > 0 && f.minX >= -1 && f.maxX <= screen.maxX + 1, "\(id) se sale de la pantalla: \(f)")
        if top { XCTAssertTrue(f.minY >= 0 && f.maxY <= screen.maxY && e.isHittable, "\(id) no está entero a la vista: \(f)") }
    }

    /// Hace la captura y devuelve el color medio del borde izquierdo, donde solo hay fondo.
    private func shot(_ name: String) -> (r: Int, g: Int, b: Int) {
        sleep(2)
        let picture = XCUIScreen.main.screenshot()
        let a = XCTAttachment(screenshot: picture)
        a.name = "acabado-\(name)"
        a.lifetime = .keepAlways
        add(a)
        guard let whole = picture.image.cgImage,
              let edge = whole.cropping(to: CGRect(x: 0, y: whole.height * 3 / 10, width: max(1, whole.width * 3 / 100), height: whole.height / 2)),
              let ctx = CGContext(data: nil, width: 1, height: 1, bitsPerComponent: 8, bytesPerRow: 4, space: CGColorSpace(name: CGColorSpace.sRGB)!,
                                  bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        else { XCTFail("No se puede leer la captura \(name)"); return (0, 0, 0) }
        ctx.interpolationQuality = .high
        ctx.draw(edge, in: CGRect(x: 0, y: 0, width: 1, height: 1))
        guard let px = ctx.data?.assumingMemoryBound(to: UInt8.self) else { XCTFail("No se puede leer la captura \(name)"); return (0, 0, 0) }
        print("PRUEBA-ACABADO \(name): fondo \(px[0]), \(px[1]), \(px[2])")
        return (Int(px[0]), Int(px[1]), Int(px[2]))
    }

    // En el PC, con los mismos datos: menta 197, 230, 219; perla 234, 235, 239; carbón 21, 34, 31.
    private func mint(_ c: (r: Int, g: Int, b: Int)) { XCTAssertTrue(c.g > 200 && c.g - c.r > 12, "El fondo no es el menta: \(c)") }
    private func pearl(_ c: (r: Int, g: Int, b: Int)) { XCTAssertTrue(c.r > 210 && abs(c.g - c.r) < 10, "El fondo no es el perla: \(c)") }
    private func carbon(_ c: (r: Int, g: Int, b: Int)) { XCTAssertTrue(c.r < 60 && c.g < 70 && c.b < 70 && c.g > 8, "El fondo no es el carbón: \(c)") }

    func testInicioMenta() {
        open("emerald")
        see("inicio-importante"); see("ir-notas", top: false)
        mint(shot("inicio-menta"))
        app.swipeUp()
        mint(shot("inicio-menta-abajo"))
    }

    func testInicioPerlaNaranja() {
        open("pearl-orange")
        see("inicio-importante"); see("ir-notas", top: false)
        pearl(shot("inicio-perla"))
        app.swipeUp()
        pearl(shot("inicio-perla-abajo"))
    }

    func testInicioConLetraGrande() {
        open("emerald", large: true)
        see("inicio-importante")
        mint(shot("inicio-menta-letra-grande"))
    }

    /// AllEdit va siempre en carbón, y al volver Inicio recupera su tema.
    func testAllEditYVuelta() {
        open("pearl-orange+alledit")
        see("alledit-volver"); see("alledit-archivos"); see("alledit-crop", top: false)
        carbon(shot("alledit"))
        app.swipeUp()
        carbon(shot("alledit-proyectos"))
        app.swipeDown()
        see("alledit-volver")
        el("alledit-volver").tap()
        see("inicio-importante")
        pearl(shot("inicio-al-volver-de-alledit"))
    }

    func testAllEditConLetraGrande() {
        open("emerald+alledit", large: true)
        see("alledit-volver"); see("alledit-crop", top: false)
        carbon(shot("alledit-letra-grande"))
    }
}
