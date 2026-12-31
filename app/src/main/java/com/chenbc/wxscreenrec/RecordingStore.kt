package com.chenbc.wxscreenrec

import android.content.Context
import android.os.Environment
import java.io.File

data class RecordingFile(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
)

/**
 * 录制文件存放在应用专属外部目录（Android/data/<包名>/files/Movies/records），
 * 无需存储权限，可通过系统分享/播放，也可用 USB 连接电脑取出。
 */
object RecordingStore {

    fun recordsDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: File(context.filesDir, "Movies")
        return File(base, "records").apply { mkdirs() }
    }

    fun newFile(context: Context, nowMs: Long = System.currentTimeMillis()): File =
        File(recordsDir(context), RecordingUtils.fileName(nowMs))

    fun list(context: Context): List<RecordingFile> =
        recordsDir(context).listFiles { f -> f.isFile && f.name.endsWith(".mp4") && f.length() > 0 }
            ?.map { RecordingFile(it, it.name, it.length(), it.lastModified()) }
            ?.sortedByDescending { it.modifiedMs }
            ?: emptyList()
}
