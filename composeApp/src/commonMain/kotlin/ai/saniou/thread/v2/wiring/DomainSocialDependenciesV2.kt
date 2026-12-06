package ai.saniou.thread.v2.wiring

import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.block.ContentBlockTarget
import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialCapabilities
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.social.SocialDetailDataV2
import ai.saniou.thread.v2.social.SocialPageDataV2
import ai.saniou.thread.v2.social.SocialParentDepthV2
import ai.saniou.thread.v2.social.SocialPostV2
import ai.saniou.thread.v2.social.SocialQueryV2
import ai.saniou.thread.v2.social.SocialReplyDepthV2
import ai.saniou.thread.v2.social.SocialReplyLimitV2
import ai.saniou.thread.v2.social.SocialSourceAccountV2
import ai.saniou.thread.v2.social.SocialSourceDraftV2
import ai.saniou.thread.v2.social.SocialSourceFailureV2
import ai.saniou.thread.v2.social.SocialSourceV2
import ai.saniou.thread.v2.social.SocialSyncResultV2
import ai.saniou.thread.v2.social.socialPostV2
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production [SocialDependenciesV2] over the real [SocialRepository].
 *
 * Reads:
 * - A page is one `getCachedPostsPage(sourceIds, query, PageRequest)` read of the
 *   local cache. The anchor is the previous page's opaque token
 *   (`(createdAt, sourceId, id)` position) and the fingerprint comes from
 *   [LocalPagingQueries.social], so the adapter and the repository cannot
 *   disagree about the scope. `hasMore` is the repository's proven
 *   `nextToken != null`, never a full-page guess, and `totalItems` is the
 *   separate count query.
 * - [sync] is the only network call: `SocialRepository.refresh` writes the
 *   connector's page into the cache (newer cursor for 刷新, older cursor for
 *   加载更早) and the requested cache page is read afterwards **at the same
 *   anchor**. An older load-more therefore continues after the loaded rows
 *   instead of restarting at page one. A failing source is reported with its
 *   display name and does not hide the other sources' rows.
 * - [detail] reads `getPost` and walks `replyToId` at most
 *   [SocialParentDepthV2] hops; a post this device never synced gets exactly one
 *   real refresh for its source before it is reported missing. Replies already in
 *   the cache come from [SocialReplyDepthV2] reply hops (at most
 *   [SocialReplyLimitV2] rows) so reopening a post shows real cached replies while
 *   the conversation read refreshes them.
 * - [loadConversation] is the one conversation network call:
 *   `SocialRepository.conversation` runs the connector's
 *   `statuses/{id}/context` read, persists the returned posts in the social cache,
 *   and this adapter maps the server's descendants. Source-scoped by construction:
 *   the repository only ever asks that source's connector, and a source/connector
 *   without the endpoint propagates a real failure instead of an empty list.
 *
 * Interactions go through `SocialRepository.interact`, whose adapter toggles
 * LIKE/REPOST/BOOKMARK only, and the returned post (server counts) replaces the
 * optimistic row. Opening, copying and sharing use the post's own canonical URL;
 * navigation is handed back to the host through [onOpenItem].
 *
 * Source management is the same repository contract the legacy Settings screen
 * uses: ids are derived from the normalized host with a collision suffix, the
 * token is only written when one was typed, and an edit with a blank token passes
 * `null` so the repository preserves the stored token. A changed base URL still
 * clears that source's cached posts inside the repository.
 */
