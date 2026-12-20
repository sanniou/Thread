package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.threadHovered
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * One theme card: deterministic board-style art plus the label of the behaviour it selects.
 *
 * The art is generated from the theme's own tokens by [ThemePreviewArt] — no photo asset,
 * no gradient literal — so a card cannot advertise a palette the app does not paint.
 * [secondary] is only set for 跟随系统, whose card shows both palettes because that is
 * literally what the choice does.
 */
@Composable
internal fun ThemeCard(
    label: String,
    primary: ThreadThemeMode,
    selected: Boolean,
    secondary: ThreadThemeMode? = null,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(
        modifier = Modifier
            .width(148.dp)
            .clip(RoundedCornerShape(ThreadTheme.radius.md))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
                .clip(RoundedCornerShape(ThreadTheme.radius.sm))
                .then(
                    if (selected) {
                        Modifier.border(
                            width = 2.dp,
                            color = colors.accent,
                            shape = RoundedCornerShape(ThreadTheme.radius.sm),
                        )
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            ThemePreviewArt(
                primary = primary,
                secondary = secondary,
                modifier = Modifier.fillMaxSize(),
            )
            if (selected) {
                ThemeSelectedCheck(
                    modifier = Modifier.align(Alignment.TopEnd).padding(spacing.s6),
                )
            }
        }
        BasicText(
            label,
            style = typography.meta.copy(
                color = if (selected) colors.accent else colors.inkSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
        )
    }
}


/** The board's selected-theme mark: an accent disc over the preview, never only a border. */
@Composable
private fun ThemeSelectedCheck(modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(colors.accent),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            "✓",
            style = ThreadTheme.typography.label.copy(color = colors.onAccent),
        )
    }
}

/** Honest badge: only rendered when the source actually returned a UID. */
@Composable
internal fun VerifiedBadge(text: String = "已验证") {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(ThreadTheme.radius.full))
            .background(colors.successSoft)
            .padding(horizontal = spacing.s8, vertical = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        BasicText("✓", style = ThreadTheme.typography.label.copy(color = colors.success))
        BasicText(text, style = ThreadTheme.typography.label.copy(color = colors.success))
    }
}

@Composable
internal fun ReadingWidthSlider(
    value: Int,
    onValueChange: (Int) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val min = 560
    val max = 920
    val step = 40
    val clamped = value.coerceIn(min, max)
    val fraction = (clamped - min).toFloat() / (max - min)
    var trackWidth by remember { mutableStateOf(0) }
    fun valueAt(x: Float): Int {
        val ratio = if (trackWidth <= 0) 0f else (x / trackWidth).coerceIn(0f, 1f)
        return (min + ratio * (max - min)).toInt().coerceIn(min, max)
    }
    val finish = { onValueChangeFinished?.invoke() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s4),
    ) {
        StepButton(
            icon = ThreadIconName.ChevronLeft,
            description = "减小阅读宽度",
            enabled = clamped > min,
            onClick = {
                onValueChange((clamped - step).coerceAtLeast(min))
                finish()
            },
        )
        Box(
            modifier = Modifier
                .weight(1f)
                // 44dp touch target with a 4dp visual track: the thumb stays 20dp but the
                // whole row is draggable, not just the 20dp dot.
                .height(ThreadLayout.minTouchTarget)
                .onSizeChanged { trackWidth = it.width }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> {
                            onValueChange((clamped - 20).coerceAtLeast(min))
                            finish()
                            true
                        }
                        Key.DirectionRight -> {
                            onValueChange((clamped + 20).coerceAtMost(max))
                            finish()
                            true
                        }
                        else -> false
                    }
                }
                .pointerInput(trackWidth) {
                    detectTapGestures(
                        onPress = { position ->
                            onValueChange(valueAt(position.x))
                        },
                        onTap = { finish() },
                    )
                }
                .pointerInput(trackWidth) {
                    detectDragGestures(
                        onDragStart = { position -> onValueChange(valueAt(position.x)) },
                        onDragEnd = { finish() },
                        onDragCancel = { finish() },
                    ) { change, _ -> onValueChange(valueAt(change.position.x)) }
                }
                .semantics {
                    contentDescription = "阅读宽度"
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    setProgress { target ->
                        onValueChange((min + target.coerceIn(0f, 1f) * (max - min)).toInt())
                        finish()
                        true
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.hairline),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.accent),
            )
            Box(
                modifier = Modifier
                    .offset {
                        val thumbPx = 20.dp.roundToPx()
                        val x = (trackWidth * fraction - thumbPx / 2f).roundToInt()
                        IntOffset(x.coerceIn(0, (trackWidth - thumbPx).coerceAtLeast(0)), 0)
                    }
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.accent),
            )
        }
        StepButton(
            icon = ThreadIconName.ChevronRight,
            description = "增大阅读宽度",
            enabled = clamped < max,
            onClick = {
                onValueChange((clamped + step).coerceAtMost(max))
                finish()
            },
        )
        BasicText(
            when {
                clamped <= 640 -> "紧凑"
                clamped >= 860 -> "宽"
                else -> "舒适"
            },
            style = typography.meta.copy(color = colors.inkSecondary),
            modifier = Modifier.width(28.dp),
        )
    }
}

/** 44dp arrow control beside the width slider; disabled at the range ends. */
@Composable
private fun StepButton(
    icon: ThreadIconName,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val hovered = interaction.threadHovered()
    val background by animateColorAsState(
        targetValue = if (hovered && enabled) colors.surfaceSunken else Color.Transparent,
        animationSpec = ThreadTheme.motion.tweenSpec(
            ThreadTheme.motion.feedbackMs,
            ThreadTheme.motion.easeOut,
        ),
        label = "settings-step-background",
    )
    Box(
        modifier = Modifier
            .size(ThreadLayout.minTouchTarget)
            .clip(CircleShape)
            .background(background)
            .hoverable(interactionSource = interaction)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        ThreadIcon(
            name = icon,
            size = ThreadLayout.iconSmall,
            tint = if (enabled) colors.inkSecondary else colors.inkDisabled,
        )
    }
}
