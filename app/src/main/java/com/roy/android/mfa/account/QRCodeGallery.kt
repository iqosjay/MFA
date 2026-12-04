package com.roy.android.mfa.account

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal object QRCodeGallery {
  private const val ALBUM_NAME = "MFA"
  private const val PNG_MIME_TYPE = "image/png"

  suspend fun save(context: Context, bitmap: Bitmap): Unit = withContext(Dispatchers.IO) {
    val appContext = context.applicationContext ?: context
    val fileName = "$ALBUM_NAME-${UUID.randomUUID()}.png"
    if (Build.VERSION_CODES.Q <= Build.VERSION.SDK_INT) {
      saveMediaStore(appContext, bitmap, fileName)
    } else {
      saveLegacy(appContext, bitmap, fileName)
    }
  }

  @RequiresApi(Build.VERSION_CODES.Q)
  private suspend fun saveMediaStore(context: Context, bitmap: Bitmap, fileName: String) {
    val resolver = context.contentResolver
    val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val values = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
      put(MediaStore.Images.Media.MIME_TYPE, PNG_MIME_TYPE)
      put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM_NAME")
      put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(collection, values) ?: throw IOException("Could not create the QR image")
    var published = false
    try {
      currentCoroutineContext().ensureActive()
      val output = resolver.openOutputStream(uri, "w") ?: throw IOException("Could not open the QR image")
      output.use { writePng(bitmap, it) }
      currentCoroutineContext().ensureActive()
      val update = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
      if (0 >= resolver.update(uri, update, null, null)) {
        throw IOException("Could not publish the QR image")
      }
      published = true
    } finally {
      if (!published) {
        runCatching { resolver.delete(uri, null, null) }
      }
    }
  }

  @Suppress("DEPRECATION")
  private suspend fun saveLegacy(context: Context, bitmap: Bitmap, fileName: String) {
    val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
    val directory = File(pictures, ALBUM_NAME)
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
      throw IOException("Could not create the MFA album")
    }
    val destination = File(directory, fileName)
    // Give the image its public name after encoding succeeds.
    val temporary = File.createTempFile(".mfa-", ".tmp", directory)
    var moved = false
    var published = false
    try {
      currentCoroutineContext().ensureActive()
      temporary.outputStream().use { writePng(bitmap, it) }
      currentCoroutineContext().ensureActive()
      if (!temporary.renameTo(destination)) {
        throw IOException("Could not save the QR image")
      }
      moved = true
      currentCoroutineContext().ensureActive()
      MediaScannerConnection.scanFile(context, arrayOf(destination.absolutePath), arrayOf(PNG_MIME_TYPE), null)
      published = true
    } finally {
      temporary.delete()
      if (moved && !published) {
        destination.delete()
      }
    }
  }

  private fun writePng(bitmap: Bitmap, output: OutputStream) {
    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
      throw IOException("Could not encode the QR image")
    }
  }
}
