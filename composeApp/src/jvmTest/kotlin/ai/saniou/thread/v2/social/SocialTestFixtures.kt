package ai.saniou.thread.v2.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMedia
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.domain.model.social.SocialPost

internal const val SOCIAL_NOW_MS: Long = 1_700_100_000_000L
internal const val SOCIAL_SOURCE_ID: String = "mastodon"

/** A real domain post with every field the surface reads. */
internal fun testSocialPost(
    id: String = "post-1",
    sourceId: String = SOCIAL_SOURCE_ID,
    authorId: String = "author-1",
    authorName: String = "岛民甲",
    handle: String? = "@jia@social.example",
    body: String = "<p>这是一条真实动态</p>",
    createdAt: Long = SOCIAL_NOW_MS - 60_000L,
    contentWarning: String? = null,
    media: List<SocialMedia> = emptyList(),
    counts: Map<SocialInteraction, Long> = mapOf(
        SocialInteraction.LIKE to 3,
        SocialInteraction.REPOST to 1,
    ),
    permitted: Set<SocialInteraction> = setOf(
        SocialInteraction.LIKE,
        SocialInteraction.REPOST,
        SocialInteraction.BOOKMARK,
        SocialInteraction.REPLY,
        SocialInteraction.SHARE,
    ),
    active: Set<SocialInteraction> = emptySet(),
    canonicalUrl: String? = "https://social.example/@jia/$id",
    replyToId: String? = null,
    repostOfId: String? = null,
): SocialPost = SocialPost(
    id = id,
    sourceId = sourceId,
    author = ai.saniou.thread.domain.model.social.SocialIdentity(
        id = authorId,
        displayName = authorName,
        handle = handle,
        avatarUrl = null,
        verified = false,
    ),
    body = body,
    createdAtEpochMillis = createdAt,
    contentWarning = contentWarning,
    media = media,
    interactionCounts = counts,
    permittedInteractions = permitted,
    activeInteractions = active,
    canonicalUrl = canonicalUrl,
    replyToId = replyToId,
    repostOfId = repostOfId,
)

internal fun testSocialPostV2(
    id: String = "post-1",
    sourceName: String = "Mastodon",
    authorName: String = "岛民甲",
    body: String = "<p>这是一条真实动态</p>",
    counts: Map<SocialInteraction, Long> = mapOf(
        SocialInteraction.LIKE to 3,
        SocialInteraction.REPOST to 1,
    ),
    permitted: Set<SocialInteraction> = setOf(
        SocialInteraction.LIKE,
        SocialInteraction.REPOST,
        SocialInteraction.BOOKMARK,
        SocialInteraction.REPLY,
        SocialInteraction.SHARE,
    ),
    active: Set<SocialInteraction> = emptySet(),
    canonicalUrl: String? = "https://social.example/@jia/$id",
    contentWarning: String? = null,
    media: List<SocialMedia> = emptyList(),
    replyToId: String? = null,
): SocialPostV2 = socialPostV2(
    post = testSocialPost(
        id = id,
        authorName = authorName,
        body = body,
        counts = counts,
        permitted = permitted,
        active = active,
        canonicalUrl = canonicalUrl,
        contentWarning = contentWarning,
        media = media,
        replyToId = replyToId,
    ),
    sourceName = sourceName,
    nowMs = SOCIAL_NOW_MS,
)

internal fun testImageMedia(id: String = "media-1"): SocialMedia = SocialMedia(
    id = id,
    kind = SocialMediaKind.IMAGE,
    url = "https://social.example/media/$id.png",
    previewUrl = "https://social.example/media/$id-preview.png",
    altText = "夜景",
)

/**
 * In-memory port used by the reducer/store/UI tests. Every call is recorded so a
 * test can assert what the page actually asked the repository for.
 */
