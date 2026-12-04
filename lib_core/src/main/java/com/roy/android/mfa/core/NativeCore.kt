package com.roy.android.mfa.core

object NativeCore {
  const val MAX_BASE32_LENGTH = (1024 * 8 + 4) / 5

  init {
    System.loadLibrary("mfa_core")
  }

  internal fun ensureLoaded() {}

  external fun decodeBase32(secret: String): ByteArray?
  external fun encodeBase32(secret: ByteArray): String

  external fun totp(secret: ByteArray, epochSeconds: Long): String

  external fun encrypt(plaintext: ByteArray, key: ByteArray, aad: ByteArray): ByteArray

  external fun decrypt(sealed: ByteArray, key: ByteArray, aad: ByteArray): ByteArray
}
