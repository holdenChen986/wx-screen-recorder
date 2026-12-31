package com.chenbc.wxscreenrec

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val GreenOk = Color(0xFF2E7D32)
private val OrangeWarn = Color(0xFFE65100)
private val RedRec = Color(0xFFE53935)

@Composable
fun WxRecTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) {
        darkColorScheme(
            primary = Color(0xFF2BD97C),
            onPrimary = Color(0xFF00391F),
            background = Color(0xFF101412),
            surface = Color(0xFF161B18),
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF07C160),
            onPrimary = Color.White,
            background = Color(0xFFF4F6F4),
            surface = Color.White,
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
fun MainScreen(
    state: RecordState,
    recordings: List<RecordingFile>,
    audioGranted: Boolean,
    notificationsGranted: Boolean,
    accessibilityEnabled: Boolean,
    onStart: (recordAudio: Boolean) -> Unit,
    onStop: () -> Unit,
    onRequestPermissions: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onPlay: (RecordingFile) -> Unit,
    onShare: (RecordingFile) -> Unit,
    onDelete: (RecordingFile) -> Unit,
) {
    var recordAudio by rememberSaveable { mutableStateOf(true) }
    var showAccessibilityDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<RecordingFile?>(null) }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.isRecording) {
        while (state.isRecording) {
            nowMs = System.currentTimeMillis()
            delay(500)
        }
    }
    val elapsedMs = if (state.isRecording) (nowMs - state.startTimeMs).coerceAtLeast(0L) else 0L

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text(
                    text = "微信录屏录音",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "先开始录制，再打开微信视频；通话时请打开扬声器外放",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            StatusCard(
                state = state,
                elapsedMs = elapsedMs,
                recordAudio = recordAudio,
                onToggleAudio = { recordAudio = it },
                onStartClick = {
                    if (recordAudio && !accessibilityEnabled) {
                        showAccessibilityDialog = true
                    } else {
                        onStart(recordAudio)
                    }
                },
                onStopClick = onStop,
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("准备事项", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    PermissionRow(
                        ok = audioGranted,
                        label = "麦克风录音权限",
                        okText = "已授权",
                        badText = "未授权（开始录制时会申请）",
                        actionText = "授权",
                        onAction = onRequestPermissions,
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        PermissionRow(
                            ok = notificationsGranted,
                            label = "通知权限（显示停止按钮）",
                            okText = "已授权",
                            badText = "未授权（通知栏可能不显示停止按钮）",
                            actionText = "授权",
                            onAction = onRequestPermissions,
                        )
                    }
                    PermissionRow(
                        ok = accessibilityEnabled,
                        label = "无障碍并发录音（微信通话时同时用麦克风）",
                        okText = "已开启",
                        badText = "未开启（通话中录音可能被系统静音）",
                        actionText = "去开启",
                        onAction = onOpenAccessibility,
                    )
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("使用说明与限制", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Tip("画面：通过系统录屏授权（MediaProjection）录制屏幕，可录到微信视频画面；若个别机型/版本出现黑屏，说明系统或微信禁止截屏，无法绕过。")
                    Tip("对方声音：通话语音流受系统保护，应用无法直接内录；需在通话时打开扬声器，用麦克风把外放声音录进来（请勿戴耳机/蓝牙）。")
                    Tip("自己的声音：麦克风会同时录到。")
                    Tip("并发录音：开启上方“无障碍并发录音”后，本应用可与微信同时占用麦克风；未开启时，微信通话期间系统可能让本应用录到静音。")
                    Tip("录制中切到微信即可，停止可下拉通知栏点“停止”；录制文件保存在应用专属目录，可在下方播放、分享或删除。")
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        "录制文件（${recordings.size}）",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (recordings.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "暂无录制文件",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        recordings.forEachIndexed { index, rf ->
                            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            RecordingRow(
                                rf = rf,
                                onPlay = { onPlay(rf) },
                                onShare = { onShare(rf) },
                                onDelete = { deleteTarget = rf },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAccessibilityDialog) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null) },
            title = { Text("建议先开启“无障碍并发录音”") },
            text = {
                Text(
                    "未开启时，微信通话会独占麦克风，系统可能让本应用录到静音（只有画面、没有声音）。\n\n" +
                        "开启后本应用可与微信同时使用麦克风，把外放的通话声音录进来。\n\n" +
                        "路径：设置 → 无障碍 → 已下载的应用 → 微信录屏录音 → 开启。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showAccessibilityDialog = false
                    onOpenAccessibility()
                }) { Text("去开启") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAccessibilityDialog = false
                    onStart(recordAudio)
                }) { Text("仍然开始") }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除录制文件？") },
            text = { Text("${target.name}\n${RecordingUtils.formatSize(target.sizeBytes)}，删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    onDelete(target)
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun StatusCard(
    state: RecordState,
    elapsedMs: Long,
    recordAudio: Boolean,
    onToggleAudio: (Boolean) -> Unit,
    onStartClick: () -> Unit,
    onStopClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (state.isRecording) RedRec else Color(0xFF9E9E9E)),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (state.isRecording) "正在录制" else "未在录制",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (state.isRecording) {
                    Text(
                        text = RecordingUtils.formatDuration(elapsedMs),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = FontFamily.Monospace,
                        color = RedRec,
                    )
                }
            }
            if (state.isRecording) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "文件：${state.filePath?.substringAfterLast('/') ?: ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            state.error?.let { error ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(12.dp))
            if (state.isRecording) {
                Button(
                    onClick = onStopClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = RedRec, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color.White),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("停止录制", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Button(
                    onClick = onStartClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("开始录制", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = recordAudio, onCheckedChange = onToggleAudio)
                    Text("录制声音（麦克风外录，通话时需开免提）", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    ok: Boolean,
    label: String,
    okText: String,
    badText: String,
    actionText: String,
    onAction: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (ok) Icons.Default.Check else Icons.Default.Warning,
            contentDescription = null,
            tint = if (ok) GreenOk else OrangeWarn,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (ok) okText else badText,
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) GreenOk else OrangeWarn,
            )
        }
        if (!ok) {
            TextButton(onClick = onAction) { Text(actionText) }
        }
    }
}

@Composable
private fun Tip(text: String) {
    Row {
        Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RecordingRow(
    rf: RecordingFile,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val timeText = remember(rf.modifiedMs) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(rf.modifiedMs))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = rf.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${RecordingUtils.formatSize(rf.sizeBytes)} · $timeText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onPlay) {
            Icon(Icons.Default.PlayArrow, contentDescription = "播放")
        }
        IconButton(onClick = onShare) {
            Icon(Icons.Default.Share, contentDescription = "分享")
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "删除")
        }
    }
}
