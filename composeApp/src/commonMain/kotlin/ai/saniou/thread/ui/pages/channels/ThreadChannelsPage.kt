package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadEmpty
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.v2.channels.ChannelDependenciesV2
import ai.saniou.thread.v2.channels.ChannelEventV2
import ai.saniou.thread.v2.channels.ChannelItemV2
import ai.saniou.thread.v2.channels.ChannelStoreV2
import ai.saniou.thread.v2.thread.ThreadDependenciesV2
import ai.saniou.thread.ui.shell.ThreadPaneCount
import ai.saniou.thread.ui.shell.ThreadShellClass
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Test tags of the Channels workspace, one per pane plus the composer dock. */
object ThreadChannelsTestTags {
    const val Page: String = "thread-channels-page"
    const val Directory: String = "thread-channels-directory"
    const val TopicList: String = "thread-channels-topics"
    const val Reader: String = "thread-channels-reader"
    const val ComposerDock: String = "thread-composer-dock"
    const val FloorRail: String = "thread-floor-rail"
    const val FloorCounter: String = "thread-floor-counter"
    const val ChannelBanner: String = "thread-channel-banner"
}

/**
 * The Stage 1 pilot: the three-pane forum workspace of contract §1/§7.
 *
 * Left is the real channel catalog, middle the selected channel's real topic page and
 * right the real thread reader. Everything is driven by the v2 stores
 * (`ChannelStoreV2` for catalog + topic paging, `ThreadStoreV2` for floors + composer),
 * so paging, retry and posting keep the behaviour the product already ships; only the
 * chrome is thread.
 *
 * The shell decides how many panes fit; this page only decides which of the three it
 * shows. Two panes are directory + (topics or reader); one pane is a drill-down.
 */
@Composable
fun ThreadChannelsPage(
    channelDependencies: ChannelDependenciesV2,
    threadDependencies: ThreadDependenciesV2,
    shellClass: ThreadShellClass,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val scope = rememberCoroutineScope()
    val store = remember(channelDependencies) {
        ChannelStoreV2(dependencies = channelDependencies, scope = scope)
    }
    LaunchedEffect(store) { store.start() }
    DisposableEffect(store) { onDispose { store.stop() } }
    val state by store.state.collectAsState()
    val selection = remember { ThreadChannelsSelection() }

    // A catalog refresh that drops the selected channel must not keep a dead selection.
    LaunchedEffect(state.groups) {
        selection.retainChannels(state.groups.flatMap { group -> group.channels }.allChannelIds())
    }

    val selectChannel: (String) -> Unit = { channelId ->
        selection.selectChannel(channelId)
        store.dispatch(ChannelEventV2.SelectChannel(channelId))
    }
    val selectTopic: (String) -> Unit = { topicId -> selection.selectTopic(topicId) }
    val selectedChannelId = selection.channelId ?: state.selectedChannelId
    val selectedChannel = selectedChannelId?.let { state.channel(it) }

    val directory: @Composable (Modifier) -> Unit = { paneModifier ->
        ThreadChannelDirectoryPane(
            state = state,
            onEvent = store::dispatch,
            selectedChannelId = selectedChannelId,
            onSelectChannel = selectChannel,
            modifier = paneModifier,
        )
    }
    val topics: @Composable (Modifier, (() -> Unit)?) -> Unit = { paneModifier, onBack ->
        ThreadTopicListPane(
            state = state,
            onEvent = store::dispatch,
            selectedTopicId = selection.topicId,
            onSelectTopic = selectTopic,
            modifier = paneModifier,
            onBack = onBack,
        )
    }
    val reader: @Composable (Modifier, (() -> Unit)?) -> Unit = { paneModifier, onBack ->
        ReaderSlot(
            state = state,
            selection = selection,
            threadDependencies = threadDependencies,
            channel = selectedChannel,
            modifier = paneModifier,
            onBack = onBack,
        )
    }

    Row(modifier = modifier.fillMaxSize().testTag(ThreadChannelsTestTags.Page)) {
        when (shellClass.panes) {
            ThreadPaneCount.Three -> {
                directory(Modifier.width(ThreadLayout.channelDirectoryWidth).fillMaxHeight())
                PaneDivider()
                topics(Modifier.width(ThreadLayout.topicListWidth).fillMaxHeight(), null)
                PaneDivider()
                reader(Modifier.weight(1f).fillMaxHeight(), null)
            }

            ThreadPaneCount.Two -> {
                directory(Modifier.width(ThreadLayout.channelDirectoryWidth).fillMaxHeight())
                PaneDivider()
                if (selection.topicId != null) {
                    reader(Modifier.weight(1f).fillMaxHeight(), { selection.closeTopic() })
                } else {
                    topics(Modifier.weight(1f).fillMaxHeight(), null)
                }
            }

            ThreadPaneCount.One -> when (selection.stage) {
                ThreadChannelsStage.Directory -> directory(Modifier.fillMaxSize())
                ThreadChannelsStage.Topics -> topics(Modifier.fillMaxSize()) {
                    selection.showDirectory()
                }

                ThreadChannelsStage.Reader -> reader(Modifier.fillMaxSize()) {
                    selection.closeTopic()
                }
            }
        }
    }
}

@Composable
private fun ReaderSlot(
    state: ai.saniou.thread.v2.channels.ChannelStateV2,
    selection: ThreadChannelsSelection,
    threadDependencies: ThreadDependenciesV2,
    channel: ChannelItemV2?,
    modifier: Modifier,
    onBack: (() -> Unit)?,
) {
    val source = state.selectedSource
    val topicId = selection.topicId
    if (topicId == null || source == null) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .testTag(ThreadChannelsTestTags.Reader),
        ) {
            ReaderToolbar(
                title = "阅读",
                subtitle = channel?.title,
                onBack = onBack,
                onRefresh = null,
            )
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ThreadEmpty(
                    title = "没有打开的主题",
                    message = "在主题列表里选一个主题，楼层会在这里打开。",
                )
            }
        }
        return
    }
    ThreadReaderHost(
        topicId = topicId,
        sourceId = source.id,
        sourceName = source.name,
        accent = source.accent,
        capabilities = source.capabilities,
        channelName = channel?.title.orEmpty(),
        dependencies = threadDependencies,
        modifier = modifier,
        onBack = onBack,
    )
}

/** 1dp hairline between continuous columns of the one workspace window. */
@Composable
private fun PaneDivider() {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(1.dp)
            .background(ThreadTheme.colors.hairline),
    )
}

private fun List<ChannelItemV2>.allChannelIds(): Set<String> =
    flatMapTo(HashSet()) { channel -> listOf(channel.id) + channel.children.allChannelIds() }
