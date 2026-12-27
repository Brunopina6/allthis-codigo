import XCTest

/// Poner o quitar el color de un vídeo no puede girarlo, darle la vuelta ni cambiar su encuadre (fallo de la 0.18.0 (21)).
/// Usa el compositor real dentro de la app: los vídeos y las cuentas están en VideoCheck.kt.
final class VideoColorTests: XCTestCase {
    func testElColorNoGiraElVideo() {
        let app = XCUIApplication()
        app.launchEnvironment["ALLTHIS_PRUEBA_VIDEO"] = "1"
        app.launch()
        let result = app.staticTexts["video-resultado"]
        XCTAssertTrue(result.waitForExistence(timeout: 60), "No se abre la prueba de vídeo")
        let end = Date().addingTimeInterval(480)
        while !result.label.hasPrefix("FIN"), app.state == .runningForeground, Date() < end { sleep(3) }
        let lines = app.staticTexts["video-detalle"].label
        let text = XCTAttachment(string: lines)
        text.name = "video-color"
        text.lifetime = .keepAlways
        add(text)
        for n in 0..<4 {
            let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            a.name = "video-color-\(n)"
            a.lifetime = .keepAlways
            add(a)
            app.swipeUp()
        }
        let wrong = lines.split(separator: "\n").filter { !$0.hasPrefix("OK ") }.joined(separator: "\n")
        XCTAssertEqual(result.label, "FIN 0 fallos", wrong)
        XCTAssertTrue(lines.contains("vista previa") && lines.contains("exportado"), "No se ha probado todo: \(lines)")
    }

    /// La vista previa del editor tal como sale en la pantalla: rojo, verde, azul y amarillo en su esquina, con y sin color.
    ///
    /// En nuestras ejecuciones, el iPhone simulado de iOS 27.0 no reproduce un montaje con composición de vídeo: -11800 / -12784, también sin color y con el compositor
    /// de Apple. Hay un caso público con los mismos códigos y un compositor propio: https://developer.apple.com/forums/thread/837179
    /// Solo ahí y solo con ese error se omite, diciéndolo. En iOS 26 (trabajo «pantalla» de ios.yml) no se omite nunca.
    func testEnPantallaNoSeGira() throws {
        for n in 0..<4 {
            let app = XCUIApplication()
            app.launchEnvironment["ALLTHIS_PRUEBA_ESCENA"] = "\(n)"
            app.launch()
            let state = app.staticTexts["escena-estado"]
            XCTAssertTrue(state.waitForExistence(timeout: 60), "No se abre la escena \(n)")
            let end = Date().addingTimeInterval(90)
            while app.state == .runningForeground, state.label == "ESPERA", Date() < end { usleep(300_000) }
            guard app.state == .runningForeground else { return XCTFail("La app se ha cerrado en la escena \(n)") }
            #if targetEnvironment(simulator)
            let system = ProcessInfo.processInfo.operatingSystemVersion
            if system.majorVersion == 27, system.minorVersion == 0, state.label.contains("NSOSStatusErrorDomain -12784") {
                throw XCTSkip("SIN COMPROBAR en pantalla: el simulador de iOS 27.0 no reproduce el montaje. \(state.label)")
            }
            #endif
            XCTAssertEqual(state.label, "LISTO", "Escena \(n)")
            sleep(2)
            let before = look(app, "escena-\(n)-1-sin")
            app.buttons["escena-color"].tap()
            let colored = look(app, "escena-\(n)-2-con") { $0.light > before.light + 4 }
            app.buttons["escena-color"].tap()
            let after = look(app, "escena-\(n)-3-quitado") { abs($0.light - before.light) <= 4 }
            XCTAssertEqual(before.corners, "RGBY", "Escena \(n) sin color")
            XCTAssertEqual(colored.corners, "RGBY", "Escena \(n) con color")
            XCTAssertEqual(after.corners, "RGBY", "Escena \(n) al quitarlo")
            XCTAssertGreaterThan(colored.light, before.light + 4, "El color no se nota en la escena \(n)")
            XCTAssertLessThanOrEqual(abs(after.light - before.light), 4, "Al quitar el color no vuelve a como estaba en la escena \(n)")
            XCTAssertEqual(state.label, "LISTO", "Escena \(n) al final")
            // Con el color puesto, iOS avisa de que no ha podido dibujar: la vista vuelve sola, derecha y con su color.
            app.buttons["escena-color"].tap()
            _ = look(app, "escena-\(n)-4-con") { $0.light > before.light + 4 }
            app.buttons["escena-fallo"].tap()
            expectation(for: NSPredicate(format: "label == %@", "recuperada"), evaluatedWith: app.staticTexts["escena-recuperada"])
            waitForExpectations(timeout: 30)
            let again = look(app, "escena-\(n)-5-recuperada") { $0.light > before.light + 4 }
            XCTAssertEqual(again.corners, "RGBY", "Escena \(n) recuperada")
            XCTAssertGreaterThan(again.light, before.light + 4, "Al recuperarse pierde el color en la escena \(n)")
            XCTAssertEqual(state.label, "LISTO", "Escena \(n) recuperada, al final")
            // Si iOS ha fallado por su cuenta y la vista se ha recuperado, la persona lo ve bien, pero que conste. Uno es el provocado.
            sleep(1)
            let redone = (Int(app.staticTexts["escena-reintentos"].label) ?? 0) - 1
            print("PRUEBA-VIDEO escena \(n): \(redone) reintentos por fallos de iOS")
            let note = XCTAttachment(string: "Escena \(n): \(redone) reintentos por fallos de iOS")
            note.name = "escena-\(n)-reintentos"
            note.lifetime = .keepAlways
            add(note)
            app.terminate()
        }
    }

