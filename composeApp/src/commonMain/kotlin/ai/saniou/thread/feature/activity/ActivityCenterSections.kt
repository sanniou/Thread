package ai.saniou.thread.feature.activity

import ai.saniou.corecommon.utils.toRelativeTimeString
import ai.saniou.coreui.atoms.ThreadButton
import ai.saniou.coreui.atoms.ThreadButtonSize
import ai.saniou.coreui.atoms.ThreadButtonVariant
import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.atoms.threadToneColors
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.foundation.threadRadius
import ai.saniou.coreui.widgets.AdaptiveModal
import ai.saniou.thread.domain.model.activity.ActivityItem
import ai.saniou.thread.domain.model.activity.ActivityKind
import ai.saniou.thread.domain.model.activity.ActivityState
import ai.saniou.thread.domain.model.activity.IdentityValidity
import ai.saniou.thread.domain.model.activity.ProductActionRequest
import ai.saniou.thread.domain.model.activity.ProductActionType
import ai.saniou.thread.domain.model.activity.SourceIdentityStatus
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.jetbrains.compose.resources.stringResource
import thread.composeapp.generated.resources.Res
import thread.composeapp.generated.resources.action_close
import thread.composeapp.generated.resources.action_continue
import thread.composeapp.generated.resources.action_copy
import thread.composeapp.generated.resources.action_dismiss
import thread.composeapp.generated.resources.label_all
import thread.composeapp.generated.resources.label_completed
import thread.composeapp.generated.resources.label_disabled
import thread.composeapp.generated.resources.label_draft
import thread.composeapp.generated.resources.label_working
import thread.composeapp.generated.resources.s_1354374f76
import thread.composeapp.generated.resources.s_28febba225
import thread.composeapp.generated.resources.s_39e846f9a0
import thread.composeapp.generated.resources.s_3f7b376d3e
import thread.composeapp.generated.resources.s_45ad45848d
import thread.composeapp.generated.resources.s_4722686b0c
import thread.composeapp.generated.resources.s_59a9eb4e65
import thread.composeapp.generated.resources.s_5ffe0b99be
import thread.composeapp.generated.resources.s_62c7d33506
import thread.composeapp.generated.resources.s_656c40a504
import thread.composeapp.generated.resources.s_65fc81e161
import thread.composeapp.generated.resources.s_89a2b24d0c
import thread.composeapp.generated.resources.s_8ecb358ed8
import thread.composeapp.generated.resources.s_9117f23d72
import thread.composeapp.generated.resources.s_ad385d382a
import thread.composeapp.generated.resources.s_afa43bc96e
import thread.composeapp.generated.resources.s_bbdc7b495b
import thread.composeapp.generated.resources.s_d04bd6349b
import thread.composeapp.generated.resources.s_ea4899468c
import thread.composeapp.generated.resources.s_ed15fd8c6c
import thread.composeapp.generated.resources.s_ed5909bac1

