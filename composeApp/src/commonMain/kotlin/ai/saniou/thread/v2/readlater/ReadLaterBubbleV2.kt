package ai.saniou.thread.v2.readlater

import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val READ_LATER_BUBBLE_TAG = "v2-read-later-bubble"

/**
 * Floating 稍后读 entry.
 *
 * The count is the repository's own `observeCount()` — the same number the queue
 * page shows — so the bubble never advertises items that are not there. It is
 * hidden at zero and while the Library destination is open (the queue has its own
 * tab there, and a bubble pointing at the page you are looking at is noise).
 */
@Composable
fun ReadLaterBubbleV2(
    count: Long,
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!visible || count <= 0L) return
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    Row(
        modifier = modifier
            .padding(end = spacing.s4, bottom = spacing.s5)
            .shadow(6.dp, RoundedCornerShape(50))
            .clip(RoundedCornerShape(50))
            .background(colors.surfaceRaised)
            .clickable(onClick = onClick)
            .testTag(READ_LATER_BUBBLE_TAG)
            .padding(horizontal = spacing.s4, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Icon(
            imageVector = Icons.Outlined.Bookmarks,
            contentDescription = null,
            tint = colors.inkSecondary,
            modifier = Modifier.padding(end = 2.dp),
        )
        Text(text = "稍后读", style = typography.uiBody, color = colors.ink)
        ThreadBadge(text = count.toString(), tone = ThreadBadgeTone.Accent)
    }
}
