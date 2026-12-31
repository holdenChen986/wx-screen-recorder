# 微信录屏录音（WxScreenRec）

安卓端微信视频 / 语音通话录屏录音工具：**系统录屏画面 + 麦克风外录双方声音（通话开免提）+ 无障碍并发录音**，无需 root。

[下载 APK](dist/WxScreenRec-v1.0.0-debug.apk) · [项目 Wiki（可行性调研 / 架构 / 坑点）](PROJECT_WIKI.md)

## 界面预览

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/01-home.png" width="230" alt="首页"><br>首页 · 准备事项检查</td>
    <td align="center"><img src="docs/screenshots/02-recording.png" width="230" alt="录制中"><br>录制中 · 计时与停止</td>
    <td align="center"><img src="docs/screenshots/03-dialog.png" width="230" alt="无障碍引导"><br>无障碍并发录音引导</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/04-notification.png" width="230" alt="通知栏停止"><br>通知栏 · 一键停止</td>
    <td align="center"><img src="docs/screenshots/05-files.png" width="230" alt="录制文件列表"><br>录制文件 · 播放 / 分享 / 删除</td>
    <td></td>
  </tr>
</table>

> 以上为按 App 实际 Compose 布局与文案渲染的界面预览（源文件在 [docs/mockups](docs/mockups)，由 Edge 无头模式渲染为 1080×2400 图片）；真机实测后可替换为真机截图。

## 功能特性

- **一键录屏录音**：H.264 + AAC 输出 MP4（最长边 1920、最高 10 Mbps），文件直接可用
- **通知栏常驻控制**：显示计时与「停止」按钮，录制中切到微信不影响录制
- **准备事项清单**：麦克风权限、通知权限、无障碍并发录音状态一目了然
- **录制文件管理**：应用内播放、分享、删除
- **轻量**：纯原生 Kotlin + Jetpack Compose，无第三方 SDK，无需 root

## 可行性说明（先看这里）

| 能力 | 结论 | 说明 |
|---|---|---|
| 录微信视频画面 | 可行 | 系统录屏授权 `MediaProjection`。若个别机型/版本出现黑屏，是系统或微信禁止截屏（FLAG_SECURE），无法绕过 |
| 应用内直接录对方声音 | 不可行 | Android 10+ 的系统内录只覆盖媒体/游戏声音，**不含通话语音流**（受系统保护） |
| 麦克风外录双方声音 | 可行，需开免提 | 通话开扬声器，麦克风同时录到对方外放声 + 自己声音；戴耳机/蓝牙录不到对方 |
| 通话中与微信并发用麦克风 | 需开启无障碍 | Android 10+ 麦克风共享规则中，无障碍服务属于「特权应用」，可与微信同时采集麦克风；未开启时微信通话期间本应用很可能被系统静音（只有画面） |

**最终方案**：`MediaProjection` 录画面 + 麦克风外录（开免提）+ 无障碍服务获得并发麦克风权限。无法无损内录对方声音；实际效果与手机品牌 ROM 相关，建议真机实测。

## 安装

- 系统要求：**Android 10（API 29）及以上**
- 方式一：下载 [WxScreenRec-v1.0.0-debug.apk](dist/WxScreenRec-v1.0.0-debug.apk) 传到手机安装（需允许「安装未知来源应用」）
- 方式二：`adb install -r dist/WxScreenRec-v1.0.0-debug.apk`
- 当前为 debug 签名版本，仅供个人安装使用

## 使用步骤

1. **开启并发录音**：打开应用，在「准备事项」中授予麦克风、通知权限；点「无障碍并发录音」右侧的「去开启」，在 **设置 → 无障碍 → 已下载的应用 → 微信录屏录音** 中开启（不同品牌路径略有差异，可在系统设置搜索「无障碍」）。
2. **开始录制**：回到应用点「开始录制」，同意录音权限和系统录屏授权弹窗。
3. **打微信通话**：切到微信发起视频/语音通话，**打开扬声器**（不要戴耳机/蓝牙）。
4. **停止录制**：结束时下拉通知栏点「停止」，或回到应用点「停止录制」。
5. **查看文件**：回到应用在「录制文件」列表中播放、分享或删除。

