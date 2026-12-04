package com.roy.android.mfa.account

import android.content.Context
import android.text.InputFilter
import android.view.LayoutInflater
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.roy.android.mfa.R
import com.roy.android.mfa.common.awaitDismissal
import com.roy.android.mfa.databinding.DialogAccountInputBinding
import com.roy.android.mfa.scanner.OtpAccountInput
import com.roy.android.mfa.scanner.OtpAuthParser

internal class AccountInputDialog private constructor(builder: Builder) {
  private val binding = DialogAccountInputBinding.inflate(LayoutInflater.from(builder.context))         // Access fields through the form layout.
  private val rename = null != builder.currentName                                                      // Renaming only edits the account name.
  private val dialog = MaterialAlertDialogBuilder(builder.context)                                      // Validation controls when the form closes.
    .setTitle(
      if (rename) {
        R.string.account_rename
      } else {
        R.string.enter_account
      }
    )
    .setView(binding.root)
    .setNegativeButton(R.string.cancel, null)
    .setPositiveButton(
      if (rename) {
        R.string.account_next
      } else {
        R.string.account_save
      },
      null
    )
    .create()

  var accountName: String = ""
    private set
  var accountInput: OtpAccountInput? = null
    private set

  init {
    binding.let { form ->
      form.accountName.let {
        it.filters = arrayOf(InputFilter.LengthFilter(maxOf(OtpAuthParser.MAX_LABEL_LENGTH, builder.currentName.orEmpty().length)))
        it.setText(builder.currentName)
        it.setSelection(it.length())
      }
      form.issuerField.isVisible = !rename
      form.secretField.isVisible = !rename
      form.accountIssuer.filters = arrayOf(InputFilter.LengthFilter(OtpAuthParser.MAX_LABEL_LENGTH))
      form.accountSecret.let {
        it.filters = arrayOf(InputFilter.LengthFilter(OtpAuthParser.MAX_SECRET_INPUT_LENGTH))
        it.imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
      }
    }
  }

  suspend fun await(): Int = dialog.run {
    var result = RESULT_CANCELLED
    setOnShowListener {
      window?.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
      getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
        if (validate()) {
          result = RESULT_CONFIRMED
          dismiss()
        }
      }
    }
    try {
      awaitDismissal()
      result
    } finally {
      binding.let {
        it.accountSecret.text?.clear()
        it.unbind()
      }
    }
  }

  private fun validate(): Boolean = binding.run {
    val name = accountName.text.toString().trim()
    nameField.error = null
    secretField.error = null
    if (name.isEmpty()) {
      nameField.error = root.context.getString(R.string.account_name_required)
      accountName.requestFocus()
      return@run false
    }
    if (!rename) {
      val secret = OtpAuthParser.normalizeBase32(accountSecret.text.toString())
      if (null == secret) {
        secretField.error = root.context.getString(R.string.account_secret_invalid)
        accountSecret.requestFocus()
        return@run false
      }
      accountInput = OtpAccountInput(name, accountIssuer.text.toString().trim(), secret)
    }
    this@AccountInputDialog.accountName = name
    true
  }

  class Builder(internal val context: Context) {
    internal var currentName: String? = null
      private set

    fun rename(name: String) = apply { this.currentName = name }

    fun build(): AccountInputDialog = AccountInputDialog(this)
  }

  companion object {
    const val RESULT_CANCELLED = 0
    const val RESULT_CONFIRMED = 1
  }
}
