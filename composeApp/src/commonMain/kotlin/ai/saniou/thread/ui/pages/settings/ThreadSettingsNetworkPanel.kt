package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.primitives.ThreadRow
import ai.saniou.coreui.design.primitives.ThreadSegmented
import ai.saniou.coreui.design.primitives.ThreadTabItem
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.feature.settings.CdnState
import ai.saniou.thread.feature.settings.CONNECT_TIMEOUT_OPTIONS_MS
import ai.saniou.thread.feature.settings.DOH_TEST_HOSTNAME
import ai.saniou.thread.feature.settings.DohTestPhase
import ai.saniou.thread.feature.settings.NetworkDiagnostics
import ai.saniou.thread.feature.settings.NetworkDohProvider
import ai.saniou.thread.feature.settings.NetworkProxyType
import ai.saniou.thread.feature.settings.NetworkState
import ai.saniou.thread.feature.settings.ProxyTestPhase
import ai.saniou.thread.feature.settings.RATE_CONCURRENCY_OPTIONS
import ai.saniou.thread.feature.settings.RATE_WINDOW_OPTIONS
import ai.saniou.thread.feature.settings.REQUEST_TIMEOUT_OPTIONS_MS
import ai.saniou.thread.feature.settings.SOURCE_TIMEOUT_IDS
import ai.saniou.thread.feature.settings.SOURCE_TIMEOUT_OPTIONS_MS
import ai.saniou.thread.feature.settings.SettingsConsent
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.settings.SettingsFeedback
import ai.saniou.thread.feature.settings.SourceSetting
import ai.saniou.thread.network.doh.DohHealthSnapshot
import ai.saniou.thread.network.networkEngineCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow

