package ai.saniou.thread.feature.social

import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMedia
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.domain.model.social.SocialPost as DomainSocialPost

internal const val SOCIAL_NOW_MS: Long = 1_700_100_000_000L
internal const val SOCIAL_SOURCE_ID: String = "mastodon"

/** A real domain post with every field the surface reads. */
internal fun testDomainSocialPost(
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
): DomainSocialPost = DomainSocialPost(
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

internal fun testSocialPost(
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
): SocialPost = socialPost(
    post = testDomainSocialPost(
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
    var sources: List<SocialSource> = listOf(
        SocialSource(SOCIAL_SOURCE_ID, "Mastodon 实例"),
        SocialSource("another", "另一个实例"),
    ),
    var onLoad: suspend (SocialQuery) -> Result<SocialPageData> = {
        Result.success(SocialPageData(items = emptyList(), hasMore = false))
    },
    var onSync: suspend (SocialQuery, Boolean) -> Result<SocialSyncResult> = { query, _ ->
        Result.success(
            SocialSyncResult(
                page = SocialPageData(items = emptyList(), hasMore = false),
                refreshedSourceIds = query.sourceId?.let(::setOf) ?: setOf(SOCIAL_SOURCE_ID, "another"),
            ),
        )
    },
    var onInteract: suspend (SocialPost, SocialInteraction, Boolean) -> Result<SocialPost> =
        { item, _, _ -> Result.success(item) },
    var onDetail: suspend (String, String) -> Result<SocialDetailData?> = { _, _ ->
        Result.success(null)
    },
    var onLoadConversation: suspend (String, String) -> Result<List<SocialPost>> = { _, _ ->
        Result.success(emptyList())
    },
    /** Whether this fake source can publish replies (the pane's action gate). */
    var replySupported: Boolean = false,
    /** Whether this fake source's platform has content warnings. */
    var contentWarningsSupported: Boolean = true,
    var onReply: suspend (SocialPost, String, String?) -> Result<SocialPost> = { item, body, _ ->
        Result.success(
            item.copy(post = item.post.copy(id = "reply-${item.id}", body = "<p>$body</p>")),
        )
    },
    var onSourceAccounts: suspend () -> List<SocialSourceAccount> = {
        sources.map { SocialSourceAccount(it.id, it.name, "https://${it.id}.example", true) }
    },
    var onSaveSource: suspend (SocialSourceDraft) -> Result<SocialSourceAccount> = {
        Result.failure(UnsupportedOperationException("saveSource 未配置"))
    },
    var onSetSourceEnabled: suspend (String, Boolean) -> Result<Unit> = { _, _ ->
        Result.failure(UnsupportedOperationException("setSourceEnabled 未配置"))
    },
    var onRemoveSource: suspend (String) -> Result<Unit> = {
        Result.failure(UnsupportedOperationException("removeSource 未配置"))
    },
) : SocialDependencies {
    val loads = mutableListOf<SocialQuery>()
    val syncs = mutableListOf<Pair<SocialQuery, Boolean>>()
    val interactions = mutableListOf<Triple<String, SocialInteraction, Boolean>>()
    val conversationRequests = mutableListOf<Pair<String, String>>()
    val replyRequests = mutableListOf<Triple<String, String, String?>>()
    val opened = mutableListOf<SocialPost>()
    val openedExternal = mutableListOf<String>()
    val copied = mutableListOf<String>()
    val shared = mutableListOf<Pair<String, String>>()
    val savedSources = mutableListOf<SocialSourceDraft>()
    val toggledSources = mutableListOf<Pair<String, Boolean>>()
    val removedSources = mutableListOf<String>()

    override suspend fun sources(): List<SocialSource> = sources

    override suspend fun sourceAccounts(): List<SocialSourceAccount> = onSourceAccounts()

    override suspend fun saveSource(
        draft: SocialSourceDraft,
    ): Result<SocialSourceAccount> {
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

    override suspend fun load(query: SocialQuery): Result<SocialPageData> {
        loads += query
        return onLoad(query)
    }

    override suspend fun sync(
        query: SocialQuery,
        older: Boolean,
    ): Result<SocialSyncResult> {
        syncs += query to older
        return onSync(query, older)
    }

    override suspend fun interact(
        item: SocialPost,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> {
        interactions += Triple(item.id, interaction, enabled)
        return onInteract(item, interaction, enabled)
    }

    override suspend fun detail(
        sourceId: String,
        postId: String,
    ): Result<SocialDetailData?> = onDetail(sourceId, postId)

    override suspend fun loadConversation(
        sourceId: String,
        postId: String,
    ): Result<List<SocialPost>> {
        conversationRequests += sourceId to postId
        return onLoadConversation(sourceId, postId)
    }

    override fun supportsReply(sourceId: String): Boolean = replySupported

    override fun supportsContentWarnings(sourceId: String): Boolean = contentWarningsSupported

    override suspend fun reply(
        item: SocialPost,
        body: String,
        contentWarning: String?,
    ): Result<SocialPost> {
        replyRequests += Triple(item.id, body, contentWarning)
        return onReply(item, body, contentWarning)
    }

    override fun openItem(item: SocialPost) {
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
