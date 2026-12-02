package ai.saniou.forum.ui.components

import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.spacing
import ai.saniou.thread.domain.source.SearchSuggestion
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.search_suggestion_forum_suffix

/**
 * Horizontal keyword suggestions shared by forum search and global search.
 *
 * Forum-typed suggestions render with a search hint and are still tappable: the
 * caller decides whether to run a thread search or jump into that forum.
 */
@Composable
fun SearchSuggestionRow(
    suggestions: List<SearchSuggestion>,
    onSelect: (SearchSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (suggestions.isEmpty()) return
    val spacing = MaterialTheme.spacing
    val forumSuffix = stringResource(Res.string.search_suggestion_forum_suffix)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Default.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 4.dp),
        )
        suggestions.forEach { suggestion ->
            ThreadChip(
                label = suggestionLabel(suggestion, forumSuffix),
                onClick = { onSelect(suggestion) },
                variant = ThreadChipVariant.Assist,
                tone = if (suggestion.isForum) ThreadTone.Brand else ThreadTone.Neutral,
            )
        }
    }
}

/** Forum suggestions are prefixed so「进吧」and「搜关键词」stay distinguishable. */
internal fun suggestionLabel(suggestion: SearchSuggestion, forumSuffix: String): String =
    if (suggestion.isForum) "${suggestion.text} · $forumSuffix" else suggestion.text
