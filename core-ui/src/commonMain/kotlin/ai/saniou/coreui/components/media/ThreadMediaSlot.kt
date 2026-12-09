package ai.saniou.coreui.components.media

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadImage
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow

/** Root test tag of one video/audio slot. */
const val ThreadMediaSlotTestTag: String = "thread-media-slot"

/** Test tag of the 16:9 video box. */
const val ThreadMediaVideoSlotTestTag: String = "thread-media-video"

/** Test tag of the compact audio row. */
const val ThreadMediaAudioSlotTestTag: String = "thread-media-audio"

/** Test tag of the play action that mounts the platform element. */
const val ThreadMediaPlayActionTestTag: String = "thread-media-play"

/** Test tag of the "open externally" action. */
const val ThreadMediaExternalActionTestTag: String = "thread-media-external"

/** Test tag of the error/unsupported explanation. */
const val ThreadMediaErrorTestTag: String = "thread-media-error"

/**
 * C35 `VideoSurface` / audio player slot.
 *
 * Honest by construction:
 * - The platform element is composed **only after** the reader presses play, so an
 *   image-only post never creates a web view and a video that is never played
 *   never downloads its URL.
 * - When the host provides no [ThreadMediaPlayback] (or it declines the kind, or
 *   the URL is an HLS/DASH manifest no plain `<video>` can play), the slot renders
 *   an explanation plus an explicit "open externally" action. There is no
 *   decorative player that silently does nothing.
 * - When the element reports a codec/URL failure, the slot swaps it for a real
 *   error state with the same external action.
 */
@Composable
fun ThreadMediaSlot(
    clip: MediaRef,
    modifier: Modifier = Modifier,
    playback: ThreadMediaPlayback? = LocalThreadMediaPlayback.current,
    onOpenExternal: ((String) -> Unit)? = null,
) {
    if (clip.kind != MediaKind.Video && clip.kind != MediaKind.Audio) return
    val uriHandler = LocalUriHandler.current
    val openExternal: (String) -> Unit = remember(uriHandler, onOpenExternal) {
        val opener = onOpenExternal ?: { url: String ->
            runCatching { uriHandler.openUri(url) }
            Unit
        }
        { url -> opener(url) }
    }
    var started by remember(clip.url) { mutableStateOf(false) }
    var error by remember(clip.url) { mutableStateOf<String?>(null) }
    val unsupportedReason = remember(clip.url, playback) {
        unsupportedReason(clip, playback)
    }
    val request = remember(clip) {
        MediaPlaybackRequest(
            url = clip.url,
            kind = clip.kind,
            posterUrl = clip.posterUrl,
            title = clip.label,
        )
    }
    val onPlaybackError: (String) -> Unit = { message ->
        error = message.ifBlank { "播放失败：无法加载这个媒体地址" }
        started = false
    }

    Column(
        modifier = modifier.fillMaxWidth().testTag(ThreadMediaSlotTestTag),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        when (clip.kind) {
            MediaKind.Video -> VideoSlotBody(
                clip = clip,
                request = request,
                playback = playback,
                unsupportedReason = unsupportedReason,
                error = error,
                started = started,
                onStart = { started = true },
                onOpenExternal = openExternal,
                onPlaybackError = onPlaybackError,
            )

            else -> AudioSlotBody(
                clip = clip,
                request = request,
                playback = playback,
                unsupportedReason = unsupportedReason,
                error = error,
                started = started,
                onStart = { started = true },
                onStop = { started = false },
                onOpenExternal = openExternal,
                onPlaybackError = onPlaybackError,
            )
        }
    }
}

private fun unsupportedReason(
    clip: MediaRef,
    playback: ThreadMediaPlayback?,
): String? = when {
    MediaTypeDetector.isStreamingManifest(clip.url) ->
        "这是 HLS/DASH 流地址，内置播放器只能打开普通媒体文件。"

    playback == null ->
        "当前平台没有内置播放器，可用系统浏览器打开这个地址。"

    !playback.supports(clip.kind) ->
        "当前平台不支持内嵌播放${if (clip.kind == MediaKind.Video) "视频" else "音频"}。"

    else -> null
}

