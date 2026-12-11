package com.roy.android.mfa.common

import androidx.annotation.MainThread
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

abstract class BaseListAdapter<Item : Any, Holder : RecyclerView.ViewHolder>(
  private val diff: DiffUtil.ItemCallback<Item>
) : RecyclerView.Adapter<Holder>() {
  var currentList: List<Item> = emptyList()
    private set

  override fun getItemCount(): Int = currentList.size

  protected fun getItem(position: Int): Item = currentList[position]

  @MainThread
  fun submitList(items: List<Item>) {
    val previous = currentList
    if (previous == items) {
      return
    }
    val next = items.toList()
    // ItemTouchHelper needs the new positions and the move notification before onMove returns.
    val changes = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
      override fun getOldListSize(): Int = previous.size

      override fun getNewListSize(): Int = next.size

      override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
        diff.areItemsTheSame(previous[oldItemPosition], next[newItemPosition])

      override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
        diff.areContentsTheSame(previous[oldItemPosition], next[newItemPosition])

      override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int): Any? =
        diff.getChangePayload(previous[oldItemPosition], next[newItemPosition])
    })
    currentList = next
    changes.dispatchUpdatesTo(this)
  }

  @MainThread
  fun removeItem(position: Int, updatedItems: List<Item> = currentList.filterIndexed { index, _ -> index != position }) {
    if (position in currentList.indices) {
      submitList(updatedItems)
    }
  }
}
