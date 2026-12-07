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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Settings -> 网络.
 *
 * Scope: the saved provider is the engine's resolver on JVM/Android
 * (`SettingsNetworkPolicyStore` -> OkHttp `Dns`), the proxy is applied per connection,
 * and the image CDN values are consumed by the v2 image loader. The resolution test
 * still talks to the selected provider directly so a "success" row is evidence the
 * endpoint answered. Platform limits (iOS/browser resolution, ECH) are stated in the
 * section note and the engine line instead of being implied away.
 *
 * Discrete controls (provider, CDN toggle) save immediately and roll back through
 * [SettingsNetworkReducerV2]; the two URL fields require an explicit commit so a
 * half-typed endpoint is never written.
 */
@Composable
internal fun SettingsNetworkSectionV2(
    network: NetworkStateV2,
    onEvent: (SettingsEventV2) -> Unit,
    modifier: Modifier = Modifier,
    cdn: CdnStateV2 = CdnStateV2(),
    diagnostics: NetworkDiagnosticsV2 = NetworkDiagnosticsV2(),
    sources: List<SourceSettingV2> = emptyList(),
    canCopyText: Boolean = false,
    consent: SettingsConsentV2 = SettingsConsentV2(),
) {
    val enabled = network.controlsEnabled
    // The mirror list is fetched when Settings is opened, not at app start: the consent
    // decision is only meaningful here, and an app launch must not call the source API
    // for a section nobody opened.
    LaunchedEffect(Unit) { onEvent(CdnEventV2.CdnRequested) }
    Column(modifier = modifier.fillMaxWidth()) {
        NetworkNoteV2(
            "DoH 已接入 HTTP 引擎（JVM/Android）：开启后由所选服务解析主机名，失败自动回退系统解析；" +
                "iOS 与浏览器引擎仍由系统解析。代理仅对 OkHttp 生效。图片 CDN 已接入图片加载，" +
                "关闭时图片地址保持原样。ECH 当前 Ktor/OkHttp 版本不支持配置。",
        )
        network.loadError?.let { message ->
            NetworkNoteV2("网络设置读取失败：$message", error = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThreadThemeV2.spacing.s5),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    onClick = { onEvent(SettingsEventV2.NetworkRequested) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                    enabled = !network.loading,
                    loading = network.loading,
                    modifier = Modifier.testTag("settings-network-retry"),
                )
            }
        }
        if (network.loading && !network.loaded) {
            NetworkNoteV2("正在读取网络设置…")
        }
        network.feedback?.let { feedback ->
            SettingsInlineBannerV2(
                message = feedback.networkMessage(),
                isError = feedback.isError,
                onDismiss = { onEvent(SettingsEventV2.DismissNetworkFeedback) },
                modifier = Modifier.testTag("settings-network-feedback"),
            )
        }

        DohProviderRowsV2(
            network = network,
            enabled = enabled,
            onSelect = { onEvent(SettingsEventV2.DohProviderSelected(it)) },
        )

        if (network.provider == NetworkDohProviderV2.Custom) {
            ThreadDivider(inset = ThreadDividerInset.Start16)
            NetworkCommitFieldV2(
                title = "自定义 DoH 地址",
                summary = "RFC 8484 JSON 端点；https、完整主机名、不能带查询参数。回车或点击「保存地址」写入。",
                value = network.customUrlDraft,
                placeholder = "https://dns.example.com/dns-query",
                error = network.customUrlError,
                dirty = network.customUrlDirty,
                canSave = network.canSaveCustomUrl,
                saveLabel = "保存地址",
                onValueChange = { onEvent(SettingsEventV2.DohCustomUrlChanged(it)) },
                onCommit = { onEvent(SettingsEventV2.DohCustomUrlCommitted) },
                enabled = enabled,
                testTag = "settings-doh-custom",
            )
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        DohTestRowV2(
            network = network,
            enabled = enabled,
            onTest = { onEvent(SettingsEventV2.TestDohRequested) },
        )

        SettingsNetworkProxySectionV2(
            network = network,
            enabled = enabled,
            onEvent = onEvent,
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkImageCdnSectionV2(
            network = network,
            enabled = enabled,
            onEvent = onEvent,
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkCdnSectionV2(
            cdn = cdn,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-cdn"),
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkTuningSectionV2(
            network = network,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-network-tuning"),
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkEdgeSectionV2(
            network = network,
            diagnostics = diagnostics,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-network-edge"),
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsConsentSectionV2(
            consent = consent,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-consent"),
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkDiagnosticsSectionV2(
            diagnostics = diagnostics,
            sources = sources,
            canCopy = canCopyText,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-network-diagnostics"),
        )
    }
}

/* ------------------------------------------------------------------------- */
/* DoH provider choice                                                       */
/* ------------------------------------------------------------------------- */

@Composable
private fun DohProviderRowsV2(
    network: NetworkStateV2,
    enabled: Boolean,
    onSelect: (NetworkDohProviderV2) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "DoH 解析服务",
            style = ThreadThemeV2.typography.uiBody,
            color = if (enabled) colors.ink else colors.inkDisabled,
            maxLines = 1,
            modifier = Modifier.padding(
                start = spacing.s5,
                end = spacing.s5,
                top = spacing.s4,
                bottom = spacing.s2,
            ),
        )
        NetworkDohProviderV2.options.forEachIndexed { index, provider ->
            if (index > 0) ThreadDivider(inset = ThreadDividerInset.Start16)
            val selected = provider == network.provider
            ThreadListRow(
                title = provider.label,
                meta = providerMetaLine(provider),
                onClick = { onSelect(provider) },
                enabled = enabled,
                selected = selected,
                trailing = if (selected) {
                    { ThreadBadge(text = "当前", tone = ThreadBadgeTone.Ok) }
                } else {
                    null
                },
                modifier = Modifier.testTag("settings-doh-${provider.storageKey}"),
            )
        }
    }
}

/**
 * Endpoint hosts come from the real provider catalog, never from a copied string.
 * The custom row stays generic: its endpoint (and any validation error) belongs to
 * the field below, so repeating it here would show the same message twice.
 */
private fun providerMetaLine(provider: NetworkDohProviderV2): String = when (provider) {
    NetworkDohProviderV2.Off -> "不启用 DoH；应用的 HTTP 引擎 DNS 保持现状"
    NetworkDohProviderV2.Custom -> "使用你自己的 RFC 8484 端点（https）"
    else -> NetworkSettingsV2(provider = provider).dohEndpoint
        ?.removePrefix("https://")
        ?.substringBefore('/')
        ?: provider.label
}

/* ------------------------------------------------------------------------- */
/* Diagnostic                                                                */
/* ------------------------------------------------------------------------- */

@Composable
private fun DohTestRowV2(
    network: NetworkStateV2,
    enabled: Boolean,
    onTest: () -> Unit,
) {
    val spacing = ThreadThemeV2.spacing
    val running = network.testPhase == DohTestPhaseV2.Running
    SettingsControlShellV2(
        title = "测试解析",
        summary = "通过所选服务解析 $DOH_TEST_HOSTNAME 的 A 记录；只读诊断，不会改动已保存的解析器。",
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            ThreadButton(
                onClick = onTest,
                text = "测试解析",
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                // Inert while a request is in flight. Switching provider or editing
                // the URL drops the pending result: the reducer resets the phase and
                // the store ignores the older token when it answers.
                enabled = enabled && network.canTestDoh,
                loading = running,
                modifier = Modifier.testTag("settings-doh-test"),
            )
        }
        DohTestResultLineV2(network.testPhase)
    }
}

@Composable
private fun DohTestResultLineV2(phase: DohTestPhaseV2) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val text: String
    val color: androidx.compose.ui.graphics.Color
    when (phase) {
        DohTestPhaseV2.Idle -> return
        DohTestPhaseV2.Running -> {
            text = "正在解析…"
            color = colors.inkMuted
        }

        is DohTestPhaseV2.Success -> {
            val result = phase.result
            text = buildString {
                append(result.providerLabel)
                append(" · ")
                append(result.hostname)
                append(" → ")
                append(result.addresses.joinToString(", "))
                append(" · ")
                append(result.latencyMillis)
                append(" ms")
            }
            color = colors.ok
        }

        is DohTestPhaseV2.Failure -> {
            text = phase.message
            color = colors.danger
        }
    }
    Text(
        text = text,
        style = typography.meta,
        color = color,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.testTag("settings-doh-result"),
    )
}

/* ------------------------------------------------------------------------- */
/* Image CDN                                                                 */
/* ------------------------------------------------------------------------- */

/* ------------------------------------------------------------------------- */
/* Shared pieces                                                             */
/* ------------------------------------------------------------------------- */

/**
 * Label + text field + explicit commit. The field is the only place a half-typed
 * URL lives; nothing is written until [onCommit] (button or IME action) fires.
 */
@Composable
internal fun NetworkCommitFieldV2(
    title: String,
    summary: String,
    value: String,
    placeholder: String,
    error: String?,
    dirty: Boolean,
    canSave: Boolean,
    saveLabel: String,
    onValueChange: (String) -> Unit,
    onCommit: () -> Unit,
    enabled: Boolean,
    testTag: String,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        SettingsLabelV2(title = title, summary = summary, enabled = enabled)
        ThreadTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            error = error,
            helper = if (!dirty) "回车或点击「$saveLabel」写入" else "有未保存的修改",
            enabled = enabled,
            imeAction = ImeAction.Done,
            onImeAction = onCommit,
            modifier = Modifier.testTag("$testTag-field"),
            fieldModifier = Modifier.testTag("$testTag-input"),
        )
        // The save button is 44dp-tall target via ThreadButton; a dirty marker keeps
        // "typed but not persisted" visible without a second banner.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            if (dirty) {
                Text(
                    text = "尚未保存",
                    style = ThreadThemeV2.typography.meta,
                    color = colors.inkMuted,
                )
            }
            ThreadButton(
                onClick = onCommit,
                text = saveLabel,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Compact,
                enabled = enabled && canSave,
                modifier = Modifier.testTag("$testTag-save"),
            )
        }
    }
}

@Composable
private fun NetworkNoteV2(text: String, error: Boolean = false) {
    Text(
        text = text,
        style = ThreadThemeV2.typography.meta,
        color = if (error) ThreadThemeV2.colors.danger else ThreadThemeV2.colors.inkMuted,
        modifier = Modifier.padding(
            horizontal = ThreadThemeV2.spacing.s5,
            vertical = ThreadThemeV2.spacing.s3,
        ),
    )
}

private fun SettingsFeedbackV2.networkMessage(): String = when (this) {
    SettingsFeedbackV2.Saved -> "网络设置已保存"
    SettingsFeedbackV2.Reset -> "网络设置已重置"
    is SettingsFeedbackV2.Failed -> message
}
