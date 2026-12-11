package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.patterns.ThreadSheetScaffold
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.theme.ThreadTheme
import ai.saniou.thread.feature.dialect.PostIdentity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Mounts the reading tools around the stream.
 *
 * The host owns three things a row cannot know: where the TOC panel fits (the reference's
 * 1336 px breakpoint), which overlay is open, and the one composition-local that lets a post
 * reach the revision sheet or the nested sheet without threading lambdas through every row.
 */
@Composable
internal fun ThreadReadingHost(
    state: ThreadState,
    reading: ThreadReadingState,
    store: ThreadReadingStore?,
    listState: LazyListState,
    headerItems: Int,
    currentFloor: Long?,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** Reading-scoped body size; the page owns the control, the row only reads it. */
    bodyScale: ThreadReadingTypeScale = ThreadReadingTypeScale(),
    content: @Composable () -> Unit,
) {
    val actions = remember(
        reading.immersive,
        reading.tocFocus,
        state.header?.topicId,
        state.header?.sourceId,
        state.identity,
        store,
        bodyScale,
    ) {
        ThreadReadingActions(
            immersive = reading.immersive,
            quoteRefJump = { ref ->
                val readingStore = store
                when {
                    // The reference endpoint resolves NMB's post id to a real row. NMB has
                    // no floor, so the page validator must never see this id.
                    readingStore != null && readingStore.dependencies.resolvesReferences(
                        state.header?.sourceId.orEmpty(),
                    ) -> readingStore.openQuoteReference(ref)

                    state.identity == PostIdentity.ThreadNo ->
                        onEvent(ShowNotice("引用不可用：该来源没有引用接口"))

                    else -> onEvent(ThreadEvent.JumpToFloor(ref.toString()))
                }
            },
            openNestedSheet = { post -> store?.openNestedSheet(post) },
            nestedSheetAvailable = store != null,
            openRevisions = { post -> store?.openRevisions(post) },
            headingFocus = reading.tocFocus,
            bodyScale = bodyScale,
        )
    }
    CompositionLocalProvider(LocalThreadReading provides actions) {
        Box(modifier.fillMaxSize()) {
            content()
            if (store != null) {
                ReadingChrome(
                    state = state,
                    reading = reading,
                    store = store,
                    currentFloor = currentFloor,
                )
            }
            if (reading.immersive) {
                ImmersiveBanner(onExit = { store?.toggleImmersive() })
            }
        }
    }
    // A TOC tap scrolls to the first post and leaves the heading marked for a moment. The
    // marker is cleared here, not by the body, so a recomposition cannot make it stick.
    val focus = reading.tocFocus
    LaunchedEffect(focus?.nonce) {
        if (focus == null || store == null) return@LaunchedEffect
        val index = state.posts.indexOfFirst { it.kind == PostKind.Original }
        if (index >= 0) listState.animateScrollToItem(index + headerItems)
        delay(TOC_HIGHLIGHT_MS)
        store.clearHeadingFocus()
    }
    if (store == null) return
    if (reading.summary.open) {
        ThreadSummarySheet(
            state = reading.summary,
            onDismiss = store::dismissSummary,
            onRegenerate = store::regenerateSummary,
        )
    }
    if (reading.revisions.open) {
        ThreadRevisionSheet(
            state = reading.revisions,
            onDismiss = store::dismissRevisions,
            onSelect = store::showRevision,
        )
    }
    reading.nestedSheet?.let { sheet ->
        val sheetPost = state.post(sheet.postId)
        // 查看原帖: the floor's own permalink when the source delivered one, otherwise the
        // topic link the sheet's subtitle belongs to. Blank links keep the entry absent.
        val externalUrl = sheetPost?.link?.takeIf { it.isNotBlank() }
            ?: state.header?.link?.takeIf { it.isNotBlank() }
        ThreadNestedSheet(
            post = sheetPost,
            sheet = sheet,
            replies = state.nestedPage(sheet.postId)?.replies
                ?: state.post(sheet.postId)?.nestedReplies.orEmpty(),
            loading = state.nestedLoading(sheet.postId),
            error = state.nestedError(sheet.postId),
            canCompose = state.canCompose,
            onDismiss = store::dismissNestedSheet,
            onReplyTo = { reply -> store.replyToNested(sheet.postId, reply) },
            onClearTarget = { store.clearNestedTarget(sheet.postId) },
            onLoadMore = store::retryNestedPage,
            onDraftChanged = store::nestedDraftChanged,
            onSend = store::sendNestedReply,
            onOpenExternal = externalUrl?.let { url -> { onEvent(OpenExternalUrl(url)) } },
        )
    }
}

@Composable
private fun ReadingChrome(
    state: ThreadState,
    reading: ThreadReadingState,
    store: ThreadReadingStore,
    currentFloor: Long?,
) {
    val spacing = ThreadTheme.spacing
    var tocOpen by remember(state.header?.topicId) { mutableStateOf(false) }
    var tocSheetOpen by remember(state.header?.topicId) { mutableStateOf(false) }
    var progressOpen by remember(state.header?.topicId) { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= TOC_PANEL_MIN_WIDTH_DP.dp
        if (reading.hasToc) {
            if (wide && tocOpen) {
                ThreadTocPanel(
                    headings = reading.toc,
                    activeHeading = reading.tocFocus?.heading,
                    onSelect = store::selectHeading,
                    onClose = { tocOpen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 72.dp, end = spacing.s5),
                )
            } else {
                ThreadTocFab(
                    headings = reading.toc,
                    onOpen = {
                        if (wide) tocOpen = true else tocSheetOpen = true
                    },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = 96.dp, start = spacing.s5),
                )
            }
        }
        if (currentFloor != null) {
            ThreadProgressPill(
                state = state,
                currentFloor = currentFloor,
                onOpen = { progressOpen = true },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = spacing.s5),
            )
        }
    }
    if (tocSheetOpen) {
        ThreadSheetScaffold(
            title = "目录",
            subtitle = "${reading.toc.size} 节",
            onDismiss = { tocSheetOpen = false },
            actions = {
                ThreadButton(
                    onClick = { tocSheetOpen = false },
                    text = "关闭",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            },
        ) {
            Column {
                ThreadTocPanel(
                    headings = reading.toc,
                    activeHeading = reading.tocFocus?.heading,
                    onSelect = {
                        store.selectHeading(it)
                        tocSheetOpen = false
                    },
                    onClose = { tocSheetOpen = false },
                )
            }
        }
    }
    if (progressOpen) {
        ThreadProgressSheet(
            state = state,
            currentFloor = currentFloor,
            onJump = {
                progressOpen = false
                store.jumpToFloor(it)
            },
            onDismiss = { progressOpen = false },
        )
    }
}

/** A visible way out of immersive mode; without it the mode would look like missing chrome. */
@Composable
private fun ImmersiveBanner(onExit: () -> Unit) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "沉浸阅读 · 仅楼主",
                style = typography.micro,
                color = colors.inkMuted,
            )
            ThreadButton(
                onClick = onExit,
                text = "退出沉浸",
                variant = ThreadButtonVariant.Quiet,
                size = ThreadButtonSize.Compact,
            )
        }
    }
}

private const val TOC_HIGHLIGHT_MS = 2_600L
