package ai.saniou.thread.v2.invites

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSectionHeader
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val INVITES_SHEET_TAG = "invites-sheet"

/**
 * Stateful invite sheet: owns its store and disposes it with the overlay.
 * Mounted by Settings only when [InvitesDependenciesV2.available] is true.
 */
@Composable
fun InvitesSheetV2(
    dependencies: InvitesDependenciesV2,
    sourceId: String,
    sourceName: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    // The store is keyed by the source, not its display name: a late-arriving
    // catalog name must not discard a freshly created invite.
    val store = remember(dependencies, sourceId) {
        InvitesStoreV2(
            dependencies = dependencies,
            scope = scope,
            initialState = InvitesStateV2(
                sourceId = sourceId,
                sourceName = sourceName,
            ),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    InvitesSheetContentV2(
        state = state,
        onEvent = store::dispatch,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/** Stateless sheet body; tests render this with a hand-built state. */
@Composable
fun InvitesSheetContentV2(
    state: InvitesStateV2,
    onEvent: (InvitesEventV2) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "邀请链接",
        subtitle = if (state.sourceName.isNotBlank()) {
            "在 ${state.sourceName} 创建、复制与撤销邀请"
        } else {
            "创建、复制与撤销邀请"
        },
        onDismiss = onDismiss,
        dismissContentDescription = "关闭邀请链接",
        modifier = modifier.testTag(INVITES_SHEET_TAG),
    ) {
        state.bannerMessage?.takeIf { it.isNotBlank() }?.let { message ->
            InviteBannerV2(
                message = message,
                tone = InviteBannerToneV2.Success,
                onDismiss = { onEvent(InvitesEventV2.DismissBanner) },
                modifier = Modifier.padding(bottom = spacing.s3),
            )
        }
        state.actionError?.takeIf { it.isNotBlank() }?.let { message ->
            InviteBannerV2(
                message = message,
                tone = InviteBannerToneV2.Danger,
                onDismiss = { onEvent(InvitesEventV2.DismissBanner) },
                modifier = Modifier.padding(bottom = spacing.s3),
            )
        }

        ThreadSectionHeader(title = "创建邀请")
        Spacer(Modifier.height(spacing.s2))
        ThreadTextField(
            value = state.draft.email,
            onValueChange = { onEvent(InvitesEventV2.EmailChanged(it)) },
            label = "邮箱（可选）",
            placeholder = "留空则创建可重复使用的公开链接",
            enabled = !state.creating,
            singleLine = true,
            fieldModifier = Modifier.testTag("invites-email"),
        )
        Spacer(Modifier.height(spacing.s3))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadTextField(
                value = state.draft.maxRedemptions,
                onValueChange = { onEvent(InvitesEventV2.MaxRedemptionsChanged(it)) },
                label = "最大使用次数",
                placeholder = "留空 = 不限",
                helper = "1–${InvitesReducerV2.MAX_REDEMPTIONS_LIMIT}",
                enabled = !state.creating,
                singleLine = true,
                modifier = Modifier.weight(1f),
                fieldModifier = Modifier.testTag("invites-max-redemptions"),
            )
            ThreadTextField(
                value = state.draft.expiresDays,
                onValueChange = { onEvent(InvitesEventV2.ExpiresDaysChanged(it)) },
                label = "有效期（天）",
                placeholder = "留空 = 不过期",
                helper = "1–${InvitesReducerV2.MAX_EXPIRES_DAYS}",
                enabled = !state.creating,
                singleLine = true,
                modifier = Modifier.weight(1f),
                fieldModifier = Modifier.testTag("invites-expires-days"),
            )
        }
        state.createError?.takeIf { it.isNotBlank() }?.let { message ->
            Spacer(Modifier.height(spacing.s2))
            Text(
                text = message,
                style = typography.meta,
                color = colors.danger,
                modifier = Modifier.testTag("invites-create-error"),
            )
        }
        Spacer(Modifier.height(spacing.s3))
        ThreadButton(
            onClick = { onEvent(InvitesEventV2.Create) },
            text = if (state.creating) "创建中…" else "创建邀请",
            variant = ThreadButtonVariant.Primary,
            size = ThreadButtonSize.Regular,
            loading = state.creating,
            enabled = !state.creating && state.canCreate,
            contentDescription = "创建邀请链接",
            modifier = Modifier
                .fillMaxWidth()
                .testTag("invites-create"),
        )

        Spacer(Modifier.height(spacing.s5))
        ThreadDivider()
        Spacer(Modifier.height(spacing.s4))
        ThreadSectionHeader(
            title = "待接受的邀请",
            count = state.invites.size.takeIf { state.phase == InvitesPhaseV2.Ready }
                ?.toString(),
            action = {
                ThreadButton(
                    onClick = { onEvent(InvitesEventV2.Retry) },
                    text = "刷新",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = state.phase != InvitesPhaseV2.Loading,
                )
            },
        )

        when {
            state.invites.isEmpty() && state.phase == InvitesPhaseV2.Loading -> {
                InviteInlineLoadingV2(label = "加载邀请列表…")
            }

            state.invites.isEmpty() && state.phase == InvitesPhaseV2.Error -> {
                ThreadErrorState(
                    title = "加载邀请列表失败",
                    message = state.error,
                    onRetry = { onEvent(InvitesEventV2.Retry) },
                )
            }

            state.invites.isEmpty() -> {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "还没有待接受的邀请",
                    body = "使用上方表单创建的第一条邀请会出现在这里。",
                )
            }

            else -> {
                if (state.phase == InvitesPhaseV2.Error && !state.error.isNullOrBlank()) {
                    InviteInlineErrorV2(
                        message = "待接受的邀请仍未能加载：${state.error}",
                        onRetry = { onEvent(InvitesEventV2.Retry) },
                        modifier = Modifier.padding(bottom = spacing.s3),
                    )
                }
                state.invites.forEach { invite ->
                    InviteRowV2(
                        invite = invite,
                        pendingRevoke = state.pendingRevokeId == invite.id,
                        revoking = state.revokingId == invite.id,
                        onCopy = { onEvent(InvitesEventV2.CopyUrl(invite.url)) },
                        onRequestRevoke = {
                            onEvent(InvitesEventV2.RequestRevoke(invite.id))
                        },
                        onCancelRevoke = { onEvent(InvitesEventV2.CancelRevoke) },
                        onConfirmRevoke = {
                            onEvent(InvitesEventV2.ConfirmRevoke(invite.id))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun InviteRowV2(
    invite: InviteV2,
    pendingRevoke: Boolean,
    revoking: Boolean,
    onCopy: () -> Unit,
    onRequestRevoke: () -> Unit,
    onCancelRevoke: () -> Unit,
    onConfirmRevoke: () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    ThreadListRow(
        title = invite.title,
        meta = invite.metaLine,
        // The row is a convenience copy target; without a URL there is nothing to copy.
        onClick = { if (invite.canCopy && !pendingRevoke && !revoking) onCopy() },
        enabled = !revoking,
        minHeight = if (ThreadThemeV2.window.isPhone) 64.dp else 68.dp,
        badges = {
            ThreadTag(text = if (invite.isEmailInvite) "邮件邀请" else "链接邀请")
            invite.createdLabel?.takeIf { it.isNotBlank() }?.let { created ->
                ThreadTag(text = created)
            }
        },
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s1),
            ) {
                when {
                    pendingRevoke -> {
                        ThreadButton(
                            onClick = onCancelRevoke,
                            text = "取消",
                            variant = ThreadButtonVariant.Quiet,
                            size = ThreadButtonSize.Compact,
                            enabled = !revoking,
                        )
                        ThreadButton(
                            onClick = onConfirmRevoke,
                            text = "确认撤销",
                            variant = ThreadButtonVariant.Destructive,
                            size = ThreadButtonSize.Compact,
                            enabled = !revoking,
                            modifier = Modifier.testTag("invites-confirm-revoke"),
                        )
                    }

                    revoking -> {
                        ThreadSpinner(size = 16.dp)
                        Spacer(Modifier.width(spacing.s2))
                        Text(
                            text = "撤销中…",
                            style = ThreadThemeV2.typography.meta,
                            color = ThreadThemeV2.colors.inkMuted,
                        )
                    }

                    else -> {
                        if (invite.canCopy) {
                            ThreadButton(
                                onClick = onCopy,
                                text = "复制",
                                variant = ThreadButtonVariant.Quiet,
                                size = ThreadButtonSize.Compact,
                                contentDescription = "复制 ${invite.title} 的链接",
                                modifier = Modifier.testTag("invites-copy"),
                            )
                        }
                        ThreadButton(
                            onClick = onRequestRevoke,
                            text = "撤销",
                            variant = ThreadButtonVariant.Destructive,
                            size = ThreadButtonSize.Compact,
                            contentDescription = "撤销 ${invite.title}",
                            modifier = Modifier.testTag("invites-revoke"),
                        )
                    }
                }
            }
        },
        contentDescription = "邀请：${invite.title}，${invite.metaLine}",
    )
}

private enum class InviteBannerToneV2 { Success, Danger }

@Composable
private fun InviteBannerV2(
    message: String,
    tone: InviteBannerToneV2,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSurface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surfaceRaised,
        shape = ThreadThemeV2.radii.smShape,
        borderColor = if (tone == InviteBannerToneV2.Danger) colors.danger else colors.hairline,
    ) {
        Row(
            modifier = Modifier.padding(
                start = spacing.s4,
                top = spacing.s2,
                end = spacing.s2,
                bottom = spacing.s2,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text(
                text = message,
                style = typography.uiBody,
                color = if (tone == InviteBannerToneV2.Danger) colors.danger else colors.inkSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "关闭提示",
                onClick = onDismiss,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("×", style = typography.label, color = colors.inkMuted)
            }
        }
    }
}

@Composable
private fun InviteInlineErrorV2(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.meta,
            color = colors.danger,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadButton(
            onClick = onRetry,
            text = "重试",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
        )
    }
}

@Composable
private fun InviteInlineLoadingV2(label: String) {    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 16.dp)
        Spacer(Modifier.width(ThreadThemeV2.spacing.s3))
        Text(
            text = label,
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
        )
    }
}
