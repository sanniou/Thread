package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.thread.domain.model.connectivity.ConnectivityState
import ai.saniou.thread.domain.model.connectivity.ConnectivityStatus
import ai.saniou.thread.domain.model.settings.NotificationDelivery
import ai.saniou.thread.domain.model.settings.NotificationPreferenceCategory
import ai.saniou.thread.domain.model.settings.NotificationPreferences
import ai.saniou.thread.domain.repository.NotificationPreferencesRepository
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Instant

/** 通知设置: the six switches and the one delivery choice, persisted as one document. */
@Composable
internal fun NotificationsPanel(repository: NotificationPreferencesRepository) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val scope = rememberCoroutineScope()
    val preferences by repository.observe().collectAsState(initial = NotificationPreferences.Default)
    PanelTitle("通知设置", "选择哪些提醒、以什么方式送达")

    SectionLabel("提醒类型")
    NotificationPreferenceCategory.entries.forEach { category ->
        ToggleRow(
            title = notificationCategoryLabel(category),
            description = notificationCategoryDescription(category),
            checked = preferences.isCategoryEnabled(category),
            onCheckedChange = { enabled ->
                scope.launch { repository.save(preferences.withCategory(category, enabled)) }
            },
        )
    }

    SectionLabel("通知方式")
    NotificationDelivery.entries.forEach { delivery ->
        DeliveryRow(
            delivery = delivery,
            selected = preferences.delivery == delivery,
            onClick = { scope.launch { repository.save(preferences.copy(delivery = delivery)) } },
        )
    }
    if (preferences.delivery != NotificationDelivery.SYSTEM_NOTIFICATION) {
        BasicText(
            "系统通知已关闭；收件箱仍会同步新消息并显示未读数，只是不再弹出系统提醒。",
            style = typography.meta.copy(color = colors.inkMuted),
        )
    }
}

