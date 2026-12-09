package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.ui.shell.ThreadPaneCount
import ai.saniou.thread.ui.shell.ThreadShellClass
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val MinChannelListWidth = 200.dp
private val MaxChannelListWidth = 360.dp
private val MinTopicListWidth = 240.dp
private val MaxTopicListWidth = 520.dp

/**
 * Pane layout of the Channels workspace.
 *
 * `One` keeps the compact drill-down. `Two` keeps the pre-1024 stage swap (list *or* topic
 * list beside the reader). `Three` — every width from 1024dp up — paints the channel list,
 * the topic list and the reader at the same time. Dividers between the left columns are
 * draggable and report the new width once the gesture ends, so the host can persist it.
 */
@Composable
internal fun ThreadChannelsPaneLayout(
    shellClass: ThreadShellClass,
    stage: ThreadChannelsStage,
    channelList: @Composable (Modifier) -> Unit,
    topics: @Composable (Modifier, (() -> Unit)?) -> Unit,
    reader: @Composable (Modifier, (() -> Unit)?) -> Unit,
    widths: ThreadChannelsPaneWidths,
    onWidthsChange: (ThreadChannelsPaneWidths) -> Unit,
    onBackToDirectory: () -> Unit,
    onBackToTopics: () -> Unit,
) {
    when (shellClass.panes) {
        ThreadPaneCount.One -> when (stage) {
            ThreadChannelsStage.Directory -> channelList(Modifier.fillMaxSize())
            ThreadChannelsStage.Topics -> topics(Modifier.fillMaxSize(), onBackToDirectory)
            ThreadChannelsStage.Reader -> reader(Modifier.fillMaxSize(), onBackToTopics)
        }

        ThreadPaneCount.Two -> Row(modifier = Modifier.fillMaxSize()) {
            // The left column is the catalog or the board's topics; each keeps its own
            // persisted width so the divider writes the column the reader actually sees.
            val showingDirectory = stage == ThreadChannelsStage.Directory
            val leftWidth = if (showingDirectory) widths.channelList else widths.topicList
            val leftModifier = Modifier
                .width(leftWidth)
                .fillMaxHeight()
            if (showingDirectory) {
                channelList(leftModifier)
            } else {
                topics(leftModifier, onBackToDirectory)
            }
            ThreadResizableDivider(
                current = leftWidth,
                min = if (showingDirectory) MinChannelListWidth else MinTopicListWidth,
                max = if (showingDirectory) MaxChannelListWidth else MaxTopicListWidth,
                onWidthChange = { next ->
                    onWidthsChange(
                        if (showingDirectory) {
                            widths.copy(channelList = next)
                        } else {
                            widths.copy(topicList = next)
                        },
                    )
                },
                testTag = if (showingDirectory) {
                    ThreadChannelsTestTags.ChannelDivider
                } else {
                    ThreadChannelsTestTags.TopicDivider
                },
            )
            reader(Modifier.weight(1f).fillMaxHeight(), null)
        }

        ThreadPaneCount.Three -> Row(modifier = Modifier.fillMaxSize()) {
            channelList(
                Modifier
                    .width(widths.channelList)
                    .fillMaxHeight(),
            )
            ThreadResizableDivider(
                current = widths.channelList,
                min = MinChannelListWidth,
                max = MaxChannelListWidth,
                onWidthChange = { onWidthsChange(widths.copy(channelList = it)) },
                testTag = ThreadChannelsTestTags.ChannelDivider,
            )
            topics(
                Modifier
                    .width(widths.topicList)
                    .fillMaxHeight(),
                null,
            )
            ThreadResizableDivider(
                current = widths.topicList,
                min = MinTopicListWidth,
                max = MaxTopicListWidth,
                onWidthChange = { onWidthsChange(widths.copy(topicList = it)) },
                testTag = ThreadChannelsTestTags.TopicDivider,
            )
            reader(Modifier.weight(1f).fillMaxHeight(), null)
        }
    }
}

/**
 * 8dp drag strip around the 1dp hairline. The drag only updates local state; the caller is
 * told once on release, so a persisted width is not written on every pointer sample.
 */
@Composable
private fun ThreadResizableDivider(
    current: Dp,
    min: Dp,
    max: Dp,
    onWidthChange: (Dp) -> Unit,
    testTag: String,
) {
    var dragged by remember(current) { mutableStateOf(current) }
    val density = LocalDensity.current
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(ThreadLayout.paneDividerHit)
            .testTag(testTag)
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    dragged = (dragged + (delta / density.density).dp).coerceIn(min, max)
                },
                onDragStopped = { onWidthChange(dragged) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(ThreadTheme.colors.hairline),
        )
    }
}
