package ai.saniou.coreui.components.primitives

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme

/** Avatar sizes from spec P15. */
enum class ThreadAvatarSize(val size: Dp) {
    Xs(20.dp),
    Sm(24.dp),
    Md(32.dp),
    Lg(40.dp),
    Xl(56.dp),
}

/**
 * P15 Avatar: image or initial fallback, optional source ring and presence dot.
 *
 * - [loading] renders a skeleton circle.
 * - A null [painter] falls back to initials (never an empty circle).
 * - A 1.5dp [source] ring marks the thread author; identity, never chrome.
 */
@Composable
fun ThreadAvatar(
    name: String,
    modifier: Modifier = Modifier,
    painter: Painter? = null,
    size: ThreadAvatarSize = ThreadAvatarSize.Sm,
    source: ThreadSource? = null,
    presence: Boolean = false,
    loading: Boolean = false,
    contentDescription: String? = name,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val ringColor = source?.let { colors.sourceAccents.accentFor(it).color }

    if (loading) {
        ThreadSkeletonAvatar(modifier = modifier, size = size.size)
        return
    }

    Box(
        modifier = modifier
            .size(size.size)
            .then(
                if (ringColor != null) Modifier.border(1.5.dp, ringColor, CircleShape) else Modifier,
            )
            .padding(if (ringColor != null) 1.5.dp else 0.dp)
            .clip(CircleShape)
            // `surfaceSunken` is darker than the page on Graphite/Amoled, so a letter avatar
            // dissolved into the background. `surfaceRaised` plus a hairline ring keeps the
            // circle legible on every polarity without turning it into a chip.
            .background(colors.surfaceRaised)
            .border(1.dp, colors.hairline, CircleShape)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        if (painter != null) {
            Image(
                painter = painter,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = name.trim().take(1).uppercase(),
                style = when (size) {
                    ThreadAvatarSize.Xs, ThreadAvatarSize.Sm -> typography.micro
                    else -> typography.label
                },
                color = colors.inkSecondary,
                maxLines = 1,
                textAlign = TextAlign.Center,
            )
        }
        if (presence) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(colors.ok)
                    .border(1.5.dp, colors.canvas, CircleShape),
            )
        }
    }
}
