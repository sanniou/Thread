package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.patterns.ThreadListRow
import ai.saniou.coreui.v2.primitives.ThreadBadge
import ai.saniou.coreui.v2.primitives.ThreadBadgeTone
import ai.saniou.coreui.v2.primitives.ThreadButton
import ai.saniou.coreui.v2.primitives.ThreadButtonSize
import ai.saniou.coreui.v2.primitives.ThreadButtonVariant
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerInset
import ai.saniou.coreui.v2.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.v2.primitives.ThreadTextField
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val CDN_SEGMENT_MAX_WIDTH_DP = 240

/** Off/on order matches the appearance rows: the default first. */
private val CdnOptionsV2: List<Boolean> = listOf(false, true)

/**
 * Settings -> 网络.
 *
 * Honest scope: DoH here is a diagnostics + configuration foundation. The
 * resolution test really talks to the selected provider, but the app's HTTP engine
 * still resolves through the platform resolver, and the image CDN values are only
 * persisted (the image pipeline does not consume them yet). Both facts are stated in
 * the section note instead of being implied away.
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
) {
    val enabled = network.controlsEnabled
    Column(modifier = modifier.fillMaxWidth()) {
        NetworkNoteV2(
            "DoH 目前用于诊断与配置基础：测试会走所选服务，但应用的 HTTP 引擎 DNS 尚未切换。" +
                "图片 CDN 参数会保存，图片加载管线接入仍待完成。",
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

        ThreadDivider(inset = ThreadDividerInset.Start16)
        CdnToggleRowV2(
            network = network,
            enabled = enabled,
            onToggle = { onEvent(SettingsEventV2.ImageCdnToggled(it)) },
        )

        if (network.settings.imageCdnEnabled) {
            ThreadDivider(inset = ThreadDividerInset.Start16)
            NetworkCommitFieldV2(
                title = "CDN 基础地址",
                summary = "可选。留空表示不重写图片地址；非空时必须是 https 的绝对地址。仅保存配置。",
                value = network.cdnBaseDraft,
                placeholder = "https://cdn.example.com",
                error = network.cdnBaseError,
                dirty = network.cdnBaseDirty,
                canSave = network.canSaveCdnBase,
                saveLabel = "保存地址",
                onValueChange = { onEvent(SettingsEventV2.ImageCdnBaseChanged(it)) },
                onCommit = { onEvent(SettingsEventV2.ImageCdnBaseCommitted) },
                enabled = enabled,
                testTag = "settings-image-cdn-base",
            )
        }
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
        summary = "通过所选服务解析 $DOH_TEST_HOSTNAME 的 A 记录；只用于诊断，不会改变当前解析器。",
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

@Composable
private fun CdnToggleRowV2(
    network: NetworkStateV2,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    SettingsControlShellV2(
        title = "图片 CDN 加速",
        summary = "保存 Cloudflare Image Resizing 的开关键；接入图片加载前不会改变任何图片请求。",
    ) {
        ThreadSegmentedTabs(
            options = CdnOptionsV2,
            selected = network.settings.imageCdnEnabled,
            onSelect = onToggle,
            label = { on -> if (on) "开启" else "关闭" },
            enabled = enabled,
            modifier = Modifier
                .widthIn(max = CDN_SEGMENT_MAX_WIDTH_DP.dp)
                .fillMaxWidth()
                .testTag("settings-image-cdn"),
        )
    }
}

/* ------------------------------------------------------------------------- */
/* Shared pieces                                                             */
/* ------------------------------------------------------------------------- */

/**
 * Label + text field + explicit commit. The field is the only place a half-typed
 * URL lives; nothing is written until [onCommit] (button or IME action) fires.
 */
@Composable
private fun NetworkCommitFieldV2(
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
