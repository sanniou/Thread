package ai.saniou.thread.feature.compose

import ai.saniou.thread.domain.model.ComposerMarkup
import androidx.compose.runtime.Immutable
import ai.saniou.thread.domain.model.SourceCapabilities

/** Where a tool sits in the rail; the grid groups by this. */
enum class ComposerToolGroup(val label: String) {
    Format("格式"),
    Insert("插入"),
    Media("附件"),
    Manage("管理"),
}

/**
 * One composer tool.
 *
 * [keywords] feeds the quick panel's search; [glyph] is text so the design system owns no
 * icon dependency. [markup] is the grammar the tool emits, checked before the button is shown.
 */
enum class ComposerTool(
    val id: String,
    val label: String,
    val glyph: String,
    val group: ComposerToolGroup,
    val keywords: String = "",
    val markup: ComposerMarkup = ComposerMarkup.Markdown,
) {
    Bold("bold", "加粗", "B", ComposerToolGroup.Format, "bold strong 粗体", ComposerMarkup.Markdown),
    Italic("italic", "斜体", "I", ComposerToolGroup.Format, "italic 倾斜", ComposerMarkup.Markdown),
    Strike("strike", "删除线", "S", ComposerToolGroup.Format, "strike 划线", ComposerMarkup.Markdown),
    InlineCode("code", "行内代码", "</>", ComposerToolGroup.Format, "code 代码", ComposerMarkup.Markdown),
    CodeBlock("codeBlock", "代码块", "{ }", ComposerToolGroup.Format, "code block 代码块", ComposerMarkup.Markdown),
    Link("link", "链接", "🔗", ComposerToolGroup.Format, "link url 链接", ComposerMarkup.Markdown),
    Quote("quote", "引用", "❝", ComposerToolGroup.Format, "quote 引用", ComposerMarkup.Markdown),
    BulletList("list", "列表", "•", ComposerToolGroup.Format, "list 列表", ComposerMarkup.Markdown),
    OrderedList("orderedList", "有序列表", "1.", ComposerToolGroup.Format, "ordered list 有序 编号", ComposerMarkup.Markdown),
    Heading("heading", "标题", "H", ComposerToolGroup.Format, "heading 标题", ComposerMarkup.Markdown),
    Spoiler("spoiler", "折叠", "▮", ComposerToolGroup.Format, "spoiler 折叠 隐藏", ComposerMarkup.Markdown),
    Emoji("emoji", "表情", "😀", ComposerToolGroup.Insert, "emoji 表情 颜文字"),
    Mention("mention", "提到用户", "@", ComposerToolGroup.Insert, "mention @ 用户"),
    Hashtag("hashtag", "插入标签", "#", ComposerToolGroup.Insert, "tag # 标签"),
    Phrase("phrase", "短语", "💬", ComposerToolGroup.Insert, "phrase snippet 短语"),
    Dice("dice", "骰子", "🎲", ComposerToolGroup.Insert, "dice roll 骰子"),
    Table("table", "表格", "▦", ComposerToolGroup.Insert, "table 表格", ComposerMarkup.Markdown),
    Callout("callout", "提示块", "▣", ComposerToolGroup.Insert, "callout note 提示", ComposerMarkup.Markdown),
    Details("details", "折叠块", "▤", ComposerToolGroup.Insert, "details 折叠", ComposerMarkup.Markdown),
    LocalDate("date", "本地时间", "🕒", ComposerToolGroup.Insert, "date time 时间", ComposerMarkup.Markdown),
    Math("math", "公式", "∑", ComposerToolGroup.Insert, "math latex 公式", ComposerMarkup.Markdown),
    Toc("toc", "目录", "☰", ComposerToolGroup.Insert, "toc 目录", ComposerMarkup.Markdown),
    Attachment("attachment", "附件", "📎", ComposerToolGroup.Media, "image file 附件"),
    Media("media", "视频/音频", "🎬", ComposerToolGroup.Media, "video audio 媒体"),
    Poll("poll", "投票", "📊", ComposerToolGroup.Media, "poll 投票"),
    Preview("preview", "预览", "👁", ComposerToolGroup.Manage, "preview 预览"),
    Fullscreen("fullscreen", "全屏编辑", "⤢", ComposerToolGroup.Manage, "fullscreen 全屏"),
    QuickPanel("quick", "工具面板", "⌘", ComposerToolGroup.Manage, "tools palette 工具"),
    ;

    val isFormat: Boolean get() = group == ComposerToolGroup.Format

    val isBlock: Boolean
        get() = this in setOf(Table, Callout, Details, LocalDate, Math, Toc)
}

