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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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



/**
 * Stateful "管理社交来源" sheet: owns its store and disposes it with the overlay.
 *
 * [onSourcesChanged] is invoked after every successful save/toggle/removal so the
 * timeline store can reload its enabled scope and fall back to 全部 when the
 * selected source was removed or disabled.
 */

@Composable
internal fun SocialSourceEditorV2(
    state: SocialSourcesStateV2,
    form: SocialSourceFormV2,
    onEvent: (SocialSourcesEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography

    Text(
        text = if (form.isNew) {
            "服务器会以主机名生成稳定 id；同一台服务器会更新已有来源。"
        } else {
            "修改服务器地址会清空该来源已缓存的动态；留空令牌则保留已保存的令牌。"
        },
        style = typography.meta,
        color = colors.inkMuted,
    )
    Spacer(Modifier.height(spacing.s4))

    ThreadTextField(
        value = form.displayName,
        onValueChange = { onEvent(SocialSourcesEventV2.DisplayNameChanged(it)) },
        label = "显示名称",
        placeholder = "例如 Mastodon 实例",
        enabled = !state.saving,
        singleLine = true,
        fieldModifier = Modifier.testTag(SOCIAL_SOURCE_NAME_TAG),
    )
    Spacer(Modifier.height(spacing.s3))
    ThreadTextField(
        value = form.baseUrl,
        onValueChange = { onEvent(SocialSourcesEventV2.BaseUrlChanged(it)) },
        label = "服务器地址",
        placeholder = "https://mastodon.social",
        helper = "必须以 https:// 或 http:// 开头；保存时会去掉末尾 /",
        enabled = !state.saving,
        singleLine = true,
        fieldModifier = Modifier.testTag(SOCIAL_SOURCE_BASE_URL_TAG),
    )
    Spacer(Modifier.height(spacing.s3))
    ThreadTextField(
        value = form.accessToken,
        onValueChange = { onEvent(SocialSourcesEventV2.AccessTokenChanged(it)) },
        label = "访问令牌",
        placeholder = if (form.isNew) "必填" else "留空则保留已保存的令牌",
        helper = if (form.isNew) {
            "新来源必须填写访问令牌"
        } else {
            "留空保留已保存的令牌；填写则替换"
        },
        enabled = !state.saving,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        fieldModifier = Modifier.testTag(SOCIAL_SOURCE_TOKEN_TAG),
    )

    state.formError?.takeIf { it.isNotBlank() }?.let { message ->
        Spacer(Modifier.height(spacing.s3))
        Text(
            text = message,
            style = typography.meta,
            color = colors.danger,
            modifier = Modifier.testTag("v2-social-source-form-error"),
        )
    }

    Spacer(Modifier.height(spacing.s4))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadButton(
            onClick = { onEvent(SocialSourcesEventV2.CancelForm) },
            text = "取消",
            variant = ThreadButtonVariant.Quiet,
            size = ThreadButtonSize.Compact,
            enabled = !state.saving,
        )
        Spacer(Modifier.weight(1f))
        ThreadButton(
            onClick = { onEvent(SocialSourcesEventV2.Save) },
            text = if (form.isNew) "添加来源" else "保存修改",
            variant = ThreadButtonVariant.Primary,
            size = ThreadButtonSize.Regular,
            enabled = state.canSave,
            loading = state.saving,
            contentDescription = if (form.isNew) "保存新社交来源" else "保存社交来源修改",
            modifier = Modifier.testTag(SOCIAL_SOURCE_SAVE_TAG),
        )
    }
}

@Composable
internal fun SocialSourcesBannerV2(
    message: String,
    danger: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    ThreadSurface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surfaceRaised,
        shape = ThreadThemeV2.radii.smShape,
        borderColor = if (danger) colors.danger else colors.hairline,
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
                color = if (danger) colors.danger else colors.inkSecondary,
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
