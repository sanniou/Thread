package ai.saniou.reader.workflow.reader

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadTextStyles
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.action_add_feed_source
import thread.feature_reader.generated.resources.s_4a8be83972
import thread.feature_reader.generated.resources.s_7a124b0cee
import thread.feature_reader.generated.resources.s_b7f317d76b
import thread.feature_reader.generated.resources.s_badc7c8a1d
import thread.feature_reader.generated.resources.s_e1d8a5a688
import thread.feature_reader.generated.resources.s_f511238a87
import thread.feature_reader.generated.resources.s_f9f25fb227

/** Test seam: marks the reader's empty-state surface for page-level UI smoke tests. */
internal const val READER_EMPTY_SLOT_TAG = "reader-empty-state"

/**
 * Empty surface for the reader list.
 *
 * Only three situations exist and each one carries a single primary action:
 * no source yet (add), nothing matches the query (no action), otherwise refresh.
 */
@Composable
internal fun ReaderEmptyState(
    isSearchActive: Boolean,
    query: String,
    hasSources: Boolean,
    onAddSource: () -> Unit,
    onRefreshAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val textStyles = MaterialTheme.threadTextStyles
    Box(modifier.fillMaxSize().testTag(READER_EMPTY_SLOT_TAG), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .padding(horizontal = spacing.xl, vertical = spacing.xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(
                imageVector = if (isSearchActive) Icons.Default.SearchOff else Icons.Default.Inbox,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = when {
                    isSearchActive -> stringResource(Res.string.s_f9f25fb227)
                    !hasSources -> stringResource(Res.string.s_f511238a87)
                    else -> stringResource(Res.string.s_4a8be83972)
                },
                style = textStyles.cardTitle,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = when {
                    isSearchActive -> stringResource(Res.string.s_badc7c8a1d, query)
                    !hasSources -> stringResource(Res.string.s_b7f317d76b)
                    else -> stringResource(Res.string.s_7a124b0cee)
                },
                style = textStyles.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            when {
                isSearchActive -> Unit
                !hasSources -> ThreadButton(
                    onClick = onAddSource,
                    text = stringResource(Res.string.action_add_feed_source),
                    variant = ThreadButtonVariant.Tertiary,
                )

                else -> ThreadButton(
                    onClick = onRefreshAll,
                    text = stringResource(Res.string.s_e1d8a5a688),
                    variant = ThreadButtonVariant.Tertiary,
                )
            }
        }
    }
}
