package ai.saniou.thread.feature.settings

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadFilterBar
import ai.saniou.coreui.patterns.ThreadFilterItem
import ai.saniou.coreui.patterns.ThreadSection
import ai.saniou.thread.domain.model.collection.SmartCollection
import ai.saniou.thread.domain.model.collection.SmartCollectionGroup
import ai.saniou.thread.domain.model.collection.SmartCollectionSort
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_delete_named
import thread.composeapp.generated.resources.filter_bookmarked_only
import thread.composeapp.generated.resources.filter_unread_only
import thread.composeapp.generated.resources.s_06f94a77b2
import thread.composeapp.generated.resources.s_2c3ece162f
import thread.composeapp.generated.resources.s_31e11f96c9
import thread.composeapp.generated.resources.s_32d9d4ba90
import thread.composeapp.generated.resources.s_3cce4b557d
import thread.composeapp.generated.resources.s_3f01ff8d8d
import thread.composeapp.generated.resources.s_44ceb01368
import thread.composeapp.generated.resources.s_4e2f1163fc
import thread.composeapp.generated.resources.s_73e3355932
import thread.composeapp.generated.resources.s_9301c30bde
import thread.composeapp.generated.resources.s_97d8a6c05b
import thread.composeapp.generated.resources.s_9a1c91d13c
import thread.composeapp.generated.resources.s_9ab6e56a49
import thread.composeapp.generated.resources.s_c0a9a35642
import thread.composeapp.generated.resources.s_c38cfe81c7
import thread.composeapp.generated.resources.s_dc35af8d69
import thread.composeapp.generated.resources.s_e5b4eb9f7c

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SmartCollectionsSection(
    collections: List<SmartCollection>,
    onEvent: (SyncSettingsContract.Event) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    var name by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var unreadOnly by remember { mutableStateOf(false) }
    var bookmarkedOnly by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(SmartCollectionSort.NEWEST) }
    var groupBy by remember { mutableStateOf(SmartCollectionGroup.NONE) }

    val sortItems = SmartCollectionSort.entries.map { option ->
        ThreadFilterItem(
            id = option.name,
            label = when (option) {
                SmartCollectionSort.NEWEST -> stringResource(Res.string.s_44ceb01368)
                SmartCollectionSort.OLDEST -> stringResource(Res.string.s_4e2f1163fc)
                SmartCollectionSort.RELEVANCE -> stringResource(Res.string.s_3f01ff8d8d)
            },
            selected = sort == option,
        )
    }
    val groupItems = SmartCollectionGroup.entries.map { option ->
        ThreadFilterItem(
            id = option.name,
            label = when (option) {
                SmartCollectionGroup.NONE -> stringResource(Res.string.s_73e3355932)
                SmartCollectionGroup.SOURCE -> stringResource(Res.string.s_2c3ece162f)
                SmartCollectionGroup.CONTENT_KIND -> stringResource(Res.string.s_c0a9a35642)
                SmartCollectionGroup.AUTHOR -> stringResource(Res.string.s_3cce4b557d)
            },
            selected = groupBy == option,
        )
    }

    ThreadSection(
        title = stringResource(Res.string.s_9ab6e56a49),
        description = stringResource(Res.string.s_9301c30bde),
    ) {
        ThreadTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(Res.string.s_06f94a77b2),
            modifier = Modifier.fillMaxWidth(),
        )
        ThreadTextField(
            value = query,
            onValueChange = { query = it },
            label = stringResource(Res.string.s_31e11f96c9),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            ThreadChip(
                label = stringResource(Res.string.filter_unread_only),
                onClick = { unreadOnly = !unreadOnly },
                selected = unreadOnly,
            )
            ThreadChip(
                label = stringResource(Res.string.filter_bookmarked_only),
                onClick = { bookmarkedOnly = !bookmarkedOnly },
                selected = bookmarkedOnly,
            )
        }
        Text(
            text = stringResource(Res.string.s_dc35af8d69),
            style = MaterialTheme.typography.labelLarge,
        )
        ThreadFilterBar(
            items = sortItems,
            onSelect = { item ->
                sort = SmartCollectionSort.entries.first { it.name == item.id }
            },
        )
        Text(
            text = stringResource(Res.string.s_97d8a6c05b),
            style = MaterialTheme.typography.labelLarge,
        )
        ThreadFilterBar(
            items = groupItems,
            onSelect = { item ->
                groupBy = SmartCollectionGroup.entries.first { it.name == item.id }
            },
        )
        ThreadButton(
            onClick = {
                onEvent(
                    SyncSettingsContract.Event.SaveSmartCollection(
                        name,
                        query,
                        unreadOnly,
                        bookmarkedOnly,
                        sort,
                        groupBy,
                    ),
                )
                name = ""
                query = ""
                unreadOnly = false
                bookmarkedOnly = false
            },
            text = stringResource(Res.string.s_9a1c91d13c),
            enabled = name.isNotBlank() && (query.isNotBlank() || unreadOnly || bookmarkedOnly),
        )
        collections.forEach { collection ->
            SmartCollectionRow(
                collection = collection,
                onMove = { delta ->
                    onEvent(SyncSettingsContract.Event.MoveSmartCollection(collection.id, delta))
                },
                onTogglePinned = {
                    onEvent(
                        SyncSettingsContract.Event.ToggleSmartCollectionPinned(
                            collection.id,
                            !collection.pinned,
                        ),
                    )
                },
                onDelete = {
                    onEvent(SyncSettingsContract.Event.DeleteSmartCollection(collection.id))
                },
            )
        }
    }
}

@Composable
private fun SmartCollectionRow(
    collection: SmartCollection,
    onMove: (Int) -> Unit,
    onTogglePinned: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    ThreadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = collection.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${collection.description} · ${collection.sort.name.lowercase()} · " +
                        collection.groupBy.name.lowercase(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ThreadIconButton(
                icon = Icons.Default.KeyboardArrowUp,
                contentDescription = stringResource(Res.string.s_c38cfe81c7, collection.name),
                onClick = { onMove(-1) },
                variant = ThreadIconButtonVariant.Ghost,
            )
            ThreadIconButton(
                icon = Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(Res.string.s_e5b4eb9f7c, collection.name),
                onClick = { onMove(1) },
                variant = ThreadIconButtonVariant.Ghost,
            )
            ThreadIconButton(
                icon = if (collection.pinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                contentDescription = stringResource(Res.string.s_32d9d4ba90, collection.name),
                onClick = onTogglePinned,
                variant = ThreadIconButtonVariant.Ghost,
            )
            ThreadIconButton(
                icon = Icons.Default.DeleteOutline,
                contentDescription = stringResource(
                    Res.string.action_delete_named,
                    collection.name,
                ),
                onClick = onDelete,
                variant = ThreadIconButtonVariant.Ghost,
            )
        }
    }
}
