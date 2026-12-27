package com.roy.android.mfa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingMenuMotionTest {
  private val closed = FloatingMenuMotion()
  private val open = FloatingMenuMotion(1f, 1f, 1f, 1f)

  @Test
  fun disabledAnimationsReachEitherEndpoint() {
    assertEquals(open, closed.towards(true, 1f))
    assertEquals(closed, open.towards(false, 1f))
  }

  @Test
  fun actionsUnfoldFromBottomAndCloseFromTop() {
    val early = closed.towards(true, .16f)
    assertTrue(0f < early.manual)
    assertEquals(0f, early.scan, 0f)
    val middle = closed.towards(true, .24f)
    assertTrue(middle.manual > middle.scan)
    assertTrue(0f < middle.scan)
    val closing = open.towards(false, .17f)
    assertTrue(closing.scan < closing.manual)
    val late = open.towards(false, .55f)
    assertEquals(0f, late.scan, 0f)
    assertTrue(0f < late.manual)
  }

  @Test
  fun bothActionsUseTheSameBounce() {
    val manual = closed.towards(true, 172f / 300f).manual
    assertTrue(1f < manual)
    assertEquals(manual, closed.towards(true, 200f / 300f).scan, .0001f)
  }

  @Test
  fun fingerMustReverseAcrossTheSlopBeforeShowingTheButton() {
    val drag = FloatingButtonDrag(8)
    drag.begin()
    assertEquals(null, drag.move(0f, -6f))
    assertEquals(false, drag.move(0f, -12f))
    assertEquals(null, drag.move(0f, -36f))
    assertEquals(null, drag.move(0f, -32f))
    assertEquals(true, drag.move(0f, -27f))
    drag.cancel()
    assertEquals(null, drag.move(0f, -45f))
    drag.begin()
    assertEquals(null, drag.move(12f, -9f))
    assertEquals(null, drag.move(12f, -36f))
  }

  @Test
  fun reversingAtAnyFrameDoesNotJumpOrAccumulateOvershoot() {
    for (step in 0..100) {
      val opening = closed.towards(true, step / 100f)
      val closing = open.towards(false, step / 100f)
      assertEquals(opening, opening.towards(false, 0f))
      assertEquals(closing, closing.towards(true, 0f))
      assertEquals(closed, opening.towards(false, 1f))
      assertEquals(open, closing.towards(true, 1f))
      assertTrue(opening.scan in 0f..1.05f)
      assertTrue(opening.manual in 0f..1.05f)
    }
  }
}
