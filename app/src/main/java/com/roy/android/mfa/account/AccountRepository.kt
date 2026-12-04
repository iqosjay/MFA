package com.roy.android.mfa.account

import android.content.Context
import android.net.Uri
import com.roy.android.mfa.core.AccountDatabase
import com.roy.android.mfa.core.NativeCore
import com.roy.android.mfa.core.StoredAccount
import com.roy.android.mfa.scanner.OtpAccountInput
import com.roy.android.mfa.scanner.OtpAuthParser
import java.io.File
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class AccountRepository(context: Context) {
  private val databasePath = File(context.noBackupFilesDir, "accounts.db").absolutePath
  private val keyStore = AccountKeyStore(context.noBackupFilesDir)

  fun list(): List<StoredAccount> = AccountDatabase(databasePath).use { it.list() }

  fun add(input: OtpAccountInput): StoredAccount {
    val secret = NativeCore.decodeBase32(input.secretBase32) ?: throw IllegalArgumentException()
    try {
      return AccountDatabase(databasePath).use { database ->
        val id = UUID.randomUUID().toString()
        val key = keyStore.load { database.list().isEmpty() }
        val encryptedSecret = try {
          NativeCore.encrypt(secret, key, id.encodeToByteArray())
        } finally {
          key.fill(0)
        }
        database.insert(id, input.accountName, input.issuer, encryptedSecret)
        StoredAccount(id, input.accountName, input.issuer, encryptedSecret)
      }
    } finally {
      secret.fill(0)
    }
  }

  fun rename(id: String, accountName: String): Boolean =
    AccountDatabase(databasePath).use { it.rename(id, accountName) }

  fun delete(id: String): Boolean = AccountDatabase(databasePath).use { it.delete(id) }

  fun provisioningURI(account: StoredAccount): String {
    val key = keyStore.load()
    val secret = try {
      NativeCore.decrypt(account.encryptedSecret, key, account.id.encodeToByteArray())
    } finally {
      key.fill(0)
    }
    val encodedSecret = try {
      NativeCore.encodeBase32(secret)
    } finally {
      secret.fill(0)
    }

    val name = provisioningLabel(account.name).ifEmpty { "MFA" }
    val issuer = provisioningLabel(account.issuer)
    val label = if (issuer.isEmpty()) {
      name
    } else {
      "$issuer:$name"
    }
    return Uri.Builder()
      .scheme("otpauth")
      .authority("totp")
      .appendPath(label)
      .appendQueryParameter("secret", encodedSecret)
      .apply {
        if (issuer.isNotEmpty()) {
          appendQueryParameter("issuer", issuer)
        }
      }
      .build()
      .toString()
  }

  suspend fun generateCodes(accounts: List<StoredAccount>, period: Long, epochSeconds: Long): List<AccountCard> {
    if (accounts.isEmpty()) {
      return emptyList()
    }
    val key = keyStore.load()
    try {
      return accounts.map { account ->
        currentCoroutineContext().ensureActive()
        val code = try {
          val secret = NativeCore.decrypt(account.encryptedSecret, key, account.id.encodeToByteArray())
          try {
            NativeCore.totp(secret, epochSeconds)
          } finally {
            secret.fill(0)
          }
        } catch (x: Throwable) {
          if (x !is IllegalArgumentException && x !is IllegalStateException && x !is SecurityException) {
            throw x
          }
          null
        }
        AccountCard(account.id, account.name, account.issuer, period, code, failed = null == code)
      }
    } finally {
      key.fill(0)
    }
  }

  private fun provisioningLabel(value: String): String {
    val label = buildString(value.length) {
      for (character in value) {
        val control = '\uFFFD' == character || character.isISOControl()
        // Reserve the ASCII colon for the issuer separator required by the URI format.
        val normalized = when {
          ':' == character -> '：'
          control          -> ' '
          else             -> character
        }
        append(normalized)
      }
    }
    return label.trim().take(OtpAuthParser.MAX_LABEL_LENGTH).dropLastWhile { it.isHighSurrogate() }.trimEnd()
  }
}
