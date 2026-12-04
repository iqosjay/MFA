package com.roy.android.mfa.account

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AccountKeyStore(directory: File) {
  private val envelope = AtomicFile(File(directory, "account_key.v1"))

  fun load(canCreate: () -> Boolean = { false }): ByteArray = synchronized(lock) {
    val sealedKey = try {
      envelope.readFully()
    } catch (x: Throwable) {
      if (x !is FileNotFoundException || envelope.baseFile.exists()) {
        throw x
      }
      null
    }
    val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
    val wrappingKey = keyStore.getKey(ALIAS, null) as? SecretKey
    if (null != sealedKey) {
      check(null != wrappingKey && IV_BYTES + TAG_BYTES + KEY_BYTES == sealedKey.size)
      return@synchronized Cipher.getInstance(TRANSFORMATION).run {
        init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(TAG_BYTES * 8, sealedKey, 0, IV_BYTES))
        doFinal(sealedKey, IV_BYTES, sealedKey.size - IV_BYTES)
      }
    }

    check(canCreate())
    val key = ByteArray(KEY_BYTES)
    try {
      SecureRandom().nextBytes(key)
      val encrypted = Cipher.getInstance(TRANSFORMATION).run {
        init(Cipher.ENCRYPT_MODE, wrappingKey ?: generateWrappingKey())
        check(IV_BYTES == iv.size)
        iv + doFinal(key)
      }
      val stream = envelope.startWrite()
      try {
        stream.run {
          write(encrypted)
          fd.sync()
        }
      } catch (x: Throwable) {
        envelope.failWrite(stream)
        throw x
      }
      envelope.finishWrite(stream)
      check(envelope.readFully().contentEquals(encrypted))
      key
    } catch (x: Throwable) {
      key.fill(0)
      throw x
    }
  }

  private fun generateWrappingKey(): SecretKey =
    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
      init(
        KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .setKeySize(KEY_BYTES * 8)
          .build()
      )
      generateKey()
    }

  private companion object {
    const val PROVIDER = "AndroidKeyStore"
    const val ALIAS = "mfa.account-key.v1"
    const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val KEY_BYTES = 32
    const val IV_BYTES = 12
    const val TAG_BYTES = 16
    val lock = Any()
  }
}
