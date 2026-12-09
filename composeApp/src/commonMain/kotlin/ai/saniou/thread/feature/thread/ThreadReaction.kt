package ai.saniou.thread.feature.thread

import ai.saniou.coreui.components.patterns.ThreadPopoverEntry
import ai.saniou.coreui.components.patterns.ThreadPopoverMenu
import ai.saniou.coreui.components.primitives.ThreadButton
import ai.saniou.coreui.components.primitives.ThreadButtonSize
import ai.saniou.coreui.components.primitives.ThreadButtonVariant
import ai.saniou.coreui.components.primitives.ThreadChip
import ai.saniou.coreui.components.primitives.ThreadDivider
import ai.saniou.coreui.components.primitives.ThreadIconButton
import ai.saniou.coreui.components.primitives.ThreadIconButtonSize
import ai.saniou.coreui.components.primitives.ThreadSpinner
import ai.saniou.coreui.components.theme.ThreadTheme
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Compact count label for the post bar: `9999`, `1.2万`, `3亿`.
 *
 * The rows use the existing `compactCountLabel` (`1.2k`) for feed metadata; this one is the
 * Chinese short form the post bar asks for. It is pure integer arithmetic, so it is identical
 * on every platform and needs no locale/formatting dependency.
 */
internal fun compactPostCount(count: Long): String {
    val value = count.coerceAtLeast(0L)
    return when {
        value < 10_000L -> value.toString()
        value < 100_000_000L -> shortUnit(value, 10_000L, "万")
        else -> shortUnit(value, 100_000_000L, "亿")
    }
}

private fun shortUnit(value: Long, unit: Long, suffix: String): String {
    val whole = value / unit
    val tenth = (value % unit) / (unit / 10)
    return if (tenth == 0L) "$whole$suffix" else "$whole.$tenth$suffix"
}

/**
 * C27 reaction bar: existing reactions as count chips plus one palette entry.
 *
 * The palette is never hardcoded: [availableReactions] comes from the topic payload's
 * `valid_reactions`, which `discourse-reactions` only serializes when the plugin is enabled.
 * Empty means "this site has no reaction plugin", and the whole row disappears instead of
 * showing a button that cannot work.
 *
 * Three routes, matching the reference action bar:
 * - tap a chip: toggle that reaction (the same call adds and removes);
 * - long-press a chip: open the who-reacted panel (real `reactions-users.json` rows);
 * - tap “＋” / hover it for 300ms: open the palette for a reaction the post does not have yet.
 */
@Composable
internal fun ReactionBar(
    post: ThreadPost,
    availableReactions: List<String>,
    paletteOpen: Boolean,
    usersState: ThreadReactionUsersState,
    onEvent: (ThreadEvent) -> Unit,
) {
    if (availableReactions.isEmpty()) return
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    val colors = ThreadTheme.colors
    val missing = availableReactions.filter { id -> post.reactions.none { it.id == id } }
    // Local fallback keeps the hover contract working for hosts that do not feed reducer
    // state back (previews, hover tests); the reducer flag wins when it is set.
    var localOpen by remember(post.id) { mutableStateOf(false) }
    val open = paletteOpen || localOpen
    // Desktop contract: hover the "+" for 300ms and the palette opens (reference
    // post_action_bar.dart:220-243). Click remains the primary/touch route, so a
    // reader without a pointer is never blocked by a hover timer.
    val paletteHover = remember { MutableInteractionSource() }
    val hovered by paletteHover.collectIsHoveredAsState()
    LaunchedEffect(hovered, missing.size, open) {
        if (!hovered || missing.isEmpty() || open) return@LaunchedEffect
        delay(REACTION_HOVER_DELAY_MS)
        localOpen = true
        onEvent(ThreadEvent.OpenReactionPalette(post.id))
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        ) {
            post.reactions.forEach { reaction ->
                val mine = post.myReaction == reaction.id
                ThreadChip(
                    label = "${reactionGlyph(reaction.id)} ${compactPostCount(reaction.count)}",
                    selected = mine,
                    onClick = { onEvent(ThreadEvent.ToggleReaction(post.id, reaction.id)) },
                    modifier = Modifier.testTag("reaction-${post.id}-${reaction.id}"),
                    // Tap remains the toggle; the long press opens the readers.
                    onLongClick = { onEvent(ThreadEvent.OpenReactionUsers(post.id)) },
                )
            }
            Spacer(Modifier.weight(1f))
            if (missing.isNotEmpty()) {
                ThreadPopoverMenu(
                    expanded = open,
                    onDismissRequest = {
                        localOpen = false
                        onEvent(ThreadEvent.DismissReactionPalette)
                    },
                    items = missing.map { id ->
                        ThreadPopoverEntry.Item(
                            label = "${reactionGlyph(id)}  ${reactionLabel(id)}",
                            onClick = {
                                localOpen = false
                                onEvent(ThreadEvent.DismissReactionPalette)
                                onEvent(ThreadEvent.ToggleReaction(post.id, id))
                            },
                        )
                    },
                    anchor = {
                        ThreadIconButton(
                            contentDescription = "添加回应",
                            onClick = {
                                localOpen = true
                                onEvent(ThreadEvent.OpenReactionPalette(post.id))
                            },
                            size = ThreadIconButtonSize.Compact,
                            modifier = Modifier
                                .testTag("reaction-palette-${post.id}")
                                .hoverable(interactionSource = paletteHover),
                        ) { Text("☺+", style = typography.label, color = colors.inkSecondary) }
                    },
                )
            }
        }
        if (usersState.targetPostId == post.id) {
            ReactionUsersPanel(post = post, state = usersState, onEvent = onEvent)
        }
    }
}

