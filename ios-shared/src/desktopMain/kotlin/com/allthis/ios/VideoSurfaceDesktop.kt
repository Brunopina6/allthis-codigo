package com.allthis.ios.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.allthis.ios.data.VideoPlayer

/** En el ordenador no hay reproductor: un rectángulo ficticio, solo para las pruebas. */
@Composable
internal actual fun VideoSurface(player: VideoPlayer, modifier: Modifier) = Canvas(modifier.testTag("video-superficie")) { drawRect(Color(0xFF35506B)) }
