package com.roy.android.mfa

import android.os.Bundle
import com.roy.android.mfa.account.QRCodeShareActivity
import com.roy.android.mfa.scanner.ScannerActivity
import com.roy.android.mfa.theme.ThemeActivity
import lib.roy.android.ktv.base.VirtualActivity
import lib.roy.android.ktv.navigation.ActivityRoutes

internal object MFARoutes : ActivityRoutes {
  private const val ACCOUNTS = "accounts"
  private const val APPEARANCE = "appearance"
  private const val SCAN = "scan"
  private const val SHARE = "share"

  override fun key(activity: VirtualActivity) = when (activity) {
    is MainActivity        -> ACCOUNTS
    is ThemeActivity       -> APPEARANCE
    is ScannerActivity     -> SCAN
    is QRCodeShareActivity -> SHARE
    else                   -> error("Unregistered MFA page")
  }

  override fun supports(key: String, args: Bundle) = when (key) {
    ACCOUNTS, APPEARANCE, SCAN -> args.isEmpty
    SHARE                      -> !args.getString(QRCodeShareActivity.ACCOUNT_ID).isNullOrBlank()
    else                       -> false
  }

  override fun restore(key: String, args: Bundle) = when (key) {
    ACCOUNTS   -> MainActivity()
    APPEARANCE -> ThemeActivity()
    SCAN       -> ScannerActivity()
    SHARE      -> QRCodeShareActivity(requireNotNull(args.getString(QRCodeShareActivity.ACCOUNT_ID)))
    else       -> error("Unknown MFA route")
  }
}
