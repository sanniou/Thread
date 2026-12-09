package ai.saniou.coreui.components.content

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf

/** Inline emoticon size in a rendered body, in sp. */
enum class BodyEmojiSize(val sizeSp: Int) {
    Small(14),
    Normal(18),
    Large(24),
}

/**
 * The reader's content-display choices, provided once above every rendered body.
 *
 * The same local reaches the thread floor, the nested tree, the composer preview,
 * search hit bodies and the article body because they all render through
 * [ThreadRichBody]. A surface that does not provide it gets the historical look
 * (previews on, stock emoji, no pangu spacing), so previews and tests are unchanged.
 *
 * [showImages] / [showVideo] are read by the post composer surfaces that own media
 * slots (the body renderer never mounts a media grid itself); they live here so one
 * preference document can be provided once instead of threading five parameters
 * through every page.
 */
@Immutable
data class BodyDisplay(
    val panguSpacing: Boolean = false,
    val showLinkPreviews: Boolean = true,
    val emojiSize: BodyEmojiSize = BodyEmojiSize.Normal,
    val showImages: Boolean = true,
    val showVideo: Boolean = true,
)

val LocalBodyDisplay = compositionLocalOf { BodyDisplay() }
