package ai.saniou.coreui.v2.primitives

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.v2.primitives.threadFocusRingV2
import ai.saniou.coreui.v2.primitives.threadKeyboardFocusV2
import ai.saniou.coreui.v2.theme.ThreadThemeV2

/**
 * P16 SegmentedControl: 2–4 equal segments, 32dp tall, 44dp target, sliding
 * `accentSoft` pill animating width+offset (`dur.pop`; snapped under reduced motion).
 *
 * Selected segments expose `Selected` semantics and use `onAccentSoft` text.
 */
@Composable
fun <T> ThreadSegmentedTabs(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val colors = ThreadThemeV2.colors
    val motion = ThreadThemeV2.motion
    val index = options.indexOf(selected).coerceAtLeast(0)
    val shape = RoundedCornerShape(ThreadThemeV2.radii.full)

    BoxWithConstraints(
        modifier = modifier.heightIn(min = ThreadMinTouchTargetV2),
        contentAlignment = Alignment.CenterStart,
    ) {
        val segmentWidth = maxWidth / options.size
        val targetOffset = segmentWidth * index
        val animatedOffset by animateDpAsState(
            targetValue = targetOffset,
            animationSpec = motion.tweenSpec(motion.popMs),
            label = "thread-segmented-offset",
        )
        val trackHeight = 32.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(shape)
                .background(colors.surfaceSunken)
                .border(1.dp, colors.hairline, shape),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = animatedOffset)
                .width(segmentWidth)
                .height(trackHeight)
                .padding(2.dp)
                .clip(shape)
                .background(colors.accentSoft),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ThreadMinTouchTargetV2)
                .selectableGroup(),
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                val interactionSource = remember(option) { MutableInteractionSource() }
                var focused by remember(option) { mutableStateOf(false) }
                val hovered by interactionSource.collectIsHoveredAsState()
                val pressed by interactionSource.collectIsPressedAsState()
                val keyboardFocus = threadKeyboardFocusV2(focused)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onFocusChanged { focused = it.isFocused }
                        .hoverable(interactionSource = interactionSource, enabled = enabled)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.Tab,
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { if (!isSelected) onSelect(option) },
                        )
                        .threadFocusRingV2(
                            visible = keyboardFocus,
                            cornerRadius = ThreadThemeV2.radii.sm,
                            color = colors.focusRing,
                        )
                        .background(
                            if (!isSelected && enabled && (hovered || pressed)) {
                                colors.surfaceSunken
                            } else {
                                androidx.compose.ui.graphics.Color.Transparent
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label(option),
                        style = ThreadThemeV2.typography.label,
                        color = when {
                            !enabled -> colors.inkDisabled
                            isSelected -> colors.onAccentSoft
                            else -> colors.inkSecondary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
