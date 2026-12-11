package ai.saniou.thread.data.paging

import ai.saniou.thread.domain.model.source.SourceType
import ai.saniou.thread.domain.paging.PageAnchor
import ai.saniou.thread.domain.paging.PageRequest
import ai.saniou.thread.domain.paging.PageToken
import ai.saniou.thread.domain.paging.PagingKind
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import ai.saniou.thread.domain.paging.pagingQueryFingerprint

/**
 * 查询指纹必须确定、与组件顺序无关，并把会改变分页内容的输入都区分开。
 */
class PagingQueryFingerprintTest {

    @Test
    fun sameComponentsInAnyOrderProduceTheSameFingerprint() {
        val a = pagingQueryFingerprint("po" to false, "rev" to false)
        val b = pagingQueryFingerprint("rev" to false, "po" to false)

        assertEquals(a, b)
        assertEquals("po=0&rev=0", a)
    }

    @Test
    fun differentFilterValuesProduceDifferentFingerprints() {
        val first = pagingQueryFingerprint("po" to true, "rev" to false)
        val second = pagingQueryFingerprint("po" to false, "rev" to false)

        assertNotEquals(first, second)
        assertEquals("po=1&rev=0", first)
    }

    @Test
    fun blankAndNullComponentsAreOmittedAndAnEmptyQueryIsAll() {
        assertEquals("all", pagingQueryFingerprint())
        assertEquals("all", pagingQueryFingerprint("q" to null, "kw" to "  "))
        assertEquals("q=kotlin", pagingQueryFingerprint("q" to "kotlin", "kw" to null))
    }

    @Test
    fun tagsKeepTheirDeclaredOrderAndAreSeparated() {
        assertEquals(
            "tags=kotlin,ktor&type=post",
            pagingQueryFingerprint("type" to "post", "tags" to listOf("kotlin", "ktor")),
        )
        assertNotEquals(
            pagingQueryFingerprint("tags" to listOf("kotlin", "ktor")),
            pagingQueryFingerprint("tags" to listOf("ktor", "kotlin")),
        )
    }

    @Test
    fun separatorsInsideAValueCannotForgeAnotherComponent() {
        assertNotEquals(
            pagingQueryFingerprint("kw" to "a&po=1"),
            pagingQueryFingerprint("kw" to "a", "po" to true),
        )
    }

    @Test
    fun fingerprintCoversEveryPagingRelevantInput() {
        val base = pagingQueryFingerprint(
            "filter" to "latest",
            "sort" to "created",
            "kw" to "ktor",
            "po" to false,
            "rev" to false,
            "tags" to listOf("kotlin"),
            "cat" to "7",
            "period" to "weekly",
        )

        val variants = listOf(
            pagingQueryFingerprint(
                "filter" to "top", "sort" to "created", "kw" to "ktor", "po" to false,
                "rev" to false, "tags" to listOf("kotlin"), "cat" to "7", "period" to "weekly",
            ),
            pagingQueryFingerprint(
                "filter" to "latest", "sort" to "hot", "kw" to "ktor", "po" to false,
                "rev" to false, "tags" to listOf("kotlin"), "cat" to "7", "period" to "weekly",
            ),
            pagingQueryFingerprint(
                "filter" to "latest", "sort" to "created", "kw" to "kmp", "po" to false,
                "rev" to false, "tags" to listOf("kotlin"), "cat" to "7", "period" to "weekly",
            ),
            pagingQueryFingerprint(
                "filter" to "latest", "sort" to "created", "kw" to "ktor", "po" to true,
                "rev" to false, "tags" to listOf("kotlin"), "cat" to "7", "period" to "weekly",
            ),
            pagingQueryFingerprint(
                "filter" to "latest", "sort" to "created", "kw" to "ktor", "po" to false,
                "rev" to true, "tags" to listOf("kotlin"), "cat" to "7", "period" to "weekly",
            ),
            pagingQueryFingerprint(
                "filter" to "latest", "sort" to "created", "kw" to "ktor", "po" to false,
                "rev" to false, "tags" to listOf("ktor"), "cat" to "7", "period" to "weekly",
            ),
            pagingQueryFingerprint(
                "filter" to "latest", "sort" to "created", "kw" to "ktor", "po" to false,
                "rev" to false, "tags" to listOf("kotlin"), "cat" to "8", "period" to "weekly",
            ),
            pagingQueryFingerprint(
                "filter" to "latest", "sort" to "created", "kw" to "ktor", "po" to false,
                "rev" to false, "tags" to listOf("kotlin"), "cat" to "7", "period" to "daily",
            ),
        )

        // base 与 8 个变体互不相同：任何一个分页相关输入变化都会换指纹。
        assertEquals(9, (variants + base).toSet().size)
    }

