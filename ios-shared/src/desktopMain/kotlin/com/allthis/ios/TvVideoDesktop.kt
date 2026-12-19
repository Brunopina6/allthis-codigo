package com.allthis.ios.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.allthis.ios.adb.VideoFeed

internal actual val canShowVideo = false

@Composable
internal actual fun TvVideo(feed: VideoFeed, modifier: Modifier) = Box(modifier)
