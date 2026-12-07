package ai.saniou.thread.v2.compose

import ai.saniou.thread.domain.model.ComposerMarkup
import androidx.compose.runtime.Immutable
import ai.saniou.thread.domain.model.SourceCapabilities

/** Where a tool sits in the rail; the grid groups by this. */
enum class ComposerToolGroupV2(val label: String) {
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
enum class ComposerToolV2(
    val id: String,
    val label: String,
    val glyph: String,
    val group: ComposerToolGroupV2,
    val keywords: String = "",
    val markup: ComposerMarkup = ComposerMarkup.Markdown,
) {
    Bold("bold", "加粗", "B", ComposerToolGroupV2.Format, "bold strong 粗体", ComposerMarkup.Markdown),
    Italic("italic", "斜体", "I", ComposerToolGroupV2.Format, "italic 倾斜", ComposerMarkup.Markdown),
    Strike("strike", "删除线", "S", ComposerToolGroupV2.Format, "strike 划线", ComposerMarkup.Markdown),
    InlineCode("code", "行内代码", "</>", ComposerToolGroupV2.Format, "code 代码", ComposerMarkup.Markdown),
    CodeBlock("codeBlock", "代码块", "{ }", ComposerToolGroupV2.Format, "code block 代码块", ComposerMarkup.Markdown),
    Link("link", "链接", "🔗", ComposerToolGroupV2.Format, "link url 链接", ComposerMarkup.Markdown),
    Quote("quote", "引用", "❝", ComposerToolGroupV2.Format, "quote 引用", ComposerMarkup.Markdown),
    BulletList("list", "列表", "•", ComposerToolGroupV2.Format, "list 列表", ComposerMarkup.Markdown),
    OrderedList("orderedList", "有序列表", "1.", ComposerToolGroupV2.Format, "ordered list 有序 编号", ComposerMarkup.Markdown),
    Heading("heading", "标题", "H", ComposerToolGroupV2.Format, "heading 标题", ComposerMarkup.Markdown),
    Spoiler("spoiler", "折叠", "▮", ComposerToolGroupV2.Format, "spoiler 折叠 隐藏", ComposerMarkup.Markdown),
    Emoji("emoji", "表情", "😀", ComposerToolGroupV2.Insert, "emoji 表情 颜文字"),
    Mention("mention", "提到用户", "@", ComposerToolGroupV2.Insert, "mention @ 用户"),
    Hashtag("hashtag", "插入标签", "#", ComposerToolGroupV2.Insert, "tag # 标签"),
    Phrase("phrase", "短语", "💬", ComposerToolGroupV2.Insert, "phrase snippet 短语"),
    Dice("dice", "骰子", "🎲", ComposerToolGroupV2.Insert, "dice roll 骰子"),
    Table("table", "表格", "▦", ComposerToolGroupV2.Insert, "table 表格", ComposerMarkup.Markdown),
    Callout("callout", "提示块", "▣", ComposerToolGroupV2.Insert, "callout note 提示", ComposerMarkup.Markdown),
    Details("details", "折叠块", "▤", ComposerToolGroupV2.Insert, "details 折叠", ComposerMarkup.Markdown),
    LocalDate("date", "本地时间", "🕒", ComposerToolGroupV2.Insert, "date time 时间", ComposerMarkup.Markdown),
    Math("math", "公式", "∑", ComposerToolGroupV2.Insert, "math latex 公式", ComposerMarkup.Markdown),
    Toc("toc", "目录", "☰", ComposerToolGroupV2.Insert, "toc 目录", ComposerMarkup.Markdown),
    Attachment("attachment", "附件", "📎", ComposerToolGroupV2.Media, "image file 附件"),
    Media("media", "视频/音频", "🎬", ComposerToolGroupV2.Media, "video audio 媒体"),
    Poll("poll", "投票", "📊", ComposerToolGroupV2.Media, "poll 投票"),
    Preview("preview", "预览", "👁", ComposerToolGroupV2.Manage, "preview 预览"),
    Fullscreen("fullscreen", "全屏编辑", "⤢", ComposerToolGroupV2.Manage, "fullscreen 全屏"),
    QuickPanel("quick", "工具面板", "⌘", ComposerToolGroupV2.Manage, "tools palette 工具"),
    ;

    val isFormat: Boolean get() = group == ComposerToolGroupV2.Format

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
data class ComposerToolAvailabilityV2(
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
) {
    fun shows(tool: ComposerToolV2): Boolean = when (tool) {
        ComposerToolV2.Bold,
        ComposerToolV2.Italic,
        ComposerToolV2.Strike,
        ComposerToolV2.InlineCode,
        ComposerToolV2.CodeBlock,
        ComposerToolV2.Link,
        ComposerToolV2.Quote,
        ComposerToolV2.BulletList,
        ComposerToolV2.OrderedList,
        ComposerToolV2.Heading,
        ComposerToolV2.Spoiler,
        ComposerToolV2.Table,
        ComposerToolV2.Callout,
        ComposerToolV2.Details,
        ComposerToolV2.LocalDate,
        ComposerToolV2.Math,
        ComposerToolV2.Toc,
        -> markdown

        ComposerToolV2.Emoji -> true
        ComposerToolV2.Mention -> mention
        ComposerToolV2.Hashtag -> hashtag
        ComposerToolV2.Phrase -> phrases
        ComposerToolV2.Dice -> dice
        ComposerToolV2.Attachment -> attachment
        ComposerToolV2.Media -> media
        ComposerToolV2.Poll -> poll
        ComposerToolV2.Preview -> preview
        ComposerToolV2.Fullscreen -> fullscreen
        ComposerToolV2.QuickPanel -> true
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
        ): ComposerToolAvailabilityV2 = ComposerToolAvailabilityV2(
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
 * `ComposerToolsV2Test`, so a button cannot silently act on a copy of the text. Returns null
 * for tools that are not text insertions (they open a sheet or dispatch an event).
 */
fun composerApplyToolV2(
    tool: ComposerToolV2,
    text: String,
    selection: ComposerSelectionV2,
    dateLabel: String = "",
    /**
     * Level the H button and the `Ctrl/Cmd+Alt+1..4` chords set.
     *
     * Both enter through [composerSetHeadingV2], so the chord and the button cannot drift into
     * two heading grammars.
     */
    headingLevel: Int = DEFAULT_HEADING_LEVEL_V2,
): ComposerTextEditV2? = when (tool) {
    ComposerToolV2.Bold -> composerWrapV2(text, selection, "**", "**", "加粗")
    ComposerToolV2.Italic -> composerWrapV2(text, selection, "*", "*", "斜体")
    ComposerToolV2.Strike -> composerWrapV2(text, selection, "~~", "~~", "删除线")
    ComposerToolV2.InlineCode -> composerWrapV2(text, selection, "`", "`", "代码")
    ComposerToolV2.CodeBlock -> composerInsertBlockV2(text, selection, "```\u0000\n```")
    ComposerToolV2.Link -> composerWrapV2(text, selection, "[", "](https://)", "链接文字")
    ComposerToolV2.Quote -> composerPrefixLinesV2(text, selection, "> ")
    ComposerToolV2.BulletList -> composerPrefixLinesV2(text, selection, "- ")
    ComposerToolV2.OrderedList -> composerPrefixLinesV2(text, selection, "1. ")
    ComposerToolV2.Heading -> composerSetHeadingV2(text, selection, headingLevel)
    ComposerToolV2.Spoiler -> composerWrapV2(text, selection, "[spoiler]", "[/spoiler]", "隐藏内容")
    ComposerToolV2.Table -> composerInsertBlockV2(
        text,
        selection,
        "| 列 1 | 列 2 |\n| --- | --- |\n| \u0000 |  |",
    )

    ComposerToolV2.Callout -> composerInsertBlockV2(
        text,
        selection,
        "> [!note] 提示\n> \u0000",
    )

    ComposerToolV2.Details -> composerInsertBlockV2(
        text,
        selection,
        "[details=摘要]\u0000\n[/details]",
    )

    ComposerToolV2.LocalDate -> composerInsertBlockV2(
        text,
        selection,
        "[date=${dateLabel.ifBlank { "2026-01-01" }} timezone=\"Asia/Shanghai\"]\u0000[/date]",
    )

    ComposerToolV2.Math -> composerWrapV2(text, selection, "$", "$", "E=mc^2")
    ComposerToolV2.Toc -> composerInsertBlockV2(text, selection, "[toc]\u0000")
    ComposerToolV2.Dice -> null
    else -> null
}

/**
 * Applies one keyboard chord through the same tool registry the rail buttons use.
 *
 * The 标题 chords carry a level; every other chord is a plain tool. Nothing here knows how a
 * tool is implemented — it calls [composerApplyToolV2], which is why the existing
 * `Ctrl/Cmd+B` and the new `Ctrl/Cmd+Shift+7/8/9` cannot diverge.
 */
internal fun composerApplyShortcutV2(
    chord: ComposerShortcutV2,
    text: String,
    selection: ComposerSelectionV2,
): ComposerTextEditV2? = composerApplyToolV2(
    tool = chord.tool,
    text = text,
    selection = selection,
    headingLevel = chord.headingLevel ?: DEFAULT_HEADING_LEVEL_V2,
)

/** What the H button sets when no chord named a level (the toolbar's historical `## `). */
const val DEFAULT_HEADING_LEVEL_V2: Int = 2

/** `[2,12]`-style dice snippet; one side 0 collapses to `[n]` like the reference dialog. */
fun composerDiceSnippetV2(start: Int, end: Int): String {
    val low = minOf(start, end).coerceAtLeast(0)
    val high = maxOf(start, end).coerceAtLeast(0)
    return if (low == 0 || high == 0) "[${maxOf(low, high)}]" else "[$low,$high]"
}
