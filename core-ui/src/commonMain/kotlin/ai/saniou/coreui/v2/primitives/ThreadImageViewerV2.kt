package ai.saniou.coreui.v2.primitives

import ai.saniou.coreui.platform.LocalMediaFileService
import ai.saniou.coreui.platform.LocalShareService
import ai.saniou.coreui.platform.MediaFileService
import ai.saniou.coreui.platform.ShareService
import ai.saniou.coreui.v2.theme.ThreadThemeV2
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch

/**
 * One image in a [ThreadImageViewerV2] session.
 *
 * [width] and [height] are the *intrinsic* pixel size of [url]. Supplying them
 * lets the zoom engine compute correct fit/pan bounds; leaving them null falls
 * back to the viewer viewport, which still zooms but cannot know the letterbox.
 *
 * [thumbnailUrl] is the compressed variant. When the source supplies it, the
 * viewer starts in original mode and the HUD offers a viewer-wide
 * original/thumbnail switch; save and copy always take [url], never the thumbnail.
 */
@Immutable
data class ThreadMediaItemV2(
    val url: String,
    val thumbnailUrl: String? = null,
    val description: String? = null,
    val width: Int? = null,
    val height: Int? = null,
)

/** Test tag on the viewer overlay. */
const val ThreadImageViewerTestTagV2: String = "thread-image-viewer"

/** Test tag on the pager inside the viewer. */
const val ThreadImageViewerPagerTestTagV2: String = "thread-image-viewer-pager"

/** Test tag on the `n / total` counter. */
const val ThreadImageViewerCounterTestTagV2: String = "thread-image-viewer-counter"

/** Test tag on the current image page (zoom state description lives here). */
const val ThreadImageViewerPageTestTagV2: String = "thread-image-viewer-page"

/** Test tag on the viewer-wide original/thumbnail switch. */
const val ThreadImageViewerSourceToggleTestTagV2: String = "thread-image-viewer-source"

/** Test tag on the save action. */
const val ThreadImageViewerSaveTestTagV2: String = "thread-image-viewer-save"

/** Test tag on the copy-image action. */
const val ThreadImageViewerCopyTestTagV2: String = "thread-image-viewer-copy"

/** Test tag on the share action. */
const val ThreadImageViewerShareTestTagV2: String = "thread-image-viewer-share"

/** Test tag on the "open original" action. */
const val ThreadImageViewerOpenTestTagV2: String = "thread-image-viewer-open"

/** Test tag on the inline save/copy status pill. */
const val ThreadImageViewerStatusTestTagV2: String = "thread-image-viewer-status"

/**
 * Test tag on the auto-hiding chrome layer (counter, actions, bottom pill).
 *
 * A single tap on the image fades this whole layer out and a second tap fades it
 * back in; the node is absent from the tree once the fade finishes, so a hidden
 * HUD cannot intercept the tap that would bring it back.
 */
const val ThreadImageViewerChromeTestTagV2: String = "thread-image-viewer-chrome"

/**
 * Full-screen Thread 2.0 image viewer.
 *
 * The viewer is an **overlay**, not a platform `Dialog`: it fills the current
 * composition and must be placed above the page content (usually as the last
 * child of the screen-level `Box`). This keeps it identical on Android, iOS and
 * desktop and makes it directly testable with `captureToImage`.
 *
 * Behaviour:
 * - `HorizontalPager` with `n / total` counter and a 44dp close action.
 * - Pinch, pan and double-tap are provided by `zoomimage`; double-tap switches
 *   between fit and the medium scale **around the tapped point**.
 * - One-finger drag belongs to the pager at 1x. As soon as the page is zoomed
 *   the pager is locked and drag pans the image instead.
 * - A single tap on the image toggles the chrome layer (counter, actions, bottom
 *   pill) with a fade. The double-tap that zooms never toggles it: the tap is
 *   reported by `zoomimage`'s own detector, which waits out the double-tap window
 *   before it calls `onTap`.
 * - At 1x a downward drag moves the page, and releasing past 18% of the height
 *   dismisses the viewer; otherwise it snaps back.
 * - Left/Right change the page, Escape dismisses, `S` saves, `C` copies
 *   (hardware keyboard).
 * - [MediaViewerReducerV2] owns the page, the viewer-wide original/thumbnail
 *   mode and the save/copy/share status; this composable only performs its effects
 *   through [mediaFileService] and [shareService]. Save/copy fetch the **original**
 *   URL resolved through the same CDN transform the image is drawn with; share hands
 *   the plain original link to the platform port.
 *
 * All colours, spacing and radii come from [ThreadThemeV2]; no MaterialTheme
 * values are read here. Images never instantiate a web view: inline video/audio
 * is owned by the separate media slot.
 *
 * @param shareService the platform share port. On desktop it writes the link to the
 *   clipboard (see `DesktopShareService`); a host that provides none hides the
 *   action instead of offering a button that cannot work.
 * @param displayController the reader-level display preferences of the surrounding
 *   reading surface. Null (previews, tests) hides the 图片显示 opener.
 */
