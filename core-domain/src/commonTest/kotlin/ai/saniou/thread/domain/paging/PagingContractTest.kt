package ai.saniou.thread.domain.paging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Wave 1 纯契约测试：PageRequest / Page 校验与默认值、PagingProfile
 * 校验、JumpRequest 校验、锚点与令牌的基本语义。
 */
class PagingContractTest {

    // ---- PageRequest ----

    @Test
    fun pageRequestDefaultsToStartAnchor() {
        val request = PageRequest(limit = 20, queryFingerprint = "po:0;rev:0")

        assertEquals(PageAnchor.Start, request.anchor)
        assertEquals(20, request.limit)
        assertEquals("po:0;rev:0", request.queryFingerprint)
    }

    @Test
    fun pageRequestAcceptsAllAnchorKinds() {
        val after = PageRequest(
            anchor = PageAnchor.After(PageToken("t1")),
            limit = 10,
            queryFingerprint = "q",
        )
        val before = PageRequest(
            anchor = PageAnchor.Before(PageToken("t2")),
            limit = 10,
            queryFingerprint = "q",
        )
        val index = PageRequest(
            anchor = PageAnchor.Index(page = 1),
            limit = 10,
            queryFingerprint = "q",
        )

        assertEquals(PageToken("t1"), (after.anchor as PageAnchor.After).token)
        assertEquals(PageToken("t2"), (before.anchor as PageAnchor.Before).token)
        assertEquals(1, (index.anchor as PageAnchor.Index).page)
    }

    @Test
    fun pageRequestRejectsNonPositiveLimit() {
        assertFailsWith<IllegalArgumentException> {
            PageRequest(limit = 0, queryFingerprint = "q")
        }
        assertFailsWith<IllegalArgumentException> {
            PageRequest(limit = -5, queryFingerprint = "q")
        }
    }

    @Test
    fun pageRequestRejectsBlankFingerprint() {
        assertFailsWith<IllegalArgumentException> {
            PageRequest(limit = 10, queryFingerprint = "")
        }
        assertFailsWith<IllegalArgumentException> {
            PageRequest(limit = 10, queryFingerprint = "   ")
        }
    }

    @Test
    fun pageRequestRejectsIndexPageBelowOne() {
        assertFailsWith<IllegalArgumentException> {
            PageRequest(anchor = PageAnchor.Index(page = 0), limit = 10, queryFingerprint = "q")
        }
        assertFailsWith<IllegalArgumentException> {
            PageRequest(anchor = PageAnchor.Index(page = -2), limit = 10, queryFingerprint = "q")
        }
    }

    @Test
    fun pageRequestAcceptsIndexPageAtOne() {
        val request = PageRequest(anchor = PageAnchor.Index(page = 1), limit = 10, queryFingerprint = "q")

        assertEquals(1, (request.anchor as PageAnchor.Index).page)
    }

    // ---- Page defaults ----

    @Test
    fun pageDefaultsHasMoreFromNextToken() {
        val withNext = Page<String>(items = listOf("a"), next = PageToken("t"))
        assertTrue(withNext.hasMore)

        val withoutNext = Page<String>(items = listOf("a"), next = null)
        assertFalse(withoutNext.hasMore)
    }

    @Test
    fun pageExplicitHasMoreOverridesDefault() {
        // source 可以单独给出 hasMore（原生 API 给出总数或明确结尾时）
        val explicitFalse = Page<String>(items = listOf("a"), next = PageToken("t"), hasMore = false)
        assertFalse(explicitFalse.hasMore)

        val empty = Page<String>(items = emptyList())
        assertFalse(empty.hasMore)
        assertTrue(empty.items.isEmpty())
    }

    @Test
    fun pageDefaultsNullForTokensTotalsAndIndex() {
        val page = Page<String>(items = listOf("a"))

        assertNull(page.next)
        assertNull(page.previous)
        assertNull(page.totalItems)
        assertNull(page.totalPages)
        assertNull(page.pageIndex)
    }

    @Test
    fun pageCarriesTokensTotalsAndIndexWhenProvided() {
        val page = Page<String>(
            items = listOf("a", "b"),
            next = PageToken("next"),
            previous = PageToken("prev"),
            totalItems = 57,
            totalPages = 3,
            pageIndex = 3,
        )

        assertEquals(PageToken("next"), page.next)
        assertEquals(PageToken("prev"), page.previous)
        assertEquals(57L, page.totalItems)
        assertEquals(3L, page.totalPages)
        assertEquals(3, page.pageIndex)
        assertTrue(page.hasMore)
    }

    @Test
    fun rowCountAndPageCountAreSeparateFacts() {
        // 两个总数是不同单位：57 条与 3 页可以同时存在，也可以只声明其中一个。
        val rowsOnly = Page<String>(items = listOf("a"), totalItems = 57)
        val pagesOnly = Page<String>(items = listOf("a"), totalPages = 3)

        assertNull(rowsOnly.totalPages)
        assertNull(pagesOnly.totalItems)
    }

