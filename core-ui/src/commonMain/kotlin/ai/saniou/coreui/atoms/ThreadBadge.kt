package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.threadRadius
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * Small count or state pill ("12", "new").
 *
 * Neutral by default; pick a [ThreadTone] for success/warning/danger emphasis.
 * Text-only pills use [ThreadTag] instead.
 */
@Composable
fun ThreadBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: ThreadTone = ThreadTone.Neutral,
) {
    val colors = threadToneColors(tone)
    Row(
        modifier = modifier
            .height(20.dp)
            .clip(MaterialTheme.threadRadius.chipShape())
            .background(colors.container)
            .defaultMinSize(minWidth = 20.dp)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = colors.content,
            maxLines = 1,
        )
    }
}
