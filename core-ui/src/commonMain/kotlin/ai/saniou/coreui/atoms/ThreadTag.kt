package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.threadRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Labelled metadata pill ("已解决", "置顶", tone-coded source state).
 *
 * Replaces `MetricPill` / `PoTag` / `MetadataBadge`: one height, one radius, one
 * tone palette. Unlike [ThreadBadge] it is wide and can carry an icon slot.
 */
@Composable
fun ThreadTag(
    text: String,
    modifier: Modifier = Modifier,
    tone: ThreadTone = ThreadTone.Neutral,
    leadingIcon: (@Composable () -> Unit)? = null,
    dotColor: Color? = null,
) {
    val colors = threadToneColors(tone)
    Row(
        modifier = modifier
            .height(24.dp)
            .clip(MaterialTheme.threadRadius.chipShape())
            .background(colors.container)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (dotColor != null) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        leadingIcon?.invoke()
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = colors.content,
            maxLines = 1,
        )
    }
}
