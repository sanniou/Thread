package ai.saniou.thread.ui.pages.channels

import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.coreui.design.tokens.threadReadingBodyStyle
import ai.saniou.coreui.design.tokens.threadReadingMeasure
import ai.saniou.coreui.components.content.BodyMarkup
import ai.saniou.coreui.components.content.LocalBodyDisplay
import ai.saniou.coreui.components.content.insertCjkLatinSpacing
import ai.saniou.coreui.components.content.withQuoteRefs
import ai.saniou.coreui.components.patterns.threadBodyLongPress
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.SpanStyle

/**
 * 楼层正文：走真实的 BodyMarkup 解析（HTML/Markdown、粗斜体、代码、标题、引用），
 * 再用设计栈的 token 排版。
 *
 * The parser is the same one the old reading surface used, so a Tieba HTML payload and a
 * Discourse Markdown payload produce the same inline styles; only the type scale differs.
 * Spoiler bodies are not rendered here yet — the parser's summary projection is shown
 * instead of leaking `<details>` markup into the text.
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
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val accent = colors.accent
    val pangu = LocalBodyDisplay.current.panguSpacing
    val annotated: AnnotatedString = remember(source, onQuoteRef, accent, pangu) {
        val spaced = if (pangu) insertCjkLatinSpacing(source) else source
        val parsed = BodyMarkup.parse(spaced)
        if (onQuoteRef == null) {
            parsed
        } else {
            parsed.withQuoteRefs(style = SpanStyle(color = accent), onQuoteRef = onQuoteRef)
        }
    }
    // The measure and the leading are the persisted reader settings; both locals keep
    // their current defaults, so a preview without a shell still paints the authored column.
    var layout by remember(annotated) { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text = annotated,
        style = threadReadingBodyStyle(typography.body).copy(color = colors.ink),
        // Same order rule as PostContent: the ceiling has to be applied before the fill,
        // or the fill wins and the body runs the whole pane width.
        modifier = modifier
            .widthIn(max = threadReadingMeasure())
            .fillMaxWidth()
            .threadBodyLongPress(annotated, { layout }, onLongPressCopy),
        onTextLayout = { layout = it },
    )
}
