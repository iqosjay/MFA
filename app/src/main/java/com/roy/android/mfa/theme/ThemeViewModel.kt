package com.roy.android.mfa.theme

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class ThemeViewModel(application: Application) : AndroidViewModel(application) {
  internal var selected = MFATheme.selected(application)
    private set
  internal val palette: List<ThemePaletteEntry> = buildList {
    for (family in materialFamilies) {
      add(ThemePaletteEntry.Heading(family))
      for (swatch in family.swatches) {
        add(ThemePaletteEntry.Shade(family, swatch))
      }
    }
  }
  internal val selectedHeading: Int
    get() = palette.indexOf(ThemePaletteEntry.Heading(familyOf(selected)))
  private val mutableSelectedLabel = MutableStateFlow(labelFor(application, selected))
  val selectedLabel = mutableSelectedLabel.asStateFlow()

  internal fun select(swatch: MaterialSwatch): Boolean {
    if (selected == swatch) {
      return false
    }
    val application = getApplication<Application>()
    MFATheme.save(application, swatch)
    selected = swatch
    mutableSelectedLabel.value = labelFor(application, swatch)
    return true
  }

  private fun labelFor(application: Application, swatch: MaterialSwatch): String =
    ThemePaletteEntry.Shade(familyOf(swatch), swatch).label(application)

  private fun familyOf(swatch: MaterialSwatch): MaterialFamily =
    materialFamilies.first { swatch in it.swatches }
}
