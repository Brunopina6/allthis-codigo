import XCTest

/// Prueba de AllThis en un iPhone simulado: pulsa, escribe y desliza como una persona y comprueba el resultado.
/// Las capturas quedan en los resultados de la prueba (GitHub las sube como artefacto).
final class AllThisUITests: XCTestCase {
    private var app: XCUIApplication!
    /// Fin del último deslizamiento (o del arranque): `settle` cuenta desde aquí el margen mínimo antes de tocar.
    private var lastSwipe: Date?

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication()
    }

    private func shot(_ name: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = name
        a.lifetime = .keepAlways
        add(a)
    }

    /// Elemento por marca de prueba o por etiqueta exacta.
    private func el(_ id: String) -> XCUIElement { app.descendants(matching: .any)[id].firstMatch }

    /// Elemento cuya etiqueta contiene el texto (las tarjetas juntan sus textos en una sola etiqueta).
    private func withText(_ text: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text)).firstMatch
    }

    private func wait(_ e: XCUIElement, _ what: String, timeout: TimeInterval = 15) {
        XCTAssertTrue(e.waitForExistence(timeout: timeout), "No aparece: \(what)")
    }

    /// Espera larga y espaciada: una sola consulta de existencia cada [every] s hasta [limit] s. Apunta cuánto tardó o, si no
    /// aparece, el diagnóstico, y falla igual que `wait`. En la ejecución 50911827092 (primera apertura tras instalar) el simulador
    /// tardó unos 60 s en contestar `getNotificationSettings` y la espera de 60 s con consultas seguidas ocupaba el hilo principal
    /// de la app: el asistente salió 0,3 s después de rendirse la prueba.
    private func waitSpaced(_ e: XCUIElement, _ what: String, limit: TimeInterval, every: UInt32 = 3) {
        let start = Date()
        var checks = 0
        while true {
            checks += 1
            if e.exists {
                note("\(what): aparece a los \(Int(Date().timeIntervalSince(start))) s (\(checks) consultas)")
                return
            }
            if Date().timeIntervalSince(start) >= limit { break }
            sleep(every)
        }
        let home = el("ir-notas").exists ? "Inicio visible" : "sin Inicio"
        note("\(what): no aparece en \(Int(Date().timeIntervalSince(start))) s (\(checks) consultas); estado de la app \(app.state.rawValue); \(home); \(rawState(e))")
        XCTFail("No aparece: \(what)")
    }

    private func type(into id: String, _ text: String) {
        let f = el(id)
        wait(f, id)
        f.tap()
        // Si el campo quedó bajo la barra inferior, el toque no le da el foco: subir un poco y volver a tocar.
        var tries = 0
        while !app.keyboards.firstMatch.waitForExistence(timeout: 3) && tries < 3 {
            let h = app.windows.firstMatch.frame.height
            if f.frame.midY > h * 0.6 {
                // Arrastre corto (unos 200 puntos), no un deslizamiento entero que lo saque por arriba.
                let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.6))
                from.press(forDuration: 0.1, thenDragTo: from.withOffset(CGVector(dx: 0, dy: -200)))
                lastSwipe = Date()
                sleep(1)
            }
            f.tap()
            tries += 1
        }
        sleep(1)
        app.typeText(text)
    }

    private func scrollTo(_ id: String) {
        var tries = 0
        // Si ya existe y está por encima de la pantalla, se sube; si no, se baja.
        let above = el(id).exists && el(id).frame.midY < topEdge()
        while !onScreen(el(id)) && tries < 20 {
            if above { swipeDown() } else { swipeUp() }
            tries += 1
        }
        // Último intento hacia arriba (Compose puede no tener creado aún el elemento de más arriba).
        tries = 0
        while !onScreen(el(id)) && tries < 25 { swipeDown(); tries += 1 }
        if !onScreen(el(id)) { note("scrollTo «\(id)» sin llegar: \(rawState(el(id)))") }
        XCTAssertTrue(onScreen(el(id)), "No se llega a: \(id)")
        settle(el(id), id)
    }

    /// Para filas de una lista con la misma etiqueta: vale cualquiera con el centro en la franja tocable (`onScreen`), no solo la
    /// primera del árbol. En la ejecución 50818565362 la primera «cerca-lugar» era una fila recortada de 7 pt en el borde de abajo
    /// (y=939) mientras otras filas se veían en mitad de la pantalla: `scrollTo` miraba solo esa y fallaba.
    private func visibleMatch(_ id: String) -> XCUIElement? {
        app.descendants(matching: .any).matching(identifier: id).allElementsBoundByIndex.first { onScreen($0) }
    }

    /// Como `scrollTo`, pero para una fila repetida: se desliza hasta que alguna de ellas se vea. Si no, apunta los marcos de las
    /// candidatas (como mucho 12) y falla. Devuelve la fila que se ve, ya quieta. Los botones siguen con `scrollTo`.
    @discardableResult
    private func scrollToVisible(_ id: String) -> XCUIElement? {
        var tries = 0
        while visibleMatch(id) == nil && tries < 20 { swipeUp(); tries += 1 }
        tries = 0
        while visibleMatch(id) == nil && tries < 25 { swipeDown(); tries += 1 }
        guard let row = visibleMatch(id) else {
            let all = app.descendants(matching: .any).matching(identifier: id).allElementsBoundByIndex
            let frames = all.prefix(12).map { String(describing: $0.frame) }.joined(separator: "; ")
            note("scrollToVisible «\(id)» sin llegar: \(all.count) candidatas: \(frames); \(rawState(app.windows.firstMatch))")
            XCTFail("No se llega a ver ninguna: \(id)")
            return nil
        }
        settle(row, id)
        return row
    }

    /// Datos en bruto para saber por qué `visibleFrame` rechaza un elemento: su marco, la ventana, el borde de arriba y el teclado.
    /// (Ejecución 50748765162: «cerca-fuente» existía y se veía en el vídeo, pero no pasaba el filtro y no quedó apuntado su marco.)
    private func rawState(_ e: XCUIElement) -> String {
        let w = app.windows.firstMatch
        let kb = app.keyboards.firstMatch
        let target = e.exists ? "existe, marco \(e.frame)" : "no existe"
        let keyboard = kb.exists ? "teclado \(kb.frame)" : "sin teclado"
        return "\(target); ventana \(w.exists ? String(describing: w.frame) : "no existe"); topEdge \(topEdge()); \(keyboard)"
    }

    /// Texto que solo se lee, no se toca (como la atribución del pie): tiene que estar dentro de la ventana, pero no en la franja
    /// donde se puede tocar (`visibleFrame`); los botones siguen pasando por `scrollTo`. Que exista no basta: Compose crea elementos
    /// por debajo de la pantalla (50764906457: «cerca-fuente» en y=1611 con una ventana de 956, leído antes de buscar).
    private func readText(_ id: String) -> String {
        var tries = 0
        while !inWindow(el(id)) && tries < 25 { swipeUp(); tries += 1 }
        note("«\(id)»: \(rawState(el(id)))")
        XCTAssertTrue(inWindow(el(id)), "No se ve: \(id). \(rawState(el(id)))")
        return el(id).label
    }

    private func inWindow(_ e: XCUIElement) -> Bool {
        guard e.exists else { return false }
        let f = e.frame
        let w = app.windows.firstMatch.frame
        return !f.isEmpty && f.midY.isFinite && f.midY > w.minY && f.midY < w.maxY
    }

    private func swipeUp() { app.swipeUp(velocity: .slow); lastSwipe = Date() }
    private func swipeDown() { app.swipeDown(velocity: .slow); lastSwipe = Date() }

    /// Espera acotada a que la lista se pare: mientras desliza o rebota, en iOS el primer toque solo la frena y no pulsa el botón.
    /// Pide las dos cosas: 5 s desde el último deslizamiento, y después el marco del objetivo válido e igual en las 4 últimas de al menos 8 lecturas.
    /// Si en 20 s no se estabiliza, falla diciéndolo; no toca a ciegas. En GitHub cada lectura puede tardar segundos: las 8 se hacen siempre.
    /// Por qué 5 s: Compose frena la lista en iOS hasta 1 píxel por segundo y, mientras, el toque solo la para. `ToquesTest` lo
    /// reproduce en el PC (toques perdidos hasta unos 3,5 s tras soltar, con la lista ya casi quieta). Que fuera eso lo que pasó en la
    /// ejecución 50625173742 con «ir-tareas» encaja, pero NO está demostrado: por eso un toque sin respuesta tiene que verse.
    private func settle(_ target: XCUIElement, _ what: String) {
        if let last = lastSwipe {
            let left = 5 - Date().timeIntervalSince(last)
            if left > 0 { Thread.sleep(forTimeInterval: left) }
        }
        let limit = Date().addingTimeInterval(20)
        var previous: CGRect?
        var equal = 0 // lecturas seguidas con el mismo marco, contando la primera
        var reads = 0
        while Date() < limit || reads < 8 {
            reads += 1
            let now = visibleFrame(target)
            if let a = previous, let b = now, sameFrame(a, b) { equal += 1 } else { equal = now == nil ? 0 : 1 }
            if reads >= 8 && equal >= 4 { return }
            previous = now
            Thread.sleep(forTimeInterval: 0.3)
        }
        let seen = previous.map { String(describing: $0) } ?? "ninguno válido"
        XCTFail("La lista no se estabiliza en: \(what). Último marco: \(seen)")
    }

    private func sameFrame(_ a: CGRect, _ b: CGRect) -> Bool {
        abs(a.minX - b.minX) < 0.5 && abs(a.minY - b.minY) < 0.5 && abs(a.width - b.width) < 0.5 && abs(a.height - b.height) < 0.5
    }

    /// El Inicio es largo (resumen del día, barra inferior…): desliza hacia arriba hasta que se pueda tocar el texto.
    private func scrollToText(_ text: String) {
        var tries = 0
        while visibleText(text) == nil && tries < 12 { swipeUp(); tries += 1 }
        settle(visibleText(text) ?? withText(text), text)
    }

    /// Un elemento a la vista con ese texto. Puede haber varios y el primero quedar fuera: en Finanzas, «12,50» sale antes en el
    /// resumen de arriba que en el movimiento (hasta el 20-dic se gastaban los 12 deslizamientos buscándolo).
    private func visibleText(_ text: String) -> XCUIElement? {
        let all = app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", text))
        for i in 0..<min(all.count, 12) {
            let e = all.element(boundBy: i)
            if onScreen(e) { return e }
        }
        return nil
    }

    private func note(_ text: String) {
        let line = "DIAGNOSTICO \(ISO8601DateFormatter().string(from: Date())) \(text)"
        print(line)
        let a = XCTAttachment(string: line)
        a.name = "Diagnóstico"
        a.lifetime = .keepAlways
        add(a)
    }

    private func frameText(_ e: XCUIElement) -> String { visibleFrame(e).map { String(describing: $0) } ?? "sin marco visible" }

    /// Un toque que tiene que abrir otra pantalla. Si la abre, sigue la prueba. Si no, recoge datos, da un segundo toque SOLO para
    /// saber más y la prueba falla SIEMPRE, responda o no. No dice que el primero «se perdió»: también pudo responder tarde.
    /// (20-dic: dos ejecuciones tocaron en el punto correcto, «ir-tareas» y «Volver», y la app no cambió de pantalla.)
    private func tapExpecting(_ id: String, opens target: String, timeout: TimeInterval) {
        tapExpecting(id, shows: el(target), named: target, timeout: timeout)
    }

    /// Igual, pero lo esperado es cualquier elemento (p. ej. el texto «· en uso» del tema), no solo una marca de prueba.
    /// Antes del toque deja su marco y una captura; si no responde, también el árbol de accesibilidad.
    private func tapExpecting(_ id: String, shows targetElement: XCUIElement, named target: String, timeout: TimeInterval) {
        settle(el(id), id)
        note("toque 1 en «\(id)», marco \(frameText(el(id))); \(rawState(el(id)))")
        shot("Antes del toque · \(id)")
        let first = Date()
        el(id).tap()
        let sent = Date()
        if targetElement.waitForExistence(timeout: timeout) { return }

        continueAfterFailure = true // que un fallo al recoger datos no corte el diagnóstico
        func since(_ d: Date) -> String { String(format: "%.1f s", Date().timeIntervalSince(d)) }
        let sending = String(format: "%.1f s", sent.timeIntervalSince(first))
        let waited = since(sent)
        note("sin «\(target)» \(waited) después del toque 1 (enviarlo tardó \(sending)); «\(id)» \(frameText(el(id))); \(rawState(el(id)))")
        shot("Diagnóstico 1 · \(id) sin respuesta")
        let tree = XCTAttachment(string: app.debugDescription)
        tree.name = "Árbol tras el toque 1 · \(id)"
        tree.lifetime = .keepAlways
        add(tree)
        let seen: String
        if targetElement.exists {
            seen = "«\(target)» apareció solo, tarde, \(since(sent)) después del toque 1 y sin segundo toque"
        } else if visibleFrame(el(id)) == nil {
            seen = "«\(id)» ya no está a la vista: no se da el segundo toque"
        } else {
            note("toque 2, solo de diagnóstico, en «\(id)», marco \(frameText(el(id)))")
            el(id).tap()
            let second = Date()
            seen = targetElement.waitForExistence(timeout: 30)
                ? "«\(target)» apareció \(since(second)) después del toque 2 y \(since(sent)) después del 1; no se sabe a cuál de los dos responde"
                : "«\(target)» tampoco apareció en \(since(second)) tras el toque 2"
        }
        note(seen)
        shot("Diagnóstico 2 · \(id) al terminar")
        continueAfterFailure = false
        XCTFail("«\(id)» no llevó a «\(target)» en \(Int(timeout)) s. Observado: \(seen)")
    }

    /// `isHittable` falla (no devuelve false) si Compose deja el elemento con un marco no válido fuera de pantalla:
    /// se mira el marco a mano.
    private func onScreen(_ e: XCUIElement) -> Bool { visibleFrame(e) != nil }

    /// Hasta dónde tapa lo de arriba: 60 puntos de barra de estado o, en Ajustes, el buscador fijo. En la ejecución 50640717237
    /// «copia-estado» quedó justo debajo del buscador: tenía un marco correcto, pero no se podía tocar.
    private func topEdge() -> CGFloat {
        let edge = app.windows.firstMatch.frame.minY + 60
        let search = el("ajustes-buscar")
        guard search.exists else { return edge }
        let f = search.frame
        return f.isEmpty || !f.maxY.isFinite ? edge : max(edge, f.maxY)
    }

    /// Cierra el teclado como una persona: tocando fuera, en el hueco entre el título y el buscador de Ajustes, y comprueba que se cierra.
    private func closeKeyboard() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.12)).tap()
        var tries = 0
        while app.keyboards.count > 0 && tries < 10 { sleep(1); tries += 1 }
        XCTAssertEqual(app.keyboards.count, 0, "El teclado no se cierra al tocar fuera en Ajustes")
    }

    /// Marco del elemento si es válido y queda en la zona que se puede tocar; si no, nil.
    private func visibleFrame(_ e: XCUIElement) -> CGRect? {
        guard e.exists else { return nil }
        let f = e.frame
        guard !f.isEmpty, f.width.isFinite, f.height.isFinite else { return nil }
        // Arriba, lo que tapa la barra de estado o el buscador fijo (`topEdge`); 110 puntos abajo (barra de pestañas o la de inicio).
        let w = app.windows.firstMatch.frame
        let kb = app.keyboards.firstMatch
        let bottom = kb.exists ? min(w.maxY - 110, kb.frame.minY - 20) : w.maxY - 110 // nada tapado por el teclado
        return f.midY > topEdge() && f.midY < bottom && f.midX > w.minX && f.midX < w.maxX ? f : nil
    }

    /// Vuelve hacia arriba hasta que se pueda tocar el elemento. [limit]: cuántos deslizamientos como mucho.
    private func scrollUpTo(_ id: String, limit: Int = 12) {
        var tries = 0
        while !onScreen(el(id)) && tries < limit { swipeDown(); tries += 1 }
        settle(el(id), id)
    }

    /// Tema en el carrusel de Ajustes (17-dic): se pasa con la flecha hasta verlo y solo cambia al tocar «Aplicar».
    private func applyTheme(_ key: String, _ name: String) {
        scrollTo("tema-visto")
        var tries = 0
        while el("tema-visto").label != name && tries < 25 { el("tema-siguiente").tap(); sleep(1); tries += 1 }
        XCTAssertEqual(el("tema-visto").label, name, "El carrusel no llega al tema")
        // Con el nombre a la vista, la vista previa puede quedar entera tapada por arriba, y entonces Compose no la pone en el árbol
        // de accesibilidad (ejecución 50650805622). Se baja la lista en tramos de 200 puntos hasta que se vea de verdad.
        let preview = el("tema-\(key)")
        tries = 0
        while !onScreen(preview) && tries < 4 {
            let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4))
            from.press(forDuration: 0.1, thenDragTo: from.withOffset(CGVector(dx: 0, dy: 200)))
            lastSwipe = Date()
            sleep(1)
            tries += 1
        }
        XCTAssertTrue(onScreen(preview), "No se ve la vista previa del tema \(name)")
        settle(preview, "la vista previa del tema \(name)")
        scrollTo("tema-aplicar")
        // 50748765162: el toque cayó en el centro de «Aplicar Neón» y 16 s después nada había cambiado. Si vuelve a pasar,
        // se recogen datos y un segundo toque solo de diagnóstico, y la prueba falla igual.
        tapExpecting("tema-aplicar", shows: withText("· en uso"), named: "el tema \(name) en uso", timeout: 15)
        XCTAssertEqual(el("tema-visto").label, name, "Se ha aplicado otro tema")
        XCTAssertFalse(el("tema-aplicar").exists, "«Aplicar» sigue ahí: el tema no ha cambiado")
    }

    private func swipeBackFromEdge() {
        let start = app.coordinate(withNormalizedOffset: CGVector(dx: 0.02, dy: 0.5))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.85, dy: 0.5))
        start.press(forDuration: 0.05, thenDragTo: end)
        sleep(1)
    }

    func testUsoCompleto() {
        app.launch()
        // La primera vez sale el asistente de permisos encima del Inicio: se deja para luego (no se concede nada).
        // En la primera apertura tras instalar puede tardar: el asistente espera a que iOS diga cómo están los avisos (50911827092:
        // unos 60 s en el simulador). Hasta 150 s, mirando cada 3 s; si no sale, falla.
        waitSpaced(el("asistente-lista"), "el asistente de permisos", limit: 150)
        sleep(2)
        shot("00 Asistente de permisos")
        lastSwipe = Date() // margen de arranque: 5 s con el asistente ya en pantalla
        tapExpecting("Volver", opens: "ir-notas", timeout: 60)
        wait(el("ir-notas"), "Inicio", timeout: 60)
        sleep(2)
        shot("01 Inicio vacío")

        // Nota nueva con Guardar
        el("Nota rápida").tap()
        // El primer toque tras arrancar a veces se pierde (Compose aún pinta): se repite una vez.
        if !el("nota-titulo").waitForExistence(timeout: 6) { el("Nota rápida").tap() }
        type(into: "nota-titulo", "Prueba iPhone")
        type(into: "nota-texto", "Escrita en el simulador")
        shot("02 Nota escribiendo")
        el("guardar").tap()
        scrollToText("Prueba iPhone")
        wait(withText("Prueba iPhone"), "la nota en el Inicio")
        sleep(1)
        shot("03 Inicio con nota")
        scrollUpTo("Nota rápida")

        // Nota nueva que se guarda sola al volver deslizando desde el borde
        el("Nota rápida").tap()
        type(into: "nota-titulo", "Guardada al deslizar")
        swipeBackFromEdge()
        wait(el("ir-notas"), "volver al Inicio deslizando desde el borde")
        el("ir-notas").tap()
        wait(withText("Guardada al deslizar"), "la nota guardada al volver deslizando")
        shot("04 Lista de notas")
        el("Volver").tap()

        // Tareas: añadir y marcar
        wait(el("ir-tareas"), "Inicio")
        el("ir-tareas").tap()
        type(into: "tarea-titulo", "Llamar al banco")
        el("anadir").tap()
        wait(el("Marcar como hecha: Llamar al banco"), "la tarea añadida")
        el("Marcar como hecha: Llamar al banco").tap()
        wait(el("Hecha: Llamar al banco"), "la tarea marcada")
        shot("05 Tareas")
        el("Volver").tap()

        // Finanzas: gasto con el teclado numérico y tocar fuera para cerrarlo
        wait(el("ir-finanzas"), "Inicio")
        el("ir-finanzas").tap()
        type(into: "importe", "12,50")
        shot("06 Finanzas con teclado")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.12)).tap()
        sleep(1)
        XCTAssertEqual(app.keyboards.count, 0, "El teclado no se cierra al tocar fuera")
        // Desde la 0.9 el formulario es más largo (estado, devolución…): el botón puede quedar bajo el borde.
        scrollTo("guardar-movimiento")
        el("guardar-movimiento").tap()
        scrollToText("12,50") // el movimiento sale debajo del formulario
        wait(withText("12,50"), "el gasto guardado")
        sleep(1)
        shot("07 Finanzas con gasto")
        el("Volver").tap()

        // Tema Neón
        wait(el("Ajustes"), "Inicio")
        el("Ajustes").tap()

        // Avisos: el permiso de iOS y la hora
        scrollTo("avisos") // debajo de «Tu perfil» y «Organización»
        wait(el("avisos"), "el interruptor de avisos")
        el("avisos").tap()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for label in ["Allow", "Permitir"] where springboard.buttons[label].waitForExistence(timeout: 4) { springboard.buttons[label].tap(); break }
        _ = el("18:00").waitForExistence(timeout: 5)
        scrollTo("18:00")
        wait(el("18:00"), "la hora de los avisos (avisos activados)")
        el("18:00").tap()
        shot("08a Avisos activados")

        // Copia: desde la 0.10 va cifrada con contraseña; luego se abre la hoja de compartir de iOS.
        // Contraseña inventada solo para el simulador (no es de nadie).
        scrollTo("copia-clave")
        type(into: "copia-clave", "simulador-prueba-42")
        closeKeyboard() // antes del segundo campo
        scrollTo("copia-clave2")
        type(into: "copia-clave2", "simulador-prueba-42")
        closeKeyboard()
        sleep(1)
        scrollTo("exportar")
        el("exportar").tap()
        // Cifrar con PBKDF2 (600 000 vueltas) tarda en el simulador: esperar a la hoja de compartir de iOS.
        let sheet = app.otherElements["ActivityListView"]
        let close = app.buttons.matching(NSPredicate(format: "label IN %@ OR identifier IN %@", ["Close", "Cerrar"], ["Close", "Cerrar"])).firstMatch
        _ = sheet.waitForExistence(timeout: 45) || close.waitForExistence(timeout: 5)
        sleep(1)
        shot("08b Compartir copia")
        if close.exists { close.tap() } else if sheet.exists { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.08)).tap() }
        var gone = 0
        while (sheet.exists || close.exists) && gone < 10 { sleep(1); gone += 1 }
        sleep(1)
        wait(el("exportar"), "volver a Ajustes tras compartir")

        applyTheme("neon", "Neón")
        sleep(1)
        shot("08c Ajustes Neón")
        el("Volver").tap()
        sleep(2)
        shot("09 Inicio Neón")

        // Cerrar y volver a abrir: los datos siguen ahí
        app.terminate()
        app.launch()
        wait(el("ir-notas"), "Inicio tras reabrir", timeout: 60)
        scrollToText("Prueba iPhone")
        wait(withText("Prueba iPhone"), "la nota tras reabrir la app")
        sleep(2)
        shot("10 Reabierta")
        scrollUpTo("ir-tareas")
        tapExpecting("ir-tareas", opens: "tarea-titulo", timeout: 15)
        wait(el("tarea-titulo"), "la pantalla Tareas tras reabrir (el toque en «ir-tareas» no la ha abierto)")
        wait(el("Hecha: Llamar al banco"), "la tarea hecha tras reabrir")
    }

    /// «A mi alrededor» con la red de verdad (20-dic, la 0.17.0 no encontraba nada): Mapas de Apple, en Vitoria-Gasteiz. Va después
    /// del recorrido (XCTest las ordena por nombre) y no depende de él. Deja apuntado de dónde salieron los lugares o qué error dio.
    func testZAlrededorConRedReal() {
        app.launch()
        if el("asistente-lista").waitForExistence(timeout: 20) { tapExpecting("Volver", opens: "ir-notas", timeout: 60) }
        wait(el("ir-notas"), "Inicio", timeout: 60)
        lastSwipe = Date()
        scrollTo("acceso-ios.nearby")
        tapExpecting("acceso-ios.nearby", opens: "cerca-buscar-zona", timeout: 15)
        type(into: "cerca-buscar-zona", "Vitoria-Gasteiz")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.12)).tap()
        sleep(1)
        scrollTo("cerca-buscar-zona-boton")
        // El toque tiene que dar un resultado de ESA petición: el centro elegido, varias zonas o un error (la app corta a los 20 s).
        // Si no llega, diagnóstico y fallo; nunca se pasa a mirar Mapas de Apple sin haber buscado (50764906457).
        let zone = app.descendants(matching: .any).matching(NSPredicate(format:
            "identifier == 'cerca-zona-opcion' OR identifier == 'cerca-estado' OR label BEGINSWITH 'Buscando alrededor de'")).firstMatch
        tapExpecting("cerca-buscar-zona-boton", shows: zone, named: "la zona (centro, opciones o error)", timeout: 30)
        if el("cerca-estado").exists && !el("cerca-zona-opcion").exists {
            shot("11 Alrededor sin zona")
            XCTFail("La zona no se ha encontrado: \(el("cerca-estado").label)")
            return
        }
        // Si el iPhone da varias zonas con ese nombre, se elige la primera.
        if el("cerca-zona-opcion").exists {
            let center = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Buscando alrededor de'")).firstMatch
            tapExpecting("cerca-zona-opcion", shows: center, named: "el centro elegido", timeout: 15)
        }
        // Buscando: «Buscando…» y «Cancelar la búsqueda»; Apple suele tardar segundos y OpenStreetMap, hasta un minuto.
        var waited = 0
        while (el("cerca-cancelar").exists || el("cerca-buscar").label != "Buscar aquí") && waited < 90 { sleep(1); waited += 1 }
        XCTAssertFalse(el("cerca-cancelar").exists, "La búsqueda no termina")
        XCTAssertEqual(el("cerca-buscar").label, "Buscar aquí", "La búsqueda no termina: \(rawState(el("cerca-buscar")))")
        if el("cerca-estado").exists { note("alrededor estado: \(el("cerca-estado").label)") }
        // La atribución es texto del pie, no se toca: basta con leerla (50748765162: se veía en el vídeo y `scrollTo` la rechazaba).
        let source = readText("cerca-fuente")
        note("alrededor fuente: \(source), \(waited) s")
        shot("11 Alrededor")
        // Lo que se valida es Mapas de Apple: si contestó OpenStreetMap (porque Apple falló), la prueba falla y queda apuntado.
        XCTAssertTrue(source.hasPrefix("Lugares de Mapas de Apple"), "No contestó Mapas de Apple: \(source)")
        // Cada deslizamiento sube unas 4 fichas. Con unos 50 lugares, 12 no llegaban arriba (52128297314, visto en el vídeo).
        scrollUpTo("cerca-cuantos", limit: 40)
        let count = el("cerca-cuantos").label
        note("alrededor: \(count)")
        // «N lugar(es) · …»: hace falta un número mayor que cero y al menos una fila de lugar de verdad en pantalla.
        let n = Int(count.prefix(while: { $0.isNumber })) ?? 0
        XCTAssertGreaterThan(n, 0, "Sin lugares en Vitoria-Gasteiz: \(count)")
        XCTAssertTrue(el("cerca-lugar").waitForExistence(timeout: 5), "No hay ninguna fila de lugar")
        // Una fila de verdad en la franja tocable (falla si ninguna llega a verse).
        guard let row = scrollToVisible("cerca-lugar") else { return }
        note("alrededor fila en pantalla: marco \(row.frame)")
        shot("12 Alrededor lugar")
    }
}
