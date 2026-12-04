package com.roy.android.mfa.theme

import android.content.Context
import android.graphics.Color
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import com.roy.android.mfa.common.utils.PrefsHelper

object MFATheme {
  private const val PREFERENCES = "mfa_theme"
  private const val PALETTE = "palette"
  private const val DEFAULT_PALETTE = "indigo_500"

  private val swatches = materialFamilies.flatMap { it.swatches }.associateBy { it.id }
  private val defaultSwatch = swatches.getValue(DEFAULT_PALETTE)

  fun apply(activity: AppCompatActivity) {
    activity.setTheme(selected(activity).styleResource)
  }

  fun usesDarkStatusIcons(context: Context): Boolean =
    Color.BLACK == MaterialColors.getColor(context, MaterialR.attr.colorOnPrimary, Color.WHITE)

  internal fun selected(context: Context): MaterialSwatch {
    val id = preferences(context).getString(PALETTE, DEFAULT_PALETTE) ?: DEFAULT_PALETTE
    return swatches[id] ?: defaultSwatch
  }

  internal fun save(context: Context, swatch: MaterialSwatch) {
    preferences(context).put(PALETTE, swatch.id)
  }

  private fun preferences(context: Context): PrefsHelper = PrefsHelper.get(context, PREFERENCES)
}
