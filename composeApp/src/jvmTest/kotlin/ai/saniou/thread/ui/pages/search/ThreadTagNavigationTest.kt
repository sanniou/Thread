package ai.saniou.thread.ui.pages.search

import kotlin.test.Test
import kotlin.test.assertEquals

/** A 标签 result is a destination now, not a re-query of the 全部 tab. */
class ThreadTagNavigationTest {

    @Test
    fun aTagResultOpensTheTagPageOnItsOwnSource() {
        var opened: Pair<String, String>? = null
        val dependencies = ThreadSearchDependencies(
            onOpenTag = { sourceId, tag -> opened = sourceId to tag },
        )
        val row = SearchRow(
            kind = SearchKind.Tag,
            sourceId = "discourse",
            key = "discourse:tag:linux",
            title = "#linux",
            excerpt = "",
            meta = "Discourse · 标签",
            avatarName = "linux",
            tag = "linux",
        )

        openRow(row, dependencies)

        assertEquals("discourse" to "linux", opened)
    }
}
