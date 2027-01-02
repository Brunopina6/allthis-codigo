import XCTest

/// Una foto con texto, formas, dibujos y otra foto encima sale del motor de iOS igual que se ve, también si se guardó tumbada, está girada o tiene
/// partes transparentes. Las fotos son ficticias; los casos están en PhotoCases.kt y son los mismos que se pasan en el PC.
final class PhotoLayersTests: XCTestCase {
    func testLasCapasSalenComoSeVen() {
        executionTimeAllowance = 900
        let app = XCUIApplication()
        app.launchEnvironment["ALLTHIS_PRUEBA_FOTO"] = "1"
        app.launch()
        let result = app.staticTexts["foto-resultado"]
        XCTAssertTrue(result.waitForExistence(timeout: 60), "No se abre la prueba de foto")
        let end = Date().addingTimeInterval(600)
        // Lo dicho se guarda sobre la marcha: si la app se cierra, se sabe hasta dónde llegó.
        var lines = ""
        while !result.label.hasPrefix("FIN"), app.state == .runningForeground, Date() < end {
            sleep(3)
            let detail = app.staticTexts["foto-detalle"]
            if app.state == .runningForeground, detail.exists { lines = detail.label }
        }
        let alive = app.state == .runningForeground
        let said = alive ? result.label : ""
        if alive { lines = app.staticTexts["foto-detalle"].label }
        let text = XCTAttachment(string: lines)
        text.name = "foto-capas"
        text.lifetime = .keepAlways
        add(text)
        guard alive else { return XCTFail("La app se ha cerrado durante la prueba de foto. Lo último: \(lines.split(separator: "\n").last ?? "nada")") }
        for n in 0..<12 {
            let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            a.name = "foto-capas-\(n)"
            a.lifetime = .keepAlways
            add(a)
            app.swipeUp()
        }
        // DATO son tiempos y memoria: se guardan, pero no aprueban ni suspenden.
        let wrong = lines.split(separator: "\n").filter { !$0.hasPrefix("OK ") && !$0.hasPrefix("DATO ") }.joined(separator: "\n")
        XCTAssertEqual(said, "FIN 0 fallos", wrong)
        XCTAssertEqual(wrong, "", "Hay algo sin probar")
        for name in ["capas", "foto tumbada", "girada", "en espejo y recortada", "fondo quitado", "mezclas", "mezcla en lo transparente", "otra foto detrás", "letra propia", "plantilla", "12 MP", "49 MP",
                     "recorte", "borde limpio", "luz de capa", "luz de capa con curvas", "suelo, reflejo", "suelo, sombra", "suelo, apoyo", "perspectiva", "perspectiva a mano, girada y en espejo",
                     "clonar", "clonar, girada", "clonar, en espejo y enderezada", "clonar, con perspectiva", "clonar 12 MP", "borrar", "borrar, con perspectiva", "borrar, desde su archivo", "borrar 12 MP", "igualar luz", "foto de abajo cambiada", "foto de abajo, girada y en espejo", "foto de abajo, enderezada", "collage mosaico", "collage sueltas",
                     "archivo alledit", "guardados", "marco sello", "marco paspartú", "marco costura", "marco esquinas talladas", "marco pincelada", "marco madera",
                     "textura papel arrugado", "textura pared vieja", "motivo ladrillos", "motivo espiga", "motivo escocés", "motivo renglones", "motivo madera", "motivo mármol", "motivo corcho", "motivo vaquero"] {
            XCTAssertTrue(lines.contains("OK \(name):"), "No se ha probado «\(name)»")
        }
    }
}
