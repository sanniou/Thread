package ai.saniou.thread.feature.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * C28 FloorRail (desktop only): 64dp tick column with the current floor on top
 * and the total at the bottom. Ticks are sampled for long threads so the rail
 * never becomes a second scrollbar; clicking a tick jumps to that post.
 */
@Composable
internal fun ThreadFloorRail(
    state: ThreadState,
    onEvent: (ThreadEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val posts = state.posts
    if (posts.isEmpty()) return
    val current = state.focusPostId?.let { id -> posts.firstOrNull { it.id == id } }
        ?: state.posts.first()
    val sampled = if (posts.size <= MAX_TICKS) {
        posts
    } else {
        (0 until MAX_TICKS).map { index ->
            posts[(index * (posts.size - 1) / (MAX_TICKS - 1)).coerceIn(0, posts.lastIndex)]
        }.distinctBy { it.id }
    }

    Column(
        modifier = modifier
            .width(64.dp)
            .fillMaxHeight()
            .padding(vertical = spacing.s3),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        Text(
            // A no-floor source labels posts `No.<id>`; that reference cannot fit the 64dp
            // column and would clip. Show the page index instead (the same position the
            // counter reports); the full reference stays in each tick's talkback label.
            text = if (state.dialect.identity == ai.saniou.thread.feature.dialect.PostIdentity.ThreadNo) {
                state.pageIndex?.toString() ?: "1"
            } else {
                state.identityLabel(current) ?: "1"
            },
            style = typography.numeric,
            color = colors.accent,
            maxLines = 1,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.s1),
        ) {
            sampled.forEach { post ->
                val label = state.identityLabel(post) ?: return@forEach
                val active = post.id == current.id
                val floor = post.floor?.takeIf { it > 0 }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 18.dp)
                        .clickable(role = Role.Button) {
                            // A post with no ordinal floor is already loaded: reveal it instead
                            // of sending its 8-digit id to a floor/page jump.
                            if (floor != null) {
                                onEvent(ThreadEvent.JumpToFloor(floor.toString()))
                            } else {
                                onEvent(ThreadEvent.RevealPost(post.id))
                            }
                        }
                        .semantics { contentDescription = "跳到 $label" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .width(if (active) 24.dp else 8.dp)
                            .height(2.dp)
                            .background(if (active) colors.accent else colors.lineStrong),
                    )
                }
            }
        }
        Text(
            text = if (state.dialect.identity == ai.saniou.thread.feature.dialect.PostIdentity.ThreadNo) {
                state.totalPages?.toString().orEmpty()
            } else {
                state.totalFloors?.toString().orEmpty()
            },
            style = typography.micro,
            color = colors.inkMuted,
            maxLines = 1,
        )
    }
}

private const val MAX_TICKS = 24
