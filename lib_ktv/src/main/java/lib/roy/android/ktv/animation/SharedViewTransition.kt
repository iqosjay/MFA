package lib.roy.android.ktv.animation

import android.animation.RectEvaluator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup

/** A composite cover includes the painted background, book initial and optional photo. */
internal class SharedViewTransition private constructor(
  private val container: ViewGroup,
  private val from: View,
  private val to: View,
  private val image: BitmapDrawable
) : SharedTransition {
  private val key = from.transitionName
  private val fromAlpha = from.alpha
  private val toAlpha = to.alpha
  private val start = bounds(from)
  private val end = bounds(to)
  private val evaluator = RectEvaluator(Rect())

  init {
    container.overlay.add(image)
    from.alpha = 0f
    to.alpha = 0f
  }

  private fun bounds(view: View): Rect {
    val origin = IntArray(2)
    val location = IntArray(2)
    container.getLocationInWindow(origin)
    view.getLocationInWindow(location)
    val x = location[0] - origin[0]
    val y = location[1] - origin[1]
    return Rect(x, y, x + view.width, y + view.height)
  }

  override fun draw(progress: Float): Boolean {
    if (key != from.transitionName || key != to.transitionName || !from.isShown || !to.isShown) {
      return false
    }
    image.let {
      it.bounds = evaluator.evaluate(progress, start, end)
      it.invalidateSelf()
    }
    return true
  }

  override fun close() {
    container.overlay.remove(image)
    from.alpha = fromAlpha
    to.alpha = toAlpha
  }

  companion object {
    fun create(container: ViewGroup, from: View, to: View): SharedTransition? {
      val view = if (from.width >= to.width) { from } else { to }
      if (600_000L < view.width.toLong() * view.height) {
        return null
      }
      val bitmap = try {
        Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
          val canvas = Canvas(it)
          if (view.clipToOutline) {
            val outline = Outline()
            view.outlineProvider?.getOutline(view, outline)
            val radius = outline.radius
            if (0f < radius) {
              val shape = Path()
              shape.addRoundRect(0f, 0f, view.width.toFloat(), view.height.toFloat(), radius, radius, Path.Direction.CW)
              canvas.clipPath(shape)
            }
          }
          view.draw(canvas)
        }
      } catch (x: Throwable) {
        if (x !is OutOfMemoryError && x !is IllegalArgumentException && x !is IllegalStateException) {
          throw x
        }
        return null
      }
      return SharedViewTransition(container, from, to, BitmapDrawable(view.resources, bitmap))
    }
  }
}
