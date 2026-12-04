#include <array>
#include <memory>

#include <jni.h>
#include <sqlite3.h>

#include "jni_helpers.h"

#define FXN_ACCOUNT_DATABASE(RETURN_TYPE, FXN_NAME, ...)   \
  extern "C" JNIEXPORT RETURN_TYPE JNICALL                 \
  Java_com_roy_android_mfa_core_AccountDatabase_##FXN_NAME \
  (JNIEnv* env, jobject, __VA_ARGS__)

namespace {

constexpr char kDatabaseError[] = "java/io/IOException";
constexpr char kCreateAccounts[] =
  "CREATE TABLE IF NOT EXISTS accounts ("
  "id TEXT PRIMARY KEY NOT NULL, "
  "name TEXT NOT NULL, "
  "issuer TEXT NOT NULL, "
  "encrypted_secret BLOB NOT NULL)";
constexpr char kSelectAccounts[] = "SELECT id, name, issuer, encrypted_secret FROM accounts ORDER BY rowid";
constexpr char kInsertAccount[] = "INSERT INTO accounts (id, name, issuer, encrypted_secret) VALUES (?, ?, ?, ?)";
constexpr char kRenameAccount[] = "UPDATE accounts SET name = ? WHERE id = ?";
constexpr char kDeleteAccount[] = "DELETE FROM accounts WHERE id = ?";
constexpr jsize kMaxPathLength = 4096;
constexpr jsize kMinSecretBlobLength = 30;
constexpr jsize kMaxSecretBlobLength = 1053;
constexpr int kBusyTimeoutMilliseconds = 5000;
constexpr int kMaxRowLength = 64 * 1024;

using connection = std::unique_ptr<sqlite3, decltype(&sqlite3_close)>;
using statement = std::unique_ptr<sqlite3_stmt, decltype(&sqlite3_finalize)>;

void throw_database_error(JNIEnv* env, int status) {
  throw_java_exception(env, kDatabaseError, sqlite3_errstr(status));
}

statement prepare(JNIEnv* env, sqlite3* db, const char* sql) {
  sqlite3_stmt* statement_raw = nullptr;
  const auto status = sqlite3_prepare_v2(db, sql, -1, &statement_raw, nullptr);
  if (SQLITE_OK != status) {
    throw_database_error(env, status);
  }
  return statement(statement_raw, &sqlite3_finalize);
}

bool bind_text(JNIEnv* env, sqlite3_stmt* stmt, int parameter, jstring value) {
  const auto length = env->GetStringLength(value);
  const auto chars = env->GetStringChars(value, nullptr);
  if (nullptr == chars) {
    return false;
  }
  const auto status = sqlite3_bind_text16(stmt, parameter, chars, length * static_cast<int>(sizeof(jchar)), SQLITE_TRANSIENT);
  env->ReleaseStringChars(value, chars);
  if (SQLITE_OK != status) {
    throw_database_error(env, status);
    return false;
  }
  return true;
}

bool bind_encrypted_secret(JNIEnv* env, sqlite3_stmt* stmt, int parameter, jbyteArray value) {
  const auto length = env->GetArrayLength(value);
  if (kMinSecretBlobLength > length || kMaxSecretBlobLength < length) {
    throw_java_exception(env, "java/lang/IllegalArgumentException", "Invalid encrypted secret length");
    return false;
  }
  std::array<jbyte, kMaxSecretBlobLength> bytes{};
  env->GetByteArrayRegion(value, 0, length, bytes.data());
  if (env->ExceptionCheck()) {
    return false;
  }
  const auto status = sqlite3_bind_blob(stmt, parameter, bytes.data(), length, SQLITE_TRANSIENT);
  if (SQLITE_OK != status) {
    throw_database_error(env, status);
    return false;
  }
  return true;
}

bool execute_change(JNIEnv* env, sqlite3_stmt* stmt) {
  const auto status = sqlite3_step(stmt);
  if (SQLITE_DONE != status) {
    throw_database_error(env, status);
    return false;
  }
  return 0 != sqlite3_changes(sqlite3_db_handle(stmt));
}

jstring read_text(JNIEnv* env, sqlite3_stmt* stmt, int column) {
  const auto chars = static_cast<const jchar*>(sqlite3_column_text16(stmt, column));
  if (nullptr == chars) {
    throw_java_exception(env, kDatabaseError, "Could not read account text");
    return nullptr;
  }
  const auto length = sqlite3_column_bytes16(stmt, column) / static_cast<int>(sizeof(jchar));
  return env->NewString(chars, length);
}

jobject read_account(JNIEnv* env, sqlite3_stmt* stmt, jclass class_account, jmethodID method_account_constructor) {
  const auto id = read_text(env, stmt, 0);
  if (nullptr == id) {
    return nullptr;
  }
  const auto name = read_text(env, stmt, 1);
  if (nullptr == name) {
    return nullptr;
  }
  const auto issuer = read_text(env, stmt, 2);
  if (nullptr == issuer) {
    return nullptr;
  }

  const auto type_encrypted = sqlite3_column_type(stmt, 3);
  const auto blob = SQLITE_BLOB == type_encrypted ? sqlite3_column_blob(stmt, 3) : nullptr;
  const auto length = nullptr != blob ? sqlite3_column_bytes(stmt, 3) : 0;
  // Preserve accounts with damaged secrets so they can still be displayed and removed.
  const bool is_valid_length = kMinSecretBlobLength <= length && kMaxSecretBlobLength >= length;
  const auto encrypted = make_java_bytes(env, blob, is_valid_length ? length : 0);
  if (nullptr == encrypted) {
    return nullptr;
  }
  return env->NewObject(class_account, method_account_constructor, id, name, issuer, encrypted);
}

} // namespace

