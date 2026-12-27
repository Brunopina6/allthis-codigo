import XCTest

/// Un documento abierto encima de AllThis no puede seguir a la vista al volver, si había algo protegido. Documento ficticio, hojas de iOS reales.
final class SheetLockTests: XCTestCase {
    private var app: XCUIApplication!
    private var behind: XCUIElement { app.staticTexts["hoja-detras"] }

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }

    /// Lo de detrás se puede tocar: no hay nada encima.
    private func clear(within limit: TimeInterval) -> Bool {
        let end = Date().addingTimeInterval(limit)
        repeat { if behind.exists && behind.isHittable { return true }; usleep(300_000) } while Date() < end
        return false
    }

    private func open(_ what: String) {
        app = XCUIApplication()
        app.launchEnvironment["ALLTHIS_PRUEBA_HOJA"] = what
        app.launch()
        XCTAssertTrue(behind.waitForExistence(timeout: 60), "No se abre la prueba")
        // Se empieza sin copias de otra prueba: las quita la misma limpieza que hace la app al abrirse.
        expectation(for: NSPredicate(format: "label == %@", "temporales 0"), evaluatedWith: behind)
        waitForExpectations(timeout: 10)
        app.buttons["hoja-abrir"].tap()
        let end = Date().addingTimeInterval(40)
        while behind.exists && behind.isHittable && Date() < end { usleep(300_000) }
        sleep(2)
        shot("hoja-\(what)-1-abierta")
        XCTAssertFalse(behind.exists && behind.isHittable, "La hoja de iOS no se ha abierto: la prueba no vale")
        XCUIDevice.shared.press(.home)
        sleep(3)
        app.activate()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30))
    }

    func testVistaPreviaProtegidaSeCierraAlSalir() {
        open("vista")
        XCTAssertTrue(clear(within: 15), "El documento sigue a la vista")
        shot("hoja-vista-2-vuelta")
        sleep(1)
        XCTAssertEqual(app.staticTexts["hoja-creadas"].label, "creadas 1", "No se había creado la copia: la prueba no vale")
        XCTAssertEqual(behind.label, "temporales 0", "Queda la copia descifrada")
    }

    func testCompartirProtegidoSeCierraAlVolver() {
        open("compartir")
        XCTAssertTrue(clear(within: 15), "La hoja de compartir sigue abierta")
        shot("hoja-compartir-2-vuelta")
        sleep(1)
        XCTAssertEqual(app.staticTexts["hoja-creadas"].label, "creadas 1", "No se había creado la copia: la prueba no vale")
        XCTAssertEqual(behind.label, "temporales 0", "Queda la copia descifrada")
    }

    /// Sin nada protegido no se cierra: demuestra además que la prueba sabe ver una hoja abierta.
    func testSinProteccionSigueAbierta() {
        open("vista-libre")
        XCTAssertFalse(clear(within: 5), "Se ha cerrado sin motivo")
        shot("hoja-libre-2-vuelta")
    }
}
