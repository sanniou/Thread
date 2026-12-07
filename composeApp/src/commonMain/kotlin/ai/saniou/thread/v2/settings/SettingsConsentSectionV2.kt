package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Settings → 网络 → 第三方服务.
 *
 * The row the first-run gate's copy promises («之后可在「设置 - 网络 - 第三方服务」里随时更改»).
 * Every row names one service from the domain catalog, says what it is for, says what stops
 * working when it is declined, and shows the state the repository reports — 已同意 / 已拒绝 /
 * 尚未询问. The answer is written through `ConsentRepository`, the same object
 * `ConsentTransportGate` consults, so declining here revokes access on the next request
 * instead of leaving a stale consent behind.
 *
 * The control is never optimistic: a privacy row that flips before the store confirmed it
 * would promise something the transport might not honour. While a write is in flight the row
 * is inert and says so.
 */
@Composable
internal fun SettingsConsentSectionV2(
    consent: SettingsConsentV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsLabelV2(
            title = "第三方服务",
            summary = "这些服务不属于你添加的来源站本身；同意后对应请求才会发出，拒绝或未同意时该功能会明确报错。",
            enabled = enabled,
        )
        consent.loadError?.let { message ->
            Text(
                text = "第三方服务读取失败：$message",
                style = ThreadThemeV2.typography.meta,
                color = colors.danger,
                modifier = Modifier
                    .padding(horizontal = spacing.s5, vertical = spacing.s2)
                    .testTag("settings-consent-load-error"),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s5),
            ) {
                ThreadButton(
                    onClick = { onEvent(ConsentEventV2.ConsentRequested) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = enabled && !consent.loading,
                    loading = consent.loading,
                    modifier = Modifier.testTag("settings-consent-retry"),
                )
            }
        }
        consent.feedback?.let { feedback ->
            SettingsInlineBannerV2(
                message = feedback.consentMessage(),
                isError = feedback.isError,
                onDismiss = { onEvent(ConsentEventV2.DismissConsentFeedback) },
                modifier = Modifier.testTag("settings-consent-feedback"),
            )
        }
        if (consent.loading && !consent.loaded) {
            Text(
                text = "正在读取第三方服务…",
                style = ThreadThemeV2.typography.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
            )
        }
        consent.services.forEachIndexed { index, service ->
            if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
            ConsentServiceRowV2(
                service = service,
                status = consent.status(service),
                pending = consent.pendingServiceId == service.id,
                enabled = enabled && consent.controlsEnabled,
                onEvent = onEvent,
            )
        }
        Text(
            text = "同意状态由传输层直接读取：在下次请求前生效。拒绝一个已同意的服务会立即撤销，" +
                "其请求会被拦下并提示原因。",
            style = ThreadThemeV2.typography.meta,
            color = colors.inkMuted,
            modifier = Modifier
                .padding(start = spacing.s5, end = spacing.s5, top = spacing.s2, bottom = spacing.s4)
                .testTag("settings-consent-note"),
        )
    }
}

@Composable
private fun ConsentServiceRowV2(
    service: ThirdPartyService,
    status: ConsentStatusV2,
    pending: Boolean,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val consented = status == ConsentStatusV2.Consented
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-consent-${service.id}"),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            Text(
                text = service.name,
                style = typography.uiBody,
                color = if (enabled || pending) colors.ink else colors.inkDisabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            ThreadBadge(
                text = if (pending) "正在保存…" else status.label,
                tone = when (status) {
                    ConsentStatusV2.Consented -> ThreadBadgeTone.Ok
                    ConsentStatusV2.Declined -> ThreadBadgeTone.Warn
                    ConsentStatusV2.NotAsked -> ThreadBadgeTone.Neutral
                },
                modifier = Modifier.testTag("settings-consent-status-${service.id}"),
            )
        }
        Text(
            text = service.summary,
            style = typography.meta,
            color = if (enabled || pending) colors.inkSecondary else colors.inkDisabled,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        // What stops working when declined. Stated per row because "declining only affects
        // these features" is the promise the gate makes; the row has to name the feature.
        Text(
            text = if (consented) {
                "已允许：${consentEffectV2(service)}"
            } else {
                "拒绝或未同意时：${consentEffectV2(service)}将无法使用，请求会在发出前被拦下并提示原因。"
            },
            style = typography.meta,
            color = if (consented) colors.inkMuted else colors.warn,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            if (!consented) {
                ThreadButton(
                    onClick = {
                        onEvent(ConsentEventV2.ConsentAnswerChanged(service.id, consented = true))
                    },
                    text = "同意",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                    enabled = enabled,
                    modifier = Modifier.testTag("settings-consent-accept-${service.id}"),
                )
            }
            // Offered whenever an answer exists, so a consent can always be revoked — the
            // requirement that declining an already-consented service really revokes it.
            if (consented || status == ConsentStatusV2.Declined) {
                ThreadButton(
                    onClick = {
                        onEvent(ConsentEventV2.ConsentAnswerChanged(service.id, consented = false))
                    },
                    text = if (consented) "撤销同意" else "保持拒绝",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = enabled && consented,
                    modifier = Modifier.testTag("settings-consent-decline-${service.id}"),
                )
            }
        }
    }
}

/**
 * What a service is for, in the reader's words.
 *
 * Derived from the catalog summary rather than a second hand-written table: a service added to
 * `ThreadThirdPartyServices` gets a row here with no code change, and the two can never drift.
 */
internal fun consentEffectV2(service: ThirdPartyService): String = when (service.id) {
    ai.saniou.thread.domain.model.consent.ConsentServiceIds.Update -> "检查新版本并下载安装包"
    else -> service.summary.substringBefore('（').trim().ifBlank { service.name }
}

private fun SettingsFeedbackV2.consentMessage(): String = when (this) {
    SettingsFeedbackV2.Saved -> "第三方服务设置已保存"
    SettingsFeedbackV2.Reset -> "第三方服务设置已恢复默认"
    is SettingsFeedbackV2.Failed -> message
}