FXN_ACCOUNT_DATABASE(jlong, nativeOpen, jbyteArray path) {
  const auto length = env->GetArrayLength(path);
  if (2 > length || kMaxPathLength < length) {
    throw_java_exception(env, "java/lang/IllegalArgumentException", "Invalid database path length");
    return 0;
  }
  std::array<char, kMaxPathLength> filename{};
  env->GetByteArrayRegion(path, 0, length, reinterpret_cast<jbyte*>(filename.data()));
  if (env->ExceptionCheck()) {
    return 0;
  }
  filename[length - 1] = '\0';

  sqlite3* database_raw = nullptr;
  const auto status = sqlite3_open_v2(filename.data(), &database_raw, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE, nullptr);
  connection database_initial(database_raw, &sqlite3_close);
  if (SQLITE_OK != status) {
    throw_database_error(env, status);
    return 0;
  }

  const auto status_busy = sqlite3_busy_timeout(database_raw, kBusyTimeoutMilliseconds);
  if (SQLITE_OK != status_busy) {
    throw_database_error(env, status_busy);
    return 0;
  }
  sqlite3_limit(database_raw, SQLITE_LIMIT_LENGTH, kMaxRowLength);
  sqlite3_db_config(database_raw, SQLITE_DBCONFIG_DEFENSIVE, 1, static_cast<int*>(nullptr));
  sqlite3_db_config(database_raw, SQLITE_DBCONFIG_TRUSTED_SCHEMA, 0, static_cast<int*>(nullptr));
  const auto status_schema = sqlite3_exec(database_raw, kCreateAccounts, nullptr, nullptr, nullptr);
  if (SQLITE_OK != status_schema) {
    throw_database_error(env, status_schema);
    return 0;
  }
  return reinterpret_cast<jlong>(database_initial.release());
}

FXN_ACCOUNT_DATABASE(void, nativeClose, jlong handle) {
  const auto db = reinterpret_cast<sqlite3*>(handle);
  const auto status = sqlite3_close(db);
  if (SQLITE_OK != status) {
    throw_database_error(env, status);
  }
}

FXN_ACCOUNT_DATABASE(jobject, nativeList, jlong handle) {
  const auto db = reinterpret_cast<sqlite3*>(handle);
  const auto stmt = prepare(env, db, kSelectAccounts);
  if (!stmt) {
    return nullptr;
  }

  const auto class_list = env->FindClass("java/util/ArrayList");
  if (nullptr == class_list) {
    return nullptr;
  }
  const auto method_list_constructor = env->GetMethodID(class_list, "<init>", "()V");
  if (nullptr == method_list_constructor) {
    return nullptr;
  }
  const auto method_list_add = env->GetMethodID(class_list, "add", "(Ljava/lang/Object;)Z");
  if (nullptr == method_list_add) {
    return nullptr;
  }
  const auto class_account = env->FindClass("com/roy/android/mfa/core/StoredAccount");
  if (nullptr == class_account) {
    return nullptr;
  }
  const auto method_account_constructor = env->GetMethodID(class_account, "<init>", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;[B)V");
  if (nullptr == method_account_constructor) {
    return nullptr;
  }
  const auto rows = env->NewObject(class_list, method_list_constructor);
  if (nullptr == rows) {
    return nullptr;
  }

  auto status = sqlite3_step(stmt.get());
  for (; SQLITE_ROW == status; status = sqlite3_step(stmt.get())) {
    if (0 != env->PushLocalFrame(5)) {
      return nullptr;
    }
    const auto account = read_account(env, stmt.get(), class_account, method_account_constructor);
    const bool has_account = nullptr != account;
    if (has_account) {
      env->CallBooleanMethod(rows, method_list_add, account);
    }
    env->PopLocalFrame(nullptr);
    if (!has_account || env->ExceptionCheck()) {
      return nullptr;
    }
  }

  if (SQLITE_DONE != status) {
    throw_database_error(env, status);
    return nullptr;
  }
  return rows;
}

FXN_ACCOUNT_DATABASE(void, nativeInsert, jlong handle, jstring id, jstring name, jstring issuer, jbyteArray encrypted) {
  const auto db = reinterpret_cast<sqlite3*>(handle);
  const auto stmt = prepare(env, db, kInsertAccount);
  if (
    !stmt || !bind_text(env, stmt.get(), 1, id) || !bind_text(env, stmt.get(), 2, name) ||
    !bind_text(env, stmt.get(), 3, issuer) || !bind_encrypted_secret(env, stmt.get(), 4, encrypted)
  ) {
    return;
  }
  execute_change(env, stmt.get());
}

FXN_ACCOUNT_DATABASE(jboolean, nativeRename, jlong handle, jstring id, jstring name) {
  const auto db = reinterpret_cast<sqlite3*>(handle);
  const auto stmt = prepare(env, db, kRenameAccount);
  return stmt && bind_text(env, stmt.get(), 1, name) && bind_text(env, stmt.get(), 2, id) && execute_change(env, stmt.get());
}

FXN_ACCOUNT_DATABASE(jboolean, nativeDelete, jlong handle, jstring id) {
  const auto db = reinterpret_cast<sqlite3*>(handle);
  const auto stmt = prepare(env, db, kDeleteAccount);
  return stmt && bind_text(env, stmt.get(), 1, id) && execute_change(env, stmt.get());
}
