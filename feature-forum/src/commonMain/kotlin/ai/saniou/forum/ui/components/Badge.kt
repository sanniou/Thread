package ai.saniou.forum.ui.components

import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Forum metadata pill.
 *
 * Thin alias over [ThreadTag] so every badge in the forum shares one height,
 * radius and tone palette; callers pick a semantic [ThreadTone] instead of
 * pasting container/content colors.
 */
@Composable
fun Badge(
    text: String,
    modifier: Modifier = Modifier,
    tone: ThreadTone = ThreadTone.Neutral,
) {
    ThreadTag(text = text, modifier = modifier, tone = tone)
}
