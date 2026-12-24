package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.allthis.ios.data.VideoPlayer

/** Donde se ve [player]. */
@Composable
internal expect fun VideoSurface(player: VideoPlayer, modifier: Modifier)
