package com.roy.android.mfa.account

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.AttributeSet
import android.view.animation.LinearInterpolator
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

class ScoreboardTextView(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : AppCompatTextView(context, attrs, defStyleAttr) {
  constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, android.R.attr.textViewStyle)
  constructor(context: Context) : this(context, null)

  private val digitPath = Path()
  private val unchangedTextPath = Path()
  private var animator: ValueAnimator? = null
  private var flip: Flip? = null
  private var fraction = 0f

  fun flipTo(value: String, animate: Boolean) {
    val displayed = text.toString()
    if (displayed == value) {
      if (!animate) {
        cancelFlip()
      }
      return
    }

    val unfolding = flip?.takeIf { HALF > fraction }
    val outgoing = unfolding?.outgoing ?: displayed
    val start = if (null == unfolding) {
      0f
    } else {
      fraction
    }
    cancelFlip()
    text = value
    if (!animate || !isAttachedToWindow || !isShown || VISIBLE != windowVisibility ||
      (Build.VERSION_CODES.O <= Build.VERSION.SDK_INT && !ValueAnimator.areAnimatorsEnabled())
    ) {
      return
    }
    val changes = changedDigits(outgoing, value) ?: return
    flip = changes
    fraction = start
    animator = ValueAnimator.ofFloat(start, 1f).apply {
      this.duration = ((1f - start) * DURATION_MILLIS).toLong()
      this.interpolator = LinearInterpolator()
      addUpdateListener {
        fraction = it.animatedValue as Float
        invalidate()
      }
      addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
          if (animator === animation) {
            animator = null
            flip = null
            invalidate()
          }
        }
      })
    }
    animator?.start()
  }

  override fun onDraw(canvas: Canvas) {
    val change = flip
    val incoming = layout
    if (null == change || null == incoming || !isSingleLineLayout(incoming)) {
      super.onDraw(canvas)
      return
    }

    val showingOutgoing = HALF > fraction
    val drawingLayout = if (showingOutgoing) {
      outgoingLayout(incoming, change)
    } else {
      incoming
    }
    if (!isSingleLineLayout(drawingLayout)) {
      super.onDraw(canvas)
      return
    }
    val scale = abs(cos(PI * fraction)).toFloat()
    drawingLayout.paint.color = currentTextColor
    canvas.let {
      val saved = it.save()
      it.translate(compoundPaddingLeft.toFloat(), (baseline - drawingLayout.getLineBaseline(0)).toFloat())
      drawDigits(it, drawingLayout, change.digits, scale)
      it.restoreToCount(saved)
    }
  }

  override fun onVisibilityAggregated(isVisible: Boolean) {
    super.onVisibilityAggregated(isVisible)
    if (!isVisible) {
      cancelFlip()
    }
  }

  override fun onDetachedFromWindow() {
    cancelFlip()
    super.onDetachedFromWindow()
  }

  private fun cancelFlip() {
    val previous = animator
    animator = null
    flip = null
    previous?.cancel()
    if (null != previous) {
      invalidate()
    }
  }

  private fun outgoingLayout(incoming: Layout, change: Flip): Layout {
    change.outgoingLayout?.let {
      if (incoming.width == it.width) {
        return it
      }
    }
    val direction = if (Layout.DIR_RIGHT_TO_LEFT == incoming.getParagraphDirection(0)) {
      TextDirectionHeuristics.RTL
    } else {
      TextDirectionHeuristics.LTR
    }
    return StaticLayout.Builder.obtain(change.outgoing, 0, change.outgoing.length, TextPaint(paint), incoming.width)
      .setAlignment(incoming.alignment)
      .setIncludePad(includeFontPadding)
      .setTextDirection(direction)
      .build()
      .also { change.outgoingLayout = it }
  }

  private fun drawDigits(canvas: Canvas, drawingLayout: Layout, digits: IntArray, scale: Float) {
    unchangedTextPath.apply {
      rewind()
      this.fillType = Path.FillType.INVERSE_WINDING
      for (index in digits) {
        drawingLayout.getSelectionPath(index, index + 1, digitPath)
        addPath(digitPath)
      }
    }

    canvas.let {
      val base = it.save()
      it.clipPath(unchangedTextPath)
      drawingLayout.draw(it)
      it.restoreToCount(base)

      val hinge = (drawingLayout.getLineTop(0) + drawingLayout.getLineBottom(0)) / 2f
      for (index in digits) {
        drawingLayout.getSelectionPath(index, index + 1, digitPath)
        val digit = it.save()
        it.clipPath(digitPath)
        it.scale(1f, scale, 0f, hinge)
        drawingLayout.draw(it)
        it.restoreToCount(digit)
      }
    }
  }

  private fun isSingleLineLayout(layout: Layout): Boolean =
    0 < layout.width && 1 == layout.lineCount && 0 == layout.getEllipsisCount(0)

  private fun changedDigits(outgoing: String, incoming: String): Flip? {
    if (outgoing.length != incoming.length) {
      return null
    }
    val digits = mutableListOf<Int>()
    for (index in incoming.indices) {
      val from = outgoing[index]
      val to = incoming[index]
      if (from == to) {
        continue
      }
      if ((!from.isDigit() && '•' != from) || (!to.isDigit() && '•' != to)) {
        return null
      }
      digits.add(index)
    }
    return if (digits.isEmpty()) {
      null
    } else {
      Flip(outgoing, digits.toIntArray())
    }
  }

  private class Flip(val outgoing: String, val digits: IntArray) {
    var outgoingLayout: Layout? = null
  }

  private companion object {
    const val HALF = 0.5f
    const val DURATION_MILLIS = 220L
  }
}
