package ai.saniou.thread.feature.library

import ai.saniou.coreui.components.primitives.ThreadEmptyReason
import ai.saniou.coreui.components.primitives.ThreadEmptyState
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

const val LIBRARY_DESTINATION_TAG = "thread-library-destination"

/**
 * The Library destination body: one segmented tab strip over the three real lists
 * (spec §6.8 `[ Saved ] [ History ] [ Drafts ]`).
 *
 * The tab content is injected rather than built here, because each section owns
 * its own store and the Saved section is the existing `LibraryPane`: keeping the
 * sections as slots means switching tabs does not throw away loaded pages, and
 * this file stays a pure chrome shell.
 *
 * 稍后读 takes the slot Drafts would take: the shell has no local draft list,
 * and a tab that renders nothing would claim a feature that does not exist. A
 * section whose content was not supplied says so instead of rendering an empty
 * list that would read as "you saved nothing".
 */
@Composable
fun LibraryDestination(
    section: LibrarySection,
    onSelectSection: (LibrarySection) -> Unit,
    modifier: Modifier = Modifier,
    saved: @Composable () -> Unit,
    history: (@Composable () -> Unit)? = null,
    readLater: (@Composable () -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .testTag(LIBRARY_DESTINATION_TAG),
    ) {
        LibrarySectionTabs(section = section, onSelect = onSelectSection)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (section) {
                LibrarySection.Saved -> saved()
                LibrarySection.History -> if (history != null) {
                    history()
                } else {
                    SectionNotWired("历史")
                }

                LibrarySection.ReadLater -> if (readLater != null) {
                    readLater()
                } else {
                    SectionNotWired("稍后读")
                }
            }
        }
    }
}

@Composable
private fun SectionNotWired(title: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        ThreadEmptyState(
            reason = ThreadEmptyReason.NoContent,
            title = "${title}尚未接入",
            body = "该分页需要本地仓库绑定；当前版本没有可显示的条目。",
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
