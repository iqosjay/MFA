package com.roy.android.mfa.account

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.roy.android.mfa.R
import com.roy.android.mfa.common.BaseActivity
import com.roy.android.mfa.common.utils.copySensitiveText
import com.roy.android.mfa.common.utils.dpi
import com.roy.android.mfa.databinding.ActivityQrCodeShareBinding
import kotlinx.coroutines.launch

class QRCodeShareActivity(private val accountId: String) :
  BaseActivity<QRCodeShareViewModel, ActivityQrCodeShareBinding>(Bundle().apply { this.putString(ACCOUNT_ID, accountId) }) {
  internal companion object {
    const val ACCOUNT_ID = "account_id"
  }

  override val bindingLayoutId = R.layout.activity_qr_code_share
  override val modelClass = QRCodeShareViewModel::class.java

  private lateinit var storagePermissionLauncher: ActivityResultLauncher<String>

  override fun bindViewModel(binding: ActivityQrCodeShareBinding, viewModel: QRCodeShareViewModel) {
    binding.vm = viewModel
  }

  override fun onInitialize() {
    storagePermissionLauncher = registerResult("storage", ActivityResultContracts.RequestPermission(), viewModel::onSavePermissionResult)
    configureInsets()
    binding.let { views ->
      views.qrShareToolbar.setNavigationOnClickListener { onBackPressed() }
      views.qrShareCopySecret.setOnClickListener { copySecret() }
      views.qrShareSave.setOnClickListener { saveToGallery() }
      views.qrShareContent.addOnLayoutChangeListener { content, left, top, right, bottom, _, _, _, _ ->
        val side = maxOf(0, (right - left - 600.dpi) / 2)
        if (side != content.paddingLeft) {
          content.updatePadding(left = side, right = side)
          views.qrShareActions.updatePadding(left = side + 16.dpi, right = side + 16.dpi)
        }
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
    viewModel.load(accountId, themedContext.colors.primary)
  }

  private fun configureInsets() {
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
    viewLifecycleOwner.lifecycleScope.launch {
      viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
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
    val copied = context.copySensitiveText(getString(R.string.account_secret), ready.data.secretBase32)
    val message = if (copied) R.string.qr_share_secret_copied else R.string.qr_share_secret_copy_failed
    Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
  }

  private fun saveToGallery() {
    if (!viewModel.beginSave()) {
      return
    }
    if (Build.VERSION_CODES.P >= Build.VERSION.SDK_INT &&
      PackageManager.PERMISSION_GRANTED != ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    ) {
      storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    } else {
      viewModel.onSavePermissionResult(true)
    }
  }
}
