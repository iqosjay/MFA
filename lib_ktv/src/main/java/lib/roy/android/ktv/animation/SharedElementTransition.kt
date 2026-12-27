package lib.roy.android.ktv.animation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import kotlin.math.roundToInt

internal interface SharedTransition {
  fun draw(progress: Float): Boolean
  fun close()
}

/** 文本只移动字形，单元格和详情输入框的背景随各自页面淡入淡出。 */
internal class SharedElementTransition private constructor(
  private val container: ViewGroup,
  private val start: Label,
  private val end: Label
) : SharedTransition {
  init {
    container.overlay.let {
      it.add(start.image)
      it.add(end.image)
    }
    start.view.alpha = 0f
    end.view.alpha = 0f
  }

  override fun draw(progress: Float): Boolean {
    if (!start.isCurrent() || !end.isCurrent()) {
      return false
    }
    val x = start.x + (end.x - start.x) * progress
    val y = start.y + (end.y - start.y) * progress
    val size = start.textSize + (end.textSize - start.textSize) * progress
    // 行宽不同可能产生换行或省略号，在移动中段切换排版，避免拉伸字形。
    val blend = ((progress - 0.4f) * 5f).coerceIn(0f, 1f)
    start.move(x, y, size, 1f - blend)
    end.move(x, y, size, blend)
    return true
  }

  override fun close() {
    container.overlay.let {
      it.remove(start.image)
      it.remove(end.image)
    }
    start.view.alpha = start.alpha
    end.view.alpha = end.alpha
  }

  private class Label(val view: TextView, origin: IntArray) {
    private val key = view.transitionName
    private val text = view.text.toString()
    private val width = view.width
    private val height = view.height
    private val anchorX: Float
    private val anchorY: Float
    val alpha = view.alpha
    val textSize = view.textSize
    val image: BitmapDrawable
    val x: Float
    val y: Float

    init {
      val layout = requireNotNull(view.layout)
      val left = view.compoundPaddingLeft - view.scrollX
      val top = view.baseline - layout.getLineBaseline(0) - view.scrollY
      val lines = 0 until layout.lineCount
      anchorX = left + (lines.minOf(layout::getLineLeft) + lines.maxOf(layout::getLineRight)) / 2f
      anchorY = top + layout.height / 2f
      val position = IntArray(2)
      view.getLocationInWindow(position)
      x = position[0] - origin[0] + anchorX
      y = position[1] - origin[1] + anchorY

      // 目的控件可能还没有绘制首帧，主动使用其文字颜色。只截取控件大小的排版内容。
      val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
      val canvas = Canvas(bitmap)
      canvas.translate(left.toFloat(), top.toFloat())
      val originalColor = layout.paint.color
      try {
        layout.let {
          it.paint.color = view.currentTextColor
          it.draw(canvas)
        }
      } finally {
        layout.paint.color = originalColor
      }
      image = BitmapDrawable(view.resources, bitmap)
    }

    fun isCurrent(): Boolean {
      return view.isShown && 0f == view.alpha && key == view.transitionName &&
        width == view.width && height == view.height && text.contentEquals(view.text)
    }

    fun move(x: Float, y: Float, size: Float, opacity: Float) {
      val scale = size / textSize
      val left = (x - anchorX * scale).roundToInt()
      val top = (y - anchorY * scale).roundToInt()
      image.let {
        it.setBounds(left, top, left + (width * scale).roundToInt(), top + (height * scale).roundToInt())
        it.alpha = (255f * alpha * opacity).roundToInt()
        it.invalidateSelf()
      }
    }
  }

  companion object {
    fun create(container: ViewGroup, from: View, to: View, key: String): SharedTransition? {
      val source = from.findElement(key) ?: return null
      val target = to.findElement(key) ?: return null
      if (source is android.widget.ImageView && target is android.widget.ImageView) {
        return SharedImageTransition.create(container, source, target)
      }
      if (source is ViewGroup && target is ViewGroup) {
        return SharedViewTransition.create(container, source, target)
      }
      if (source !is TextView || target !is TextView) {
        return null
      }
      if (!source.text.toString().contentEquals(target.text)) {
        return null
      }
      val origin = IntArray(2)
      container.getLocationInWindow(origin)
      return SharedElementTransition(container, Label(source, origin), Label(target, origin))
    }

    private fun View.findElement(key: String): View? {
      if (View.VISIBLE != visibility || 0f >= alpha) {
        return null
      }
      if (key == transitionName && (this is TextView || this is android.widget.ImageView || this is ViewGroup)) {
        if (!isShown || !isLaidOut || 0 >= width || 0 >= height) {
          return null
        }
        if (this is TextView && (0 >= lineCount || 0f >= textSize || text.isBlank())) {
          return null
        }
        val visible = Rect()
        return takeIf { getGlobalVisibleRect(visible) && width == visible.width() && height == visible.height() }
      }
      if (this is ViewGroup) {
        var found: View? = null
        for (index in 0 until childCount) {
          val child = getChildAt(index).findElement(key) ?: continue
          if (null != found) {
            return null
          }
          found = child
        }
        return found
      }
      return null
    }
  }
}
