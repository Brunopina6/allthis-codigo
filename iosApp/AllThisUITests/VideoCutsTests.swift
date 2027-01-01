import XCTest

/// Vídeos de varios trozos, con velocidad, volumen, subidas, música y color: el montaje de la vista previa y el archivo exportado tienen que llevar cada
/// fotograma y cada sonido en su sitio. Los casos están en VideoCases.kt; los tonos y las imágenes son ficticios. No demuestra que se oiga por el altavoz.
final class VideoCutsTests: XCTestCase {
    /// Montaje, sonido, color, lo que va encima y qué pasa sin sitio.
    func testVariosTrozosConSonido() {
        let lines = check(1, ["control", "fotograma exacto", "orden", "mudo", "volumen", "velocidad", "sonidos distintos", "subida y bajada", "música", "varios sonidos", "repetido", "bajar al hablar", "color", "encima", "foto encima", "subtítulos", "vídeo encima", "mezcla y marco", "quitar un color", "máscaras", "sonido separado", "puntos de volumen", "ecualizador", "reencuadrar", "cambiar vídeo"])
        XCTAssertTrue(lines.contains("OK diseño: dura 31 s"), "No se ha probado la página más larga")
        for what in ["sin sitio se para", "no queda un archivo a medias", "con sitio se exporta"] { XCTAssertTrue(lines.contains("OK memoria: \(what)"), "No se ha probado: \(what)") }
    }

    /// Lo que se mueve, y la memoria en 4K. Aparte: todo junto casi no cabía en el tiempo de una prueba.
    func testTransicionesEfectosYAnimaciones() {
        let lines = check(2, ["control", "transiciones", "efectos", "efecto y transición", "animaciones", "diseño"])
        for what in ["se exporta", "las páginas cambian en", "la transparente, en blanco", "la foto se ve en la cuarta", "con transiciones se exporta", "entre una transición y otra", "transición Disolver", "transición Empujar", "transición Círculo"] { XCTAssertTrue(lines.contains("OK diseño: \(what)"), "No se ha probado: \(what)") }
    }

    /// Las 14 plantillas de vídeo, exportadas enteras.
    func testPlantillasDeVideo() {
        let lines = check(3, ["control", "plantillas"])
        XCTAssertEqual(lines.components(separatedBy: " que tapa lo de encima").count - 1, 14, "Faltan plantillas")
    }

    /// Abre la parte [part], espera a que acabe, guarda lo que ha dicho y comprueba que estén todos los casos [names].
    private func check(_ part: Int, _ names: [String]) -> String {
        executionTimeAllowance = 1800
        let app = XCUIApplication()
        app.launchEnvironment["ALLTHIS_PRUEBA_TROZOS"] = "\(part)"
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
        text.name = "video-trozos-\(part)"
        text.lifetime = .keepAlways
        add(text)
        guard alive else { XCTFail("La app se ha cerrado durante la prueba de trozos. Lo último: \(lines.split(separator: "\n").last ?? "nada")"); return lines }
        let wrong = lines.split(separator: "\n").filter { !$0.hasPrefix("OK ") && !$0.hasPrefix("DATO ") }.joined(separator: "\n")
        XCTAssertEqual(result.label, "FIN 0 fallos", wrong)
        for name in names {
            XCTAssertTrue(lines.contains("DATO \(name): "), "No se ha probado «\(name)»")
        }
        // Las plantillas solo se miran ya exportadas.
        XCTAssertTrue(part == 3 || lines.contains("vista previa") && lines.contains("exportado"), "No se ha probado todo")
        return lines
    }
}
