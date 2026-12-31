package com.chenbc.wxscreenrec

/**
 * 录制状态，由前台服务更新，界面通过 StateFlow 订阅。
 */
data class RecordState(
    val isRecording: Boolean = false,
    val startTimeMs: Long = 0L,
    val filePath: String? = null,
    val audioEnabled: Boolean = true,
    val error: String? = null,
)
