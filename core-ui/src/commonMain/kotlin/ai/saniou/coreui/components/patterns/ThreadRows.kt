package ai.saniou.coreui.components.patterns

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.hoverable
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import ai.saniou.coreui.components.primitives.ThreadAvatar
import ai.saniou.coreui.components.primitives.ThreadAvatarSize
import ai.saniou.coreui.components.primitives.ThreadBadgeDot
import ai.saniou.coreui.components.primitives.ThreadBadgeTone
import ai.saniou.coreui.components.primitives.ThreadMinTouchTarget
import ai.saniou.coreui.components.primitives.ThreadSkeletonRow
import ai.saniou.coreui.components.primitives.threadFocusRing
import ai.saniou.coreui.components.primitives.threadKeyboardFocus
import ai.saniou.coreui.components.theme.ThreadSource
import ai.saniou.coreui.components.theme.ThreadTheme

/**
 * C10 ListRow: the most repeated object in the product.
 *
 * 72dp comfortable height (density-driven 56/72/88) with a 20dp phone / 24dp
 * desktop avatar, a two-line `title.row`, one `meta` line, trailing slot and
 * desktop hover actions. It is never a card: no shadow, no border, no thumbnail.
 *
 * Hover actions are revealed on pointer hover or keyboard focus, but they are
 * never the only route: pass the same commands through [trailing] (overflow menu)
 * so touch and keyboard users can reach them.
 *
 * Selected rows paint `accentSoft` and a 2dp left accent bar and expose
 * `Selected` semantics. Focus paints the 2dp keyboard ring.
 *
 * [onLongClick] is the touch route to the context menu (spec §7.1). When it is
 * null the row uses a plain click so nothing changes for callers that do not
 * offer a menu; the same commands must also exist in [trailing].
 *
 * Desktop pointer vocabulary is shared, not per page: [contextMenuItems] opens
 * on right-click (and long-press when [onLongClick] is absent), a middle click
 * opens the row in the reading pane ([onMiddleClick], default [onClick]) and
 * mouse button 4 invokes the shell's Back action from [LocalThreadBackAction].
 * [highlighted] is the roving keyboard cursor owned by the page reducer; it is
 * never a Compose focus side effect.
 */
