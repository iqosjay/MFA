package lib.roy.android.ktv.base

import android.content.Context
import android.content.res.Resources
import android.os.Bundle
import android.view.View
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import lib.roy.android.ktv.navigation.VirtualActivityStack.Entry
import lib.roy.android.ktv.navigation.VirtualNavigator
import lib.roy.android.ktv.widget.ActivityLayout

/** 一个栈项可跨容器重建。页面对象及其视图只属于当前容器。 */
abstract class VirtualActivity(val args: Bundle = Bundle.EMPTY) : LifecycleOwner {
  protected open val verticalTransition: Boolean = false
  internal val slidesVertically get() = verticalTransition
  internal var enterTransitionPostponed = false
    private set
  internal var onEnterReady: (() -> Unit)? = null
  var dispatchingLifecycle = false
    private set
  protected val pageId get() = entry.id
  protected val sharedElementKey get() = entry.sharedKey
  protected val savedPageState get() = entry.pageState

  private class ViewOwner : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)
  }

  private val owner = ViewOwner()
  private val registry = LifecycleRegistry(this)
  private lateinit var entry: Entry
  private var content: View? = null
  final override val lifecycle: Lifecycle get() = registry
  val viewLifecycleOwner: LifecycleOwner get() = owner
  val isResumed get() = Lifecycle.State.RESUMED == lifecycle.currentState
  lateinit var context: Context
    private set
  protected val resources: Resources get() = context.resources
  protected val contentView: View get() = root
  internal val isNew get() = !::entry.isInitialized
  protected lateinit var navigator: VirtualNavigator
    private set
  internal val root: View get() = checkNotNull(content)

  protected fun setContentView(view: View) {
    check(!isNew && Lifecycle.State.INITIALIZED == registry.currentState && null == content && null == view.parent)
    content = view
  }

  // A stack entry always recreates the same page type and owns one retained resource.
  @Suppress("UNCHECKED_CAST")
  protected fun <T : AutoCloseable> retained(factory: () -> T): T {
    check(Lifecycle.State.DESTROYED != registry.currentState)
    return (entry.retained ?: factory().also { entry.retained = it }) as T
  }

  protected open fun onCreate() {}
  protected open fun onInitialize() {}
  protected open fun onStart() {}
  protected open fun onResume() {}
  protected open fun onPause() {}
  protected open fun onStop() {}
  protected open fun onDestroy() {}
  protected open fun onSaveInstanceState(outState: Bundle) {}
  protected open fun onPageResult(result: Any) {}
  open fun onBackPressed(): Boolean = navigator.pop()

  /** 在初始化时调用。页面仍能布局和加载图片，转场会等到内容就绪或超时。 */
  protected fun postponeEnterTransition() {
    enterTransitionPostponed = true
  }

  protected fun startPostponedEnterTransition() {
    enterTransitionPostponed = false
    onEnterReady?.invoke()
    onEnterReady = null
  }

  internal fun attach(layout: ActivityLayout, item: Entry) {
    check(Lifecycle.State.INITIALIZED == registry.currentState)
    check(isNew)
    context = layout.context
    entry = item
    navigator = VirtualNavigator(layout, item.id)
    registry.addObserver(object : DefaultLifecycleObserver {
      override fun onStart(owner: LifecycleOwner) = this@VirtualActivity.onStart()
      override fun onResume(owner: LifecycleOwner) = this@VirtualActivity.onResume()
      override fun onPause(owner: LifecycleOwner) = this@VirtualActivity.onPause()
      override fun onStop(owner: LifecycleOwner) = this@VirtualActivity.onStop()
    })
    onCreate()
    registry.currentState = Lifecycle.State.CREATED
    root.let {
      it.setViewTreeLifecycleOwner(owner)
      // 同一页面可以多次入栈，不能让系统按重复的 View ID 混合保存多页状态。
      it.isSaveFromParentEnabled = false
    }
    owner.lifecycle.currentState = Lifecycle.State.CREATED
    onInitialize()
    item.let { page ->
      page.hierarchy?.let { root.restoreHierarchyState(it) }
      page.hierarchy = null
    }
  }

  internal fun saveState() {
    entry.pageState = Bundle().also { onSaveInstanceState(it) }
  }

  internal fun moveTo(state: Lifecycle.State) {
    dispatchingLifecycle = true
    try {
      if (registry.currentState > state) {
        owner.lifecycle.currentState = state
        registry.currentState = state
      } else {
        registry.currentState = state
        owner.lifecycle.currentState = state
      }
    } finally {
      dispatchingLifecycle = false
    }
    if (isResumed) {
      entry.result?.let { result ->
        entry.result = null
        onPageResult(result)
      }
    }
  }

  internal fun destroy() {
    moveTo(Lifecycle.State.CREATED)
    owner.lifecycle.currentState = Lifecycle.State.DESTROYED
    registry.currentState = Lifecycle.State.DESTROYED
    try {
      onDestroy()
    } finally {
      root.setViewTreeLifecycleOwner(null)
      onEnterReady = null
      content = null
    }
  }
}
