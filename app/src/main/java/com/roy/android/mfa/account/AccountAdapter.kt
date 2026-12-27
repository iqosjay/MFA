package com.roy.android.mfa.account

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.roy.android.mfa.MainViewModel
import com.roy.android.mfa.R
import com.roy.android.mfa.TotpClock
import com.roy.android.mfa.common.BaseListAdapter
import com.roy.android.mfa.databinding.RowAccountBinding

internal class AccountAdapter : BaseListAdapter<AccountCard, AccountAdapter.Holder>(Diff) {
  var onCopy: ((AccountCard) -> Unit)? = null
  var onManage: ((View, AccountCard) -> Unit)? = null
  var onStartDrag: ((Holder) -> Boolean)? = null

  private var clock = MainViewModel.readClock(System.currentTimeMillis())

  fun showAccounts(items: List<AccountCard>) {
    val ids = items.mapTo(HashSet(items.size)) { it.id }
    val removed = currentList.indexOfFirst { it.id !in ids }
    if (0 <= removed) {
      removeItem(removed, items)
    } else {
      submitList(items)
    }
  }

  fun showClock(current: TotpClock) {
    clock = current
    notifyItemRangeChanged(0, itemCount, TimePayload)
  }

  override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
    val holder = Holder(RowAccountBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    holder.binding.let {
      it.root.let { card ->
        card.setOnClickListener {
          val position = holder.bindingAdapterPosition
          if (RecyclerView.NO_POSITION != position) {
            onCopy?.invoke(getItem(position))
          }
        }
        card.setOnLongClickListener { view ->
          // ItemTouchHelper needs an active touch on the list before starting a drag.
          view.isPressed && view.isInTouchMode && (onStartDrag?.invoke(holder) ?: false)
        }
        ViewCompat.replaceAccessibilityAction(
          card,
          AccessibilityActionCompat.ACTION_CLICK,
          card.context.getString(R.string.account_copy_code)
        ) { view, _ ->
          view.performClick()
        }
      }
      it.manageButton.setOnClickListener { anchor ->
        val position = holder.bindingAdapterPosition
        if (RecyclerView.NO_POSITION != position) {
          onManage?.invoke(anchor, getItem(position))
        }
      }
    }
    return holder
  }

  override fun onBindViewHolder(holder: Holder, position: Int) {
    val account = getItem(position)
    holder.binding.let {
      it.account = account
      it.executePendingBindings()
    }
    holder.showTime(account, clock)
  }

  override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
    if (payloads.isNotEmpty() && payloads.all { it === TimePayload }) {
      holder.showTime(getItem(position), clock)
    } else {
      onBindViewHolder(holder, position)
    }
  }

  override fun onViewRecycled(holder: Holder) {
    holder.clearAccount()
    super.onViewRecycled(holder)
  }

  internal class Holder(val binding: RowAccountBinding) : RecyclerView.ViewHolder(binding.root) {
    private var accountId: String? = null

    fun clearAccount() {
      accountId = null
    }

    fun showTime(account: AccountCard, clock: TotpClock) = binding.let {
      val animate = accountId == account.id
      accountId = account.id
      val activeCode = account.code.takeIf { clock.period == account.period }
      val unavailable = clock.period == account.period && account.failed
      it.accountCode.let { code ->
        val formatted = activeCode?.let { value -> "${value.take(3)} ${value.drop(3)}" }
          ?: code.context.getString(R.string.code_placeholder)
        code.flipTo(formatted, animate && !unavailable)
        val status = if (unavailable) {
          R.string.code_unavailable
        } else {
          R.string.code_pending
        }
        code.contentDescription = activeCode ?: code.context.getString(status)
      }
      val countdown = if (unavailable) {
        itemView.context.getString(R.string.code_unavailable)
      } else {
        itemView.context.getString(R.string.code_refresh_in, clock.remainingSeconds)
      }
      it.refreshLabel.flipTo(countdown, animate && !unavailable)
    }
  }

  private object TimePayload

  private object Diff : DiffUtil.ItemCallback<AccountCard>() {
    override fun areItemsTheSame(oldItem: AccountCard, newItem: AccountCard): Boolean = oldItem.id == newItem.id
    override fun areContentsTheSame(oldItem: AccountCard, newItem: AccountCard): Boolean = oldItem == newItem

    override fun getChangePayload(oldItem: AccountCard, newItem: AccountCard): Any? =
      TimePayload.takeIf { oldItem.accountName == newItem.accountName && oldItem.issuer == newItem.issuer }
  }
}
