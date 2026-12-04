package ai.saniou.thread.v2.wiring

import ai.saniou.thread.domain.model.social.CursorDirection
import ai.saniou.thread.domain.model.social.SocialIdentity
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialMedia
import ai.saniou.thread.domain.model.social.SocialMediaKind
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialRefreshReport
import ai.saniou.thread.domain.model.social.SocialSourceDescriptor
import ai.saniou.thread.domain.repository.SocialRepository
import ai.saniou.thread.v2.social.SocialQueryV2
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The production social adapter against a fake `SocialRepository`: source scope,
 * offset reads, cursor direction, failure mapping, interaction forwarding and the
 * cached parent chain.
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
    fun onePageIsARealOffsetReadWithThePagesOwnSize() = runTest {
        val repository = FakeSocialRepository(
            sources = listOf(mastodon),
            posts = listOf(post("a"), post("b"), post("c")),
        )
        val dependencies = dependencies(repository)
        val custom = DomainSocialDependenciesV2(repository, nowMs = { now })

        val page = custom.load(SocialQueryV2(limit = 2)).getOrThrow()
        assertEquals(listOf("a", "b"), page.items.map { it.id })
        assertTrue(page.hasMore)

        val second = custom.load(SocialQueryV2(offset = 2, limit = 2)).getOrThrow()
        assertEquals(listOf("c"), second.items.map { it.id })
        assertFalse(second.hasMore)

        assertEquals(
            listOf(
                Triple(null as Set<String>?, 2L, 0L),
                Triple(null, 2L, 2L),
            ),
            repository.cachedQueries,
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
        assertEquals(setOf("mastodon"), repository.cachedQueries.single().first)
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

        custom.sync(SocialQueryV2(sourceId = "mastodon", offset = 30), older = true)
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
): SocialPost = SocialPost(
    id = id,
    sourceId = sourceId,
    author = SocialIdentity(
        id = "author-1",
        displayName = "岛民甲",
        handle = "@jia@social.example",
    ),
    body = body,
    createdAtEpochMillis = 1_700_099_940_000L,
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
    var report: SocialRefreshReport = SocialRefreshReport(),
    var interactionResult: SocialPost? = null,
) : SocialRepository {
    val cachedQueries = mutableListOf<Triple<Set<String>?, Long, Long>>()
    val refreshCalls = mutableListOf<Pair<Set<String>?, CursorDirection>>()
    val interactions = mutableListOf<Triple<String, String, Pair<SocialInteraction, Boolean>>>()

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
        return posts
            .filter { sourceIds == null || it.sourceId in sourceIds }
            .drop(offset.toInt())
            .take(limit.toInt())
    }

    override suspend fun getPost(sourceId: String, postId: String): SocialPost? =
        byId[sourceId to postId]

    override suspend fun upsertSource(
        descriptor: SocialSourceDescriptor,
        accessToken: String?,
    ) = Unit

    override suspend fun removeSource(sourceId: String) = Unit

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
