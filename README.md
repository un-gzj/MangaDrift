# 漫译球 · MangaDrift

**Android 离线漫画翻译悬浮窗 · 边滑边译，不上传画面**

[![License: MIT](https://img.shields.io/badge/License-MIT-2f7d67.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-2f7d67.svg)](app/build.gradle)
[![Release](https://img.shields.io/github/v/release/un-gzj/MangaDrift)](https://github.com/un-gzj/MangaDrift/releases/latest)

面向 Android 的本地漫画翻译悬浮窗。没有后台服务器、订阅、账号、API 密钥、广告或分析 SDK。安装包自带识别和翻译模型。**运行时不需要网络**。应用代码为 MIT 许可，依赖项和模型分别遵循各自许可，详情在 `app/src/main/assets/licenses/`。

## 下载

- **[下载 Android 安装包 MangaDrift-1.0.0.apk（约 263 MB）](https://github.com/un-gzj/MangaDrift/releases/download/v1.0.0/MangaDrift-1.0.0.apk)**
- [查看全部发行版](https://github.com/un-gzj/MangaDrift/releases)
- [图文安装与使用指南](docs/guide.html)（下载后可双击在浏览器打开）

APK 是正式签名的 Release 版本，`arm64-v8a` 真机与 `x86_64` 模拟器均可安装。APK 内含完整识别和翻译模型，无需另外下载模型。浏览器会显示原始文件；若被浏览器改名，请确认扩展名为 `.apk`。

APK 的 SHA-256：

```text
2aedcce6bc624fe7ec14e6653d765e9419170815bc2bf2f5adb2fa3f24d473dc
```

Windows 校验示例：

```powershell
Get-FileHash .\MangaDrift-1.0.0.apk -Algorithm SHA256
```

> 本项目是 Android 版本，不是原生鸿蒙应用。HarmonyOS 7 设备不能据此保证安装 Android APK；请先确认设备支持 Android 应用后再下载。

## 演示

以下截图来自 Android 15 x86_64 模拟器中实际安装运行的 1.0.0 签名构建，不是设计稿。

<p>
  <img src="docs/screenshots/home.png" width="260" alt="漫译球首页与离线模型加载界面">
  <img src="docs/screenshots/translate.png" width="260" alt="漫画猫咪试读页与翻译悬浮层">
</p>

[查看实际滚动演示视频](docs/demo.mp4)。视频保留实际时间，没有加速。模拟器在录屏叠加识别负载下存在明显掉帧；演示用于展示交互，不代表实体手机的性能。

## 使用

1. 支持 64 位 Android（arm64-v8a 或 x86_64），最低 Android 8.0 / API 26。需要支持 WebAssembly SIMD 的较新 Android System WebView 和可用的系统屏幕共享。建议在近期 64 位手机上使用，内存有限时关闭其它大型应用。不是 iOS 或纯鸿蒙原生安装包。
2. 打开应用，先选漫画原文（日语、韩语或英语），再选译文（简体中文、英语、西班牙语或法语）。同一语言不作翻译。日、韩语翻成非英语目标时经英语中转。先选「均衡」；细小对白可用「精细」。
3. 点「开启悬浮翻译」。在系统里为漫译球打开「显示在其他应用上层」，返回。允许通知后可通过通知栏控制。选择屏幕共享范围时，优先只共享漫画应用。在不支持单应用共享的设备上，可选择整个屏幕，阅读之外务必及时停止。
4. 离开设置页，回到共享的漫画。首次加载模型要等几秒，绿色表示翻译服务就绪。轻点球暂停/继续，拖动换位置，长按隐藏同时暂停。从通知栏点「显示并继续」，或回到漫译球点「找回悬浮球」。回到设置页会临时收起球与译文；若只共享单个应用，回到该应用才恢复显示。
5. 读完选择「结束共享」；**仅暂停或隐藏不等于撤销共享授权**。停止后再次启动必须重新授权。试读时可选整屏共享，然后在首页打开试读漫画；其对白绘制在画布上，和外部阅读器走同一条识别链路。首页的示意图则固定展示日语译中文例句。

## 特性一览

- **悬浮球控制**：点按暂停或继续，拖动换位置，长按隐藏并暂停；可从通知栏或应用找回。
- **连续画面处理**：识别和翻译异步执行，画面保持可滚动；只保存最新内存帧，不把漫画替换为静态截图。
- **本地 OCR**：日语横排和竖排、韩语、英语；包含 RapidOCR / PaddleOCR 的 ONNX 模型。
- **本地翻译**：日语、韩语、英语译成简体中文、英语、西班牙语或法语；日语、韩语翻成非英语目标时经英语中转。
- **可选模式**：均衡（滑动优先）或精细（更多小字），三档译文字号。
- **隐私优先**：没有 `INTERNET` 权限，不上传画面，不保存截图或录屏，不申请无障碍、相机、麦克风或文件权限。
- **原创试读**：自带猫咪漫画用于验证识别、翻译、悬浮和滚动，不包含第三方漫画资源。

## 安装包权限说明

- **显示在其他应用上层**：绘制悬浮球和译文层。
- **通知与前台服务**：维持屏幕共享会话，并提供暂停、隐藏、结束入口。
- **屏幕共享授权**：由 Android 系统逐次询问；优先只共享漫画阅读器。隐藏或暂停不会撤销授权，点击「结束共享」才会停止。

整屏共享时，屏幕上其他可见内容也可能进入内存帧，请勿在支付、输入密码或查看私人信息时开启。受保护窗口、禁止录屏或禁止悬浮的应用可能无法识别。

## 实现与取舍

- `ReaderService`：用户授权后开启 mediaProjection 前台服务，不使用无障碍、输入模拟、设备管理或 root。服务和试读 Activity 不向外部应用开放。暂停时断开虚拟显示的 Surface；监听系统停止、屏幕关闭、任务移除，结束时释放投影和推理资源。
- `Stream`、`Motion`：通过 ImageReader 读取最新内存帧，不把帧存盘或替换阅读器界面。对有纹理的扫描行先局部搜索、再宽范围校准，累加内容的纵向位移。识字与屏幕更新异步。OCR 一次只跑一个任务，跟不上时舍弃中间状态，下一次直接识别最新画面。滑动时跳过已跟踪的对白，停稳后复查。检测到明显切页时清除锚点和失效任务。
- `OcrEngine`：使用 ONNX Runtime 运行 RapidOCR 发布的 PaddleOCR 模型。检测为 PP-OCRv5，日语为 PP-OCRv5，英语、韩语为 PP-OCRv4。灰度采样、连通域、CTC 解码，日语竖排逆时针转正，同组竖列从右向左合并。文字和裁切特征只在内存缓存。
- `Translator`、`translate.js`：由仅允许固定本地资源的 WebView 在独立渲染环境中运行 Mozilla Bergamot WASM。应用未申请 INTERNET 权限，不将图片传给 WebView，不暴露 Java bridge。仅提交当前可见、尚未翻译的文本；翻译结果按原文匹配到当前文档坐标，而不是覆盖旧画面的屏幕坐标。
- `Overlay`：悬浮球只占自己的触摸区域。译文层为不可触摸的半透明窗口，遵守 Android 对穿透触摸的不透明度限制；在整屏模式下根据色标屏蔽已叠加的字幕区域，减少重复识别。优先选单应用共享可进一步避免回读。应用设置页不显示译文。
- `ComicArt`、`SampleActivity`：本项目原创的猫咪试读漫画。可从同一位置切换原文语言，对照测试。不是预填翻译结果。

本应用采用连续屏幕帧和异步翻译，不是锁住画面后展示静态截图。它**不是零延迟或逐帧重新翻译**。首条对白、密集分镜、连续快速滑动、缩放、左右翻页、浮动工具栏、分屏、花字及手写体均可能导致漏译、错译、短暂偏移或等待；英语中转也会损失语气。页内静态文字、应用菜单也有可能被识别。无法读取版权保护/安全窗口或禁止其他应用悬浮的页面；不会尝试绕过限制。整屏共享会处理屏幕上包括通知在内的可见内容，请勿在支付、输入密码或查看私人信息时启用。

## 已验证范围与已知问题

- 1.0.0 的已签名测试构建已在 Android 15 x86_64 模拟器上安装运行。GitHub Release 附件由同一份源码、模型和发布签名证书在 GitHub Actions 中重新构建，并通过签名方案 v2/v3 和 16 KB 对齐检查；该云端重建包没有再次在模拟器中安装复测。
- 8 项 JVM 自动测试全部通过，覆盖纵向与反向滚动、遮罩、静态白页、切页清除、日语竖列合并、界面噪声、异步坐标换算、滚动中的半截竖列过滤。
- 实测过应用内日文试读漫画的滚动、暂停、隐藏、通知恢复、结束共享和锁屏清理；只共享系统相册时测试过英语与韩语图片；最终构建也验证了日语横排和竖排。
- 韩语天气句测试出现过误译；花字、特殊字体、密集分镜和快速滑动仍是难点。
- 同步录屏的 Android 渲染统计把 466 帧中的 308 帧标为未按时呈现，帧耗时中位数 38 ms。这是模拟器、试读页、叠加层和录屏的综合负载，不能直接推算某款手机的帧率。
- 尚未在实体 Android 手机上完成真机测试，也未逐一验证主流漫画阅读器。请先用试读漫画测试，再用于自己的阅读流程。

## 从源码构建

本仓库已包含 22 份引擎和模型资源，克隆后即可离线校验模型。使用 JDK 17、Android SDK Platform 35、Build Tools 35.0.0，`ANDROID_HOME` 指向 SDK。项目锁定 Gradle 8.11.1（含发行包校验）、Android Gradle Plugin 8.9.2、ONNX Runtime Android 1.22.0。首次构建需联网获取 Gradle 和 Maven 依赖；运行时不联网。

```powershell
# Windows PowerShell，在项目根目录
python verify-models.py
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
# 可安装的本地调试版位于 app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat :app:assembleRelease
# 自行发布请用自己的 Android 签名密钥签名，不要把私钥放进源码库。
```

Linux/macOS：`chmod +x gradlew` 后以 `./gradlew` 替换 `gradlew.bat`。项目不含发布用签名密钥；Release 附件使用发布者自己的私钥签名，无法从源码重建出同一签名身份。若要让自编译版本覆盖官方安装，需要使用自己的签名；包名相同但签名不同会造成安装冲突，需先卸载已装版本（会清除本地选项），或者自行调整 `applicationId`。

`MODEL_SOURCES.json` 记录每份内置资源的下载来源、原始 SHA-256 与必要的压缩说明。`verify-models.py` 用 Python 标准库离线检查每份文件。`test-translation.cjs` 供支持 WASM SIMD 的 Node.js 运行离线翻译回归，例如：

```sh
node test-translation.cjs ja zh
node test-translation.cjs ko zh
node test-translation.cjs en zh
node test-translation.cjs ja en
node test-translation.cjs en es
node test-translation.cjs en fr
```

## 复测清单

- 运行 `:app:testDebugUnitTest`，8 项测试覆盖纵向滚动及反向与行步长、遮罩、静态白页、切页、日文竖列合并、界面噪声、异步期间坐标换算和滚动中半截竖列的过滤。
- 在实际手机开启共享，先观察首个译文，再慢滑、快滑和反向拖动。始终应能继续触摸阅读器。点球后应只见原图；长按后球和译文一起消失；通知或设置页可恢复。系统结束共享后不应再有球或字幕。
- 在旧 WebView 上若出现引擎初始化提示，先更新系统 WebView 组件。后台被厂商省电策略中断时，重新打开应用并授权。单个受保护的漫画页面黑屏不代表所有页面都无法识别，可用试读页做对照。

## 使用边界与许可证

本项目是一般用途的本地漫画文字识别与翻译工具，不包含漫画下载资源，不提供破解 DRM、绕过付费墙或访问未授权内容的功能。请仅处理你有权访问的内容。

- 应用源码、界面绘制和原创试读漫画：**MIT**，见 [LICENSE](LICENSE)。
- RapidOCR / PaddleOCR 模型与 ONNX Runtime：**Apache-2.0 / MIT**，详见 `app/src/main/assets/licenses/`。
- Mozilla Firefox Translations / Bergamot 引擎与模型文件：**MPL-2.0**，详见 `app/src/main/assets/licenses/MPL-2.0.txt` 和 `NOTICE.txt`。
- 每份内置资源的来源、原始 SHA-256 与压缩说明见 [MODEL_SOURCES.json](MODEL_SOURCES.json)。

第三方组件和模型不因本项目采用 MIT 许可而重新授权；再分发时请保留相应许可证和声明，并遵守 MPL-2.0 对覆盖文件的源码提供要求。

官方接口与上游项目（供维护者查阅）：

- https://developer.android.com/media/grow/media-projection
- https://developer.android.com/reference/android/view/WindowManager.LayoutParams
- https://developer.android.com/develop/ui/views/layout/webapps/load-local-content
- https://github.com/RapidAI/RapidOCR
- https://github.com/microsoft/onnxruntime/tree/v1.22.0
- https://github.com/mozilla/translations
- https://github.com/mozilla-firefox/firefox/tree/main/toolkit/components/translations

