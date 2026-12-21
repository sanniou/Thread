package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.components.content.ThreadRichBody as CoreThreadRichBody
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingBodyStyle
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.thread.feature.thread.LocalThreadReading
import ai.saniou.thread.feature.thread.scaleReadingBodyStyle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow

/**
 * 楼层正文：走真实的 BodyMarkup 解析（HTML/Markdown、粗斜体、代码、标题、引用、剧透、
 * 内联表情、链接预览），再用设计栈的 token 排版。
 *
 * The shared content renderer owns the markup grammar; this wrapper only supplies the design
 * tokens (reading measure, reading-scoped body scale, body leading) so a post body, a boost
 * body and a summary all parse identically and differ only in type scale.
 *
 * `>>No.N` references become chips when [onQuoteRef] is provided. NMB's number is a post
 * id, so the click must resolve through the reference endpoint; a floor jump would ask the
 * pager for page 65-million-something.
 */
@Composable
internal fun ThreadRichBody(
    source: String,
    modifier: Modifier = Modifier,
    onQuoteRef: ((Long) -> Unit)? = null,
    /** Press-and-hold copies the body; links and consumed presses keep their gesture. */
    onLongPressCopy: (() -> Unit)? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    /** TOC jump target: the heading text the reader picked, marked in the OP body. */
    focusText: String? = null,
    /** Bumped on every TOC tap so a repeated tap re-marks the same heading. */
    focusNonce: Int = 0,
) {
    val typography = ThreadTheme.typography
    val style = scaleReadingBodyStyle(
        threadReadingBodyStyle(typography.body),
        LocalThreadReading.current.bodyScale,
    )
    CoreThreadRichBody(
        source = source,
        modifier = modifier
            .widthIn(max = threadReadingMeasure())
            .fillMaxWidth(),
        style = style,
        color = ThreadTheme.colors.ink,
        maxLines = maxLines,
        overflow = overflow,
        onQuoteRef = onQuoteRef,
        focusText = focusText,
        focusNonce = focusNonce,
        onLongPressCopy = onLongPressCopy,
    )
}
