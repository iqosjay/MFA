package com.roy.android.mfa

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.roy.android.mfa.core.NativeCore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeCoreTest {
  @Test
  fun provisioningSecretUsesUnpaddedBase32() {
    val vectors = listOf(
      "f" to "MY",
      "fo" to "MZXQ",
      "foo" to "MZXW6",
      "foob" to "MZXW6YQ",
      "fooba" to "MZXW6YTB",
      "foobar" to "MZXW6YTBOI"
    )
    for ((value, expected) in vectors) {
      val secret = value.encodeToByteArray()
      assertEquals(expected, NativeCore.encodeBase32(secret))
      assertArrayEquals(secret, NativeCore.decodeBase32(expected))
    }
  }

  @Test
  fun totpMatchesRfc6238Sha1AtSixDigits() {
    val secret = NativeCore.decodeBase32("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")
    requireNotNull(secret)
    val vectors = listOf(
      59L to "287082",
      1_111_111_109L to "081804",
      1_111_111_111L to "050471",
      1_234_567_890L to "005924",
      2_000_000_000L to "279037",
      20_000_000_000L to "353130"
    )
    for ((epochSeconds, code) in vectors) {
      assertEquals(code, NativeCore.totp(secret, epochSeconds))
    }
  }

  @Test
  fun aesGcmAuthenticatesCiphertextAndAccountId() {
    val key = ByteArray(32) { it.toByte() }
    val secret = "test secret".encodeToByteArray()
    val id = "test-account-id".encodeToByteArray()
    val encrypted = NativeCore.encrypt(secret, key, id)
    assertArrayEquals(secret, NativeCore.decrypt(encrypted, key, id))
    assertThrows(SecurityException::class.java) {
      NativeCore.decrypt(encrypted, key, "different-id".encodeToByteArray())
    }
    encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
    assertThrows(SecurityException::class.java) {
      NativeCore.decrypt(encrypted, key, id)
    }
  }
}
