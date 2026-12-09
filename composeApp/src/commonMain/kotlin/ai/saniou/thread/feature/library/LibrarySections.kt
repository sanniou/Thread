package ai.saniou.thread.feature.library

import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.primitives.ThreadSegmentedTabs
import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

const val LIBRARY_SECTIONS_TAG = "thread-library-sections"

/**
 * The Library destination's three tabs (spec §6.8 `[ Saved ] [ History ] [ Drafts ]`).
 *
 * `Drafts` is not a tab here: the shell has no local draft list, and a tab that
 * renders nothing would claim a feature that does not exist. 稍后读 takes its slot
 * because it is a real, persisted list.
 */
enum class LibrarySection(val label: String, val routeName: String) {
    Saved("收藏", "library"),
    History("历史", "history"),
    ReadLater("稍后读", "read-later"),
    ;

    companion object {
        /**
         * Section named by a route inside the Library destination. An unknown route
         * (a detail route, the destination root) falls back to 收藏.
         */
        fun fromRouteName(name: String?): LibrarySection =
            entries.firstOrNull { it.routeName == name } ?: Saved
    }
}

/** Segmented tab switch shared by the three Library sections. */
@Composable
fun LibrarySectionTabs(
    section: LibrarySection,
    onSelect: (LibrarySection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.s5, vertical = spacing.s2)
            .testTag(LIBRARY_SECTIONS_TAG),
    ) {
        ThreadSegmentedTabs(
            options = LibrarySection.entries,
            selected = section,
            onSelect = onSelect,
            label = { it.label },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Desktop reading-pane body for a Library *tab* route.
 *
 * History and 稍后读 live in the list pane, so the reading pane has no target to
 * show. It says so instead of rendering a pending page or an empty article.
 */
@Composable
fun LibrarySectionReadingHint(section: LibrarySection) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = "${section.label}在左侧列表中显示",
            body = "选择左侧的一条记录即可打开对应的帖子或文章。",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
