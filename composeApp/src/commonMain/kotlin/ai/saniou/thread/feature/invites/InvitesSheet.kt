package ai.saniou.thread.feature.invites

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadSurface
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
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
 * Mounted by Settings only when [InvitesDependencies.available] is true.
 */
@Composable
fun InvitesSheet(
    dependencies: InvitesDependencies,
    sourceId: String,
    sourceName: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    // The store is keyed by the source, not its display name: a late-arriving
    // catalog name must not discard a freshly created invite.
    val store = remember(dependencies, sourceId) {
        InvitesStore(
            dependencies = dependencies,
            scope = scope,
            initialState = InvitesState(
                sourceId = sourceId,
                sourceName = sourceName,
            ),
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    InvitesSheetContent(
        state = state,
        onEvent = store::dispatch,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/** Stateless sheet body; tests render this with a hand-built state. */
@Composable
fun InvitesSheetContent(
    state: InvitesState,
    onEvent: (InvitesEvent) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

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
            InviteBanner(
                message = message,
                tone = InviteBannerTone.Success,
                onDismiss = { onEvent(InvitesEvent.DismissBanner) },
                modifier = Modifier.padding(bottom = spacing.s3),
            )
        }
        state.actionError?.takeIf { it.isNotBlank() }?.let { message ->
            InviteBanner(
                message = message,
                tone = InviteBannerTone.Danger,
                onDismiss = { onEvent(InvitesEvent.DismissBanner) },
                modifier = Modifier.padding(bottom = spacing.s3),
            )
        }

        ThreadSectionHeader(title = "创建邀请")
        Spacer(Modifier.height(spacing.s2))
        ThreadTextField(
            value = state.draft.email,
            onValueChange = { onEvent(InvitesEvent.EmailChanged(it)) },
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
                onValueChange = { onEvent(InvitesEvent.MaxRedemptionsChanged(it)) },
                label = "最大使用次数",
                placeholder = "留空 = 不限",
                helper = "1–${InvitesReducer.MAX_REDEMPTIONS_LIMIT}",
                enabled = !state.creating,
                singleLine = true,
                modifier = Modifier.weight(1f),
                fieldModifier = Modifier.testTag("invites-max-redemptions"),
            )
            ThreadTextField(
                value = state.draft.expiresDays,
                onValueChange = { onEvent(InvitesEvent.ExpiresDaysChanged(it)) },
                label = "有效期（天）",
                placeholder = "留空 = 不过期",
                helper = "1–${InvitesReducer.MAX_EXPIRES_DAYS}",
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
            onClick = { onEvent(InvitesEvent.Create) },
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
            count = state.invites.size.takeIf { state.phase == InvitesPhase.Ready }
                ?.toString(),
            action = {
                ThreadButton(
                    onClick = { onEvent(InvitesEvent.Retry) },
                    text = "刷新",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = state.phase != InvitesPhase.Loading,
                )
            },
        )

        when {
            state.invites.isEmpty() && state.phase == InvitesPhase.Loading -> {
                InviteInlineLoading(label = "加载邀请列表…")
            }

            state.invites.isEmpty() && state.phase == InvitesPhase.Error -> {
                ThreadErrorState(
                    title = "加载邀请列表失败",
                    message = state.error,
                    onRetry = { onEvent(InvitesEvent.Retry) },
                )
            }

            state.invites.isEmpty() -> {
                ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
                    title = "还没有待接受的邀请",
                    body = "使用上方表单创建的第一条邀请会出现在这里。",
                )
            }

            else -> {
                if (state.phase == InvitesPhase.Error && !state.error.isNullOrBlank()) {
                    InviteInlineError(
                        message = "待接受的邀请仍未能加载：${state.error}",
                        onRetry = { onEvent(InvitesEvent.Retry) },
                        modifier = Modifier.padding(bottom = spacing.s3),
                    )
                }
                state.invites.forEach { invite ->
                    InviteRow(
                        invite = invite,
                        pendingRevoke = state.pendingRevokeId == invite.id,
                        revoking = state.revokingId == invite.id,
                        onCopy = { onEvent(InvitesEvent.CopyUrl(invite.url)) },
                        onRequestRevoke = {
                            onEvent(InvitesEvent.RequestRevoke(invite.id))
                        },
                        onCancelRevoke = { onEvent(InvitesEvent.CancelRevoke) },
                        onConfirmRevoke = {
                            onEvent(InvitesEvent.ConfirmRevoke(invite.id))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun InviteRow(
    invite: Invite,
    pendingRevoke: Boolean,
    revoking: Boolean,
    onCopy: () -> Unit,
    onRequestRevoke: () -> Unit,
    onCancelRevoke: () -> Unit,
    onConfirmRevoke: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    ThreadListRow(
        title = invite.title,
        meta = invite.metaLine,
        // The row is a convenience copy target; without a URL there is nothing to copy.
        onClick = { if (invite.canCopy && !pendingRevoke && !revoking) onCopy() },
        enabled = !revoking,
        minHeight = if (ThreadTheme.window.isPhone) 64.dp else 68.dp,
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
                            style = ThreadTheme.typography.meta,
                            color = ThreadTheme.colors.inkMuted,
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

private enum class InviteBannerTone { Success, Danger }

@Composable
private fun InviteBanner(
    message: String,
    tone: InviteBannerTone,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    ThreadSurface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surfaceRaised,
        shape = ThreadTheme.radii.smShape,
        borderColor = if (tone == InviteBannerTone.Danger) colors.danger else colors.hairline,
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
                color = if (tone == InviteBannerTone.Danger) colors.danger else colors.inkSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ThreadIconButton(
                contentDescription = "关闭提示",
                onClick = onDismiss,
                size = ThreadIconButtonSize.Compact,
            ) {
                Text("×", style = typography.label, color = colors.inkMuted)
            }
        }
    }
}

@Composable
private fun InviteInlineError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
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
private fun InviteInlineLoading(label: String) {    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 16.dp)
        Spacer(Modifier.width(ThreadTheme.spacing.s3))
        Text(
            text = label,
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
        )
    }
}
