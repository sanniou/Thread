package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal const val LIVE_NEW_REPLIES_TAG = "thread-live-new-replies"
internal const val LIVE_NOTICE_TAG = "thread-live-notice"
internal const val READ_PROGRESS_PILL_TAG = "thread-read-progress"

/**
 * The live-channel strip above the composer.
 *
 * Two independent facts, never merged: a 429 or a failed poll shows nothing (no fake "live"),
 * while a real `created` event shows the count the channel reported and an explicit jump. The
 * typing roster is text only, so it cannot be mistaken for a control.
 */
@Composable
internal fun ThreadLiveStrip(
    live: ThreadLiveState,
    typingLabel: String?,
    onJumpToNewest: () -> Unit,
    onRefresh: () -> Unit,
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    if (live.newReplies <= 0 && live.notice == null && typingLabel == null) return
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        if (live.newReplies > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s5)
                    .testTag(LIVE_NEW_REPLIES_TAG),
                horizontalArrangement = Arrangement.Center,
            ) {
                ThreadButton(
                    onClick = onJumpToNewest,
                    text = "${live.newReplies} 条新回复 · 跳到最新",
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
        live.notice?.let { notice ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.s5)
                    .testTag(LIVE_NOTICE_TAG),
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = notice,
                    style = typography.micro,
                    color = colors.inkSecondary,
                    modifier = Modifier.weight(1f),
                )
                ThreadButton(
                    onClick = onRefresh,
                    text = "刷新",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
                ThreadButton(
                    onClick = onDismissNotice,
                    text = "忽略",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }
        }
        if (typingLabel != null) {
            Text(
                text = typingLabel,
                style = typography.micro,
                color = colors.inkMuted,
                modifier = Modifier.padding(horizontal = spacing.s5),
            )
        }
    }
}

/**
 * Explicit "later replies are not loaded" affordance.
 *
 * The count is the server's declared highest floor minus the newest floor in memory, so it is
 * a real gap, not a guess. Tapping jumps through the normal floor path, which is the same read
 * the footer's later-window button performs.
 */
@Composable
internal fun ThreadGapPill(
    count: Long,
    onJump: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (count <= 0) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ThreadTheme.spacing.s5),
        horizontalArrangement = Arrangement.Center,
    ) {
        ThreadButton(
            onClick = onJump,
            text = "还有 $count 楼未加载 · 跳到最新",
            variant = ThreadButtonVariant.Secondary,
            size = ThreadButtonSize.Compact,
        )
    }
}

/**
 * Persistent reading-progress pill.
 *
 * The numbers come from the reader's own position and the server's declared floor total; when
 * the source declares no total (`totalFloors == null`) the pill only names the current floor
 * instead of inventing a percentage.
 */
@Composable
internal fun ThreadProgressPill(
    state: ThreadState,
    currentFloor: Long?,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    // A source whose replies are `No.<id>` has no floor to divide: printing
    // `65471724/991 楼 · 100%` was a real regression when NMB floors became ids. Those
    // sources page, so the honest progress is the page they are on.
    val label = if (state.identity == ai.saniou.thread.feature.dialect.PostIdentity.ThreadNo) {
        val page = state.pageIndex ?: return
        val pages = state.totalPages
        if (pages != null && pages > 0) {
            val percent = ((page.toFloat() / pages.toFloat()) * 100f).toInt().coerceIn(0, 100)
            "第 $page/$pages 页 · $percent%"
        } else {
            "第 $page 页"
        }
    } else {
        val total = state.totalFloors
        val floor = currentFloor ?: return
        if (total != null && total > 0) {
            val percent = ((floor.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
            "$floor/$total 楼 · $percent%"
        } else {
            "第 $floor 楼"
        }
    }
    Box(
        modifier = modifier
            .widthIn(max = 200.dp)
            .background(colors.surfaceOverlay, RoundedCornerShape(999.dp))
            .testTag(READ_PROGRESS_PILL_TAG),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.s3, vertical = spacing.s1),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            ThreadButton(
                onClick = onOpen,
                text = label,
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

/**
 * Timeline sheet behind the pill: a few real stops (percent of the declared floor total) plus
 * the current position. Nothing is generated from a guessed page size.
 */
@Composable
internal fun ThreadProgressSheet(
    state: ThreadState,
    currentFloor: Long?,
    onJump: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val total = state.totalFloors
    val stops = buildList {
        add(1L)
        if (total != null && total > 2) {
            listOf(10, 25, 50, 75, 90).forEach { percent ->
                val floor = (total * percent / 100).coerceIn(2, total)
                if (floor !in this) add(floor)
            }
            if (total !in this) add(total)
        }
    }
    ai.saniou.coreui.components.patterns.ThreadSheetScaffold(
        title = "阅读进度",
        subtitle = currentFloor?.let { "当前第 $it 楼" },
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s3),
            verticalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            if (stops.size <= 1) {
                Text(
                    text = "该来源没有声明楼层总数。",
                    style = typography.meta,
                    color = colors.inkSecondary,
                )
            } else {
                stops.forEach { floor ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                    ) {
                        ThreadButton(
                            onClick = { onJump(floor) },
                            text = "第 $floor 楼",
                            variant = if (floor == currentFloor) {
                                ThreadButtonVariant.Secondary
                            } else {
                                ThreadButtonVariant.Quiet
                            },
                            size = ThreadButtonSize.Compact,
                            enabled = floor != currentFloor,
                        )
                        if (floor == currentFloor) {
                            Text("当前", style = typography.micro, color = colors.accent)
                        }
                    }
                }
            }
        }
    }
}

/** Small spinner used by the reading host while a tool loads. */
@Composable
internal fun ReadingToolSpinner() {
    ThreadSpinner(size = 16.dp)
}
