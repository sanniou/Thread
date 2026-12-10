package ai.saniou.thread.ui.pages.compose

import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.primitives.threadFocusRing
import ai.saniou.coreui.design.primitives.threadKeyboardFocusVisible
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** The formatting keys of the board's 富文本发帖 toolbar. */
internal enum class ComposeMarkupTool { Bold, Italic, Link, Image, Code, Quote, List, Table }

/**
 * Applies one toolbar key to the real buffer.
 *
 * The rules are pure so the coordinator can unit-test them without a composition:
 * - Bold/italic wrap the selection, or insert and select a placeholder so typing replaces it.
 * - Link/image wrap a selection as the label and select the `https://` stub; with no
 *   selection the label placeholder is selected first.
 * - Code is inline for a caret/single line and fenced when the selection already spans lines.
 * - Quote/list are line grammars: every touched line is prefixed once, and an already
 *   prefixed line is left alone, so a second press cannot stack `> > >`.
 * - Table inserts a complete GFM skeleton on its own block and selects the first header cell,
 *   so the very next typing replaces the placeholder instead of appending after it.
 */
internal fun applyComposeTool(value: TextFieldValue, tool: ComposeMarkupTool): TextFieldValue =
    when (tool) {
        ComposeMarkupTool.Bold -> composeWrap(value, before = "**", after = "**", placeholder = "粗体")
        ComposeMarkupTool.Italic -> composeWrap(value, before = "*", after = "*", placeholder = "斜体")
        ComposeMarkupTool.Link -> composeInsertLink(value, image = false)
        ComposeMarkupTool.Image -> composeInsertLink(value, image = true)
        ComposeMarkupTool.Code -> {
            val selected = composeSelectedText(value)
            if ('\n' in selected) {
                composeWrap(value, before = "```\n", after = "\n```", placeholder = "代码")
            } else {
                composeWrap(value, before = "`", after = "`", placeholder = "代码")
            }
        }
        ComposeMarkupTool.Quote -> composePrefixLines(value, prefix = "> ")
        ComposeMarkupTool.List -> composePrefixLines(value, prefix = "- ")
        ComposeMarkupTool.Table -> composeInsertTable(value)
    }

/**
 * Inserts the GFM table skeleton at the caret.
 *
 * The block is separated from neighbouring text by blank lines (if needed) because Discourse's
 * Markdown parser only recognises a table that starts on its own line; without the separator the
 * first row would be read as a paragraph with pipes. The first header cell comes back selected.
 */
internal fun composeInsertTable(value: TextFieldValue): TextFieldValue {
    val (start, end) = composeSelection(value)
    val needsLead = start > 0 && value.text[start - 1] != '\n'
    val needsTrail = end < value.text.length && value.text[end] != '\n'
    val prefix = if (needsLead) "\n\n" else ""
    val suffix = if (needsTrail) "\n\n" else ""
    val snippet = "| 列 1 | 列 2 |\n| --- | --- |\n| 内容 | 内容 |"
    val inserted = prefix + snippet + suffix
    val next = value.text.substring(0, start) + inserted + value.text.substring(end)
    val headerStart = start + prefix.length + 2
    return TextFieldValue(next, TextRange(headerStart, headerStart + 3))
}

/** Inserts [snippet] at the caret or replaces the selection. */
internal fun composeInsert(value: TextFieldValue, snippet: String): TextFieldValue {
    val (start, end) = composeSelection(value)
    val next = value.text.substring(0, start) + snippet + value.text.substring(end)
    return TextFieldValue(next, TextRange(start + snippet.length))
}

/** Wraps the selection (or selects the placeholder) with [before]/[after]. */
internal fun composeWrap(
    value: TextFieldValue,
    before: String,
    after: String,
    placeholder: String,
): TextFieldValue {
    val (start, end) = composeSelection(value)
    val selected = value.text.substring(start, end)
    val body = selected.ifEmpty { placeholder }
    val next = value.text.substring(0, start) + before + body + after + value.text.substring(end)
    val bodyStart = start + before.length
    return TextFieldValue(next, TextRange(bodyStart, bodyStart + body.length))
}

/**
 * Prefixes every line touched by the selection.
 *
 * The rewritten lines stay selected so a second press acts on the same range instead of a
 * stale caret offset. Empty lines are prefixed too: a quote marker on an empty line is how
 * the user starts a multi-line quote.
 */
internal fun composePrefixLines(value: TextFieldValue, prefix: String): TextFieldValue {
    if (prefix.isEmpty()) return value
    val (start, end) = composeSelection(value)
    val lineStart = composeLineStart(value.text, start)
    val lineEnd = composeLineEnd(value.text, end)
    val lines = value.text.substring(lineStart, lineEnd).split('\n')
    val rewritten = lines.joinToString("\n") { line ->
        if (line.startsWith(prefix)) line else prefix + line
    }
    val next = value.text.substring(0, lineStart) + rewritten + value.text.substring(lineEnd)
    return TextFieldValue(next, TextRange(lineStart, lineStart + rewritten.length))
}

