package com.chenbc.wxscreenrec

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 纯 Kotlin 的录制参数与格式化工具，便于单元测试。
 */
object RecordingUtils {

    const val MAX_LONG_SIDE = 1920
    const val FPS = 30

    /**
     * 将屏幕分辨率按比例缩放到最长边不超过 [maxLongSide]，并对齐到 16 的倍数
     * （MediaCodec H.264 编码器普遍要求宽高为 16 的倍数）。
     */
    fun scaledSize(width: Int, height: Int, maxLongSide: Int = MAX_LONG_SIDE): Pair<Int, Int> {
        require(width > 0 && height > 0) { "invalid screen size ${width}x$height" }
        val longSide = maxOf(width, height)
        val scale = if (longSide > maxLongSide) maxLongSide.toDouble() / longSide else 1.0
        val w = align16((width * scale).roundToInt())
        val h = align16((height * scale).roundToInt())
        return w to h
    }

    private fun align16(v: Int): Int = maxOf(16, (v / 16) * 16)

    /** 根据分辨率估算视频码率（约 8Mbps@1080p，限制在 2~10Mbps）。 */
    fun videoBitrate(width: Int, height: Int): Int {
        val raw = width.toLong() * height * FPS / 6
        return raw.coerceIn(2_000_000L, 10_000_000L).toInt()
    }

    fun fileName(timestampMs: Long): String {
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        return "WxRec_${fmt.format(Date(timestampMs))}.mp4"
    }

    fun formatDuration(elapsedMs: Long): String {
        val totalSeconds = (elapsedMs.coerceAtLeast(0L)) / 1000
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun formatSize(bytes: Long): String {
        val kb = 1024.0
        return when {
            bytes >= kb * kb * kb -> String.format(Locale.US, "%.2f GB", bytes / (kb * kb * kb))
            bytes >= kb * kb -> String.format(Locale.US, "%.1f MB", bytes / (kb * kb))
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
