package ai.saniou.forum.workflow.topic.components

import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.theme.Dimens
import ai.saniou.coreui.theme.threadAnimateItem
import androidx.compose.foundation.lazy.items
import ai.saniou.forum.workflow.home.StylizedForumItem
import ai.saniou.forum.workflow.home.SubCategoryBoxItem
import ai.saniou.thread.domain.model.forum.Channel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.label_sub_channels

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubForumList(
    subForums: List<Channel>,
    listViewStyle: String?,
    onForumClick: (Channel) -> Unit,
    modifier: Modifier = Modifier
) {
    if (subForums.isEmpty()) return

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(Res.string.label_sub_channels),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Dimens.padding_standard, top = Dimens.padding_medium, bottom = Dimens.padding_small)
        )

        // Horizontal filter row for sub-forums; shared chip behaviour and 44dp targets.
        ai.saniou.coreui.patterns.ThreadFilterBar(
            items = subForums.map { child ->
                ai.saniou.coreui.patterns.ThreadFilterItem(id = child.id, label = child.name)
            },
            onSelect = { item ->
                subForums.firstOrNull { it.id == item.id }?.let(onForumClick)
            },
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Dimens.padding_standard),
        )
    }
}