@Composable
private fun VideoSlotBody(
    clip: MediaRef,
    request: MediaPlaybackRequest,
    playback: ThreadMediaPlayback?,
    unsupportedReason: String?,
    error: String?,
    started: Boolean,
    onStart: () -> Unit,
    onOpenExternal: (String) -> Unit,
    onPlaybackError: (String) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    ThreadSurface(
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).testTag(ThreadMediaVideoSlotTestTag),
        color = colors.surfaceSunken,
        shape = ThreadTheme.radii.smShape,
    ) {
        when {
            error != null -> MediaFallbackBox(
                message = error,
                actionLabel = "在浏览器中打开",
                onAction = { onOpenExternal(clip.url) },
            )

            unsupportedReason != null -> MediaFallbackBox(
                message = unsupportedReason,
                actionLabel = "在浏览器中打开",
                onAction = { onOpenExternal(clip.url) },
            )

            started && playback != null -> playback.Playback(
                request = request,
                onError = onPlaybackError,
                modifier = Modifier.fillMaxSize(),
            )

            else -> {
                clip.posterUrl?.let { poster ->
                    ThreadImage(
                        url = poster,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize().padding(spacing.s3),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    ThreadTag(text = "视频")
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ThreadButton(
                        onClick = onStart,
                        text = "▶ 播放",
                        variant = ThreadButtonVariant.Primary,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(ThreadMediaPlayActionTestTag),
                        contentDescription = clip.label?.let { "播放视频：$it" } ?: "播放视频",
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioSlotBody(
    clip: MediaRef,
    request: MediaPlaybackRequest,
    playback: ThreadMediaPlayback?,
    unsupportedReason: String?,
    error: String?,
    started: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenExternal: (String) -> Unit,
    onPlaybackError: (String) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val name = clip.label?.takeIf { it.isNotBlank() }
        ?: clip.url.substringAfterLast('/').substringBefore('?').ifBlank { "音频" }
    ThreadSurface(
        modifier = Modifier.fillMaxWidth().testTag(ThreadMediaAudioSlotTestTag),
        color = colors.surfaceSunken,
        shape = ThreadTheme.radii.smShape,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.s3),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
            ) {
                Text(text = "♪", style = typography.sectionTitle, color = colors.inkSecondary)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        style = typography.label,
                        color = colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (error != null) error else "音频",
                        style = typography.micro,
                        color = if (error != null) colors.danger else colors.inkMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (error != null) {
                            Modifier.testTag(ThreadMediaErrorTestTag)
                        } else {
                            Modifier
                        },
                    )
                }
                when {
                    error != null || unsupportedReason != null -> ThreadButton(
                        onClick = { onOpenExternal(clip.url) },
                        text = "外部打开",
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(ThreadMediaExternalActionTestTag),
                    )

                    started -> ThreadButton(
                        onClick = onStop,
                        text = "停止",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                    )

                    else -> ThreadButton(
                        onClick = onStart,
                        text = "播放",
                        variant = ThreadButtonVariant.Primary,
                        size = ThreadButtonSize.Compact,
                        modifier = Modifier.testTag(ThreadMediaPlayActionTestTag),
                        contentDescription = "播放音频：$name",
                    )
                }
            }
            if (started && error == null && unsupportedReason == null && playback != null) {
                playback.Playback(
                    request = request,
                    onError = onPlaybackError,
                    modifier = Modifier.fillMaxWidth().aspectRatio(6f / 1f),
                )
            }
        }
    }
}

@Composable
private fun MediaFallbackBox(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.s4).semantics {
            contentDescription = message
        },
        verticalArrangement = Arrangement.spacedBy(spacing.s2, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = ThreadTheme.typography.meta,
            color = colors.inkSecondary,
            modifier = Modifier.testTag(ThreadMediaErrorTestTag),
        )
        ThreadButton(
            onClick = onAction,
            text = actionLabel,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            modifier = Modifier.testTag(ThreadMediaExternalActionTestTag),
        )
    }
}
