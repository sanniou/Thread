package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Settings → 网络 → 图片来源.
 *
 * The section is built around one rule the audit called out: mirrors are a privacy choice,
 * so the official host is used until the user says otherwise, and the mirror list the source
 * API returned is shown with the weights the API reported. Selecting a host or typing a pin
 * writes through `CdnManager.reloadPolicy`, so the very next image request uses it; the probe
 * is a real GET, and a host that has not been probed shows no health.
 */
@Composable
internal fun SettingsNetworkCdnSectionV2(
    cdn: CdnStateV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadThemeV2.spacing
    val colors = ThreadThemeV2.colors
    val controls = enabled && cdn.controlsEnabled
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsLabelV2(
            title = "图片来源 CDN",
            summary = "NMB 接口会返回多个图片镜像及其权重；镜像由第三方托管，默认只用官方主机。",
            enabled = controls,
        )
        Text(
            text = "当前：${cdn.directory.currentBase}",
            style = ThreadThemeV2.typography.meta,
            color = colors.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = spacing.s5, vertical = spacing.s2)
                .testTag("settings-cdn-current"),
        )
        cdn.loadError?.let { message ->
            Text(
                text = "图片来源读取失败：$message",
                style = ThreadThemeV2.typography.meta,
                color = colors.danger,
                modifier = Modifier.padding(horizontal = spacing.s5, vertical = spacing.s2),
            )
        }
        cdn.feedback?.let { feedback ->
            SettingsInlineBannerV2(
                message = feedback.cdnMessage(),
                isError = feedback.isError,
                onDismiss = { onEvent(CdnEventV2.DismissCdnFeedback) },
                modifier = Modifier.testTag("settings-cdn-feedback"),
            )
        }

        if (!cdn.settings.mirrorsConsented) {
            ConsentRowV2(
                asked = cdn.settings.asked,
                enabled = controls,
                onConsent = { onEvent(CdnEventV2.CdnConsentChanged(true)) },
                onKeepOfficial = { onEvent(CdnEventV2.CdnConsentChanged(false)) },
            )
        } else {
            SettingsActionRowV2(
                title = "使用镜像",
                summary = "已同意使用第三方图片镜像；可随时切回官方主机。",
                enabled = controls,
            ) {
                ThreadButton(
                    onClick = { onEvent(CdnEventV2.CdnConsentChanged(false)) },
                    text = "切回官方",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = controls,
                    modifier = Modifier.testTag("settings-cdn-revoke"),
                )
            }
            ThreadDivider(inset = ThreadDividerInset.Start16)
            MirrorListV2(cdn = cdn, enabled = controls, onEvent = onEvent)
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        CdnOverrideFieldV2(cdn = cdn, enabled = controls, onEvent = onEvent)
        ThreadDivider(inset = ThreadDividerInset.Start16)
        CdnProbeRowV2(cdn = cdn, enabled = controls, onEvent = onEvent)
    }
}

@Composable
private fun ConsentRowV2(
    asked: Boolean,
    enabled: Boolean,
    onConsent: () -> Unit,
    onKeepOfficial: () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s3)
            .testTag("settings-cdn-consent"),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = if (asked) {
                "上次选择了官方主机。使用镜像会把图片请求发给第三方，可随时改回。"
            } else {
                "是否允许使用来源提供的第三方图片镜像？选择「保持官方」后不再询问，也可以随时改。"
            },
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadButton(
                onClick = onConsent,
                text = "同意使用镜像",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = enabled,
                modifier = Modifier.testTag("settings-cdn-consent-accept"),
            )
            ThreadButton(
                onClick = onKeepOfficial,
                text = "保持官方",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
                enabled = enabled,
                modifier = Modifier.testTag("settings-cdn-consent-decline"),
            )
        }
    }
}