录制文件保存在：
`Android/data/com.chenbc.wxscreenrec/files/Movies/records/WxRec_yyyyMMdd_HHmmss.mp4`（可用 USB 连接电脑取出）。

## 权限说明

| 权限 | 用途 |
|---|---|
| `RECORD_AUDIO`（麦克风） | 外录通话声音（开免提） |
| `POST_NOTIFICATIONS`（通知） | 显示录制中通知与「停止」按钮 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PROJECTION` / `FOREGROUND_SERVICE_MICROPHONE` | Android 10+ 录屏与录音必须运行前台服务 |
| 无障碍服务（`BIND_ACCESSIBILITY_SERVICE`） | 仅用于让本应用成为「特权应用」，在微信通话占用麦克风时并发采集；**不读取、不收集任何界面内容**（配置中 `canRetrieveWindowContent=false`） |

## 常见问题

- **回放没有对方声音？** 确认通话时开了扬声器、没有戴耳机/蓝牙；确认已开启「无障碍并发录音」。部分品牌 ROM 可能限制第三方应用并发录音，需要真机实测。
- **画面黑屏 / 只有声音没有画面？** 微信或系统对当前页面设置了防截屏（FLAG_SECURE），普通应用无法绕过。
- **为什么不能像系统录屏那样「内录」对方声音？** 通话语音流属于受保护音频，Android 只允许系统级应用采集；本应用采用「扬声器外放 + 麦克风回录」。
- **录制中旋转屏幕？** 录制分辨率在开始时固定，旋转屏幕可能导致画面方向不变或留边，建议保持同一方向。
- **找不到录制文件？** 直接在应用内「录制文件」列表播放/分享，或用 USB 连接电脑到上述路径取出。

## 从源码构建

环境：JDK 17、Android SDK（platform 35、build-tools 35.0.0）、Gradle 8.11.1。

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。若工程路径含中文，建议建立 ASCII 路径联接后再构建（详见 [PROJECT_WIKI.md](PROJECT_WIKI.md) 坑点一节）。

## 项目结构

```
app/src/main/java/com/chenbc/wxscreenrec/
  MainActivity.kt          权限申请、录屏授权、文件播放/分享/删除、状态订阅
  MainScreen.kt            Compose 界面（状态卡、准备事项、说明、录制文件列表、弹窗）
  ScreenRecordService.kt   前台服务（同时是 AccessibilityService）：MediaProjection + MediaRecorder
  RecordingUtils.kt        分辨率/码率/文件名/格式化等纯 Kotlin 工具
  RecordingStore.kt        录制目录与文件列表
  RecordState.kt           录制状态 StateFlow 模型
app/src/test/...           7 个单元测试
docs/mockups/              界面预览 HTML 源文件
docs/screenshots/          界面预览图（1080×2400）
dist/                      已构建 APK
PROJECT_WIKI.md            项目背景、调研结论、环境、架构、坑点
```

## 已知限制与计划

- 开发环境无真机/模拟器，**尚未做真机运行验证**；实测重点：画面是否黑屏、回放时双方声音是否都录到
- 并发麦克风依赖无障碍权限，不同品牌 ROM 行为可能不同
- 录制中旋转适配、悬浮球控制、暂停/继续、release 签名待做

## 免责声明

本工具仅用于个人合法用途（如留存与家人、客户的重要沟通记录）。录制他人声音/画面请遵守当地法律法规，尊重他人隐私，不得用于违法或侵权用途。

## 参考

- [Android 共享音频输入（麦克风并发优先级）](https://developer.android.com/media/platform/sharing-audio-input)
- [RootEncoder：Recording audio while other app use the microphone（无障碍服务并发录音方案）](https://github.com/pedroSG94/RootEncoder/wiki/Recording-audio-while-other-app-use-the-microphone)
- [MediaProjection API](https://developer.android.com/reference/android/media/projection/MediaProjection)
- [AudioPlaybackCapture（系统内录，不含通话语音流）](https://developer.android.com/media/platform/audio-playback-capture)
