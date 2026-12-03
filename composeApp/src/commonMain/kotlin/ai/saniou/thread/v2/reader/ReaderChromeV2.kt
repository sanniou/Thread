package ai.saniou.thread.v2.reader

import ai.saniou.coreui.v2.patterns.ThreadPopoverEntryV2
import ai.saniou.coreui.v2.patterns.ThreadPopoverMenu
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadDividerOrientation
import ai.saniou.coreui.v2.primitives.ThreadIconButton
import ai.saniou.coreui.v2.primitives.ThreadIconButtonSizeV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Below this pane width the source column turns into a chip selector. */
private val ReaderTwoPaneMinWidth = 600.dp
private val ReaderSourceColumnMin = 260.dp
private val ReaderSourceColumnMax = 320.dp

/** Page chrome: title/refresh header, transient banner and the two/one-pane body. */
@Composable
internal fun ReaderHeaderV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val window = ThreadThemeV2.window
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = window.panes.headerHeight)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        if (onBack != null) {
            ThreadIconButton(
                contentDescription = "返回",
                onClick = onBack,
                size = ThreadIconButtonSizeV2.Compact,
            ) {
                Text("‹", style = typography.sectionTitle, color = colors.ink)
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(
                    text = "订阅",
                    style = if (window.usesLargePageTitle) {
                        typography.pageTitle
                    } else {
                        typography.sectionTitle
                    },
                    color = colors.ink,
                    maxLines = 1,
                )
                Text(
                    text = "(${state.totalCount})",
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            Text(
                text = state.activityLabel(),
                style = typography.micro,
                color = colors.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ThreadIconButton(
            contentDescription = "刷新全部订阅",
            onClick = { onEvent(ReaderEventV2.RefreshAll) },
            loading = state.refreshingAll,
            enabled = state.sources.isNotEmpty() && !state.refreshingAll,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Icon(Icons.Outlined.Refresh, contentDescription = null)
        }
        ThreadIconButton(
            contentDescription = "添加订阅源",
            onClick = { onEvent(ReaderEventV2.ShowAddSource) },
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null)
        }
        ThreadPopoverMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            items = listOf(
                ThreadPopoverEntryV2.Item(
                    label = "自动刷新设置",
                    onClick = {
                        menuOpen = false
                        onEvent(ReaderEventV2.ShowScheduler)
                    },
                ),
                ThreadPopoverEntryV2.Item(
                    label = "导入订阅",
                    onClick = {
                        menuOpen = false
                        onEvent(ReaderEventV2.ShowImport)
                    },
                ),
                ThreadPopoverEntryV2.Item(
                    label = "导出订阅",
                    onClick = {
                        menuOpen = false
                        onEvent(ReaderEventV2.ShowExport)
                    },
                ),
            ),
            anchor = {
                ThreadIconButton(
                    contentDescription = "更多订阅操作",
                    onClick = { menuOpen = true },
                    size = ThreadIconButtonSizeV2.Compact,
                ) {
                    Text("⋯", style = typography.label, color = colors.inkSecondary)
                }
            },
        )
    }
}

@Composable
internal fun ReaderBannerV2(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(if (isError) colors.warnSoft else colors.infoSoft)
            .padding(start = spacing.s5, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = message,
            style = typography.uiBody,
            color = if (isError) colors.warn else colors.info,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ThreadIconButton(
            contentDescription = "关闭提示",
            onClick = onDismiss,
            size = ThreadIconButtonSizeV2.Compact,
        ) {
            Text("×", style = typography.label, color = colors.inkMuted)
        }
    }
}

@Composable
internal fun ReaderBodyV2(
    state: ReaderStateV2,
    onEvent: (ReaderEventV2) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoPane = maxWidth >= ReaderTwoPaneMinWidth
        if (twoPane) {
            val sourceWidth = (maxWidth * 0.34f).coerceIn(
                ReaderSourceColumnMin,
                ReaderSourceColumnMax,
            )
            Row(Modifier.fillMaxSize()) {
                ReaderSourceColumnV2(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier
                        .width(sourceWidth)
                        .fillMaxHeight()
                        .testTag(READER_SOURCE_COLUMN_TAG),
                )
                ThreadDivider(orientation = ThreadDividerOrientation.Vertical)
                ReaderArticlePaneV2(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier.weight(1f),
                    showDesktopHeader = true,
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                ReaderPhoneSourceRowV2(state = state, onEvent = onEvent)
                ReaderPhoneFilterRowV2(state = state, onEvent = onEvent)
                ReaderArticlePaneV2(
                    state = state,
                    onEvent = onEvent,
                    modifier = Modifier.weight(1f),
                    showDesktopHeader = false,
                )
            }
        }
    }
}
