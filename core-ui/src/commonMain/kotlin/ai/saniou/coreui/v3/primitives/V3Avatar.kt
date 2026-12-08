package ai.saniou.coreui.v3.primitives

import ai.saniou.coreui.v3.tokens.ThreadV3AccentSeed
import ai.saniou.coreui.v3.tokens.ThreadV3ColorScheme
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/**
 * Initials avatar: a deterministic tint from the name, never a random or downloaded image.
 *
 * The tint is one of the six authored accent pairs of the *active* theme, so the pair
 * `onAccentSoft` on `accentSoft` is exactly the combination `V3TokenParityTest` asserts
 * for all 24 schemes. Nothing here invents a colour or a gradient.
 *
 * The initial is decorative when the author name is printed next to it; pass
 * [contentDescription] only when the avatar stands alone.
 */
@Composable
fun V3Avatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = ThreadV3Layout.rowAvatar,
    contentDescription: String? = null,
) {
    val colors = ThreadV3Theme.colors
    val typography = ThreadV3Theme.typography
    val palette = remember(colors.mode) {
        ThreadV3AccentSeed.entries.map { seed -> ThreadV3ColorScheme.of(colors.mode, seed) }
    }
    val tint = palette[v3StableHash(name) % palette.size]
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(tint.accentSoft)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = v3Initials(name),
            style = typography.label.copy(color = tint.onAccentSoft),
            maxLines = 1,
        )
    }
}

/** Stable, platform-independent hash: the same author keeps the same tint every launch. */
internal fun v3StableHash(text: String): Int {
    var hash = 0
    for (character in text) hash = hash * 31 + character.code
    return hash and 0x7FFFFFFF
}

/**
 * One CJK glyph or up to two Latin initials; never more than fits a 28dp disc.
 * A blank name falls back to `?` instead of an empty circle.
 */
internal fun v3Initials(name: String): String {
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
