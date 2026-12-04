package ai.saniou.thread.v2.social

import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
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
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

const val SOCIAL_SOURCES_SHEET_TAG = "v2-social-sources-sheet"
const val SOCIAL_SOURCES_OPEN_TAG = "v2-social-sources-open"
const val SOCIAL_SOURCES_ADD_TAG = "v2-social-sources-add"
const val SOCIAL_SOURCE_NAME_TAG = "v2-social-source-name"
const val SOCIAL_SOURCE_BASE_URL_TAG = "v2-social-source-base-url"
const val SOCIAL_SOURCE_TOKEN_TAG = "v2-social-source-token"
const val SOCIAL_SOURCE_SAVE_TAG = "v2-social-source-save"

fun socialSourceToggleTag(id: String): String = "v2-social-source-toggle-$id"
fun socialSourceEditTag(id: String): String = "v2-social-source-edit-$id"
fun socialSourceRemoveTag(id: String): String = "v2-social-source-remove-$id"
fun socialSourceConfirmRemoveTag(id: String): String = "v2-social-source-confirm-remove-$id"

/**
 * Stateful "管理社交来源" sheet: owns its store and disposes it with the overlay.
 *
 * [onSourcesChanged] is invoked after every successful save/toggle/removal so the
 * timeline store can reload its enabled scope and fall back to 全部 when the
 * selected source was removed or disabled.
 */
