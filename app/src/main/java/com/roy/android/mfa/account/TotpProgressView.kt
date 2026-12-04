package com.roy.android.mfa.account

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.google.android.material.R as MaterialR
import com.google.android.material.color.MaterialColors
import com.roy.android.mfa.MainViewModel

class TotpProgressView(
  context: Context,
  attrs: AttributeSet?,
  defStyleAttr: Int,
  defStyleRes: Int
) : View(context, attrs, defStyleAttr, defStyleRes) {
  constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : this(context, attrs, defStyleAttr, 0)
  constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, 0)
  constructor(context: Context) : this(context, null)

  private val indicatorColor = MaterialColors.getColor(this, MaterialR.attr.colorSecondary)
  private val trackColor = context.obtainStyledAttributes(intArrayOf(android.R.attr.disabledAlpha)).let {
    try {
      val alpha = (Color.alpha(indicatorColor) * it.getFloat(0, 0.2f)).toInt().coerceIn(0, 255)
      ColorUtils.setAlphaComponent(indicatorColor, alpha)
    } finally {
      it.recycle()
    }
  }
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
  private var visibleToUser = false
  private val refresh = object : Runnable {
    override fun run() {
      if (visibleToUser && isAttachedToWindow) {
        postInvalidateOnAnimation()
        postDelayed(this, REFRESH_INTERVAL_MILLIS)
      }
    }
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val left = paddingLeft.toFloat()
    val top = paddingTop.toFloat()
    val right = (width - paddingRight).toFloat()
    val bottom = (height - paddingBottom).toFloat()
    if (left >= right || top >= bottom) {
      return
    }
    val elapsedMillis = System.currentTimeMillis().coerceAtLeast(0L) % PERIOD_MILLIS
    val remainingFraction = (PERIOD_MILLIS - elapsedMillis).toFloat() / PERIOD_MILLIS
    val fillWidth = (right - left) * remainingFraction

    paint.let {
      it.color = trackColor
      canvas.drawRect(left, top, right, bottom, it)
      it.color = indicatorColor
      if (LAYOUT_DIRECTION_RTL == layoutDirection) {
        canvas.drawRect(right - fillWidth, top, right, bottom, it)
      } else {
        canvas.drawRect(left, top, left + fillWidth, bottom, it)
      }
    }
  }

  override fun onVisibilityAggregated(isVisible: Boolean) {
    super.onVisibilityAggregated(isVisible)
    visibleToUser = isVisible
    removeCallbacks(refresh)
    if (isVisible && isAttachedToWindow) {
      invalidate()
      postDelayed(refresh, REFRESH_INTERVAL_MILLIS)
    }
  }

  override fun onDetachedFromWindow() {
    visibleToUser = false
    removeCallbacks(refresh)
    super.onDetachedFromWindow()
  }

  private companion object {
    const val PERIOD_MILLIS = MainViewModel.TOTP_PERIOD_SECONDS * 1000L
    const val REFRESH_INTERVAL_MILLIS = 10L
  }
}
