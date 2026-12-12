package ai.saniou.coreui.design.tokens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Fixed geometry from the contract (§1–§4). Kept beside the tokens so components
 * never carry their own `56.dp` / `560.dp` literals; the static no-magic-number
 * guard can then treat `thread/primitives` as literal-free.
 */
object ThreadLayout {
    /** Every interactive control keeps a 44×44 hit target (contract §3). */
    val minTouchTarget: Dp = 44.dp

    /** Page/section toolbar; title shrinks from `title` to `heading` on scroll. */
    val toolbarHeight: Dp = 56.dp

    /** Desktop sheet is 560 wide at most, bottom sheet full width (contract §4). */
    val sheetMaxWidth: Dp = 560.dp

    /** Dialog is 480 wide at most (contract §4). */
    val dialogMaxWidth: Dp = 480.dp

    /** Wide directory/dialog surface: 560dp, the same measure as a desktop sheet. */
    val wideDialogWidth: Dp = 560.dp

    /** Empty/error copy stops at 480 so a display headline never runs full width. */
    val emptyMaxWidth: Dp = 480.dp

    /** Multiline field starts at two comfortable rows. */
    val multilineFieldMin: Dp = 88.dp

    /** Icon size for the 20dp line icon set (contract §3). */
    val icon: Dp = 20.dp

    /** Inline icon that sits inside a Small button or a meta row. */
    val iconSmall: Dp = 16.dp

    /** Unread dot; 8dp is a graphic, its row carries the hit target. */
    val unreadDot: Dp = 8.dp

    /** Inline unread dot that trails a row's meta line in the board layout. */
    val unreadDotInline: Dp = 6.dp

    /** Member/notification avatar inside a row. */
    val rowAvatar: Dp = 32.dp

    /** Compact avatar of a topic row. */
    val avatarSmall: Dp = 28.dp

    /**
     * 楼中楼 row avatar: one step below the floor avatar, because the row is already indented
     * behind the floor's accent rule and must not read as a second floor.
     */
    val nestedAvatar: Dp = 20.dp

    /** Reader byline avatar (board: 40dp under the title). */
    val avatarMedium: Dp = 40.dp

    /** Composer dock glyph hit target (board: 32dp square, 4dp gap). */
    val iconTouch: Dp = 32.dp

    /** Blue send key of the dock (board: 36dp rounded square). */
    val sendButton: Dp = 36.dp

    /** Right-edge floor rail: 16dp hit strip around a 2dp track (contract §8.3). */
    val floorRailWidth: Dp = 16.dp

    /**
     * Reserved right gutter of the reader: the rail column plus its breathing room.
     *
     * Content is inset by this much instead of letting the rail float over a floor's
     * actions — an overlay that clips 回复 is not a decoration, it is a defect.
     */
    val readerGutter: Dp = 44.dp
    val floorRailTrack: Dp = 2.dp
    val floorRailTick: Dp = 10.dp

    /** Vertical travel of the 180ms reader topic swap (contract §5). */
    val readerSwapShift: Dp = 6.dp

    /** Skeleton block that matches a two-line list row. */
    val skeletonBlock: Dp = 88.dp

    /** Single soft shadow layer under a sheet/dialog (contract §3). */
    val overlayShadow: Dp = 1.dp

    /** Bottom sheets cover at most this fraction of a narrow window. */
    const val bottomSheetHeightFraction: Float = 0.92f

    // ---- shell geometry (contract §1 / §8) -------------------------------------------------

    /** Our own window chrome: a 44dp drag strip that also hosts the window controls. */
    val titleBarHeight: Dp = 44.dp

    /**
     * Left rail: one icon-over-label column at every window width (m28171 board).
     * [railItem] is the 56×56 hit area; the selected plate is 56 wide with a 10dp radius.
     * [railIcon] is the measured glyph size of the board.
     */
    val railWidth: Dp = 72.dp
    val railItem: Dp = 56.dp
    val railIcon: Dp = 22.dp

    /** Contract: the selected rail plate spans the full rail with a 3dp accent edge bar. */
    val railAccentBar: Dp = 3.dp

    /**
     * Compact shell's bottom navigation: 4dp padding + the 44dp icon button + its label,
     * measured at 68dp. Floating overlays (the toast) clear this much instead of guessing.
     */
    val bottomBarHeight: Dp = 68.dp

    /** The workspace window floats 12dp in from the shell's sunken canvas. */
    val canvasInset: Dp = 12.dp

    /** The window's single soft shadow; the panes inside never cast one. */
    val windowShadow: Dp = 8.dp

    /** The window is one 12dp `surfaceRaised` plate; panes are split by 1dp hairlines. */
    val paneRadius: Dp = 12.dp

    /**
     * Resize affordance of the undecorated window: 6dp of every side, 12dp at the
     * corners where two strips meet. Invisible; only the cursor reveals it.
     */
    val windowResizeEdge: Dp = 6.dp
    val windowResizeCorner: Dp = 12.dp

    /** Fixed workspace columns; only the reader absorbs the remaining width. */
    val channelDirectoryWidth: Dp = 240.dp
    val channelListWidth: Dp = 260.dp
    val topicListWidth: Dp = 320.dp
    val feedListWidth: Dp = 360.dp

    /** Hit strip of a draggable pane divider; the visible line stays 1dp inside it. */
    val paneDividerHit: Dp = 8.dp

