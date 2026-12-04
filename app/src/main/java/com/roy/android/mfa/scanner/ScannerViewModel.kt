package com.roy.android.mfa.scanner

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.roy.android.mfa.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ScannerViewModel(private val app: Application) : AndroidViewModel(app) {
  val message = MutableStateFlow(app.getString(R.string.scanner_message_ready))
  private val scannedAccount = MutableStateFlow<OtpAccountInput?>(null)
  private val mutableGalleryActive = MutableStateFlow(false)
  private val galleryMessages = Channel<Int>(Channel.CONFLATED)
  val account = scannedAccount.asStateFlow()
  val galleryActive = mutableGalleryActive.asStateFlow()
  val galleryFeedback = galleryMessages.receiveAsFlow()

  fun showMessage(@StringRes messageId: Int) {
    message.value = app.getString(messageId)
  }

  fun onQrDecoded(value: String) {
    viewModelScope.launch {
      if (mutableGalleryActive.value || null != scannedAccount.value) {
        return@launch
      }
      val candidate = OtpAuthParser.parse(value)
      if (null == candidate) {
        showMessage(R.string.scanner_message_invalid_code)
      } else {
        scannedAccount.value = candidate
      }
    }
  }

  fun beginGallerySelection(): Boolean {
    return null == scannedAccount.value && mutableGalleryActive.compareAndSet(false, true)
  }

  fun onGallerySelection(uri: Uri?) {
    if (null == uri || null != scannedAccount.value) {
      mutableGalleryActive.value = false
      return
    }
    mutableGalleryActive.value = true
    viewModelScope.launch {
      try {
        val codes = withContext(Dispatchers.IO) { QRCodeImageDecoder.decode(app.contentResolver, uri) }
        val candidate = codes.firstNotNullOfOrNull(OtpAuthParser::parse)
        when {
          null != candidate -> scannedAccount.value = candidate
          codes.isEmpty()   -> galleryMessages.trySend(R.string.scanner_gallery_no_code)
          else              -> galleryMessages.trySend(R.string.scanner_gallery_unsupported_code)
        }
      } catch (x: Throwable) {
        if (x is CancellationException || x is Error) {
          throw x
        }
        galleryMessages.trySend(R.string.scanner_gallery_read_error)
      } finally {
        mutableGalleryActive.value = false
      }
    }
  }
}
