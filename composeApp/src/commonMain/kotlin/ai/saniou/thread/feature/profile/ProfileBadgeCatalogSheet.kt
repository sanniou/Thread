package ai.saniou.thread.feature.profile

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val PROFILE_BADGE_CATALOG_SHEET_TAG = "profile-badge-catalog-sheet"

/**
 * Site-wide badge catalog (`GET /badges.json`). Rows show the real name, icon,
 * type and description, and whether this profile user earned the badge. Trust
 * level requirements are only shown as the value the public API returned; the
 * promotion thresholds are not public and are deliberately not invented.
 */
@Composable
internal fun ProfileBadgeCatalogSheet(
    state: ProfileState,
    onEvent: (ProfileEvent) -> Unit,
) {
    val catalog = state.badgeCatalog ?: return
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography

    ThreadSheetScaffold(
        title = "徽章目录",
        subtitle = buildString {
            append("来自 ${state.sourceName}")
            catalog.total?.let { append(" · $it 枚") }
        },
        onDismiss = { onEvent(ProfileEvent.CloseBadgeCatalog) },
        dismissContentDescription = "关闭徽章目录",
        scrollable = false,
        modifier = Modifier.testTag(PROFILE_BADGE_CATALOG_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ProfileEvent.RetryBadgeCatalog) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = catalog.phase == ProfileSectionPhase.Loading,
                enabled = catalog.phase != ProfileSectionPhase.Loading,
            )
            ThreadButton(
                onClick = { onEvent(ProfileEvent.CloseBadgeCatalog) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        TrustLevelNote(state = state)
        when {
            catalog.phase == ProfileSectionPhase.Loading && catalog.items.isEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = spacing.s6),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.s3),
                ) {
                    ThreadSpinner(size = 20.dp)
                    Text(
                        text = "正在读取徽章目录…",
                        style = typography.meta,
                        color = colors.inkMuted,
                    )
                }
            }

            catalog.phase == ProfileSectionPhase.Error && catalog.items.isEmpty() -> {
                ThreadErrorState(
                    title = "读取徽章目录失败",
                    message = catalog.error,
                    onRetry = { onEvent(ProfileEvent.RetryBadgeCatalog) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            catalog.items.isEmpty() -> {
                ThreadEmptyState(
                    reason = ThreadEmptyReason.NoContent,
                    title = "徽章目录为空",
                    body = "来源没有返回任何徽章定义。",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            else -> {
                Box(Modifier.fillMaxWidth()) {
                    LazyColumn {
                        items(catalog.items, key = { it.id }) { badge ->
                            BadgeCatalogRow(
                                badge = badge,
                                owned = state.ownsBadge(badge.id),
                                onClick = { onEvent(ProfileEvent.OpenBadge(badge)) },
                            )
                        }
                    }
                }
                if (catalog.error != null) {
                    Text(
                        text = catalog.error,
                        style = typography.meta,
                        color = colors.danger,
                        modifier = Modifier.padding(
                            horizontal = ThreadTheme.window.pageGutter(spacing),
                            vertical = spacing.s2,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrustLevelNote(state: ProfileState) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = ThreadTheme.window.pageGutter(spacing),
                vertical = spacing.s2,
            ),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Text(
            text = state.profile?.trustLevel?.takeIf { it > 0 }?.let { "当前信任等级：$it" }
                ?: "来源未返回当前信任等级。",
            style = typography.label,
            color = colors.ink,
        )
        Text(
            text = "晋升条件由站点设置控制，公开 API 不提供；本页不显示管理员专属数据。",
            style = typography.meta,
            color = colors.inkMuted,
        )
    }
}

@Composable
private fun BadgeCatalogRow(
    badge: ProfileBadge,
    owned: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typeLabel = badgeTypeLabel(badge.badgeTypeId)
    ThreadListRow(
        title = badge.name,
        meta = listOfNotNull(
            typeLabel,
            badge.description.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "来源未提供描述" },
        onClick = onClick,
        avatarName = badge.name.take(1).uppercase(),
        avatar = if (badge.iconImageUrl.isNullOrBlank()) null else {
            { badgeIcon(badge, size = 22) }
        },
        badges = {
            if (typeLabel != null) ThreadTag(text = typeLabel)
            badge.iconName?.takeIf { it.isNotBlank() }?.let { name ->
                ThreadTag(text = "图标 $name")
            }
        },
        trailing = {
            ThreadBadge(
                text = if (owned) "已获得" else "未获得",
                tone = if (owned) ThreadBadgeTone.Accent else ThreadBadgeTone.Neutral,
            )
        },
    )
}
