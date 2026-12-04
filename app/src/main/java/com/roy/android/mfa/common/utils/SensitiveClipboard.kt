package com.roy.android.mfa.common.utils

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle

internal fun Context.copySensitiveText(label: CharSequence, value: String): Boolean {
  val clipboard = getSystemService(ClipboardManager::class.java) ?: return false
  val clip = ClipData.newPlainText(label, value).apply {
    this.description.extras = PersistableBundle().apply {
      putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
    }
  }
  clipboard.setPrimaryClip(clip)
  return true
}
