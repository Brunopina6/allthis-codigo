package com.allthis.ios.data

import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import com.allthis.ios.AllThisIosApp
import com.allthis.ios.Screen
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import platform.Foundation.NSTemporaryDirectory
import platform.UIKit.UIViewController

/**
 * La app entera, con sus pantallas de verdad y datos ficticios, para que la prueba les haga una foto: Inicio y AllEdit. Los datos van en un archivo aparte
 * y los de la app no se tocan; el diseño y la foto de prueba sí se quedan en la lista de AllEdit de ese simulador. Solo entra en la app del iPhone simulado: la IPA no lo lleva. La abre FinishCheckView.swift y la mira FinishTests.swift.
 */
object FinishCheck {
    private const val FILE = "prueba-acabado.json"
    private const val NAME = "Cartel de prueba"

    /** [theme]: la clave del tema. [studio]: abrir AllEdit, con Inicio detrás. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    fun controller(theme: String, studio: Boolean): UIViewController {
        val store = Store(FILE).apply { update { filled().copy(themeKey = theme) } }
        if (studio) projects()
        // Como en MainViewController, sin el asistente de permisos ni la búsqueda de versiones.
        return ComposeUIViewController(configure = { onFocusBehavior = OnFocusBehavior.DoNothing; enableBackGesture = true }) { AllThisIosApp(remember { store }, if (studio) Screen.AllEdit else Screen.Home) }
    }

    private fun filled(): AppData { val today = Format.today(); val now = Store.now()
        return AppData(userName = "Alex", animationsOn = false, events = listOf(CountdownEvent("a", "Viaje a Lisboa", today.minus(300, DateTimeUnit.DAY).toString(), today.plus(24, DateTimeUnit.DAY).toString(), icon = "flight")),
            tasks = listOf(TaskItem("t1", "Regar las plantas", createdAt = now)), notes = listOf(Note("n1", "Lista para el viaje", "Cargador, chaqueta y billetes", createdAt = now, updatedAt = now, pinned = true)),
            movements = listOf(Movement("m1", 4250, false, "Compra", date = today.toString(), createdAt = now), Movement("m2", 120000, true, "Nómina", date = today.toString(), createdAt = now)),
            recent = listOf(RecentRef(Recent.EVENT, "a", now), RecentRef(Recent.NOTE, "n1", now), RecentRef(Recent.SECTION, "finance.main", now))) }

    /** Un diseño y una foto, para que la lista de proyectos no salga vacía. Una sola vez. */
    private fun projects() {
        if (Studio.list(StudioKind.DESIGN).any { it.name == NAME }) return
        DesignProjects.create(NAME, 1080, 1350)
        val temp = NSTemporaryDirectory().trimEnd('/') + "/prueba-acabado.png"
        if (AppDisk.writeBytes(temp, CasePng.of(CaseFrame.W, CaseFrame.H, CaseFrame.paint("RGBY", 1)))) PhotoProjects.create(temp, "Foto de prueba")
    }
}
