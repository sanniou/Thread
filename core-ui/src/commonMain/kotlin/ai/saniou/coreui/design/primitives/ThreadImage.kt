package ai.saniou.coreui.design.primitives

import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.panpf.sketch.AsyncImage
import com.github.panpf.sketch.PainterState
import com.github.panpf.sketch.rememberAsyncImageState
import com.github.panpf.sketch.request.ComposableImageOptions
import com.github.panpf.sketch.state.ColorPainterStateImage

/** Test tag on the shimmer a tile draws while its request is in flight. */
const val ThreadImageLoadingTestTag: String = "thread-image-loading"

/** Test tag on the broken-image body a tile draws after the loader reported an error. */
const val ThreadImageFailedTestTag: String = "thread-image-failed"

/** Test tag on the retry control inside [ThreadImageFailedTestTag]; clicking it re-requests. */
const val ThreadImageRetryTestTag: String = "thread-image-retry"

/** What a remote-image slot is showing, exactly as the loader last reported it. */
enum class ThreadImagePhase { Loading, Loaded, Failed }

/**
 * One loader observation: the phase a slot should draw and the action that re-issues the
 * same request. [retry] is the loader's own retry (Sketch's `restart`), never a fake success.
 */
class ThreadRemoteImageLoad(val phase: ThreadImagePhase, val retry: () -> Unit)

/**
 * Test/preview source of a remote image's loader phase.
 *
 * Production leaves this `null`: every slot reads Sketch's own `PainterState` and retries
 * with the loader's `restart()`, so a failed request is re-requested for real. A test (or a
 * preview that must not hit the network) can install one to pin a deterministic phase and
 * observe retries; it can force *loading* or *failure* only — the slot itself never paints
 * image bytes for a phase the fake supplied.
 */
val LocalThreadRemoteImageLoad = compositionLocalOf<((String) -> ThreadRemoteImageLoad)?> { null }

/**
 * Remote image of the thread surface: the same Sketch loader the product already ships, so
 * cookies and the desktop cache stay shared. Placeholder and error fills come from the thread
 * token set, never from MaterialTheme, and the caller owns the clip/size.
 *
 * A blank or null [url] composes nothing at all — the board's channel banner falls back to
 * a flat `accentSoft` band instead of a placeholder rectangle, and a channel without a logo
 * paints its own colour/emoji tile.
 *
 * [showLoadStates] turns the flat placeholder into the two real states of the loader: while
 * the request is in flight the slot draws the system skeleton, and when the loader reports an
 * error it draws the broken-image body with a 重试 control whose click calls the loader's own
 * retry — the same URL is requested again. Without the flag the slot keeps the legacy flat
 * fill (avatars, banner logos and the filmstrip do not need a state machine of their own).
 *
 * [fallback] is the third honest answer: a slot that has something real to show when the
 * picture is not there (an initials disc). It is drawn beneath the image and stays visible
 * while the request is in flight and after it failed; the loader then paints neither its
 * placeholder nor its broken body, because the fallback already says what this cell is.
 *
 * [onLoadState] reports the loader's phase to a caller that must remove the slot on failure
 * (a cover tile that would otherwise leave an empty box). It is not called for the
 * [fallback] branch, where the caller already owns the fallback rendering.
 */
@Composable
fun ThreadRemoteImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    showLoadStates: Boolean = false,
    loadErrorLabel: String = "图片加载失败",
    loadRetryLabel: String = "重试",
    fallback: (@Composable () -> Unit)? = null,
    onLoadState: ((ThreadImagePhase) -> Unit)? = null,
) {
    if (url.isNullOrBlank()) return
    if (fallback != null) {
        ThreadRemoteImageWithFallback(
            url = url,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
            fallback = fallback,
        )
        return
    }
    val colors = ThreadTheme.colors
    val state = rememberAsyncImageState(
        ComposableImageOptions {
            placeholder(ColorPainterStateImage(colors.surfaceSunken))
            error(ColorPainterStateImage(colors.surfaceSunken))
            crossfade()
            resizeOnDraw()
        },
    )
    val probe = LocalThreadRemoteImageLoad.current?.invoke(url)
    val phase = probe?.phase ?: state.painterState.toThreadImagePhase()
    if (onLoadState != null) {
        LaunchedEffect(url, phase) { onLoadState(phase) }
    }
    if (!showLoadStates) {
        AsyncImage(
            uri = url,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
            state = state,
        )
        return
    }
    Box(
        modifier = if (contentDescription == null) {
            modifier
        } else {
            // The wrapper carries the alt text, the way the component thumbnail does: the picture
            // node stays decorative so accessibility sees one described cell, not a
            // description nested inside a click target.
            modifier.semantics { this.contentDescription = contentDescription }
        },
    ) {
        // A probed slot has no bytes by definition (only a phase), so it never asks the
        // network and never stands in for a picture it did not load.
        if (probe == null) {
            AsyncImage(
                uri = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
                state = state,
            )
        }
        when (phase) {
            ThreadImagePhase.Loading -> ThreadImageLoadingPlaceholder(Modifier.fillMaxSize())
            ThreadImagePhase.Failed -> ThreadImageFailedBody(
                onRetry = probe?.retry ?: state::restart,
                message = loadErrorLabel,
                retryLabel = loadRetryLabel,
                modifier = Modifier.fillMaxSize(),
            )
            ThreadImagePhase.Loaded -> Unit
        }
    }
}

