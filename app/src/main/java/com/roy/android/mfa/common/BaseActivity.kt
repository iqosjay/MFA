package com.roy.android.mfa.common

import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.annotation.StringRes
import androidx.databinding.DataBindingUtil
import androidx.databinding.ViewDataBinding
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import com.roy.android.mfa.LauncherActivity
import com.roy.android.mfa.theme.MFATheme
import lib.roy.android.ktv.base.VirtualActivity

abstract class BaseActivity<VM : ViewModel, Binding : ViewDataBinding>(args: Bundle = Bundle.EMPTY) : VirtualActivity(args) {
  protected abstract val bindingLayoutId: Int
  protected abstract val modelClass: Class<VM>
  protected abstract fun bindViewModel(binding: Binding, viewModel: VM)
  protected val host get() = context as LauncherActivity
  protected lateinit var binding: Binding
    private set
  protected lateinit var viewModel: VM
    private set
  protected lateinit var stage: FrameLayout
    private set
  internal lateinit var themedContext: MFATheme
    private set

  final override fun onCreate() {
    val owner = retained { PageModels() }
    val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(host.application)
    viewModel = ViewModelProvider(owner, factory)[modelClass]
    stage = FrameLayout(context)
    stage.setViewTreeViewModelStoreOwner(owner)
    setContentView(stage)
    mountContent()
  }

  // Keep one root for navigation and the reveal. Resolve all children against the same palette.
  protected fun mountContent() {
    if (::binding.isInitialized) {
      binding.unbind()
      stage.removeView(binding.root)
    }
    themedContext = MFATheme(context)
    val colors = themedContext.colors
    host.applySystemBars(colors.dark)
    stage.setBackgroundColor(colors.surface)
    val inflater = host.layoutInflater.cloneInContext(themedContext)
    binding = DataBindingUtil.inflate(inflater, bindingLayoutId, stage, false)
    binding.let {
      it.lifecycleOwner = viewLifecycleOwner
      bindViewModel(it, viewModel)
      it.executePendingBindings()
      stage.addView(it.root)
    }
  }

  protected fun getString(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)

  // Stable per-entry keys deliver system results to the right page after rotation.
  protected fun <I, O> registerResult(
    name: String,
    contract: ActivityResultContract<I, O>,
    consume: (O) -> Unit
  ): ActivityResultLauncher<I> = host.activityResultRegistry.register("mfa.$pageId.$name", viewLifecycleOwner, contract, consume)

  override fun onDestroy() {
    binding.unbind()
    stage.setViewTreeViewModelStoreOwner(null)
    super.onDestroy()
  }

  // KTV retains this store through rotation and closes it after the final exit animation.
  private class PageModels : ViewModelStoreOwner, AutoCloseable {
    override val viewModelStore = ViewModelStore()
    override fun close() = viewModelStore.clear()
  }
}
