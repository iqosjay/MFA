package com.roy.android.mfa.theme

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ContextThemeWrapper
import com.google.android.material.R as Material
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.MaterialColors
import com.roy.android.mfa.R

internal interface PaletteHost {
  fun changePalette(source: View, save: () -> Unit)
}

internal enum class AppearanceMode(val value: Int, val label: Int) {
  SYSTEM(-1, R.string.theme_system),
  LIGHT(1, R.string.theme_day),
  DARK(2, R.string.theme_night)
}

internal fun Context.appearancePreferences() = getSharedPreferences("appearance", Context.MODE_PRIVATE)

internal fun Context.appearanceMode(): AppearanceMode {
  val id = appearancePreferences().getInt("night_mode", AppearanceMode.SYSTEM.value)
  return AppearanceMode.entries.firstOrNull { it.value == id } ?: AppearanceMode.SYSTEM
}

internal fun Context.themeHost(): AppCompatActivity {
  var owner = this
  while (owner is ContextWrapper && owner !is AppCompatActivity) {
    owner = owner.baseContext
  }
  return owner as AppCompatActivity
}

internal fun Context.selectMode(source: View, mode: AppearanceMode) {
  val current = appearanceMode()
  if (mode == current) {
    return
  }
  fun save() {
    appearancePreferences().edit().putInt("night_mode", mode.value).apply()
  }
  if (isDark(mode) == isDark(current)) {
    save()
  } else {
    (themeHost() as PaletteHost).changePalette(source, ::save)
  }
}

private fun Context.isDark(mode: AppearanceMode) = when (mode) {
  AppearanceMode.SYSTEM -> Configuration.UI_MODE_NIGHT_YES == (applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
  AppearanceMode.LIGHT  -> false
  AppearanceMode.DARK   -> true
}

internal val logoViolet = 0xFF4014B8.toInt()
internal val appearanceSeeds = listOf(
  logoViolet,
  0xFF0061A4.toInt(),
  0xFF006B5F.toInt(),
  0xFFA33964.toInt(),
  0xFF8B5000.toInt()
)

private val schemeOverlays = listOf(
  0,
  R.style.RippleOcean,
  R.style.RippleTeal,
  R.style.RippleRose,
  R.style.RippleAmber
)

internal const val WALLPAPER_COLORS = "wallpaper_colors"

internal fun Context.appearanceSeed(): Int {
  val stored = appearancePreferences().getInt("md3_seed", logoViolet)
  return stored.takeIf { it in appearanceSeeds } ?: logoViolet
}

internal fun Context.paletteForSeed(seed: Int): MFAPalette = MFATheme(themeHost(), seed).colors

private fun Context.useWallpaper() = DynamicColors.isDynamicColorAvailable() && appearancePreferences().getBoolean(WALLPAPER_COLORS, false)

// Resolve the mode before reading any resources. The mounted view tree owns one immutable palette.
internal class MFATheme(base: Context, preview: Int? = null) : ContextThemeWrapper(base, R.style.Theme_MFA) {
  val colors: MFAPalette
  private val seed = preview ?: base.appearanceSeed()

  fun matchesPreferences(): Boolean =
    seed == appearanceSeed() && colors.wallpaper == useWallpaper() && colors.dark == isDark(appearanceMode())

  init {
    val dark = base.isDark(base.appearanceMode())
    applyOverrideConfiguration(Configuration().apply {
      this.uiMode = if (dark) { Configuration.UI_MODE_NIGHT_YES } else { Configuration.UI_MODE_NIGHT_NO }
    })
    val wallpaper = null == preview && base.useWallpaper()
    if (wallpaper) {
      theme.applyStyle(Material.style.ThemeOverlay_Material3_DynamicColors_DayNight, true)
    } else {
      val overlay = schemeOverlays.getOrNull(appearanceSeeds.indexOf(seed)) ?: 0
      if (0 != overlay) {
        theme.applyStyle(overlay, true)
      }
    }
    colors = MFAPalette(this, dark, wallpaper)
  }
}

internal fun Context.palette(): MFAPalette {
  var owner = this
  while (owner is ContextWrapper) {
    if (owner is MFATheme) {
      return owner.colors
    }
    owner = owner.baseContext
  }
  return MFATheme(this).colors
}

internal class MFAPalette(context: Context, val dark: Boolean, val wallpaper: Boolean) {
  val brand = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, context.getColor(R.color.primary))
  val onBrand = MaterialColors.getColor(context, Material.attr.colorOnPrimary, context.getColor(R.color.on_primary))
  val primary = brand
  val primaryContainer = MaterialColors.getColor(context, Material.attr.colorPrimaryContainer, context.getColor(R.color.primary_container))
  val onPrimaryContainer = MaterialColors.getColor(context, Material.attr.colorOnPrimaryContainer, context.getColor(R.color.on_primary_container))
  val secondaryContainer = MaterialColors.getColor(context, Material.attr.colorSecondaryContainer, context.getColor(R.color.secondary_container))
  val tertiaryContainer = MaterialColors.getColor(context, Material.attr.colorTertiaryContainer, context.getColor(R.color.tertiary_container))
  val surface = MaterialColors.getColor(context, Material.attr.colorSurface, context.getColor(R.color.surface))
  val containerLowest = MaterialColors.getColor(context, Material.attr.colorSurfaceContainerLowest, context.getColor(R.color.surface_container_lowest))
  val containerLow = MaterialColors.getColor(context, Material.attr.colorSurfaceContainerLow, context.getColor(R.color.surface_container_low))
  val text = MaterialColors.getColor(context, Material.attr.colorOnSurface, context.getColor(R.color.ink))
}