/**
 * Which tools a surface may show.
 *
 * Every flag is a capability/connector answer, never a source id: [markdown] opens the format
 * rail only where the server parses Markdown, [mention]/[hashtag] require the search
 * connector's own autocomplete promise, and [attachment]/[media] follow the picker + upload
 * declarations.
 */
@Immutable
data class ComposerToolAvailability(
    val markdown: Boolean = false,
    val emoticonTokens: Boolean = false,
    val mention: Boolean = false,
    val hashtag: Boolean = false,
    val phrases: Boolean = true,
    val dice: Boolean = false,
    val attachment: Boolean = false,
    val media: Boolean = false,
    val poll: Boolean = false,
    val preview: Boolean = true,
    val fullscreen: Boolean = true,
    val drafts: Boolean = false,
    val warning: Boolean = false,
    val watermark: Boolean = false,
    val originalImage: Boolean = false,
    val author: Boolean = false,
    /** 悄悄话开关：只有服务端确认当前账号是员工时才为 true。 */
    val whisper: Boolean = false,
) {
    fun shows(tool: ComposerTool): Boolean = when (tool) {
        ComposerTool.Bold,
        ComposerTool.Italic,
        ComposerTool.Strike,
        ComposerTool.InlineCode,
        ComposerTool.CodeBlock,
        ComposerTool.Link,
        ComposerTool.Quote,
        ComposerTool.BulletList,
        ComposerTool.OrderedList,
        ComposerTool.Heading,
        ComposerTool.Spoiler,
        ComposerTool.Table,
        ComposerTool.Callout,
        ComposerTool.Details,
        ComposerTool.LocalDate,
        ComposerTool.Math,
        ComposerTool.Toc,
        -> markdown

        ComposerTool.Emoji -> true
        ComposerTool.Mention -> mention
        ComposerTool.Hashtag -> hashtag
        ComposerTool.Phrase -> phrases
        ComposerTool.Dice -> dice
        ComposerTool.Attachment -> attachment
        ComposerTool.Media -> media
        ComposerTool.Poll -> poll
        ComposerTool.Preview -> preview
        ComposerTool.Fullscreen -> fullscreen
        ComposerTool.QuickPanel -> true
    }

    companion object {
        /**
         * Derivation shared by both composers.
         *
         * [mention] and [hashtag] are the search connector's *real* promises
         * (`mentionValidation`, `tagAutocomplete`), so a source without the endpoint keeps the
         * button hidden instead of opening an always-empty suggestion list.
         */
        fun from(
            capabilities: SourceCapabilities,
            attachmentLimit: Int,
            supportsPoll: Boolean,
            supportsPreview: Boolean = true,
            supportsDrafts: Boolean = false,
        ): ComposerToolAvailability = ComposerToolAvailability(
            markdown = capabilities.composerMarkup == ComposerMarkup.Markdown,
            emoticonTokens = capabilities.supportsEmoticonTokens,
            mention = capabilities.search.remote &&
                (capabilities.search.mentionValidation || capabilities.search.userResults),
            hashtag = capabilities.search.tagAutocomplete,
            phrases = true,
            dice = capabilities.supportsDice,
            attachment = attachmentLimit > 0,
            media = capabilities.supportsMediaAttachments,
            poll = supportsPoll,
            preview = supportsPreview,
            fullscreen = true,
            drafts = supportsDrafts,
            warning = capabilities.requiresPostWarning,
            watermark = capabilities.supportsWatermark,
            author = capabilities.supportsAnonymousAuthor,
        )
    }
}

