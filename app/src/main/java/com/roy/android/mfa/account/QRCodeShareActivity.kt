package com.roy.android.mfa.account

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.R as AppCompatR
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.roy.android.mfa.R
import com.roy.android.mfa.common.BaseActivity
import com.roy.android.mfa.common.utils.copySensitiveText
import com.roy.android.mfa.databinding.ActivityQrCodeShareBinding
import com.roy.android.mfa.theme.MFATheme
import kotlinx.coroutines.launch

class QRCodeShareActivity : BaseActivity<QRCodeShareViewModel, ActivityQrCodeShareBinding>() {
  companion object {
    private const val EXTRA_ACCOUNT_ID = "qr_share_account_id"

    fun createIntent(context: Context, accountId: String): Intent =
      Intent(context, QRCodeShareActivity::class.java).putExtra(EXTRA_ACCOUNT_ID, accountId)
  }

  override val bindingLayoutId = R.layout.activity_qr_code_share
  override val modelClass = QRCodeShareViewModel::class.java

  private val storagePermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    viewModel.onSavePermissionResult(granted)
  }

  override fun bindViewModel(binding: ActivityQrCodeShareBinding, viewModel: QRCodeShareViewModel) {
    binding.vm = viewModel
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    MFATheme.apply(this)
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    configureInsets()
    binding.let { views ->
      views.qrShareToolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
      views.qrShareCopySecret.setOnClickListener { copySecret() }
      views.qrShareSave.setOnClickListener { saveToGallery() }
      views.qrShareContent.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
        val availableHeight = bottom - top - views.qrShareContent.getChildAt(0).paddingTop
        if (0 < availableHeight) {
          views.qrShareImage.let { image ->
            val maxHeight = minOf(image.maxWidth, availableHeight)
            if (maxHeight != image.maxHeight) {
              image.maxHeight = maxHeight
              image.requestLayout()
            }
          }
        }
      }
    }
    observeState()
    val primaryColor = MaterialColors.getColor(this, AppCompatR.attr.colorPrimary, Color.BLACK)
    viewModel.load(intent.getStringExtra(EXTRA_ACCOUNT_ID), primaryColor)
  }

  private fun configureInsets() {
    WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = MFATheme.usesDarkStatusIcons(this)
    binding.let { views ->
      ViewCompat.setOnApplyWindowInsetsListener(views.root) { view, insets ->
        val unsafe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        view.updatePadding(left = unsafe.left, right = unsafe.right, bottom = unsafe.bottom)
        views.qrShareToolbarContainer.updatePadding(top = unsafe.top)
        insets
      }
      ViewCompat.requestApplyInsets(views.root)
    }
  }

  private fun observeState() {
    lifecycleScope.launch {
      repeatOnLifecycle(Lifecycle.State.STARTED) {
        launch { viewModel.state.collect { showState(it) } }
        launch {
          viewModel.messages.collect {
            Snackbar.make(binding.root, it, Snackbar.LENGTH_SHORT).show()
          }
        }
      }
    }
  }

  private fun showState(state: QRCodeShareViewModel.State) {
    val data = (state as? QRCodeShareViewModel.State.Ready)?.data
    binding.let { views ->
      views.qrShareContent.isVisible = null != data
      views.qrShareActions.isVisible = null != data
      views.qrShareLoading.isVisible = QRCodeShareViewModel.State.Loading == state
      views.qrShareError.isVisible = QRCodeShareViewModel.State.Error == state
      data?.let {
        views.qrShareImage.setImageDrawable(BitmapDrawable(resources, it.bitmap).apply {
          setFilterBitmap(false)
        })
        views.qrShareAccount.text = it.accountName
        views.qrShareIssuer.text = it.issuer.ifBlank { getString(R.string.qr_share_no_issuer) }
        views.qrShareSecret.text = it.secretBase32
      }
    }
  }

  private fun copySecret() {
    val ready = viewModel.state.value as? QRCodeShareViewModel.State.Ready ?: return
    val copied = copySensitiveText(getString(R.string.account_secret), ready.data.secretBase32)
    val message = if (copied) R.string.qr_share_secret_copied else R.string.qr_share_secret_copy_failed
    Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
  }

  private fun saveToGallery() {
    if (!viewModel.beginSave()) {
      return
    }
    if (Build.VERSION_CODES.P >= Build.VERSION.SDK_INT &&
      PackageManager.PERMISSION_GRANTED != ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    ) {
      storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    } else {
      viewModel.onSavePermissionResult(true)
    }
  }
}
