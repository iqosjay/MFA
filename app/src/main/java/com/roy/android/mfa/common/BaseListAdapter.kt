package com.roy.android.mfa.common

import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

abstract class BaseListAdapter<Item, Holder : RecyclerView.ViewHolder>(diff: DiffUtil.ItemCallback<Item>) : ListAdapter<Item, Holder>(diff) {
  fun removeItem(position: Int, updatedItems: List<Item> = currentList.filterIndexed { index, _ -> index != position }) {
    if (position in currentList.indices) {
      submitList(updatedItems)
    }
  }
}
