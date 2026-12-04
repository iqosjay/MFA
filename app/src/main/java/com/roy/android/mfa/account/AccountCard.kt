package com.roy.android.mfa.account

data class AccountCard(
  val id: String,
  val accountName: String,
  val issuer: String,
  val period: Long,
  val code: String? = null,
  val failed: Boolean = false
)