@Composable
fun SocialSourcesSheetV2(
    dependencies: SocialDependenciesV2,
    onDismiss: () -> Unit,
    onSourcesChanged: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val changed = rememberUpdatedState(onSourcesChanged)
    val store = remember(dependencies) {
        SocialSourcesStoreV2(
            dependencies = dependencies,
            scope = scope,
            onSourcesChanged = { changed.value() },
        )
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()

    SocialSourcesSheetContentV2(
        state = state,
        onEvent = store::dispatch,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/** Stateless sheet body; tests render this with a hand-built state. */
@Composable
fun SocialSourcesSheetContentV2(
    state: SocialSourcesStateV2,
    onEvent: (SocialSourcesEventV2) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = state.form
    // A local DB write is fast, but dismissing mid-mutation would cancel the
    // store's coroutine before it could notify the timeline to reload.
    val busy = state.saving || state.removingId != null || state.togglingIds.isNotEmpty()
    val dismiss: () -> Unit = { if (!busy) onDismiss() }
    ThreadSheetScaffold(
        title = when {
            form == null -> "管理社交来源"
            form.isNew -> "添加社交来源"
            else -> "编辑社交来源"
        },
        subtitle = "来源与访问令牌只保存在本机数据库",
        onDismiss = dismiss,
        dismissContentDescription = "关闭社交来源管理",
        actions = {
            ThreadButton(
                onClick = dismiss,
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !busy,
            )
        },
        modifier = modifier.testTag(SOCIAL_SOURCES_SHEET_TAG),
    ) {
        if (form == null) {
            SocialSourcesListV2(state, onEvent)
        } else {
            SocialSourceEditorV2(
                state = state,
                form = form,
                onEvent = onEvent,
            )
        }
    }
}

@Composable
private fun SocialSourcesListV2(
    state: SocialSourcesStateV2,
    onEvent: (SocialSourcesEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    state.notice?.takeIf { it.isNotBlank() }?.let { message ->
        SocialSourcesBannerV2(
            message = message,
            danger = false,
            onDismiss = { onEvent(SocialSourcesEventV2.DismissNotice) },
        )
        Spacer(Modifier.height(spacing.s3))
    }
    state.actionError?.takeIf { it.isNotBlank() }?.let { message ->
        SocialSourcesBannerV2(
            message = message,
            danger = true,
            onDismiss = { onEvent(SocialSourcesEventV2.DismissNotice) },
        )
        Spacer(Modifier.height(spacing.s3))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        ThreadButton(
            onClick = { onEvent(SocialSourcesEventV2.StartAdd) },
            text = "添加来源",
            variant = ThreadButtonVariant.Primary,
            size = ThreadButtonSize.Compact,
            contentDescription = "添加社交来源",
            modifier = Modifier.testTag(SOCIAL_SOURCES_ADD_TAG),
        )
        if (state.loading) ThreadSpinner(size = 14.dp)
        Spacer(Modifier.weight(1f))
        Text(
            text = "${state.accounts.size} 个来源",
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
    Spacer(Modifier.height(spacing.s2))
    Text(
        text = "启用的来源会出现在时间线筛选与刷新里；停用只隐藏，不删除令牌。",
        style = typography.micro,
        color = colors.inkMuted,
    )
    Spacer(Modifier.height(spacing.s3))

    when {
        state.loading && state.accounts.isEmpty() -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadSpinner(size = 16.dp)
                Text(
                    text = "加载来源…",
                    style = typography.meta,
                    color = colors.inkMuted,
                )
            }
        }

        state.loadError != null && state.accounts.isEmpty() -> {
            ThreadErrorState(
                title = "加载社交来源失败",
                message = state.loadError,
                onRetry = { onEvent(SocialSourcesEventV2.Retry) },
            )
        }

        state.accounts.isEmpty() -> {
            ThreadEmptyState(
                reason = ThreadEmptyReasonV2.NoContent,
                title = "还没有社交来源",
                body = "添加一个 ActivityPub / Mastodon 服务器后即可刷新时间线。",
                primaryAction = {
                    ThreadButton(
                        onClick = { onEvent(SocialSourcesEventV2.StartAdd) },
                        text = "添加来源",
                        size = ThreadButtonSize.Compact,
                    )
                },
            )
        }

        else -> {
            if (state.loadError != null) {
                Text(
                    text = "来源列表可能不是最新：${state.loadError}",
                    style = typography.micro,
                    color = colors.danger,
                )
                Spacer(Modifier.height(spacing.s2))
            }
            state.accounts.forEachIndexed { index, account ->
                SocialSourceAccountRowV2(
                    account = account,
                    toggling = account.id in state.togglingIds,
                    removing = state.removingId == account.id,
                    pendingRemoval = state.pendingRemovalId == account.id,
                    onEvent = onEvent,
                )
                if (index != state.accounts.lastIndex) ThreadDivider()
            }
        }
    }
}

@Composable
private fun SocialSourceAccountRowV2(
    account: SocialSourceAccountV2,
    toggling: Boolean,
    removing: Boolean,
    pendingRemoval: Boolean,
    onEvent: (SocialSourcesEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val busy = toggling || removing || pendingRemoval

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s3),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = account.name,
                    style = typography.uiBody,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = account.baseUrl,
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (toggling || removing) ThreadSpinner(size = 14.dp)
            ThreadBadge(
                text = if (account.enabled) "已启用" else "已停用",
                tone = if (account.enabled) ThreadBadgeTone.Ok else ThreadBadgeTone.Neutral,
            )
        }
        Spacer(Modifier.height(spacing.s2))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadButton(
                onClick = {
                    onEvent(SocialSourcesEventV2.Toggle(account.id, !account.enabled))
                },
                text = if (account.enabled) "停用" else "启用",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = !busy,
                contentDescription = if (account.enabled) {
                    "停用 ${account.name}"
                } else {
                    "启用 ${account.name}"
                },
                modifier = Modifier.testTag(socialSourceToggleTag(account.id)),
            )
            ThreadButton(
                onClick = { onEvent(SocialSourcesEventV2.StartEdit(account.id)) },
                text = "编辑",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = !busy,
                contentDescription = "编辑 ${account.name}",
                modifier = Modifier.testTag(socialSourceEditTag(account.id)),
            )
            Spacer(Modifier.weight(1f))
            ThreadButton(
                onClick = { onEvent(SocialSourcesEventV2.RequestRemove(account.id)) },
                text = "删除",
                variant = ThreadButtonVariant.Destructive,
                size = ThreadButtonSize.Compact,
                enabled = !busy,
                contentDescription = "删除 ${account.name}",
                modifier = Modifier.testTag(socialSourceRemoveTag(account.id)),
            )
        }
        if (pendingRemoval) {
            Spacer(Modifier.height(spacing.s2))
            Text(
                text = "删除后该来源与访问令牌会从本机移除，缓存的动态不再显示。",
                style = typography.meta,
                color = colors.danger,
            )
            Spacer(Modifier.height(spacing.s2))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadButton(
                    onClick = { onEvent(SocialSourcesEventV2.CancelRemove) },
                    text = "取消",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = { onEvent(SocialSourcesEventV2.ConfirmRemove(account.id)) },
                    text = "确认删除",
                    variant = ThreadButtonVariant.Destructive,
                    size = ThreadButtonSize.Compact,
                    contentDescription = "确认删除 ${account.name}",
                    modifier = Modifier.testTag(socialSourceConfirmRemoveTag(account.id)),
                )
            }
        }
    }
}

