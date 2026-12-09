package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.patterns.ThreadListRow
import ai.saniou.coreui.components.primitives.ThreadBadge
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadDividerInset
import ai.saniou.coreui.components.primitives.ThreadTextField
import ai.saniou.coreui.components.theme.ThreadTheme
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
 * and the image CDN values are consumed by the image loader. The resolution test
 * still talks to the selected provider directly so a "success" row is evidence the
 * endpoint answered. Platform limits (iOS/browser resolution, ECH) are stated in the
 * section note and the engine line instead of being implied away.
 *
 * Discrete controls (provider, CDN toggle) save immediately and roll back through
 * [SettingsNetworkReducer]; the two URL fields require an explicit commit so a
 * half-typed endpoint is never written.
 */
@Composable
internal fun SettingsNetworkSection(
    network: NetworkState,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
    cdn: CdnState = CdnState(),
    diagnostics: NetworkDiagnostics = NetworkDiagnostics(),
    sources: List<SourceSetting> = emptyList(),
    canCopyText: Boolean = false,
    consent: SettingsConsent = SettingsConsent(),
) {
    val enabled = network.controlsEnabled
    // The mirror list is fetched when Settings is opened, not at app start: the consent
    // decision is only meaningful here, and an app launch must not call the source API
    // for a section nobody opened.
    LaunchedEffect(Unit) { onEvent(CdnEvent.CdnRequested) }
    Column(modifier = modifier.fillMaxWidth()) {
        NetworkNote(
            "DoH 已接入 HTTP 引擎（JVM/Android）：开启后由所选服务解析主机名，失败自动回退系统解析；" +
                "iOS 与浏览器引擎仍由系统解析。代理仅对 OkHttp 生效。图片 CDN 已接入图片加载，" +
                "关闭时图片地址保持原样。ECH 当前 Ktor/OkHttp 版本不支持配置。",
        )
        network.loadError?.let { message ->
            NetworkNote("网络设置读取失败：$message", error = true)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ThreadTheme.spacing.s5),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    onClick = { onEvent(SettingsEvent.NetworkRequested) },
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
            NetworkNote("正在读取网络设置…")
        }
        network.feedback?.let { feedback ->
            SettingsInlineBanner(
                message = feedback.networkMessage(),
                isError = feedback.isError,
                onDismiss = { onEvent(SettingsEvent.DismissNetworkFeedback) },
                modifier = Modifier.testTag("settings-network-feedback"),
            )
        }

        DohProviderRows(
            network = network,
            enabled = enabled,
            onSelect = { onEvent(SettingsEvent.DohProviderSelected(it)) },
        )

        if (network.provider == NetworkDohProvider.Custom) {
            ThreadDivider(inset = ThreadDividerInset.Start16)
            NetworkCommitField(
                title = "自定义 DoH 地址",
                summary = "RFC 8484 JSON 端点；https、完整主机名、不能带查询参数。回车或点击「保存地址」写入。",
                value = network.customUrlDraft,
                placeholder = "https://dns.example.com/dns-query",
                error = network.customUrlError,
                dirty = network.customUrlDirty,
                canSave = network.canSaveCustomUrl,
                saveLabel = "保存地址",
                onValueChange = { onEvent(SettingsEvent.DohCustomUrlChanged(it)) },
                onCommit = { onEvent(SettingsEvent.DohCustomUrlCommitted) },
                enabled = enabled,
                testTag = "settings-doh-custom",
            )
        }

        ThreadDivider(inset = ThreadDividerInset.Start16)
        DohTestRow(
            network = network,
            enabled = enabled,
            onTest = { onEvent(SettingsEvent.TestDohRequested) },
        )

        SettingsNetworkProxySection(
            network = network,
            enabled = enabled,
            onEvent = onEvent,
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkImageCdnSection(
            network = network,
            enabled = enabled,
            onEvent = onEvent,
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkCdnSection(
            cdn = cdn,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-cdn"),
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkTuningSection(
            network = network,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-network-tuning"),
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkEdgeSection(
            network = network,
            diagnostics = diagnostics,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-network-edge"),
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsConsentSection(
            consent = consent,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-consent"),
        )

        ThreadDivider(inset = ThreadDividerInset.Start16)
        SettingsNetworkDiagnosticsSection(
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
private fun DohProviderRows(
    network: NetworkState,
    enabled: Boolean,
    onSelect: (NetworkDohProvider) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "DoH 解析服务",
            style = ThreadTheme.typography.uiBody,
            color = if (enabled) colors.ink else colors.inkDisabled,
            maxLines = 1,
            modifier = Modifier.padding(
                start = spacing.s5,
                end = spacing.s5,
                top = spacing.s4,
                bottom = spacing.s2,
            ),
        )
        NetworkDohProvider.options.forEachIndexed { index, provider ->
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
private fun providerMetaLine(provider: NetworkDohProvider): String = when (provider) {
    NetworkDohProvider.Off -> "不启用 DoH；应用的 HTTP 引擎 DNS 保持现状"
    NetworkDohProvider.Custom -> "使用你自己的 RFC 8484 端点（https）"
    else -> NetworkSettings(provider = provider).dohEndpoint
        ?.removePrefix("https://")
        ?.substringBefore('/')
        ?: provider.label
}

/* ------------------------------------------------------------------------- */
/* Diagnostic                                                                */
/* ------------------------------------------------------------------------- */

@Composable
private fun DohTestRow(
    network: NetworkState,
    enabled: Boolean,
    onTest: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    val running = network.testPhase == DohTestPhase.Running
    SettingsControlShell(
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
        DohTestResultLine(network.testPhase)
    }
}

@Composable
private fun DohTestResultLine(phase: DohTestPhase) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val text: String
    val color: androidx.compose.ui.graphics.Color
    when (phase) {
        DohTestPhase.Idle -> return
        DohTestPhase.Running -> {
            text = "正在解析…"
            color = colors.inkMuted
        }

        is DohTestPhase.Success -> {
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

        is DohTestPhase.Failure -> {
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
internal fun NetworkCommitField(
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
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s4)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        SettingsLabel(title = title, summary = summary, enabled = enabled)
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
                    style = ThreadTheme.typography.meta,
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
private fun NetworkNote(text: String, error: Boolean = false) {
    Text(
        text = text,
        style = ThreadTheme.typography.meta,
        color = if (error) ThreadTheme.colors.danger else ThreadTheme.colors.inkMuted,
        modifier = Modifier.padding(
            horizontal = ThreadTheme.spacing.s5,
            vertical = ThreadTheme.spacing.s3,
        ),
    )
}

private fun SettingsFeedback.networkMessage(): String = when (this) {
    SettingsFeedback.Saved -> "网络设置已保存"
    SettingsFeedback.Reset -> "网络设置已重置"
    is SettingsFeedback.Failed -> message
}
