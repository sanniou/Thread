package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.feature.settings.ConsentEvent
import ai.saniou.thread.feature.settings.ConsentStatus
import ai.saniou.thread.feature.settings.SettingsConsent
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.settings.SettingsFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** 第三方服务: the live consent decisions the transport gate consults. */
@Composable
internal fun SettingsConsentPanel(
    consent: SettingsConsent,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsLabel(
            title = "第三方服务",
            summary = "这些服务不属于你添加的来源站本身；同意后对应请求才会发出，拒绝或未同意时该功能会明确报错。",
            enabled = enabled,
        )
        consent.loadError?.let { message ->
            SettingsNote(
                "第三方服务读取失败：$message",
                error = true,
                modifier = Modifier.testTag("settings-consent-load-error"),
            )
            ThreadButton(
                text = "重试",
                onClick = { onEvent(ConsentEvent.ConsentRequested) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = enabled && !consent.loading,
                loading = consent.loading,
                modifier = Modifier.testTag("settings-consent-retry"),
            )
        }
        consent.feedback?.let { feedback ->
            SettingsInlineBanner(
                message = when (feedback) {
                    SettingsFeedback.Saved -> "第三方服务设置已保存"
                    SettingsFeedback.Reset -> "第三方服务设置已恢复默认"
                    is SettingsFeedback.Failed -> feedback.message
                },
                isError = feedback.isError,
                onDismiss = { onEvent(ConsentEvent.DismissConsentFeedback) },
                modifier = Modifier.testTag("settings-consent-feedback"),
            )
        }
        if (consent.loading && !consent.loaded) SettingsNote("正在读取第三方服务…")
        consent.services.forEachIndexed { index, service ->
            if (index > 0) ThreadHairline()
            ConsentServiceRow(
                service = service,
                status = consent.status(service),
                pending = consent.pendingServiceId == service.id,
                enabled = enabled && consent.controlsEnabled,
                onEvent = onEvent,
            )
        }
        SettingsNote(
            "同意状态由传输层直接读取：在下次请求前生效。拒绝一个已同意的服务会立即撤销，" +
                "其请求会被拦下并提示原因。",
            modifier = Modifier.testTag("settings-consent-note"),
        )
    }
}

@Composable
private fun ConsentServiceRow(
    service: ThirdPartyService,
    status: ConsentStatus,
    pending: Boolean,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    val consented = status == ConsentStatus.Consented
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8)
            .testTag("settings-consent-${service.id}"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                SettingsLabel(
                    title = service.name,
                    summary = service.summary,
                    enabled = enabled || pending,
                )
            }
            ThreadChip(
                label = if (pending) "正在保存…" else status.label,
                variant = ThreadChipVariant.Tag,
                modifier = Modifier.testTag("settings-consent-status-${service.id}"),
            )
        }
        SettingsNote(
            if (consented) {
                "已允许：${consentEffect(service)}"
            } else {
                "拒绝或未同意时：${consentEffect(service)}将无法使用，请求会在发出前被拦下并提示原因。"
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            if (!consented) {
                ThreadButton(
                    text = "同意",
                    onClick = {
                        onEvent(ConsentEvent.ConsentAnswerChanged(service.id, consented = true))
                    },
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = enabled,
                    modifier = Modifier.testTag("settings-consent-accept-${service.id}"),
                )
            }
            if (consented || status == ConsentStatus.Declined) {
                ThreadButton(
                    text = if (consented) "撤销同意" else "保持拒绝",
                    onClick = {
                        onEvent(ConsentEvent.ConsentAnswerChanged(service.id, consented = false))
                    },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    enabled = enabled && consented,
                    modifier = Modifier.testTag("settings-consent-decline-${service.id}"),
                )
            }
        }
        if (status == ConsentStatus.Declined) {
            SettingsNote(
                "当前状态：已拒绝。",
                modifier = Modifier.testTag("settings-consent-declined-${service.id}"),
            )
        }
        if (pending) {
            SettingsNote(
                "正在写入…",
                modifier = Modifier.testTag("settings-consent-pending-${service.id}"),
            )
        }
    }
}

/**
 * What a service is for, in the reader's words.
 *
 * Derived from the catalog summary rather than a second hand-written table: a service
 * added to `ThreadThirdPartyServices` gets a row here with no code change.
 */
internal fun consentEffect(service: ThirdPartyService): String = when (service.id) {
    ai.saniou.thread.domain.model.consent.ConsentServiceIds.Update -> "检查新版本并下载安装包"
    else -> service.summary.substringBefore('（').trim().ifBlank { service.name }
}
