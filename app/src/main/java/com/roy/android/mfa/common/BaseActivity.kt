package com.roy.android.mfa.common

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.databinding.DataBindingUtil
import androidx.databinding.ViewDataBinding
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider

abstract class BaseActivity<VM : ViewModel, Binding : ViewDataBinding> : AppCompatActivity() {
  protected abstract val bindingLayoutId: Int
  protected abstract val modelClass: Class<VM>
  protected abstract fun bindViewModel(binding: Binding, viewModel: VM)
  protected lateinit var binding: Binding
    private set
  protected lateinit var viewModel: VM
    private set

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    viewModel = ViewModelProvider(this)[modelClass]
    binding = DataBindingUtil.setContentView(this, bindingLayoutId)
    binding.let {
      it.lifecycleOwner = this
      bindViewModel(it, viewModel)
      it.executePendingBindings()
    }
  }

  override fun onDestroy() {
    binding.unbind()
    super.onDestroy()
  }
}
