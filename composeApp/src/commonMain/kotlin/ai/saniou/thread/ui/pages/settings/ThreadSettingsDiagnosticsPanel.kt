package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadHairline
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.operations.SourceHealth
import ai.saniou.thread.domain.model.operations.SourceOperationalState
import ai.saniou.thread.feature.settings.DiagnosticsEvent
import ai.saniou.thread.feature.settings.NetworkDiagnostics
import ai.saniou.thread.feature.settings.SettingsEvent
import ai.saniou.thread.feature.settings.SourceSetting
import ai.saniou.thread.network.networkEngineCapabilities
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow

private const val LOG_PREVIEW_LINES = 6
private const val CACHE_PREVIEW_ENTRIES = 4

/** 网络诊断: the transport request log, the live DoH cache and per-source health. */
@Composable
internal fun SettingsNetworkDiagnosticsPanel(
    diagnostics: NetworkDiagnostics,
    sources: List<SourceSetting>,
    canCopy: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsNote(
            buildString {
                append("传输 ")
                append(networkEngineCapabilities.engineName)
                append(" · 请求日志 ")
                append(diagnostics.log.size)
                append(" 条 · DNS 缓存 ")
                append(diagnostics.cache.size)
                append(" 条")
            },
            modifier = Modifier.testTag("settings-diagnostics-summary"),
        )
        diagnostics.notice?.let { message ->
            SettingsNote(message, modifier = Modifier.testTag("settings-diagnostics-notice"))
        }

        TransportRows(sources = sources)

        ThreadHairline()
        LogBlock(diagnostics = diagnostics, canCopy = canCopy, onEvent = onEvent)

        ThreadHairline()
        CacheBlock(diagnostics = diagnostics, onEvent = onEvent)

        if (diagnostics.operations.sources.isNotEmpty()) {
            ThreadHairline()
            SettingsLabel("来源健康")
            diagnostics.operations.sources.forEachIndexed { index, health ->
                if (index > 0) ThreadHairline()
                SourceHealthRow(
                    health = health,
                    busy = diagnostics.busySourceId == health.id,
                    onEvent = onEvent,
                )
            }
        }
    }
}

@Composable
private fun TransportRows(sources: List<SourceSetting>) {
    val capabilities = networkEngineCapabilities
    val meta = buildString {
        append(capabilities.engineName)
        if (capabilities.dohDns) append(" · DoH")
        if (capabilities.proxy) append(" · 代理")
    }
    Column(modifier = Modifier.fillMaxWidth().testTag("settings-diagnostics-transport")) {
        SettingsLabel("传输")
        val rows = sources.map { it.id to it.name } + ("reader" to "RSS 阅读")
        rows.forEach { (id, name) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = ThreadTheme.spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
            ) {
                BasicText(
                    text = "$name · $id",
                    style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkSecondary),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = meta,
                    style = ThreadTheme.typography.meta.copy(color = ThreadTheme.colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LogBlock(
    diagnostics: NetworkDiagnostics,
    canCopy: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().testTag("settings-diagnostics-log")) {
        SettingsActionRow(
            title = "请求记录",
            summary = "最近 ${diagnostics.log.size} 条（上限 200，已去除查询参数与凭据）；每行含方法、主机、路径、状态与耗时。",
        ) {
            ThreadButton(
                text = "复制",
                onClick = { onEvent(DiagnosticsEvent.CopyNetworkLogRequested) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = canCopy && diagnostics.log.isNotEmpty(),
                modifier = Modifier.testTag("settings-diagnostics-log-copy"),
            )
            ThreadButton(
                text = "清空",
                onClick = { onEvent(DiagnosticsEvent.ClearNetworkLogRequested) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = diagnostics.log.isNotEmpty(),
                modifier = Modifier.testTag("settings-diagnostics-log-clear"),
            )
        }
        diagnostics.log.take(LOG_PREVIEW_LINES).forEach { entry ->
            SettingsNote(
                entry.toLine(),
                error = !entry.succeeded,
                modifier = Modifier.testTag("settings-diagnostics-log-entry-${entry.atEpochMillis}"),
            )
        }
        if (diagnostics.log.isEmpty()) {
            SettingsNote("还没有请求记录；打开任意页面后这里会显示真实请求。")
        }
    }
}

@Composable
private fun CacheBlock(
    diagnostics: NetworkDiagnostics,
    onEvent: (SettingsEvent) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().testTag("settings-diagnostics-dns")) {
        SettingsActionRow(
            title = "DNS 缓存",
            summary = "引擎正在使用的 DoH 缓存；清空后下一次连接重新解析。",
        ) {
            ThreadButton(
                text = "刷新",
                onClick = { onEvent(DiagnosticsEvent.DohCacheRequested) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = !diagnostics.cacheLoading,
                loading = diagnostics.cacheLoading,
                modifier = Modifier.testTag("settings-diagnostics-dns-refresh"),
            )
            ThreadButton(
                text = "清空",
                onClick = { onEvent(DiagnosticsEvent.ClearDohCacheRequested) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = !diagnostics.cacheLoading,
                modifier = Modifier.testTag("settings-diagnostics-dns-clear"),
            )
        }
        diagnostics.cache.take(CACHE_PREVIEW_ENTRIES).forEach { entry ->
            SettingsNote(
                "${entry.hostname} ${entry.recordType} · " +
                    "${entry.addresses.joinToString(", ")} · ${entry.remainingTtlMillis / 1_000}s",
            )
        }
        if (diagnostics.cache.isEmpty()) {
            SettingsNote("缓存为空（未开启 DoH，或尚无命中）。")
        }
    }
}

@Composable
private fun SourceHealthRow(
    health: SourceHealth,
    busy: Boolean,
    onEvent: (SettingsEvent) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = ThreadTheme.spacing.s8)
            .testTag("settings-diagnostics-source-${health.id}"),
        verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s2),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            BasicText(
                text = health.name,
                style = ThreadTheme.typography.bodyStrong.copy(color = ThreadTheme.colors.ink),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ThreadChip(
                label = stateLabel(health.state),
                variant = ThreadChipVariant.Tag,
            )
        }
        val detail = buildString {
            append("缓存 ${health.primaryItemCount}")
            health.consecutiveFailureCount.takeIf { it > 0 }?.let {
                append(" · 连续失败 ").append(it)
            }
            health.message?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        }
        SettingsNote(detail)
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s8),
        ) {
            ThreadButton(
                text = "重试",
                onClick = { onEvent(DiagnosticsEvent.RetrySourceRequested(health)) },
                variant = ThreadButtonVariant.Secondary,
                size = ThreadButtonSize.Small,
                enabled = !busy,
                loading = busy,
                modifier = Modifier.testTag("settings-diagnostics-retry-${health.id}"),
            )
            ThreadButton(
                text = "清除诊断",
                onClick = { onEvent(DiagnosticsEvent.ClearSourceDiagnosticRequested(health)) },
                variant = ThreadButtonVariant.Ghost,
                size = ThreadButtonSize.Small,
                enabled = !busy,
                modifier = Modifier.testTag("settings-diagnostics-clear-${health.id}"),
            )
        }
    }
}

private fun stateLabel(state: SourceOperationalState): String = when (state) {
    SourceOperationalState.READY -> "正常"
    SourceOperationalState.DISABLED -> "已停用"
    SourceOperationalState.REFRESHING -> "刷新中"
    SourceOperationalState.OFFLINE -> "离线"
    SourceOperationalState.AUTHENTICATION_REQUIRED -> "需要登录"
    SourceOperationalState.RATE_LIMITED -> "被限流"
    SourceOperationalState.DEGRADED -> "降级"
}
