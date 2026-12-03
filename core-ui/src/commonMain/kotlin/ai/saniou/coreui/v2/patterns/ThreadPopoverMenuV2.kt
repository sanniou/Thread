package ai.saniou.coreui.v2.patterns

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import ai.saniou.coreui.v2.primitives.ThreadDivider
import ai.saniou.coreui.v2.primitives.ThreadSurface
import ai.saniou.coreui.v2.primitives.ThreadMinTouchTargetV2
import ai.saniou.coreui.v2.theme.ThreadElevationLevelV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/** One command in a [ThreadPopoverMenu]. */
sealed interface ThreadPopoverEntryV2 {
    @Immutable
    data class Item(
        val label: String,
        val onClick: () -> Unit,
        val icon: ImageVector? = null,
        val shortcut: String? = null,
        val enabled: Boolean = true,
        val destructive: Boolean = false,
    ) : ThreadPopoverEntryV2

    data object Divider : ThreadPopoverEntryV2
}

/**
 * C43 PopoverMenu: 320 max width, 8dp radius, e1, 44dp rows.
 *
 * Anchored below [anchor] with 8dp gap, flips above when there is no room.
 * Keyboard: ArrowUp/Down, Home/End, Enter, Esc and type-ahead. On touch with more
 * than six items it becomes a full-width bottom sheet (phone only).
 *
 * The anchor is part of this component so positioning is deterministic and no
 * caller has to hand-roll popup coordinates.
 */
@Composable
fun ThreadPopoverMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<ThreadPopoverEntryV2>,
    modifier: Modifier = Modifier,
    anchor: @Composable () -> Unit,
) {
    val window = ThreadThemeV2.window
    val spacing = ThreadThemeV2.spacing
    val density = LocalDensity.current
    val asSheet = window.isPhone && items.count { it is ThreadPopoverEntryV2.Item } > 6
    val gapPx = with(density) { spacing.s3.roundToPx() }
    val marginPx = with(density) { spacing.s3.roundToPx() }
    val positionProvider = remember(gapPx, marginPx, asSheet) {
        if (asSheet) {
            ThreadBottomPositionProvider()
        } else {
            ThreadDropdownPositionProvider(gapPx = gapPx, marginPx = marginPx)
        }
    }

    Box(modifier = modifier) {
        anchor()
        if (expanded) {
            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = onDismissRequest,
                properties = PopupProperties(
                    focusable = true,
                    dismissOnBackPress = true,
                    dismissOnClickOutside = true,
                ),
            ) {
                ThreadPopoverSurface(
                    items = items,
                    onDismissRequest = onDismissRequest,
                    modifier = if (asSheet) {
                        Modifier.width(window.width)
                    } else {
                        Modifier.widthIn(max = 320.dp)
                    },
                    asSheet = asSheet,
                )
            }
        }
    }
}

