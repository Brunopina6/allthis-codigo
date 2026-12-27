package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import com.allthis.ios.data.VideoPlayer
import com.allthis.ios.data.VideoPlayerIos
import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerLayer
import platform.CoreGraphics.CGRectMake
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView

@OptIn(ExperimentalForeignApi::class)
internal class PlayerView(player: AVPlayer) : UIView(CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val video = AVPlayerLayer.playerLayerWithPlayer(player).apply { setVideoGravity(AVLayerVideoGravityResizeAspect) }
    init { layer.addSublayer(video); userInteractionEnabled = false }
    override fun layoutSubviews() { super.layoutSubviews(); CATransaction.begin(); CATransaction.setDisableActions(true); video.frame = bounds; CATransaction.commit() }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun VideoSurface(player: VideoPlayer, modifier: Modifier) {
    val view = remember(player) { PlayerView((player as VideoPlayerIos).player) }
    UIKitView(factory = { view }, modifier = modifier, properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false))
}
