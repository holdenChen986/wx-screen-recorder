# 微信录屏录音（WxScreenRec）— 项目 Wiki

> 每次会话开工先读本文件，有变更（架构、配置、坑点）后及时回写。
>
> **GitHub 仓库**：https://github.com/holdenChen986/wx-screen-recorder （分支 `main`，公开仓库）
> 推送方式：本机 Windows 凭据管理器已存 `git:https://github.com` 凭据（Git Credential Manager 自动认证）；Git 用 `D:\AndroidDev\tools\git\cmd\git.exe`，推送前清掉 `HTTP_PROXY/HTTPS_PROXY` 等代理变量。

## 1. 项目背景与目标

用户想在微信视频/语音通话时录制屏幕画面 + 双方声音。本工程是安卓版 MVP：

- 应用名：**微信录屏录音**，包名 `com.chenbc.wxscreenrec`
- 一键开始/停止录屏，输出 MP4（H.264 视频 + AAC 音频）到应用专属目录
- 通话时下拉通知栏即可停止；界面可回放/分享/删除录制文件
- 面向个人自用（debug 签名 APK，不涉及上架）

## 2. 可行性调研结论（2026-12 调研）

| 能力 | 结论 | 说明 |
|---|---|---|
| 录微信视频画面 | ✅ 可行 | `MediaProjection` 系统录屏授权，无需 root。前提：微信/系统未对该页面设 `FLAG_SECURE`；个别机型/版本若出现黑屏属于系统/微信禁止截屏，无法绕过，需实测 |
| 应用内录对方声音（系统内录） | ❌ 不可行 | Android 10+ 的 `AudioPlaybackCapture` 只覆盖 `USAGE_MEDIA/GAME/UNKNOWN`，**不包含通话语音流**（`USAGE_VOICE_COMMUNICATION`，需系统级 `CAPTURE_VOICE_COMMUNICATION_OUTPUT`）；Shizuku/scrcpy 走 shell uid 抓 `REMOTE_SUBMIX` 也拿不到 VoIP 通话流（scrcpy 明确不支持受保护音频流） |
| 麦克风外录双方声音 | ✅ 可行（需开免提） | 通话开扬声器，麦克风可同时录到对方外放声音 + 自己声音；戴耳机/蓝牙则录不到对方 |
| 通话中与微信并发用麦克风 | ⚠️ 需无障碍权限 | Android 10+ 麦克风共享优先级：特权应用（含**所有无障碍服务**）> 前台界面应用 > 后台应用；微信通话属于隐私敏感源且在前台，普通后台录音应用会被静音。**把录制服务声明为 `AccessibilityService` 并让用户在系统设置启用后，本应用成为特权应用，可与微信并发采集 MIC**（RootEncoder 官方 wiki 的并发录音方案） |
| 微信把麦克风占满时先开录屏再打视频 | ⚠️ 仅部分机型可行 | 不开启无障碍时，先录音再进微信通话，微信开始采集后本应用可能被系统静音（荣耀社区实测：微信通话中普通录音机无法抢占麦克风）；因此 UI 默认引导开启无障碍并发录音 |

**结论**：安卓版可做，方案 = `MediaProjection` 画面 + 麦克风外录（开免提）+ 无障碍并发录音；无法做到"无损内录对方声音"。实际效果与机型 ROM（MIUI/ColorOS/HarmonyOS/OriginOS 等）相关，需真机实测。

参考：
- Android 共享音频输入优先级：https://developer.android.com/media/platform/sharing-audio-input
- RootEncoder 并发录音（无障碍服务）方案：https://github.com/pedroSG94/RootEncoder/wiki/Recording-audio-while-other-app-use-the-microphone

## 3. 环境与版本

| 组件 | 版本 / 位置 |
|---|---|
| JDK | Temurin 17.0.21.1 → `D:\AndroidDev\jdk\jdk-17.0.21.1+2` |
| Android SDK | `D:\AndroidDev\sdk`（platforms;android-35、build-tools;35.0.0） |
| Gradle | 8.11.1 → `D:\AndroidDev\gradle\gradle-8.11.1\bin\gradle.bat` |
| 工程 ASCII 联接 | `D:\AndroidDev\wxrec` → `d:\TraeWorkspace\微信视频录屏录音`（构建走这个路径） |
| AGP / Kotlin | 8.7.3 / 2.0.21（含 compose 编译器插件） |
| Compose BOM | 2024.12.01（material3、ui、activity-compose 1.9.3、core-ktx 1.15.0、lifecycle-runtime-compose 2.8.7） |
| compileSdk / targetSdk / minSdk | 35 / 35 / 29（并发麦克风方案与前台服务类型要求 Android 10+） |

