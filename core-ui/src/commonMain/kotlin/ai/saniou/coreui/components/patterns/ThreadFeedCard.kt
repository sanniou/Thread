package ai.saniou.coreui.components.patterns

import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

const val FEED_CARD_TAG: String = "thread-feed-card"

/**
 * Card chrome for the feed's card grammar (reference `forum_page.dart:640-760`: a card is the
 * same row plus a surface, a hairline and room for the excerpt).
 *
 * The chrome owns no click handling on purpose: the row inside stays the interactive element, so
 * selection, long-press, hover actions and the roving keyboard cursor keep working exactly as
 * they do in the compact list. Painting the surface here keeps one border/radius/inset definition
 * for every card host.
 */
@Composable
fun ThreadFeedCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = ThreadTheme.colors
    val radii = ThreadTheme.radii
    val spacing = ThreadTheme.spacing
    val shape = RoundedCornerShape(radii.md)
    Column(
        modifier = modifier
            .padding(horizontal = spacing.s3, vertical = spacing.s2)
            .background(
                color = when {
                    selected -> colors.accentSoft
                    highlighted -> colors.surfaceSunken
                    else -> colors.surface
                },
                shape = shape,
            )
            .border(width = 1.dp, color = colors.hairline, shape = shape)
            .padding(horizontal = spacing.s4, vertical = spacing.s3)
            .testTag(FEED_CARD_TAG),
        content = content,
    )
}
