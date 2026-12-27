package com.roy.android.mfa.scanner

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import com.roy.android.mfa.R
import com.roy.android.mfa.common.BaseActivity
import com.roy.android.mfa.databinding.ActivityScannerBinding
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class ScannerActivity : BaseActivity<ScannerViewModel, ActivityScannerBinding>() {
  override val bindingLayoutId = R.layout.activity_scanner
  override val modelClass = ScannerViewModel::class.java

  override fun bindViewModel(binding: ActivityScannerBinding, viewModel: ScannerViewModel) {
    binding.vm = viewModel
  }

  private val analysisExecutor = Executors.newSingleThreadExecutor()
  private var imageAnalysis: ImageAnalysis? = null
  private var cameraRequested = false
  private val torch = TorchDrawable()
  private var torchCamera: Camera? = null
  private var torchSwitching = false

  private lateinit var permissionLauncher: ActivityResultLauncher<String>
  private lateinit var galleryLauncher: ActivityResultLauncher<PickVisualMediaRequest>
  private var permissionRequested = false

  override fun onInitialize() {
    permissionRequested = savedPageState?.getBoolean(PERMISSION_REQUESTED) ?: false
    permissionLauncher = registerResult("camera", ActivityResultContracts.RequestPermission()) { granted ->
      if (granted) {
        startCamera()
      } else {
        viewModel.showMessage(R.string.scanner_message_permission_denied)
      }
    }
    galleryLauncher = registerResult("gallery", ActivityResultContracts.PickVisualMedia(), viewModel::onGallerySelection)
    configureInsets()

    binding.let { views ->
      views.scannerToolbar.let { toolbar ->
        toolbar.setNavigationOnClickListener { onBackPressed() }
        toolbar.setOnMenuItemClickListener { item ->
          if (R.id.scanner_menu_gallery != item.itemId) {
            return@setOnMenuItemClickListener false
          }
          openGallery()
          true
        }
      }
      views.scannerTorch.let {
        it.setImageDrawable(torch)
        it.setOnClickListener { toggleTorch() }
      }
      views.scannerPreview.previewStreamState.observe(viewLifecycleOwner) { state ->
        views.scannerGuide.setStreaming(PreviewView.StreamState.STREAMING == state)
      }
    }

    viewLifecycleOwner.lifecycleScope.launch {
      viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        launch {
          viewModel.account.collect { account ->
            if (null != account) {
              // Resume may deliver an already decoded result during KTV's lifecycle dispatch.
              // Navigate on the next turn and keep the secret out of intents and saved state.
              binding.root.post {
                if (isResumed) {
                  navigator.pop(account)
                }
              }
            }
          }
        }
        launch {
          val galleryItem = binding.scannerToolbar.menu.findItem(R.id.scanner_menu_gallery)
          viewModel.galleryActive.collect { active -> galleryItem.isEnabled = !active }
        }
        launch {
          viewModel.galleryFeedback.collect { message ->
            Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
          }
        }
      }
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    outState.putBoolean(PERMISSION_REQUESTED, permissionRequested)
  }

  override fun onResume() {
    if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
      viewModel.showMessage(R.string.scanner_message_camera_unavailable)
    } else if (PackageManager.PERMISSION_GRANTED == ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)) {
      startCamera()
    } else if (!permissionRequested) {
      permissionRequested = true
      permissionLauncher.launch(Manifest.permission.CAMERA)
    } else {
      viewModel.showMessage(R.string.scanner_message_permission_denied)
    }
  }

  private fun openGallery() {
    if (!viewModel.beginGallerySelection()) {
      return
    }
    try {
      galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    } catch (x: Throwable) {
      viewModel.onGallerySelection(null)
      if (x !is ActivityNotFoundException) {
        throw x
      }
      Snackbar.make(binding.root, R.string.scanner_gallery_open_error, Snackbar.LENGTH_SHORT).show()
    }
  }

  override fun onPause() {
    torchCamera?.let { camera ->
      if (torchSwitching || TorchState.ON == camera.cameraInfo.torchState.value) {
        camera.cameraControl.enableTorch(false)
      }
    }
    super.onPause()
  }

  override fun onDestroy() {
    torch.jumpToCurrentState()
    torchCamera = null
    imageAnalysis?.clearAnalyzer()
    analysisExecutor.shutdown()
    super.onDestroy()
  }

  private fun configureInsets() {
    binding.let { views ->
      ViewCompat.setOnApplyWindowInsetsListener(views.root) { view, insets ->
        val unsafe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        view.setPadding(unsafe.left, 0, unsafe.right, unsafe.bottom)
        views.scannerToolbarContainer.setPadding(0, unsafe.top, 0, 0)
        insets
      }
      ViewCompat.requestApplyInsets(views.root)
    }
  }

  private fun startCamera() {
    if (cameraRequested) {
      return
    }
    cameraRequested = true
    viewModel.showMessage(R.string.scanner_message_ready)
    viewLifecycleOwner.lifecycleScope.launch {
      try {
        val provider = ProcessCameraProvider.awaitInstance(context.applicationContext)
        if (host.isFinishing || Lifecycle.State.DESTROYED == viewLifecycleOwner.lifecycle.currentState) {
          return@launch
        }
        val backCamera = CameraSelector.DEFAULT_BACK_CAMERA
        val frontCamera = CameraSelector.DEFAULT_FRONT_CAMERA
        val selector = when {
          provider.hasCamera(backCamera)  -> backCamera
          provider.hasCamera(frontCamera) -> frontCamera
          else                            -> {
            viewModel.showMessage(R.string.scanner_message_camera_unavailable)
            return@launch
          }
        }

        val preview = Preview.Builder().build().also {
          it.setSurfaceProvider(binding.scannerPreview.surfaceProvider)
        }
        val analysis = ImageAnalysis.Builder()
          .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
          .build()
          .also {
            it.setAnalyzer(analysisExecutor, QrAnalyzer().apply { this.onDecoded = viewModel::onQrDecoded })
          }
        imageAnalysis = analysis
        observeCamera(provider.bindToLifecycle(viewLifecycleOwner, selector, preview, analysis))
      } catch (x: Throwable) {
        if (x is CancellationException || x is Error) {
          throw x
        }
        imageAnalysis?.clearAnalyzer()
        viewModel.showMessage(R.string.scanner_message_camera_unavailable)
      }
    }
  }

  private fun observeCamera(camera: Camera) {
    camera.cameraInfo.let { info ->
      if (info.hasFlashUnit()) {
        torchCamera = camera
        info.torchState.observe(viewLifecycleOwner) { updateTorchAction() }
        updateTorchAction()
      }
      info.cameraState.observe(viewLifecycleOwner) { state ->
        updateTorchAction()
        if (null != state.error) {
          viewModel.showMessage(R.string.scanner_message_camera_unavailable)
        } else if (getString(R.string.scanner_message_camera_unavailable) == viewModel.message.value) {
          viewModel.showMessage(R.string.scanner_message_ready)
        }
      }
    }
  }

  private fun updateTorchAction() {
    val info = torchCamera?.cameraInfo ?: return
    val torchOn = TorchState.ON == info.torchState.value
    val title = if (torchOn) {
      R.string.scanner_torch_off
    } else {
      R.string.scanner_torch_on
    }
    binding.scannerTorch.let {
      it.isVisible = true
      it.isEnabled = !torchSwitching && CameraState.Type.OPEN == info.cameraState.value?.type
      it.isSelected = torchOn
      torch.show(torchOn, it.isShown && binding.scannerGuide.animationsEnabled())
      it.contentDescription = getString(title)
    }
  }

  private fun toggleTorch() {
    val camera = torchCamera ?: return
    val info = camera.cameraInfo
    if (torchSwitching || CameraState.Type.OPEN != info.cameraState.value?.type) {
      return
    }
    val enable = TorchState.ON != info.torchState.value
    torchSwitching = true
    updateTorchAction()
    viewLifecycleOwner.lifecycleScope.launch {
      try {
        camera.cameraControl.enableTorch(enable).await()
      } catch (x: Throwable) {
        if (x is CancellationException || x is Error) {
          throw x
        }
        if (!host.isFinishing && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
          Snackbar.make(binding.root, R.string.scanner_torch_error, Snackbar.LENGTH_SHORT).show()
        }
      } finally {
        torchSwitching = false
        if (!host.isFinishing && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
          updateTorchAction()
        }
      }
    }
  }

  private companion object {
    const val PERMISSION_REQUESTED = "camera_requested"
  }
}