@Composable
fun ThreadListRow(
    title: String,
    meta: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Optional rich replacement for [title].
     *
     * Search hits are the only caller today: a matched post's snippet arrives as markup with
     * `search-highlight` ranges, and it has to be the row's title (not a duplicate line under
     * a plain one) so the list keeps one text run per row. When null the plain [title] is
     * rendered exactly as before, which is why every existing call site is unaffected.
     */
    titleContent: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** Right-click / long-press menu. Empty keeps the row's old behaviour. */
    contextMenuItems: List<ThreadPopoverEntry> = emptyList(),
    /** Middle click; defaults to [onClick] so every row opens in the pane at once. */
    onMiddleClick: (() -> Unit)? = null,
    /** Roving keyboard cursor painted by the page's reducer, not by Compose focus. */
    highlighted: Boolean = false,
    avatar: (@Composable () -> Unit)? = null,
    avatarName: String? = null,
    avatarSource: ThreadSource? = null,
    /**
     * Whether the row paints the avatar it was given.
     *
     * A source that sends no portrait (A岛/NMB) passes `false`: the row reserves the avatar
     * slot so the title keeps its alignment but paints no initials disc, which would stand in
     * for an image the source never sends.
     */
    showAvatar: Boolean = true,
    badges: (@Composable RowScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    hoverActions: (@Composable RowScope.() -> Unit)? = null,
    selected: Boolean = false,
    unread: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    minHeight: Dp? = null,
    contentDescription: String? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val motion = ThreadTheme.motion
    val window = ThreadTheme.window

    val interactionSource = remember { MutableInteractionSource() }
    var focused by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val hovered by interactionSource.collectIsHoveredAsState()
    val keyboardFocus = threadKeyboardFocus(focused)
    val backAction = LocalThreadBackAction.current
    val rowHeight = minHeight ?: spacing.density.topicRowHeight
    val longPress = onLongClick ?: if (contextMenuItems.isNotEmpty()) {
        { menuOpen = true }
    } else {
        null
    }
    if (loading) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = rowHeight)
                .semantics {
                    disabled()
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                    if (contentDescription != null) this.contentDescription = contentDescription
                },
        ) {
            ThreadSkeletonRow(modifier = Modifier.fillMaxWidth())
        }
        return
    }
    val background = when {
        selected -> colors.accentSoft
        hovered && enabled -> colors.surfaceSunken
        highlighted -> colors.surfaceSunken
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    val titleColor = when {
        !enabled -> colors.inkDisabled
        unread -> colors.ink
        else -> colors.inkSecondary
    }

    ThreadPopoverMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
        items = contextMenuItems,
        // The caller's modifier stays on the row itself: pages put their testTag and
        // focusRequester there, and moving them onto this wrapper would silently detach
        // focus (a row could be "focused" by a requester the semantics tree no longer sees).
        modifier = Modifier
            .fillMaxWidth()
            .threadPointerActions(
                onSecondaryClick = if (contextMenuItems.isNotEmpty()) {
                    { menuOpen = true }
                } else {
                    null
                },
                onMiddleClick = onMiddleClick ?: onClick,
                onBackButton = backAction,
            ),
    ) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = rowHeight)
            .onFocusChanged { focused = it.isFocused }
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .then(
                if (longPress != null) {
                    Modifier.combinedClickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button,
                        onLongClick = longPress,
                        onClick = onClick,
                    )
                } else {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClick,
                    )
                },
            )
            .semantics {
                this.selected = selected
                if (highlighted) this.stateDescription = "已聚焦"
                if (contentDescription != null) this.contentDescription = contentDescription
            }
            .threadFocusRing(
                visible = keyboardFocus || highlighted,
                cornerRadius = 0.dp,
                color = colors.focusRing,
                offset = if (highlighted) 0.dp else 2.dp,
            )
            .background(background)
            .drawBehind {
                if (selected) {
                    drawRect(
                        color = colors.accent,
                        topLeft = Offset.Zero,
                        size = Size(2.dp.toPx(), size.height),
                    )
                }
            }
            .padding(
                start = spacing.s5,
                end = spacing.s5,
                top = spacing.s2,
                bottom = spacing.s2,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.gapRow),
    ) {
        if (avatar != null) {
            avatar()
        } else if (avatarName != null) {
            val avatarSize = if (window.isPhone) ThreadAvatarSize.Xs else ThreadAvatarSize.Sm
            if (showAvatar) {
                ThreadAvatar(
                    name = avatarName,
                    size = avatarSize,
                    source = avatarSource,
                )
            } else {
                Spacer(Modifier.size(avatarSize.size))
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                if (badges != null) {
                    badges()
                }
                if (titleContent != null) {
                    Box(modifier = Modifier.weight(1f)) { titleContent() }
                } else if (title.isNotBlank()) {
                    Text(
                        text = title,
                        style = typography.rowTitle,
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        // `fill = true` parks the unread dot at the column's right edge instead
                        // of letting it drift with the title length; the dot then lines up with
                        // the trailing meta every row.
                        modifier = Modifier.weight(1f),
                    )
                }
                if (unread) {
                    ThreadBadgeDot(tone = ThreadBadgeTone.Accent, size = 6.dp)
                }
            }
            Text(
                text = meta,
                style = typography.meta,
                color = if (enabled) colors.inkMuted else colors.inkDisabled,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                content = trailing,
            )
        }

        if (hoverActions != null) {
            AnimatedVisibility(
                visible = hovered || keyboardFocus,
                enter = fadeIn(motion.tweenSpec<Float>(motion.fadeMs)),
                exit = fadeOut(motion.tweenSpec<Float>(motion.fadeMs)),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                    content = hoverActions,
                )
            }
        }
    }
    }
}

