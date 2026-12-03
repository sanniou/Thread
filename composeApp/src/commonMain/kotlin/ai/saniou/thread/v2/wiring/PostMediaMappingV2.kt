package ai.saniou.thread.v2.wiring

import ai.saniou.coreui.v2.media.MediaKindV2
import ai.saniou.coreui.v2.media.MediaRefV2
import ai.saniou.coreui.v2.media.MediaTypeDetectorV2
import ai.saniou.coreui.v2.media.MediaUrlExtractorV2
import ai.saniou.thread.domain.model.forum.Image
import ai.saniou.thread.v2.thread.PostMediaV2

/**
 * A post's media after classification: the image grid and the video/audio clips.
 *
 * Connector payloads are not uniform — Discourse `![name|video](url)` uploads and
 * Tieba media entries arrive in the same `images` list as pictures — so the split
 * happens once, here, instead of every composable guessing from the URL.
 */
internal data class PostMediaSplitV2(
    val images: List<PostMediaV2> = emptyList(),
    val clips: List<MediaRefV2> = emptyList(),
)

internal fun Image.toPostMediaV2(id: String): PostMediaV2 = PostMediaV2(
    id = id,
    url = originalUrl,
    thumbnailUrl = thumbnailUrl.takeIf { it.isNotBlank() && it != originalUrl },
    width = width,
    height = height,
    description = name,
    kind = MediaTypeDetectorV2.detect(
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
internal fun postMediaSplitV2(
    images: List<Image>,
    body: String,
    idPrefix: String,
): PostMediaSplitV2 {
    val mapped = images.mapIndexed { index, image -> image.toPostMediaV2("$idPrefix-$index") }
    val imageSlots = mapped.filter { it.kind == MediaKindV2.Image }
    val attachmentClips = mapped
        .filter { it.kind != MediaKindV2.Image }
        .map { media ->
            MediaRefV2(
                url = media.url,
                kind = media.kind,
                posterUrl = media.thumbnailUrl,
                label = media.description,
            )
        }
    val bodyClips = MediaUrlExtractorV2.extract(body)
    return PostMediaSplitV2(
        images = imageSlots,
        clips = (attachmentClips + bodyClips).distinctBy { it.url },
    )
}

/** Article bodies have no structured attachment list; only body URLs can be clips. */
internal fun articleMediaV2(body: String): List<MediaRefV2> = MediaUrlExtractorV2.extract(body)
