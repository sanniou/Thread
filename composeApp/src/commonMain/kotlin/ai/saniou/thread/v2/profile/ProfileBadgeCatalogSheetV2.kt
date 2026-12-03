package ai.saniou.thread.v2.profile

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.patterns.ThreadSheetScaffold
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadEmptyReasonV2
import ai.saniou.coreui.v2.primitives.ThreadEmptyState
import ai.saniou.coreui.v2.primitives.ThreadErrorState
import ai.saniou.coreui.v2.primitives.ThreadSpinner
import ai.saniou.coreui.v2.primitives.ThreadTag
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
internal fun ProfileBadgeCatalogSheetV2(
    state: ProfileStateV2,
    onEvent: (ProfileEventV2) -> Unit,
) {
    val catalog = state.badgeCatalog ?: return
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    ThreadSheetScaffold(
        title = "徽章目录",
        subtitle = buildString {
            append("来自 ${state.sourceName}")
            catalog.total?.let { append(" · $it 枚") }
        },
        onDismiss = { onEvent(ProfileEventV2.CloseBadgeCatalog) },
        dismissContentDescription = "关闭徽章目录",
        scrollable = false,
        modifier = Modifier.testTag(PROFILE_BADGE_CATALOG_SHEET_TAG),
        actions = {
            ThreadButton(
                onClick = { onEvent(ProfileEventV2.RetryBadgeCatalog) },
                text = "刷新",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                loading = catalog.phase == ProfileSectionPhaseV2.Loading,
                enabled = catalog.phase != ProfileSectionPhaseV2.Loading,
            )
            ThreadButton(
                onClick = { onEvent(ProfileEventV2.CloseBadgeCatalog) },
                text = "关闭",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        },
    ) {
        TrustLevelNoteV2(state = state)
        when {
            catalog.phase == ProfileSectionPhaseV2.Loading && catalog.items.isEmpty() -> {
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

            catalog.phase == ProfileSectionPhaseV2.Error && catalog.items.isEmpty() -> {
                ThreadErrorState(
                    title = "读取徽章目录失败",
                    message = catalog.error,
                    onRetry = { onEvent(ProfileEventV2.RetryBadgeCatalog) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            catalog.items.isEmpty() -> {
                ThreadEmptyState(
                    reason = ThreadEmptyReasonV2.NoContent,
                    title = "徽章目录为空",
                    body = "来源没有返回任何徽章定义。",
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            else -> {
                Box(Modifier.fillMaxWidth()) {
                    LazyColumn {
                        items(catalog.items, key = { it.id }) { badge ->
                            BadgeCatalogRowV2(
                                badge = badge,
                                owned = state.ownsBadge(badge.id),
                                onClick = { onEvent(ProfileEventV2.OpenBadge(badge)) },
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
                            horizontal = ThreadThemeV2.window.pageGutter(spacing),
                            vertical = spacing.s2,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrustLevelNoteV2(state: ProfileStateV2) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                horizontal = ThreadThemeV2.window.pageGutter(spacing),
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
private fun BadgeCatalogRowV2(
    badge: ProfileBadgeV2,
    owned: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typeLabel = badgeTypeLabelV2(badge.badgeTypeId)
    ThreadListRow(
        title = badge.name,
        meta = listOfNotNull(
            typeLabel,
            badge.description.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "来源未提供描述" },
        onClick = onClick,
        avatarName = badge.name.take(1).uppercase(),
        avatar = if (badge.iconImageUrl.isNullOrBlank()) null else {
            { badgeIconV2(badge, size = 22) }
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
