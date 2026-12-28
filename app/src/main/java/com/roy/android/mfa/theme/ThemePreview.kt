package com.roy.android.mfa.theme

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.core.view.doOnLayout
import com.roy.android.mfa.FloatingMenuButtons
import com.roy.android.mfa.R
import com.roy.android.mfa.account.AccountCard
import com.roy.android.mfa.common.utils.dpf
import com.roy.android.mfa.common.utils.dpi
import com.roy.android.mfa.databinding.RowAccountBinding

internal class ThemePreview(context: Context, attrs: AttributeSet?, style: Int, res: Int) : LinearLayout(context, attrs, style, res) {
  constructor(context: Context, attrs: AttributeSet?, style: Int) : this(context, attrs, style, 0)
  constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, 0)
  constructor(context: Context) : this(context, null)

  init {
    val palette = context.palette()
    orientation = VERTICAL
    clipToPadding = false
    setPadding(0, 12.dpi, 0, 16.dpi)
    background = GradientDrawable().apply {
      this.setColor(palette.surface)
      this.cornerRadius = 24.dpf
      this.setStroke(1.dpi, palette.outlineVariant)
    }
    addSampleCard()
    addSampleButton()
  }

  private fun addSampleCard() {
    RowAccountBinding.inflate(LayoutInflater.from(context), this, false).let { row ->
      row.account = AccountCard(
        id = "",
        accountName = context.getString(R.string.theme_sample_account),
        issuer = context.getString(R.string.app_name),
        period = 0L
      )
      row.executePendingBindings()
      row.accountCode.setText(R.string.theme_sample_code)
      // A static sample has no expiry time and should never start the progress timer.
      row.refreshLabel.visibility = GONE
      row.refreshProgress.visibility = GONE
      row.manageButton.let {
        it.isClickable = false
        it.isFocusable = false
      }
      row.root.let {
        it.isClickable = false
        it.isFocusable = false
        it.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(it)
      }
    }
  }

  private fun addSampleButton() {
    val buttons = FloatingMenuButtons(context)
    buttons.main.let {
      it.id = NO_ID
      it.setOnClickListener(null)
      it.isClickable = false
      it.isFocusable = false
      it.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
      it.doOnLayout { buttons.morph(0f) }
    }
    addView(buttons.main, LayoutParams(56.dpi, 56.dpi).apply {
      this.gravity = Gravity.END
      this.marginEnd = 16.dpi
      this.topMargin = 8.dpi
    })
  }
}
