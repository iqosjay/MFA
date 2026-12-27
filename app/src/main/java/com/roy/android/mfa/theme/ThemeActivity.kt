package com.roy.android.mfa.theme

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.color.DynamicColors
import com.roy.android.mfa.R
import com.roy.android.mfa.common.BaseActivity
import com.roy.android.mfa.common.utils.dpi
import com.roy.android.mfa.databinding.ActivityThemeBinding

class ThemeActivity : BaseActivity<ThemeViewModel, ActivityThemeBinding>(), PaletteHost {
  override val bindingLayoutId = R.layout.activity_theme
  override val modelClass = ThemeViewModel::class.java
  private lateinit var reveal: ThemeReveal

  override fun bindViewModel(binding: ActivityThemeBinding, viewModel: ThemeViewModel) {
    binding.vm = viewModel
  }

  override fun onInitialize() {
    reveal = ThemeReveal(stage)
    showPalette()
  }

  private fun showPalette() {
    binding.let { views ->
      ViewCompat.setOnApplyWindowInsetsListener(views.root) { view, insets ->
        val unsafe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        view.updatePadding(left = unsafe.left, right = unsafe.right, bottom = unsafe.bottom)
        views.themeToolbarContainer.updatePadding(top = unsafe.top)
        insets
      }
      ViewCompat.requestApplyInsets(views.root)
      views.themeToolbar.setNavigationOnClickListener { onBackPressed() }
      views.themePalette.let { list ->
        list.layoutManager = LinearLayoutManager(themedContext)
        list.itemAnimator = null
        list.addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
          val inset = maxOf(16.dpi, (right - left - 560.dpi) / 2)
          if (inset != view.paddingLeft) {
            view.updatePadding(left = inset, right = inset)
          }
        }
        list.adapter = ThemePaletteAdapter(viewModel, DynamicColors.isDynamicColorAvailable())
      }
    }
  }

  override fun changePalette(source: View, save: () -> Unit) {
    if (isResumed && source.isAttachedToWindow) {
      reveal.start(source) {
        val scroll = binding.themePalette.layoutManager?.onSaveInstanceState()
        save()
        mountContent()
        showPalette()
        binding.themePalette.layoutManager?.onRestoreInstanceState(scroll)
      }
    }
  }

  override fun onDestroy() {
    reveal.cancel()
    super.onDestroy()
  }
}
