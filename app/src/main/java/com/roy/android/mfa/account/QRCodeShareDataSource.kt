package com.roy.android.mfa.account

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.core.graphics.ColorUtils
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.roy.android.mfa.scanner.OtpAuthParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class QRCodeShareData(
  val accountName: String,
  val issuer: String,
  val secretBase32: String,
  val bitmap: Bitmap
)

internal class QRCodeShareDataSource(context: Context) {
  private val applicationContext = context.applicationContext

  suspend fun load(accountId: String, primaryColor: Int): QRCodeShareData? {
    val provisioningURI = withContext(Dispatchers.IO) {
      val repository = AccountRepository(applicationContext)
      repository.list().firstOrNull { accountId == it.id }?.let(repository::provisioningURI)
    } ?: return null

    return withContext(Dispatchers.Default) {
      val account = OtpAuthParser.parse(provisioningURI) ?: return@withContext null
      val matrix = try {
        encode(provisioningURI)
      } catch (x: Throwable) {
        if (x !is WriterException || account.issuer.isEmpty()) {
          throw x
        }
        // The label still carries the issuer when the redundant query entry makes the code too large.
        val compactURI = Uri.parse(provisioningURI).buildUpon()
          .clearQuery()
          .appendQueryParameter("secret", account.secretBase32)
          .build()
          .toString()
        encode(compactURI)
      }
      QRCodeShareData(account.accountName, account.issuer, account.secretBase32, render(matrix, primaryColor))
    }
  }

  private fun encode(provisioningURI: String): BitMatrix =
    QRCodeWriter().encode(
      provisioningURI,
      BarcodeFormat.QR_CODE,
      BITMAP_SIDE_PX,
      BITMAP_SIDE_PX,
      mapOf(EncodeHintType.MARGIN to QUIET_ZONE_MODULES, EncodeHintType.QR_COMPACT to true)
    )

  private fun render(matrix: BitMatrix, primaryColor: Int): Bitmap {
    val width = matrix.width
    val height = matrix.height
    val moduleColor = resolveModuleColor(primaryColor)
    val pixels = IntArray(width * height) { index ->
      if (matrix[index % width, index / width]) {
        moduleColor
      } else {
        Color.WHITE
      }
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
  }

  private fun resolveModuleColor(primaryColor: Int): Int {
    val opaqueColor = ColorUtils.setAlphaComponent(primaryColor, 255)
    var low = 0
    var high = 255
    while (low < high) {
      val middle = (low + high) / 2
      val candidate = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(Color.BLACK, middle), opaqueColor)
      if (MIN_MODULE_CONTRAST <= ColorUtils.calculateContrast(candidate, Color.WHITE)) {
        high = middle
      } else {
        low = middle + 1
      }
    }
    return ColorUtils.compositeColors(ColorUtils.setAlphaComponent(Color.BLACK, low), opaqueColor)
  }

  private companion object {
    const val BITMAP_SIDE_PX = 640
    const val QUIET_ZONE_MODULES = 4
    const val MIN_MODULE_CONTRAST = 7.0
  }
}