/** Inserts `[label](https://)` or `![alt](https://)` and selects the part to type over. */
private fun composeInsertLink(value: TextFieldValue, image: Boolean): TextFieldValue {
    val (start, end) = composeSelection(value)
    val selected = value.text.substring(start, end)
    val open = if (image) "![" else "["
    val label = selected.ifEmpty { if (image) "图片说明" else "链接文字" }
    val url = "https://"
    val inserted = "$open$label]($url)"
    val next = value.text.substring(0, start) + inserted + value.text.substring(end)
    val labelStart = start + open.length
    val urlStart = labelStart + label.length + 2
    val selection = if (selected.isEmpty()) {
        TextRange(labelStart, labelStart + label.length)
    } else {
        TextRange(urlStart, urlStart + url.length)
    }
    return TextFieldValue(next, selection)
}

private fun composeSelectedText(value: TextFieldValue): String {
    val (start, end) = composeSelection(value)
    return value.text.substring(start, end)
}

private fun composeSelection(value: TextFieldValue): Pair<Int, Int> {
    val length = value.text.length
    val start = minOf(value.selection.start, value.selection.end).coerceIn(0, length)
    val end = maxOf(value.selection.start, value.selection.end).coerceIn(0, length)
    return start to end
}

private fun composeLineStart(text: String, offset: Int): Int {
    val safe = offset.coerceIn(0, text.length)
    if (safe == 0) return 0
    val newline = text.lastIndexOf('\n', safe - 1)
    return if (newline < 0) 0 else newline + 1
}

private fun composeLineEnd(text: String, offset: Int): Int {
    val safe = offset.coerceIn(0, text.length)
    val newline = text.indexOf('\n', safe)
    return if (newline < 0) text.length else newline
}

/**
 * The body editor.
 *
 * [ThreadField] only owns a `String`, which cannot express where the caret sits; the toolbar
 * must edit the real field, so this is a `BasicTextField` over [TextFieldValue] with the same
 * surface/focus-ring chrome as the shared multiline field. The field scrolls internally above
 * [ThreadComposeLayout.BodyMaxHeight] instead of growing the page without bound.
 */
@Composable
internal fun ComposeBodyField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    fieldModifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radius
    val spacing = ThreadTheme.spacing
    val shape = RoundedCornerShape(radii.md)
    var focused by remember { mutableStateOf(false) }
    val keyboardFocus = threadKeyboardFocusVisible(focused)
    val outline = when {
        !enabled -> colors.hairline
        focused -> colors.focusRing
        else -> colors.hairline
    }
    val textColor = if (enabled) colors.ink else colors.inkDisabled

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(
                min = ThreadComposeLayout.BodyMinHeight,
                max = ThreadComposeLayout.BodyMaxHeight,
            )
            .threadFocusRing(keyboardFocus, radii.md, colors.focusRing)
            .clip(shape)
            .background(if (enabled) colors.surfaceRaised else colors.surfaceSunken)
            .border(ThreadComposeLayout.HairlineWidth, outline, shape)
            .padding(horizontal = spacing.s12, vertical = spacing.s12)
            .then(fieldModifier),
    ) {
        if (value.text.isEmpty()) {
            BasicText(
                text = "写点什么…",
                style = typography.body.copy(color = colors.inkMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ThreadComposeLayout.BodyMinHeight)
                .then(
                    if (focusRequester == null) {
                        Modifier
                    } else {
                        Modifier.focusRequester(focusRequester)
                    },
                )
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    contentDescription = "正文"
                    if (!enabled) disabled()
                },
            enabled = enabled,
            textStyle = typography.body.copy(color = textColor),
            cursorBrush = SolidColor(colors.accent),
            minLines = 6,
            maxLines = Int.MAX_VALUE,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Default,
            ),
        )
    }
}