@Composable
private fun ThreadPopoverSurface(
    items: List<ThreadPopoverEntryV2>,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    asSheet: Boolean,
) {
    val colors = ThreadThemeV2.colors
    val typography = ThreadThemeV2.typography
    val spacing = ThreadThemeV2.spacing
    val shape = if (asSheet) {
        RoundedCornerShape(topStart = ThreadThemeV2.radii.lg, topEnd = ThreadThemeV2.radii.lg)
    } else {
        RoundedCornerShape(ThreadThemeV2.radii.sm)
    }
    val enabledIndices = items.mapIndexedNotNull { index, entry ->
        if (entry is ThreadPopoverEntryV2.Item && entry.enabled) index else null
    }
    var activeIndex by remember(items) { mutableIntStateOf(enabledIndices.firstOrNull() ?: -1) }
    var typed by remember(items) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    ThreadSurface(
        modifier = modifier
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        onDismissRequest()
                        true
                    }

                    Key.DirectionDown -> {
                        activeIndex = threadNextEnabledIndex(enabledIndices, activeIndex, forward = true)
                        true
                    }

                    Key.DirectionUp -> {
                        activeIndex = threadNextEnabledIndex(enabledIndices, activeIndex, forward = false)
                        true
                    }

                    Key.MoveHome -> {
                        activeIndex = enabledIndices.firstOrNull() ?: -1
                        true
                    }

                    Key.MoveEnd -> {
                        activeIndex = enabledIndices.lastOrNull() ?: -1
                        true
                    }

                    Key.Enter, Key.NumPadEnter -> {
                        val item = items.getOrNull(activeIndex) as? ThreadPopoverEntryV2.Item
                        if (item != null && item.enabled) {
                            item.onClick()
                            onDismissRequest()
                            true
                        } else {
                            false
                        }
                    }

                    else -> {
                        val char = event.utf16CodePoint.toChar()
                        if (char.isLetterOrDigit()) {
                            typed += char
                            val match = enabledIndices.firstOrNull { index ->
                                val label = (items[index] as ThreadPopoverEntryV2.Item).label
                                label.startsWith(typed, ignoreCase = true)
                            }
                            if (match != null) activeIndex = match
                            true
                        } else {
                            typed = ""
                            false
                        }
                    }
                }
            },
        shape = if (asSheet) shape else RoundedCornerShape(ThreadThemeV2.radii.sm),
        color = colors.surfaceOverlay,
        elevation = ThreadElevationLevelV2.E1,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = spacing.s1),
        ) {
            if (asSheet) {
                Box(
                    modifier = Modifier
                        .padding(top = spacing.s2, bottom = spacing.s2)
                        .size(width = 32.dp, height = 4.dp)
                        .background(colors.lineStrong, RoundedCornerShape(999.dp))
                        .align(Alignment.CenterHorizontally),
                )
            }
            items.forEachIndexed { index, entry ->
                when (entry) {
                    ThreadPopoverEntryV2.Divider -> {
                        ThreadDivider(
                            modifier = Modifier.padding(vertical = spacing.s1),
                            inset = ai.saniou.coreui.v2.primitives.ThreadDividerInset.Start16,
                        )
                    }

                    is ThreadPopoverEntryV2.Item -> {
                        val isActive = index == activeIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = ThreadMinTouchTargetV2)
                                .background(
                                    if (isActive) colors.surfaceSunken else colors.surfaceOverlay,
                                )
                                .clickable(
                                    enabled = entry.enabled,
                                    role = Role.Button,
                                    onClick = {
                                        entry.onClick()
                                        onDismissRequest()
                                    },
                                )
                                .semantics { selected = isActive }
                                .padding(horizontal = spacing.s5),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.s3),
                        ) {
                            if (entry.icon != null) {
                                Icon(
                                    imageVector = entry.icon,
                                    contentDescription = null,
                                    tint = when {
                                        !entry.enabled -> colors.inkDisabled
                                        entry.destructive -> colors.danger
                                        else -> colors.inkSecondary
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Text(
                                text = entry.label,
                                style = typography.label,
                                color = when {
                                    !entry.enabled -> colors.inkDisabled
                                    entry.destructive -> colors.danger
                                    else -> colors.ink
                                },
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                            )
                            if (entry.shortcut != null) {
                                Text(
                                    text = entry.shortcut,
                                    style = typography.meta,
                                    color = colors.inkMuted,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun threadNextEnabledIndex(
    enabledIndices: List<Int>,
    current: Int,
    forward: Boolean,
): Int {
    if (enabledIndices.isEmpty()) return -1
    val position = enabledIndices.indexOf(current)
    val next = if (position == -1) {
        0
    } else {
        (position + if (forward) 1 else -1).mod(enabledIndices.size)
    }
    return enabledIndices[next]
}

private class ThreadDropdownPositionProvider(
    private val gapPx: Int,
    private val marginPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val below = anchorBounds.bottom + gapPx
        val above = anchorBounds.top - popupContentSize.height - gapPx
        val fitsBelow = below + popupContentSize.height <= windowSize.height - marginPx
        val y = if (fitsBelow || above < marginPx) below else above
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val x = anchorBounds.left.coerceIn(marginPx, maxX)
        return IntOffset(x, y)
    }
}

private class ThreadBottomPositionProvider : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
}
