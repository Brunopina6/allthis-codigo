package com.allthis.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIAccessibilityReduceMotionStatusDidChangeNotification
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow

@Composable
actual fun ApplySystemBars(dark: Boolean) {
    LaunchedEffect(dark) {
        val style = if (dark) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight
        // La barra de estado sigue el estilo de la ventana: con un tema oscuro, la hora y la batería salen en blanco.
        @Suppress("DEPRECATION")
        UIApplication.sharedApplication.windows.forEach { (it as? UIWindow)?.overrideUserInterfaceStyle = style }
    }
}

@Composable
actual fun systemReducesMotion(): Boolean {
    var on by remember { mutableStateOf(UIAccessibilityIsReduceMotionEnabled()) }
    DisposableEffect(Unit) {
        on = UIAccessibilityIsReduceMotionEnabled()
        val nc = NSNotificationCenter.defaultCenter
        val token = nc.addObserverForName(UIAccessibilityReduceMotionStatusDidChangeNotification, `object` = null, queue = NSOperationQueue.mainQueue) { _ -> on = UIAccessibilityIsReduceMotionEnabled() }
        onDispose { nc.removeObserver(token) }
    }
    return on
}