@Composable
private fun DeliveryRow(
    delivery: NotificationDelivery,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThreadTheme.radius.md))
            .clickable(onClick = onClick)
            .padding(vertical = spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (selected) colors.accent else colors.hairline),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.onAccent),
                )
            }
        }
        Column {
            BasicText(
                notificationDeliveryLabel(delivery),
                style = typography.body.copy(color = colors.ink),
            )
            BasicText(
                notificationDeliveryDescription(delivery),
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

/** 离线模式: the real probe state, the retry, and what this device can still do. */
@Composable
internal fun OfflinePanel(
    state: ConnectivityState?,
    onRetry: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val status = state?.status ?: ConnectivityStatus.UNKNOWN
    val statusColor = when (status) {
        ConnectivityStatus.ONLINE -> colors.success
        ConnectivityStatus.OFFLINE -> colors.danger
        ConnectivityStatus.UNKNOWN -> colors.inkMuted
    }
    PanelTitle("离线模式", "连接状态与离线时仍可用的内容")

    ThreadSurface(level = ThreadSurfaceLevel.Sunken) {
        Row(
            modifier = Modifier.fillMaxWidth().testTag(OfflineTestTags.Status),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(statusColor))
            BasicText(
                offlineStatusLabel(state),
                style = typography.bodyStrong.copy(color = statusColor),
            )
        }
        state?.lastCheckedAt?.let { checkedAt ->
            BasicText(
                connectivityAgeLabel(checkedAt, Clock.System.now()),
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
        state?.detail?.takeIf(String::isNotBlank)?.let { detail ->
            BasicText(detail, style = typography.meta.copy(color = colors.inkMuted))
        }
        ThreadButton(
            text = "重新检测",
            onClick = onRetry,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
            enabled = state != null,
            modifier = Modifier.testTag(OfflineTestTags.Retry),
        )
    }

    SectionLabel("离线仍可使用")
    EmptyHint(
        "已缓存的帖子、收藏、历史、草稿与已下载媒体可继续阅读和编辑。" +
            "搜索、发帖、回复、登录与同步需要网络，离线时会给出明确提示而不是一直等待。" +
            "恢复连接后当前页面会自动刷新。",
    )
    if (state == null) {
        BasicText(
            "当前宿主没有接入连接探测；应用不会伪造在线状态。",
            style = typography.meta.copy(color = colors.inkMuted),
        )
    }
}

internal object OfflineTestTags {
    const val Status = "offline-status"
    const val Retry = "offline-retry"
}

internal fun offlineStatusLabel(state: ConnectivityState?): String = when (state?.status) {
    ConnectivityStatus.ONLINE -> "在线"
    ConnectivityStatus.OFFLINE -> "当前离线"
    ConnectivityStatus.UNKNOWN -> "尚未完成首次检测"
    null -> "未接入连接探测"
}

/** A real age, never a fabricated "刚刚"; null means no probe has completed. */
internal fun connectivityAgeLabel(lastCheckedAt: Instant?, now: Instant): String {
    val checked = lastCheckedAt ?: return "尚未完成首次检测"
    val seconds = (now - checked).inWholeSeconds.coerceAtLeast(0)
    return when {
        seconds < 5 -> "上次检测：刚刚"
        seconds < 60 -> "上次检测：${seconds} 秒前"
        seconds < 3_600 -> "上次检测：${seconds / 60} 分钟前"
        else -> "上次检测：${seconds / 3_600} 小时前"
    }
}

internal fun notificationCategoryLabel(category: NotificationPreferenceCategory): String = when (category) {
    NotificationPreferenceCategory.REPLY -> "回复"
    NotificationPreferenceCategory.MENTION -> "提及"
    NotificationPreferenceCategory.LIKE -> "点赞"
    NotificationPreferenceCategory.FOLLOW -> "关注"
    NotificationPreferenceCategory.DIRECT_MESSAGE -> "私信"
    NotificationPreferenceCategory.SYSTEM -> "系统"
}

private fun notificationCategoryDescription(category: NotificationPreferenceCategory): String = when (category) {
    NotificationPreferenceCategory.REPLY -> "有人回复或引用你的帖子"
    NotificationPreferenceCategory.MENTION -> "有人在帖子里 @ 你"
    NotificationPreferenceCategory.LIKE -> "点赞、表情回应或转发"
    NotificationPreferenceCategory.FOLLOW -> "关注、订阅或板块动态"
    NotificationPreferenceCategory.DIRECT_MESSAGE -> "聊天与私信"
    NotificationPreferenceCategory.SYSTEM -> "系统公告与阅读提醒"
}

internal fun notificationDeliveryLabel(delivery: NotificationDelivery): String = when (delivery) {
    NotificationDelivery.IN_APP -> "应用内"
    NotificationDelivery.SYSTEM_NOTIFICATION -> "系统通知"
    NotificationDelivery.OFF -> "关"
}

private fun notificationDeliveryDescription(delivery: NotificationDelivery): String = when (delivery) {
    NotificationDelivery.IN_APP -> "只更新收件箱与角标，不弹出系统提醒"
    NotificationDelivery.SYSTEM_NOTIFICATION -> "在系统托盘或通知中心弹出"
    NotificationDelivery.OFF -> "不弹出系统提醒；收件箱仍同步"
}

@Composable
internal fun AboutPanel(
    currentVersion: String = "",
    onCheckUpdate: (() -> Unit)? = null,
) {
    PanelTitle("关于 Thread", "桌面优先的论坛与阅读工作台")
    EmptyHint(
        buildString {
            append("Thread · 草稿预览版")
            if (currentVersion.isNotBlank()) append(" · v$currentVersion")
            append("。参考项目：TiebaLite（GPLv3）、lightdao、CFluxDo；感谢原作者。")
        },
    )
    if (onCheckUpdate != null) {
        ThreadButton(
            text = "检查更新",
            onClick = onCheckUpdate,
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Small,
        )
    }
}

/** A sunken token plate; the only "empty" rendering the settings panels use. */
@Composable
internal fun EmptyHint(text: String) {
    ThreadSurface(level = ThreadSurfaceLevel.Sunken) {
        BasicText(
            text = text,
            style = ThreadTheme.typography.body.copy(color = ThreadTheme.colors.inkSecondary),
        )
    }
}
