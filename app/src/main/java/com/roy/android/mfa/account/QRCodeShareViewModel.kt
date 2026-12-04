package com.roy.android.mfa.account

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.roy.android.mfa.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class QRCodeShareViewModel(private val app: Application) : AndroidViewModel(app) {
  internal sealed interface State {
    data object Loading : State
    data class Ready(val data: QRCodeShareData) : State
    data object Error : State
  }

  private val dataSource = QRCodeShareDataSource(app)
  private val mutableState = MutableStateFlow<State>(State.Loading)
  private val mutableSaving = MutableStateFlow(false)
  private val feedback = Channel<Int>(Channel.BUFFERED)
  private var loadRequested = false

  internal val state = mutableState.asStateFlow()
  val saving = mutableSaving.asStateFlow()
  internal val messages = feedback.receiveAsFlow()

  internal fun load(accountId: String?, primaryColor: Int) {
    if (loadRequested) {
      return
    }
    loadRequested = true
    viewModelScope.launch {
      try {
        val data = accountId?.let { dataSource.load(it, primaryColor) }
        mutableState.value = data?.let { State.Ready(it) } ?: State.Error
      } catch (x: Throwable) {
        if (x is CancellationException || x is Error) {
          throw x
        }
        mutableState.value = State.Error
      }
    }
  }

  internal fun beginSave(): Boolean {
    if (mutableSaving.value || mutableState.value !is State.Ready) {
      return false
    }
    mutableSaving.value = true
    return true
  }

  internal fun onSavePermissionResult(granted: Boolean) {
    if (!granted) {
      mutableSaving.value = false
      feedback.trySend(R.string.qr_share_permission_denied)
      return
    }
    mutableSaving.value = true
    viewModelScope.launch {
      try {
        // The permission result can arrive while a restarted screen is reloading its account.
        val ready = state.first { State.Loading != it } as? State.Ready
        if (null == ready) {
          feedback.trySend(R.string.qr_share_save_failed)
          return@launch
        }
        QRCodeGallery.save(app, ready.data.bitmap)
        feedback.trySend(R.string.qr_share_saved)
      } catch (x: Throwable) {
        if (x is CancellationException || x is Error) {
          throw x
        }
        feedback.trySend(R.string.qr_share_save_failed)
      } finally {
        mutableSaving.value = false
      }
    }
  }
}
