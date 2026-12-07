package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.withTimeout

/** Test tag on the hold-to-peek overlay. */
const val ThreadImagePeekTestTagV2: String = "thread-image-peek"

/** Test tag on the "release to close" hint inside the overlay. */
const val ThreadImagePeekHintTestTagV2: String = "thread-image-peek-hint"

/**
 * C33 hold-to-peek wrapper: press and hold an inline image to see its **original**
 * full-screen, release to spring back.
 *
 * Why a press gesture and not a `longClick`: the reference (lightdao
 * `previewable_image.dart:63-183`, TiebaLite `Images.kt:264-330`) shows the preview
 * while the finger/mouse is down and hides it on release. Compose's
 * `detectTapGestures`/`combinedClickable` report the long press after the timeout but
 * never the release, so the peek would either stick or need a timer. This detector
 * uses the same long-press timeout as the platform but keeps the gesture open until
 * the pointer goes up or the gesture is cancelled.
 *
 * The overlay is a [Popup] rather than a child `Box` so it can escape the lazy row
 * that clips the cell, and it is non-focusable so the pressed node keeps the pointer
 * stream (a focusable window would steal the release and leave the peek stuck).
 * The dim backdrop is the theme scrim, not a blurred copy of the page: Compose has no
 * API to blur already-drawn siblings, so a fake "blur" would be a second rendering of
 * the wrong content.
 *
 * The tap action is preserved as a real semantics action, so assistive technology
 * opens the viewer exactly as before; peek is pointer-only by nature.
 */
@Composable
fun ThreadImagePeekableV2(
    item: ThreadMediaItemV2,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable (Modifier) -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val radii = ThreadThemeV2.radii
    var peeking by remember(item.url) { mutableStateOf(false) }
    val currentOnClick by rememberUpdatedState(onClick)
    val canPeek = enabled && item.url.isNotBlank()

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(radii.sm))
            .background(colors.surfaceSunken)
            .then(
                if (canPeek) {
                    Modifier.pointerInput(item.url) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            // `withTimeoutOrNull` cannot tell the long-press budget running
                            // out from the parent scroll consuming the gesture, so the
                            // timeout is caught explicitly: only a real long press opens
                            // the peek, a scroll never does.
                            val released = try {
                                withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                    waitForUpOrCancellation()
                                }
                            } catch (_: PointerEventTimeoutCancellationException) {
                                peeking = true
                                // Stay open until the reader lets go or the gesture is
                                // cancelled (pointer leaves, ancestor takes over).
                                waitForUpOrCancellation()
                                peeking = false
                                return@awaitEachGesture
                            }
                            if (released != null && !released.pressed) currentOnClick()
                        }
                    }
                } else {
                    Modifier
                },
            )
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
                onClick(label = "Open image") {
                    onClick()
                    true
                }
            }
            // `clickable` used to give keyboard users Enter/Space for free; the custom
            // gesture replaces it, so the activation is re-exposed here instead of
            // silently dropping keyboard access to the viewer.
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                        onClick()
                        true
                    }

                    else -> false
                }
            },
    ) {
        content(Modifier.fillMaxSize())
    }

    if (peeking) {
        ThreadImagePeekOverlayV2(
            item = item,
            contentDescription = contentDescription,
            onDismiss = { peeking = false },
        )
    }
}

/** The overlay itself: scrim, the original at fit, and the release hint. */
@Composable
private fun ThreadImagePeekOverlayV2(
    item: ThreadMediaItemV2,
    contentDescription: String,
    onDismiss: () -> Unit,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val motion = ThreadThemeV2.motion
    // The scrim is translucent in Paper/Graphite; push its alpha up so the peeked
    // image sits on a quiet backdrop and the hint stays legible.
    val scrim = colors.scrim.copy(alpha = maxOf(colors.scrim.alpha, 0.88f))
    var shown by remember(item.url) { mutableStateOf(false) }
    LaunchedEffect(item.url) { shown = true }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = motion.tweenSpec(motion.popMs),
        label = "thread-image-peek",
    )

    Popup(
        alignment = Alignment.Center,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            clippingEnabled = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrim)
                .graphicsLayer {
                    alpha = progress
                    val scale = 0.96f + 0.04f * progress
                    scaleX = scale
                    scaleY = scale
                }
                .testTag(ThreadImagePeekTestTagV2)
                .semantics { this.contentDescription = "原图预览：$contentDescription" },
            contentAlignment = Alignment.Center,
        ) {
            ThreadImageV2(
                url = item.url,
                // The peeked picture is decorative here: the overlay announces itself
                // once, so a screen reader does not hear the same description twice
                // for one image (the cell and the preview).
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(spacing.s6),
                contentScale = ContentScale.Fit,
            )
            Text(
                text = "原图 · 松手关闭",
                style = typography.meta,
                color = colors.onAccent,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = spacing.s6)
                    .clip(RoundedCornerShape(ThreadThemeV2.radii.full))
                    .background(colors.scrim)
                    .padding(horizontal = spacing.s4, vertical = spacing.s2)
                    .testTag(ThreadImagePeekHintTestTagV2),
            )
        }
    }
}