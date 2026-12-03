package ai.saniou.coreui.v2.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.theme.ThreadSourceV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/** Badge tones from spec P14. */
enum class ThreadBadgeTone { Neutral, Accent, Ok, Warn, Danger, Source }

/** A compact non-interactive status label (`PO`, `楼主`, unread count). */
@Composable
fun ThreadBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: ThreadBadgeTone = ThreadBadgeTone.Neutral,
    source: ThreadSourceV2? = null,
) {
    val colors = ThreadThemeV2.colors
    val (container, content) = threadBadgeColorsV2(tone, source)
    val display = threadBadgeTextV2(text)
    Box(
        modifier = modifier
            .heightIn(min = 18.dp)
            .background(container, RoundedCornerShape(ThreadThemeV2.radii.xs))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = display,
            style = ThreadThemeV2.typography.micro,
            color = content,
            maxLines = 1,
        )
    }
}

/** A 6dp dot for unread/source/health indicators. */
@Composable
fun ThreadBadgeDot(
    modifier: Modifier = Modifier,
    tone: ThreadBadgeTone = ThreadBadgeTone.Neutral,
    source: ThreadSourceV2? = null,
    size: Dp = 6.dp,
) {
    val (container, _) = threadBadgeColorsV2(tone, source)
    Box(
        modifier = modifier
            .size(size)
            .background(container, CircleShape),
    )
}

/**
 * A non-interactive tag: outline + micro text. Used for topic tags and source
 * labels; interactive filtering uses [ThreadFilterChip].
 */
@Composable
fun ThreadTag(
    text: String,
    modifier: Modifier = Modifier,
    source: ThreadSourceV2? = null,
) {
    val colors = ThreadThemeV2.colors
    val content = if (source != null) {
        colors.sourceAccents.accentFor(source).color
    } else {
        colors.inkMuted
    }
    Row(
        modifier = modifier
            .heightIn(min = 20.dp)
            .border(1.dp, colors.hairline, RoundedCornerShape(ThreadThemeV2.radii.xs))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(text = text, style = ThreadThemeV2.typography.micro, color = content, maxLines = 1)
    }
}

@Composable
private fun threadBadgeColorsV2(
    tone: ThreadBadgeTone,
    source: ThreadSourceV2?,
): Pair<Color, Color> {
    val colors = ThreadThemeV2.colors
    return when (tone) {
        ThreadBadgeTone.Neutral -> colors.surfaceSunken to colors.inkSecondary
        ThreadBadgeTone.Accent -> colors.accentSoft to colors.onAccentSoft
        ThreadBadgeTone.Ok -> colors.okSoft to colors.ok
        ThreadBadgeTone.Warn -> colors.warnSoft to colors.warn
        ThreadBadgeTone.Danger -> colors.dangerSoft to colors.danger
        ThreadBadgeTone.Source -> {
            val accent = source?.let { colors.sourceAccents.accentFor(it) }
            if (accent != null) {
                accent.soft to accent.color
            } else {
                colors.surfaceSunken to colors.inkMuted
            }
        }
    }
}

/** `99+` for counts; never more than three glyphs. */
private fun threadBadgeTextV2(text: String): String {
    val count = text.toIntOrNull() ?: return text
    return if (count > 99) "99+" else count.toString()
}
