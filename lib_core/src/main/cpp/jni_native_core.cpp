#include <cstddef>
#include <cstdint>
#include <cstdio>

#include <array>
#include <mutex>

#include <jni.h>
#include <mbedtls/platform_util.h>
#include <psa/crypto.h>

#include "jni_helpers.h"

#define FXN_NATIVE_CORE(RETURN_TYPE, FXN_NAME, ...)   \
  extern "C" JNIEXPORT RETURN_TYPE JNICALL            \
  Java_com_roy_android_mfa_core_NativeCore_##FXN_NAME \
  (JNIEnv* env, jobject, __VA_ARGS__)

namespace {

constexpr char kIllegalArgument[] = "java/lang/IllegalArgumentException";
constexpr char kIllegalState[] = "java/lang/IllegalStateException";
constexpr char kSecurityError[] = "java/lang/SecurityException";
constexpr char kBase32Alphabet[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
constexpr std::size_t kMaxSecretLength = 1024;
constexpr jsize kMaxBase32Length = (kMaxSecretLength * 8 + 4) / 5;
constexpr jsize kMaxBase32InputLength = 4096;
constexpr std::size_t kMaxAadLength = 1024;
constexpr std::size_t kKeyLength = 32;
constexpr std::size_t kNonceLength = 12;
constexpr std::size_t kTagLength = 16;
constexpr std::size_t kHeaderLength = 1 + kNonceLength;
constexpr std::size_t kEnvelopeOverhead = kHeaderLength + kTagLength;
constexpr std::uint8_t kEnvelopeVersion = 1;
constexpr std::uint64_t kTimeStepSeconds = 30;
constexpr std::uint32_t kCodeModulus = 1000000;

// PSA's default configuration does not serialize operations on its key slots and RNG.
std::mutex mutex_crypto;

template<std::size_t kSize>
struct sensitive_bytes {
  std::array<std::uint8_t, kSize> bytes_{}; // Owns native copies of secret material for zeroization.
  std::size_t length_ = 0;                  // Keeps unused capacity out of cryptographic operations.

  ~sensitive_bytes() {
    mbedtls_platform_zeroize(bytes_.data(), bytes_.size());
  }
};

class scoped_key {
 public:
  scoped_key() = default;

  ~scoped_key() {
    if (!mbedtls_svc_key_id_is_null(id_)) {
      psa_destroy_key(id_);
    }
  }

  scoped_key(const scoped_key&) = delete;
  scoped_key& operator=(const scoped_key&) = delete;

  bool import(psa_key_type_t type, psa_algorithm_t algorithm, psa_key_usage_t usage, const std::uint8_t* bytes, std::size_t length) {
    if (PSA_SUCCESS != psa_crypto_init()) {
      return false;
    }
    psa_key_attributes_t attributes = PSA_KEY_ATTRIBUTES_INIT;
    psa_set_key_type(&attributes, type);
    psa_set_key_algorithm(&attributes, algorithm);
    psa_set_key_usage_flags(&attributes, usage);
    const auto status = psa_import_key(&attributes, bytes, length, &id_);
    psa_reset_key_attributes(&attributes);
    return PSA_SUCCESS == status;
  }

  mbedtls_svc_key_id_t id() const {
    return id_;
  }

 private:
  mbedtls_svc_key_id_t id_ = MBEDTLS_SVC_KEY_ID_INIT; // Volatile PSA key slot, released on scope exit.
};

template<std::size_t kSize>
bool read_java_bytes(JNIEnv* env, jbyteArray array, sensitive_bytes<kSize>& output, std::size_t minimum = 0) {
  if (nullptr == array) {
    throw_java_exception(env, kIllegalArgument, "Missing cryptographic input");
    return false;
  }
  const auto length = static_cast<std::size_t>(env->GetArrayLength(array));
  if (length < minimum || kSize < length) {
    throw_java_exception(env, kIllegalArgument, "Invalid cryptographic input length");
    return false;
  }
  output.length_ = length;
  if (0 < length) {
    env->GetByteArrayRegion(array, 0, static_cast<jsize>(length), reinterpret_cast<jbyte*>(output.bytes_.data()));
  }
  return !env->ExceptionCheck();
}

int decode_base32_symbol(jchar symbol) {
  if ('A' <= symbol && 'Z' >= symbol) {
    return symbol - 'A';
  }
  if ('a' <= symbol && 'z' >= symbol) {
    return symbol - 'a';
  }
  if ('2' <= symbol && '7' >= symbol) {
    return symbol - '2' + 26;
  }
  return -1;
}

} // namespace

FXN_NATIVE_CORE(jbyteArray, decodeBase32, jstring secret) {
  if (nullptr == secret) {
    return nullptr;
  }
  const auto length = env->GetStringLength(secret);
  if (0 == length || kMaxBase32InputLength < length) {
    return nullptr;
  }
  const auto symbols = env->GetStringChars(secret, nullptr);
  if (nullptr == symbols) {
    return nullptr;
  }

  sensitive_bytes<kMaxSecretLength> result;
  std::uint32_t buffer = 0;
  int bits = 0;
  int digits = 0;
  int padding = 0;
  bool valid = true;
  for (jsize index = 0; index < length; ++index) {
    const auto symbol = symbols[index];
    if (' ' == symbol || '\t' == symbol || '\n' == symbol || '\r' == symbol || '-' == symbol) {
      continue;
    }
    if ('=' == symbol) {
      ++padding;
      continue;
    }
    const int value = decode_base32_symbol(symbol);
    if (0 > value || 0 != padding || kMaxBase32Length == digits) {
      valid = false;
      break;
    }

    ++digits;
    buffer = (buffer << 5) | static_cast<std::uint32_t>(value);
    bits += 5;
    if (8 <= bits) {
      if (result.bytes_.size() == result.length_) {
        valid = false;
        break;
      }
      bits -= 8;
      result.bytes_[result.length_] = static_cast<std::uint8_t>(buffer >> bits);
      ++result.length_;
      buffer &= (1u << bits) - 1;
    }
  }
  env->ReleaseStringChars(secret, symbols);

  // A partial final quantum can contain only zero fill bits (RFC 4648).
  if (
    !valid || 0 == result.length_ || 5 <= bits || 0 != buffer ||
    (0 != padding && (0 == digits % 8 || 0 != (digits + padding) % 8 || 6 < padding))
  ) {
    return nullptr;
  }
  return make_java_bytes(env, result.bytes_.data(), static_cast<jsize>(result.length_));
}

FXN_NATIVE_CORE(jstring, encodeBase32, jbyteArray secret) {
  sensitive_bytes<kMaxSecretLength> input;
  if (!read_java_bytes(env, secret, input, 1)) {
    return nullptr;
  }

  sensitive_bytes<kMaxBase32Length + 1> output;
  std::uint32_t buffer = 0;
  int bits = 0;
  for (std::size_t index = 0; index < input.length_; ++index) {
    buffer = (buffer << 8) | input.bytes_[index];
    bits += 8;
    while (5 <= bits) {
      bits -= 5;
      output.bytes_[output.length_] = static_cast<std::uint8_t>(kBase32Alphabet[(buffer >> bits) & 0x1f]);
      ++output.length_;
    }
    buffer &= (1u << bits) - 1;
  }
  if (0 < bits) {
    output.bytes_[output.length_] = static_cast<std::uint8_t>(kBase32Alphabet[buffer << (5 - bits)]);
    ++output.length_;
  }
  mbedtls_platform_zeroize(&buffer, sizeof(buffer));
  output.bytes_[output.length_] = 0;
  return env->NewStringUTF(reinterpret_cast<const char*>(output.bytes_.data()));
}

FXN_NATIVE_CORE(jstring, totp, jbyteArray secret, jlong epoch_seconds) {
  if (0 > epoch_seconds) {
    throw_java_exception(env, kIllegalArgument, "TOTP requires a nonnegative Unix timestamp");
    return nullptr;
  }
  sensitive_bytes<kMaxSecretLength> key;
  if (!read_java_bytes(env, secret, key, 1)) {
    return nullptr;
  }

  auto counter = static_cast<std::uint64_t>(epoch_seconds) / kTimeStepSeconds;
  std::array<std::uint8_t, sizeof(counter)> message{};
  for (auto item = message.rbegin(); item != message.rend(); ++item) {
    *item = static_cast<std::uint8_t>(counter);
    counter >>= 8;
  }

  constexpr auto kAlgorithm = PSA_ALG_HMAC(PSA_ALG_SHA_1);
  sensitive_bytes<20> digest;
  const std::lock_guard<std::mutex> lock(mutex_crypto);
  scoped_key hmac;
  if (
    !hmac.import(PSA_KEY_TYPE_HMAC, kAlgorithm, PSA_KEY_USAGE_SIGN_MESSAGE, key.bytes_.data(), key.length_) ||
    PSA_SUCCESS != psa_mac_compute(hmac.id(), kAlgorithm, message.data(), message.size(), digest.bytes_.data(), digest.bytes_.size(), &digest.length_) ||
    digest.bytes_.size() != digest.length_
  ) {
    throw_java_exception(env, kIllegalState, "Could not generate TOTP");
    return nullptr;
  }

  const std::size_t offset = digest.bytes_.back() & 0x0f;
  const auto binary =
    (static_cast<std::uint32_t>(digest.bytes_[offset] & 0x7f) << 24) |
    (static_cast<std::uint32_t>(digest.bytes_[offset + 1]) << 16) |
    (static_cast<std::uint32_t>(digest.bytes_[offset + 2]) << 8) |
    static_cast<std::uint32_t>(digest.bytes_[offset + 3]);
  char code[7]{};
  std::snprintf(code, sizeof(code), "%06u", static_cast<unsigned>(binary % kCodeModulus));
  return env->NewStringUTF(code);
}

FXN_NATIVE_CORE(jbyteArray, encrypt, jbyteArray plaintext, jbyteArray array_key, jbyteArray array_aad) {
  sensitive_bytes<kMaxSecretLength> secret;
  sensitive_bytes<kKeyLength> key;
  sensitive_bytes<kMaxAadLength> aad;
  if (!read_java_bytes(env, plaintext, secret) || !read_java_bytes(env, array_key, key, kKeyLength) || !read_java_bytes(env, array_aad, aad)) {
    return nullptr;
  }

  // Keep the format stable as [version, 96-bit nonce, ciphertext, 128-bit tag].
  std::array<std::uint8_t, kMaxSecretLength + kEnvelopeOverhead> envelope{};
  envelope[0] = kEnvelopeVersion;
  auto* nonce = envelope.data() + 1;
  auto* ciphertext = envelope.data() + kHeaderLength;
  std::size_t length_ciphertext = 0;

  const std::lock_guard<std::mutex> lock(mutex_crypto);
  scoped_key aes;
  if (
    !aes.import(PSA_KEY_TYPE_AES, PSA_ALG_GCM, PSA_KEY_USAGE_ENCRYPT, key.bytes_.data(), key.length_) ||
    PSA_SUCCESS != psa_generate_random(nonce, kNonceLength) ||
    PSA_SUCCESS != psa_aead_encrypt(
      aes.id(), PSA_ALG_GCM, nonce, kNonceLength, aad.bytes_.data(), aad.length_, secret.bytes_.data(), secret.length_,
      ciphertext, envelope.size() - kHeaderLength, &length_ciphertext
    )
  ) {
    throw_java_exception(env, kIllegalState, "Could not encrypt account secret");
    return nullptr;
  }
  return make_java_bytes(env, envelope.data(), static_cast<jsize>(kHeaderLength + length_ciphertext));
}

FXN_NATIVE_CORE(jbyteArray, decrypt, jbyteArray sealed, jbyteArray array_key, jbyteArray array_aad) {
  sensitive_bytes<kMaxSecretLength + kEnvelopeOverhead> envelope;
  sensitive_bytes<kKeyLength> key;
  sensitive_bytes<kMaxAadLength> aad;
  if (
    !read_java_bytes(env, sealed, envelope, kEnvelopeOverhead) || !read_java_bytes(env, array_key, key, kKeyLength) ||
    !read_java_bytes(env, array_aad, aad)
  ) {
    return nullptr;
  }
  if (kEnvelopeVersion != envelope.bytes_[0]) {
    throw_java_exception(env, kSecurityError, "Unsupported encrypted secret format");
    return nullptr;
  }

  const auto* nonce = envelope.bytes_.data() + 1;
  const auto* ciphertext = envelope.bytes_.data() + kHeaderLength;
  sensitive_bytes<kMaxSecretLength> plaintext;
  const std::lock_guard<std::mutex> lock(mutex_crypto);
  scoped_key aes;
  if (!aes.import(PSA_KEY_TYPE_AES, PSA_ALG_GCM, PSA_KEY_USAGE_DECRYPT, key.bytes_.data(), key.length_)) {
    throw_java_exception(env, kIllegalState, "Could not initialize account decryption");
    return nullptr;
  }
  if (PSA_SUCCESS != psa_aead_decrypt(
    aes.id(), PSA_ALG_GCM, nonce, kNonceLength, aad.bytes_.data(), aad.length_, ciphertext, envelope.length_ - kHeaderLength,
    plaintext.bytes_.data(), plaintext.bytes_.size(), &plaintext.length_
  )) {
    throw_java_exception(env, kSecurityError, "Could not authenticate account secret");
    return nullptr;
  }
  return make_java_bytes(env, plaintext.bytes_.data(), static_cast<jsize>(plaintext.length_));
}
