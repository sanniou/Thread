package ai.saniou.coreui.v2.media

import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadImageV2
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
const val ThreadMediaSlotTestTagV2: String = "thread-media-slot"

/** Test tag of the 16:9 video box. */
const val ThreadMediaVideoSlotTestTagV2: String = "thread-media-video"

/** Test tag of the compact audio row. */
const val ThreadMediaAudioSlotTestTagV2: String = "thread-media-audio"

/** Test tag of the play action that mounts the platform element. */
const val ThreadMediaPlayActionTestTagV2: String = "thread-media-play"

/** Test tag of the "open externally" action. */
const val ThreadMediaExternalActionTestTagV2: String = "thread-media-external"

/** Test tag of the error/unsupported explanation. */
const val ThreadMediaErrorTestTagV2: String = "thread-media-error"

/**
 * C35 `VideoSurface` / audio player slot.
 *
 * Honest by construction:
 * - The platform element is composed **only after** the reader presses play, so an
 *   image-only post never creates a web view and a video that is never played
 *   never downloads its URL.
 * - When the host provides no [ThreadMediaPlaybackV2] (or it declines the kind, or
 *   the URL is an HLS/DASH manifest no plain `<video>` can play), the slot renders
 *   an explanation plus an explicit "open externally" action. There is no
 *   decorative player that silently does nothing.
 * - When the element reports a codec/URL failure, the slot swaps it for a real
 *   error state with the same external action.
 */
@Composable
fun ThreadMediaSlotV2(
    clip: MediaRefV2,
    modifier: Modifier = Modifier,
    playback: ThreadMediaPlaybackV2? = LocalThreadMediaPlaybackV2.current,
    onOpenExternal: ((String) -> Unit)? = null,
) {
    if (clip.kind != MediaKindV2.Video && clip.kind != MediaKindV2.Audio) return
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
        unsupportedReasonV2(clip, playback)
    }
    val request = remember(clip) {
        MediaPlaybackRequestV2(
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
        modifier = modifier.fillMaxWidth().testTag(ThreadMediaSlotTestTagV2),
        verticalArrangement = Arrangement.spacedBy(ThreadThemeV2.spacing.s2),
    ) {
        when (clip.kind) {
            MediaKindV2.Video -> VideoSlotBodyV2(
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

            else -> AudioSlotBodyV2(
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

private fun unsupportedReasonV2(
    clip: MediaRefV2,
    playback: ThreadMediaPlaybackV2?,
): String? = when {
    MediaTypeDetectorV2.isStreamingManifest(clip.url) ->
        "这是 HLS/DASH 流地址，内置播放器只能打开普通媒体文件。"

    playback == null ->
        "当前平台没有内置播放器，可用系统浏览器打开这个地址。"

    !playback.supports(clip.kind) ->
        "当前平台不支持内嵌播放${if (clip.kind == MediaKindV2.Video) "视频" else "音频"}。"

    else -> null
}

@Composable
private fun VideoSlotBodyV2(
    clip: MediaRefV2,
    request: MediaPlaybackRequestV2,
    playback: ThreadMediaPlaybackV2?,
    unsupportedReason: String?,
    error: String?,
    started: Boolean,
    onStart: () -> Unit,
    onOpenExternal: (String) -> Unit,
    onPlaybackError: (String) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    ThreadSurface(
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).testTag(ThreadMediaVideoSlotTestTagV2),
        color = colors.surfaceSunken,
        shape = ThreadThemeV2.radii.smShape,
    ) {
        when {
            error != null -> MediaFallbackBoxV2(
                message = error,
                actionLabel = "在浏览器中打开",
                onAction = { onOpenExternal(clip.url) },
            )

            unsupportedReason != null -> MediaFallbackBoxV2(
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
                    ThreadImageV2(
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
                        modifier = Modifier.testTag(ThreadMediaPlayActionTestTagV2),
                        contentDescription = clip.label?.let { "播放视频：$it" } ?: "播放视频",
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioSlotBodyV2(
    clip: MediaRefV2,
    request: MediaPlaybackRequestV2,
    playback: ThreadMediaPlaybackV2?,
    unsupportedReason: String?,
    error: String?,
    started: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenExternal: (String) -> Unit,
    onPlaybackError: (String) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val name = clip.label?.takeIf { it.isNotBlank() }
        ?: clip.url.substringAfterLast('/').substringBefore('?').ifBlank { "音频" }
    ThreadSurface(
        modifier = Modifier.fillMaxWidth().testTag(ThreadMediaAudioSlotTestTagV2),
        color = colors.surfaceSunken,
        shape = ThreadThemeV2.radii.smShape,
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
                            Modifier.testTag(ThreadMediaErrorTestTagV2)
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
                        modifier = Modifier.testTag(ThreadMediaExternalActionTestTagV2),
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
                        modifier = Modifier.testTag(ThreadMediaPlayActionTestTagV2),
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
private fun MediaFallbackBoxV2(
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.s4).semantics {
            contentDescription = message
        },
        verticalArrangement = Arrangement.spacedBy(spacing.s2, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = ThreadThemeV2.typography.meta,
            color = colors.inkSecondary,
            modifier = Modifier.testTag(ThreadMediaErrorTestTagV2),
        )
        ThreadButton(
            onClick = onAction,
            text = actionLabel,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
            modifier = Modifier.testTag(ThreadMediaExternalActionTestTagV2),
        )
    }
}
