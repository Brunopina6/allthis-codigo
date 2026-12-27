package com.allthis.ios.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint

/** Pincel de una capa que sale difuminada. [sigma], en las medidas de lo que se dibuja. */
internal expect fun blurPaint(sigma: Float): Paint

/** Pincel de una capa de la que solo queda su sombra, movida [dx], [dy]. */
internal expect fun shadowPaint(dx: Float, dy: Float, sigma: Float, color: Color): Paint
