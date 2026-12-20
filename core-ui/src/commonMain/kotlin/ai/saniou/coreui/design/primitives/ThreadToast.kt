package ai.saniou.coreui.design.primitives

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import kotlinx.coroutines.delay

/** Test tags of the toast host: the chip that carries the message. */
object ThreadToastTestTags {
    const val Card: String = "thread-toast-card"
}

/** Tone of a toast; colour comes from the scheme, never from the caller. */
enum class ThreadToastTone { Neutral, Success, Danger }

/**
 * The one optional affordance of a toast, e.g. 「查看帖子 →」 after a publish.
 *
 * [onClick] is the real route the host wired; a message without an action simply draws no
 * link, so a toast never offers a tap that goes nowhere. Clicking it dismisses the toast.
 */
data class ThreadToastAction(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * Sink for one-line notifications (stores emit 「已复制」「举报失败」 without knowing which
 * host paints them). Implemented by the workspace's design toast host; the legacy
 * components host also satisfies it so old call sites keep compiling.
 */
interface ThreadToastSink {
    fun show(message: String)

    /** Action-bearing variant; hosts that cannot offer an action fall back to [show]. */
    fun show(message: String, actionLabel: String?, onAction: (() -> Unit)?) = show(message)
}

/** One toast message. A new [id] restarts the dwell timer. */
data class ThreadToastMessage(
    val text: String,
    val tone: ThreadToastTone = ThreadToastTone.Neutral,
    val id: Long = 0L,
    val action: ThreadToastAction? = null,
)

/**
 * Toast host (contract §5): enter 120ms, dwell 2400ms, exit 80ms. Under reduced
 * motion it only fades (≤80ms) and never slides.
 *
 * Place it last in a full-size `Box`. The host owns the auto-dismiss timer; the
 * caller only clears the message in [onDismiss].
 *
 * [alignment] only moves the chip inside the host box (desktop puts it BottomStart over the
 * workspace's own corner, a compact window centres it); the chip's own surface, padding and
 * motion are unchanged.
 */
@Composable
fun ThreadToast(
    message: ThreadToastMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.BottomCenter,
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
        contentAlignment = alignment,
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
                        // The chip itself, so a host test can measure where it landed.
                        .testTag(ThreadToastTestTags.Card)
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
                        modifier = Modifier.weight(1f, fill = false),
                        style = typography.body.copy(color = colors.ink),
                    )
                    current.action?.let { action ->
                        BasicText(
                            text = action.label,
                            modifier = Modifier
                                .padding(start = spacing.s12)
                                .clip(RoundedCornerShape(radii.sm))
                                .clickable(role = Role.Button) {
                                    action.onClick()
                                    onDismiss()
                                }
                                .padding(horizontal = spacing.s4, vertical = spacing.s2),
                            style = typography.bodyStrong.copy(color = colors.accent),
                        )
                    }
                }
            }
        }
    }
}