    @Test
    fun scopingAFingerprintToASurfaceInstanceIsDeterministicAndOrderIndependent() {
        val request = PageRequest(limit = 30, queryFingerprint = "po:0;rev:0")

        assertEquals(
            pagingQueryFingerprint(request, "channel" to "7", "po" to false),
            pagingQueryFingerprint(request, "po" to false, "channel" to "7"),
        )
        assertEquals(
            "channel=7&po=0&request=po:0;rev:0",
            pagingQueryFingerprint(request, "channel" to "7", "po" to false),
        )
    }

    @Test
    fun theSameRequestOnTwoSurfaceInstancesHasDifferentFingerprints() {
        val request = PageRequest(limit = 30, queryFingerprint = "all")

        // 同一个查询、同一个 source，只是 channel 不同：令牌必须不通用。
        assertNotEquals(
            pagingQueryFingerprint(request, "channel" to "7"),
            pagingQueryFingerprint(request, "channel" to "8"),
        )
        // 没有 scope 时退回调用方指纹本身，不会被误当成带 scope 的指纹。
        assertNotEquals(
            pagingQueryFingerprint(request, "channel" to "7"),
            pagingQueryFingerprint(request),
        )
    }
}

/**
 * `NumberedPageTokens` 是页码基准的唯一换算点：令牌载荷是“下一次请求的 native 页码”。
 */
class NumberedPageTokensTest {

    private val tieba = PagingFamily.of("tieba", SourceType.TIEBA)

    @Test
    fun oneBasedSurfaceMapsStartToTheFirstNativePage() {
        val tokens = NumberedPageTokens(tieba, PagingSurfaces.FEED, "all")
        val request = PageRequest(limit = 30, queryFingerprint = "all")

        assertEquals(1, tokens.nativePageOf(request))
    }

    @Test
    fun zeroBasedSurfaceMapsStartToPageZero() {
        val discourse = PagingFamily.of("linuxdo", SourceType.DISCOURSE)
        val tokens = NumberedPageTokens(discourse, PagingSurfaces.CHANNEL, "all")
        val request = PageRequest(limit = 30, queryFingerprint = "all")

        assertEquals(0, tokens.nativePageOf(request))
    }

    @Test
    fun indexAnchorIsOneBasedForEveryPageBase() {
        val discourse = PagingFamily.of("linuxdo", SourceType.DISCOURSE)
        val zeroBased = NumberedPageTokens(discourse, PagingSurfaces.FEED, "all")
        assertEquals(
            2,
            zeroBased.nativePageOf(
                PageRequest(PageAnchor.Index(3), limit = 30, queryFingerprint = "all"),
            ),
        )

        val oneBased = NumberedPageTokens(tieba, PagingSurfaces.FEED, "all")
        assertEquals(
            3,
            oneBased.nativePageOf(
                PageRequest(PageAnchor.Index(3), limit = 30, queryFingerprint = "all"),
            ),
        )
    }

    @Test
    fun nextAndPreviousTokensCarryTheAdjacentNativePages() {
        val tokens = NumberedPageTokens(tieba, PagingSurfaces.COMMENTS, "all")
        val page = tokens.page(items = listOf("a"), nativePage = 2, hasMore = true)

        // Tieba comments are zero-based: native page 2 is display page 3.
        assertEquals(3, page.pageIndex)
        assertEquals(3, tokens.decode(requireNotNull(page.next)))
        assertEquals(1, tokens.decode(requireNotNull(page.previous)))
    }

    @Test
    fun firstPageHasNoPreviousToken() {
        val tokens = NumberedPageTokens(tieba, PagingSurfaces.COMMENTS, "all")
        val page = tokens.page(items = listOf("a"), nativePage = 0, hasMore = false)

        assertNull(page.previous)
        assertNull(page.next)
        assertEquals(1, page.pageIndex)
    }

    @Test
    fun aTokenFromAnotherQueryIsStale() {
        val tokens = NumberedPageTokens(tieba, PagingSurfaces.COMMENTS, "po:0;rev:0")
        val stale = PageToken(
            PageTokenCodec.encode(
                source = "tieba",
                surface = PagingSurfaces.COMMENTS,
                query = "po:1;rev:0",
                kind = PagingKind.NUMBERED,
                payload = buildJsonObject { put("page", 2) },
            )
        )

        assertFailsWith<StalePageToken> {
            tokens.nativePageOf(
                PageRequest(PageAnchor.After(stale), limit = 30, queryFingerprint = "po:0;rev:0"),
            )
        }
    }

    @Test
    fun aMismatchedPageSizeIsRejectedInsteadOfSilentlyReshapingThePage() {
        val tokens = NumberedPageTokens(tieba, PagingSurfaces.COMMENTS, "all")

        assertFailsWith<IllegalArgumentException> {
            tokens.nativePageOf(PageRequest(limit = 19, queryFingerprint = "all"))
        }
    }
}
