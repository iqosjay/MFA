package com.roy.android.mfa

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModel
import com.roy.android.mfa.theme.PaletteHost
import com.roy.android.mfa.theme.ThemeActivity
import lib.roy.android.ktv.navigation.VirtualActivityStack
import lib.roy.android.ktv.widget.ActivityLayout

class LauncherActivity : AppCompatActivity(), PaletteHost {
  private val navigation by viewModels<Navigation>()
  private lateinit var pages: ActivityLayout
  private var barsDark: Boolean? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    // A single secure window also covers intermediate frames and the recent-task snapshot.
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    super.onCreate(savedInstanceState)
    pages = ActivityLayout(this)
    setContentView(pages)
    onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
      override fun handleOnBackPressed() {
        if (pages.onBackPressed()) {
          return
        }
        isEnabled = false
        try {
          onBackPressedDispatcher.onBackPressed()
        } finally {
          isEnabled = true
        }
      }
    })
    val saved = if (MainViewModel.acceptedPrivacy(this)) { savedInstanceState?.getBundle(STACK) } else { null }
    pages.bind(this, navigation.stack, MainActivity(), MFARoutes, saved)
  }

  override fun changePalette(source: View, save: () -> Unit) {
    (pages.currentActivity as? ThemeActivity)?.changePalette(source, save)
  }

  internal fun applySystemBars(dark: Boolean) {
    if (barsDark != dark) {
      barsDark = dark
      val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
      enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    outState.putBundle(STACK, pages.saveState())
    super.onSaveInstanceState(outState)
  }

  // The stack survives host recreation, but never keeps the old window or page views.
  class Navigation : ViewModel() {
    val stack = VirtualActivityStack()

    override fun onCleared() {
      stack.close()
    }
  }

  private companion object {
    const val STACK = "mfa.pages"
  }
}
