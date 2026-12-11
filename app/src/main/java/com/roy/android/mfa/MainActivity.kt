package com.roy.android.mfa

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.roy.android.mfa.account.AccountAdapter
import com.roy.android.mfa.account.AccountCard
import com.roy.android.mfa.account.AccountInputDialog
import com.roy.android.mfa.account.QRCodeShareActivity
import com.roy.android.mfa.common.BaseActivity
import com.roy.android.mfa.common.awaitDismissal
import com.roy.android.mfa.common.utils.copySensitiveText
import com.roy.android.mfa.databinding.ActivityMainBinding
import com.roy.android.mfa.databinding.DialogAboutBinding
import com.roy.android.mfa.scanner.ScannerActivity
import com.roy.android.mfa.theme.MFATheme
import com.roy.android.mfa.theme.ThemeActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : BaseActivity<MainViewModel, ActivityMainBinding>() {
  override val bindingLayoutId = R.layout.activity_main
  override val modelClass = MainViewModel::class.java

  override fun bindViewModel(binding: ActivityMainBinding, viewModel: MainViewModel) {
    binding.vm = viewModel
  }

  private lateinit var menu: FloatingMenu
  private var dialogJob: Job? = null
  private val accountAdapter = AccountAdapter(::copyAccountCode, ::showAccountActions, ::startAccountDrag)
  private val accountTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
    override fun isLongPressDragEnabled(): Boolean = false

    override fun isItemViewSwipeEnabled(): Boolean = false

    override fun onMove(
      recyclerView: RecyclerView,
      viewHolder: RecyclerView.ViewHolder,
      target: RecyclerView.ViewHolder
    ): Boolean {
      val accounts = accountAdapter.currentList
      val source = accounts.getOrNull(viewHolder.bindingAdapterPosition) ?: return false
      val destination = accounts.getOrNull(target.bindingAdapterPosition) ?: return false
      val reordered = viewModel.moveAccount(source.id, destination.id) ?: return false
      // Deliver the new positions before ItemTouchHelper asks the layout manager to place the card.
      accountAdapter.showAccounts(reordered)
      return true
    }

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

    override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
      super.onSelectedChanged(viewHolder, actionState)
      if (ItemTouchHelper.ACTION_STATE_IDLE == actionState) {
        viewModel.saveAccountOrder()
      }
    }
  })
  private val scanner = registerForActivityResult(ScannerActivity.contract) { account ->
    if (null != account && viewModel.privacyAccepted.value) {
      lifecycleScope.launch {
        viewModel.busy.first { !it }
        if (viewModel.storageReady.value) {
          viewModel.add(account)
        }
      }
    }
  }
  private val themePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
    if (Activity.RESULT_OK == result.resultCode) {
      recreate()
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    MFATheme.apply(this)
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    enableEdgeToEdge(
      statusBarStyle = if (MFATheme.usesDarkStatusIcons(this)) {
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
      } else {
        SystemBarStyle.dark(Color.TRANSPARENT)
      },
      navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
    )
    super.onCreate(savedInstanceState)
    setupViews()
    observeAccounts()
    if (viewModel.privacyAccepted.value) {
      viewModel.openStorage()
    } else {
      withDialog { showFirstLaunchPrivacy() }
    }
  }

  override fun onStop() {
    viewModel.saveAccountOrder()
    super.onStop()
  }

  override fun onDestroy() {
    menu.release()
    // Removing the holders first lets ItemTouchHelper end an active drag before detaching.
    binding.accountsList.adapter = null
    accountTouchHelper.attachToRecyclerView(null)
    super.onDestroy()
  }

  private fun setupViews() {
    binding.let { views ->
      views.root.let { root ->
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
          val system = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
          view.updatePadding(left = system.left, right = system.right, bottom = system.bottom)
          views.topBar.updatePadding(top = system.top)
          insets
        }
        ViewCompat.requestApplyInsets(root)
      }
      views.toolbar.setNavigationOnClickListener { finishAndRemoveTask() }
      views.accountsList.let { list ->
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = accountAdapter
        accountTouchHelper.attachToRecyclerView(list)
      }
      views.retryButton.setOnClickListener { viewModel.openStorage() }
      menu = FloatingMenu(views, this, onBackPressedDispatcher).also {
        it.action(views.menuScan) { scanner.launch(Unit) }
        it.action(views.menuManual, ::showManualEntry)
      }
    }
    setupOverflowMenu()
  }

  private fun startAccountDrag(holder: AccountAdapter.Holder): Boolean {
    if (2 > accountAdapter.itemCount || RecyclerView.NO_POSITION == holder.bindingAdapterPosition) {
      return false
    }
    accountTouchHelper.startDrag(holder)
    return true
  }

  private fun setupOverflowMenu() {
    binding.toolbar.let { toolbar ->
      toolbar.inflateMenu(R.menu.main_toolbar)
      toolbar.menu.findItem(R.id.main_overflow_button).isVisible = viewModel.privacyAccepted.value
      toolbar.setOnMenuItemClickListener { item ->
        if (R.id.main_overflow_button != item.itemId) {
          return@setOnMenuItemClickListener false
        }
        val anchor = toolbar.findViewById<View>(item.itemId) ?: return@setOnMenuItemClickListener false
        menu.collapse()
        showOverflowMenu(anchor)
        true
      }
    }
  }

  private fun showOverflowMenu(anchor: View) {
    PopupMenu(this, anchor, Gravity.END).apply {
      inflate(R.menu.main_overflow)
      setForceShowIcon(true)
      setOnMenuItemClickListener { item ->
        when (item.itemId) {
          R.id.overflow_help    -> withDialog { showMessage(R.string.help, R.string.help_body) }
          R.id.overflow_about   -> withDialog { showAbout() }
          R.id.overflow_theme   -> themePicker.launch(Intent(this@MainActivity, ThemeActivity::class.java))
          R.id.overflow_privacy -> withDialog { showMessage(R.string.privacy_title, R.string.privacy_body) }
          else                  -> return@setOnMenuItemClickListener false
        }
        true
      }
      show()
    }
  }

  private fun observeAccounts() {
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        launch { viewModel.runClock() }
        launch { viewModel.cards.collect(accountAdapter::showAccounts) }
        launch { viewModel.clock.collect(accountAdapter::showClock) }
        launch {
          viewModel.privacyAccepted.collect { accepted ->
            binding.toolbar.menu.findItem(R.id.main_overflow_button).isVisible = accepted
          }
        }
        launch {
          combine(viewModel.storageReady, viewModel.cards) { ready, cards -> ready && cards.isEmpty() }
            .collect { binding.emptyState.isVisible = it }
        }
        launch { viewModel.messages.collect { Snackbar.make(binding.content, it, Snackbar.LENGTH_LONG).show() } }
      }
    }
  }

  private suspend fun showFirstLaunchPrivacy() {
    val dialog = AlertDialog.Builder(this)
      .setTitle(R.string.privacy_title)
      .setMessage(R.string.privacy_body)
      .setCancelable(false)
      .setNegativeButton(R.string.privacy_decline) { _, _ -> finishAndRemoveTask() }
      .setPositiveButton(R.string.privacy_accept, null)
      .create()
      .apply {
        setOnShowListener {
          getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (viewModel.acceptPrivacy()) {
              dismiss()
            } else {
              setMessage(getString(R.string.privacy_body) + "\n\n" + getString(R.string.privacy_save_error))
            }
          }
        }
      }
    dialog.awaitDismissal()
  }

  private fun showManualEntry() {
    withDialog {
      val entry = AccountInputDialog.Builder(this).build()
      if (AccountInputDialog.RESULT_CONFIRMED == entry.await()) {
        entry.accountInput?.let(viewModel::add)
      }
    }
  }

  private fun showAccountActions(anchor: View, account: AccountCard) {
    PopupMenu(this, anchor, Gravity.END).apply {
      populateAccountActions(menu, menuInflater, account)
      setForceShowIcon(true)
      show()
    }
  }

  private fun populateAccountActions(actions: Menu, inflater: MenuInflater, account: AccountCard) {
    inflater.inflate(R.menu.account_actions, actions)
    actions.findItem(R.id.account_menu_share).setOnMenuItemClickListener {
      startActivity(QRCodeShareActivity.createIntent(this, account.id))
      true
    }
    val canEdit = !viewModel.busy.value
    actions.findItem(R.id.account_menu_rename).setEnabled(canEdit).setOnMenuItemClickListener {
      withDialog { renameAccount(account) }
      true
    }
    actions.findItem(R.id.account_menu_delete).setEnabled(canEdit).setOnMenuItemClickListener {
      withDialog { deleteAccount(account) }
      true
    }
  }

  private fun copyAccountCode(account: AccountCard) {
    val code = currentCode(account.id) ?: return
    val copied = copySensitiveText(getString(R.string.account_copy_code), code)
    showShortMessage(if (copied) R.string.account_code_copied else R.string.account_copy_error)
  }

  private fun currentCode(accountId: String): String? {
    val account = viewModel.cards.value.firstOrNull { accountId == it.id }
    val period = MainViewModel.readClock(System.currentTimeMillis()).period
    val isCurrent = period == account?.period
    val code = account?.code.takeIf { isCurrent }
    if (null == code) {
      val unavailable = null == account || (isCurrent && account.failed)
      val message = if (unavailable) {
        R.string.code_unavailable
      } else {
        R.string.code_pending
      }
      showShortMessage(message)
    }
    return code
  }

  private suspend fun deleteAccount(account: AccountCard) {
    val message = getString(R.string.account_delete_confirm_body, accountLabel(account))
    if (confirm(R.string.account_delete_confirm_title, message, R.string.account_delete)) {
      viewModel.delete(account.id)
    }
  }

  private suspend fun renameAccount(account: AccountCard) {
    val form = AccountInputDialog.Builder(this).rename(account.accountName).build()
    if (AccountInputDialog.RESULT_CONFIRMED == form.await() && form.accountName != account.accountName) {
      val message = getString(R.string.account_rename_confirm_body, account.accountName, form.accountName)
      if (confirm(R.string.account_rename_confirm_title, message, R.string.account_rename)) {
        viewModel.rename(account.id, form.accountName)
      }
    }
  }

  private fun accountLabel(account: AccountCard): String =
    if (account.issuer.isEmpty()) {
      account.accountName
    } else {
      getString(R.string.account_label, account.accountName, account.issuer)
    }

  private fun showShortMessage(@StringRes message: Int) {
    Snackbar.make(binding.content, message, Snackbar.LENGTH_SHORT).show()
  }

  private suspend fun confirm(@StringRes title: Int, message: String, @StringRes positiveAction: Int): Boolean {
    var confirmed = false
    MaterialAlertDialogBuilder(this)
      .setTitle(title)
      .setMessage(message)
      .setNegativeButton(R.string.cancel, null)
      .setPositiveButton(positiveAction) { _, _ -> confirmed = true }
      .create()
      .awaitDismissal()
    return confirmed
  }

  private suspend fun showMessage(@StringRes title: Int, @StringRes message: Int) {
    MaterialAlertDialogBuilder(this)
      .setTitle(title)
      .setMessage(message)
      .setPositiveButton(R.string.close, null)
      .create()
      .awaitDismissal()
  }

  private suspend fun showAbout() {
    val builder = MaterialAlertDialogBuilder(this)
    val content = DialogAboutBinding.inflate(LayoutInflater.from(builder.context))
    val email = getString(R.string.about_contact_email)
    val repositoryURL = getString(R.string.about_repository_url)
    val message = SpannableString(getString(R.string.about_body, BuildConfig.VERSION_NAME, email, repositoryURL)).apply {
      addAboutLink(email, Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", email, null)), R.string.about_email_app_unavailable)
      addAboutLink(repositoryURL, Intent(Intent.ACTION_VIEW, Uri.parse(repositoryURL)), R.string.about_browser_unavailable)
    }
    content.aboutMessage.apply {
      this.text = message
      this.movementMethod = LinkMovementMethod.getInstance()
    }
    builder
      .setTitle(R.string.about)
      .setIcon(R.drawable.ic_mfa_logo)
      .setView(content.root)
      .setPositiveButton(R.string.close, null)
      .create()
      .awaitDismissal()
  }

  private fun SpannableString.addAboutLink(label: String, intent: Intent, @StringRes unavailableMessage: Int) {
    val start = indexOf(label)
    if (0 > start) {
      return
    }
    val link = object : ClickableSpan() {
      override fun onClick(widget: View) {
        try {
          widget.context.startActivity(intent)
        } catch (x: Throwable) {
          if (x !is ActivityNotFoundException && x !is SecurityException) {
            throw x
          }
          Toast.makeText(widget.context, unavailableMessage, Toast.LENGTH_SHORT).show()
        }
      }
    }
    setSpan(link, start, start + label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
  }

  private fun withDialog(block: suspend () -> Unit) {
    if (dialogJob?.isActive ?: false) {
      return
    }
    dialogJob = lifecycleScope.launch { block() }
  }
}
