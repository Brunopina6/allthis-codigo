import XCTest

/// Vídeos de varios trozos, con velocidad, volumen, subidas, música y color: el montaje de la vista previa y el archivo exportado tienen que llevar cada
/// fotograma y cada sonido en su sitio. Los casos están en VideoCases.kt; los tonos y las imágenes son ficticios. No demuestra que se oiga por el altavoz.
final class VideoCutsTests: XCTestCase {
    func testVariosTrozosConSonido() {
        executionTimeAllowance = 1800
        let app = XCUIApplication()
        app.launchEnvironment["ALLTHIS_PRUEBA_TROZOS"] = "1"
        app.launch()
        let result = app.staticTexts["video-resultado"]
        XCTAssertTrue(result.waitForExistence(timeout: 60), "No se abre la prueba de trozos")
        let end = Date().addingTimeInterval(1680)
        var lines = ""
        while !result.label.hasPrefix("FIN"), app.state == .runningForeground, Date() < end {
            sleep(3)
            let detail = app.staticTexts["video-detalle"]
            if app.state == .runningForeground, detail.exists { lines = detail.label }
        }
        let alive = app.state == .runningForeground
        if alive { lines = app.staticTexts["video-detalle"].label }
        let text = XCTAttachment(string: lines)
        text.name = "video-trozos"
        text.lifetime = .keepAlways
        add(text)
        guard alive else { return XCTFail("La app se ha cerrado durante la prueba de trozos. Lo último: \(lines.split(separator: "\n").last ?? "nada")") }
        let wrong = lines.split(separator: "\n").filter { !$0.hasPrefix("OK ") && !$0.hasPrefix("DATO ") }.joined(separator: "\n")
        XCTAssertEqual(result.label, "FIN 0 fallos", wrong)
        for name in ["control", "orden", "mudo", "volumen", "velocidad", "sonidos distintos", "subida y bajada", "música", "varios sonidos", "repetido", "bajar al hablar", "color", "encima", "foto encima", "subtítulos", "vídeo encima", "mezcla y marco", "transiciones", "efectos", "efecto y transición", "animaciones"] {
            XCTAssertTrue(lines.contains("DATO \(name): "), "No se ha probado «\(name)»")
        }
        for what in ["sin sitio se para", "no queda un archivo a medias", "con sitio se exporta"] { XCTAssertTrue(lines.contains("OK memoria: \(what)"), "No se ha probado: \(what)") }
        XCTAssertTrue(lines.contains("vista previa") && lines.contains("exportado"), "No se ha probado todo")
    }
}
