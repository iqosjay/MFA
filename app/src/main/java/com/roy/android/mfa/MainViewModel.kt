package com.roy.android.mfa

import android.app.Application
import android.content.Context
import androidx.annotation.MainThread
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.roy.android.mfa.account.AccountCard
import com.roy.android.mfa.account.AccountRepository
import com.roy.android.mfa.common.utils.PrefsHelper
import com.roy.android.mfa.core.StoredAccount
import com.roy.android.mfa.scanner.OtpAccountInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val preferences = PrefsHelper.get(application, PRIVACY_PREFERENCES)
  private val accountPreferences = PrefsHelper.get(application, ACCOUNT_PREFERENCES)
  private var savedAccountOrder = accountPreferences.getString(ACCOUNT_ORDER).orEmpty().split(',').filter { it.isNotEmpty() }
  private var accountOrder = savedAccountOrder
  private val repository by lazy { AccountRepository(application) }
  private val storedAccounts = MutableStateFlow<List<StoredAccount>>(emptyList())
  private val mutableClock = MutableStateFlow(readClock(System.currentTimeMillis()))
  private val mutableCards = MutableStateFlow<List<AccountCard>>(emptyList())
  private val mutablePrivacyAccepted = MutableStateFlow(preferences.getBool(PRIVACY_ACCEPTED))
  private val mutableStorageReady = MutableStateFlow(false)
  private val mutableBusy = MutableStateFlow(false)
  private val eventChannel = Channel<Int>(Channel.BUFFERED)

  val cards = mutableCards.asStateFlow()
  internal val clock = mutableClock.asStateFlow()
  val privacyAccepted = mutablePrivacyAccepted.asStateFlow()
  val storageReady = mutableStorageReady.asStateFlow()
  val busy = mutableBusy.asStateFlow()
  val messages = eventChannel.receiveAsFlow()

  init {
    viewModelScope.launch {
      val periods = clock.map { it.period }.distinctUntilChanged()
      combine(storedAccounts, periods) { accounts, period -> accounts to period }
        .collectLatest { (accounts, period) ->
          val previous = mutableCards.value.associateBy { it.id }
          val pendingCards = accounts.map { account ->
            val old = previous[account.id]?.takeIf { it.period == period }
            AccountCard(account.id, account.name, account.issuer, period, old?.code, failed = old?.failed ?: false)
          }
          showCards(pendingCards)
          try {
            val generatedCards = withContext(Dispatchers.IO) {
              repository.generateCodes(accounts, period, period * TOTP_PERIOD_SECONDS)
            }
            showCards(generatedCards)
          } catch (x: Throwable) {
            when (x) {
              is CancellationException -> throw x
              is Exception             -> showCards(accounts.map { AccountCard(it.id, it.name, it.issuer, period, failed = true) })
              else                     -> throw x
            }
          }
        }
    }
  }

  fun acceptPrivacy(): Boolean {
    val saved = preferences.putAndCommit(PRIVACY_ACCEPTED, true)
    if (saved) {
      mutablePrivacyAccepted.value = true
      openStorage()
    }
    return saved
  }

  fun openStorage() {
    if (mutablePrivacyAccepted.value && !mutableStorageReady.value) {
      runStorageOperation(R.string.storage_open_error) {
        storedAccounts.value = withContext(Dispatchers.IO) { repository.list() }
        mutableStorageReady.value = true
      }
    }
  }

  internal fun addScannedAccount(input: OtpAccountInput) {
    if (privacyAccepted.value) {
      // Wait in the retained model if another database write overlaps a rotation.
      viewModelScope.launch {
        busy.first { !it }
        if (storageReady.value) {
          add(input)
        }
      }
    }
  }

  fun add(input: OtpAccountInput) {
    runStorageOperation(R.string.account_add_error) {
      check(mutableStorageReady.value)
      val added = withContext(Dispatchers.IO) { repository.add(input) }
      storedAccounts.value = storedAccounts.value + added
    }
  }

  fun rename(id: String, accountName: String) {
    runStorageOperation(R.string.account_rename_error) {
      check(withContext(Dispatchers.IO) { repository.rename(id, accountName) })
      storedAccounts.value = storedAccounts.value.map {
        if (id == it.id) {
          StoredAccount(it.id, accountName, it.issuer, it.encryptedSecret)
        } else {
          it
        }
      }
    }
  }

  fun delete(id: String) {
    runStorageOperation(R.string.account_delete_error) {
      check(withContext(Dispatchers.IO) { repository.delete(id) })
      accountOrder = accountOrder.filterNot { id == it }
      storedAccounts.value = storedAccounts.value.filterNot { id == it.id }
      saveAccountOrder()
    }
  }

  @MainThread
  internal fun moveAccount(id: String, targetId: String): List<AccountCard>? {
    val items = mutableCards.value
    val fromPosition = items.indexOfFirst { id == it.id }
    val toPosition = items.indexOfFirst { targetId == it.id }
    if (0 > fromPosition || 0 > toPosition || fromPosition == toPosition) {
      return null
    }
    val reordered = items.toMutableList().apply {
      add(toPosition, removeAt(fromPosition))
    }
    accountOrder = reordered.map { it.id }
    mutableCards.value = reordered
    return reordered
  }

  @MainThread
  internal fun saveAccountOrder() {
    if (savedAccountOrder != accountOrder) {
      accountPreferences.put(ACCOUNT_ORDER, accountOrder.joinToString(","))
      savedAccountOrder = accountOrder
    }
  }

  suspend fun runClock() {
    while (currentCoroutineContext().isActive) {
      val now = System.currentTimeMillis().coerceAtLeast(0L)
      mutableClock.value = readClock(now)
      delay(1000L - now % 1000L)
    }
  }

  private fun showCards(items: List<AccountCard>) {
    // Code generation can finish after a drag has changed the order.
    val positions = accountOrder.withIndex().associate { (index, id) -> id to index }
    mutableCards.value = items.sortedBy { positions[it.id] ?: Int.MAX_VALUE }
  }

  private fun runStorageOperation(message: Int, operation: suspend () -> Unit) {
    if (mutableBusy.value) {
      return
    }
    mutableBusy.value = true
    viewModelScope.launch {
      try {
        operation()
      } catch (x: Throwable) {
        when (x) {
          is CancellationException -> throw x
          is Exception             -> eventChannel.trySend(message)
          else                     -> throw x
        }
      } finally {
        mutableBusy.value = false
      }
    }
  }

  companion object {
    const val TOTP_PERIOD_SECONDS = 30
    private const val PRIVACY_PREFERENCES = "privacy"
    private const val PRIVACY_ACCEPTED = "accepted"
    private const val ACCOUNT_PREFERENCES = "accounts"
    private const val ACCOUNT_ORDER = "order"

    internal fun acceptedPrivacy(context: Context) = PrefsHelper.get(context, PRIVACY_PREFERENCES).getBool(PRIVACY_ACCEPTED)

    internal fun readClock(epochMillis: Long): TotpClock {
      val seconds = epochMillis.coerceAtLeast(0L) / 1000L
      return TotpClock(seconds / TOTP_PERIOD_SECONDS, TOTP_PERIOD_SECONDS - (seconds % TOTP_PERIOD_SECONDS).toInt())
    }
  }
}

internal data class TotpClock(val period: Long, val remainingSeconds: Int)
