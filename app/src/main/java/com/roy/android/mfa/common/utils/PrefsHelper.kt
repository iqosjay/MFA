package com.roy.android.mfa.common.utils

import android.content.Context
import androidx.core.content.edit

class PrefsHelper private constructor(context: Context, filename: String) {

  private val sharedPreference = context.getSharedPreferences(filename, Context.MODE_PRIVATE)

  fun put(key: String, value: Boolean, commit: Boolean = false) {
    sharedPreference.edit(commit = commit) {
      putBoolean(key, value)
    }
  }

  fun putAndCommit(key: String, value: Boolean): Boolean = sharedPreference.edit().putBoolean(key, value).commit()

  fun put(key: String, value: Int, commit: Boolean = false) {
    sharedPreference.edit(commit = commit) {
      putInt(key, value)
    }
  }

  fun put(key: String, value: Long, commit: Boolean = false) {
    sharedPreference.edit(commit = commit) {
      putLong(key, value)
    }
  }

  fun put(key: String, value: Float, commit: Boolean = false) {
    sharedPreference.edit(commit = commit) {
      putFloat(key, value)
    }
  }

  fun put(key: String, value: Double, commit: Boolean = false) {
    sharedPreference.edit(commit = commit) {
      putLong(key, value.toRawBits())
    }
  }

  fun put(key: String, value: String, commit: Boolean = false) {
    sharedPreference.edit(commit = commit) {
      putString(key, value)
    }
  }

  fun put(key: String, value: Set<String>, commit: Boolean = false) {
    sharedPreference.edit(commit = commit) {
      putStringSet(key, value)
    }
  }

  fun getBool(key: String, defaultValue: Boolean = false): Boolean {
    if (sharedPreference.contains(key)) {
      return sharedPreference.getBoolean(key, defaultValue)
    }
    return defaultValue
  }

  fun getInt32(key: String, defaultValue: Int = 0): Int {
    if (sharedPreference.contains(key)) {
      return sharedPreference.getInt(key, defaultValue)
    }
    return defaultValue
  }

  fun getInt64(key: String, defaultValue: Long = 0L): Long {
    if (sharedPreference.contains(key)) {
      return sharedPreference.getLong(key, defaultValue)
    }
    return defaultValue
  }

  fun getFloat(key: String, defaultValue: Float = 0f): Float {
    if (sharedPreference.contains(key)) {
      return sharedPreference.getFloat(key, defaultValue)
    }
    return defaultValue
  }

  fun getDouble(key: String, defaultValue: Double = 0.0): Double {
    val fallback = defaultValue.toRawBits()
    if (sharedPreference.contains(key)) {
      return Double.fromBits(sharedPreference.getLong(key, fallback))
    }
    return defaultValue
  }

  fun getString(key: String, defaultValue: String? = null): String? {
    if (sharedPreference.contains(key)) {
      return sharedPreference.getString(key, defaultValue)
    }
    return defaultValue
  }

  fun getStringSet(key: String, defaultValue: Set<String>? = null): Set<String>? {
    if (sharedPreference.contains(key)) {
      return sharedPreference.getStringSet(key, defaultValue)
    }
    return defaultValue
  }

  fun contains(key: String): Boolean = sharedPreference.contains(key)

  fun remove(key: String, commit: Boolean = false) {
    sharedPreference.edit(commit = commit) { remove(key) }
  }

  fun cleanup(commit: Boolean = false) {
    sharedPreference.edit(commit = commit) {
      clear()
    }
  }

  companion object {
    private val prefsMap = hashMapOf<String, PrefsHelper>()

    @Synchronized
    fun get(context: Context, name: String? = null): PrefsHelper {
      val filename = name ?: context.packageName
      return prefsMap.getOrPut(filename) {
        PrefsHelper(context.applicationContext ?: context, filename)
      }
    }
  }
}