    /** Board list rows: channel and topic rows are 56dp; the channel tile is 36dp. */
    val listRowHeight: Dp = 56.dp
    val channelTile: Dp = 36.dp

    /** Banner hero on the right of the channel header; hidden entirely when absent. */
    val channelHeaderHeight: Dp = 112.dp
    val channelBannerWidth: Dp = 112.dp

    /** 版块目录 hero: the board's 发现更多板块 strip, only drawn from real artwork. */
    val channelBannerHeight: Dp = 96.dp

    /** Shell breakpoints, measured on the window width (contract §1). */
    val breakpointTwoPane: Dp = 720.dp
    val breakpointThreePane: Dp = 1024.dp
    val breakpointWideRail: Dp = 1440.dp

    /**
     * Width at which Home adds its 320dp right rail beside the reading column.
     *
     * It is measured on the page's own width, not the window's: the 72dp destination rail
     * and the window inset are already spent by the time Home lays out. Below this the rail
     * is not painted at all instead of being squeezed into a second column.
     */
    val breakpointHomeRail: Dp = 1180.dp

    /** Fixed width of Home's right rail (推荐 topics + optional 推荐关注). */
    val homeRailWidth: Dp = 320.dp

    /** Continue-reading grid: four 4:3 tiles per row on the board. */
    val homeGridColumns: Int = 4
}

/**
 * Persisted reader measure (Settings ▸ 阅读宽度) in dp; null keeps the 68-character
 * derivation of [threadReadingMeasure].
 *
 * Provided once by the shell above the pages so the reader, the floor body and the
 * title block all agree without threading a new parameter through every page signature.
 * Dynamic rather than static: the width slider writes on every drag step, and only the
 * composables that actually read a measure should recompose while it moves.
 */
val LocalThreadReadingWidth = compositionLocalOf<Dp?> { null }

/**
 * Persisted reader line-height multiplier (Settings ▸ 行高), relative to the body font
 * size; null keeps the authored body rhythm of [ThreadTypography.body]. Dynamic for the
 * same reason as [LocalThreadReadingWidth] — the 行高 tabs re-measure body text only.
 */
val LocalThreadReadingLineHeight = compositionLocalOf<Float?> { null }

/**
 * The measure a reader gets before Settings ▸ 阅读宽度 has ever been written.
 *
 * A real default, not "whatever the pane is": a 1920px window and a 1440px window must
 * paint the same reading column, or the body, the poll card and the title block stretch
 * with the window and a long line becomes unreadable. 720dp is the same default
 * `ReadingMeasure` uses for the article page, so the two reading surfaces agree.
 */
val ThreadDefaultReadingWidth: Dp = 720.dp

/**
 * Reader measure of contract §2: the persisted 阅读宽度, or [ThreadDefaultReadingWidth]
 * when the reader has not chosen one.
 *
 * This used to fall back to a 68-character derivation (≈530dp at the authored 15sp body).
 * That derivation is a *character* ceiling, but callers apply it as `widthIn(max = …)`, so
 * it read as a hard 530dp column on a wide window while a null-measure host (previews, the
 * screenshot harness) got no ceiling at all and stretched to 1057px. One real default fixes
 * both ends and makes 1920 render exactly like 1440.
 *
 * @param characters retained for call sites that still pass a character budget; ignored by
 *   the default now that a dp default exists (kept so the signature does not churn).
 * @param style unused by the default for the same reason; kept for source compatibility.
 * @param width persisted reader width (Settings ▸ 阅读宽度) in dp. Non-null and positive
 *   wins; null/zero falls back to [ThreadDefaultReadingWidth].
 */
@Composable
fun threadReadingMeasure(
    characters: Int = 68,
    style: TextStyle = ThreadTheme.typography.body,
    width: Dp? = LocalThreadReadingWidth.current,
): Dp {
    val configuredWidth = width?.takeIf { it > 0.dp }
    return configuredWidth ?: ThreadDefaultReadingWidth
}

/**
 * Applies the persisted reader line height to a body step.
 *
 * `readerLineHeight` is a multiplier of the font size (1.65 by default in Settings ▸
 * 行高), not a raw sp value: growing the type scale must grow the leading with it.
 * Null keeps the step's authored rhythm, which is what previews and screenshot tests see.
 */
@Composable
fun threadReadingBodyStyle(
    style: TextStyle = ThreadTheme.typography.body,
): TextStyle {
    val multiplier = LocalThreadReadingLineHeight.current ?: return style
    val size = style.fontSize
    if (!size.isSp) return style
    return style.copy(lineHeight = size * threadReaderLineHeight(multiplier))
}

/** Clamps a persisted reader line-height multiplier to the range Settings writes. */
fun threadReaderLineHeight(lineHeight: Float): Float =
    if (lineHeight.isNaN()) {
        Thread_READER_LINE_HEIGHT_DEFAULT
    } else {
        lineHeight.coerceIn(Thread_READER_LINE_HEIGHT_MIN, Thread_READER_LINE_HEIGHT_MAX)
    }

const val Thread_READER_LINE_HEIGHT_MIN = 1.2f
const val Thread_READER_LINE_HEIGHT_MAX = 2.2f
const val Thread_READER_LINE_HEIGHT_DEFAULT = 1.65f
