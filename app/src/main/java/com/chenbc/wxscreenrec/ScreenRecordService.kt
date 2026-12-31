package com.chenbc.wxscreenrec

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * 录屏录音前台服务。
 *
 * 同时声明为无障碍服务：Android 10+ 中启用了无障碍服务的应用属于“特权应用”，
 * 可以在微信通话占用麦克风时并发采集麦克风（否则普通后台应用会被系统静音）。
 *
 * 画面：MediaProjection + VirtualDisplay -> MediaRecorder(H.264)
 * 声音：麦克风外录（MediaRecorder MIC -> AAC），需通话时打开扬声器。
 */
class ScreenRecordService : AccessibilityService() {

    companion object {
        private const val TAG = "WxScreenRec"
        const val ACTION_START = "com.chenbc.wxscreenrec.action.START"
        const val ACTION_STOP = "com.chenbc.wxscreenrec.action.STOP"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_AUDIO = "record_audio"
        private const val CHANNEL_ID = "screen_recording"
        private const val NOTIFICATION_ID = 1001

        private val _state = MutableStateFlow(RecordState())
        val state: StateFlow<RecordState> = _state

        fun startIntent(context: Context, resultCode: Int, data: Intent, recordAudio: Boolean): Intent =
            Intent(context, ScreenRecordService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_AUDIO, recordAudio)
            }

        fun stopIntent(context: Context): Intent =
            Intent(context, ScreenRecordService::class.java).apply { action = ACTION_STOP }

        /** 本应用的无障碍服务是否已在系统设置中启用。 */
        fun isAccessibilityEnabled(context: Context): Boolean {
            val expected = ComponentName(context, ScreenRecordService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
            return enabled.split(':').any { ComponentName.unflattenFromString(it.trim()) == expected }
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var recording = false
    private var accessibilityBound = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            if (recording) {
                stopRecording(error = "系统已结束录屏（授权被撤销或锁屏）")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        accessibilityBound = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStart(intent)
            ACTION_STOP -> stopRecording()
            else -> if (!recording) finishService()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (recording) {
            stopRecording(error = "录制服务被系统停止")
        }
        super.onDestroy()
    }

    private fun handleStart(intent: Intent) {
        if (recording) return

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
        val recordAudio = intent.getBooleanExtra(EXTRA_AUDIO, true)
        if (resultData == null) {
            _state.value = RecordState(error = "缺少录屏授权数据，请重试")
            finishService()
            return
        }

        val startTime = System.currentTimeMillis()
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && recordAudio) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            }
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(recordAudio, null),
                type,
            )
        } catch (t: Throwable) {
            Log.e(TAG, "startForeground failed", t)
            _state.value = RecordState(error = "无法启动前台录制服务：${t.message ?: t.javaClass.simpleName}")
            finishService()
            return
        }

        try {
            val manager = getSystemService(MediaProjectionManager::class.java)
            val projection = manager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("无法获取录屏会话")
            mediaProjection = projection
            projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))

            val (rawW, rawH) = screenSize()
            val (encW, encH) = RecordingUtils.scaledSize(rawW, rawH)
            val file = RecordingStore.newFile(this, startTime)

            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            if (recordAudio) {
                rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            }
            rec.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setOutputFile(file.absolutePath)
            rec.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            rec.setVideoSize(encW, encH)
            rec.setVideoFrameRate(RecordingUtils.FPS)
            rec.setVideoEncodingBitRate(RecordingUtils.videoBitrate(encW, encH))
            if (recordAudio) {
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                rec.setAudioSamplingRate(48_000)
                rec.setAudioEncodingBitRate(128_000)
                rec.setAudioChannels(1)
            }
            rec.setOrientationHint(0)
            rec.prepare()

            val display = projection.createVirtualDisplay(
                "WxScreenRec",
                encW,
                encH,
                resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                rec.surface,
                null,
                null,
            )

            recorder = rec
            outputFile = file
            virtualDisplay = display
            recording = true
            _state.value = RecordState(
                isRecording = true,
                startTimeMs = startTime,
                filePath = file.absolutePath,
                audioEnabled = recordAudio,
                error = null,
            )
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, buildNotification(recordAudio, startTime))
        } catch (t: Throwable) {
            Log.e(TAG, "start recording failed", t)
            _state.value = RecordState(error = "启动录制失败：${t.message ?: t.javaClass.simpleName}")
            stopRecording(keepError = true)
        }
    }

    /**
     * 停止录制并释放资源。正常停止时 [keepError] 为 false；
     * 启动失败清理时 [keepError] 为 true，保留已经写入的错误信息。
     */
    private fun stopRecording(error: String? = null, keepError: Boolean = false) {
        val wasRecording = recording
        recording = false

        val file = outputFile
        outputFile = null
        val rec = recorder
        recorder = null

        try {
            virtualDisplay?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "release virtual display failed", t)
        }
        virtualDisplay = null

        var saved = false
        if (rec != null) {
            try {
                rec.stop()
                saved = file != null && file.length() > 0
            } catch (t: Throwable) {
                Log.w(TAG, "MediaRecorder.stop failed", t)
            }
            try {
                rec.reset()
            } catch (_: Throwable) {
            }
            rec.release()
        }
        if (!saved) {
            file?.delete()
        }

        val projection = mediaProjection
        mediaProjection = null
        if (projection != null) {
            try {
                projection.unregisterCallback(projectionCallback)
            } catch (_: Throwable) {
            }
            try {
                projection.stop()
            } catch (_: Throwable) {
            }
        }

        if (!keepError) {
            val errorMsg = error ?: if (wasRecording && !saved) "录制时间过短或编码失败，文件已丢弃" else null
            _state.value = RecordState(
                isRecording = false,
                filePath = if (saved) file?.absolutePath else null,
                audioEnabled = _state.value.audioEnabled,
                error = errorMsg,
            )
        }
        finishService()
    }

    private fun finishService() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (!accessibilityBound) {
            stopSelf()
        }
    }

    private fun screenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(dm)
            dm.widthPixels to dm.heightPixels
        }
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "录屏录音",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "录屏录音进行中的常驻通知"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(recordAudio: Boolean, startTimeMs: Long?): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_rec)
            .setContentTitle(if (recordAudio) "正在录制屏幕与声音" else "正在录制屏幕")
            .setContentText("微信通话时请打开扬声器；点此返回应用")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(R.drawable.ic_stat_stop, "停止", stopPendingIntent)
        if (startTimeMs != null) {
            builder.setWhen(startTimeMs).setShowWhen(true).setUsesChronometer(true)
        }
        return builder.build()
    }
}
