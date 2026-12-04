package com.roy.android.mfa.scanner

import android.net.Uri
import com.roy.android.mfa.core.NativeCore
import java.net.URI
import java.net.URISyntaxException

class OtpAccountInput(
  val accountName: String,
  val issuer: String,
  val secretBase32: String
)

object OtpAuthParser {
  const val MAX_LABEL_LENGTH = 128
  const val MAX_SECRET_INPUT_LENGTH = 4096

  private val supportedParameters = setOf("secret", "issuer", "algorithm", "digits", "period")

  fun parse(value: String): OtpAccountInput? {
    val uri = try {
      URI(value.trim())
    } catch (x: Throwable) {
      if (x !is URISyntaxException) {
        throw x
      }
      return null
    }
    if (!"otpauth".equals(uri.scheme, ignoreCase = true) ||
      !"totp".equals(uri.rawAuthority, ignoreCase = true) || null != uri.rawFragment
    ) {
      return null
    }

    val rawLabel = uri.rawPath.orEmpty().removePrefix("/")
    if (rawLabel.isEmpty() || '/' in rawLabel) {
      return null
    }
    val label = Uri.decode(rawLabel).orEmpty()
    val issuerFromLabel = label.substringBefore(':', "").trim()
    val accountName = label.substringAfter(':', label).trim()
    if (accountName.isEmpty() || !isValidLabel(accountName) || !isValidLabel(issuerFromLabel) ||
      (':' in label && issuerFromLabel.isEmpty())
    ) {
      return null
    }

    val parameters = mutableMapOf<String, String>()
    for (parameter in uri.rawQuery.orEmpty().split('&')) {
      val name = Uri.decode(parameter.substringBefore('=')).orEmpty()
      if (name in supportedParameters) {
        val parameterValue = Uri.decode(parameter.substringAfter('=', "")).orEmpty()
        if (null != parameters.put(name, parameterValue)) {
          return null
        }
      }
    }
    if (!"SHA1".equals(parameters["algorithm"] ?: "SHA1", ignoreCase = true) ||
      "6" != (parameters["digits"] ?: "6") || "30" != (parameters["period"] ?: "30")
    ) {
      return null
    }

    val issuer = parameters["issuer"].orEmpty().trim().ifEmpty { issuerFromLabel }
    if (!isValidLabel(issuer) || (issuerFromLabel.isNotEmpty() && issuerFromLabel != issuer)) {
      return null
    }
    val secret = normalizeBase32(parameters["secret"].orEmpty()) ?: return null
    return OtpAccountInput(accountName, issuer, secret)
  }

  fun normalizeBase32(input: String): String? {
    if (MAX_SECRET_INPUT_LENGTH < input.length) {
      return null
    }

    val secret = StringBuilder()
    var padding = 0
    for (character in input) {
      if (character.isWhitespace() || '-' == character) {
        continue
      }
      if ('=' == character) {
        ++padding
        continue
      }
      val symbol = if (character in 'a'..'z') {
        character.uppercaseChar()
      } else {
        character
      }
      if (0 != padding || (symbol !in 'A'..'Z' && symbol !in '2'..'7')) {
        return null
      }
      secret.append(symbol)
    }
    if (secret.isEmpty() || NativeCore.MAX_BASE32_LENGTH < secret.length) {
      return null
    }

    val expectedPadding = when (secret.length % 8) {
      0    -> 0
      2    -> 6
      4    -> 4
      5    -> 3
      7    -> 1
      else -> return null
    }
    val finalSymbol = secret.last()
    val finalValue = if (finalSymbol in 'A'..'Z') {
      finalSymbol - 'A'
    } else {
      finalSymbol - '2' + 26
    }
    val unusedBits = secret.length * 5 % 8
    if ((0 != padding && expectedPadding != padding) || 0 != (finalValue and ((1 shl unusedBits) - 1))) {
      return null
    }
    return secret.toString()
  }

  private fun isValidLabel(label: String): Boolean {
    return MAX_LABEL_LENGTH >= label.length && label.none { ':' == it || '\uFFFD' == it || it.isISOControl() }
  }
}