@Composable
fun ThreadImageViewerV2(
    items: List<ThreadMediaItemV2>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    mediaFileService: MediaFileService? = LocalMediaFileService.current,
    shareService: ShareService? = LocalShareService.current,
    displayController: ThreadImageDisplayControllerV2? = LocalThreadImageDisplayControllerV2.current,
) {
    val colors = ThreadThemeV2.colors
    val spacing = ThreadThemeV2.spacing
    val typography = ThreadThemeV2.typography
    val radii = ThreadThemeV2.radii
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val uriHandler = LocalUriHandler.current
    val imageUrlTransformer = LocalThreadImageUrlTransformer.current
    val startIndex = remember(items.size, initialIndex) {
        if (items.isEmpty()) 0 else initialIndex.coerceIn(0, items.lastIndex)
    }
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { items.size })
    var zoomed by remember { mutableStateOf(false) }
    var showDisplaySheet by remember { mutableStateOf(false) }
    // Chrome starts visible: the first thing a reader needs is a way out (close).
    var chromeVisible by remember { mutableStateOf(true) }
    val motion = ThreadThemeV2.motion
    var viewer by remember(items, startIndex) {
        mutableStateOf(MediaViewerUiStateV2(items = items, page = startIndex))
    }
    val canSave = mediaFileService?.canSaveImage() == true
    val canCopy = mediaFileService?.canCopyImage() == true
    val canShare = shareService != null

    /** Reduces one event, then performs the platform work the reducer asked for. */
    fun dispatch(event: MediaViewerEventV2) {
        val reduction = MediaViewerReducerV2.reduce(viewer, event)
        viewer = reduction.state
        reduction.effects.forEach { effect ->
            when (effect) {
                is MediaViewerEffectV2.SaveImage -> {
                    val service = mediaFileService
                    if (service == null || !service.canSaveImage()) {
                        viewer = MediaViewerReducerV2.reduce(
                            viewer,
                            MediaViewerEventV2.SaveFailed("当前平台没有保存路径"),
                        ).state
                    } else {
                        scope.launch {
                            val resolvedUrl = imageUrlTransformer(effect.url)
                            viewer = service.saveImage(resolvedUrl, effect.fileName).fold(
                                onSuccess = { path ->
                                    MediaViewerReducerV2.reduce(
                                        viewer,
                                        MediaViewerEventV2.SaveSucceeded(path),
                                    ).state
                                },
                                onFailure = { error ->
                                    MediaViewerReducerV2.reduce(
                                        viewer,
                                        MediaViewerEventV2.SaveFailed(
                                            error.message ?: "没有写入任何文件",
                                        ),
                                    ).state
                                },
                            )
                        }
                    }
                }

                is MediaViewerEffectV2.CopyImage -> {
                    val service = mediaFileService
                    if (service == null) {
                        viewer = MediaViewerReducerV2.reduce(
                            viewer,
                            MediaViewerEventV2.CopyFailed("当前平台不支持复制图片"),
                        ).state
                    } else {
                        scope.launch {
                            val resolvedUrl = imageUrlTransformer(effect.url)
                            viewer = service.copyImage(resolvedUrl).fold(
                                onSuccess = {
                                    MediaViewerReducerV2.reduce(
                                        viewer,
                                        MediaViewerEventV2.CopySucceeded,
                                    ).state
                                },
                                onFailure = { error ->
                                    MediaViewerReducerV2.reduce(
                                        viewer,
                                        MediaViewerEventV2.CopyFailed(
                                            error.message ?: "剪贴板写入失败",
                                        ),
                                    ).state
                                },
                            )
                        }
                    }
                }

                is MediaViewerEffectV2.ShareImage -> {
                    val service = shareService
                    // No service means the button was never rendered; keep the reducer
                    // honest anyway instead of dropping the event on the floor.
                    if (service == null) {
                        viewer = MediaViewerReducerV2.reduce(
                            viewer,
                            MediaViewerEventV2.ShareFailed("当前平台没有分享通道"),
                        ).state
                    } else {
                        val shared = runCatching {
                            service.shareText(effect.url, effect.title)
                        }.getOrDefault(false)
                        viewer = MediaViewerReducerV2.reduce(
                            viewer,
                            if (shared) {
                                MediaViewerEventV2.ShareSucceeded
                            } else {
                                MediaViewerEventV2.ShareFailed("系统拒绝了这次分享")
                            },
                        ).state
                    }
                }
            }
        }
    }

    val currentUrl = viewer.currentItem?.url.orEmpty()

    // The scrim token is translucent in Paper/Graphite. Push its alpha up so
    // text over a bright image stays legible while keeping the token's hue.
    val scrim = colors.scrim.copy(alpha = maxOf(colors.scrim.alpha, 0.88f))

    LaunchedEffect(pagerState.currentPage) {
        // A new page always starts fit-to-screen, even if the old page stayed
        // zoomed when the pager was unlocked by a programmatic index change.
        zoomed = false
        dispatch(MediaViewerEventV2.PageChanged(pagerState.currentPage))
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(scrim)
            .testTag(ThreadImageViewerTestTagV2)
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // While the display sheet is open it owns the keyboard (its own preview
                // handler closes it on Escape); without this guard Escape would close
                // the viewer behind the sheet.
                if (showDisplaySheet) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        onDismiss()
                        true
                    }

                    Key.DirectionLeft -> {
                        if (items.isNotEmpty() && pagerState.currentPage > 0) {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage - 1)
                            }
                        }
                        true
                    }

                    Key.DirectionRight -> {
                        if (items.isNotEmpty() && pagerState.currentPage < items.lastIndex) {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                        true
                    }

                    Key.S -> {
                        if (canSave) dispatch(MediaViewerEventV2.Save)
                        true
                    }

                    Key.C -> {
                        if (canCopy) dispatch(MediaViewerEventV2.CopyImage)
                        true
                    }

                    else -> false
                }
            }
            .focusable(),
    ) {
        if (items.isNotEmpty()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize().testTag(ThreadImageViewerPagerTestTagV2),
                userScrollEnabled = !zoomed,
            ) { page ->
                ThreadImageViewerPageV2(
                    item = items[page],
                    url = viewer.displayUrl(items[page]),
                    page = page,
                    total = items.size,
                    onZoomChanged = { pageZoomed ->
                        if (pagerState.currentPage == page) zoomed = pageZoomed
                    },
                    onTap = { chromeVisible = !chromeVisible },
                    onDismiss = onDismiss,
                )
            }
        }

        // Everything the viewer offers is one chrome layer: the counter top-centre,
        // the actions top-end and the save/copy pill bottom-centre. A single tap on
        // the image fades the layer out; another tap fades it back in. While it is
        // hidden the layer leaves the composition, so taps reach the image again and
        // nothing invisible can swallow a click. Escape and the close action are
        // outside this layer's state: Escape is handled by the root Box above and the
        // close action lives in the top actions, which the tap brings back.
        AnimatedVisibility(
            visible = chromeVisible,
            modifier = Modifier
                .fillMaxSize()
                .testTag(ThreadImageViewerChromeTestTagV2),
            enter = fadeIn(motion.tweenSpec<Float>(motion.fadeMs)),
            exit = fadeOut(motion.tweenSpec<Float>(motion.fadeMs)),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Text(
                    text = if (items.isEmpty()) "0 / 0" else "${pagerState.currentPage + 1} / ${items.size}",
                    style = typography.meta,
                    color = colors.onAccent,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = spacing.s4)
                        .clip(RoundedCornerShape(radii.full))
                        .background(scrim)
                        .padding(horizontal = spacing.s4, vertical = spacing.s2)
                        .testTag(ThreadImageViewerCounterTestTagV2),
                )

                ThreadImageViewerTopActionsV2(
                    canSave = canSave,
                    canCopy = canCopy,
                    canShare = canShare,
                    busy = viewer.busy,
                    hasOriginalLink = currentUrl.isNotBlank(),
                    canOpenDisplay = displayController != null,
                    onSave = { dispatch(MediaViewerEventV2.Save) },
                    onCopy = { dispatch(MediaViewerEventV2.CopyImage) },
                    onShare = { dispatch(MediaViewerEventV2.Share) },
                    onOpenOriginal = { runCatching { uriHandler.openUri(currentUrl) } },
                    onOpenDisplay = { showDisplaySheet = true },
                    onClose = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd),
                )

                ThreadImageViewerBottomHudV2(
                    status = viewer.status,
                    canToggleSource = viewer.canToggleSource,
                    showingOriginal = viewer.source == MediaViewerSourceV2.Original,
                    onToggleSource = { dispatch(MediaViewerEventV2.ToggleSource) },
                    onClearStatus = { dispatch(MediaViewerEventV2.ClearStatus) },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }

        if (showDisplaySheet && displayController != null) {
            ThreadImageViewerDisplaySheetV2(
                controller = displayController,
                onDismiss = { showDisplaySheet = false },
            )
        }
    }
}
