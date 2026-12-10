package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.media.ImageCompressionPolicy
import ai.saniou.thread.feature.media.downloads.MediaDownloadJob
import ai.saniou.thread.feature.media.downloads.MediaDownloadQueue
import ai.saniou.thread.feature.media.downloads.MediaDownloadState
import ai.saniou.thread.feature.update.platformOpenFile
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * 离线媒体: add a real URL to the persisted download queue and open completed files.
 *
 * Progress is whatever the transport reported (bytes read / Content-Length); a missing
 * length shows "已下载 N" instead of a fabricated percentage. Retry and cancel act on
 * the real job; a completed row opens through the platform file handler.
 */
@Composable
internal fun DownloadsPanel(queue: MediaDownloadQueue) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    val jobs by queue.jobs.collectAsState()
    var url by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    val openFile = remember { platformOpenFile() }

    PanelTitle("离线媒体", "下载到本机媒体库；下载完成后可从列表打开")
    Column(verticalArrangement = Arrangement.spacedBy(spacing.s8)) {
        BasicTextField(
            value = url,
            onValueChange = { url = it },
            singleLine = true,
            textStyle = typography.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceSunken, RoundedCornerShape(ThreadTheme.radius.md))
                .padding(horizontal = spacing.s12, vertical = spacing.s12),
            decorationBox = { inner ->
                if (url.isBlank()) {
                    BasicText(
                        "粘贴 http(s) 媒体地址",
                        style = typography.body.copy(color = colors.inkMuted),
                    )
                }
                inner()
            },
        )
        BasicTextField(
            value = fileName,
            onValueChange = { fileName = it },
            singleLine = true,
            textStyle = typography.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceSunken, RoundedCornerShape(ThreadTheme.radius.md))
                .padding(horizontal = spacing.s12, vertical = spacing.s12),
            decorationBox = { inner ->
                if (fileName.isBlank()) {
                    BasicText(
                        "保存文件名（留空则取地址末段）",
                        style = typography.body.copy(color = colors.inkMuted),
                    )
                }
                inner()
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            ThreadButton(
                text = "加入下载队列",
                size = ThreadButtonSize.Small,
                onClick = {
                    scope.launch {
                        queue.enqueue(url, fileName.ifBlank { null }).fold(
                            onSuccess = {
                                url = ""
                                fileName = ""
                                notice = "已加入队列"
                            },
                            onFailure = { notice = it.message ?: "无法加入队列" },
                        )
                    }
                },
                enabled = url.isNotBlank(),
            )
        }
        notice?.let {
            BasicText(it, style = typography.meta.copy(color = colors.inkMuted))
        }
        if (jobs.isEmpty()) {
            EmptyHint("队列为空。下载使用应用自己的网络栈（DoH/代理与页面一致），失败时保留真实错误。")
        } else {
            jobs.forEach { job ->
                DownloadRow(
                    job = job,
                    onRetry = { scope.launch { queue.retry(job.id) } },
                    onCancel = { scope.launch { queue.cancel(job.id) } },
                    onRemove = { scope.launch { queue.remove(job.id) } },
                    onOpen = job.savedPath?.let { path ->
                        openFile?.let { open ->
                            { scope.launch { open(path).onFailure { notice = it.message } } }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun DownloadRow(
    job: MediaDownloadJob,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onOpen: (() -> Unit)?,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val status = when (job.state) {
        MediaDownloadState.QUEUED -> "排队中"
        MediaDownloadState.RUNNING -> job.percent?.let { "下载中 $it%" }
            ?: "下载中 · 已下载 ${ImageCompressionPolicy.sizeLabel(job.receivedBytes)}"
        MediaDownloadState.COMPLETED -> "已保存 ${ImageCompressionPolicy.sizeLabel(job.receivedBytes)}"
        MediaDownloadState.FAILED -> "失败：${job.error ?: "未知错误"}"
        MediaDownloadState.CANCELED -> "已取消"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken, RoundedCornerShape(ThreadTheme.radius.md))
            .padding(spacing.s12),
        verticalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        BasicText(job.fileName, style = typography.bodyStrong.copy(color = colors.ink), maxLines = 1)
        BasicText(
            status,
            style = typography.meta.copy(
                color = if (job.state == MediaDownloadState.FAILED) colors.danger else colors.inkMuted,
            ),
            maxLines = 2,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.s8)) {
            if (job.state == MediaDownloadState.RUNNING || job.state == MediaDownloadState.QUEUED) {
                ThreadButton("取消", onCancel, size = ThreadButtonSize.Small, variant = ThreadButtonVariant.Ghost)
            }
            if (job.state == MediaDownloadState.FAILED && job.attempts < job.maxAttempts) {
                ThreadButton("重试", onRetry, size = ThreadButtonSize.Small, variant = ThreadButtonVariant.Ghost)
            }
            if (job.state == MediaDownloadState.COMPLETED && onOpen != null) {
                ThreadButton("打开文件", onOpen, size = ThreadButtonSize.Small, variant = ThreadButtonVariant.Secondary)
            }
            if (job.isTerminal) {
                ThreadButton("移除", onRemove, size = ThreadButtonSize.Small, variant = ThreadButtonVariant.Ghost)
            }
        }
    }
}