internal class FakeSocialDependencies(
    var sources: List<SocialSourceV2> = listOf(
        SocialSourceV2(SOCIAL_SOURCE_ID, "Mastodon 实例"),
        SocialSourceV2("another", "另一个实例"),
    ),
    var onLoad: suspend (SocialQueryV2) -> Result<SocialPageDataV2> = {
        Result.success(SocialPageDataV2(items = emptyList(), hasMore = false))
    },
    var onSync: suspend (SocialQueryV2, Boolean) -> Result<SocialSyncResultV2> = { query, _ ->
        Result.success(
            SocialSyncResultV2(
                page = SocialPageDataV2(items = emptyList(), hasMore = false),
                refreshedSourceIds = query.sourceId?.let(::setOf) ?: setOf(SOCIAL_SOURCE_ID, "another"),
            ),
        )
    },
    var onInteract: suspend (SocialPostV2, SocialInteraction, Boolean) -> Result<SocialPostV2> =
        { item, _, _ -> Result.success(item) },
    var onDetail: suspend (String, String) -> Result<SocialDetailDataV2?> = { _, _ ->
        Result.success(null)
    },
    var onLoadConversation: suspend (String, String) -> Result<List<SocialPostV2>> = { _, _ ->
        Result.success(emptyList())
    },
    /** Whether this fake source can publish replies (the pane's action gate). */
    var replySupported: Boolean = false,
    /** Whether this fake source's platform has content warnings. */
    var contentWarningsSupported: Boolean = true,
    var onReply: suspend (SocialPostV2, String, String?) -> Result<SocialPostV2> = { item, body, _ ->
        Result.success(
            item.copy(post = item.post.copy(id = "reply-${item.id}", body = "<p>$body</p>")),
        )
    },
    var onSourceAccounts: suspend () -> List<SocialSourceAccountV2> = {
        sources.map { SocialSourceAccountV2(it.id, it.name, "https://${it.id}.example", true) }
    },
    var onSaveSource: suspend (SocialSourceDraftV2) -> Result<SocialSourceAccountV2> = {
        Result.failure(UnsupportedOperationException("saveSource 未配置"))
    },
    var onSetSourceEnabled: suspend (String, Boolean) -> Result<Unit> = { _, _ ->
        Result.failure(UnsupportedOperationException("setSourceEnabled 未配置"))
    },
    var onRemoveSource: suspend (String) -> Result<Unit> = {
        Result.failure(UnsupportedOperationException("removeSource 未配置"))
    },
) : SocialDependenciesV2 {
    val loads = mutableListOf<SocialQueryV2>()
    val syncs = mutableListOf<Pair<SocialQueryV2, Boolean>>()
    val interactions = mutableListOf<Triple<String, SocialInteraction, Boolean>>()
    val conversationRequests = mutableListOf<Pair<String, String>>()
    val replyRequests = mutableListOf<Triple<String, String, String?>>()
    val opened = mutableListOf<SocialPostV2>()
    val openedExternal = mutableListOf<String>()
    val copied = mutableListOf<String>()
    val shared = mutableListOf<Pair<String, String>>()
    val savedSources = mutableListOf<SocialSourceDraftV2>()
    val toggledSources = mutableListOf<Pair<String, Boolean>>()
    val removedSources = mutableListOf<String>()

    override suspend fun sources(): List<SocialSourceV2> = sources

    override suspend fun sourceAccounts(): List<SocialSourceAccountV2> = onSourceAccounts()

    override suspend fun saveSource(
        draft: SocialSourceDraftV2,
    ): Result<SocialSourceAccountV2> {
        savedSources += draft
        return onSaveSource(draft)
    }

    override suspend fun setSourceEnabled(id: String, enabled: Boolean): Result<Unit> {
        toggledSources += id to enabled
        return onSetSourceEnabled(id, enabled)
    }

    override suspend fun removeSource(id: String): Result<Unit> {
        removedSources += id
        return onRemoveSource(id)
    }

    override suspend fun load(query: SocialQueryV2): Result<SocialPageDataV2> {
        loads += query
        return onLoad(query)
    }

    override suspend fun sync(
        query: SocialQueryV2,
        older: Boolean,
    ): Result<SocialSyncResultV2> {
        syncs += query to older
        return onSync(query, older)
    }

    override suspend fun interact(
        item: SocialPostV2,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPostV2> {
        interactions += Triple(item.id, interaction, enabled)
        return onInteract(item, interaction, enabled)
    }

    override suspend fun detail(
        sourceId: String,
        postId: String,
    ): Result<SocialDetailDataV2?> = onDetail(sourceId, postId)

    override suspend fun loadConversation(
        sourceId: String,
        postId: String,
    ): Result<List<SocialPostV2>> {
        conversationRequests += sourceId to postId
        return onLoadConversation(sourceId, postId)
    }

    override fun supportsReply(sourceId: String): Boolean = replySupported

    override fun supportsContentWarnings(sourceId: String): Boolean = contentWarningsSupported

    override suspend fun reply(
        item: SocialPostV2,
        body: String,
        contentWarning: String?,
    ): Result<SocialPostV2> {
        replyRequests += Triple(item.id, body, contentWarning)
        return onReply(item, body, contentWarning)
    }

    override fun openItem(item: SocialPostV2) {
        opened += item
    }

    override fun openExternal(url: String) {
        openedExternal += url
    }

    override fun copyText(text: String) {
        copied += text
    }

    override fun share(title: String, link: String) {
        shared += title to link
    }
}
