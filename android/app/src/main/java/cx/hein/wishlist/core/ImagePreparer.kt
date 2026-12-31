package cx.hein.wishlist.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.max

class PreparedImage(val data: ByteArray, val mimeType: String, val extension: String)

/**
 * The backend accepts JPEG, PNG, GIF and WebP up to 5 MB. Anything else (HEIC, large photos) is converted to a
 * JPEG that fits.
 */
object ImagePreparer {
  private const val MAX_BYTES = 5 * 1024 * 1024

  fun prepare(data: ByteArray): PreparedImage {
    val type = detect(data)
    if (type != null && data.size <= MAX_BYTES) return PreparedImage(data, type.first, type.second)
    for ((side, quality) in listOf(4096 to 85, 2560 to 80, 2048 to 75, 1600 to 70, 1200 to 65)) {
      val jpeg = runCatching { jpeg(data, side, quality) }.getOrNull() ?: continue
      if (jpeg.size <= MAX_BYTES) return PreparedImage(jpeg, "image/jpeg", "jpg")
    }
    throw LocalizedAppException(if (type == null) TKey.ErrorsUNSUPPORTEDIMAGE else TKey.EditorImageTooLarge)
  }

  fun detect(data: ByteArray): Pair<String, String>? {
    val header = String(data, 0, minOf(12, data.size), Charsets.ISO_8859_1)
    return when {
      header.startsWith("\u00FF\u00D8\u00FF") -> "image/jpeg" to "jpg"
      header.startsWith("\u0089PNG\r\n\u001A\n") -> "image/png" to "png"
      header.startsWith("GIF87a") || header.startsWith("GIF89a") -> "image/gif" to "gif"
      header.startsWith("RIFF") && header.endsWith("WEBP") -> "image/webp" to "webp"
      else -> null
    }
  }

  private fun jpeg(data: ByteArray, maxSide: Int, quality: Int): ByteArray {
    val source = ImageDecoder.createSource(ByteBuffer.wrap(data))
    val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
      decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
      val scale = maxSide.toDouble() / max(info.size.width, info.size.height)
      if (scale < 1) {
        decoder.setTargetSize(
          (info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
      }
    }
    // JPEG has no transparency; without this it would turn black.
    val opaque = Bitmap.createBitmap(decoded.width, decoded.height, Bitmap.Config.ARGB_8888)
    Canvas(opaque).apply {
      drawColor(Color.WHITE)
      drawBitmap(decoded, 0f, 0f, null)
    }
    return ByteArrayOutputStream().also { opaque.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
  }
}
