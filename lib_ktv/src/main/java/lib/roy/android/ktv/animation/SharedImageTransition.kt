package lib.roy.android.ktv.animation

import android.animation.RectEvaluator
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.ViewGroup
import android.widget.ImageView

/** 两个方向都借用大图的像素，避免把列表缩略图放大到全屏。 */
internal class SharedImageTransition private constructor(
  private val container: ViewGroup,
  private val from: ImageView,
  private val to: ImageView,
  drawable: Drawable
) : SharedTransition {
  private val image = ImageView(container.context)
  private val key = from.transitionName
  private val fromDrawable = from.drawable
  private val toDrawable = to.drawable
  private val fromAlpha = from.alpha
  private val toAlpha = to.alpha
  private val evaluator = RectEvaluator(Rect())
  private val start = bounds(from, drawable)
  private val end = bounds(to, drawable)

  init {
    image.let {
      it.scaleType = ImageView.ScaleType.CENTER_CROP
      it.setImageDrawable(drawable)
    }
    container.overlay.add(image)
    from.alpha = 0f
    to.alpha = 0f
  }

  private fun bounds(view: ImageView, fallback: Drawable): Rect {
    val origin = IntArray(2)
    val position = IntArray(2)
    container.getLocationInWindow(origin)
    view.getLocationInWindow(position)
    val left = position[0] - origin[0] + view.paddingLeft
    val top = position[1] - origin[1] + view.paddingTop
    val width = view.width - view.paddingLeft - view.paddingRight
    val height = view.height - view.paddingTop - view.paddingBottom
    val area = RectF(0f, 0f, width.toFloat(), height.toFloat())
    val current = view.drawable
    if (null != current && !current.bounds.isEmpty) {
      val mapped = RectF(current.bounds)
      view.imageMatrix.mapRect(mapped)
      area.intersect(mapped)
    } else if (0 < fallback.intrinsicWidth && 0 < fallback.intrinsicHeight) {
      val scale = minOf(width.toFloat() / fallback.intrinsicWidth, height.toFloat() / fallback.intrinsicHeight)
      area.inset((width - scale * fallback.intrinsicWidth) / 2f, (height - scale * fallback.intrinsicHeight) / 2f)
    }
    area.offset(left.toFloat(), top.toFloat())
    return Rect().also { area.round(it) }
  }

  override fun draw(progress: Float): Boolean {
    if (from.drawable !== fromDrawable || to.drawable !== toDrawable || key != from.transitionName || key != to.transitionName ||
      !from.isShown || !to.isShown) {
      return false
    }
    evaluator.evaluate(progress, start, end).let { image.layout(it.left, it.top, it.right, it.bottom) }
    return true
  }

  override fun close() {
    container.overlay.remove(image)
    image.setImageDrawable(null)
    from.alpha = fromAlpha
    to.alpha = toAlpha
  }

  companion object {
    fun create(container: ViewGroup, from: ImageView, to: ImageView): SharedImageTransition? {
      // 大图未及时就绪时走普通转场，不把缩略图当作大图使用。
      val large = if (to.width.toLong() * to.height > from.width.toLong() * from.height) { to } else { from }
      val drawable = large.drawable?.constantState?.newDrawable(container.resources)?.mutate() ?: return null
      return SharedImageTransition(container, from, to, drawable)
    }
  }
}
