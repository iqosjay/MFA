cmake_minimum_required(VERSION 3.22.1)
project(mfa_core LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)

set(ENABLE_PROGRAMS OFF CACHE BOOL "Build TF-PSA-Crypto example programs" FORCE)
set(ENABLE_TESTING OFF CACHE BOOL "Build TF-PSA-Crypto test programs" FORCE)
set(TF_PSA_CRYPTO_FATAL_WARNINGS OFF CACHE BOOL "Treat TF-PSA-Crypto warnings as errors" FORCE)
set(TF_PSA_CRYPTO_USER_CONFIG_FILE "${CMAKE_CURRENT_SOURCE_DIR}/crypto_config.h" CACHE FILEPATH "MFA crypto configuration" FORCE)
add_subdirectory(third_party/tf-psa-crypto EXCLUDE_FROM_ALL)

add_library(sqlite_native STATIC third_party/sqlite/sqlite3.c)
target_include_directories(sqlite_native PUBLIC third_party/sqlite)
target_compile_definitions(sqlite_native PRIVATE
  SQLITE_DQS=0
  SQLITE_OMIT_LOAD_EXTENSION
  SQLITE_SECURE_DELETE=1
  SQLITE_THREADSAFE=1
)

add_library(mfa_core SHARED jni_account_database.cpp jni_native_core.cpp)
target_link_libraries(mfa_core PRIVATE sqlite_native tfpsacrypto)
target_link_options(mfa_core PRIVATE "LINKER:--exclude-libs,ALL")
