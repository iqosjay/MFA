package lib.roy.android.ktv.animation

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.doOnPreDraw
import lib.roy.android.ktv.base.VirtualActivity
import lib.roy.android.ktv.navigation.PageTransitionListener

internal class TransitionController(private val container: FrameLayout) {
  private var running: Transition? = null

  fun play(
    outgoing: VirtualActivity,
    incoming: VirtualActivity,
    forward: Boolean,
    sharedKey: String?,
    vertical: Boolean,
    listener: PageTransitionListener?,
    onFinished: () -> Unit
  ) {
    finish()
    if (!container.isAttachedToWindow || (Build.VERSION_CODES.O <= Build.VERSION.SDK_INT && !ValueAnimator.areAnimatorsEnabled())) {
      onFinished()
      return
    }
    val transition = Transition(outgoing.root, incoming, forward, sharedKey, vertical, listener, onFinished)
    running = transition
    listener?.onPrepare(outgoing, incoming, forward, vertical)
    if (running === transition) {
      transition.prepare()
    }
  }

  fun finish() {
    running?.complete()
  }

  private inner class Transition(
    val from: View,
    val incoming: VirtualActivity,
    val forward: Boolean,
    val key: String?,
    val vertical: Boolean,
    val listener: PageTransitionListener?,
    val onFinished: () -> Unit
  ) : AnimatorListenerAdapter(), View.OnAttachStateChangeListener {
    private val to = incoming.root
    private val front = if (forward) { to } else { from }
    private val originalAlpha = front.alpha
    private val originalX = front.translationX
    private val originalY = front.translationY
    private val animator = ValueAnimator.ofFloat(0f, 1f)
    private var pending: OneShotPreDrawListener? = null
    private var shared: SharedTransition? = null
    private val resumeEnter = Runnable { startOnPreDraw() }

    fun prepare() {
      container.addOnAttachStateChangeListener(this)
      if (forward && incoming.enterTransitionPostponed) {
        // 保持旧页可见，大图加载回调可能早于 ImageView 设置 Drawable 和缩放矩阵。
        front.alpha = 0f
        incoming.onEnterReady = {
          container.let {
            it.removeCallbacks(resumeEnter)
            it.postOnAnimation(resumeEnter)
          }
        }
        container.postDelayed(resumeEnter, MAX_ENTER_WAIT_MS)
        return
      }
      startOnPreDraw()
    }

    private fun startOnPreDraw() {
      if (running !== this) {
        return
      }
      incoming.onEnterReady = null
      pending = container.doOnPreDraw {
        pending = null
        if (running !== this || !from.isAttachedToWindow || !to.isAttachedToWindow || 0 >= container.width) {
          complete()
          return@doOnPreDraw
        }
        front.alpha = originalAlpha
        // 等待超时仍未就绪时走普通进场，避免用占位图或临时缩放矩阵确定动画终点。
        if (!key.isNullOrBlank() && (!forward || !incoming.enterTransitionPostponed)) {
          shared = SharedElementTransition.create(container, from, to, key)
        }
        val slide = null == shared
        val distance = when {
          !slide   -> 0f
          vertical -> container.height.toFloat()
          else     -> container.width.toFloat()
        }
        animator.let { animation ->
          animation.duration = if (slide && !vertical) { 220L } else { 300L }
          animation.addListener(this)
          animation.addUpdateListener { draw(it.animatedFraction, distance) }
          draw(0f, distance)
          if (running === this) {
            animation.start()
          }
        }
      }
      container.invalidate()
    }

    private fun draw(progress: Float, distance: Float) {
      // 保持下层页面不透明，避免中间帧透出窗口背景。
      val opacity = if (forward) { progress } else { 1f - progress }
      if (vertical) {
        front.translationY = originalY + (1f - opacity) * distance
      } else {
        front.let {
          it.alpha = originalAlpha * opacity
          it.translationX = originalX + (1f - opacity) * distance
        }
      }
      shared?.let { element ->
        if (!element.draw(progress)) {
          element.close()
          shared = null
        }
      }
      listener?.onProgress(progress)
    }

    fun complete() {
      if (running !== this) {
        return
      }
      running = null
      incoming.onEnterReady = null
      container.let {
        it.removeCallbacks(resumeEnter)
        it.removeOnAttachStateChangeListener(this)
      }
      pending?.removeListener()
      pending = null
      animator.let {
        it.removeAllListeners()
        it.removeAllUpdateListeners()
        if (it.isStarted) {
          it.cancel()
        }
      }
      shared?.close()
      shared = null
      front.let {
        it.alpha = originalAlpha
        it.translationX = originalX
        it.translationY = originalY
      }
      onFinished()
    }

    override fun onAnimationEnd(animation: Animator) {
      complete()
    }

    override fun onViewAttachedToWindow(view: View) {}

    override fun onViewDetachedFromWindow(view: View) {
      complete()
    }
  }

  private companion object {
    const val MAX_ENTER_WAIT_MS = 350L
  }
}