### 构建命令（已验证可用）

```powershell
$env:JAVA_HOME = "D:\AndroidDev\jdk\jdk-17.0.21.1+2"
$env:ANDROID_HOME = "D:\AndroidDev\sdk"
Remove-Item Env:HTTP_PROXY,Env:HTTPS_PROXY,Env:http_proxy,Env:https_proxy -ErrorAction SilentlyContinue
& "D:\AndroidDev\gradle\gradle-8.11.1\bin\gradle.bat" -p "D:\AndroidDev\wxrec" --console=plain :app:testDebugUnitTest :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`，已复制到 `dist/WxScreenRec-v1.0.0-debug.apk`（debug 签名，可直接 `adb install -r` 或传到手机安装）。

若联接丢失：`New-Item -ItemType Junction -Path "D:\AndroidDev\wxrec" -Target "d:\TraeWorkspace\微信视频录屏录音"`。

## 4. 架构与目录

```
app/src/main/java/com/chenbc/wxscreenrec/
  MainActivity.kt            Activity：权限申请、录屏授权、录制文件播放/分享/删除、状态订阅
  MainScreen.kt              Compose UI：状态卡片/开始停止、准备事项清单、说明、录制文件列表、确认弹窗
  ScreenRecordService.kt     前台服务（同时是 AccessibilityService）：MediaProjection + MediaRecorder 录制、通知栏停止
  RecordingUtils.kt          纯 Kotlin：分辨率缩放对齐16、码率、文件名、时长/大小格式化
  RecordingStore.kt          录制目录与文件列表（应用专属外部目录 Movies/records）
  RecordState.kt             录制状态 data class（StateFlow）
app/src/main/res/
  xml/accessibility_service.xml  无障碍服务声明（仅用于获得特权应用身份，不读取界面内容）
  xml/file_paths.xml             FileProvider 路径（Movies/ 与 files/）
  xml/data_extraction_rules.xml  禁止云备份/设备迁移
  drawable/ic_launcher_foreground.xml、ic_stat_rec.xml、ic_stat_stop.xml
  mipmap-anydpi-v26/ic_launcher*.xml 自适应图标
app/src/test/java/com/chenbc/wxscreenrec/RecordingUtilsTest.kt  7 个单元测试
docs/mockups/                  界面预览 HTML 源文件（style.css + 5 个页面）
docs/screenshots/              界面预览图 1080×2400（01-home / 02-recording / 03-dialog / 04-notification / 05-files）
dist/WxScreenRec-v1.0.0-debug.apk  交付 APK
README.md                      GitHub 首页说明（界面预览、使用步骤、权限、FAQ、构建、免责声明）
```

### 录制流程

1. 界面点「开始录制」→（未开无障碍并发录音时弹窗引导去开启，可"仍然开始"）→ 申请 `RECORD_AUDIO`（+ `POST_NOTIFICATIONS`）→ 系统录屏授权弹窗
2. `MainActivity` 用 `startForegroundService` 把授权结果传给 `ScreenRecordService`
3. 服务先 `startForeground`（类型 `mediaProjection|microphone`），再 `getMediaProjection` → 注册 `Callback` → 配置 `MediaRecorder(MIC + SURFACE, MPEG_4, H264 + AAC)` → `createVirtualDisplay` 输出到 `MediaRecorder.surface`
4. 录制中通知栏常驻（计时 + 停止按钮）；停止后 `MediaRecorder.stop` → 释放 VirtualDisplay/Projection → 状态回写 `StateFlow`
5. 文件保存为 `WxRec_yyyyMMdd_HHmmss.mp4`，路径 `/storage/emulated/0/Android/data/com.chenbc.wxscreenrec/files/Movies/records/`

### 关键配置

- 权限：`RECORD_AUDIO`、`POST_NOTIFICATIONS`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_MEDIA_PROJECTION`、`FOREGROUND_SERVICE_MICROPHONE`
- `ScreenRecordService`：`android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE"`、`foregroundServiceType="mediaProjection|microphone"`、intent-filter `android.accessibilityservice.AccessibilityService` + meta-data 指向 `@xml/accessibility_service`
- 分辨率：最长边 ≤1920，宽高对齐 16（`RecordingUtils.scaledSize`）；码率 `w*h*30/6` 限制 2~10Mbps；音频 AAC 48kHz 128kbps 单声道
- 音频源：`MediaRecorder.AudioSource.MIC`（不要用 `VOICE_COMMUNICATION`/`CAMCORDER`，自带 AEC 会消掉外放的对方声音）

