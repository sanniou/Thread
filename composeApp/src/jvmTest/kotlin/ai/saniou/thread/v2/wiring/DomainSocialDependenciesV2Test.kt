package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialConversation
import ai.saniou.thread.domain.model.social.SocialIdentity
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMedia
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.data.paging.LocalPagingQueries
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.paging.Page
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.v2.social.SocialQueryV2
import ai.saniou.thread.v2.social.SocialSourceAccountV2
import ai.saniou.thread.v2.social.SocialSourceDraftV2
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The production social adapter against a fake `SocialRepository`: source scope,
 * keyset page anchors, cursor direction, failure mapping, interaction forwarding
 * and the cached parent chain.
 */
class DomainSocialDependenciesV2Test {

    private val now = 1_700_100_000_000L
    private val mastodon = SocialSourceDescriptor("mastodon", "Mastodon 实例", "https://social.example")
    private val muted = SocialSourceDescriptor("off", "已停用", "https://off.example", enabled = false)

    @Test
    fun sourcesAreTheEnabledOnesSortedByName() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(muted, mastodon, SocialSourceDescriptor("zeta", "A 实例", "https://a.example")),
        )
        val dependencies = dependencies(repository)

        assertEquals(
            listOf("zeta", "mastodon"),
            dependencies.sources().map { it.id },
        )
    }

    @Test
    fun onePageIsARealKeysetReadWithThePagesOwnSize() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(mastodon),
            posts = listOf(post("a"), post("b"), post("c")),
        )
        val dependencies = dependencies(repository)
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val page = custom.load(SocialQueryV2(limit = 2)).getOrThrow()
        assertEquals(listOf("a", "b"), page.items.map { it.id })
        assertTrue(page.hasMore)
        val token = assertNotNull(
            page.nextToken,
            "two rows for a limit of two must carry the next token",
        )
        assertEquals(3L, page.totalItems)

        val second = custom.load(
            SocialQueryV2(anchor = PageAnchor.After(token), limit = 2),
        ).getOrThrow()
        assertEquals(listOf("c"), second.items.map { it.id })
        assertFalse(second.hasMore)
        assertNull(second.nextToken)

        assertEquals(
            listOf(PageAnchor.Start, PageAnchor.After(token)),
            repository.pageRequests.map { it.third.anchor },
        )
        assertEquals(
            listOf(2, 2),
            repository.pageRequests.map { it.third.limit },
        )
        // Both requests carry the fingerprint this adapter owns for the scope.
        assertEquals(
            listOf("all", "all"),
            repository.pageRequests.map { it.third.queryFingerprint },
        )
        // The adapter under test never refreshes on a plain read.
        assertTrue(repository.refreshCalls.isEmpty())
        assertTrue(dependencies.sources().isNotEmpty())
    }

    @Test
    fun aSourceScopeBecomesARealRepositoryFilter() = runTest {
        val repository = FakeSocialRepository(sources = listOf(mastodon))
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        custom.load(SocialQueryV2(sourceId = "mastodon")).getOrThrow()
        val request = repository.pageRequests.single()
        assertEquals(setOf("mastodon"), request.first)
        assertEquals(
            LocalPagingQueries.social("mastodon", ""),
            request.third.queryFingerprint,
        )
    }

    @Test
    fun aRowCarriesRealAuthorBodyCountsAndInteractions() = runTest {
        val media = SocialMedia(
            id = "m1",
            kind = SocialMediaKind.IMAGE,
            url = "https://social.example/m1.png",
            previewUrl = "https://social.example/m1-preview.png",
            altText = "夜景",
        )
        val repository = FakeSocialRepository(
            sources = listOf(mastodon),
            posts = listOf(
                post(
                    id = "a",
                    body = "<p>这是一条<b>真实</b>动态</p>",
                    media = listOf(media),
                    counts = mapOf(
                        SocialInteraction.LIKE to 12,
                        SocialInteraction.REPLY to 2,
                    ),
                    permitted = setOf(
                        SocialInteraction.LIKE,
                        SocialInteraction.REPLY,
                        SocialInteraction.SHARE,
                    ),
                ),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val item = custom.load(SocialQueryV2()).getOrThrow().items.single()

        assertEquals("岛民甲", item.authorName)
        assertEquals("@jia@social.example", item.authorHandle)
        assertEquals("Mastodon 实例", item.sourceName)
        assertEquals("这是一条真实动态", item.bodyText)
        assertEquals("1 分钟前", item.timeLabel)
        assertEquals("https://social.example/m1-preview.png", item.thumbnailUrl)
        assertEquals(12, item.count(SocialInteraction.LIKE))
        assertEquals(2, item.replyCount)
        // REPLY/SHARE are permitted by the post but not executable as toggles.
        assertEquals(listOf(SocialInteraction.LIKE), item.actions)
        assertEquals("https://social.example/@jia/a", item.canonicalUrl)
    }

    @Test
    fun syncRefreshesTheScopeWithTheRequestedCursorDirection() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(mastodon, muted),
            posts = listOf(post("a")),
            report = SocialRefreshReport(
                refreshedSourceIds = setOf("mastodon"),
                failures = mapOf("off" to "token 已过期"),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val result = custom.sync(SocialQueryV2(), older = false).getOrThrow()
        assertEquals(listOf("a"), result.page.items.map { it.id })
        assertEquals(setOf("mastodon"), result.refreshedSourceIds)
        assertEquals("已停用", result.failures.single().sourceName)
        assertEquals("token 已过期", result.failures.single().message)

        custom.sync(
            SocialQueryV2(sourceId = "mastodon", anchor = PageAnchor.After(PageToken("fake:0"))),
            older = true,
        )
        assertEquals(
            listOf<Pair<Set<String>?, CursorDirection>>(
                null to CursorDirection.NEWER,
                setOf("mastodon") to CursorDirection.OLDER,
            ),
            repository.refreshCalls,
        )
    }

    @Test
    fun anInteractionGoesToTheRepositoryAndReturnsTheServerPost() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(mastodon),
            posts = listOf(post("a")),
            interactionResult = post(
                id = "a",
                counts = mapOf(SocialInteraction.LIKE to 13),
                active = setOf(SocialInteraction.LIKE),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })
        val item = custom.load(SocialQueryV2()).getOrThrow().items.single()

        val updated = custom.interact(item, SocialInteraction.LIKE, true).getOrThrow()

        assertEquals(listOf(Triple("mastodon", "a", SocialInteraction.LIKE to true)), repository.interactions)
        assertEquals(13, updated.count(SocialInteraction.LIKE))
        assertTrue(updated.active(SocialInteraction.LIKE))
    }

    @Test
    fun detailWalksTheCachedParentChain() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(mastodon),
            posts = listOf(post("a", replyToId = "b")),
            byId = mapOf(
                ("mastodon" to "a") to post("a", replyToId = "b"),
                ("mastodon" to "b") to post("b", replyToId = "c"),
                ("mastodon" to "c") to post("c"),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val detail = custom.detail("mastodon", "a").getOrThrow()!!

        assertEquals("a", detail.post.id)
        assertEquals(listOf("b", "c"), detail.parents.map { it.id })
        assertTrue(repository.refreshCalls.isEmpty())
    }

    @Test
    fun anUncachedPostGetsOneRealRefreshBeforeItIsReportedMissing() = runTest {
        val repository = FakeSocialRepository(sources = listOf(mastodon))
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        assertNull(custom.detail("mastodon", "ghost").getOrThrow())
        assertEquals(
            listOf<Pair<Set<String>?, CursorDirection>>(setOf("mastodon") to CursorDirection.NEWER),
            repository.refreshCalls,
        )
    }

    @Test
    fun detailCarriesCachedRepliesWithoutDuplicatingThePostOrItsParents() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(mastodon),
            byId = mapOf(
                ("mastodon" to "a") to post("a", replyToId = "b"),
                ("mastodon" to "b") to post("b"),
            ),
            repliesByParent = mapOf(
                ("mastodon" to "a") to listOf(
                    post("r2", createdAt = now - 5_000L),
                    post("r1", createdAt = now - 10_000L),
                    post("b"),
                ),
                ("mastodon" to "r1") to listOf(post("nested")),
                // A cycle back to the post itself must not re-enter the list.
                ("mastodon" to "nested") to listOf(post("a"), post("r1")),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val detail = custom.detail("mastodon", "a").getOrThrow()!!

        assertEquals(listOf("b"), detail.parents.map { it.id })
        assertEquals(listOf("r1", "r2", "nested"), detail.replies.map { it.id })
        assertEquals(
            // Level 1 reads the post's own replies; level 2 walks each reply once.
            listOf("mastodon" to "a", "mastodon" to "r1", "mastodon" to "r2", "mastodon" to "nested"),
            repository.replyReads,
        )
    }

    @Test
    fun conversationIsSourceScopedAndMapsOnlyTheServersDescendants() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(mastodon),
            conversationResult = SocialConversation(
                postId = "a",
                ancestors = listOf(post("parent")),
                descendants = listOf(
                    post("late", createdAt = now - 1_000L),
                    post("a"),
                    post("parent"),
                    post("early", createdAt = now - 5_000L),
                    post("late", createdAt = now - 1_000L),
                ),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val replies = custom.loadConversation("mastodon", "a").getOrThrow()

        assertEquals(listOf("mastodon" to "a"), repository.conversationCalls)
        // The post itself and the ancestors are filtered; duplicates collapse; oldest first.
        assertEquals(listOf("early", "late"), replies.map { it.id })
        assertEquals("Mastodon 实例", replies.first().sourceName)
        assertTrue(repository.refreshCalls.isEmpty())
    }

    @Test
    fun aConversationFailurePropagatesInsteadOfLookingLikeNoReplies() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(mastodon),
            conversationFailure = UnsupportedOperationException("该来源不支持会话读取"),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val result = custom.loadConversation("mastodon", "a")

        assertTrue(result.isFailure)
        assertEquals("该来源不支持会话读取", result.exceptionOrNull()?.message)
    }

    @Test
    fun hostActionsForwardTheirRealDestinations() = runTest {
        val repository = FakeSocialRepository(sources = listOf(mastodon), posts = listOf(post("a")))
        val opened = mutableListOf<String>()
        val external = mutableListOf<String>()
        val copied = mutableListOf<String>()
        val shared = mutableListOf<Pair<String, String>>()
        val custom = DomainSocialDependenciesV2(
            socialRepository = repository,
            onOpenItem = { opened += it.id },
            onOpenExternal = { external += it },
            onCopy = { copied += it },
            onShare = { title, link -> shared += title to link },
            nowMs = { now },
        )

        val item = custom.load(SocialQueryV2()).getOrThrow().items.single()
        custom.openItem(item)
        custom.openExternal(item.canonicalUrl!!)
        custom.copyText(item.canonicalUrl!!)
        custom.share(item.authorName, item.canonicalUrl!!)
        custom.openExternal("")
        custom.copyText("")

        assertEquals(listOf("a"), opened)
        assertEquals(listOf("https://social.example/@jia/a"), external)
        assertEquals(listOf("https://social.example/@jia/a"), copied)
        assertEquals(listOf("岛民甲" to "https://social.example/@jia/a"), shared)
    }

    @Test
    fun sourceAccountsIncludeDisabledSourcesAndTheirRealBaseUrl() = runTest {
        val disabled = SocialSourceDescriptor("off", "B 实例", "https://off.example", enabled = false)
        val repository = FakeSocialRepository(
            sources = listOf(disabled, SocialSourceDescriptor("mastodon", "A 实例", "https://a.example")),
        )

        assertEquals(
            listOf(
                SocialSourceAccountV2("mastodon", "A 实例", "https://a.example", enabled = true),
                SocialSourceAccountV2("off", "B 实例", "https://off.example", enabled = false),
            ),
            dependencies(repository).sourceAccounts(),
        )
    }

    @Test
    fun aNewSourceGetsTheLegacyHostSlugAndANormalizedUrl() = runTest {
        val repository = FakeSocialRepository()
        val custom = DomainSocialDependenciesV2(repository, nowMs = { 1_700_100_000_123L })

        val account = custom.saveSource(
            SocialSourceDraftV2(
                displayName = "  实例  ",
                baseUrl = " HTTPS://Social.Example/ ",
                accessToken = " token-1 ",
            ),
        ).getOrThrow()

        assertEquals("social-example", account.id)
        assertEquals("实例", account.name)
        assertEquals("https://Social.Example", account.baseUrl)
        assertTrue(account.enabled)
        val expected: List<Pair<SocialSourceDescriptor, String?>> = listOf(
            SocialSourceDescriptor(
                "social-example",
                "实例",
                "https://Social.Example",
                enabled = true,
            ) to "token-1",
        )
        assertEquals(expected, repository.upserts)
    }

    @Test
    fun aSecondSourceOnTheSameHostGetsACollisionSuffix() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(
                SocialSourceDescriptor("social-example", "First", "https://social.example"),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { 1_700_100_000_123L })

        val account = custom.saveSource(
            SocialSourceDraftV2(
                displayName = "Second",
                baseUrl = "https://social.example/other",
                accessToken = "token-2",
            ),
        ).getOrThrow()

        assertEquals("social-example-000123", account.id)
        assertEquals("social-example-000123", repository.upserts.single().first.id)
    }

    @Test
    fun aOneCharacterHostSlugKeepsTheDescriptorMinimumLength() = runTest {
        val repository = FakeSocialRepository()
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val account = custom.saveSource(
            SocialSourceDraftV2(
                displayName = "短主机",
                baseUrl = "http://a",
                accessToken = "token",
            ),
        ).getOrThrow()

        assertEquals("a-social", account.id)
    }

    @Test
    fun aShortHostSlugDoesNotOverwriteAnExistingSuffixedId() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(
                SocialSourceDescriptor("a-social", "已有来源", "https://existing.example"),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { 1_700_100_000_123L })

        val account = custom.saveSource(
            SocialSourceDraftV2(
                displayName = "短主机",
                baseUrl = "http://a",
                accessToken = "token",
            ),
        ).getOrThrow()

        assertEquals("a-000123", account.id)
        assertEquals(2, repository.sources.size)
    }

    @Test
    fun invalidDraftsAreRejectedBeforeTheRepositoryIsTouched() = runTest {
        val repository = FakeSocialRepository()
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })
        val cases = listOf(
            SocialSourceDraftV2(displayName = " ", baseUrl = "https://a.example", accessToken = "t")
                to "请填写来源名称",
            SocialSourceDraftV2(displayName = "x", baseUrl = "ftp://a.example", accessToken = "t")
                to "服务器地址",
            SocialSourceDraftV2(displayName = "x", baseUrl = "https://", accessToken = "t")
                to "服务器地址",
            SocialSourceDraftV2(displayName = "x", baseUrl = "https://a.example", accessToken = " ")
                to "访问令牌",
        )

        cases.forEach { (draft, expected) ->
            val error = custom.saveSource(draft).exceptionOrNull()
            assertTrue(error?.message?.contains(expected) == true, "expected $expected in ${error?.message}")
        }
        assertTrue(repository.upserts.isEmpty())
    }

    @Test
    fun addingAnAlreadyConfiguredServerReusesItsStableId() = runTest {
        val repository = FakeSocialRepository(sources = listOf(mastodon))
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val account = custom.saveSource(
            SocialSourceDraftV2(
                displayName = "改名后的实例",
                baseUrl = "https://social.example/",
                accessToken = "new-token",
            ),
        ).getOrThrow()

        assertEquals("mastodon", account.id)
        assertEquals("改名后的实例", account.name)
        assertTrue(account.enabled)
        assertEquals(1, repository.sources.size)
        assertEquals("mastodon", repository.upserts.single().first.id)
        assertEquals("new-token", repository.upserts.single().second)
    }

    @Test
    fun editingWithABlankTokenKeepsTheStoredTokenAndPreservesEnabledState() = runTest {
        val disabled = SocialSourceDescriptor("mastodon", "Old", "https://social.example", enabled = false)
        val repository = FakeSocialRepository(sources = listOf(disabled))
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val account = custom.saveSource(
            SocialSourceDraftV2(
                id = "mastodon",
                displayName = " New ",
                baseUrl = "https://social.example/",
                accessToken = "",
            ),
        ).getOrThrow()

        assertEquals("New", account.name)
        assertFalse(account.enabled)
        // null is the repository's "keep the stored token" signal.
        assertEquals(null, repository.upserts.single().second)

        custom.saveSource(
            SocialSourceDraftV2(
                id = "mastodon",
                displayName = "New",
                baseUrl = "https://social.example",
                accessToken = " fresh ",
            ),
        ).getOrThrow()
        assertEquals("fresh", repository.upserts.last().second)
    }

    @Test
    fun editingAnUnknownSourceFailsWithoutAWrite() = runTest {
        val repository = FakeSocialRepository()
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val error = custom.saveSource(
            SocialSourceDraftV2(
                id = "missing",
                displayName = "Missing",
                baseUrl = "https://social.example",
                accessToken = "",
            ),
        ).exceptionOrNull()

        assertTrue(error?.message?.contains("来源不存在") == true)
        assertTrue(repository.upserts.isEmpty())
    }

    @Test
    fun editingOntoAnotherConfiguredServerIsRejected() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(
                mastodon,
                SocialSourceDescriptor("another", "另一个实例", "https://another.example"),
            ),
        )
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val error = custom.saveSource(
            SocialSourceDraftV2(
                id = "mastodon",
                displayName = "Mastodon 实例",
                baseUrl = "https://another.example",
                accessToken = "",
            ),
        ).exceptionOrNull()

        assertTrue(error?.message?.contains("该服务器已添加：另一个实例") == true)
        assertTrue(repository.upserts.isEmpty())
    }

    @Test
    fun togglingWritesEnabledStateWithoutATokenAndSurfacesFailures() = runTest {
        val repository = FakeSocialRepository(sources = listOf(mastodon))
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        custom.setSourceEnabled("mastodon", false).getOrThrow()

        assertEquals(mastodon.copy(enabled = false) to null, repository.upserts.single())
        assertFalse(repository.sources.single().enabled)
        assertTrue(custom.setSourceEnabled("missing", true).isFailure)

        repository.upsertFailure = IllegalStateException("database locked")
        assertEquals(
            "database locked",
            custom.setSourceEnabled("mastodon", true).exceptionOrNull()?.message,
        )
    }

    @Test
    fun removingDeletesThroughTheRepositoryAndSurfacesFailures() = runTest {
        val repository = FakeSocialRepository(sources = listOf(mastodon))
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        custom.removeSource("mastodon").getOrThrow()
        assertEquals(listOf("mastodon"), repository.removals)
        assertTrue(repository.sources.isEmpty())

        repository.removeFailure = IllegalStateException("still referenced")
        assertEquals(
            "still referenced",
            custom.removeSource("mastodon").exceptionOrNull()?.message,
        )
    }
}

