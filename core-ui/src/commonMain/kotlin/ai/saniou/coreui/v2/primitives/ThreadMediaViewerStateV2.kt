package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaTypeDetectorV2
import androidx.compose.runtime.Immutable

/** Which bytes the viewer shows: the original upload or its thumbnail. */
enum class MediaViewerSourceV2 { Original, Thumbnail }

/**
 * Inline status of the viewer HUD. Every save/copy attempt ends in either
 * [Message] with `success = true` or [Message] with `success = false`; there is no
 * silent no-op path.
 */
@Immutable
sealed interface MediaViewerStatusV2 {
    data object Idle : MediaViewerStatusV2

    /** A platform action is in flight; further requests are ignored. */
    data class Working(val label: String) : MediaViewerStatusV2

    data class Message(val text: String, val success: Boolean) : MediaViewerStatusV2
}

/**
 * One source of truth for the full-screen image viewer.
 *
 * The original/thumbnail choice is **viewer-wide**: one control switches every
 * page, and a page whose item has no thumbnail keeps showing its original. That
 * is why [source] is not keyed per page.
 */
@Immutable
data class MediaViewerUiStateV2(
    val items: List<ThreadMediaItemV2> = emptyList(),
    val page: Int = 0,
    val source: MediaViewerSourceV2 = MediaViewerSourceV2.Original,
    val status: MediaViewerStatusV2 = MediaViewerStatusV2.Idle,
) {
    val currentItem: ThreadMediaItemV2?
        get() = items.getOrNull(page)

    /** The toggle only exists when at least one item really has a second URL. */
    val canToggleSource: Boolean
        get() = items.any { it.hasThumbnail }

    val busy: Boolean
        get() = status is MediaViewerStatusV2.Working

    val canSave: Boolean
        get() = currentItem != null && !busy

    /** The URL actually drawn for [item] under the current viewer-wide mode. */
    fun displayUrl(item: ThreadMediaItemV2): String = when {
        source == MediaViewerSourceV2.Thumbnail && item.hasThumbnail -> item.thumbnailUrl!!
        else -> item.url
    }
}

/** `true` only when the item carries a real second URL, not the same one twice. */
val ThreadMediaItemV2.hasThumbnail: Boolean
    get() = !thumbnailUrl.isNullOrBlank() && thumbnailUrl != url

sealed interface MediaViewerEventV2 {
    data class PageChanged(val page: Int) : MediaViewerEventV2

    data object ToggleSource : MediaViewerEventV2

    data object Save : MediaViewerEventV2

    data object CopyImage : MediaViewerEventV2

    data object Share : MediaViewerEventV2

    data class SaveSucceeded(val path: String) : MediaViewerEventV2

    data class SaveFailed(val message: String) : MediaViewerEventV2

    data object CopySucceeded : MediaViewerEventV2

    data class CopyFailed(val message: String) : MediaViewerEventV2

    data object ShareSucceeded : MediaViewerEventV2

    data class ShareFailed(val message: String) : MediaViewerEventV2

    data object ClearStatus : MediaViewerEventV2
}

/** The store-side work a viewer event asks for; the composable performs it. */
sealed interface MediaViewerEffectV2 {
    /** Always the item's **original** URL, never the thumbnail being displayed. */
    data class SaveImage(val url: String, val fileName: String) : MediaViewerEffectV2

    data class CopyImage(val url: String) : MediaViewerEffectV2

    /**
     * Hands the original URL to the platform share port.
     *
     * [title] is the item's description when it has one, so a platform that renders a
     * share sheet can name the image instead of the bare URL.
     */
    data class ShareImage(val url: String, val title: String?) : MediaViewerEffectV2
}

@Immutable
data class MediaViewerReductionV2(
    val state: MediaViewerUiStateV2,
    val effects: List<MediaViewerEffectV2> = emptyList(),
)

/**
 * Pure viewer reducer. No coroutines, no platform calls: save/copy become
 * [MediaViewerEffectV2] values so the file name and the "original, not thumbnail"
 * rule are testable without a UI or a file system.
 */
object MediaViewerReducerV2 {

