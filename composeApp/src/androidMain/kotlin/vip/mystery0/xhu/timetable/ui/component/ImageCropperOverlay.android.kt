package vip.mystery0.xhu.timetable.ui.component

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

actual suspend fun ImageBitmap.encodeToJpegByteArray(quality: Int): ByteArray =
    withContext(Dispatchers.Default) {
        val clampedQuality = quality.coerceIn(0, 100)
        ByteArrayOutputStream().use { stream ->
            val ok = asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, clampedQuality, stream)
            if (!ok) error("JPEG 编码失败")
            stream.toByteArray()
        }
    }
