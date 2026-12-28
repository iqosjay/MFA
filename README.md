# MFA · 验证器

一个使用 Kotlin 和 Android 原生界面实现的离线 TOTP 验证器。添加账户后，应用会在设备上生成两步验证所需的一次性验证码。

**[下载 MFA 3.0.0（APK）](./app_3.0.0.apk?raw=true)** · Release · 7.90 MiB

适用于 Android 7.0（API 24）及以上版本。添加账户和生成验证码均可离线完成。

## 3.0.0 更新

从 1.0 升级时，请使用相同签名的 APK 直接覆盖安装。原有账户和排序会保留。请勿先卸载或清除应用数据，否则本机账户和密钥将被删除。旧版配色会重置为紫色，明暗模式默认跟随系统。

- 新图标 Timekey 用计时环和钥匙表示定时更新的验证码，支持自适应图标和系统主题图标。
- 界面采用 Material Design 3。首页按钮上滑隐藏、下滑恢复，轻点加号即可展开扫码和手动录入操作。
- 主题页支持浅色、跟随系统、深色三种模式。对勾使用 200 毫秒缩放动画。五套内置配色都提供浅色和深色方案，支持动态配色的 Android 12 及以上设备可跟随壁纸取色。
- 主题预览使用示例账户卡片和加号按钮展示首页配色，首页和预览中的账户卡片都增加了轻微阴影。
- 首页、扫描、二维码和主题页面通过同一个 Android 宿主中的 VirtualActivity 切换。工程自带独立的 `lib_ktv`。
- Release 的 `versionCode` 为 `3`，启用 R8 混淆、代码优化和资源缩减。

## 功能

- 支持多个账户，显示符合 RFC 6238 的 6 位验证码，每 30 秒刷新。账户卡片显示倒计时和进度，点击即可复制验证码。
- 支持使用相机扫描 `otpauth://totp/` 二维码、从相册选择二维码图片，以及手动录入 Base32 密钥。
- 可从账户卡片菜单重命名、删除账户或查看绑定二维码。二维码页面支持复制 Base32 密钥和将二维码保存到相册。
- 首次启动展示隐私政策，可选择「同意并继续」或「拒绝并退出」。

## 使用

1. 安装 APK，阅读首次启动时显示的隐私政策。
2. 在需要绑定的服务中开启两步验证并选择验证器应用。
3. 点击首页右下角的加号，选择「扫码」或「手动录入」。扫码页可使用相机，也可点击右上角的相册图标选图。手动录入时填写账户名和 Base32 密钥，发行方可留空。
4. 点击已添加的账户卡片复制当前验证码。在对应服务中输入验证码以完成绑定或验证。

更新已安装的同包名应用需要使用相同的签名。卸载应用会清除本机账户记录。

## 权限与隐私

相机权限用于识别二维码。通过相册图标选图时，应用只读取你选择的图片。Android 9（API 28）及以下版本需要存储权限才能将绑定二维码保存到相册。

账户保存在本机，验证密钥使用 AES-256-GCM 加密。应用不上传账户信息，并关闭了应用备份。主动保存到相册的二维码包含用于绑定的密钥，可在相册中单独删除。完整说明见应用内「隐私政策」。

## 源码结构

应用代码位于 `com.roy.android.mfa` 下，使用 Kotlin、原生 XML、DataBinding 和 MVVM。原生算法及数据库由 `lib_core` 提供。

| 模块或包 | 职责 |
| --- | --- |
| `app` 根包 | 首页、悬浮菜单、账户列表状态 |
| `app` 中的 `account` | 账户操作、倒计时控件、二维码展示与保存 |
| `app` 中的 `scanner` | CameraX 相机、相册选图、ZXing 二维码识别与绑定数据解析 |
| `app` 中的 `theme` | 外观模式、Material 3 配色与切换动画 |
| `app` 中的 `common` | 应用内共用的界面基类、弹窗及本机设置工具 |
| `lib_ktv` | 虚拟页面生命周期、导航栈与转场 |
| `lib_core` | JNI、Base32、HMAC-SHA1 TOTP、AES-256-GCM 和 SQLite |

## 构建

- Android SDK Platform 37。
- Gradle Wrapper 9.5、Android Gradle Plugin 9.3.3，Gradle Daemon 使用 JDK 25。
- Android NDK 28.2.13676358、CMake 3.22.1。
- Java 编译兼容级别为 11，原生模块使用 C++17。

在 Android Studio 中配置 SDK，或在本地 `local.properties` 中设置 `sdk.dir`，即可构建 Release。

### Windows PowerShell

```powershell
.\gradlew.bat :app:assembleRelease
Copy-Item app/build/outputs/apk/release/app-release.apk app_3.0.0.apk
```

### macOS / Linux

```bash
bash gradlew :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk app_3.0.0.apk
```

Gradle 产物位于 `app/build/outputs/apk/release/app-release.apk`，仓库根目录的 `app_3.0.0.apk` 为供下载的 Release 包。

R8 映射文件位于 `app/build/outputs/mapping/release/mapping.txt`。保留同一构建的映射文件可用于还原崩溃堆栈。原生接口和从 C++ 创建的账户对象由 [JNI 规则](lib_core/consumer-rules.pro) 保护。

当前下载包的 SHA-256 为 `500B03B753B8BFF4EDA993C3AC94538519454074FBFBEF60035633F22083E03D`。

## 公开签名

Debug 与 Release 共用 AutoClicker 的公开签名 `signing/roy_pub.jks`。签名参数直接写在 [Gradle 配置](app/build.gradle.kts) 中，使用工程内的相对路径。

## 开源与联系

- [GitHub 源码仓库](https://github.com/iqosjay/MFA)
- [联系邮箱](mailto:iqosjay@gmail.com)
- [GNU GPL v3.0 许可证](LICENSE)
- [原生第三方依赖说明](lib_core/src/main/cpp/third_party/README.md)
