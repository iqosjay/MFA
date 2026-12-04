package com.roy.android.mfa.core

class StoredAccount(
  val id: String,
  val name: String,
  val issuer: String,
  val encryptedSecret: ByteArray
)
