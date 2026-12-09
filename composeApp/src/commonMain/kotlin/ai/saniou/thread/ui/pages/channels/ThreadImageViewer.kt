package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Opens a set of images at [index]; provided by the workspace, consumed by post media. */
fun interface ThreadImageOpener {
    fun open(urls: List<String>, index: Int)
}

val LocalThreadImageOpener = compositionLocalOf<ThreadImageOpener?> { null }

/** Backing state of the fullscreen image viewer; the workspace owns one instance. */
class ThreadImageViewerState {
    var urls by mutableStateOf<List<String>>(emptyList())
        private set
    var index by mutableStateOf(0)
        private set

    fun open(urls: List<String>, index: Int) {
        if (urls.isEmpty()) return
        this.urls = urls
        this.index = index.coerceIn(urls.indices)
    }

    fun close() {
        urls = emptyList()
        index = 0
    }

    fun select(index: Int) {
        if (urls.isNotEmpty()) this.index = index.coerceIn(urls.indices)
    }

    fun previous() {
        if (urls.isNotEmpty()) index = (index - 1 + urls.size) % urls.size
    }

    fun next() {
        if (urls.isNotEmpty()) index = (index + 1) % urls.size
    }
}

/**
 * Fullscreen 图片查看器, following the board: dark scrim, centred image, counter pill,
 * close control, circular previous/next keys and a bottom filmstrip of thumbnails.
 *
 * The overlay takes keyboard focus on open: Esc closes, ArrowLeft/ArrowRight move the
 * selection (wrapping). The scrim click still closes; the filmstrip selects directly.
 */
@Composable
internal fun ThreadImageViewerHost(state: ThreadImageViewerState) {
    if (state.urls.isEmpty()) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val multiple = state.urls.size > 1
    // Leave room for the filmstrip so the image never sits under the thumbnails.
    val imageBottomInset = if (multiple) spacing.s48 + spacing.s40 + spacing.s8 else spacing.s48
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim.copy(alpha = 0.86f))
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        state.close()
                        true
                    }
                    Key.DirectionLeft -> {
                        state.previous()
                        true
                    }
                    Key.DirectionRight -> {
                        state.next()
                        true
                    }
                    else -> false
                }
            }
            .clickable(interactionSource = interaction, indication = null) { state.close() },
        contentAlignment = Alignment.Center,
    ) {
        ThreadRemoteImage(
            url = state.urls[state.index],
            contentDescription = "图片 ${state.index + 1}",
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = spacing.s48,
                    end = spacing.s48,
                    top = spacing.s48,
                    bottom = imageBottomInset,
                ),
            contentScale = ContentScale.Fit,
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(spacing.s16),
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.surface.copy(alpha = 0.18f))
                    .padding(horizontal = spacing.s12, vertical = spacing.s6),
            ) {
                BasicText(
                    text = "${state.index + 1} / ${state.urls.size}",
                    style = typography.meta.copy(
                        color = colors.onAccent,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
            ThreadIconButton(
                contentDescription = "关闭图片",
                onClick = { state.close() },
                variant = ThreadIconButtonVariant.Plain,
                size = ThreadIconButtonSize.Small,
            ) {
                ThreadIcon(name = ThreadIconName.Close, tint = colors.onAccent)
            }
        }
        if (multiple) {
            ViewerArrow(
                pointsLeft = true,
                description = "上一张",
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(spacing.s16),
                onClick = { state.previous() },
            )
            ViewerArrow(
                pointsLeft = false,
                description = "下一张",
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(spacing.s16),
                onClick = { state.next() },
            )
            LazyRow(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = spacing.s24,
                    end = spacing.s24,
                    top = spacing.s16,
                    bottom = spacing.s16,
                ),
                horizontalArrangement = Arrangement.spacedBy(spacing.s8, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.Bottom,
            ) {
                itemsIndexed(state.urls) { itemIndex, url ->
                    val selected = itemIndex == state.index
                    val thumbShape = RoundedCornerShape(radii.sm)
                    // The image is inset by the ring width so the selected accent outline is
                    // drawn around the pixels instead of under them.
                    val ringWidth = if (selected) 2.dp else 1.dp
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(thumbShape)
                            .background(colors.surface.copy(alpha = 0.18f))
                            .border(
                                width = ringWidth,
                                color = if (selected) colors.accent else colors.onAccent.copy(alpha = 0.22f),
                                shape = thumbShape,
                            )
                            .clickable(role = Role.Button) { state.select(itemIndex) }
                            .semantics { contentDescription = "第 ${itemIndex + 1} 张图片" },
                    ) {
                        ThreadRemoteImage(
                            url = url,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(ringWidth)
                                .clip(thumbShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 40dp circular previous/next key with a drawn chevron. The board shows a real glyph, not a
 * `‹`/`›` text character, so the stroke keeps its shape under every font fallback.
 */
@Composable
private fun ViewerArrow(
    pointsLeft: Boolean,
    description: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = ThreadTheme.colors
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.surface.copy(alpha = 0.18f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val stroke = 2.dp.toPx()
            val chevron = Path().apply {
                if (pointsLeft) {
                    moveTo(size.width * 0.62f, size.height * 0.18f)
                    lineTo(size.width * 0.30f, size.height * 0.5f)
                    lineTo(size.width * 0.62f, size.height * 0.82f)
                } else {
                    moveTo(size.width * 0.38f, size.height * 0.18f)
                    lineTo(size.width * 0.70f, size.height * 0.5f)
                    lineTo(size.width * 0.38f, size.height * 0.82f)
                }
            }
            drawPath(
                path = chevron,
                color = colors.onAccent,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
