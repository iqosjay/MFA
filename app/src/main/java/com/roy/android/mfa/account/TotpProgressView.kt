package com.roy.android.mfa.account

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.appcompat.R as AppCompatR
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

  private val indicatorColor = MaterialColors.getColor(this, AppCompatR.attr.colorPrimary)
  private val trackColor = MaterialColors.getColor(this, MaterialR.attr.colorSurfaceContainerHighest)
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

    val radius = (bottom - top) / 2f
    paint.let {
      it.color = trackColor
      canvas.drawRoundRect(left, top, right, bottom, radius, radius, it)
      it.color = indicatorColor
      if (LAYOUT_DIRECTION_RTL == layoutDirection) {
        canvas.drawRoundRect(right - fillWidth, top, right, bottom, radius, radius, it)
      } else {
        canvas.drawRoundRect(left, top, left + fillWidth, bottom, radius, radius, it)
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