class DomainSocialDependenciesV2(
    private val socialRepository: SocialRepository,
    private val onOpenItem: (SocialPostV2) -> Unit = {},
    private val onOpenExternal: (String) -> Unit = {},
    private val onCopy: (String) -> Unit = {},
    private val onShare: (title: String, link: String) -> Unit = { _, _ -> },
    private val nowMs: () -> Long = { currentTimeMs() },
    /** The reader's own block rules; the same matcher the feed and the reader use. */
    private val blockFilter: DomainContentBlockFilterV2 = DomainContentBlockFilterV2.Unsupported,
) : SocialDependenciesV2 {

    override suspend fun sources(): List<SocialSourceV2> = socialRepository
        .getSources()
        .filter { it.enabled }
        .sortedBy { it.displayName }
        .map { SocialSourceV2(id = it.id, name = it.displayName) }

    override suspend fun sourceAccounts(): List<SocialSourceAccountV2> = socialRepository
        .getSources()
        .sortedBy { it.displayName }
        .map {
            SocialSourceAccountV2(
                id = it.id,
                name = it.displayName,
                baseUrl = it.baseUrl,
                enabled = it.enabled,
            )
        }

    override suspend fun saveSource(
        draft: SocialSourceDraftV2,
    ): Result<SocialSourceAccountV2> = runCatching {
        val name = draft.displayName.trim()
        val baseUrl = normalizeBaseUrl(draft.baseUrl)
        val token = draft.accessToken.trim()
        val existing = socialRepository.getSources()
        val editing = when {
            draft.id != null -> existing.firstOrNull { it.id == draft.id }
                ?: error("来源不存在：${draft.id}")
            // Legacy semantics: the same normalized server reuses its registration
            // instead of creating a second account with a suffixed id.
            else -> existing.firstOrNull { normalizeBaseUrl(it.baseUrl) == baseUrl }
        }

        require(name.isNotBlank()) { "请填写来源名称" }
        require(baseUrl.isSocialBaseUrl()) { "服务器地址必须以 https:// 或 http:// 开头" }
        if (draft.id == null && editing == null) {
            require(token.isNotBlank()) { "新来源需要访问令牌" }
        }
        val urlChanged = editing == null || normalizeBaseUrl(editing.baseUrl) != baseUrl
        if (urlChanged) {
            existing.firstOrNull {
                it.id != editing?.id && normalizeBaseUrl(it.baseUrl) == baseUrl
            }?.let { duplicate ->
                error("该服务器已添加：${duplicate.displayName}")
            }
        }

        val descriptor = SocialSourceDescriptor(
            id = editing?.id ?: newSourceId(baseUrl, existing),
            displayName = name,
            baseUrl = baseUrl,
            enabled = if (draft.id == null) true else editing?.enabled ?: true,
        )
        socialRepository.upsertSource(
            descriptor = descriptor,
            // null (not "") is the repository's "keep the stored token" signal.
            accessToken = token.takeIf { it.isNotBlank() },
        )
        SocialSourceAccountV2(
            id = descriptor.id,
            name = descriptor.displayName,
            baseUrl = descriptor.baseUrl,
            enabled = descriptor.enabled,
        )
    }

    override suspend fun setSourceEnabled(id: String, enabled: Boolean): Result<Unit> =
        runCatching {
            val source = socialRepository.getSources().firstOrNull { it.id == id }
                ?: error("来源不存在：$id")
            if (source.enabled != enabled) {
                socialRepository.upsertSource(
                    descriptor = source.copy(enabled = enabled),
                    accessToken = null,
                )
            }
        }

    override suspend fun removeSource(id: String): Result<Unit> = runCatching {
        socialRepository.removeSource(id)
    }

    override suspend fun load(query: SocialQueryV2): Result<SocialPageDataV2> =
        runCatching { page(query) }

    override suspend fun sync(
        query: SocialQueryV2,
        older: Boolean,
    ): Result<SocialSyncResultV2> = runCatching {
        val report = socialRepository.refresh(
            sourceIds = query.sourceId?.let { setOf(it) },
            direction = if (older) CursorDirection.OLDER else CursorDirection.NEWER,
        )
        val names = sourceNames()
        SocialSyncResultV2(
            page = page(query),
            refreshedSourceIds = report.refreshedSourceIds,
            failures = report.failures
                .map { (sourceId, message) ->
                    SocialSourceFailureV2(
                        sourceId = sourceId,
                        sourceName = names[sourceId] ?: sourceId,
                        message = message,
                    )
                }
                .sortedBy { it.sourceId },
        )
    }

    override suspend fun interact(
        item: SocialPostV2,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPostV2> = socialRepository
        .interact(item.sourceId, item.id, interaction, enabled)
        .map { updated -> mapPost(updated, item.sourceName) }

    override suspend fun detail(
        sourceId: String,
        postId: String,
    ): Result<SocialDetailDataV2?> = runCatching {
        ensureCapabilities(sourceId)
        var post = socialRepository.getPost(sourceId, postId)
        if (post == null) {
            // One real attempt before declaring a deep-linked post missing; a
            // source without a token simply answers with a failure here.
            runCatching {
                socialRepository.refresh(setOf(sourceId), CursorDirection.NEWER)
            }
            post = socialRepository.getPost(sourceId, postId)
        }
        val cached = post ?: return@runCatching null
        val name = sourceNames()[cached.sourceId] ?: cached.sourceId

        val parents = mutableListOf<SocialPostV2>()
        val seen = mutableSetOf(cached.id)
        var cursor = cached.replyToId?.takeIf { it.isNotBlank() }
        while (parents.size < SocialParentDepthV2 && cursor != null && seen.add(cursor)) {
            val parent = socialRepository.getPost(cached.sourceId, cursor) ?: break
            parents += mapPost(parent, name)
            cursor = parent.replyToId?.takeIf { it.isNotBlank() }
        }
        SocialDetailDataV2(
            post = mapPost(cached, name),
            parents = parents,
            replies = cachedReplies(
                sourceId = cached.sourceId,
                postId = cached.id,
                sourceName = name,
                exclude = parents.mapTo(HashSet()) { it.id },
            ),
        )
    }

    override suspend fun loadConversation(
        sourceId: String,
        postId: String,
    ): Result<List<SocialPostV2>> = runCatching {
        ensureCapabilities(sourceId)
        val conversation = socialRepository.conversation(sourceId, postId).getOrThrow()
        val name = sourceNames()[sourceId] ?: sourceId
        val now = nowMs()
        val ancestors = conversation.ancestors.mapTo(HashSet()) { it.id }
        conversation.descendants
            .asSequence()
            .filter { it.id != postId && it.id !in ancestors }
            .distinctBy { it.id }
            .sortedBy { it.createdAtEpochMillis }
            .map { socialPostV2(it, name, now) }
            .toList()
    }

    /**
     * Reply support is the connector's own declaration. It is resolved once per
     * source by [ensureCapabilities] during a detail/conversation read, so this
     * getter stays non-suspending for the render pass. A source that could not be
     * resolved (no token, unknown source) answers false and simply gets no composer.
     */
    override fun supportsReply(sourceId: String): Boolean =
        cachedCapabilities(sourceId)?.let { SocialInteraction.REPLY in it.interactions } == true

    override fun supportsContentWarnings(sourceId: String): Boolean =
        cachedCapabilities(sourceId)?.supportsContentWarnings == true

    override suspend fun reply(
        item: SocialPostV2,
        body: String,
        contentWarning: String?,
    ): Result<SocialPostV2> = socialRepository
        .reply(
            sourceId = item.sourceId,
            postId = item.id,
            body = body,
            contentWarning = contentWarning,
        )
        .map { published -> mapPost(published, item.sourceName) }

    /** Already-resolved capabilities, or null while the source has not been read. */
    private fun cachedCapabilities(sourceId: String): SocialCapabilities? =
        capabilityCache.value[sourceId]

    /**
     * Resolves one source's capabilities once. Every read path that can lead to a
     * composer ([detail], [loadConversation]) calls this first, so [supportsReply]
     * answers from the cache on the render pass without suspending. A source that
     * cannot be resolved is simply not cached: the pane then shows no reply action.
     */
    private suspend fun ensureCapabilities(sourceId: String) {
        if (sourceId.isBlank() || sourceId in capabilityCache.value) return
        capabilityMutex.withLock {
            if (sourceId in capabilityCache.value) return@withLock
            socialRepository.capabilities(sourceId).getOrNull()?.let { capabilities ->
                // A StateFlow, not a plain map: the store reads it on the render path
                // while a load coroutine writes it, so visibility must be guaranteed.
                capabilityCache.value = capabilityCache.value + (sourceId to capabilities)
            }
        }
    }

    /** Source id → declared capabilities; written once per source, then read-only. */
    private val capabilityCache = MutableStateFlow<Map<String, SocialCapabilities>>(emptyMap())
    private val capabilityMutex = Mutex()

    /**
     * Real cached replies under [postId], breadth-first at most
     * [SocialReplyDepthV2] levels deep and [SocialReplyLimitV2] rows long. The post
     * itself and its parents are excluded so the pane never lists one row twice.
     */
    private suspend fun cachedReplies(
        sourceId: String,
        postId: String,
        sourceName: String,
        exclude: Set<String>,
    ): List<SocialPostV2> {
        val seen = buildSet {
            add(postId)
            addAll(exclude)
        }.toMutableSet()
        val rows = mutableListOf<SocialPost>()
        var frontier = listOf(postId)
        var depth = 0
        while (frontier.isNotEmpty() && depth < SocialReplyDepthV2 && rows.size < SocialReplyLimitV2) {
            val next = mutableListOf<String>()
            frontier.forEach { parentId ->
                socialRepository.getReplies(sourceId, parentId)
                    .sortedBy { it.createdAtEpochMillis }
                    .forEach { reply ->
                        if (rows.size < SocialReplyLimitV2 && seen.add(reply.id)) {
                            rows += reply
                            next += reply.id
                        }
                    }
            }
            frontier = next
            depth += 1
        }
        return rows.map { mapPost(it, sourceName) }
    }

    override fun openItem(item: SocialPostV2) = onOpenItem(item)

    override fun openExternal(url: String) {
        if (url.isNotBlank()) onOpenExternal(url)
    }

    override fun copyText(text: String) {
        if (text.isNotBlank()) onCopy(text)
    }

    override fun share(title: String, link: String) {
        if (link.isNotBlank()) onShare(title, link)
    }

    private suspend fun page(query: SocialQueryV2): SocialPageDataV2 {
        val names = sourceNames()
        val now = nowMs()
        // The v2 timeline has no search box yet; the repository's query text is
        // empty and both sides fold that same value into the fingerprint.
        val searchText = ""
        val page = socialRepository.getCachedPostsPage(
            sourceIds = query.sourceId?.let { setOf(it) },
            query = searchText,
            request = PageRequest(
                anchor = query.anchor,
                limit = query.limit,
                queryFingerprint = LocalPagingQueries.social(query.sourceId, searchText),
            ),
        ).getOrThrow()
        blockFilter.refresh()
        val items = page.items
            .map { post -> socialPostV2(post, names[post.sourceId] ?: post.sourceId, now) }
            .filter { row -> blockFilter.hiddenReason(row.blockTargetV2()) == null }
        return SocialPageDataV2(
            items = items,
            nextToken = page.next,
            hasMore = page.hasMore,
            totalItems = page.totalItems,
        )
    }

    /**
     * A social row as the block matcher sees it.
     *
     * `handle` is the account identity on a social source (the display name is free text), so a
     * user rule matches either — the same either-id-or-name rule the reader uses.
     */
    private fun SocialPostV2.blockTargetV2(): ContentBlockTarget = ContentBlockTarget(
        text = listOfNotNull(bodyText, contentWarning).joinToString("\n"),
        userId = authorHandle,
        userName = authorName,
        sourceId = sourceId,
    )

    private fun mapPost(post: SocialPost, sourceName: String): SocialPostV2 =
        socialPostV2(post, sourceName, nowMs())

    private suspend fun sourceNames(): Map<String, String> = runCatching {
        socialRepository.getSources().associate { it.id to it.displayName }
    }.getOrDefault(emptyMap())

    /**
     * Legacy-compatible stable id: the normalized host is the slug and an id that
     * already exists gets a timestamp suffix, then a counter if even that collides.
     * The descriptor contract needs at least two characters, hence `x-social`.
     */
    private fun newSourceId(baseUrl: String, existing: List<SocialSourceDescriptor>): String {
        val host = baseUrl.substringAfter("://").substringBefore('/').lowercase()
        val baseId = host
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-')
            .take(48)
            .ifBlank { "social" }
        val taken = existing.mapTo(HashSet()) { it.id }
        val suffix = nowMs().toString().takeLast(6)
        var candidate = if (baseId.length == 1) "$baseId-social" else baseId
        if (candidate in taken) candidate = "$baseId-$suffix"
        var attempt = 2
        while (candidate in taken) {
            candidate = "$baseId-$suffix-$attempt"
            attempt += 1
        }
        return candidate
    }
}

private fun normalizeBaseUrl(url: String): String {
    val trimmed = url.trim().trimEnd('/')
    return when {
        trimmed.startsWith("HTTPS://", ignoreCase = true) -> "https://" + trimmed.substring(8)
        trimmed.startsWith("HTTP://", ignoreCase = true) -> "http://" + trimmed.substring(7)
        else -> trimmed
    }
}

private fun String.isSocialBaseUrl(): Boolean {
    val lower = lowercase()
    if (!lower.startsWith("https://") && !lower.startsWith("http://")) return false
    val authority = substringAfter("://").substringBefore('/')
    return authority.isNotBlank() &&
        !contains(' ') &&
        !authority.contains('?') &&
        !authority.contains('#')
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
