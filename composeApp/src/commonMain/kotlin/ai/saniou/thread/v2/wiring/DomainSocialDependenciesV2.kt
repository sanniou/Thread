package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.v2.social.SocialDependenciesV2
import ai.saniou.thread.v2.social.SocialDetailDataV2
import ai.saniou.thread.v2.social.SocialPageDataV2
import ai.saniou.thread.v2.social.SocialParentDepthV2
import ai.saniou.thread.v2.social.SocialPostV2
import ai.saniou.thread.v2.social.SocialQueryV2
import ai.saniou.thread.v2.social.SocialSourceFailureV2
import ai.saniou.thread.v2.social.SocialSourceV2
import ai.saniou.thread.v2.social.SocialSyncResultV2
import ai.saniou.thread.v2.social.socialPostV2
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Production [SocialDependenciesV2] over the real [SocialRepository].
 *
 * Reads:
 * - A page is one `getCachedPosts(sourceIds, limit, offset)` read of the local
 *   cache with the same offset grammar the Library/Inbox surfaces use; `hasMore`
 *   is the repository's "the page was full" signal, not a fabricated total.
 * - [sync] is the only network call: `SocialRepository.refresh` writes the
 *   connector's page into the cache (newer cursor for 刷新, older cursor for
 *   加载更早) and the requested cache page is read afterwards. A failing source is
 *   reported with its display name and does not hide the other sources' rows.
 * - [detail] reads `getPost` and walks `replyToId` at most
 *   [SocialParentDepthV2] hops; a post this device never synced gets exactly one
 *   real refresh for its source before it is reported missing.
 *
 * Interactions go through `SocialRepository.interact`, whose adapter toggles
 * LIKE/REPOST/BOOKMARK only, and the returned post (server counts) replaces the
 * optimistic row. Opening, copying and sharing use the post's own canonical URL;
 * navigation is handed back to the host through [onOpenItem].
 */
class DomainSocialDependenciesV2(
    private val socialRepository: SocialRepository,
    private val onOpenItem: (SocialPostV2) -> Unit = {},
    private val onOpenExternal: (String) -> Unit = {},
    private val onCopy: (String) -> Unit = {},
    private val onShare: (title: String, link: String) -> Unit = { _, _ -> },
    private val nowMs: () -> Long = { currentTimeMs() },
) : SocialDependenciesV2 {

    override suspend fun sources(): List<SocialSourceV2> = socialRepository
        .getSources()
        .filter { it.enabled }
        .sortedBy { it.displayName }
        .map { SocialSourceV2(id = it.id, name = it.displayName) }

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
        SocialDetailDataV2(post = mapPost(cached, name), parents = parents)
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
        val posts = socialRepository.getCachedPosts(
            sourceIds = query.sourceId?.let { setOf(it) },
            limit = query.limit.toLong(),
            offset = query.offset.toLong(),
        )
        return SocialPageDataV2(
            items = posts.map { post -> socialPostV2(post, names[post.sourceId] ?: post.sourceId, now) },
            hasMore = posts.size >= query.limit,
        )
    }

    private fun mapPost(post: SocialPost, sourceName: String): SocialPostV2 =
        socialPostV2(post, sourceName, nowMs())

    private suspend fun sourceNames(): Map<String, String> = runCatching {
        socialRepository.getSources().associate { it.id to it.displayName }
    }.getOrDefault(emptyMap())
}

@OptIn(ExperimentalTime::class)
private fun currentTimeMs(): Long = Clock.System.now().toEpochMilliseconds()
