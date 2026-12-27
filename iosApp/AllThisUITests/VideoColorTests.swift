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
        let end = Date().addingTimeInterval(1200)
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
}
