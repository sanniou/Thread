package ai.saniou.coreui.v2.content

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 中英文空格 is a pure transform over the body source. These tests pin the two
 * halves of the contract: CJK/Latin boundaries get one space, and everything the
 * reader may copy stays byte-identical (code, URLs, tags, entities, emoticons).
 */
class BodyPanguV2Test {

    @Test
    fun cjkAndLatinRunsGetExactlyOneSpace() {
        assertEquals("中文 English 中文", insertCjkLatinSpacingV2("中文English中文"))
        assertEquals("版本 2 更新", insertCjkLatinSpacingV2("版本2更新"))
        assertEquals("A1 中文 B2", insertCjkLatinSpacingV2("A1中文B2"))
    }

    @Test
    fun existingSpacesAndEdgesAreLeftAlone() {
        assertEquals("中文 English", insertCjkLatinSpacingV2("中文 English"))
        assertEquals("English 中文", insertCjkLatinSpacingV2("English 中文"))
        assertEquals("中文", insertCjkLatinSpacingV2("中文"))
        assertEquals("", insertCjkLatinSpacingV2(""))
        // The transform never inserts a second space (existing runs are left as typed).
        assertEquals("中文  English", insertCjkLatinSpacingV2("中文  English"))
    }

    @Test
    fun fencedAndInlineCodeAreCopiedVerbatim() {
        val fenced = "说明\n```kotlin\nval 中文Value = 1\n```\n结束"
        assertEquals(
            "说明\n```kotlin\nval 中文Value = 1\n```\n结束",
            insertCjkLatinSpacingV2(fenced),
        )
        assertEquals(
            "运行 `中文Value` 即可",
            insertCjkLatinSpacingV2("运行 `中文Value` 即可"),
        )
        assertEquals(
            "`中文Value`和`A中文`",
            insertCjkLatinSpacingV2("`中文Value`和`A中文`"),
        )
    }

    @Test
    fun urlsTagsEntitiesAndEmoticonsAreOpaque() {
        assertEquals(
            "链接 https://example.com/中文Value 打开",
            insertCjkLatinSpacingV2("链接https://example.com/中文Value 打开"),
        )
        assertEquals(
            "见<a href=\"https://x.test/中文Value\">中文 Value</a>",
            insertCjkLatinSpacingV2("见<a href=\"https://x.test/中文Value\">中文Value</a>"),
        )
        assertEquals("中文&nbsp;English", insertCjkLatinSpacingV2("中文&nbsp;English"))
        // `#(...)` is a Tieba emoticon token; its name is not re-spaced.
        assertEquals("表情#(中文Value)结束", insertCjkLatinSpacingV2("表情#(中文Value)结束"))
    }

    @Test
    fun markdownLinkDestinationsStayIntact() {
        assertEquals(
            "[标题](https://example.com/中文Value)",
            insertCjkLatinSpacingV2("[标题](https://example.com/中文Value)"),
        )
    }
}