/**
 * Formatting rail of the composer.
 *
 * [trailing] is the page's live character counter; the emoji key is part of the rail because
 * it inserts text at the caret like every other key. Poll/attachment tools deliberately live
 * beside their own section instead of here, so the rail stays one visual group.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComposeToolbar(
    enabled: Boolean,
    onTool: (ComposeMarkupTool) -> Unit,
    emojiOpen: Boolean,
    onToggleEmoji: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = ThreadTheme.colors
    val spacing = ThreadTheme.spacing
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ComposeMarkupTool.entries.forEach { tool ->
            ThreadIconButton(
                contentDescription = tool.description,
                onClick = { onTool(tool) },
                enabled = enabled,
                size = ThreadIconButtonSize.Small,
                variant = ThreadIconButtonVariant.Plain,
            ) {
                ComposeToolGlyph(
                    tool = tool,
                    tint = if (enabled) colors.inkSecondary else colors.inkDisabled,
                )
            }
        }
        ThreadIconButton(
            contentDescription = if (emojiOpen) "收起表情" else "插入表情",
            onClick = onToggleEmoji,
            enabled = enabled,
            size = ThreadIconButtonSize.Small,
            variant = if (emojiOpen) ThreadIconButtonVariant.Tonal else ThreadIconButtonVariant.Plain,
        ) {
            ThreadIcon(
                name = ThreadIconName.Emoji,
                size = ThreadLayout.iconSmall,
                tint = if (enabled) colors.inkSecondary else colors.inkDisabled,
            )
        }
        if (trailing != null) trailing()
    }
}

private val ComposeMarkupTool.description: String
    get() = when (this) {
        ComposeMarkupTool.Bold -> "加粗"
        ComposeMarkupTool.Italic -> "斜体"
        ComposeMarkupTool.Link -> "插入链接"
        ComposeMarkupTool.Image -> "插入图片"
        ComposeMarkupTool.Code -> "插入代码"
        ComposeMarkupTool.Quote -> "引用"
        ComposeMarkupTool.List -> "无序列表"
        ComposeMarkupTool.Table -> "插入表格"
    }

/** Closed rail glyphs: typographic B/I/`</>` plus line art for link/quote/list. */
@Composable
private fun ComposeToolGlyph(tool: ComposeMarkupTool, tint: Color) {
    val typography = ThreadTheme.typography
    when (tool) {
        ComposeMarkupTool.Bold -> BasicText(
            text = "B",
            style = typography.bodyStrong.copy(color = tint),
        )
        ComposeMarkupTool.Italic -> BasicText(
            text = "I",
            style = typography.bodyStrong.copy(color = tint, fontStyle = FontStyle.Italic),
        )
        ComposeMarkupTool.Code -> BasicText(
            text = "</>",
            style = typography.label.copy(color = tint, fontFamily = FontFamily.Monospace),
        )
        ComposeMarkupTool.Image -> ThreadIcon(
            name = ThreadIconName.Image,
            size = ThreadLayout.icon,
            tint = tint,
        )
        ComposeMarkupTool.Link -> Canvas(Modifier.size(ThreadLayout.icon)) {
            val stroke = 1.5.dp.toPx()
            val linkWidth = size.width * 0.38f
            val linkHeight = size.height * 0.30f
            val corner = CornerRadius(linkHeight / 2f, linkHeight / 2f)
            rotate(-45f) {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.07f, (size.height - linkHeight) / 2f),
                    size = Size(linkWidth, linkHeight),
                    cornerRadius = corner,
                    style = Stroke(stroke),
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.55f, (size.height - linkHeight) / 2f),
                    size = Size(linkWidth, linkHeight),
                    cornerRadius = corner,
                    style = Stroke(stroke),
                )
            }
        }
        ComposeMarkupTool.Quote -> Canvas(Modifier.size(ThreadLayout.icon)) {
            val stroke = 2.dp.toPx()
            listOf(0.10f, 0.46f).forEach { x ->
                drawLine(
                    color = tint,
                    start = Offset(size.width * x, size.height * 0.28f),
                    end = Offset(size.width * (x + 0.20f), size.height * 0.28f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = tint,
                    start = Offset(size.width * x, size.height * 0.28f),
                    end = Offset(size.width * (x - 0.05f), size.height * 0.62f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
        ComposeMarkupTool.List -> Canvas(Modifier.size(ThreadLayout.icon)) {
            val stroke = 1.5.dp.toPx()
            listOf(0.24f, 0.50f, 0.76f).forEach { y ->
                drawCircle(
                    color = tint,
                    radius = 1.4.dp.toPx(),
                    center = Offset(size.width * 0.14f, size.height * y),
                )
                drawLine(
                    color = tint,
                    start = Offset(size.width * 0.32f, size.height * y),
                    end = Offset(size.width * 0.90f, size.height * y),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
        ComposeMarkupTool.Table -> BasicText(
            text = "▦",
            style = typography.title.copy(color = tint),
            maxLines = 1,
        )
    }
}

/** Plain-Unicode emoji; source-specific emoticon tokens are a different grammar. */
private val ComposeEmojiPalette: List<String> = listOf(
    "😀", "😂", "🥹", "😍", "🤔", "👍", "👏", "❤️", "🎉", "🔥", "✨", "😭",
)

/** Inline strip: twelve choices fit one scan; larger pickers use the shared sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComposeEmojiRow(
    enabled: Boolean,
    onInsert: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = ThreadTheme.spacing
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.s2),
        verticalArrangement = Arrangement.spacedBy(spacing.s2),
    ) {
        ComposeEmojiPalette.forEach { emoji ->
            ThreadIconButton(
                contentDescription = "插入表情 $emoji",
                onClick = { onInsert(emoji) },
                enabled = enabled,
                size = ThreadIconButtonSize.Small,
                variant = ThreadIconButtonVariant.Plain,
            ) {
                BasicText(
                    text = emoji,
                    style = typography.heading.copy(color = colors.ink),
                    maxLines = 1,
                )
            }
        }
    }
}
