package com.roy.android.mfa

import android.animation.ValueAnimator
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.animation.doOnEnd
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.RecyclerView
import com.roy.android.mfa.R
import com.roy.android.mfa.theme.palette
import com.roy.android.mfa.common.utils.dpi
import kotlin.math.roundToInt

internal class FloatingMenu(
  private val stage: FrameLayout,
  private val body: FrameLayout,
  private val list: RecyclerView
) {
  var onManual: (() -> Unit)? = null
  var onScan: (() -> Unit)? = null

  private val context = body.context
  private val drag = FloatingButtonDrag(ViewConfiguration.get(context).scaledTouchSlop)
  private val gestures = object : RecyclerView.SimpleOnItemTouchListener() {
    private var startX = 0f
    private var startY = 0f

    override fun onInterceptTouchEvent(rv: RecyclerView, event: MotionEvent): Boolean {
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          startX = event.rawX
          startY = event.rawY
          drag.begin()
        }
        MotionEvent.ACTION_MOVE -> drag.move(event.rawX - startX, event.rawY - startY)?.let(::showButton)
        else                    -> drag.cancel()
      }
      return false
    }
  }
  private val scrim = context.palette().surface.toDrawable()
  private val layer = FrameLayout(context).apply {
    this.clipToPadding = false
    this.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    this.setOnClickListener { collapse() }
    this.isClickable = false
    this.isFocusable = false
  }
  private val controls = FloatingMenuButtons(context).apply {
    this.onToggle = { toggle(!expanded) }
  }
  private val scanner = controls.action(R.drawable.ic_fan_scan, R.string.scan_account) { onScan?.let(::choose) }.apply {
    this.id = R.id.menu_scan
  }
  private val manual = controls.action(R.drawable.ic_fan_manual, R.string.enter_account) { onManual?.let(::choose) }.apply {
    this.id = R.id.menu_manual
  }
  private val actions = ScrollView(context).apply {
    this.isVerticalScrollBarEnabled = false
    this.overScrollMode = View.OVER_SCROLL_NEVER
    this.isFocusable = false
    this.addView(LinearLayout(context).apply {
      this.orientation = LinearLayout.VERTICAL
      this.gravity = Gravity.END
      this.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
      this.setOnClickListener { collapse() }
      this.isFocusable = false
      this.addView(scanner, WRAP_CONTENT, WRAP_CONTENT)
      this.addView(manual, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { this.topMargin = 4.dpi })
    }, WRAP_CONTENT, WRAP_CONTENT)
  }

  private var animator: ValueAnimator? = null
  private var pose = FloatingMenuMotion()
  private var expanded = false
  private var buttonVisible = true
  private val buttonEasing = FastOutSlowInInterpolator()
  private val showing get() = layer.parent === stage

  init {
    val edge = Gravity.BOTTOM or Gravity.END
    val size = 56.dpi
    val margin = 16.dpi
    list.addOnItemTouchListener(gestures)
    list.updatePadding(bottom = size + 2 * margin)
    layer.run {
      addView(actions, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, edge).apply {
        this.marginEnd = margin
        this.marginStart = margin
        this.topMargin = 8.dpi
        this.bottomMargin = size + margin + 8.dpi
      })
      addView(controls.main, FrameLayout.LayoutParams(size, size, edge).apply {
        this.marginEnd = margin
        this.bottomMargin = margin
      })
    }
    body.addView(layer, MATCH_PARENT, MATCH_PARENT)
    body.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
      if (showing) {
        anchor()
      }
    }
    controls.main.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> render(pose) }
    reset()
  }

  fun release() {
    list.removeOnItemTouchListener(gestures)
    reset()
  }

  // Cover the app bar while keeping the button anchored above the navigation bar.
  private fun anchor() {
    val bounds = Rect()
    body.getDrawingRect(bounds)
    stage.offsetDescendantRectToMyCoords(body, bounds)
    val bars = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
    val top = ViewCompat.getRootWindowInsets(stage)?.getInsets(bars)?.top ?: bounds.top
    layer.setPadding(bounds.left, top, stage.width - bounds.right, stage.height - bounds.bottom)
  }

  private fun choose(action: () -> Unit) {
    if (expanded) {
      reset()
      action()
    }
  }

  private fun showButton(visible: Boolean) {
    if (showing || !layer.isVisible || buttonVisible == visible) {
      return
    }
    buttonVisible = visible
    controls.main.run {
      animate().cancel()
      visibility = View.VISIBLE
      isClickable = visible
      isFocusable = visible
      val scale = if (visible) { 1f } else { 0f }
      animate().alpha(scale).scaleX(scale).scaleY(scale)
        .setInterpolator(buttonEasing)
        .setDuration(if (visible) { 200L } else { 160L })
        .withEndAction {
          if (!buttonVisible) {
            visibility = View.INVISIBLE
          }
        }.start()
    }
  }

  private fun restoreButton() {
    buttonVisible = true
    controls.main.run {
      animate().cancel()
      visibility = View.VISIBLE
      isClickable = true
      isFocusable = true
      alpha = 1f
      scaleX = 1f
      scaleY = 1f
    }
  }

  fun collapse(): Boolean {
    if (!showing) {
      return false
    }
    if (expanded) {
      toggle(false)
    }
    return true
  }

  private fun toggle(open: Boolean) {
    stopMotion()
    restoreButton()
    expanded = open
    if (!showing) {
      list.stopScroll()
      anchor()
      body.removeView(layer)
      layer.run {
        background = scrim
        isClickable = true
      }
      stage.addView(layer, MATCH_PARENT, MATCH_PARENT)
      stage.getChildAt(0).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
      if (!layer.isInTouchMode) {
        controls.main.requestFocus()
      }
    }
    controls.main.contentDescription = context.getString(if (open) { R.string.close_menu } else { R.string.open_menu })
    actions.visibility = View.VISIBLE
    actions.importantForAccessibility = if (open) {
      View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    } else {
      View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    val start = pose
    val motion = ValueAnimator.ofFloat(0f, 1f)
    animator = motion
    motion.run {
      duration = FloatingMenuMotion.duration(open)
      interpolator = LinearInterpolator()
      addUpdateListener { render(start.towards(open, it.animatedFraction)) }
      doOnEnd {
        if (animator === motion) {
          animator = null
          if (!open) {
            reset()
          }
        }
      }
      start()
    }
  }

  private fun render(frame: FloatingMenuMotion) {
    pose = frame
    scrim.alpha = (242 * frame.scrim).roundToInt()
    controls.morph(frame.button)
    controls.reveal(scanner, frame.scan)
    controls.reveal(manual, frame.manual)
  }

  private fun stopMotion() {
    val previous = animator
    animator = null
    previous?.cancel()
  }

  private fun reset() {
    stopMotion()
    restoreButton()
    expanded = false
    render(FloatingMenuMotion())
    controls.main.contentDescription = context.getString(R.string.open_menu)
    actions.visibility = View.INVISIBLE
    actions.scrollTo(0, 0)
    if (showing) {
      stage.removeView(layer)
      layer.run {
        background = null
        isClickable = false
        setPadding(0, 0, 0, 0)
      }
      body.addView(layer, MATCH_PARENT, MATCH_PARENT)
      stage.getChildAt(0).importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
      if (!layer.isInTouchMode) {
        controls.main.requestFocus()
      }
    }
  }
}
