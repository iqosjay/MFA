package lib.roy.android.ktv.navigation

import android.os.Bundle
import android.os.Parcelable
import android.util.SparseArray
import androidx.lifecycle.Lifecycle

/** Only descriptors, data and retained resources may outlive the host. */
class VirtualActivityStack : AutoCloseable {
  private object StateKey {
    const val LAST_ID = "lastId"
    const val ID = "id"
    const val TYPE = "type"
    const val SHARED_KEY = "sharedKey"
    const val INPUT = "input"
    const val RESULT = "result"
    const val STATE = "state"
  }

  internal class Entry(val id: Long, val type: String, val sharedKey: String?, val input: Bundle? = null) {
    var retained: AutoCloseable? = null
    var result: Any? = null
    var pageState: Bundle? = null
    var hierarchy: SparseArray<Parcelable>? = null

    fun clear() {
      retained?.close()
      retained = null
      hierarchy = null
      pageState = null
      result = null
    }
  }

  internal class Change(
    val from: Entry,
    val to: Entry,
    val forward: Boolean,
    val removed: List<Entry> = emptyList()
  ) {
    val sharedKey get() = if (forward) { to.sharedKey } else { from.sharedKey }
  }

  private var nextId = 0L
  private val entries = mutableListOf<Entry>()
  internal val activities: List<Entry> get() = entries
  internal val top get() = entries.last()
  internal var change: Change? = null
    private set

  internal fun initialize(root: String) {
    if (entries.isEmpty()) {
      entries.add(Entry(++nextId, root, null))
    }
  }

  // Keep view hierarchies in memory. Only small arguments and explicit page state cross process boundaries.
  internal fun saveState(): Bundle = Bundle().apply {
    this.putLong(StateKey.LAST_ID, nextId)
    entries.forEachIndexed { index, entry ->
      this.putBundle(index.toString(), Bundle().apply {
        this.putLong(StateKey.ID, entry.id)
        this.putString(StateKey.TYPE, entry.type)
        this.putString(StateKey.SHARED_KEY, entry.sharedKey)
        this.putBundle(StateKey.INPUT, entry.input)
        this.putBundle(StateKey.RESULT, entry.result as? Bundle)
        this.putBundle(StateKey.STATE, entry.pageState)
      })
    }
  }

  internal fun restoreState(saved: Bundle?, root: String, routes: ActivityRoutes) {
    if (null == saved || entries.isNotEmpty()) {
      return
    }
    val lastId = saved.getLong(StateKey.LAST_ID)
    while (true) {
      val data = saved.getBundle(entries.size.toString()) ?: break
      val type = data.getString(StateKey.TYPE) ?: break
      val id = data.getLong(StateKey.ID)
      val input = data.getBundle(StateKey.INPUT)
      if (id <= nextId || id > lastId || !routes.supports(type, input ?: Bundle.EMPTY)) {
        break
      }
      if (entries.isEmpty() && type != root) {
        break
      }
      val entry = Entry(id, type, data.getString(StateKey.SHARED_KEY), input).also {
        it.pageState = data.getBundle(StateKey.STATE)
        it.result = data.getBundle(StateKey.RESULT)
      }
      entries.add(entry)
      nextId = id
    }
    if (0 < lastId && Long.MAX_VALUE > lastId) {
      nextId = lastId
    }
  }

  internal fun canNavigate(source: Long): Boolean {
    return null == change && source == entries.lastOrNull()?.id
  }

  internal fun presentActivity(source: Long, type: String, sharedKey: String?, replace: Boolean = false, input: Bundle? = null): Change? {
    if (!canNavigate(source) || (replace && 1 == entries.size)) {
      return null
    }
    val from = top
    val to = Entry(++nextId, type, sharedKey, input)
    val removed = if (replace) { listOf(entries.removeAt(entries.lastIndex)) } else { emptyList() }
    entries.add(to)
    return Change(from, to, true, removed).also { change = it }
  }

  internal fun pop(source: Long, toRoot: Boolean = false, result: Any? = null): Change? {
    if (!canNavigate(source)) {
      return null
    }
    val index = if (toRoot) { 0 } else { entries.lastIndex - 1 }
    if (index !in 0 until entries.lastIndex) {
      return null
    }
    val from = top
    val removed = entries.subList(index + 1, entries.size).toList().asReversed()
    entries.subList(index + 1, entries.size).clear()
    top.result = result
    return Change(from, top, false, removed).also { change = it }
  }

  internal fun complete(transition: Change) {
    if (change === transition) {
      transition.removed.forEach { it.clear() }
      change = null
    }
  }

  override fun close() {
    change?.let(::complete)
    entries.let { pages ->
      pages.asReversed().forEach { it.clear() }
      pages.clear()
    }
  }
}

// 被覆盖的虚拟页不能继续收集 STARTED 的 UI 数据；转场期间两端只绘制，不接收导航事件。
internal fun activityState(host: Lifecycle.State, top: Boolean, transitioning: Boolean): Lifecycle.State {
  val limit = when {
    transitioning -> Lifecycle.State.STARTED
    top           -> Lifecycle.State.RESUMED
    else          -> Lifecycle.State.CREATED
  }
  return minOf(host, limit)
}