/**
 * Who-reacted panel: one row per reaction group, with the server's total and the readers the
 * plugin returned. It never prints the visible rows as the total: `count` is authoritative.
 */
@Composable
private fun ReactionUsersPanel(
    post: ThreadPost,
    state: ThreadReactionUsersState,
    onEvent: (ThreadEvent) -> Unit,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    val typography = ThreadTheme.typography
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.s2)
            .testTag("reaction-users-${post.id}"),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ThreadDivider()
        when {
            state.loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                ThreadSpinner(size = 16.dp)
                Text("正在加载回应人…", style = typography.meta, color = colors.inkMuted)
            }

            state.error != null -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                Text(state.error, style = typography.meta, color = colors.danger)
                ThreadButton(
                    onClick = { onEvent(ThreadEvent.OpenReactionUsers(post.id)) },
                    text = "重试",
                    variant = ThreadButtonVariant.Quiet,
                    size = ThreadButtonSize.Compact,
                )
            }

            state.groups.isEmpty() -> Text(
                "还没有人回应",
                style = typography.meta,
                color = colors.inkMuted,
            )

            else -> state.groups.forEach { group ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s2),
                ) {
                    Text(
                        "${reactionGlyph(group.id)} ${compactPostCount(group.count)}",
                        style = typography.label,
                        color = colors.inkSecondary,
                    )
                    Text(
                        group.users.joinToString("、") { it.name ?: it.username }
                            .ifBlank { "服务端未返回名单" },
                        style = typography.meta,
                        color = colors.inkMuted,
                    )
                }
            }
        }
    }
}

/**
 * Shortcode glyph for the reaction ids Discourse ships (`discourse_reactions_enabled_reactions`
 * defaults to `+1|laughing|open_mouth|clap|confetti_ball|hugs`, with `heart` as the like
 * reaction). Unknown ids fall back to `:shortcode:` rather than a wrong emoji.
 */
internal fun reactionGlyph(id: String): String = REACTION_GLYPHS[id] ?: ":$id:"

private fun reactionLabel(id: String): String = REACTION_LABELS[id] ?: id

/** Hover dwell before the reaction palette opens (reference: 300ms). */
private const val REACTION_HOVER_DELAY_MS = 300L

private val REACTION_GLYPHS: Map<String, String> = mapOf(
    "heart" to "♥",
    "+1" to "👍",
    "-1" to "👎",
    "laughing" to "😄",
    "open_mouth" to "😮",
    "clap" to "👏",
    "confetti_ball" to "🎊",
    "hugs" to "🤗",
    "tada" to "🎉",
    "eyes" to "👀",
    "rocket" to "🚀",
    "thinking" to "🤔",
    "sob" to "😭",
    "fire" to "🔥",
    "100" to "💯",
)

private val REACTION_LABELS: Map<String, String> = mapOf(
    "heart" to "喜欢",
    "+1" to "赞",
    "-1" to "踩",
    "laughing" to "好笑",
    "open_mouth" to "惊讶",
    "clap" to "鼓掌",
    "confetti_ball" to "撒花",
    "hugs" to "拥抱",
    "eyes" to "围观",
    "rocket" to "火箭",
    "thinking" to "思考",
    "sob" to "大哭",
    "fire" to "火",
)
