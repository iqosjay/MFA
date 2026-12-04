package com.roy.android.mfa

import android.app.Application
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {
  private val preferences = PrefsHelper.get(application, PRIVACY_PREFERENCES)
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
          mutableCards.value = accounts.map { account ->
            val old = previous[account.id]?.takeIf { it.period == period }
            AccountCard(account.id, account.name, account.issuer, period, old?.code, failed = old?.failed ?: false)
          }
          try {
            mutableCards.value = withContext(Dispatchers.IO) {
              repository.generateCodes(accounts, period, period * TOTP_PERIOD_SECONDS)
            }
          } catch (x: Throwable) {
            when (x) {
              is CancellationException -> throw x
              is Exception             -> mutableCards.value = accounts.map { AccountCard(it.id, it.name, it.issuer, period, failed = true) }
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
      storedAccounts.value = storedAccounts.value.filterNot { id == it.id }
    }
  }

  suspend fun runClock() {
    while (currentCoroutineContext().isActive) {
      val now = System.currentTimeMillis().coerceAtLeast(0L)
      mutableClock.value = readClock(now)
      delay(1000L - now % 1000L)
    }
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

    internal fun readClock(epochMillis: Long): TotpClock {
      val seconds = epochMillis.coerceAtLeast(0L) / 1000L
      return TotpClock(seconds / TOTP_PERIOD_SECONDS, TOTP_PERIOD_SECONDS - (seconds % TOTP_PERIOD_SECONDS).toInt())
    }
  }
}

internal data class TotpClock(val period: Long, val remainingSeconds: Int)
