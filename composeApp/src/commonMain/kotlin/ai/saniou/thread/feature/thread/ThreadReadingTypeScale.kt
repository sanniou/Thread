package ai.saniou.thread.feature.thread

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified

/**
 * Reading-scoped body size.
 *
 * 外观→字号 is a global preference: it also scales chrome, menus and every other page. The
 * reader's complaint here is narrower ("this topic's body is too small"), so the reading page
 * owns a second, deliberately separate multiplier. It is persisted on its own file, applied
 * only to post bodies, and clamped to the same 85–140% range the global setting uses so the
 * two controls cannot contradict each other's bounds.
 */
internal const val READING_TYPE_MIN_PERCENT = 85
internal const val READING_TYPE_MAX_PERCENT = 140
internal const val READING_TYPE_STEP_PERCENT = 5

/** The default; the value the reset chip restores. */
internal const val READING_TYPE_DEFAULT_PERCENT = 100

@Stable
data class ThreadReadingTypeScale(
    val percent: Int = READING_TYPE_DEFAULT_PERCENT,
) {
    /** False at the lower bound: the A− control is disabled instead of doing nothing. */
    val canDecrease: Boolean get() = percent > READING_TYPE_MIN_PERCENT

    /** False at the upper bound: the A+ control is disabled instead of doing nothing. */
    val canIncrease: Boolean get() = percent < READING_TYPE_MAX_PERCENT

    /** False at the default: the value chip has nothing to reset and says so. */
    val canReset: Boolean get() = percent != READING_TYPE_DEFAULT_PERCENT

    val factor: Float get() = percent / 100f

    val label: String get() = "$percent%"

    /** One step; a request beyond a bound returns the same value, never a wrapped one. */
    fun step(direction: Int): ThreadReadingTypeScale = when {
        direction < 0 && canDecrease ->
            copy(percent = (percent - READING_TYPE_STEP_PERCENT).coerceAtLeast(READING_TYPE_MIN_PERCENT))
        direction > 0 && canIncrease ->
            copy(percent = (percent + READING_TYPE_STEP_PERCENT).coerceAtMost(READING_TYPE_MAX_PERCENT))
        else -> this
    }

    fun reset(): ThreadReadingTypeScale = copy(percent = READING_TYPE_DEFAULT_PERCENT)
}

/**
 * Scales only the two typographic metrics of a body style.
 *
 * `letterSpacing`/`fontFeatureSettings` are left alone: scaling them would change the shape of
 * the text, not its size. An unspecified metric stays unspecified so a caller's own default is
 * not overwritten by a fabricated sp value.
 */
internal fun scaleReadingBodyStyle(
    base: TextStyle,
    scale: ThreadReadingTypeScale,
): TextStyle {
    if (scale.percent == READING_TYPE_DEFAULT_PERCENT) return base
    return base.copy(
        fontSize = if (base.fontSize.isSpecified) base.fontSize * scale.factor else base.fontSize,
        lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * scale.factor else base.lineHeight,
    )
}

/** The tiny file the reading size lives in; `null` means "this platform has no file". */
internal interface ThreadReadingTypeScaleFile {
    fun read(): String?
    fun write(text: String)
}

internal class FileThreadReadingTypeScaleStore(
    private val file: ThreadReadingTypeScaleFile? = platformThreadReadingTypeScaleFile(),
) {
    fun load(): ThreadReadingTypeScale {
        val raw = runCatching { file?.read()?.trim()?.toIntOrNull() }.getOrNull()
            ?: return ThreadReadingTypeScale()
        return ThreadReadingTypeScale(
            raw.coerceIn(READING_TYPE_MIN_PERCENT, READING_TYPE_MAX_PERCENT),
        )
    }

    /** IO failures are swallowed: the session keeps the value, the next launch falls back. */
    fun save(scale: ThreadReadingTypeScale) {
        runCatching { file?.write(scale.percent.toString()) }
    }
}

/** Compose state for the control row; the store is the only place that touches disk. */
@Stable
class ThreadReadingTypeScaleState internal constructor(
    private val store: FileThreadReadingTypeScaleStore,
) {
    var scale by mutableStateOf(store.load())
        private set

    fun step(direction: Int) = applyScale(scale.step(direction))

    fun reset() = applyScale(scale.reset())

    private fun applyScale(next: ThreadReadingTypeScale) {
        if (next == scale) return
        scale = next
        store.save(next)
    }
}

@Composable
internal fun rememberThreadReadingTypeScale(): ThreadReadingTypeScaleState =
    remember { ThreadReadingTypeScaleState(FileThreadReadingTypeScaleStore()) }

/**
 * What post bodies read.
 *
 * The default keeps every surface that composes a row without a reading page (previews,
 * reducer tests, the tree's first composition) at the global size.
 */
internal expect fun platformThreadReadingTypeScaleFile(): ThreadReadingTypeScaleFile?
