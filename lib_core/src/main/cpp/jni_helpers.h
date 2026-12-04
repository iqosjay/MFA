#pragma once

#include <jni.h>

inline void throw_java_exception(JNIEnv* env, const char* type, const char* message) {
  if (env->ExceptionCheck()) {
    return;
  }
  const auto clazz = env->FindClass(type);
  if (nullptr != clazz) {
    env->ThrowNew(clazz, message);
    env->DeleteLocalRef(clazz);
  }
}

inline jbyteArray make_java_bytes(JNIEnv* env, const void* bytes, jsize length) {
  const auto array = env->NewByteArray(length);
  if (nullptr != array && 0 < length) {
    env->SetByteArrayRegion(array, 0, length, static_cast<const jbyte*>(bytes));
  }
  return env->ExceptionCheck() ? nullptr : array;
}