    fun reduce(state: MediaViewerUiStateV2, event: MediaViewerEventV2): MediaViewerReductionV2 =
        when (event) {
            is MediaViewerEventV2.PageChanged -> {
                if (state.items.isEmpty()) {
                    MediaViewerReductionV2(state)
                } else {
                    MediaViewerReductionV2(
                        state.copy(page = event.page.coerceIn(0, state.items.lastIndex)),
                    )
                }
            }

            MediaViewerEventV2.ToggleSource -> {
                if (!state.canToggleSource) {
                    MediaViewerReductionV2(state)
                } else {
                    MediaViewerReductionV2(
                        state.copy(
                            source = when (state.source) {
                                MediaViewerSourceV2.Original -> MediaViewerSourceV2.Thumbnail
                                MediaViewerSourceV2.Thumbnail -> MediaViewerSourceV2.Original
                            },
                        ),
                    )
                }
            }

            MediaViewerEventV2.Save -> {
                val item = state.currentItem
                when {
                    item == null || state.busy -> MediaViewerReductionV2(state)
                    else -> MediaViewerReductionV2(
                        state = state.copy(status = MediaViewerStatusV2.Working("正在保存图片…")),
                        effects = listOf(
                            MediaViewerEffectV2.SaveImage(
                                url = item.url,
                                fileName = MediaSaveNamingV2.fileNameFor(item, state.page),
                            ),
                        ),
                    )
                }
            }

            MediaViewerEventV2.CopyImage -> {
                val item = state.currentItem
                when {
                    item == null || state.busy -> MediaViewerReductionV2(state)
                    else -> MediaViewerReductionV2(
                        state = state.copy(status = MediaViewerStatusV2.Working("正在复制图片…")),
                        effects = listOf(MediaViewerEffectV2.CopyImage(item.url)),
                    )
                }
            }

            MediaViewerEventV2.Share -> {
                val item = state.currentItem
                when {
                    item == null || state.busy -> MediaViewerReductionV2(state)
                    else -> MediaViewerReductionV2(
                        state = state.copy(status = MediaViewerStatusV2.Working("正在分享…")),
                        effects = listOf(
                            MediaViewerEffectV2.ShareImage(
                                url = item.url,
                                title = item.description?.takeIf { it.isNotBlank() },
                            ),
                        ),
                    )
                }
            }

            is MediaViewerEventV2.SaveSucceeded -> MediaViewerReductionV2(
                state.copy(
                    status = MediaViewerStatusV2.Message(
                        text = if (event.path.isBlank()) "已保存图片" else "已保存到 ${event.path}",
                        success = true,
                    ),
                ),
            )

            is MediaViewerEventV2.SaveFailed -> MediaViewerReductionV2(
                state.copy(status = MediaViewerStatusV2.Message("保存失败：${event.message}", false)),
            )

            MediaViewerEventV2.CopySucceeded -> MediaViewerReductionV2(
                state.copy(status = MediaViewerStatusV2.Message("已复制图片到剪贴板", true)),
            )

            is MediaViewerEventV2.CopyFailed -> MediaViewerReductionV2(
                state.copy(status = MediaViewerStatusV2.Message("复制失败：${event.message}", false)),
            )

            // Desktop's ShareService writes the link to the clipboard, so the message
            // states exactly what happened instead of claiming a share sheet opened.
            MediaViewerEventV2.ShareSucceeded -> MediaViewerReductionV2(
                state.copy(
                    status = MediaViewerStatusV2.Message("已复制原图链接，可粘贴分享", true),
                ),
            )

            is MediaViewerEventV2.ShareFailed -> MediaViewerReductionV2(
                state.copy(status = MediaViewerStatusV2.Message("分享失败：${event.message}", false)),
            )

            MediaViewerEventV2.ClearStatus -> MediaViewerReductionV2(
                state.copy(status = MediaViewerStatusV2.Idle),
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
object MediaSaveNamingV2 {

    private const val MAX_STEM = 60

    fun fileNameFor(item: ThreadMediaItemV2, pageIndex: Int = 0): String {
        val path = item.url.substringBefore('#').substringBefore('?')
        val segment = path.substringAfterLast('/')
        val extension = MediaTypeDetectorV2.extensionOf(item.url)
            ?.takeIf { MediaTypeDetectorV2.kindFromExtension(it) != null }
            ?: MediaTypeDetectorV2.defaultExtension(
                MediaTypeDetectorV2.detect(item.url).takeIf { it != MediaKindV2.Other }
                    ?: MediaKindV2.Image,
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
