package com.roy.android.mfa.common

import androidx.appcompat.app.AlertDialog
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

internal suspend fun AlertDialog.awaitDismissal() {
  try {
    suspendCancellableCoroutine<Unit> { continuation ->
      setOnDismissListener { continuation.resume(Unit) }
      show()
    }
  } finally {
    setOnDismissListener(null)
    dismiss()
  }
}