/** 网络: DoH, proxy, image CDN, request budget, edge selection, consent and diagnostics. */
@Composable
internal fun SettingsNetworkPanel(
    network: NetworkState,
    cdn: CdnState,
    diagnostics: NetworkDiagnostics,
    consent: SettingsConsent,
    sources: List<SourceSetting>,
    canCopyText: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = network.controlsEnabled
    // The mirror list is fetched when the section opens, not at app start; a launch
    // must not call the source API for a screen nobody opened.
    LaunchedEffect(Unit) { onEvent(ai.saniou.thread.feature.settings.CdnEvent.CdnRequested) }
    Column(modifier = modifier.fillMaxWidth()) {
        PanelTitle("网络", "解析、代理、图片加速与诊断")
        SettingsNote(
            "DoH 已接入 HTTP 引擎（JVM/Android）：开启后由所选服务解析主机名，失败自动回退系统解析；" +
                "iOS 与浏览器引擎仍由系统解析。代理仅对 OkHttp 生效。图片 CDN 已接入图片加载，" +
                "关闭时图片地址保持原样。ECH 当前 Ktor/OkHttp 版本不支持配置。",
        )
        network.loadError?.let { message ->
            SettingsNote("网络设置读取失败：$message", error = true)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ThreadButton(
                    text = "重试",
                    onClick = { onEvent(SettingsEvent.NetworkRequested) },
                    variant = ThreadButtonVariant.Ghost,
                    size = ThreadButtonSize.Small,
                    enabled = !network.loading,
                    loading = network.loading,
                    modifier = Modifier.testTag("settings-network-retry"),
                )
            }
        }
        if (network.loading && !network.loaded) SettingsNote("正在读取网络设置…")
        network.feedback?.let { feedback ->
            SettingsInlineBanner(
                message = when (feedback) {
                    SettingsFeedback.Saved -> "网络设置已保存"
                    SettingsFeedback.Reset -> "网络设置已重置"
                    is SettingsFeedback.Failed -> feedback.message
                },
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
            ThreadHairline()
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

        ThreadHairline()
        DohTestRow(network = network, enabled = enabled, onTest = { onEvent(SettingsEvent.TestDohRequested) })

        ThreadHairline()
        ProxyControl(network = network, enabled = enabled, onEvent = onEvent)
        ThreadHairline()
        EngineDiagnostics(network.engineHealth)

        ThreadHairline()
        SettingsImageCdnSection(network = network, enabled = enabled, onEvent = onEvent)

        ThreadHairline()
        SettingsNetworkCdnPanel(
            cdn = cdn,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-cdn"),
        )

        ThreadHairline()
        SettingsNetworkTuningPanel(
            network = network,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-network-tuning"),
        )

        ThreadHairline()
        SettingsNetworkEdgePanel(
            network = network,
            diagnostics = diagnostics,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-network-edge"),
        )

        ThreadHairline()
        SettingsConsentPanel(
            consent = consent,
            enabled = enabled,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-consent"),
        )

        ThreadHairline()
        SettingsNetworkDiagnosticsPanel(
            diagnostics = diagnostics,
            sources = sources,
            canCopy = canCopyText,
            onEvent = onEvent,
            modifier = Modifier.testTag("settings-network-diagnostics"),
        )
    }
}

@Composable
private fun DohProviderRows(
    network: NetworkState,
    enabled: Boolean,
    onSelect: (NetworkDohProvider) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsLabel("DoH 解析服务", enabled = enabled)
        NetworkDohProvider.options.forEachIndexed { index, provider ->
            if (index > 0) ThreadHairline()
            val selected = provider == network.provider
            ThreadRow(
                title = provider.label,
                meta = providerMetaLine(provider),
                selected = selected,
                enabled = enabled,
                onClick = { onSelect(provider) },
                trailing = if (selected) {
                    {
                        ThreadChip(
                            label = "当前",
                            variant = ai.saniou.coreui.design.primitives.ThreadChipVariant.Tag,
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.testTag("settings-doh-${provider.storageKey}"),
            )
        }
    }
}

private fun providerMetaLine(provider: NetworkDohProvider): String = when (provider) {
    NetworkDohProvider.Off -> "不启用 DoH；应用的 HTTP 引擎 DNS 保持现状"
    NetworkDohProvider.Custom -> "使用你自己的 RFC 8484 端点（https）"
    else -> ai.saniou.thread.feature.settings.NetworkSettings(provider = provider).dohEndpoint
        ?.removePrefix("https://")
        ?.substringBefore('/')
        ?: provider.label
}

@Composable
private fun DohTestRow(
    network: NetworkState,
    enabled: Boolean,
    onTest: () -> Unit,
) {
    val running = network.testPhase == DohTestPhase.Running
    SettingsControlBlock(
        title = "测试解析",
        summary = "通过所选服务解析 $DOH_TEST_HOSTNAME 的 A 记录；只读诊断，不会改动已保存的解析器。",
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            ThreadButton(
                text = "测试解析",
                onClick = onTest,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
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
    val text: String
    val isError: Boolean
    when (phase) {
        DohTestPhase.Idle -> return
        DohTestPhase.Running -> {
            text = "正在解析…"
            isError = false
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
            isError = false
        }
        is DohTestPhase.Failure -> {
            text = phase.message
            isError = true
        }
    }
    SettingsNote(text, error = isError, modifier = Modifier.testTag("settings-doh-result"))
}

@Composable
private fun ProxyControl(
    network: NetworkState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    SettingsControlBlock(
        title = "代理",
        summary = "HTTP/SOCKS5 代理只作用于 OkHttp 引擎（JVM、Android）；iOS 与浏览器引擎由系统接管，" +
            "该设置不会生效。保存后下一次连接即使用新代理，无需重启。",
    ) {
        ThreadSegmented(
            items = NetworkProxyType.options.map { ThreadTabItem(it.name, it.label) },
            selectedId = network.settings.proxyType.name,
            onSelect = { id ->
                NetworkProxyType.options.firstOrNull { it.name == id }?.let {
                    onEvent(SettingsEvent.ProxyTypeSelected(it))
                }
            },
            modifier = Modifier.testTag("settings-proxy-type"),
        )
        if (!network.settings.proxyType.isEnabled) return@SettingsControlBlock

        ThreadField(
            value = network.proxyHostDraft,
            onValueChange = { onEvent(SettingsEvent.ProxyHostChanged(it)) },
            placeholder = "127.0.0.1",
            label = "主机",
            errorMessage = network.proxyHostError,
            helper = if (network.proxyHostDirty) "有未保存的修改" else "只填主机名或 IP",
            enabled = enabled,
            modifier = Modifier.testTag("settings-proxy-host"),
        )
        ThreadField(
            value = network.proxyUsernameDraft,
            onValueChange = { onEvent(SettingsEvent.ProxyUsernameChanged(it)) },
            placeholder = "可选",
            label = "用户名",
            helper = "HTTP/SOCKS5 basic 认证；留空表示不认证",
            enabled = enabled,
            modifier = Modifier.testTag("settings-proxy-username"),
        )
        ThreadField(
            value = network.proxyPasswordDraft,
            onValueChange = { onEvent(SettingsEvent.ProxyPasswordChanged(it)) },
            placeholder = "可选",
            label = "密码",
            helper = "只保存在本机设置仓库",
            enabled = enabled,
            secret = true,
            modifier = Modifier.testTag("settings-proxy-password"),
        )
        ThreadField(
            value = network.proxyPortDraft,
            onValueChange = { onEvent(SettingsEvent.ProxyPortChanged(it)) },
            placeholder = "7890",
            label = "端口",
            errorMessage = network.proxyPortError,
            helper = if (network.proxyPortDirty) "有未保存的修改" else "1–65535",
            enabled = enabled,
            onSearch = { onEvent(SettingsEvent.ProxyCommitted) },
            modifier = Modifier.testTag("settings-proxy-port"),
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            if (network.proxyDirty) {
                SettingsNote("尚未保存")
            }
            ThreadButton(
                text = "保存代理",
                onClick = { onEvent(SettingsEvent.ProxyCommitted) },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = enabled && network.canSaveProxy,
                modifier = Modifier.testTag("settings-proxy-save"),
            )
            ThreadButton(
                text = "测试代理",
                onClick = { onEvent(SettingsEvent.ProxyTestRequested) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = enabled && network.canTestProxy,
                loading = network.proxyTestPhase == ProxyTestPhase.Running,
                modifier = Modifier.testTag("settings-proxy-test"),
            )
        }
        ProxyTestLine(network.proxyTestPhase)
    }
}

@Composable
private fun ProxyTestLine(phase: ProxyTestPhase) {
    val text: String
    val isError: Boolean
    when (phase) {
        ProxyTestPhase.Idle -> return
        ProxyTestPhase.Running -> {
            text = "正在通过代理请求 ${ai.saniou.thread.network.ProxyProbeRequest.DEFAULT_PROBE_URL}…"
            isError = false
        }
        is ProxyTestPhase.Success -> {
            val result = phase.result
            text = if (result.success) {
                "代理可用 · ${result.statusCode ?: "—"} · ${result.latencyMillis} ms"
            } else {
                "代理请求失败：${result.detail}"
            }
            isError = !result.success
        }
        is ProxyTestPhase.Failure -> {
            text = phase.message
            isError = true
        }
    }
    SettingsNote(text, error = isError, modifier = Modifier.testTag("settings-proxy-test-result"))
}

@Composable
private fun EngineDiagnostics(health: DohHealthSnapshot?) {
    val capabilities = networkEngineCapabilities
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8)
            .testTag("settings-network-engine"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        SettingsLabel(
            title = "引擎解析",
            summary = "传输 ${capabilities.engineName} · DoH " +
                (if (capabilities.dohDns) "已接入" else "由系统解析") +
                " · 代理 " + (if (capabilities.proxy) "可配置" else "由系统接管"),
        )
        BasicText(
            text = engineHealthLine(health),
            style = ThreadTheme.typography.meta.copy(
                color = if (health?.last?.success == false) {
                    ThreadTheme.colors.danger
                } else {
                    ThreadTheme.colors.inkMuted
                },
            ),
            modifier = Modifier.testTag("settings-network-engine-health"),
        )
    }
}

internal fun engineHealthLine(health: DohHealthSnapshot?): String {
    val last = health?.last ?: return "尚未通过 DoH 解析；下一次请求会使用所选服务。"
    return if (last.success) {
        "${last.providerName} · ${last.hostname} · ${last.latencyMillis} ms"
    } else {
        "${last.providerName} 解析失败（${last.error ?: "未知错误"}），已回退系统解析"
    }
}

@Composable
private fun SettingsImageCdnSection(
    network: NetworkState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    SettingsControlBlock(
        title = "图片 CDN 加速",
        summary = "开启后图片地址经所选 CDN 重写（Cloudflare Image Resizing 格式）；关闭时保持原地址。",
    ) {
        ThreadSegmented(
            items = listOf(ThreadTabItem("off", "关闭"), ThreadTabItem("on", "开启")),
            selectedId = if (network.settings.imageCdnEnabled) "on" else "off",
            onSelect = { id ->
                onEvent(SettingsEvent.ImageCdnToggled(id == "on"))
            },
            modifier = Modifier.testTag("settings-image-cdn"),
        )
    }
    if (network.settings.imageCdnEnabled) {
        NetworkCommitField(
            title = "CDN 基础地址",
            summary = "可选。留空表示不重写图片地址；非空时必须是 https 的绝对地址。保存后立即用于图片加载。",
            value = network.cdnBaseDraft,
            placeholder = "https://cdn.example.com",
            error = network.cdnBaseError,
            dirty = network.cdnBaseDirty,
            canSave = network.canSaveCdnBase,
            saveLabel = "保存地址",
            onValueChange = { onEvent(SettingsEvent.ImageCdnBaseChanged(it)) },
            onCommit = { onEvent(SettingsEvent.ImageCdnBaseCommitted) },
            enabled = enabled,
            testTag = "settings-image-cdn-base",
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsNetworkTuningPanel(
    network: NetworkState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = network.settings
    fun timeoutLabel(millis: Long): String =
        if (millis == 0L) "跟随全局" else "${millis / 1_000}s"
    fun windowLabel(requests: Int): String =
        if (requests == 0) "关闭" else "$requests 次"
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsLabel(
            title = "请求预算",
            summary = "连接/整体请求超时与每主机并发上限；保存后下一次请求即生效，无需重启。",
            enabled = enabled,
        )
        SettingsOptionRow(
            title = "连接超时",
            summary = "建立 TCP + TLS 的时间上限",
            options = CONNECT_TIMEOUT_OPTIONS_MS,
            selected = settings.timeoutConnectMillis,
            label = ::timeoutLabel,
            onSelect = { onEvent(SettingsEvent.ConnectTimeoutSelected(it)) },
            enabled = enabled,
            testTag = "settings-timeout-connect",
        )
        SettingsOptionRow(
            title = "请求超时",
            summary = "单次请求（含响应体读取）的整体上限；流式上传不设整体上限",
            options = REQUEST_TIMEOUT_OPTIONS_MS,
            selected = settings.timeoutRequestMillis,
            label = ::timeoutLabel,
            onSelect = { onEvent(SettingsEvent.RequestTimeoutSelected(it)) },
            enabled = enabled,
            testTag = "settings-timeout-request",
        )
        SOURCE_TIMEOUT_IDS.forEach { (sourceId, name) ->
            SettingsOptionRow(
                title = "$name · 请求超时",
                summary = "给单个来源更长的预算；「跟随全局」使用上面的值",
                options = SOURCE_TIMEOUT_OPTIONS_MS,
                selected = settings.sourceTimeoutMillis[sourceId] ?: 0L,
                label = ::timeoutLabel,
                onSelect = { onEvent(SettingsEvent.SourceTimeoutSelected(sourceId, it)) },
                enabled = enabled,
                testTag = "settings-timeout-source-$sourceId",
            )
        }
        SettingsOptionRow(
            title = "每主机并发",
            summary = "同时发往同一主机的请求数上限，超出排队而不是失败",
            options = RATE_CONCURRENCY_OPTIONS,
            selected = settings.rateConcurrency,
            label = { "$it" },
            onSelect = { onEvent(SettingsEvent.RateConcurrencySelected(it)) },
            enabled = enabled,
            testTag = "settings-rate-concurrency",
        )
        SettingsOptionRow(
            title = "每 10 秒请求数",
            summary = "同一主机的滚动窗口；「关闭」只保留并发上限",
            options = RATE_WINDOW_OPTIONS,
            selected = settings.rateWindowRequests,
            label = ::windowLabel,
            onSelect = { onEvent(SettingsEvent.RateWindowSelected(it)) },
            enabled = enabled,
            testTag = "settings-rate-window",
        )
    }
}

/**
 * Label + text field + explicit commit. Nothing is written until the button or the
 * IME action fires, so a half-typed URL never reaches the repository.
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
    ) {
        SettingsLabel(title = title, summary = summary, enabled = enabled)
        ThreadField(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            errorMessage = error,
            helper = if (!dirty) "回车或点击「$saveLabel」写入" else "有未保存的修改",
            enabled = enabled,
            onSearch = onCommit,
            modifier = Modifier.testTag("$testTag-field"),
        )
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            if (dirty) SettingsNote("尚未保存")
            ThreadButton(
                text = saveLabel,
                onClick = onCommit,
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = enabled && canSave,
                modifier = Modifier.testTag("$testTag-save"),
            )
        }
    }
}
