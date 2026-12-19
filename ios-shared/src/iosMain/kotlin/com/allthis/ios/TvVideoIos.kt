package com.allthis.ios.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import com.allthis.ios.adb.VideoFeed
import com.allthis.ios.adb.VideoSink
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVQueuedSampleBufferRenderingStatusFailed
import platform.AVFoundation.AVSampleBufferDisplayLayer
import platform.AVFoundation.sampleBufferRenderer
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreGraphics.CGRectMake
import platform.CoreMedia.CMBlockBufferCreateWithMemoryBlock
import platform.CoreMedia.CMBlockBufferRefVar
import platform.CoreMedia.CMBlockBufferReplaceDataBytes
import platform.CoreMedia.CMFormatDescriptionRef
import platform.CoreMedia.CMFormatDescriptionRefVar
import platform.CoreMedia.CMSampleBufferCreateReady
import platform.CoreMedia.CMSampleBufferGetSampleAttachmentsArray
import platform.CoreMedia.CMSampleBufferRefVar
import platform.CoreMedia.CMVideoFormatDescriptionCreateFromH264ParameterSets
import platform.CoreMedia.kCMBlockBufferAssureMemoryNowFlag
import platform.CoreMedia.kCMSampleAttachmentKey_DisplayImmediately
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView

internal actual val canShowVideo = true

/**
 * Vídeo H.264 con el descodificador del sistema: los cuadros se entregan a `AVSampleBufferVideoRenderer` (iOS 17), que admite recibirlos
 * desde un hilo de trabajo. Cada uno se enseña en cuanto llega. Nada se guarda.
 */
@OptIn(ExperimentalForeignApi::class)
internal class SampleBufferSink(layer: AVSampleBufferDisplayLayer) : VideoSink {
    private val renderer = layer.sampleBufferRenderer
    private var format: CMFormatDescriptionRef? = null

    override fun config(sps: ByteArray, pps: ByteArray) {
        release()
        memScoped {
            sps.usePinned { s ->
                pps.usePinned { p ->
                    val out = alloc<CMFormatDescriptionRefVar>()
                    val sets = allocArrayOf(s.addressOf(0).reinterpret<kotlinx.cinterop.UByteVar>(), p.addressOf(0).reinterpret())
                    val sizes = allocArray<ULongVar>(2)
                    sizes[0] = sps.size.convert(); sizes[1] = pps.size.convert()
                    if (CMVideoFormatDescriptionCreateFromH264ParameterSets(null, 2.convert(), sets, sizes, 4, out.ptr) == 0) format = out.value
                }
            }
        }
    }

    override fun frame(avcc: ByteArray, key: Boolean): Boolean = memScoped {
        val f = format ?: return false
        if (renderer.status == AVQueuedSampleBufferRenderingStatusFailed || renderer.requiresFlushToResumeDecoding) { renderer.flush(); if (!key) return false }
        val block = alloc<CMBlockBufferRefVar>()
        val n = avcc.size.toULong()
        if (CMBlockBufferCreateWithMemoryBlock(null, null, n, null, null, 0.convert(), n, kCMBlockBufferAssureMemoryNowFlag, block.ptr) != 0) return false
        val sample = alloc<CMSampleBufferRefVar>()
        try {
            if (avcc.usePinned { CMBlockBufferReplaceDataBytes(it.addressOf(0), block.value, 0.convert(), n) } != 0) return false
            val size = alloc<ULongVar>().apply { value = n }
            if (CMSampleBufferCreateReady(null, block.value, f, 1, 0, null, 1, size.ptr, sample.ptr) != 0) return false
            val info = CFArrayGetValueAtIndex(CMSampleBufferGetSampleAttachmentsArray(sample.value, true), 0)
            CFDictionarySetValue(info?.reinterpret(), kCMSampleAttachmentKey_DisplayImmediately, kCFBooleanTrue)
            renderer.enqueueSampleBuffer(sample.value)
            true
        } finally {
            sample.value?.let { CFRelease(it) }
            block.value?.let { CFRelease(it) }
        }
    }

    fun release() { format?.let { CFRelease(it) }; format = null }
}

@OptIn(ExperimentalForeignApi::class)
private class VideoView : UIView(CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    val video = AVSampleBufferDisplayLayer().apply { videoGravity = AVLayerVideoGravityResizeAspect }

    init { layer.addSublayer(video); userInteractionEnabled = false }

    override fun layoutSubviews() {
        super.layoutSubviews()
        // Sin la animación implícita de Core Animation al cambiar de tamaño.
        CATransaction.begin(); CATransaction.setDisableActions(true); video.frame = bounds; CATransaction.commit()
    }
}

@Composable
internal actual fun TvVideo(feed: VideoFeed, modifier: Modifier) {
    val view = remember { VideoView() }
    val sink = remember { SampleBufferSink(view.video) }
    DisposableEffect(feed) { feed.attach(sink); onDispose { feed.detach(sink) } }
    UIKitView(factory = { view }, modifier = modifier, properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false))
}
