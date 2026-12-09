package ai.saniou.thread.feature.miniapp

import ai.saniou.coreui.components.patterns.ThreadPaneHeader
import ai.saniou.coreui.components.patterns.ThreadSectionHeader
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadErrorState
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.primitives.ThreadTag
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

const val MiniAppRuntimePageTag: String = "thread-mini-app-runtime"

/**
 * 应用运行时容器。
 *
 * 这里**没有**假装一个沙箱：`discourse-mini-app` 的应用是被 `/mini-app-api/.../runtime`
 * 包在子 frame 里跑的，页面自己还依赖 `embed_mode=true` 与站点注入的 polyfill
 * （参考客户端 `lib/pages/mini_app/mini_app_page.dart` 的 `embedUrl`、
 * `lib/services/webview_settings.dart:264-300`）。桌面端 CEF 只能渲染顶层页面，
 * 无法把一个应用限制在子 frame 内，硬塞进顶层 WebView 会让它拿到整个宿主页面的
 * 权限 —— 那比不提供入口更糟。
 *
 * 所以：[MiniAppRuntimePhase.Embedded] 才渲染 [content]，其余情况都是
 * 说明 + "在浏览器中打开"，并写清是哪一种原因（本机不支持 / 应用不可用）。
 */
@Composable
fun MiniAppRuntimePage(
    state: MiniAppRuntimeState,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenInBrowser: () -> Unit = {},
    onOpenDiscussion: () -> Unit = {},
    onRetry: () -> Unit = {},
    content: @Composable () -> Unit = {},
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(MiniAppRuntimePageTag),
    ) {
        Column(Modifier.fillMaxSize()) {
            ThreadPaneHeader(
                title = state.title.ifBlank { "应用" },
                onBack = onBack,
                backContentDescription = "返回",
                showDivider = true,
                actions = {
                    ThreadButton(
                        onClick = onOpenInBrowser,
                        text = "在浏览器中打开",
                        variant = ThreadButtonVariant.Quiet,
                        size = ThreadButtonSize.Compact,
                        enabled = state.browserUrl != null,
                    )
                },
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state.phase) {
                    MiniAppRuntimePhase.Checking -> RuntimeChecking()

                    MiniAppRuntimePhase.Embedded -> content()

                    MiniAppRuntimePhase.ExternalOnly -> RuntimeNotice(
                        title = "本机无法内嵌运行应用",
                        body = state.reason
                            ?: "桌面端只能渲染顶层页面，无法把应用限制在沙箱子 frame 里。",
                        browserUrl = state.browserUrl,
                        onOpenInBrowser = onOpenInBrowser,
                    )

                    MiniAppRuntimePhase.Unavailable -> ThreadErrorState(
                        title = "应用不可用",
                        message = state.reason,
                        onRetry = onRetry,
                        modifier = Modifier.fillMaxWidth().padding(spacing.s5),
                    )
                }
            }
            if (state.discussionTopicId != null && state.phase != MiniAppRuntimePhase.Unavailable) {
                RuntimeDiscussionFooter(
                    appId = state.appId,
                    onOpenDiscussion = onOpenDiscussion,
                )
            }
        }
    }
}

@Composable
private fun RuntimeChecking() {
    Column(
        modifier = Modifier.fillMaxSize().padding(ThreadTheme.spacing.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ThreadSpinner(size = 22.dp)
        Spacer(Modifier.height(ThreadTheme.spacing.s3))
        Text(
            text = "正在准备运行环境…",
            style = ThreadTheme.typography.meta,
            color = ThreadTheme.colors.inkMuted,
        )
    }
}

@Composable
private fun RuntimeNotice(
    title: String,
    body: String,
    browserUrl: String?,
    onOpenInBrowser: () -> Unit,
) {
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier.fillMaxSize().padding(spacing.s6),
        verticalArrangement = Arrangement.spacedBy(spacing.s3),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = title,
            body = body,
            modifier = Modifier.fillMaxWidth(),
        )
        if (browserUrl != null) {
            ThreadButton(
                onClick = onOpenInBrowser,
                text = "在浏览器中打开",
                size = ThreadButtonSize.Compact,
            )
            Text(
                text = browserUrl,
                style = ThreadTheme.typography.meta,
                color = ThreadTheme.colors.inkMuted,
            )
        }
    }
}

@Composable
private fun RuntimeDiscussionFooter(appId: String, onOpenDiscussion: () -> Unit) {
    val spacing = ThreadTheme.spacing
    Column(Modifier.fillMaxWidth().padding(spacing.s4)) {
        ThreadSectionHeader(title = "关于这个应用")
        Spacer(Modifier.height(spacing.s2))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            verticalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadTag(text = "应用 $appId")
            ThreadButton(
                onClick = onOpenDiscussion,
                text = "打开讨论主题",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}
