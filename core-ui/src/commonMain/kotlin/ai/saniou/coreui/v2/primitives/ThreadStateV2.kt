package ai.saniou.coreui.v2.primitives

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * The single empty-state reason enum (spec C16). Copy is generated from the
 * reason, so "nothing here" and "your filter hides everything" never look alike.
 */
enum class ThreadEmptyReasonV2(val defaultTitle: String, val defaultBody: String) {
    NoContent(
        defaultTitle = "还没有内容",
        defaultBody = "这个来源目前没有可显示的条目。",
    ),
    FilteredEmpty(
        defaultTitle = "没有符合筛选的条目",
        defaultBody = "已隐藏部分条目，清除筛选后可查看全部。",
    ),
    SignedOut(
        defaultTitle = "需要登录",
        defaultBody = "该来源需要账号才能查看。",
    ),
    NoPermission(
        defaultTitle = "无权访问",
        defaultBody = "账号没有该版块的权限。",
    ),
    Offline(
        defaultTitle = "离线",
        defaultBody = "显示上次缓存的内容。",
    ),
    Error(
        defaultTitle = "加载失败",
        defaultBody = "请重试，或查看详情。",
    ),
}

/**
 * C16 EmptyState: icon 24, title, one-line body, one primary and one quiet action.
 * [primaryAction] and [secondaryAction] are slots so the design system owns no copy
 * or navigation.
 */
@Composable
fun ThreadEmptyState(
    reason: ThreadEmptyReasonV2,
    modifier: Modifier = Modifier,
    title: String = reason.defaultTitle,
    body: String? = reason.defaultBody,
    primaryAction: (@Composable () -> Unit)? = null,
    secondaryAction: (@Composable () -> Unit)? = null,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s8, vertical = spacing.s8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(colors.surfaceSunken, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(colors.inkMuted, CircleShape),
            )
        }
        Text(
            text = title,
            style = ThreadThemeV2.typography.sectionTitle,
            color = colors.ink,
            textAlign = TextAlign.Center,
        )
        if (body != null) {
            Text(
                text = body,
                style = ThreadThemeV2.typography.uiBody,
                color = colors.inkMuted,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
        if (primaryAction != null || secondaryAction != null) {
            Spacer(Modifier.height(spacing.s2))
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                primaryAction?.invoke()
                secondaryAction?.invoke()
            }
        }
    }
}

/**
 * C17 ErrorState: icon, title, body, Retry and Details. Details is a quiet action
 * that opens diagnostics; error copy must never be the raw internal ID.
 */
@Composable
fun ThreadErrorState(
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    onRetry: (() -> Unit)? = null,
    retryLabel: String = "重试",
    onDetails: (() -> Unit)? = null,
    detailsLabel: String = "详情",
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s8, vertical = spacing.s8),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(colors.dangerSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(colors.danger, CircleShape),
            )
        }
        Text(
            text = title,
            style = ThreadThemeV2.typography.sectionTitle,
            color = colors.ink,
            textAlign = TextAlign.Center,
        )
        if (message != null) {
            Text(
                text = message,
                style = ThreadThemeV2.typography.uiBody,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center,
            )
        }
        if (onRetry != null || onDetails != null) {
            Spacer(Modifier.height(spacing.s2))
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onRetry != null) {
                    ThreadButton(onClick = onRetry, text = retryLabel)
                }
                if (onDetails != null) {
                    ThreadButton(
                        onClick = onDetails,
                        text = detailsLabel,
                        variant = ThreadButtonVariant.Quiet,
                    )
                }
            }
        }
    }
}
