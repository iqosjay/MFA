package com.roy.android.mfa.scanner

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.GrayscaleLuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.common.HybridBinarizer

internal class QrAnalyzer : ImageAnalysis.Analyzer {
  var onDecoded: ((String) -> Unit)? = null

  private val reader = MultiFormatReader().apply {
    setHints(
      mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.ALSO_INVERTED to true
      )
    )
  }
  private var luminanceBytes = ByteArray(0)

  override fun analyze(image: ImageProxy) {
    try {
      val source = extractLuminance(image) ?: return
      onDecoded?.invoke(reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text)
    } catch (x: Throwable) {
      if (x !is NotFoundException) {
        throw x
      }
    } finally {
      image.close()
    }
  }

  private fun extractLuminance(image: ImageProxy): GrayscaleLuminanceSource? {
    val crop = image.cropRect
    val width = crop.width()
    val height = crop.height()
    val plane = image.planes.firstOrNull() ?: return null
    if (crop.isEmpty) {
      return null
    }

    val buffer = plane.buffer.duplicate()
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val start = buffer.position() + crop.top * rowStride + crop.left * pixelStride
    val end = start + (height - 1) * rowStride + (width - 1) * pixelStride
    if (0 > start || buffer.limit() <= end) {
      return null
    }

    if (luminanceBytes.size != width * height) {
      luminanceBytes = ByteArray(width * height)
    }
    for (row in 0 until height) {
      val rowStart = start + row * rowStride
      val outputStart = row * width
      if (1 == pixelStride) {
        buffer.let {
          it.position(rowStart)
          it.get(luminanceBytes, outputStart, width)
        }
      } else {
        for (column in 0 until width) {
          luminanceBytes[outputStart + column] = buffer.get(rowStart + column * pixelStride)
        }
      }
    }
    return GrayscaleLuminanceSource(width, height, luminanceBytes)
  }
}
