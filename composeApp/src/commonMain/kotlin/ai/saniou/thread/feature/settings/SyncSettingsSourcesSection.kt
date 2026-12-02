package ai.saniou.thread.feature.settings

import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.atoms.ThreadTextField
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadSection
import ai.saniou.thread.domain.model.block.ContentBlock
import ai.saniou.thread.domain.model.block.ContentBlockType
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import thread.composeapp.generated.resources.content_block_add_keyword
import thread.composeapp.generated.resources.content_block_add_user
import thread.composeapp.generated.resources.content_block_desc
import thread.composeapp.generated.resources.content_block_empty
import thread.composeapp.generated.resources.content_block_keyword_label
import thread.composeapp.generated.resources.content_block_remove
import thread.composeapp.generated.resources.content_block_title
import thread.composeapp.generated.resources.content_block_type_keyword
import thread.composeapp.generated.resources.content_block_type_user
import thread.composeapp.generated.resources.content_block_user_id_label
import thread.composeapp.generated.resources.content_block_user_name_label
import thread.composeapp.generated.resources.label_display_name
import thread.composeapp.generated.resources.s_2eb291f695
import thread.composeapp.generated.resources.s_2f731abd93
import thread.composeapp.generated.resources.s_351619af9a
import thread.composeapp.generated.resources.s_6525ca3010
import thread.composeapp.generated.resources.s_71c9730dfe
import thread.composeapp.generated.resources.s_73bf8411b8

@Composable
internal fun SocialSourcesSection(
    sources: List<SocialSourceDescriptor>,
    onEvent: (SyncSettingsContract.Event) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    var name by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf("") }
    var accessToken by remember { mutableStateOf("") }

    ThreadSection(
        title = stringResource(Res.string.s_6525ca3010),
        description = stringResource(Res.string.s_2f731abd93),
    ) {
        ThreadTextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(Res.string.label_display_name),
            placeholder = stringResource(Res.string.s_71c9730dfe),
            modifier = Modifier.fillMaxWidth(),
        )
        ThreadTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = stringResource(Res.string.s_2eb291f695),
            placeholder = "https://mastodon.social",
            modifier = Modifier.fillMaxWidth(),
        )
        SyncedPasswordField(
            value = accessToken,
            onValueChange = { accessToken = it },
            label = stringResource(Res.string.s_73bf8411b8),
        )
        ThreadButton(
            onClick = {
                onEvent(
                    SyncSettingsContract.Event.SaveSocialSource(name, baseUrl, accessToken),
                )
                name = ""
                baseUrl = ""
                accessToken = ""
            },
            text = stringResource(Res.string.s_351619af9a),
            enabled = name.isNotBlank() && baseUrl.isNotBlank() && accessToken.isNotBlank(),
        )
        sources.forEach { source ->
            SocialSourceRow(
                source = source,
                onToggleEnabled = {
                    onEvent(SyncSettingsContract.Event.ToggleSocialSource(source))
                },
                onDelete = {
                    onEvent(SyncSettingsContract.Event.DeleteSocialSource(source.id))
                },
            )
        }
    }
}

@Composable
private fun SocialSourceRow(
    source: SocialSourceDescriptor,
    onToggleEnabled: () -> Unit,
    onDelete: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    ThreadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = source.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = source.baseUrl,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Switch(checked = source.enabled, onCheckedChange = { onToggleEnabled() })
            ThreadIconButton(
                icon = Icons.Default.DeleteOutline,
                contentDescription = stringResource(
                    Res.string.action_delete_named,
                    source.displayName,
                ),
                onClick = onDelete,
                variant = ThreadIconButtonVariant.Ghost,
            )
        }
    }
}

@Composable
internal fun ContentBlocksSection(
    blocks: List<ContentBlock>,
    onEvent: (SyncSettingsContract.Event) -> Unit,
) {
    val spacing = MaterialTheme.spacing
    var keywords by remember { mutableStateOf("") }
    var userId by remember { mutableStateOf("") }
    var userName by remember { mutableStateOf("") }

    ThreadSection(
        title = stringResource(Res.string.content_block_title),
        description = stringResource(Res.string.content_block_desc),
    ) {
        ThreadTextField(
            value = keywords,
            onValueChange = { keywords = it },
            label = stringResource(Res.string.content_block_keyword_label),
            modifier = Modifier.fillMaxWidth(),
        )
        ThreadButton(
            onClick = {
                onEvent(SyncSettingsContract.Event.AddKeywordBlock(keywords))
                keywords = ""
            },
            text = stringResource(Res.string.content_block_add_keyword),
            enabled = keywords.isNotBlank(),
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Sm,
        )
        ThreadTextField(
            value = userId,
            onValueChange = { userId = it },
            label = stringResource(Res.string.content_block_user_id_label),
            modifier = Modifier.fillMaxWidth(),
        )
        ThreadTextField(
            value = userName,
            onValueChange = { userName = it },
            label = stringResource(Res.string.content_block_user_name_label),
            modifier = Modifier.fillMaxWidth(),
        )
        ThreadButton(
            onClick = {
                onEvent(SyncSettingsContract.Event.AddUserBlock(userId, userName))
                userId = ""
                userName = ""
            },
            text = stringResource(Res.string.content_block_add_user),
            enabled = userId.isNotBlank() || userName.isNotBlank(),
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Sm,
        )
        if (blocks.isEmpty()) {
            Text(
                text = stringResource(Res.string.content_block_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            blocks.forEach { block ->
                ContentBlockRow(
                    block = block,
                    onRemove = {
                        onEvent(SyncSettingsContract.Event.RemoveContentBlock(block.id))
                    },
                )
            }
        }
    }
}

@Composable
private fun ContentBlockRow(block: ContentBlock, onRemove: () -> Unit) {
    val spacing = MaterialTheme.spacing
    ThreadCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val typeLabel = when (block.type) {
                    ContentBlockType.KEYWORD -> stringResource(Res.string.content_block_type_keyword)
                    ContentBlockType.USER -> stringResource(Res.string.content_block_type_user)
                }
                Text(typeLabel, style = MaterialTheme.typography.labelLarge)
                val detail = when (block.type) {
                    ContentBlockType.KEYWORD -> block.keywords.joinToString(" · ")
                    ContentBlockType.USER -> listOfNotNull(
                        block.userName?.takeIf { it.isNotBlank() },
                        block.userId?.takeIf { it.isNotBlank() }?.let { "id=$it" },
                    ).joinToString(" · ")
                }
                Text(
                    text = detail,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ThreadIconButton(
                icon = Icons.Default.DeleteOutline,
                contentDescription = stringResource(Res.string.content_block_remove),
                onClick = onRemove,
                variant = ThreadIconButtonVariant.Ghost,
            )
        }
    }
}
