package ai.saniou.thread.ui.pages.library

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadPaneHeader
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Test tags of the shelf chrome, so text duplicated in the header cannot confuse a probe. */
object ThreadLibraryTestTags {
    const val Rail = "thread-library-rail"

    fun railRow(sectionId: String): String = "thread-library-rail-$sectionId"
}

/** The shelf's three local stores; the rail order matches the board. */
internal enum class LibrarySection(
    val label: String,
    val id: String,
    val icon: ThreadIconName,
) {
    History("历史", "history", ThreadIconName.Library),
    ReadLater("稍后读", "read-later", ThreadIconName.Bookmark),
    Drafts("草稿箱", "drafts", ThreadIconName.Comment),
    Subscription("订阅", "subscription", ThreadIconName.Feed),
}

/**
 * Settings-style section rail (历史 / 稍后读 / 草稿箱), each row carrying the real stored
 * count when the section has reported one.
 *
 * [counts] is keyed by [LibrarySection]; an absent key means the count is not known yet
 * (first page still loading) and the row shows no number instead of a zero it did not read.
 */
@Composable
internal fun LibrarySectionRail(
    selected: LibrarySection,
    counts: Map<LibrarySection, Long>,
    onSelect: (LibrarySection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = modifier
            .testTag(ThreadLibraryTestTags.Rail)
            .width(232.dp)
            .fillMaxHeight()
            .padding(spacing.s12),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(
            "书架",
            style = typography.title.copy(color = colors.ink),
            modifier = Modifier.padding(horizontal = spacing.s12, vertical = spacing.s12),
        )
        LibrarySection.entries.forEach { section ->
            LibraryRailRow(
                section = section,
                selected = section == selected,
                count = counts[section],
                onClick = { onSelect(section) },
            )
        }
    }
}

@Composable
private fun LibraryRailRow(
    section: LibrarySection,
    selected: Boolean,
    count: Long?,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ThreadTheme.radius.md))
            .background(if (selected) colors.accentSoft else Color.Transparent)
            .testTag(ThreadLibraryTestTags.railRow(section.id))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = spacing.s12, vertical = spacing.s8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        ThreadIcon(
            name = section.icon,
            size = 18.dp,
            tint = if (selected) colors.accent else colors.inkSecondary,
        )
        BasicText(
            section.label,
            style = typography.body.copy(
                color = if (selected) colors.accent else colors.ink,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            BasicText(
                text = count.toString(),
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

/**
 * Content header of one shelf section: the section name plus the same real total the
 * rail shows. [count] is null while the first page has not reported `totalItems`.
 */
@Composable
internal fun LibrarySectionHeader(section: LibrarySection, count: Long?) {
    ThreadPaneHeader(
        title = section.label,
        subtitle = count?.let { "$it 条" },
    )
}
