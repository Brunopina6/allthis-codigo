package com.allthis.ios

import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

/** Punto de entrada que usa la app de iPhone (iosApp/AllThis/AllThisApp.swift). */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController {
    // Registro técnico (10-dic): un cierre por una excepción de Kotlin queda en Documents/ultimo-cierre.txt (sin datos personales).
    com.allthis.ios.data.installCrashHook()
    // 11-dic: archivos de compartir y de la bóveda que quedaron en tmp si la app se cerró con la hoja abierta (no son datos tuyos).
    com.allthis.ios.data.SharedTemp.sweep(); com.allthis.ios.data.ProjectFile.clean()
    // Y la copia descifrada de una restauración a medias (nunca una que esté abierta).
    com.allthis.ios.data.BlockRestore.sweepTemp()
    return ComposeUIViewController(
        configure = {
            // La app ya deja sitio al teclado (márgenes de la ventana); que iOS no desplace además la pantalla.
            onFocusBehavior = OnFocusBehavior.DoNothing
            // Gesto de iOS de deslizar desde el borde para volver.
            enableBackGesture = true
        },
    ) { AllThisIosApp(remember { com.allthis.ios.data.AppStore.shared }, guide = true) }
}
