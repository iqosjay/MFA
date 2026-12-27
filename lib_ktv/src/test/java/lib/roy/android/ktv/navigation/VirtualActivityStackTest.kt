package lib.roy.android.ktv.navigation

import androidx.lifecycle.Lifecycle.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualActivityStackTest {
  private class Resource : AutoCloseable {
    var cleared = 0

    override fun close() {
      ++cleared
    }
  }

  private fun track(entry: VirtualActivityStack.Entry) = Resource().also { entry.retained = it }

  private val list = "list"
  private val detail = "detail"
  private val stack = VirtualActivityStack().apply { this.initialize(list) }

  @Test
  fun sharedElementTravelsInBothDirectionsAndRapidNavigationIsIgnored() {
    val root = stack.top
    val enter = checkNotNull(stack.presentActivity(root.id, detail, "order-15"))
    assertTrue(enter.forward)
    assertEquals("order-15", enter.sharedKey)
    assertNull(stack.presentActivity(root.id, detail, "order-16"))
    assertNull(stack.pop(stack.top.id))
    stack.complete(enter)
    assertFalse(stack.canNavigate(root.id))
    assertNull(stack.pop(root.id))
    val pop = checkNotNull(stack.pop(stack.top.id))
    assertFalse(pop.forward)
    assertSame(root, pop.to)
    assertEquals("order-15", pop.sharedKey)
    stack.complete(enter)
    assertFalse(stack.canNavigate(root.id))
    stack.complete(pop)
    assertTrue(stack.canNavigate(root.id))
    assertNull(stack.pop(root.id))
  }

  @Test
  fun sameActivityInstancesHaveIndependentResultsAndPresenters() {
    val first = stack.top
    stack.complete(checkNotNull(stack.presentActivity(first.id, list, null)))
    val second = stack.top
    assertNotSame(track(first), track(second))
    stack.complete(checkNotNull(stack.presentActivity(second.id, detail, null)))
    val back = checkNotNull(stack.pop(stack.top.id, result = "result"))
    stack.complete(back)
    assertNull(back.sharedKey)
    assertSame(second, stack.top)
    assertEquals("result", second.result)
    assertNull(first.result)
    assertNull(stack.pop(first.id))
  }

  @Test
  fun replaceAndPopToRootReleasePresentersOnlyWhenTransitionFinishes() {
    val first = stack.top
    stack.complete(checkNotNull(stack.presentActivity(first.id, detail, null)))
    val old = track(stack.top)
    val replace = checkNotNull(stack.presentActivity(stack.top.id, detail, null, replace = true))
    assertEquals(0, old.cleared)
    stack.complete(replace)
    assertEquals(1, old.cleared)
    val current = track(stack.top)
    stack.complete(checkNotNull(stack.presentActivity(stack.top.id, detail, null)))
    val newest = track(stack.top)
    val pop = checkNotNull(stack.pop(stack.top.id, toRoot = true, result = Unit))
    assertEquals(2, pop.removed.size)
    repeat(2) {
      stack.complete(pop)
    }
    assertEquals(1, current.cleared)
    assertEquals(1, newest.cleared)
    assertEquals(Unit, first.result)
    assertEquals(1, stack.activities.size)
  }

  @Test
  fun reattachingKeepsResourcesAndCloseReleasesBothSidesOfActiveTransitionOnlyOnce() {
    val root = track(stack.top)
    stack.complete(checkNotNull(stack.presentActivity(stack.top.id, detail, null)))
    val order = track(stack.top)
    stack.initialize(list)
    assertSame(order, stack.top.retained)
    assertEquals(2, stack.activities.size)
    assertEquals(0, order.cleared)
    checkNotNull(stack.pop(stack.top.id))
    repeat(2) {
      stack.close()
    }
    assertEquals(1, order.cleared)
    assertEquals(1, root.cleared)
    assertTrue(stack.activities.isEmpty())
  }

  @Test
  fun onlyTheTopActivityCanResumeAndNoActivityOutlivesTheHost() {
    assertEquals(State.RESUMED, activityState(State.RESUMED, top = true, transitioning = false))
    assertEquals(State.CREATED, activityState(State.RESUMED, top = false, transitioning = false))
    for (top in listOf(false, true)) {
      assertEquals(State.STARTED, activityState(State.RESUMED, top, transitioning = true))
      assertEquals(State.CREATED, activityState(State.CREATED, top, transitioning = true))
      assertEquals(State.DESTROYED, activityState(State.DESTROYED, top, transitioning = false))
    }
    assertEquals(State.STARTED, activityState(State.STARTED, top = true, transitioning = false))
  }
}