/**
 * Image over a caller-owned fallback. The image bytes are painted only once the loader has
 * them: while loading and after a failure the fallback is what the cell shows, so an avatar
 * never turns into a grey rectangle or a retry panel it cannot use.
 */
@Composable
private fun ThreadRemoteImageWithFallback(
    url: String,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier,
    fallback: @Composable () -> Unit,
) {
    val state = rememberAsyncImageState(
        ComposableImageOptions {
            placeholder(ColorPainterStateImage(androidx.compose.ui.graphics.Color.Transparent))
            error(ColorPainterStateImage(androidx.compose.ui.graphics.Color.Transparent))
            crossfade()
            resizeOnDraw()
        },
    )
    Box(modifier = modifier) {
        fallback()
        AsyncImage(
            uri = url,
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
            contentScale = contentScale,
            state = state,
        )
    }
}

/** Sketch's painter state, reduced to the three states the surface draws. */
private fun PainterState?.toThreadImagePhase(): ThreadImagePhase = when (this) {
    is PainterState.Success -> ThreadImagePhase.Loaded
    is PainterState.Error -> ThreadImagePhase.Failed
    // `null` before the loader's first observation and `Loading` are the same thing to a
    // viewer: the picture is not on screen yet.
    else -> ThreadImagePhase.Loading
}

/**
 * Token-coloured fill a tile keeps while the request is in flight. It is the shared skeleton
 * brush, so loading an image looks like loading anything else, and it stops moving under
 * reduced motion.
 */
@Composable
fun ThreadImageLoadingPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .testTag(ThreadImageLoadingTestTag)
            .background(threadSkeletonBrush())
            .semantics { contentDescription = "图片载入中" },
    )
}

/**
 * Broken-image body of contract §7.4: `danger` mark, one line of reason and the retry that
 * re-requests the URL. It is drawn over the failed tile, never beside it, so the layout does
 * not move when the loader reports the error.
 */
@Composable
fun ThreadImageFailedBody(
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    message: String = "图片加载失败",
    retryLabel: String = "重试",
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    BoxWithConstraints(
        modifier = modifier
            .testTag(ThreadImageFailedTestTag)
            .background(colors.surfaceSunken)
            .semantics { contentDescription = "$message，可$retryLabel" },
        contentAlignment = Alignment.Center,
    ) {
        // A 3-column grid cell is ~100dp tall: the full stack (icon, reason, 44dp retry)
        // would be clipped there, so a short cell keeps the danger mark and the retry in
        // one row instead of hiding the control. The viewer and a tall single image keep
        // the full body.
        if (maxHeight < 112.dp) {
            Row(
                modifier = Modifier.padding(horizontal = spacing.s6),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                ThreadIcon(
                    name = ThreadIconName.Image,
                    size = 16.dp,
                    tint = colors.danger.copy(alpha = 0.72f),
                )
                RetryControl(onRetry = onRetry, label = retryLabel)
            }
        } else {
            Column(
                modifier = Modifier.padding(spacing.s8),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.s4),
            ) {
                ThreadIcon(
                    name = ThreadIconName.Image,
                    size = 20.dp,
                    tint = colors.danger.copy(alpha = 0.72f),
                )
                BasicText(
                    text = message,
                    style = typography.meta.copy(color = colors.danger, textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                RetryControl(onRetry = onRetry, label = retryLabel)
            }
        }
    }
}

/** The 重试 control of a failed image; the same node in both layouts. */
@Composable
private fun RetryControl(onRetry: () -> Unit, label: String) {
    ThreadButton(
        text = label,
        onClick = onRetry,
        size = ThreadButtonSize.Small,
        variant = ThreadButtonVariant.Secondary,
        modifier = Modifier.testTag(ThreadImageRetryTestTag),
    )
}
