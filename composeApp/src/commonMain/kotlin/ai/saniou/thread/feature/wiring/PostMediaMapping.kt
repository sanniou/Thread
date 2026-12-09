package ai.saniou.thread.feature.wiring

import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.MediaRef
import ai.saniou.coreui.components.media.MediaTypeDetector
import ai.saniou.coreui.components.media.MediaUrlExtractor
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.feature.thread.PostMedia

/**
 * A post's media after classification: the image grid and the video/audio clips.
 *
 * Connector payloads are not uniform — Discourse `![name|video](url)` uploads and
 * Tieba media entries arrive in the same `images` list as pictures — so the split
 * happens once, here, instead of every composable guessing from the URL.
 */
internal data class PostMediaSplit(
    val images: List<PostMedia> = emptyList(),
    val clips: List<MediaRef> = emptyList(),
)

internal fun Image.toPostMedia(id: String): PostMedia = PostMedia(
    id = id,
    url = originalUrl,
    thumbnailUrl = thumbnailUrl.takeIf { it.isNotBlank() && it != originalUrl },
    width = width,
    height = height,
    description = name,
    kind = MediaTypeDetector.detect(
        url = originalUrl,
        extensionHint = extension,
    ),
)

/**
 * Splits [images] by kind, then appends the video/audio URLs found in [body].
 *
 * A URL delivered by both paths is kept once (the attachment wins, because it
 * carries the poster/thumbnail). Images found in the body are not added: the grid
 * already owns them and the body parser drops them on purpose.
 */
internal fun postMediaSplit(
    images: List<Image>,
    body: String,
    idPrefix: String,
): PostMediaSplit {
    val mapped = images.mapIndexed { index, image -> image.toPostMedia("$idPrefix-$index") }
    val imageSlots = mapped.filter { it.kind == MediaKind.Image }
    val attachmentClips = mapped
        .filter { it.kind != MediaKind.Image }
        .map { media ->
            MediaRef(
                url = media.url,
                kind = media.kind,
                posterUrl = media.thumbnailUrl,
                label = media.description,
            )
        }
    val bodyClips = MediaUrlExtractor.extract(body)
    return PostMediaSplit(
        images = imageSlots,
        clips = (attachmentClips + bodyClips).distinctBy { it.url },
    )
}

/** Article bodies have no structured attachment list; only body URLs can be clips. */
internal fun articleMedia(body: String): List<MediaRef> = MediaUrlExtractor.extract(body)