    /// Lo que se ve. El cambio tarda en llegar a la pantalla: se mira hasta 15 s y se devuelve lo último, valga o no.
    private func look(_ app: XCUIApplication, _ name: String, until ok: ((corners: String, light: Int)) -> Bool = { _ in true }) -> (corners: String, light: Int) {
        let video = app.descendants(matching: .any)["escena-video"].firstMatch
        XCTAssertTrue(video.waitForExistence(timeout: 10), "No está el vídeo")
        let end = Date().addingTimeInterval(15)
        var shot = video.screenshot()
        while !ok(measure(shot)), Date() < end { usleep(500_000); shot = video.screenshot() }
        let a = XCTAttachment(screenshot: shot)
        a.name = name
        a.lifetime = .keepAlways
        add(a)
        return measure(shot)
    }

    /// Qué hay en las cuatro esquinas del vídeo y cuánta luz tienen.
    private func measure(_ shot: XCUIScreenshot) -> (corners: String, light: Int) {
        guard let image = shot.image.cgImage else { return ("sin imagen", 0) }
        let side = 20
        guard let c = CGContext(data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: side * 4, space: CGColorSpaceCreateDeviceRGB(),
                                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return ("sin imagen", 0) }
        c.draw(image, in: CGRect(x: 0, y: 0, width: side, height: side))
        guard let px = c.data?.assumingMemoryBound(to: UInt8.self) else { return ("sin imagen", 0) }
        var light = 0
        let names = [(2, 2), (17, 2), (2, 17), (17, 17)].map { x, y -> String in
            let i = (y * side + x) * 4
            let r = Int(px[i]), g = Int(px[i + 1]), b = Int(px[i + 2])
            light += (r + g + b) / 12
            if r > g + 40 && r > b + 40 { return "R" }
            if g > r + 40 && g > b + 40 { return "G" }
            if b > r + 40 && b > g + 40 { return "B" }
            if r > b + 40 && g > b + 40 { return "Y" }
            return "?"
        }
        return (names.joined(), light)
    }
}
