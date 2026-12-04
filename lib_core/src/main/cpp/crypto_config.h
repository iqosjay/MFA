#pragma once

// The Android Keystore handles persistent storage. PSA keys are volatile.
#undef MBEDTLS_PSA_CRYPTO_STORAGE_C
#undef MBEDTLS_PSA_ITS_FILE_C
