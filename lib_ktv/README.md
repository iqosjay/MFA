# lib_ktv

本目录是 [Reader 的 Kotlin Traditional View 容器](https://github.com/iqosjay/Reader/tree/main/lib_ktv) 的独立副本，最低支持 Android 7.0。源码和测试均在当前仓库内，构建 MFA 不需要 Reader 的工作区。

## 页面栈

[LauncherActivity](../app/src/main/java/com/roy/android/mfa/LauncherActivity.kt) 持有唯一的安全窗口。系统返回交给 `ActivityLayout.onBackPressed()`，转场中自动拦截重复返回。首页优先收起展开的悬浮菜单，再按系统默认行为退出。

[BaseActivity](../app/src/main/java/com/roy/android/mfa/common/BaseActivity.kt) 基于 `VirtualActivity` 连接 MVVM 和 DataBinding。每个栈项通过 `retained` 独立持有 `ViewModelStore`。旋转后复用模型并重新挂载页面，出栈动画结束后释放模型。界面订阅、相机和外部权限回调按 `viewLifecycleOwner` 管理。

## 恢复与权限

[MFARoutes](../app/src/main/java/com/roy/android/mfa/MFARoutes.kt) 为账户首页、扫码、二维码分享、主题四个页面提供稳定路由。二维码分享只传账户 ID，扫码结果经 `navigator.pop(account)` 在内存里交给首页。密钥不进入 Intent 或保存页面栈的 Bundle。未接受隐私政策时仅显示首页和同意对话框。

新增虚拟页应在路由表登记稳定标识并验证参数。系统授权与相册选择在 `onInitialize()` 中调用 `registerResult`，每个请求名称在当前栈项中唯一。需要页面处于前台才能完成的操作应在 `RESUMED` 期间执行。
