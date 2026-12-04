package com.roy.android.mfa

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.LifecycleOwner
import com.roy.android.mfa.databinding.ActivityMainBinding

internal class FloatingMenu(private val binding: ActivityMainBinding, owner: LifecycleOwner, back: OnBackPressedDispatcher) {
  private val buttons = binding.run { listOf(menuScan, menuManual) }
  private val interpolator = FastOutSlowInInterpolator()
  private val closeOnBack = object : OnBackPressedCallback(false) {
    override fun handleOnBackPressed() = collapse()
  }
  private val layoutListener = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
    if (expanded && (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)) {
      stopTransition()
      applyPositions(true)
      binding.let { views ->
        views.menuFab.rotation = EXPANDED_ROTATION
        views.menuScrim.alpha = 1f
      }
    }
  }
  private var expanded = false
  private var transition: AnimatorSet? = null

  init {
    back.addCallback(owner, closeOnBack)
    binding.let { views ->
      views.content.addOnLayoutChangeListener(layoutListener)
      views.menuFab.setOnClickListener { setExpanded(!expanded) }
      views.menuScrim.setOnClickListener { collapse() }
    }
  }

  fun action(button: View, execute: () -> Unit) {
    button.accessibilityDelegate = object : View.AccessibilityDelegate() {
      override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = Button::class.java.name
      }
    }
    button.setOnClickListener {
      if (expanded && button.isEnabled) {
        collapse()
        execute()
      }
    }
  }

  fun collapse() = setExpanded(false)

  fun release() {
    binding.content.removeOnLayoutChangeListener(layoutListener)
    stopTransition()
  }

  private fun stopTransition() {
    val previous = transition
    transition = null
    previous?.cancel()
  }

  private fun setExpanded(open: Boolean) {
    if (expanded == open) {
      return
    }
    expanded = open
    closeOnBack.isEnabled = open
    stopTransition()
    val menuDescription = if (open) {
      R.string.close_menu
    } else {
      R.string.open_menu
    }
    binding.let { views ->
      views.menuFab.contentDescription = views.root.context.getString(menuDescription)
      views.menuActions.apply {
        if (open && View.VISIBLE != this.visibility) {
          applyPositions(false)
          views.menuScrim.apply {
            this.alpha = 0f
            this.visibility = View.VISIBLE
          }
          this.visibility = View.VISIBLE
          views.accountContent.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        this.importantForAccessibility = if (open) {
          View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        } else {
          View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
      }
    }
    val rotation = if (open) { EXPANDED_ROTATION } else { 0f }
    val alpha = if (open) { 1f } else { 0f }
    val animations = binding.let { views ->
      mutableListOf<Animator>(
        ObjectAnimator.ofFloat(views.menuFab, View.ROTATION, rotation),
        ObjectAnimator.ofFloat(views.menuScrim, View.ALPHA, alpha)
      )
    }
    for (button in buttons) {
      val translationY = if (open) { 0f } else { collapsedTranslationY(button) }
      val scales = if (open) {
        floatArrayOf(button.scaleX, EXPANDED_SCALE_PEAK, 1f)
      } else {
        floatArrayOf(COLLAPSED_SCALE)
      }
      animations += ObjectAnimator.ofPropertyValuesHolder(
        button,
        PropertyValuesHolder.ofFloat(View.TRANSLATION_Y, translationY),
        PropertyValuesHolder.ofFloat(View.ALPHA, alpha),
        PropertyValuesHolder.ofFloat(View.SCALE_X, *scales),
        PropertyValuesHolder.ofFloat(View.SCALE_Y, *scales)
      )
    }
    transition = AnimatorSet().apply {
      playTogether(animations)
      this.duration = 240L
      this.interpolator = this@FloatingMenu.interpolator
      addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
          if (animation === transition) {
            transition = null
            if (!open) {
              binding.let {
                it.menuActions.visibility = View.INVISIBLE
                it.menuScrim.visibility = View.GONE
                it.accountContent.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
              }
            }
          }
        }
      })
    }
    transition?.start()
  }

  private fun collapsedTranslationY(button: View): Float = binding.run {
    menuFab.top + menuFab.height / 2f - menuActions.top - button.top - button.height / 2f
  }

  private fun applyPositions(open: Boolean) = binding.run {
    val alpha = if (open) { 1f } else { 0f }
    val scale = if (open) { 1f } else { COLLAPSED_SCALE }
    val fabCenterX = menuFab.left + menuFab.width / 2f
    for (button in buttons) {
      button.apply {
        this.translationX = fabCenterX - menuActions.left - this.left - this.width / 2f
        this.translationY = if (open) { 0f } else { collapsedTranslationY(this) }
        this.alpha = alpha
        this.scaleX = scale
        this.scaleY = scale
      }
    }
  }

  private companion object {
    const val COLLAPSED_SCALE = 0f
    const val EXPANDED_SCALE_PEAK = 1.2f
    const val EXPANDED_ROTATION = 135f
  }
}
