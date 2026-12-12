package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.interaction.rememberThreadClipboard
import ai.saniou.coreui.platform.LocalMediaFileService
import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.thread.feature.thread.ThreadPost
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * One viewer entry: the URL plus the source's own alt text when the payload carried one.
 *
 * The grid hands the viewer the whole post, so the description travels with the URL instead
 * of being re-derived from the visible cell: a page-2 image keeps its alt text too.
 */
@Immutable
data class ThreadImageItem(
    val url: String,
    val description: String? = null,
) {
    /**
     * What the viewer announces for this entry: the source's description when it sent one,
     * otherwise the real position label `图片 N` (never invented alt text).
     */
    fun contentDescription(index: Int): String =
        description?.takeIf { it.isNotBlank() } ?: "图片 ${index + 1}"
}

/** Opens a set of images at [index]; provided by the workspace, consumed by post media. */
fun interface ThreadImageOpener {
    fun open(items: List<ThreadImageItem>, index: Int)
}

val LocalThreadImageOpener = compositionLocalOf<ThreadImageOpener?> { null }

/**
 * Every image of the loaded thread, in reading order, plus where each floor's own run starts.
 *
 * TiebaLite hands the viewer `threadInfo.media` — the whole thread — and opens it at the index
 * of the tapped picture, so the reader can page from floor 3's second image into floor 7's
 * first. Thread used to open the viewer with one floor's list, which made the counter read
 * `2 / 3` inside a 40-floor thread. This type is that whole-thread list: [items] is deduped by
 * URL (the same picture quoted twice must not appear twice), and [runs] maps a floor's local
 * index onto the absolute index so a tap still lands on the picture that was clicked.
 */
@Immutable
class ThreadImageCollection(
    val items: List<ThreadImageItem>,
    /** post id -> absolute index for each of that post's own images, in payload order. */
    private val runs: Map<String, List<Int>>,
) {
    /** Absolute index of [postId]'s image number [localIndex], or null when it is not here. */
    fun indexOf(postId: String, localIndex: Int): Int? =
        runs[postId]?.getOrNull(localIndex)

    val isEmpty: Boolean get() = items.isEmpty()

    companion object {
        val Empty: ThreadImageCollection = ThreadImageCollection(emptyList(), emptyMap())
    }
}

/** Ambient whole-thread image list; [ThreadImageCollection.Empty] outside a reader. */
val LocalThreadImageCollection = compositionLocalOf { ThreadImageCollection.Empty }

/**
 * Builds the reader's thread-wide gallery from the floors that are actually loaded.
 *
 * Only images the payload really carries are included (no placeholder art), and the first
 * occurrence of a URL wins so a picture quoted by two floors keeps the earlier position.
 */
fun threadImageCollection(posts: List<ThreadPost>): ThreadImageCollection {
    if (posts.isEmpty()) return ThreadImageCollection.Empty
    val items = mutableListOf<ThreadImageItem>()
    val seen = mutableMapOf<String, Int>()
    val runs = LinkedHashMap<String, List<Int>>()
    posts.forEach { post ->
        val images = post.images
            .filter { it.kind == MediaKind.Image }
            .mapNotNull { media ->
                media.url.takeIf { it.isNotBlank() }?.let { url ->
                    ThreadImageItem(url = url, description = media.description)
                }
            }
        if (images.isEmpty()) return@forEach
        runs[post.id] = images.map { image ->
            seen.getOrPut(image.url) {
                items += image
                items.lastIndex
            }
        }
    }
    return ThreadImageCollection(items = items, runs = runs)
}

/** Backing state of the fullscreen image viewer; the workspace owns one instance. */
class ThreadImageViewerState {
    var items by mutableStateOf<List<ThreadImageItem>>(emptyList())
        private set
    var index by mutableStateOf(0)
        private set

    fun open(items: List<ThreadImageItem>, index: Int) {
        if (items.isEmpty()) return
        this.items = items
        this.index = index.coerceIn(items.indices)
    }

    fun close() {
        items = emptyList()
        index = 0
    }

    fun select(index: Int) {
        if (items.isNotEmpty()) this.index = index.coerceIn(items.indices)
    }

    fun previous() {
        if (items.isNotEmpty()) index = (index - 1 + items.size) % items.size
    }

    fun next() {
        if (items.isNotEmpty()) index = (index + 1) % items.size
    }
}

/**
 * Fullscreen 图片查看器, following the board: dark scrim, centred image, counter pill,
 * close control, circular previous/next keys and a bottom filmstrip of thumbnails.
 *
 * The overlay takes keyboard focus on open: Esc closes, ArrowLeft/ArrowRight move the
 * selection (wrapping). The scrim click still closes; the filmstrip selects directly.
 */
internal val ViewerChrome = Color(0xCC3A4566)
internal val ViewerChromeStrong = Color(0xE6324165)

/**
 * @param mediaFileService the platform save path; [LocalMediaFileService] by default, so the
 * desktop host's `DesktopMediaFileService` is the one that runs. Null hides the download key
 * instead of offering a button that cannot write anything.
 */
