package ai.saniou.thread.feature.crash

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

internal const val CRASH_FALLBACK_TAG = "thread-crash-fallback"
internal const val CRASH_FALLBACK_RETRY_TAG = "thread-crash-fallback-retry"

/**
 * The crash fallback.
 *
 * It replaces the whole surface, says what failed in the exact words the exception
 * carried, and offers one real action: 重试, which clears the report so the caller
 * composes its content again. There is no "send report" button because nothing
 * uploads a report — that would be a control that does nothing.
 */
@Composable
fun CrashFallback(
    report: CrashReport?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ThreadTheme.colors.canvas)
            .testTag(CRASH_FALLBACK_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ThreadTheme.spacing.s4),
            modifier = Modifier.padding(ThreadTheme.spacing.s8),
        ) {
            ThreadEmptyState(
                reason = ThreadEmptyReason.Error,
                title = "这个界面出错了",
                body = "Thread 捕获到一次渲染错误，界面已停止绘制以免继续出错。",
            )
            // A report only exists when a throwable was really handed over; the
            // fallback never invents one, so it renders nothing extra when absent.
            report?.let { crash ->
                Text(
                    text = crash.summary,
                    style = ThreadTheme.typography.code,
                    color = ThreadTheme.colors.inkMuted,
                )
                crash.detail?.let { detail ->
                    Text(
                        text = detail,
                        style = ThreadTheme.typography.meta,
                        color = ThreadTheme.colors.inkMuted,
                    )
                }
            }
            ThreadButton(
                onClick = onRetry,
                text = "重试",
                variant = ThreadButtonVariant.Primary,
                size = ThreadButtonSize.Regular,
                modifier = Modifier.testTag(CRASH_FALLBACK_RETRY_TAG),
            )
        }
    }
}