private fun dependencies(repository: SocialRepository): DomainSocialDependenciesV2 =
    DomainSocialDependenciesV2(repository, nowMs = { 1_700_100_000_000L })

internal fun post(
    id: String,
    sourceId: String = "mastodon",
    body: String = "<p>正文 $id</p>",
    media: List<SocialMedia> = emptyList(),
    counts: Map<SocialInteraction, Long> = mapOf(SocialInteraction.LIKE to 3),
    permitted: Set<SocialInteraction> = setOf(SocialInteraction.LIKE, SocialInteraction.REPOST),
    active: Set<SocialInteraction> = emptySet(),
    replyToId: String? = null,
    canonicalUrl: String? = null,
    createdAt: Long = 1_700_099_940_000L,
): SocialPost = SocialPost(
    id = id,
    sourceId = sourceId,
    author = SocialIdentity(
        id = "author-1",
        displayName = "岛民甲",
        handle = "@jia@social.example",
    ),
    body = body,
    createdAtEpochMillis = createdAt,
    media = media,
    interactionCounts = counts,
    permittedInteractions = permitted,
    activeInteractions = active,
    canonicalUrl = canonicalUrl ?: "https://social.example/@jia/$id",
    replyToId = replyToId,
)

internal class FakeSocialRepository(
    var sources: List<SocialSourceDescriptor> = emptyList(),
    var posts: List<SocialPost> = emptyList(),
    var byId: Map<Pair<String, String>, SocialPost> = emptyMap(),
    /** parent key -> cached replies, in whatever order the caller supplied. */
    var repliesByParent: Map<Pair<String, String>, List<SocialPost>> = emptyMap(),
    var conversationResult: SocialConversation? = null,
    var conversationFailure: Throwable? = null,
    var report: SocialRefreshReport = SocialRefreshReport(),
    var interactionResult: SocialPost? = null,
    var upsertFailure: Throwable? = null,
    var removeFailure: Throwable? = null,
) : SocialRepository {
    val cachedQueries = mutableListOf<Triple<Set<String>?, Long, Long>>()
    val pageRequests = mutableListOf<Triple<Set<String>?, String, PageRequest>>()
    val refreshCalls = mutableListOf<Pair<Set<String>?, CursorDirection>>()
    val interactions = mutableListOf<Triple<String, String, Pair<SocialInteraction, Boolean>>>()
    val upserts = mutableListOf<Pair<SocialSourceDescriptor, String?>>()
    val removals = mutableListOf<String>()
    val replyReads = mutableListOf<Pair<String, String>>()
    val conversationCalls = mutableListOf<Pair<String, String>>()

    override fun observeSources(): Flow<List<SocialSourceDescriptor>> = flowOf(sources)

    override suspend fun getSources(): List<SocialSourceDescriptor> = sources

    override fun getTimeline(
        sourceIds: Set<String>?,
        query: String,
    ): Flow<PagingData<SocialPost>> = flowOf(PagingData.empty())

    override suspend fun getCachedPosts(
        sourceIds: Set<String>?,
        limit: Long,
        offset: Long,
    ): List<SocialPost> {
        cachedQueries += Triple(sourceIds, limit, offset)
        return scopedPosts(sourceIds).drop(offset.toInt()).take(limit.toInt())
    }

    /**
     * Keyset-shaped fake: the token is the fake's own `fake:<index>` position and
     * the adapter never parses it. The recorded request lets a test assert the
     * anchored page and the shared fingerprint.
     */
    override suspend fun getCachedPostsPage(
        sourceIds: Set<String>?,
        query: String,
        request: PageRequest,
    ): Result<Page<SocialPost>> {
        pageRequests += Triple(sourceIds, query, request)
        val scoped = scopedPosts(sourceIds)
        val start = when (val anchor = request.anchor) {
            PageAnchor.Start -> 0
            is PageAnchor.After -> anchor.token.value.removePrefix("fake:").toIntOrNull()
                ?: return Result.failure(IllegalStateException("bad fake token"))

            is PageAnchor.Before, is PageAnchor.Index ->
                return Result.failure(IllegalArgumentException("fake is forward-only"))
        }
        val items = scoped.drop(start).take(request.limit)
        val next = (start + items.size).takeIf { it < scoped.size }?.let { PageToken("fake:$it") }
        return Result.success(
            Page(
                items = items,
                next = next,
                hasMore = next != null,
                totalItems = scoped.size.toLong(),
            ),
        )
    }

    private fun scopedPosts(sourceIds: Set<String>?): List<SocialPost> {
        val enabledIds = sources.filter { it.enabled }.mapTo(HashSet()) { it.id }
        return posts.filter { post ->
            if (sourceIds == null) post.sourceId in enabledIds else post.sourceId in sourceIds
        }
    }

    override suspend fun getPost(sourceId: String, postId: String): SocialPost? =
        byId[sourceId to postId]

    override suspend fun getReplies(sourceId: String, parentId: String): List<SocialPost> {
        replyReads += sourceId to parentId
        return repliesByParent[sourceId to parentId].orEmpty()
    }

    override suspend fun conversation(
        sourceId: String,
        postId: String,
    ): Result<SocialConversation> {
        conversationCalls += sourceId to postId
        conversationFailure?.let { return Result.failure(it) }
        return conversationResult
            ?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException("没有配置会话结果"))
    }

    override suspend fun upsertSource(
        descriptor: SocialSourceDescriptor,
        accessToken: String?,
    ) {
        upsertFailure?.let { throw it }
        upserts += descriptor to accessToken
        sources = sources.filterNot { it.id == descriptor.id } + descriptor
    }

    override suspend fun removeSource(sourceId: String) {
        removeFailure?.let { throw it }
        removals += sourceId
        sources = sources.filterNot { it.id == sourceId }
    }

    override suspend fun refresh(
        sourceIds: Set<String>?,
        direction: CursorDirection,
    ): SocialRefreshReport {
        refreshCalls += sourceIds to direction
        return report
    }

    override suspend fun interact(
        sourceId: String,
        postId: String,
        interaction: SocialInteraction,
        enabled: Boolean,
    ): Result<SocialPost> {
        interactions += Triple(sourceId, postId, interaction to enabled)
        return interactionResult
            ?.let { Result.success(it) }
            ?: Result.failure(IllegalStateException("没有配置互动结果"))
    }
}
