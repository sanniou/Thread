package ai.saniou.coreui.components.primitives

import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.MediaTypeDetector
import androidx.compose.runtime.Immutable

/** Which bytes the viewer shows: the original upload or its thumbnail. */
enum class MediaViewerSource { Original, Thumbnail }

/**
 * Inline status of the viewer HUD. Every save/copy attempt ends in either
 * [Message] with `success = true` or [Message] with `success = false`; there is no
 * silent no-op path.
 */
@Immutable
sealed interface MediaViewerStatus {
    data object Idle : MediaViewerStatus

    /** A platform action is in flight; further requests are ignored. */
    data class Working(val label: String) : MediaViewerStatus

    data class Message(val text: String, val success: Boolean) : MediaViewerStatus
}

/**
 * One source of truth for the full-screen image viewer.
 *
 * The original/thumbnail choice is **viewer-wide**: one control switches every
 * page, and a page whose item has no thumbnail keeps showing its original. That
 * is why [source] is not keyed per page.
 */
@Immutable
data class MediaViewerUiState(
    val items: List<ThreadMediaItem> = emptyList(),
    val page: Int = 0,
    val source: MediaViewerSource = MediaViewerSource.Original,
    val status: MediaViewerStatus = MediaViewerStatus.Idle,
) {
    val currentItem: ThreadMediaItem?
        get() = items.getOrNull(page)

    /** The toggle only exists when at least one item really has a second URL. */
    val canToggleSource: Boolean
        get() = items.any { it.hasThumbnail }

    val busy: Boolean
        get() = status is MediaViewerStatus.Working

    val canSave: Boolean
        get() = currentItem != null && !busy

    /** The URL actually drawn for [item] under the current viewer-wide mode. */
    fun displayUrl(item: ThreadMediaItem): String = when {
        source == MediaViewerSource.Thumbnail && item.hasThumbnail -> item.thumbnailUrl!!
        else -> item.url
    }
}

/** `true` only when the item carries a real second URL, not the same one twice. */
val ThreadMediaItem.hasThumbnail: Boolean
    get() = !thumbnailUrl.isNullOrBlank() && thumbnailUrl != url

sealed interface MediaViewerEvent {
    data class PageChanged(val page: Int) : MediaViewerEvent

    data object ToggleSource : MediaViewerEvent

    data object Save : MediaViewerEvent

    data object CopyImage : MediaViewerEvent

    data object Share : MediaViewerEvent

    data class SaveSucceeded(val path: String) : MediaViewerEvent

    data class SaveFailed(val message: String) : MediaViewerEvent

    data object CopySucceeded : MediaViewerEvent

    data class CopyFailed(val message: String) : MediaViewerEvent

    data object ShareSucceeded : MediaViewerEvent

    data class ShareFailed(val message: String) : MediaViewerEvent

    data object ClearStatus : MediaViewerEvent
}

/** The store-side work a viewer event asks for; the composable performs it. */
sealed interface MediaViewerEffect {
    /** Always the item's **original** URL, never the thumbnail being displayed. */
    data class SaveImage(val url: String, val fileName: String) : MediaViewerEffect

    data class CopyImage(val url: String) : MediaViewerEffect

    /**
     * Hands the original URL to the platform share port.
     *
     * [title] is the item's description when it has one, so a platform that renders a
     * share sheet can name the image instead of the bare URL.
     */
    data class ShareImage(val url: String, val title: String?) : MediaViewerEffect
}

@Immutable
data class MediaViewerReduction(
    val state: MediaViewerUiState,
    val effects: List<MediaViewerEffect> = emptyList(),
)

/**
 * Pure viewer reducer. No coroutines, no platform calls: save/copy become
 * [MediaViewerEffect] values so the file name and the "original, not thumbnail"
 * rule are testable without a UI or a file system.
 */
object MediaViewerReducer {