@Composable
private fun MirrorListV2(
    cdn: CdnStateV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    if (cdn.directory.hosts.isEmpty()) {
        Text(
            text = "来源没有返回镜像列表；当前使用官方主机。",
            style = ThreadThemeV2.typography.meta,
            color = ThreadThemeV2.colors.inkMuted,
            modifier = Modifier
                .padding(horizontal = ThreadThemeV2.spacing.s5, vertical = ThreadThemeV2.spacing.s2)
                .testTag("settings-cdn-empty"),
        )
        return
    }
    cdn.directory.hosts.forEachIndexed { index, host ->
        if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
        ThreadListRow(
            title = host.url.removePrefix("https://"),
            meta = "权重 ${weightLabelV2(host.weight)}",
            onClick = { onEvent(CdnEventV2.CdnHostSelected(host.url)) },
            enabled = enabled,
            selected = host.isCurrent,
            trailing = if (host.isCurrent) {
                { ThreadBadge(text = "当前", tone = ThreadBadgeTone.Ok) }
            } else {
                null
            },
            modifier = Modifier.testTag("settings-cdn-host-${host.url.hashCode()}"),
        )
    }
    ThreadListRow(
        title = cdn.directory.officialBase.removePrefix("https://"),
        meta = "官方主机 · 不经过第三方",
        onClick = { onEvent(CdnEventV2.CdnHostSelected("")) },
        enabled = enabled,
        selected = cdn.directory.currentBase == cdn.directory.officialBase,
        trailing = if (cdn.directory.currentBase == cdn.directory.officialBase) {
            { ThreadBadge(text = "当前", tone = ThreadBadgeTone.Ok) }
        } else {
            null
        },
        modifier = Modifier.testTag("settings-cdn-host-official"),
    )
}

@Composable
private fun CdnOverrideFieldV2(
    cdn: CdnStateV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag("settings-cdn-override"),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        SettingsLabelV2(
            title = "自定义图片主机",
            summary = "只填 https 主机名（可带端口），不要带路径；留空表示自动。",
            enabled = enabled,
        )
        ThreadTextField(
            value = cdn.overrideDraft,
            onValueChange = { onEvent(CdnEventV2.CdnOverrideChanged(it)) },
            placeholder = "https://image.example.com",
            error = cdn.overrideError,
            helper = if (cdn.overrideDirty) "有未保存的修改" else "保存后立即用于图片加载",
            enabled = enabled,
            imeAction = ImeAction.Done,
            onImeAction = { onEvent(CdnEventV2.CdnOverrideCommitted) },
            modifier = Modifier.testTag("settings-cdn-override-field"),
            fieldModifier = Modifier.testTag("settings-cdn-override-input"),
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadButton(
                onClick = { onEvent(CdnEventV2.CdnOverrideCommitted) },
                text = "保存主机",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = enabled && cdn.canSaveOverride,
                modifier = Modifier.testTag("settings-cdn-override-save"),
            )
        }
    }
}

@Composable
private fun CdnProbeRowV2(
    cdn: CdnStateV2,
    enabled: Boolean,
    onEvent: (SettingsEventV2) -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val phase = cdn.probePhase
    val running = phase is CdnProbePhaseV2.Running
    val target = cdn.directory.currentBase
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsActionRowV2(
            title = "测试图片主机",
            summary = "对当前主机发一次真实请求，报告状态码与耗时；只读诊断，不改配置。",
            enabled = enabled,
        ) {
            ThreadButton(
                onClick = { onEvent(CdnEventV2.CdnProbeRequested(target)) },
                text = "测试",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = enabled && !running,
                loading = running,
                modifier = Modifier.testTag("settings-cdn-probe"),
            )
        }
        val line: Pair<String, Boolean>? = when (phase) {
            CdnProbePhaseV2.Idle -> null
            is CdnProbePhaseV2.Running -> "正在请求 ${phase.url}…" to false
            is CdnProbePhaseV2.Success ->
                "${phase.url} → ${phase.statusCode} · ${phase.latencyMillis} ms" to false
            is CdnProbePhaseV2.Failure -> "${phase.url} 失败：${phase.message}" to true
        }
        line?.let { (text, isError) ->
            Text(
                text = text,
                style = ThreadThemeV2.typography.meta,
                color = if (isError) ThreadThemeV2.colors.danger else ThreadThemeV2.colors.inkMuted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = spacing.s5, vertical = spacing.s2)
                    .testTag("settings-cdn-probe-result"),
            )
        }
    }
}

private fun weightLabelV2(weight: Double): String {
    val scaled = (weight * 100).toInt().coerceAtLeast(0)
    return "${scaled / 100}.${(scaled % 100).toString().padStart(2, '0')}"
}

private fun SettingsFeedbackV2.cdnMessage(): String = when (this) {
    SettingsFeedbackV2.Saved -> "图片来源设置已保存"
    SettingsFeedbackV2.Reset -> "图片来源设置已重置"
    is SettingsFeedbackV2.Failed -> message
}
