package ai.saniou.thread.feature.settings

import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/** Seconds label shared by the three timeout choosers. */
private fun timeoutLabel(millis: Long): String =
    if (millis == 0L) "跟随全局" else "${millis / 1_000}s"

private fun windowLabel(requests: Int): String =
    if (requests == 0) "关闭" else "$requests 次"

/**
 * Settings → 网络 → 请求预算.
 *
 * These are the values the transport plugin reads on every request (`SettingsNetworkPolicyStore`
 * → `NetworkPolicy.timeouts` / `.rateLimit`), so a change applies to the next request. The
 * per-source rows exist because the clients carry distinct source ids; the section says which
 * sources have one instead of implying every row can be tuned.
 */
@Composable
internal fun SettingsNetworkTuningSection(
    network: NetworkState,
    enabled: Boolean,
    onEvent: (SettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = network.settings
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsLabel(
            title = "请求预算",
            summary = "连接/整体请求超时与每主机并发上限；保存后下一次请求即生效，无需重启。",
            enabled = enabled,
        )
        SettingsChoiceRow(
            title = "连接超时",
            summary = "建立 TCP + TLS 的时间上限",
            options = CONNECT_TIMEOUT_OPTIONS_MS,
            selected = settings.timeoutConnectMillis,
            label = ::timeoutLabel,
            onSelect = { onEvent(SettingsEvent.ConnectTimeoutSelected(it)) },
            enabled = enabled,
            testTag = "settings-timeout-connect",
        )
        SettingsChoiceRow(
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
            SettingsChoiceRow(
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
        SettingsChoiceRow(
            title = "每主机并发",
            summary = "同时发往同一主机的请求数上限，超出排队而不是失败",
            options = RATE_CONCURRENCY_OPTIONS,
            selected = settings.rateConcurrency,
            label = { "$it" },
            onSelect = { onEvent(SettingsEvent.RateConcurrencySelected(it)) },
            enabled = enabled,
            testTag = "settings-rate-concurrency",
        )
        SettingsChoiceRow(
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
