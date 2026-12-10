package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.content.BodyOutline
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Clock

/**
 * The reading tools that are **not** part of paging: TOC, immersive mode, AI summary, edit
 * history, the 楼中楼 sheet and the MessageBus live channel.
 *
 * They live in their own store instead of `ThreadState` for one reason: none of them changes
 * what a page request returns (the view filters do, and they live in the paging reducer). The
 * page composes this store next to [ThreadStore]; a tool can fail, be unsupported, or be
 * dismissed without touching the loaded floor window.
 *
 * Honesty rules:
 * - no connector → the tool reports the source as unsupported and the entry point is hidden,
 * - a failed request keeps its message in the tool's own state, never as a silent close,
 * - the live loop stops on the first "not wired" failure instead of spinning on it.
 */
class ThreadReadingStore(
    internal val dependencies: ThreadDependencies,
    internal val scope: CoroutineScope,
    internal val mainState: StateFlow<ThreadState>,
    internal val onEvent: (ThreadEvent) -> Unit,
) {
    internal val mutableState = MutableStateFlow(ThreadReadingState())
    val state: StateFlow<ThreadReadingState> = mutableState.asStateFlow()

    private var started = false
    private var tocJob: Job? = null
    private var liveJob: Job? = null
    private var typingJob: Job? = null
    internal var summaryJob: Job? = null
    internal var revisionJob: Job? = null
    internal var nestedJob: Job? = null
    private val typingSeenAt = mutableMapOf<String, Long>()

    fun start() {
        if (started) return
        started = true
        tocJob = scope.launch {
            mainState
                .map { state ->
                    val op = state.posts.firstOrNull { it.kind == PostKind.Original }
                    Triple(state.header?.topicId, op?.id, op?.body)
                }
                .distinctUntilChanged()
                .collect { (_, _, body) ->
                    val headings = body
                        ?.takeIf { BodyOutline.hasToc(it) }
                        ?.let { source ->
                            BodyOutline.outline(source).map { entry ->
                                ThreadHeading(level = entry.level, text = entry.text)
                            }
                        }
                        .orEmpty()
                    mutableState.value = mutableState.value.copy(toc = headings)
                }
        }
        liveJob = scope.launch { runLiveLoop() }
        typingJob = scope.launch { runTypingLoop() }
    }

    fun stop() {
        listOf(tocJob, liveJob, typingJob, summaryJob, revisionJob, nestedJob)
            .forEach { it?.cancel() }
        tocJob = null
        liveJob = null
        typingJob = null
        summaryJob = null
        revisionJob = null
        nestedJob = null
        started = false
    }

    // --- immersive ---------------------------------------------------------------------------

    fun toggleImmersive() {
        mutableState.value = mutableState.value.copy(immersive = !mutableState.value.immersive)
    }

    // --- table of contents -------------------------------------------------------------------

    /** Ask the page to jump to [heading]; [nonce] makes a repeated tap observable. */
    fun selectHeading(heading: ThreadHeading) {
        val current = mutableState.value
        val nonce = (current.tocFocus?.nonce ?: 0) + 1
        mutableState.value = current.copy(tocFocus = ThreadHeadingFocus(heading, nonce))
    }

    fun clearHeadingFocus() {
        mutableState.value = mutableState.value.copy(tocFocus = null)
    }

    // --- live channel ------------------------------------------------------------------------

    /** The reader asked to go to the newest reported floor. */
    fun jumpToNewest() {
        val floor = mutableState.value.live.newestFloor
        if (floor <= 0) return
        mutableState.value = mutableState.value.copy(
            live = mutableState.value.live.copy(
                newReplies = 0,
                newestFloor = 0,
                notice = null,
            ),
        )
        onEvent(ThreadEvent.JumpToFloor(floor.toString()))
    }

    /** Jump to an explicit floor (progress timeline). */
    fun jumpToFloor(floor: Long) {
        if (floor <= 0) return
        onEvent(ThreadEvent.JumpToFloor(floor.toString()))
    }

    /**
     * Open an in-body `>>No.N` reference through the source's reference endpoint.
     *
     * NMB ids are post ids, not pages: the old path sent them to `JumpToFloor`, which asked
     * for page 65-million-something and failed with 页码超出范围. Resolving first either
     * scrolls to a loaded post or says the reference is unavailable; it never guesses a page.
     */
    fun openQuoteReference(refId: Long) {
        if (refId <= 0) return
        val sourceId = mainState.value.header?.sourceId ?: return
        if (!dependencies.resolvesReferences(sourceId)) {
            onEvent(ShowNotice("引用不可用：该来源没有引用接口"))
            return
        }
        scope.launch {
            dependencies.resolveReference(sourceId, refId).fold(
                onSuccess = { comment ->
                    val current = mainState.value
                    val post = current.post(comment.id)
                        ?: comment.floor.takeIf { it > 0 }?.let { floor ->
                            current.posts.firstOrNull { it.floor == floor }
                        }
                    when {
                        post != null -> onEvent(ThreadEvent.RevealPost(post.id))
                        comment.topicId == current.header?.topicId ->
                            onEvent(ShowNotice("引用楼层不在已加载范围内"))
                        else -> onEvent(ShowNotice("引用属于另一主题，当前页无法打开"))
                    }
                },
                onFailure = { error ->
                    onEvent(ShowNotice("引用不可用：${error.presentableMessage()}"))
                },
            )
        }
    }

    fun dismissLiveNotice() {
        mutableState.value = mutableState.value.copy(
            live = mutableState.value.live.copy(notice = null),
        )
    }

    fun refreshFromLiveNotice() {
        dismissLiveNotice()
        onEvent(ThreadEvent.Refresh)
    }

    private suspend fun runLiveLoop() {
        var cursors: MutableMap<String, Long>? = null
        var cursorsTopic: String? = null
        var presenceLoadedFor: String? = null
        while (scope.isActive) {
            val state = mainState.value
            val header = state.header
            if (header == null) {
                delay(500)
                continue
            }
            if (cursors == null || cursorsTopic != header.topicId) {
                cursors = mutableMapOf(
                    TOPIC_CHANNEL.replace(TOPIC_PLACEHOLDER, header.topicId) to -1L,
                    REACTIONS_CHANNEL.replace(TOPIC_PLACEHOLDER, header.topicId) to -1L,
                    PRESENCE_CHANNEL.replace(TOPIC_PLACEHOLDER, header.topicId) to -1L,
                )
                cursorsTopic = header.topicId
                presenceLoadedFor = null
            }
            if (presenceLoadedFor != header.topicId) {
                presenceLoadedFor = header.topicId
                dependencies.typingPresence(header.sourceId, header.topicId).onSuccess { presence ->
                    presence.users.forEach { typingSeenAt[it.id] = nowMs() }
                    mutableState.value = mutableState.value.copy(
                        live = mutableState.value.live.copy(
                            supported = true,
                            typing = presence.users,
                        ),
                    )
                }
            }
            val result = dependencies.pollLive(header.sourceId, cursors)
            val failure = result.exceptionOrNull()
            if (failure is UnsupportedOperationException) {
                // No connector: stop polling and hide the live affordances. Replies already
                // counted before the connector disappeared stay counted — the reader saw
                // "2 条新回复" and must not lose that information because a later poll
                // reported the channel missing.
                mutableState.value = mutableState.value.copy(
                    live = mutableState.value.live.copy(supported = false),
                )
                return
            }
            if (failure != null) {
                delay(RETRY_DELAY_MS)
                continue
            }
            val poll = result.getOrThrow()
            poll.retryAfterSeconds?.let { seconds ->
                delay((seconds.coerceAtLeast(1) * 1000L).coerceAtMost(MAX_BACKOFF_MS))
            }
            poll.events.forEach { event ->
                cursors[event.channel] = event.messageId
                handleLiveEvent(event, state)
            }
            pruneTyping()
            // A poll that returned no event still waits server-side; a short pause keeps a
            // broken server from turning the loop into a busy spin.
            delay(POLL_GAP_MS)
        }
    }

    private fun handleLiveEvent(event: ThreadLiveEvent, main: ThreadState) {
        when (event.kind) {
            ThreadLiveKind.Typing -> {
                val typing = mutableState.value.live.typing.toMutableList()
                val now = nowMs()
                event.entering.forEach { entering ->
                    typingSeenAt[entering.id] = now
                    val index = typing.indexOfFirst { it.id == entering.id }
                    if (index >= 0) typing[index] = entering else typing.add(entering)
                }
                if (event.leavingUserIds.isNotEmpty()) {
                    event.leavingUserIds.forEach { typingSeenAt.remove(it) }
                    val leaving = event.leavingUserIds.toSet()
                    typing.removeAll { it.id in leaving }
                }
                mutableState.value = mutableState.value.copy(
                    live = mutableState.value.live.copy(
                        supported = true,
                        typing = typing,
                    ),
                )
            }

            ThreadLiveKind.PostCreated -> {
                val floor = event.postNumber ?: return
                val newestLoaded = main.posts.maxOfOrNull { it.floor ?: 0L } ?: 0L
                if (floor <= newestLoaded) return
                val live = mutableState.value.live
                val newCount = live.newReplies + 1
                mutableState.value = mutableState.value.copy(
                    live = live.copy(
                        supported = true,
                        newReplies = newCount,
                        newestFloor = maxOf(live.newestFloor, floor),
                    ),
                )
            }

            ThreadLiveKind.PostChanged,
            ThreadLiveKind.ReloadTopic -> {
                mutableState.value = mutableState.value.copy(
                    live = mutableState.value.live.copy(
                        supported = true,
                        notice = "话题有新变更，刷新后可见",
                    ),
                )
            }

            ThreadLiveKind.NotificationLevel -> {
                mutableState.value = mutableState.value.copy(
                    live = mutableState.value.live.copy(supported = true),
                )
            }

            else -> Unit
        }
    }

    private fun pruneTyping() {
        val cutoff = nowMs() - TYPING_TTL_MS
        val stale = typingSeenAt.filterValues { it < cutoff }.keys
        if (stale.isEmpty()) return
        stale.forEach { typingSeenAt.remove(it) }
        val typing = mutableState.value.live.typing.filterNot { it.id in stale }
        mutableState.value = mutableState.value.copy(
            live = mutableState.value.live.copy(typing = typing),
        )
    }

    /**
     * Presence heartbeat: the plugin expires a typing state after ~10 s, so the reader must
     * re-report while the draft is non-empty. One report on the first keystroke, then every
     * [TYPING_HEARTBEAT_MS]; nothing is sent for an empty composer or a read-only thread.
     */
    private suspend fun runTypingLoop() {
        var lastReport = 0L
        while (scope.isActive) {
            val state = mainState.value
            val header = state.header
            val typing = header != null && state.composer.text.isNotBlank()
            if (typing && header != null) {
                val now = nowMs()
                if (now - lastReport >= TYPING_HEARTBEAT_MS) {
                    lastReport = now
                    dependencies.reportTyping(header.sourceId, header.topicId)
                }
            }
            delay(1_000)
        }
    }

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

    private companion object {
        const val TOPIC_PLACEHOLDER = "{id}"
        const val TOPIC_CHANNEL = "/topic/$TOPIC_PLACEHOLDER"
        const val REACTIONS_CHANNEL = "/topic/$TOPIC_PLACEHOLDER/reactions"
        const val PRESENCE_CHANNEL = "/presence/discourse-presence/reply/$TOPIC_PLACEHOLDER"
        const val POLL_GAP_MS = 100L
        const val RETRY_DELAY_MS = 5_000L
        const val MAX_BACKOFF_MS = 180_000L
        const val TYPING_TTL_MS = 45_000L
        const val TYPING_HEARTBEAT_MS = 25_000L
    }
}

/** A failure message a reader can act on; never an empty toast. */
internal fun Throwable.presentableMessage(): String =
    message?.takeIf { it.isNotBlank() } ?: "请求失败，请稍后重试"