    // ---- PageToken / anchors ----

    @Test
    fun pageTokenEqualityIsByValue() {
        assertEquals(PageToken("abc"), PageToken("abc"))
        assertNotEquals(PageToken("abc"), PageToken("abd"))
    }

    @Test
    fun anchorIndexEqualityAndDistinctness() {
        assertEquals(PageAnchor.Index(2), PageAnchor.Index(2))
        assertNotEquals(PageAnchor.Index(2), PageAnchor.Index(3))
        assertNotEquals<PageAnchor>(PageAnchor.Start, PageAnchor.Index(1))
        assertNotEquals<PageAnchor>(
            PageAnchor.After(PageToken("t")),
            PageAnchor.Before(PageToken("t")),
        )
    }

    // ---- PagingProfile ----

    @Test
    fun pagingProfileRejectsNonPositivePageSize() {
        assertFailsWith<IllegalArgumentException> {
            PagingProfile(kind = PagingKind.NUMBERED, pageSize = 0, pageBase = 1)
        }
        assertFailsWith<IllegalArgumentException> {
            PagingProfile(kind = PagingKind.CURSOR, pageSize = -1)
        }
    }

    @Test
    fun pagingProfileRequiresZeroOrOneBaseForNumbered() {
        assertFailsWith<IllegalArgumentException> {
            PagingProfile(kind = PagingKind.NUMBERED, pageSize = 30, pageBase = null)
        }
        assertFailsWith<IllegalArgumentException> {
            PagingProfile(kind = PagingKind.NUMBERED, pageSize = 30, pageBase = 2)
        }
    }

    @Test
    fun pagingProfileRejectsBaseForNonNumberedKinds() {
        assertFailsWith<IllegalArgumentException> {
            PagingProfile(kind = PagingKind.CURSOR, pageSize = 40, pageBase = 1)
        }
        assertFailsWith<IllegalArgumentException> {
            PagingProfile(kind = PagingKind.WINDOW, pageSize = 20, pageBase = 0)
        }
    }

    @Test
    fun pagingProfileAcceptsEveryDeclaredKind() {
        val numberedZero = PagingProfile(kind = PagingKind.NUMBERED, pageSize = 30, pageBase = 0)
        val numberedOne = PagingProfile(kind = PagingKind.NUMBERED, pageSize = 30, pageBase = 1)
        val cursor = PagingProfile(kind = PagingKind.CURSOR, pageSize = 40)
        val window = PagingProfile(kind = PagingKind.WINDOW, pageSize = 20)
        val local = PagingProfile(kind = PagingKind.LOCAL_OFFSET, pageSize = 30)

        assertEquals(0, numberedZero.pageBase)
        assertEquals(1, numberedOne.pageBase)
        assertNull(cursor.pageBase)
        assertNull(window.pageBase)
        assertNull(local.pageBase)
    }

    @Test
    fun pagingProfileSupportsJumpDerivesFromJumpCapability() {
        val withJump = PagingProfile(
            kind = PagingKind.NUMBERED,
            pageSize = 30,
            pageBase = 1,
            jump = JumpCapability(JumpTarget.PAGE, JumpAccuracy.EXACT),
        )
        val withoutJump = PagingProfile(kind = PagingKind.NUMBERED, pageSize = 30, pageBase = 1)

        assertTrue(withJump.supportsJump)
        assertFalse(withoutJump.supportsJump)
    }

    // ---- JumpRequest ----

    @Test
    fun jumpRequestRejectsNonPositiveValue() {
        assertFailsWith<IllegalArgumentException> {
            JumpRequest(target = JumpTarget.PAGE, value = 0)
        }
        assertFailsWith<IllegalArgumentException> {
            JumpRequest(target = JumpTarget.POST_NUMBER, value = -1)
        }
    }

    @Test
    fun jumpRequestRequiresPostIdForPostIdTarget() {
        assertFailsWith<IllegalArgumentException> {
            JumpRequest(target = JumpTarget.POST_ID, value = 1)
        }
        assertFailsWith<IllegalArgumentException> {
            JumpRequest(target = JumpTarget.POST_ID, value = 1, postId = "  ")
        }
    }

    @Test
    fun jumpRequestAcceptsValidTargets() {
        val pageJump = JumpRequest(target = JumpTarget.PAGE, value = 3)
        val floorJump = JumpRequest(target = JumpTarget.POST_NUMBER, value = 42)
        val postIdJump = JumpRequest(target = JumpTarget.POST_ID, value = 1, postId = "p-9")

        assertEquals(3L, pageJump.value)
        assertEquals(42L, floorJump.value)
        assertEquals("p-9", postIdJump.postId)
    }
}
