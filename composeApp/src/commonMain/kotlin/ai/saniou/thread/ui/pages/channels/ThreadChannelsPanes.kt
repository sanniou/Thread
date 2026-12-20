package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.ui.shell.ThreadPaneCount
import ai.saniou.thread.ui.shell.ThreadShellClass
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
 *
 * The drag is *live*: the columns follow the pointer while the gesture runs, and only the
 * final width is persisted on release. Before this, the divider kept a local number that
 * nothing read until the host round-tripped a saved preference — the pointer moved and the
 * pane stood still.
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
    // Live geometry: starts from the persisted widths and follows the divider while dragging.
    // Re-seeded when the host supplies a new persisted pair (remember key).
    var liveChannel by remember(widths.channelList) { mutableStateOf(widths.channelList) }
    var liveTopic by remember(widths.topicList) { mutableStateOf(widths.topicList) }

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
            val leftWidth = if (showingDirectory) liveChannel else liveTopic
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
                onDrag = { next ->
                    if (showingDirectory) liveChannel = next else liveTopic = next
                },
                onDragEnd = { final ->
                    onWidthsChange(
                        if (showingDirectory) {
                            widths.copy(channelList = final)
                        } else {
                            widths.copy(topicList = final)
                        },
                    )
                },
                description = if (showingDirectory) "调整板块列表宽度" else "调整主题列表宽度",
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
                    .width(liveChannel)
                    .fillMaxHeight(),
            )
            ThreadResizableDivider(
                current = liveChannel,
                min = MinChannelListWidth,
                max = MaxChannelListWidth,
                onDrag = { next -> liveChannel = next },
                onDragEnd = { final -> onWidthsChange(widths.copy(channelList = final)) },
                description = "调整板块列表宽度",
                testTag = ThreadChannelsTestTags.ChannelDivider,
            )
            topics(
                Modifier
                    .width(liveTopic)
                    .fillMaxHeight(),
                null,
            )
            ThreadResizableDivider(
                current = liveTopic,
                min = MinTopicListWidth,
                max = MaxTopicListWidth,
                onDrag = { next -> liveTopic = next },
                onDragEnd = { final -> onWidthsChange(widths.copy(topicList = final)) },
                description = "调整主题列表宽度",
                testTag = ThreadChannelsTestTags.TopicDivider,
            )
            reader(Modifier.weight(1f).fillMaxHeight(), null)
        }
    }
}

/**
 * 8dp drag strip around the 1dp hairline. The drag updates the layout's live width on every
 * pointer sample (so the pane follows the pointer), while the caller is told once on release
 * so a persisted width is not written on every frame.
 */
@Composable
private fun ThreadResizableDivider(
    current: Dp,
    min: Dp,
    max: Dp,
    onDrag: (Dp) -> Unit,
    onDragEnd: (Dp) -> Unit,
    description: String,
    testTag: String,
) {
    // Re-seed when the persisted width changes; while dragging `current` is the live width
    // the layout just accepted, so this key does not change mid-gesture.
    var dragged by remember(current) { mutableStateOf(current) }
    val density = LocalDensity.current
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val colors = ThreadTheme.colors
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(ThreadLayout.paneDividerHit)
            .testTag(testTag)
            .hoverable(interactionSource = interaction)
            .semantics { contentDescription = description }
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    val next = (dragged + (delta / density.density).dp).coerceIn(min, max)
                    dragged = next
                    onDrag(next)
                },
                onDragStopped = { onDragEnd(dragged) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(if (hovered) 2.dp else 1.dp)
                .background(if (hovered) colors.accent else colors.hairline),
        )
    }
}
