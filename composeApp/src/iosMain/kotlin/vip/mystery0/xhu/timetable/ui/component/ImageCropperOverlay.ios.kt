package vip.mystery0.xhu.timetable.ui.component

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class)
actual suspend fun ImageBitmap.encodeToJpegByteArray(quality: Int): ByteArray =
    withContext(Dispatchers.Default) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) error("图片尺寸无效")

        val pixels = IntArray(w * h)
        readPixels(pixels)

        // readPixels 返回 ARGB_8888；显式解包为 RGBA 字节序并将透明像素合成到白底，
        // 避免端序差异导致的通道互换，同时直接走原生 CoreGraphics + UIKit，不依赖 Skiko 符号。
        val rgba = ByteArray(w * h * 4)
        for (i in pixels.indices) {
            val argb = pixels[i]
            val a = (argb ushr 24) and 0xFF
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val offset = i * 4
            if (a == 255) {
                rgba[offset] = r.toByte()
                rgba[offset + 1] = g.toByte()
                rgba[offset + 2] = b.toByte()
            } else {
                rgba[offset] = ((r * a + 255 * (255 - a)) / 255).toByte()
                rgba[offset + 1] = ((g * a + 255 * (255 - a)) / 255).toByte()
                rgba[offset + 2] = ((b * a + 255 * (255 - a)) / 255).toByte()
            }
            rgba[offset + 3] = 0xFF.toByte()
        }

        val compressionQuality = quality.coerceIn(0, 100) / 100.0
        val colorSpace = CGColorSpaceCreateDeviceRGB() ?: error("无法创建色彩空间")
        try {
            rgba.usePinned { pinned ->
                val context = CGBitmapContextCreate(
                    data = pinned.addressOf(0),
                    width = w.toULong(),
                    height = h.toULong(),
                    bitsPerComponent = 8uL,
                    bytesPerRow = (w * 4).toULong(),
                    space = colorSpace,
                    bitmapInfo = CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value,
                ) ?: error("无法创建位图上下文")
                try {
                    val cgImage = CGBitmapContextCreateImage(context) ?: error("无法生成图像")
                    try {
                        val uiImage = UIImage.imageWithCGImage(cgImage)
                        val jpegData = UIImageJPEGRepresentation(uiImage, compressionQuality)
                            ?: error("JPEG 编码失败")
                        val length = jpegData.length.toInt()
                        if (length <= 0) error("JPEG 编码结果为空")
                        val srcBytes = jpegData.bytes ?: error("JPEG 数据指针为空")
                        ByteArray(length).apply {
                            usePinned { dstPinned ->
                                memcpy(dstPinned.addressOf(0), srcBytes, jpegData.length)
                            }
                        }
                    } finally {
                        CGImageRelease(cgImage)
                    }
                } finally {
                    CGContextRelease(context)
                }
            }
        } finally {
            CGColorSpaceRelease(colorSpace)
        }
    }
