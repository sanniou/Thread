package ai.saniou.coreui.design.primitives

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import kotlinx.coroutines.delay

/** Tone of a toast; colour comes from the scheme, never from the caller. */
enum class ThreadToastTone { Neutral, Success, Danger }

/** One toast message. A new [id] restarts the dwell timer. */
data class ThreadToastMessage(
    val text: String,
    val tone: ThreadToastTone = ThreadToastTone.Neutral,
    val id: Long = 0L,
)

/**
 * Toast host (contract §5): enter 120ms, dwell 2400ms, exit 80ms. Under reduced
 * motion it only fades (≤80ms) and never slides.
 *
 * Place it last in a full-size `Box`. The host owns the auto-dismiss timer; the
 * caller only clears the message in [onDismiss].
 */
@Composable
fun ThreadToast(
    message: ThreadToastMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val motion = ThreadTheme.motion
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val shape = RoundedCornerShape(radii.md)
    val toneColor = when (message?.tone) {
        ThreadToastTone.Success -> colors.success
        ThreadToastTone.Danger -> colors.danger
        else -> colors.ink
    }

    LaunchedEffect(message?.id) {
        if (message != null) {
            delay(motion.toastDwellMs.toLong())
            onDismiss()
        }
    }

    Box(
        modifier = modifier.fillMaxWidth().padding(spacing.s24),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = message != null,
            enter = if (motion.reducedMotion) {
                fadeIn(tween(motion.fadeMs(motion.quickMs)))
            } else {
                fadeIn(tween(motion.durationMs(motion.quickMs), easing = motion.easeOut)) +
                    slideInVertically(tween(motion.durationMs(motion.quickMs), easing = motion.easeOut)) { it / 4 }
            },
            exit = fadeOut(tween(motion.fadeMs(motion.feedbackMs), easing = motion.easeOut)),
        ) {
            message?.let { current ->
                Row(
                    modifier = Modifier
                        .widthIn(max = ThreadLayout.dialogMaxWidth)
                        .shadow(
                            elevation = ThreadLayout.overlayShadow,
                            shape = shape,
                            ambientColor = colors.shadow,
                            spotColor = colors.shadow,
                        )
                        .clip(shape)
                        .background(colors.surfaceRaised)
                        .border(1.dp, colors.hairline, shape)
                        .padding(horizontal = spacing.s16, vertical = spacing.s12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(end = spacing.s12)
                            .size(ThreadLayout.unreadDot)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(toneColor),
                    )
                    BasicText(
                        text = current.text,
                        style = typography.body.copy(color = colors.ink),
                    )
                }
            }
        }
    }
}
