package com.roy.android.mfa.theme

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.R as AppCompatR
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import com.roy.android.mfa.R
import com.roy.android.mfa.common.BaseActivity
import com.roy.android.mfa.databinding.ActivityThemeBinding

class ThemeActivity : BaseActivity<ThemeViewModel, ActivityThemeBinding>() {
  override val bindingLayoutId = R.layout.activity_theme
  override val modelClass = ThemeViewModel::class.java
  private lateinit var paletteAdapter: ThemePaletteAdapter
  private lateinit var initialSwatchId: String

  override fun bindViewModel(binding: ActivityThemeBinding, viewModel: ThemeViewModel) {
    binding.vm = viewModel
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    MFATheme.apply(this)
    super.onCreate(savedInstanceState)
    initialSwatchId = savedInstanceState?.getString(KEY_INITIAL_SWATCH_ID) ?: viewModel.selected.id
    updateResult()
    enableEdgeToEdge()
    updateStatusBarIcons()
    configureInsets()

    binding.themeToolbar.setNavigationOnClickListener {
      onBackPressedDispatcher.onBackPressed()
    }
    showPalette(null == savedInstanceState)
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    outState.putString(KEY_INITIAL_SWATCH_ID, initialSwatchId)
  }

  private fun configureInsets() {
    binding.let { views ->
      ViewCompat.setOnApplyWindowInsetsListener(views.root) { view, insets ->
        val unsafe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        view.updatePadding(left = unsafe.left, right = unsafe.right, bottom = unsafe.bottom)
        views.themeToolbarContainer.updatePadding(top = unsafe.top)
        insets
      }
      ViewCompat.requestApplyInsets(views.root)
    }
  }

  private fun showPalette(scrollToSelection: Boolean) {
    val entries = viewModel.palette
    val grid = GridLayoutManager(this, COLUMN_COUNT).also { layoutManager ->
      layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
        override fun getSpanSize(position: Int): Int =
          if (entries[position] is ThemePaletteEntry.Heading) {
            layoutManager.spanCount
          } else {
            1
          }
      }
    }

    paletteAdapter = ThemePaletteAdapter(viewModel.selected, ::selectColor).also {
      it.submitList(entries)
    }
    binding.themePalette.let { list ->
      list.layoutManager = grid
      list.adapter = paletteAdapter
      if (scrollToSelection) {
        grid.scrollToPositionWithOffset(viewModel.selectedHeading, 0)
      }
    }
  }

  private fun selectColor(swatch: MaterialSwatch) {
    if (isFinishing || !viewModel.select(swatch)) {
      return
    }
    MFATheme.apply(this)
    binding.let { views ->
      val primary = MaterialColors.getColor(views.root, AppCompatR.attr.colorPrimary)
      val onPrimary = MaterialColors.getColor(views.root, MaterialR.attr.colorOnPrimary)
      views.themeToolbarContainer.setBackgroundColor(primary)
      views.themeToolbar.let { toolbar ->
        toolbar.setTitleTextColor(onPrimary)
        toolbar.setSubtitleTextColor(onPrimary)
        toolbar.setNavigationIconTint(onPrimary)
      }
    }
    updateStatusBarIcons()
    paletteAdapter.updateSelection(swatch)
    updateResult()
  }

  private fun updateStatusBarIcons() {
    WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = MFATheme.usesDarkStatusIcons(this)
  }

  private fun updateResult() {
    val result = if (initialSwatchId == viewModel.selected.id) {
      RESULT_CANCELED
    } else {
      RESULT_OK
    }
    setResult(result)
  }

  private companion object {
    const val COLUMN_COUNT = 4
    const val KEY_INITIAL_SWATCH_ID = "initial_swatch_id"
  }
}
