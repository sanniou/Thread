package ai.saniou.coreui.widgets

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Color.Companion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalUriHandler
import ai.saniou.coreui.composition.LocalContentLinkHandler

/**
 * 定义一个可点击的文本模式
 *
 * @param tag 此模式在 AnnotatedString 中的唯一标识符
 * @param regex 用于查找匹配项的正则表达式。通常，捕获组1 (`groupValues[1]`) 的内容会被用作回调参数，如果不存在则使用整个匹配项。
 * @param onClick 点击匹配项时触发的回调，参数为匹配到的文本
 */
data class ClickablePattern(
    val tag: String,
    val regex: Regex,
    val onClick: (String) -> Unit,
)

/**
 * 空白行处理策略
 */
enum class BlankLinePolicy {
    /** 不处理，保留所有空白行 */
    KEEP,

    /** 将连续的空白行合并为一行 */
    COLLAPSE,

    /** 移除所有空白行 */
    REMOVE
}


/**
 * 支持简单HTML标签的文本组件
 *
 * 通过一个健壮的、基于栈的解析器，支持以下特性：
 * - 嵌套标签: `<b><i>bold and italic</i></b>`
 * - 颜色: `<font color="#789922">color text</font>` or `<font color="green">color text</font>`
 * - 样式: `<b>`, `<i>`, `<u>`
 * - 链接: `<a href="https://example.com">link</a>`
 * - 换行: `<br>`
 * - 隐藏内容/黑条: `[h]content[/h]`，点击可切换显示/隐藏状态
 * - 自定义引用匹配: 通过 `referencePattern` 实现对特定模式（如 `>>No.12345 or /t/50000001 or >>12345`）的点击支持
 * - 空白行处理: 通过 `blankLinePolicy` 控制空白行的显示
 */
@Composable
fun RichText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    clickablePatterns: List<ClickablePattern> = emptyList(),
    onLinkClick: ((String) -> Unit)? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    maxLines: Int = Int.MAX_VALUE,
    blankLinePolicy: BlankLinePolicy = BlankLinePolicy.KEEP,
    color: Color = Color.Unspecified,
    spoilerBackgroundColor: Color = MaterialTheme.colorScheme.primary,
    disableSpoilerProcessing: Boolean = false,
) {
    val linkColor = MaterialTheme.colorScheme.primary
    val uriHandler = LocalUriHandler.current
    val rootLinkHandler = LocalContentLinkHandler.current
    val linkClickHandler = onLinkClick ?: rootLinkHandler ?: { url -> uriHandler.openUri(url) }

    val revealedSpoilers = remember { mutableStateListOf<Int>() }

    // 预处理：将 [h] 转换为 <spoiler> 标签
    // 如果 disableSpoilerProcessing 为 true，则假设外部已经处理过了（例如通过 SmartRichText 插件）
    val processedText = remember(text, disableSpoilerProcessing) {
        if (disableSpoilerProcessing) {
            text
        } else {
            text.replace(Regex("\\[h]", RegexOption.IGNORE_CASE), "<spoiler>")
                .replace(Regex("\\[/h]", RegexOption.IGNORE_CASE), "</spoiler>")
        }
    }

    val annotatedString = remember(
        processedText,
        clickablePatterns,
        style,
        linkColor,
        blankLinePolicy,
        revealedSpoilers.toList(),
        spoilerBackgroundColor
    ) {
        val styledText = parseHtml(
            html = processedText,
            linkColor = linkColor,
            blankLinePolicy = blankLinePolicy,
            onLinkClick = linkClickHandler,
            revealedSpoilers = revealedSpoilers.toSet(),
            onSpoilerClick = { id ->
                if (id in revealedSpoilers) revealedSpoilers.remove(id) else revealedSpoilers.add(id)
            },
            spoilerBackgroundColor = spoilerBackgroundColor
        )
        applyClickableAnnotations(styledText, clickablePatterns, linkColor)
    }

    Text(
        text = annotatedString,
        modifier = modifier,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
        color = color
    )
}