@Composable
internal fun ThreadImageViewerHost(
    state: ThreadImageViewerState,
    mediaFileService: MediaFileService? = LocalMediaFileService.current,
    /**
     * Platform share surface. Null keeps the action real by copying the image URL instead
     * of pretending a sheet opened; the feedback pill says which of the two happened.
     */
    onShare: ((String) -> Unit)? = null,
) {
    if (state.items.isEmpty()) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val radii = ThreadTheme.radius
    val interaction = remember { MutableInteractionSource() }
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val clipboard = rememberThreadClipboard()
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    val multiple = state.items.size > 1
    val current = state.items.getOrNull(state.index) ?: return
    val saveController = remember(mediaFileService) { ThreadViewerSaveController(mediaFileService) }
    var shareNote by remember { mutableStateOf<String?>(null) }
    // Pinch/double-tap zoom; at fit the vertical drag is a dismiss gesture instead of a pan.
    var scale by remember { mutableStateOf(VIEWER_FIT_ZOOM) }
    var pan by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val dragShift = remember { androidx.compose.animation.core.Animatable(0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dismissThreshold = with(density) { 120.dp.toPx() }
    // The result names one file; it must not follow the reader onto the next image.
    LaunchedEffect(current.url) {
        saveController.clearFeedback()
        shareNote = null
        scale = VIEWER_FIT_ZOOM
        pan = androidx.compose.ui.geometry.Offset.Zero
        dragShift.snapTo(0f)
    }
    // Leave room for the filmstrip so the image never sits under the thumbnails.
    val imageBottomInset = if (multiple) spacing.s48 + spacing.s40 + spacing.s8 else spacing.s24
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
            url = current.url,
            contentDescription = current.contentDescription(state.index),
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = spacing.s24,
                    end = spacing.s24,
                    top = spacing.s48,
                    bottom = imageBottomInset,
                )
                // The photo itself must not dismiss the viewer; only the scrim behind it does.
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {},
                        onDoubleTap = {
                            scale = nextViewerZoom(scale)
                            pan = androidx.compose.ui.geometry.Offset.Zero
                            scope.launch { dragShift.snapTo(0f) }
                        },
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, panChange, zoom, _ ->
                        val next = clampViewerZoom(scale * zoom)
                        scale = next
                        pan = if (next <= VIEWER_FIT_ZOOM) {
                            androidx.compose.ui.geometry.Offset.Zero
                        } else {
                            pan + panChange
                        }
                    }
                }
                .pointerInput(scale) {
                    if (scale > VIEWER_FIT_ZOOM + 0.01f) return@pointerInput
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, amount ->
                            change.consume()
                            scope.launch {
                                dragShift.snapTo(
                                    (dragShift.value + amount).coerceIn(
                                        -dismissThreshold * 2f,
                                        dismissThreshold * 2f,
                                    ),
                                )
                            }
                        },
                        onDragEnd = {
                            if (shouldDismissViewer(scale, dragShift.value, dismissThreshold)) {
                                state.close()
                            } else {
                                scope.launch { dragShift.animateTo(0f) }
                            }
                        },
                        onDragCancel = { scope.launch { dragShift.animateTo(0f) } },
                    )
                }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = pan.x
                    translationY = pan.y + dragShift.value
                    alpha = viewerDragAlpha(dragShift.value, dismissThreshold)
                },
            contentScale = ContentScale.Fit,
            showLoadStates = true,
        )
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(spacing.s16),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (multiple) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ViewerChrome)
                            .padding(horizontal = spacing.s12, vertical = spacing.s6),
                    ) {
                        BasicText(
                            text = "${state.index + 1} / ${state.items.size}",
                            style = typography.meta.copy(
                                color = Color.White,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(ViewerChromeStrong)
                        .clickable(role = Role.Button, onClick = { state.close() })
                        .semantics { contentDescription = "关闭图片" },
                    contentAlignment = Alignment.Center,
                ) {
                    ThreadIcon(name = ThreadIconName.Close, tint = Color.White)
                }
                // Share first, then save: sharing a URL works on every platform, saving
                // needs a real file writer. The pill says which of the two really happened.
                ViewerShareAction(
                    onClick = {
                        shareNote = shareViewerImage(current.url, onShare, clipboard)
                    },
                )
                // The board's download glyph, wired to the platform service. Absent where
                // the platform has no save path, because a key that cannot write is a lie.
                ViewerSaveAction(
                    controller = saveController,
                    onClick = { scope.launch { saveController.save(current.url) } },
                )
            }
            ViewerSaveFeedbackPill(
                feedback = saveController.feedback
                    ?: shareNote?.let { ViewerSaveFeedback(it, saved = true) },
            )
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
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                verticalAlignment = Alignment.Bottom,
            ) {
                itemsIndexed(state.items) { itemIndex, item ->
                    val selected = itemIndex == state.index
                    val thumbShape = RoundedCornerShape(radii.sm)
                    // The image is inset by the ring width so the selected accent outline is
                    // drawn around the pixels instead of under them.
                    val ringWidth = if (selected) 2.dp else 0.dp
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(40.dp)
                            .clip(thumbShape)
                            .background(ViewerChrome.copy(alpha = 0.35f))
                            .border(
                                width = ringWidth,
                                color = if (selected) Color.White else Color.Transparent,
                                shape = thumbShape,
                            )
                            .clickable(role = Role.Button) { state.select(itemIndex) }
                            .semantics {
                                contentDescription = "第 ${itemIndex + 1} 张图片"
                                this.selected = selected
                            },
                    ) {
                        ThreadRemoteImage(
                            url = item.url,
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
            .size(44.dp)
            .clip(CircleShape)
            .background(ViewerChrome)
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
                color = Color.White,
                style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