@Composable
internal fun ActivityOutputDialog(
    title: String,
    payload: String,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    AdaptiveModal(onDismissRequest = onDismiss, paneTitle = title) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text(
                text = stringResource(Res.string.s_afa43bc96e),
                style = MaterialTheme.typography.titleLarge,
            )
            ThreadCard(
                modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                contentPadding = PaddingValues(spacing.lg),
            ) {
                SelectionContainer {
                    Text(
                        text = payload,
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(
                    space = spacing.sm,
                    alignment = Alignment.End,
                ),
            ) {
                ThreadButton(
                    onClick = onDismiss,
                    text = stringResource(Res.string.action_close),
                    variant = ThreadButtonVariant.Ghost,
                )
                ThreadButton(
                    onClick = onCopy,
                    text = stringResource(Res.string.action_copy),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActivityMetrics(running: Int, attention: Int, drafts: Int, completed: Int) {
    val spacing = MaterialTheme.spacing
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        ActivityMetric(stringResource(Res.string.label_working), running, Icons.Default.Sync)
        ActivityMetric(stringResource(Res.string.s_ed5909bac1), attention, Icons.Default.ErrorOutline)
        ActivityMetric(stringResource(Res.string.label_draft), drafts, Icons.Default.EditNote)
        ActivityMetric(stringResource(Res.string.label_completed), completed, Icons.Default.History)
    }
}

@Composable
private fun ActivityMetric(label: String, count: Int, icon: ImageVector) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = Modifier.widthIn(min = 150.dp),
        contentPadding = PaddingValues(horizontal = spacing.lg, vertical = spacing.md),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column {
                Text(count.toString(), style = MaterialTheme.typography.titleLarge)
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ActivityCard(
    item: ActivityItem,
    working: Boolean,
    onOpen: () -> Unit,
    onExecute: (ProductActionRequest) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MaterialTheme.spacing
    val presentation = item.presentation()
    val toneColors = threadToneColors(presentation.tone)
    ThreadCard(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "${item.title}，${presentation.label}，${item.summary}"
            },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.threadRadius.inputShape())
                    .background(toneColors.container),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = presentation.icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = toneColors.content,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    ThreadTag(text = presentation.label, tone = presentation.tone)
                }
                Text(
                    text = item.summary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = Instant.fromEpochMilliseconds(item.occurredAtEpochMillis).toRelativeTimeString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            if (working || item.state == ActivityState.RUNNING) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(
                space = spacing.sm,
                alignment = Alignment.End,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item.secondaryAction?.let { action ->
                ThreadButton(
                    onClick = { onExecute(action) },
                    text = if (action.type == ProductActionType.DISCARD_DRAFT) {
                        stringResource(Res.string.s_ea4899468c)
                    } else {
                        stringResource(Res.string.action_dismiss)
                    },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Sm,
                    enabled = action.conflictKey != item.primaryAction?.conflictKey || !working,
                )
            }
            if (item.deepLink != null) {
                ThreadButton(
                    onClick = onOpen,
                    text = if (item.kind == ActivityKind.DRAFT) {
                        stringResource(Res.string.action_continue)
                    } else {
                        stringResource(Res.string.s_65fc81e161)
                    },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Sm,
                    leadingIcon = {
                        Icon(
                            imageVector = if (item.kind == ActivityKind.DRAFT) {
                                Icons.Default.EditNote
                            } else {
                                Icons.AutoMirrored.Filled.OpenInNew
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }
            item.primaryAction?.let { action ->
                ThreadButton(
                    onClick = { onExecute(action) },
                    text = stringResource(Res.string.s_28febba225),
                    variant = ThreadButtonVariant.Primary,
                    size = ThreadButtonSize.Sm,
                    enabled = !working,
                    loading = working,
                    leadingIcon = if (working) {
                        null
                    } else {
                        {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IdentityStrip(identities: List<SourceIdentityStatus>) {
    if (identities.none { it.supportsLogin }) return
    val spacing = MaterialTheme.spacing
    ThreadCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(Res.string.s_45ad45848d),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(Res.string.s_3f7b376d3e),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            identities.filter { it.supportsLogin }.forEach { identity ->
                val valid = identity.validity == IdentityValidity.VALID
                ThreadTag(
                    text = "${identity.sourceName} · ${identity.validity.label()}",
                    tone = if (valid) ThreadTone.Success else ThreadTone.Danger,
                    leadingIcon = {
                        Icon(
                            imageVector = if (valid) Icons.Default.CheckCircle else Icons.Default.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                    },
                )
            }
        }
    }
}

private data class ActivityPresentation(
    val label: String,
    val icon: ImageVector,
    val tone: ThreadTone,
)

@Composable
private fun ActivityItem.presentation(): ActivityPresentation = when (state) {
    ActivityState.RUNNING -> ActivityPresentation(
        stringResource(Res.string.label_working),
        Icons.Default.Sync,
        ThreadTone.Brand,
    )

    ActivityState.ACTION_REQUIRED -> ActivityPresentation(
        stringResource(Res.string.s_8ecb358ed8),
        Icons.Default.Lock,
        ThreadTone.Danger,
    )

    ActivityState.FAILED -> ActivityPresentation(
        stringResource(Res.string.s_5ffe0b99be),
        Icons.Default.CloudOff,
        ThreadTone.Warning,
    )

    ActivityState.READY -> ActivityPresentation(
        stringResource(Res.string.s_ed15fd8c6c),
        if (kind == ActivityKind.DRAFT) Icons.Default.EditNote else Icons.Default.NotificationsActive,
        ThreadTone.Brand,
    )

    ActivityState.COMPLETED -> ActivityPresentation(
        stringResource(Res.string.label_completed),
        Icons.Default.CheckCircle,
        ThreadTone.Success,
    )
}

@Composable
internal fun ActivityCenterContract.Filter.label(): String = when (this) {
    ActivityCenterContract.Filter.ATTENTION -> stringResource(Res.string.s_59a9eb4e65)
    ActivityCenterContract.Filter.ALL -> stringResource(Res.string.label_all)
    ActivityCenterContract.Filter.RUNNING -> stringResource(Res.string.label_working)
    ActivityCenterContract.Filter.DRAFTS -> stringResource(Res.string.label_draft)
    ActivityCenterContract.Filter.HISTORY -> stringResource(Res.string.label_completed)
}

@Composable
private fun IdentityValidity.label(): String = when (this) {
    IdentityValidity.NOT_APPLICABLE -> stringResource(Res.string.s_89a2b24d0c)
    IdentityValidity.ANONYMOUS -> stringResource(Res.string.s_9117f23d72)
    IdentityValidity.VALID -> stringResource(Res.string.s_ad385d382a)
    IdentityValidity.EXPIRED -> stringResource(Res.string.s_1354374f76)
    IdentityValidity.DISABLED -> stringResource(Res.string.label_disabled)
}

@Composable
internal fun ProductActionRequest.confirmationText(): String = when (type) {
    ProductActionType.DISCARD_DRAFT -> stringResource(Res.string.s_bbdc7b495b)
    ProductActionType.RESTORE_FROM_WEBDAV -> stringResource(Res.string.s_4722686b0c)
    ProductActionType.IMPORT_USER_DATA -> stringResource(Res.string.s_d04bd6349b)
    ProductActionType.IMPORT_READER_SUBSCRIPTIONS -> stringResource(Res.string.s_62c7d33506)
    ProductActionType.SET_SOURCE_ENABLED -> stringResource(Res.string.s_39e846f9a0)
    else -> stringResource(Res.string.s_656c40a504)
}
