package ai.saniou.coreui.atoms

import ai.saniou.coreui.widgets.NetworkImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Fixed avatar sizes; the scale is product-wide so rows stay aligned. */
enum class ThreadAvatarSize(val box: Dp) {
    Xs(24.dp),
    Sm(32.dp),
    Md(40.dp),
    Lg(56.dp),
}

/**
 * Circular avatar with an image and an initials fallback.
 *
 * [contentDescription] is supplied by the caller: it should name the person or
 * source, not the image. When [url] is blank or the name is all that is known,
 * the component renders [initials] (or derives them from [name]).
 */
@Composable
fun ThreadAvatar(
    contentDescription: String,
    modifier: Modifier = Modifier,
    url: String? = null,
    name: String? = null,
    initials: String? = null,
    size: ThreadAvatarSize = ThreadAvatarSize.Md,
) {
    val fallback = initials ?: name?.let { threadInitials(it) } ?: "?"
    val shape = CircleShape
    Box(
        modifier = modifier
            .size(size.box)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clearAndSetSemantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        if (!url.isNullOrBlank()) {
            NetworkImage(
                imageUrl = url,
                modifier = Modifier.size(size.box).clip(shape),
                contentDescription = null,
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = fallback,
                style = when (size) {
                    ThreadAvatarSize.Xs -> MaterialTheme.typography.labelSmall
                    ThreadAvatarSize.Sm -> MaterialTheme.typography.labelMedium
                    ThreadAvatarSize.Md -> MaterialTheme.typography.titleSmall
                    ThreadAvatarSize.Lg -> MaterialTheme.typography.titleLarge
                },
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
            )
        }
    }
}

/**
 * Derives up to two initials from a display name.
 *
 * Latin names use the first letter of the first two words; CJK names use the
 * first character. Empty or blank input yields `"?"` so the avatar never renders
 * an empty circle.
 */
fun threadInitials(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return "?"
    val parts = trimmed.split(' ', '\t', '\n').filter { it.isNotBlank() }
    val latin = parts.all { part -> part.first().code < 0x2E80 }
    return if (latin && parts.size >= 2) {
        "${parts[0].first()}${parts[1].first()}".uppercase()
    } else if (latin) {
        parts.first().take(2).uppercase()
    } else {
        trimmed.take(1)
    }
}
