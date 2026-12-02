package ai.saniou.forum.workflow.topicdetail

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadSkeleton
import ai.saniou.coreui.atoms.ThreadSkeletonShape
import ai.saniou.coreui.foundation.spacing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.be_first_reply
import thread.feature_forum.generated.resources.no_replies
import thread.feature_forum.generated.resources.refresh

@Composable
internal fun TopicReplySkeleton(modifier: Modifier = Modifier) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(spacing.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ThreadSkeleton(shape = ThreadSkeletonShape.Circle, height = spacing.xxl)
            Spacer(modifier = Modifier.size(spacing.sm))
            Column {
                ThreadSkeleton(shape = ThreadSkeletonShape.Line, width = spacing.huge * 3)
                Spacer(modifier = Modifier.size(spacing.xs))
                ThreadSkeleton(
                    shape = ThreadSkeletonShape.Line,
                    width = spacing.huge * 2,
                    height = spacing.md,
                )
            }
        }
        Spacer(modifier = Modifier.size(spacing.md))
        ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.size(spacing.xs))
        ThreadSkeleton(shape = ThreadSkeletonShape.Line, modifier = Modifier.fillMaxWidth(0.7f))
    }
}

/** Reply-surface empty state; the hero above stays visible. */
@Composable
fun TopicEmptyReplies(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = spacing.huge * 2),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                modifier = Modifier.size(spacing.xxl),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(Res.string.no_replies),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(Res.string.be_first_reply),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ThreadButton(
                onClick = onRefresh,
                text = stringResource(Res.string.refresh),
                variant = ThreadButtonVariant.Secondary,
            )
        }
    }
}
