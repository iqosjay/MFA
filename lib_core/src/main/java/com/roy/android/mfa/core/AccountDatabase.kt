package com.roy.android.mfa.core

import java.io.Closeable

class AccountDatabase(path: String) : Closeable {
  companion object {
    init {
      NativeCore.ensureLoaded()
    }
  }

  private var handle: Long

  init {
    require(path.isNotBlank() && '\u0000' !in path)
    val pathBytes = path.toByteArray(Charsets.UTF_8)
    handle = nativeOpen(pathBytes.copyOf(pathBytes.size + 1))
  }

  @Synchronized
  fun list(): List<StoredAccount> = nativeList(openHandle())

  @Synchronized
  fun insert(id: String, name: String, issuer: String, encryptedSecret: ByteArray) {
    require(id.isNotBlank() && 128 >= id.length && '\u0000' !in id)
    require(name.isNotBlank() && 256 >= name.length && '\u0000' !in name)
    require(256 >= issuer.length && '\u0000' !in issuer)
    require(encryptedSecret.size in 30..1053)
    nativeInsert(openHandle(), id, name, issuer, encryptedSecret)
  }

  @Synchronized
  fun rename(id: String, name: String): Boolean {
    require(id.isNotBlank() && 128 >= id.length && '\u0000' !in id)
    require(name.isNotBlank() && 256 >= name.length && '\u0000' !in name)
    return nativeRename(openHandle(), id, name)
  }

  @Synchronized
  fun delete(id: String): Boolean {
    require(id.isNotBlank() && 128 >= id.length && '\u0000' !in id)
    return nativeDelete(openHandle(), id)
  }

  @Synchronized
  override fun close() {
    if (0L != handle) {
      nativeClose(handle)
      handle = 0L
    }
  }

  private fun openHandle(): Long {
    check(0L != handle) { "The account database is closed" }
    return handle
  }

  private external fun nativeOpen(path: ByteArray): Long

  private external fun nativeClose(handle: Long)

  private external fun nativeList(handle: Long): List<StoredAccount>

  private external fun nativeInsert(handle: Long, id: String, name: String, issuer: String, encryptedSecret: ByteArray)

  private external fun nativeRename(handle: Long, id: String, name: String): Boolean

  private external fun nativeDelete(handle: Long, id: String): Boolean
}
