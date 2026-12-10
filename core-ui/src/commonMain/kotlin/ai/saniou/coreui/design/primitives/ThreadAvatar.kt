package ai.saniou.coreui.design.primitives

import ai.saniou.coreui.design.tokens.ThreadAccent
import ai.saniou.coreui.design.tokens.ThreadColorScheme
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/** Test tag on the initials disc an avatar keeps under (and instead of) a real picture. */
const val ThreadAvatarInitialsTestTag: String = "thread-avatar-initials"

/**
 * Avatar: the author's real picture when the model carries one, otherwise the initials disc.
 *
 * [url] is only ever a value the source reported — floors, inbox rows, search hits, feed and
 * channel rows and the profile each pass their own field, and a model without an avatar field
 * keeps its initials rather than an invented URL. The picture is drawn over the initials
 * through [ThreadRemoteImage]'s fallback slot, so a request in flight, a failed request and a
 * blank URL all leave exactly the same legible disc on screen instead of a grey rectangle.
 *
 * The initials tint is a deterministic hash of [name] into the six authored accent pairs of
 * the *active* theme, so the pair `onAccentSoft` on `accentSoft` is exactly the combination
 * `ThreadTokenParityTest` asserts for all 24 schemes. Nothing here invents a colour or a
 * gradient.
 *
 * The initial is decorative when the author name is printed next to it; pass
 * [contentDescription] only when the avatar stands alone.
 */
@Composable
fun ThreadAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = ThreadLayout.rowAvatar,
    contentDescription: String? = null,
    url: String? = null,
) {
    val initials: @Composable () -> Unit = { ThreadAvatarInitials(name = name, size = size) }
    val picture = url?.takeIf { it.isNotBlank() }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
    ) {
        if (picture == null) {
            initials()
        } else {
            ThreadRemoteImage(
                url = picture,
                contentDescription = null,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Crop,
                fallback = initials,
            )
        }
    }
}

/** The deterministic initials disc; the one place the avatar's tint is computed. */
@Composable
private fun ThreadAvatarInitials(name: String, size: Dp) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val palette = remember(colors.mode) {
        ThreadAccent.entries.map { seed -> ThreadColorScheme.of(colors.mode, seed) }
    }
    val tint = palette[threadStableHash(name) % palette.size]
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(tint.accentSoft)
            .testTag(ThreadAvatarInitialsTestTag),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = threadInitials(name),
            style = typography.label.copy(color = tint.onAccentSoft),
            maxLines = 1,
        )
    }
}

/** Stable, platform-independent hash: the same author keeps the same tint every launch. */
internal fun threadStableHash(text: String): Int {
    var hash = 0
    for (character in text) hash = hash * 31 + character.code
    return hash and 0x7FFFFFFF
}

/**
 * One CJK glyph or up to two Latin initials; never more than fits a 28dp disc.
 * A blank name falls back to `?` instead of an empty circle.
 */
internal fun threadInitials(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    if (trimmed.first().code >= CJK_START) return trimmed.first().toString()
    val words = trimmed.split(' ', '\u3000', '.', '_', '-').filter { it.isNotBlank() }
    return if (words.size >= 2) {
        (words[0].take(1) + words[1].take(1)).uppercase()
    } else {
        trimmed.take(2).uppercase()
    }
}

private const val CJK_START = 0x2E80