/** C13 SectionHeader: `title.section`, optional count, one trailing quiet action. */
@Composable
fun ThreadSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = ThreadMinTouchTarget)
            .padding(horizontal = spacing.s5),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s3),
    ) {
        Text(
            text = title,
            style = ThreadTheme.typography.sectionTitle,
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Text(
                text = count,
                style = ThreadTheme.typography.meta,
                color = colors.inkMuted,
                maxLines = 1,
            )
        }
        action?.invoke()
    }
}

/** A 56dp tab/list divider with an optional back action and a 1dp bottom hairline. */
@Composable
fun ThreadPaneHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: String? = null,
    onBack: (() -> Unit)? = null,
    backContentDescription: String = "Back",
    showDivider: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    search: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadTheme.window.panes.headerHeight)
                .padding(horizontal = spacing.s5),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
        ) {
            if (onBack != null) {
                ai.saniou.coreui.components.primitives.ThreadIconButton(
                    contentDescription = backContentDescription,
                    onClick = onBack,
                    size = ai.saniou.coreui.components.primitives.ThreadIconButtonSize.Compact,
                ) {
                    Text(text = "‹", style = ThreadTheme.typography.sectionTitle, color = colors.ink)
                }
            }
            leading?.invoke()
            Text(
                text = title,
                style = ThreadTheme.typography.sectionTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (count != null) {
                Text(
                    text = count,
                    style = ThreadTheme.typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            search?.invoke()
            if (actions != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s1),
                    content = actions,
                )
            }
        }
        if (showDivider) {
            ai.saniou.coreui.components.primitives.ThreadDivider()
        }
    }
}

/** One breadcrumb segment; the last segment is the current title and is not clickable. */
data class ThreadBreadcrumbSegment(
    val label: String,
    val source: ThreadSource? = null,
)

/**
 * C07 Breadcrumb: source dot + segments, middle segments truncate before the
 * title. Each navigable segment is a 44dp hit target; the whole row exposes the
 * full path as its content description.
 */
@Composable
fun ThreadBreadcrumb(
    segments: List<ThreadBreadcrumbSegment>,
    onNavigate: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (segments.isEmpty()) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val window = ThreadTheme.window
    val path = segments.joinToString(separator = " › ") { it.label }
    val visible: List<Pair<Int, ThreadBreadcrumbSegment>> = when {
        window.isPhone -> listOf(segments.lastIndex to segments.last())
        window.isTablet && segments.size > 1 ->
            listOf(0 to segments.first(), segments.lastIndex to segments.last())

        else -> segments.mapIndexed { index, segment -> index to segment }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = path },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s1),
    ) {
        visible.forEachIndexed { visibleIndex, (index, segment) ->
            if (visibleIndex > 0) {
                Text(
                    text = "›",
                    style = typography.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                )
            }
            val isLast = index == segments.lastIndex
            Row(
                modifier = Modifier
                    .weight(if (isLast) 2f else 1f, fill = false)
                    .widthIn(min = if (isLast) 96.dp else 0.dp)
                    .heightIn(min = ThreadMinTouchTarget)
                    .then(
                        if (!isLast) {
                            Modifier.clickable(role = Role.Button) { onNavigate(index) }
                        } else {
                            Modifier
                        },
                    )
                    .padding(horizontal = spacing.s1),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s2),
            ) {
                if (segment.source != null) {
                    ThreadBadgeDot(
                        tone = ThreadBadgeTone.Source,
                        source = segment.source,
                        size = 8.dp,
                    )
                }
                Text(
                    text = segment.label,
                    style = if (isLast) typography.label else typography.meta,
                    color = if (isLast) colors.ink else colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
