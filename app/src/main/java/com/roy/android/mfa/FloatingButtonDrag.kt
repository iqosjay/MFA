package com.roy.android.mfa

import kotlin.math.abs

// Compare against the finger's last turning point. List diffs, flings and overscroll never enter here.
internal class FloatingButtonDrag(private val slop: Int) {
  private enum class Direction { WAIT, SCROLL, PULL }

  private var direction: Direction? = null
  private var extreme = 0f

  fun begin() {
    direction = Direction.WAIT
    extreme = 0f
  }

  fun cancel() {
    direction = null
  }

  fun move(dx: Float, dy: Float): Boolean? {
    if (Direction.WAIT == direction) {
      if (maxOf(abs(dx), abs(dy)) <= slop) {
        return null
      }
      if (abs(dx) >= abs(dy)) {
        cancel()
        return null
      }
      direction = if (0f < dy) { Direction.PULL } else { Direction.SCROLL }
      extreme = dy
      return 0f < dy
    } else if (Direction.SCROLL == direction) {
      extreme = minOf(extreme, dy)
      if (dy - extreme > slop) {
        direction = Direction.PULL
        extreme = dy
        return true
      }
    } else if (Direction.PULL == direction) {
      extreme = maxOf(extreme, dy)
      if (extreme - dy > slop) {
        direction = Direction.SCROLL
        extreme = dy
        return false
      }
    }
    return null
  }
}
