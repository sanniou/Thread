package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.platform.MediaFileService
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Test tags of the viewer's save control and its result line. */
object ThreadImageViewerSaveTestTags {
    const val Action: String = "thread-image-viewer-save"
    const val Feedback: String = "thread-image-viewer-save-feedback"
}

/**
 * What the viewer says after a save attempt. [saved] is true only when the platform
 * service returned the path it actually wrote; every other answer is a failure.
 */
@Immutable
data class ViewerSaveFeedback(val message: String, val saved: Boolean)

/**
 * Save/copy state of the fullscreen viewer.
 *
 * The controller owns the platform call so the composable stays a rendering of real
 * state: [saving] while the fetch/write runs, then either the path the service wrote or
 * the service's own failure message. A service that cannot save, or a success that
 * carries no path, is reported as a failure — never as a fake "已保存".
 */
@Stable
class ThreadViewerSaveController(private val service: MediaFileService?) {

    var saving by mutableStateOf(false)
        private set

    var feedback by mutableStateOf<ViewerSaveFeedback?>(null)
        private set

    /** True only where the platform really offers a save path. */
    val canSave: Boolean
        get() = service?.canSaveImage() == true

    fun clearFeedback() {
        feedback = null
    }

    suspend fun save(url: String) {
        val target = service
        if (target == null || !target.canSaveImage()) {
            feedback = ViewerSaveFeedback("当前平台没有保存图片的入口", saved = false)
            return
        }
        if (saving) return
        saving = true
        feedback = null
        val result = try {
            target.saveImage(url, viewerImageFileName(url))
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            Result.failure(failure)
        }
        saving = false
        feedback = result.fold(
            onSuccess = { path ->
                if (path.isBlank()) {
                    // The dialog was confirmed but the platform never named the file: the
                    // only honest report is that the path is unknown.
                    ViewerSaveFeedback("没有拿到保存路径，无法确认是否写入", saved = false)
                } else {
                    ViewerSaveFeedback("已保存到 $path", saved = true)
                }
            },
            onFailure = { failure ->
                ViewerSaveFeedback("保存失败：${failure.message ?: "没有写入任何文件"}", saved = false)
            },
        )
    }
}

/**
 * The file name handed to the platform dialog, derived from the URL that is on screen.
 *
 * Only the last path segment is used (query and fragment dropped, unsafe characters
 * replaced) and a missing extension becomes `.jpg`, so the save dialog opens with a real
 * name instead of an empty field.
 */
internal fun viewerImageFileName(url: String): String {
    val path = url.substringBefore('#').substringBefore('?')
    val raw = path.substringAfterLast('/').takeIf { it.isNotBlank() && !it.contains(':') }
        ?: return "thread-image.jpg"
    val safe = raw.map { character ->
        if (character.isLetterOrDigit() || character in "._-") character else '_'
    }.joinToString("")
    val name = safe.trimStart('.', '_').ifBlank { "thread-image" }
    return if ('.' in name) name else "$name.jpg"
}

/**
 * One circular chrome key of the viewer. Extracted so the 保存 key and the pre-existing
 * close key cannot drift into two slightly different shapes.
 */
@Composable
internal fun ViewerChromeKey(
    icon: ThreadIconName,
    contentDescription: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(ThreadTheme.colors.overlayStrong)
            .clickable(role = Role.Button, enabled = enabled, onClick = onClick)
            .testTag(testTag)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        ThreadIcon(
            name = icon,
            tint = if (enabled) ThreadTheme.colors.onOverlay else ThreadTheme.colors.onOverlay.copy(alpha = 0.55f),
        )
    }
}

/**
 * The viewer's top-right download key. Only composed when the platform really can save;
 * a key that cannot write is a lie.
 */
@Composable
internal fun ViewerSaveAction(
    controller: ThreadViewerSaveController,
    onClick: () -> Unit,
) {
    if (!controller.canSave) return
    ViewerChromeKey(
        icon = ThreadIconName.Download,
        contentDescription = if (controller.saving) "正在保存图片" else "保存图片",
        enabled = !controller.saving,
        testTag = ThreadImageViewerSaveTestTags.Action,
        onClick = onClick,
    )
}

/** The viewer's share key; the host owns the platform/copy fallback. */
@Composable
internal fun ViewerShareAction(onClick: () -> Unit) {
    ViewerChromeKey(
        icon = ThreadIconName.Share,
        contentDescription = "分享图片",
        enabled = true,
        testTag = ThreadImageViewerShareTag,
        onClick = onClick,
    )
}

/**
 * Performs the share or its copy fallback and returns the honest feedback sentence.
 *
 * A platform callback is a fire-and-forget hand-off, so the only claim is that the sheet
 * was opened; without one the URL really is copied, and the sentence says that instead.
 */
internal fun shareViewerImage(
    url: String,
    onShare: ((String) -> Unit)?,
    clipboard: ai.saniou.coreui.interaction.ThreadClipboard,
): String {
    if (onShare != null) {
        return runCatching { onShare(url) }.fold(
            onSuccess = { "已打开分享" },
            onFailure = { "分享失败：${it.message ?: "平台拒绝"}" },
        )
    }
    return runCatching {
        clipboard.copyText(url)
        "已复制图片链接"
    }.getOrElse { "复制失败：${it.message ?: "剪贴板不可用"}" }
}

/** The honest result line of the last save: the real path, or the real failure. */
@Composable
internal fun ViewerSaveFeedbackPill(feedback: ViewerSaveFeedback?) {
    if (feedback == null) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val tone = if (feedback.saved) colors.success else colors.danger
    Row(
        modifier = Modifier
            .widthIn(max = 520.dp)
            .clip(RoundedCornerShape(ThreadTheme.radius.sm))
            .background(ThreadTheme.colors.overlayStrong)
            .padding(horizontal = spacing.s12, vertical = spacing.s6)
            .testTag(ThreadImageViewerSaveTestTags.Feedback),
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(tone),
        )
        BasicText(
            text = feedback.message,
            style = typography.meta.copy(color = colors.onOverlay),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