## 5. 已完成事项

- [x] 可行性调研（画面可录、内录不可行、麦克风外放 + 无障碍并发方案）
- [x] 工程骨架：Gradle/Manifest/自适应图标/主题/FileProvider/无障碍配置
- [x] 录制服务：前台通知（计时 + 停止 action）、MediaProjection + MediaRecorder、异常清理、短录制文件丢弃
- [x] Compose 界面：开始/停止、计时、准备事项（录音/通知/无障碍）、说明与限制、录制文件播放/分享/删除
- [x] 单元测试 7/7 通过；`:app:assembleDebug` 成功；Lint 0 errors / 2 条轻微 warning（allowBackup 弃用提示、mipmap-anydpi-v26 目录提示）
- [x] 产物：`dist/WxScreenRec-v1.0.0-debug.apk`（debug 签名，SHA-256 证书 `9b09e673...`）
- [x] GitHub 仓库与推送（https://github.com/holdenChen986/wx-screen-recorder）
- [x] README.md（界面预览 + 使用说明 + 权限 + FAQ + 构建 + 免责声明）
- [x] 界面预览截图 5 张（无真机/模拟器，用 HTML mockup 按 Compose 实际布局还原，Edge 无头渲染 1080×2400）

## 6. 待办

- [ ] **真机实测**（本机当前无连接设备/模拟器，未做运行时验证）：安装 → 开启无障碍 → 开始录制 → 打微信视频 → 开扬声器 → 通知栏停止 → 播放检查画面与双方声音
- [ ] 多机型验证：MIUI / ColorOS / HarmonyOS / OriginOS 上无障碍并发录音是否生效、画面是否黑屏
- [ ] 可选增强：悬浮球控制、录制中旋转适配、暂停/继续、通知栏显示文件大小、release 签名

## 7. 坑点与经验

- **中文工程路径**：构建统一走 ASCII 联接 `D:\AndroidDev\wxrec`（AGP 已设 `android.overridePathCheck=true`，但测试工作进程在中文路径下可能加载不到类）
- **系统代理指向死端口**：本机 `HTTP_PROXY/HTTPS_PROXY=http://127.0.0.1:7890` 但代理未启动，Gradle 前先清掉这些环境变量
- **Android 14 录屏顺序**：必须先 `startForeground(type=mediaProjection)`，再 `getMediaProjection()`，再注册 `MediaProjection.Callback`，最后 `createVirtualDisplay()`，否则抛 `SecurityException`
- **无障碍服务写法**：服务本身继承 `AccessibilityService`，XML 中 `canRetrieveWindowContent="false"`、事件只订阅 `typeWindowStateChanged`，不读取界面；服务被系统绑定后（`accessibilityBound=true`）停止录制时不能 `stopSelf`，否则会破坏无障碍绑定（代码里用 `accessibilityBound` 区分）
- **mipmap-anydpi 不能去掉 -v26**：minSdk 29 时把自适应图标从 `mipmap-anydpi-v26` 移到 `mipmap-anydpi` 会导致 aapt2 报 `mipmap/ic_launcher_round not found`，已保留 v26 目录（接受 Lint 提示）
- **Compose 导入**：`isSystemInDarkTheme` 在 `androidx.compose.foundation` 包，不在 material3
- **音频源选择**：`VOICE_COMMUNICATION`/`CAMCORDER` 会启用回声消除，把扬声器里的对方声音消掉；并发录音用 `MIC`（RootEncoder wiki 同样使用 MIC）
- **录制旋转**：VirtualDisplay 在开始录制时按当前屏幕方向固定尺寸，录制中旋转屏幕可能画面方向不变/留黑边（MVP 已知限制）
- **界面预览截图渲染**：本机无真机/模拟器，`docs/screenshots/*.png` 由 `docs/mockups/*.html` 经 Edge 无头渲染（360×800 CSS px × `--force-device-scale-factor=3` → 1080×2400），命令：`msedge.exe --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=3 --window-size=360,800 --screenshot=<png> file:///D:/AndroidDev/wxrec/docs/mockups/<page>.html`；真机实测后建议替换为真机截图