    fun reduce(state: MediaViewerUiState, event: MediaViewerEvent): MediaViewerReduction =
        when (event) {
            is MediaViewerEvent.PageChanged -> {
                if (state.items.isEmpty()) {
                    MediaViewerReduction(state)
                } else {
                    MediaViewerReduction(
                        state.copy(page = event.page.coerceIn(0, state.items.lastIndex)),
                    )
                }
            }

            MediaViewerEvent.ToggleSource -> {
                if (!state.canToggleSource) {
                    MediaViewerReduction(state)
                } else {
                    MediaViewerReduction(
                        state.copy(
                            source = when (state.source) {
                                MediaViewerSource.Original -> MediaViewerSource.Thumbnail
                                MediaViewerSource.Thumbnail -> MediaViewerSource.Original
                            },
                        ),
                    )
                }
            }

            MediaViewerEvent.Save -> {
                val item = state.currentItem
                when {
                    item == null || state.busy -> MediaViewerReduction(state)
                    else -> MediaViewerReduction(
                        state = state.copy(status = MediaViewerStatus.Working("正在保存图片…")),
                        effects = listOf(
                            MediaViewerEffect.SaveImage(
                                url = item.url,
                                fileName = MediaSaveNaming.fileNameFor(item, state.page),
                            ),
                        ),
                    )
                }
            }

            MediaViewerEvent.CopyImage -> {
                val item = state.currentItem
                when {
                    item == null || state.busy -> MediaViewerReduction(state)
                    else -> MediaViewerReduction(
                        state = state.copy(status = MediaViewerStatus.Working("正在复制图片…")),
                        effects = listOf(MediaViewerEffect.CopyImage(item.url)),
                    )
                }
            }

            MediaViewerEvent.Share -> {
                val item = state.currentItem
                when {
                    item == null || state.busy -> MediaViewerReduction(state)
                    else -> MediaViewerReduction(
                        state = state.copy(status = MediaViewerStatus.Working("正在分享…")),
                        effects = listOf(
                            MediaViewerEffect.ShareImage(
                                url = item.url,
                                title = item.description?.takeIf { it.isNotBlank() },
                            ),
                        ),
                    )
                }
            }

            is MediaViewerEvent.SaveSucceeded -> MediaViewerReduction(
                state.copy(
                    status = MediaViewerStatus.Message(
                        text = if (event.path.isBlank()) "已保存图片" else "已保存到 ${event.path}",
                        success = true,
                    ),
                ),
            )

            is MediaViewerEvent.SaveFailed -> MediaViewerReduction(
                state.copy(status = MediaViewerStatus.Message("保存失败：${event.message}", false)),
            )

            MediaViewerEvent.CopySucceeded -> MediaViewerReduction(
                state.copy(status = MediaViewerStatus.Message("已复制图片到剪贴板", true)),
            )

            is MediaViewerEvent.CopyFailed -> MediaViewerReduction(
                state.copy(status = MediaViewerStatus.Message("复制失败：${event.message}", false)),
            )

            // Desktop's ShareService writes the link to the clipboard, so the message
            // states exactly what happened instead of claiming a share sheet opened.
            MediaViewerEvent.ShareSucceeded -> MediaViewerReduction(
                state.copy(
                    status = MediaViewerStatus.Message("已复制原图链接，可粘贴分享", true),
                ),
            )

            is MediaViewerEvent.ShareFailed -> MediaViewerReduction(
                state.copy(status = MediaViewerStatus.Message("分享失败：${event.message}", false)),
            )

            MediaViewerEvent.ClearStatus -> MediaViewerReduction(
                state.copy(status = MediaViewerStatus.Idle),
            )
        }
}

/**
 * Deterministic save file name for [item].
 *
 * The URL path's last segment is used as the stem (sanitised to
 * `[A-Za-z0-9._-]`), the extension comes from the URL when it is a known media
 * extension and from the detected kind otherwise — so a signed
 * `/uploads/voice` URL still lands as `voice.mp3` instead of an extensionless file
 * the desktop file manager cannot open.
 */
object MediaSaveNaming {

    private const val MAX_STEM = 60

    fun fileNameFor(item: ThreadMediaItem, pageIndex: Int = 0): String {
        val path = item.url.substringBefore('#').substringBefore('?')
        val segment = path.substringAfterLast('/')
        val extension = MediaTypeDetector.extensionOf(item.url)
            ?.takeIf { MediaTypeDetector.kindFromExtension(it) != null }
            ?: MediaTypeDetector.defaultExtension(
                MediaTypeDetector.detect(item.url).takeIf { it != MediaKind.Other }
                    ?: MediaKind.Image,
            )
        val rawStem = if ('.' in segment) segment.substringBeforeLast('.') else segment
        val stem = sanitizeStem(rawStem).take(MAX_STEM).trim('-', '_', '.')
        val resolvedStem = stem.ifEmpty { "thread-media-${pageIndex + 1}" }
        return "$resolvedStem.$extension"
    }

    private fun sanitizeStem(raw: String): String = buildString {
        var lastWasSeparator = false
        raw.forEach { character ->
            when {
                character.isLetterOrDigit() -> {
                    append(character)
                    lastWasSeparator = false
                }

                character == '-' || character == '_' || character == '.' -> {
                    append(character)
                    lastWasSeparator = false
                }

                else -> {
                    if (!lastWasSeparator) append('-')
                    lastWasSeparator = true
                }
            }
        }
    }
}
