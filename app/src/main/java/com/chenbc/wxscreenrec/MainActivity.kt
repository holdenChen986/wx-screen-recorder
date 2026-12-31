package com.chenbc.wxscreenrec

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {

    private lateinit var projectionManager: MediaProjectionManager

    private var pendingAudio = true
    private var pendingLaunchAfterPermission = false

    private var audioGranted by mutableStateOf(false)
    private var notificationsGranted by mutableStateOf(false)
    private var accessibilityEnabled by mutableStateOf(false)
    private var recordings by mutableStateOf<List<RecordingFile>>(emptyList())

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ContextCompat.startForegroundService(
                this,
                ScreenRecordService.startIntent(this, result.resultCode, data, pendingAudio),
            )
        } else {
            toast("未获得录屏授权")
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshPermissionState()
        if (pendingLaunchAfterPermission && missingPermissions(pendingAudio).isEmpty()) {
            launchCapture()
        } else if (pendingLaunchAfterPermission) {
            pendingLaunchAfterPermission = false
            toast("缺少必要权限，无法开始录制")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        projectionManager = getSystemService(MediaProjectionManager::class.java)
        setContent {
            val state by ScreenRecordService.state.collectAsStateWithLifecycle()
            WxRecTheme {
                MainScreen(
                    state = state,
                    recordings = recordings,
                    audioGranted = audioGranted,
                    notificationsGranted = notificationsGranted,
                    accessibilityEnabled = accessibilityEnabled,
                    onStart = ::startRecording,
                    onStop = { startService(ScreenRecordService.stopIntent(this)) },
                    onRequestPermissions = ::requestPermissionsOnly,
                    onOpenAccessibility = ::openAccessibilitySettings,
                    onPlay = ::playRecording,
                    onShare = ::shareRecording,
                    onDelete = ::deleteRecording,
                )
            }
            LaunchedEffect(state.isRecording) {
                recordings = RecordingStore.list(this@MainActivity)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionState()
        recordings = RecordingStore.list(this)
    }

    private fun startRecording(recordAudio: Boolean) {
        pendingAudio = recordAudio
        pendingLaunchAfterPermission = true
        val missing = missingPermissions(recordAudio)
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            launchCapture()
        }
    }

    private fun requestPermissionsOnly() {
        pendingLaunchAfterPermission = false
        pendingAudio = true
        val missing = missingPermissions(true)
        if (missing.isEmpty()) {
            refreshPermissionState()
            toast("权限已全部授予")
        } else {
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun launchCapture() {
        pendingLaunchAfterPermission = false
        try {
            captureLauncher.launch(projectionManager.createScreenCaptureIntent())
        } catch (t: Throwable) {
            toast("无法发起录屏授权：${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun requiredPermissions(recordAudio: Boolean): List<String> = buildList {
        if (recordAudio) add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun missingPermissions(recordAudio: Boolean): List<String> =
        requiredPermissions(recordAudio).filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

    private fun refreshPermissionState() {
        audioGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        accessibilityEnabled = ScreenRecordService.isAccessibilityEnabled(this)
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (t: Throwable) {
            toast("无法打开无障碍设置，请手动前往：设置 → 无障碍")
        }
    }

    private fun fileUri(rf: RecordingFile) =
        FileProvider.getUriForFile(this, "$packageName.fileprovider", rf.file)

    private fun playRecording(rf: RecordingFile) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(fileUri(rf), "video/mp4")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(intent)
        } catch (t: Throwable) {
            toast("没有可用的视频播放器，可尝试“分享”到其他应用播放")
        }
    }

    private fun shareRecording(rf: RecordingFile) {
        try {
            val intent = Intent(Intent.ACTION_SEND)
                .setType("video/mp4")
                .putExtra(Intent.EXTRA_STREAM, fileUri(rf))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, "分享录制文件"))
        } catch (t: Throwable) {
            toast("分享失败：${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun deleteRecording(rf: RecordingFile) {
        val deleted = rf.file.delete()
        recordings = RecordingStore.list(this)
        toast(if (deleted) "已删除" else "删除失败")
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
