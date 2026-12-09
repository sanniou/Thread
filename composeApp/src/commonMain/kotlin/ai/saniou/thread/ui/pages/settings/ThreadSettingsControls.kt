package ai.saniou.thread.ui.pages.settings

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.ThreadThemeMode
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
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
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val min = 560f
    val max = 920f
    val clamped = value.coerceIn(min.toInt(), max.toInt())
    val fraction = (clamped - min) / (max - min)
    var trackWidth by remember { mutableStateOf(0) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s12),
    ) {
        BasicText(
            "‹",
            style = typography.body.copy(color = colors.inkMuted),
            modifier = Modifier.clickable { onValueChange((clamped - 40).coerceAtLeast(min.toInt())) },
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
                .onSizeChanged { trackWidth = it.width }
                .pointerInput(Unit) {
                    detectTapGestures { position ->
                        if (trackWidth > 0) {
                            val ratio = (position.x / trackWidth).coerceIn(0f, 1f)
                            onValueChange((min + ratio * (max - min)).toInt())
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        if (trackWidth > 0) {
                            val ratio = (change.position.x / trackWidth).coerceIn(0f, 1f)
                            onValueChange((min + ratio * (max - min)).toInt())
                        }
                    }
                }
                .clickable {
                    // A plain click also moves the thumb; there is no invisible dead zone.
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
                    .offset(
                        x = with(androidx.compose.ui.platform.LocalDensity.current) {
                            (trackWidth * fraction).toDp() - 8.dp
                        },
                    )
                    .size(16.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accent),
            )
        }
        BasicText(
            "›",
            style = typography.body.copy(color = colors.inkMuted),
            modifier = Modifier.clickable { onValueChange((clamped + 40).coerceAtMost(max.toInt())) },
        )
        BasicText(
            when {
                clamped <= 640 -> "紧凑"
                clamped >= 860 -> "宽"
                else -> "舒适"
            },
            style = typography.meta.copy(color = colors.inkSecondary),
        )
    }
}