/**
 * Applies one format/block tool to the buffer.
 *
 * Pure and selection-aware: the same function the toolbar calls is the one pinned by
 * `ComposerToolsTest`, so a button cannot silently act on a copy of the text. Returns null
 * for tools that are not text insertions (they open a sheet or dispatch an event).
 */
fun composerApplyTool(
    tool: ComposerTool,
    text: String,
    selection: ComposerSelection,
    dateLabel: String = "",
    /**
     * Level the H button and the `Ctrl/Cmd+Alt+1..4` chords set.
     *
     * Both enter through [composerSetHeading], so the chord and the button cannot drift into
     * two heading grammars.
     */
    headingLevel: Int = DEFAULT_HEADING_LEVEL,
): ComposerTextEdit? = when (tool) {
    ComposerTool.Bold -> composerWrap(text, selection, "**", "**", "加粗")
    ComposerTool.Italic -> composerWrap(text, selection, "*", "*", "斜体")
    ComposerTool.Strike -> composerWrap(text, selection, "~~", "~~", "删除线")
    ComposerTool.InlineCode -> composerWrap(text, selection, "`", "`", "代码")
    ComposerTool.CodeBlock -> composerInsertBlock(text, selection, "```\u0000\n```")
    ComposerTool.Link -> composerWrap(text, selection, "[", "](https://)", "链接文字")
    ComposerTool.Quote -> composerPrefixLines(text, selection, "> ")
    ComposerTool.BulletList -> composerPrefixLines(text, selection, "- ")
    ComposerTool.OrderedList -> composerPrefixLines(text, selection, "1. ")
    ComposerTool.Heading -> composerSetHeading(text, selection, headingLevel)
    ComposerTool.Spoiler -> composerWrap(text, selection, "[spoiler]", "[/spoiler]", "隐藏内容")
    ComposerTool.Table -> composerInsertBlock(
        text,
        selection,
        "| 列 1 | 列 2 |\n| --- | --- |\n| \u0000 |  |",
    )

    ComposerTool.Callout -> composerInsertBlock(
        text,
        selection,
        "> [!note] 提示\n> \u0000",
    )

    ComposerTool.Details -> composerInsertBlock(
        text,
        selection,
        "[details=摘要]\u0000\n[/details]",
    )

    ComposerTool.LocalDate -> composerInsertBlock(
        text,
        selection,
        "[date=${dateLabel.ifBlank { "2026-01-01" }} timezone=\"Asia/Shanghai\"]\u0000[/date]",
    )

    ComposerTool.Math -> composerWrap(text, selection, "$", "$", "E=mc^2")
    ComposerTool.Toc -> composerInsertBlock(text, selection, "[toc]\u0000")
    ComposerTool.Dice -> null
    else -> null
}

/**
 * Applies one keyboard chord through the same tool registry the rail buttons use.
 *
 * The 标题 chords carry a level; every other chord is a plain tool. Nothing here knows how a
 * tool is implemented — it calls [composerApplyTool], which is why the existing
 * `Ctrl/Cmd+B` and the new `Ctrl/Cmd+Shift+7/8/9` cannot diverge.
 */
internal fun composerApplyShortcut(
    chord: ComposerShortcut,
    text: String,
    selection: ComposerSelection,
): ComposerTextEdit? = composerApplyTool(
    tool = chord.tool,
    text = text,
    selection = selection,
    headingLevel = chord.headingLevel ?: DEFAULT_HEADING_LEVEL,
)

/** What the H button sets when no chord named a level (the toolbar's historical `## `). */
const val DEFAULT_HEADING_LEVEL: Int = 2

/** `[2,12]`-style dice snippet; one side 0 collapses to `[n]` like the reference dialog. */
fun composerDiceSnippet(start: Int, end: Int): String {
    val low = minOf(start, end).coerceAtLeast(0)
    val high = maxOf(start, end).coerceAtLeast(0)
    return if (low == 0 || high == 0) "[${maxOf(low, high)}]" else "[$low,$high]"
}
