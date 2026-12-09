package ai.saniou.coreui.components.content

/**
 * The one emoticon dataset of the app, shared by the legacy forum composer and the components
 * reading-page picker.
 *
 * Two grammars live here because the two sources have two grammars, and a picker that
 * offers the wrong one inserts literal text the server does not render:
 *
 * - [kaomojiGroups] are plain text (`(╯°□°)╯`). They are portable: any source stores them
 *   verbatim, so the 颜文字 tab is never capability-gated.
 * - [tiebaEmoticons] are Tieba's inline-image tokens `#(name)`. Only Tieba parses them
 *   (TiebaLite `EmoticonManager.DEFAULT_EMOTICON_MAPPING`, `ReplyPage.kt:636` inserts
 *   `#(${emoticon.name})`), so the 表情 tab is gated on
 *   `SourceCapabilities.supportsEmoticonTokens`.
 *
 * The data lives in `core-ui` rather than in a feature module so both call sites read one
 * list: duplicating it would drift the two pickers apart.
 */
object ThreadEmoticonData {

    /** Kaomoji groups, keyed by the legacy tab keys (`common`, `kaomoji`). */
    val kaomojiGroups: Map<String, List<String>> = mapOf(
        "common" to listOf(
            "(=ﾟωﾟ)=", "(´ﾟДﾟ`)", "(｀･ω･)", "( ´_ゝ｀)", "(;´Д`)",
            "(=Д=)", "(●ε●)", "( ´∀`)", "( ´∀｀)", "(*´∀`)",
            "(｡◕∀◕｡)", "(ゝ∀･)", "(ノﾟ∀ﾟ)ノ", "(σﾟдﾟ)σ", "Σ( ﾟдﾟ)",
            "|д` )", "(`ε´ )", "(╬ﾟдﾟ)", "(|||ﾟдﾟ)", "( ﾟ∀ﾟ)",
            "(*´д`)", "( `д´)", "(`ヮ´ )", "( ´ー`)", "( ´_っ`)",
            "( ´ρ`)", "(･ω･)", "(ﾟДﾟ≡ﾟДﾟ)",
        ),
        "kaomoji" to listOf(
            "|∀ﾟ", "| ω・´)", "|-` )", "|д` )", "|ー` )", "|∀` )", "( ´д`)", "(( ´д`))",
            "( ´∀`)", "( ´∀｀)", "(*´∀`)", "(*ﾟ∇ﾟ)", "(｡◕∀◕｡)", "( ´ρ`)", "(ゝ∀･)",
            "( ´_ゝ｀)", "( ´_っ`)", "( ´σ`)", "( ´∀｀)σ", "( ´∀`)ノ", "( ´д`)ノ",
            "( ´д)ノ", "( ´ρ`)ノ", "( ﾟдﾟ)ノ", "( ﾟдﾟ)σ", "( ﾟдﾟ)", "( ;ﾟдﾟ)",
            "( ;´д`)", "( ;´ρ`)", "( ;´∀`)", "( `д´)", "( `д´)σ", "( `д´)ノ",
            "( `д´)ﾉ", "(#`д´)ﾉ", "(#`д´)σ", "(#`д´)!!", "(#`д´)凸", "(╬`д´)σ",
            "(╬`д´)", "(╬`д´)ノ", "(╬`д´)ﾉ", "(╬ﾟдﾟ)", "(╬ﾟдﾟ)σ", "(╬ﾟдﾟ)ノ",
            "(╬ﾟдﾟ)ﾉ", "(|||ﾟдﾟ)", "( ﾟ∀ﾟ)", "( ﾟ∀ﾟ)σ", "( ﾟ∀ﾟ)ノ", "( ﾟ∀ﾟ)ﾉ",
            "(σﾟ∀ﾟ)σ", "(σﾟдﾟ)σ", "(σ´д`)σ", "(σ´∀`)σ", "Σ( ﾟдﾟ)", "Σ( ﾟдﾟ;)",
            "Σ( `д´)", "Σ( `д´;)", "(((( ;ﾟдﾟ)))", "(((　ﾟдﾟ)))", "( `ヮ´ )",
            "(*ﾟーﾟ)", "(⌒∇⌒*)", "(*´ω`*)", "(´ω`)", "(´ω｀*)", "(n´ω`n)",
            "(´∀｀*)", "(* ´∀`)", "(*´∀｀*)", "(* ´∀｀)", "(*ﾉ∀`*)", "(*ﾉωﾉ)",
            "(*ﾉдﾉ)", "(*´д`*)", "(*´д`)", "(*´ρ`*)", "(´Д`*)", "(´Д`)",
            "(´Д｀*)", "(;´Д`)", "(ι´Д`)", "(ヽ´Д`)", "(ノ´Д`)", "( #´Д`)",
            "( ´Д`)y━･~~", "( ´д`)y━･~~", "( ´_ゝ`)y━･~~", "( ´ρ`)y━･~~", "（ ´,_ゝ`)",
            "( ´,_ゝ`)", "（ ´∀`）", "( ´∀`)", "（ ´_ゝ`）", "( ´_ゝ`)", "（ ´ρ`）",
            "( ´ρ`)", "（ `д´）", "( `д´)", "（`ヮ´ ）", "(`ヮ´ )", "(｀･ω･)",
            "(´･ω･`)", "(･ω･)", "(=ﾟωﾟ)=", "(=ﾟωﾟ)ﾉ", "(=´∀`)", "(´∀`)",
            "(´∀｀)", "(=´∀｀)人(´∀｀=)", "( ´∀｀)人(´∀｀ )", "( ´∀`)人(`Д´ )",
            "(・∀・)", "(・∀・)ノ", "(・∀・)ﾉ", "（・∀・）", "（・∀・）", "（・∀・）ノ",
            "（・∀・）ﾉ", "(ノ∀`)", "(ノ∀｀)σ", "(σ´∀`)σ", "(σ´∀`)", "(´ﾟДﾟ`)",
            "(;ﾟДﾟ`)", "(´ﾟдﾟ`)", "(;ﾟдﾟ`)",
        ),
    )

    /** Flat kaomoji list for the 颜文字 tab, deduplicated across groups. */
    val kaomoji: List<String> = kaomojiGroups.values.flatten().distinct()

    /**
     * Tieba inline emoticon names. The inserted token is `#(<name>)`.
     *
     * Names come from TiebaLite's `DEFAULT_EMOTICON_MAPPING` keys; duplicates there
     * (「生气」 twice) are dropped so one token is not offered twice.
     */
    val tiebaEmoticons: List<String> = listOf(
        "呵呵", "哈哈", "吐舌", "啊", "酷", "怒", "开心", "汗", "泪", "黑线",
        "鄙视", "不高兴", "真棒", "钱", "疑问", "阴险", "吐", "咦", "委屈", "花心",
        "呼~", "笑眼", "冷", "太开心", "滑稽", "勉强", "狂汗", "乖", "睡觉", "惊哭",
        "生气", "惊讶", "喷", "爱心", "心碎", "玫瑰", "礼物", "彩虹", "星星月亮", "太阳",
        "钱币", "灯泡", "茶杯", "蛋糕", "音乐", "haha", "胜利", "大拇指", "弱", "OK",
        "沙发", "手纸", "香蕉", "便便", "药丸", "红领巾", "蜡烛", "三道杠",
    )

    /** The Tieba token a tap inserts. */
    fun tiebaToken(name: String): String = "#($name)"
}

/**
 * Tieba's emoticon name → `image_emoticonN.png` id, mirroring
 * `TiebaLite-4.0-dev/.../post/utils/EmoticonManager.kt` `DEFAULT_EMOTICON_MAPPING`.
 *
 * The reading surface resolves a `#(name)` token to the same picture the Tieba client
 * shows. An unknown token is left as text by the caller, never replaced by a broken image.
 */
private val TIEBA_EMOTICON_IDS: Map<String, String> = mapOf(
    "呵呵" to "14", "哈哈" to "1", "吐舌" to "2", "啊" to "3", "酷" to "4",
    "怒" to "5", "开心" to "6", "汗" to "7", "泪" to "8", "黑线" to "9",
    "鄙视" to "10", "不高兴" to "11", "真棒" to "12", "钱" to "13", "疑问" to "15",
    "阴险" to "16", "吐" to "17", "咦" to "18", "委屈" to "19", "花心" to "20",
    "呼~" to "21", "笑眼" to "22", "冷" to "23", "太开心" to "24", "滑稽" to "25",
    "勉强" to "26", "狂汗" to "27", "乖" to "28", "睡觉" to "29", "惊哭" to "30",
    "生气" to "31", "惊讶" to "32", "喷" to "33", "爱心" to "34", "心碎" to "35",
    "玫瑰" to "36", "礼物" to "37", "彩虹" to "38", "星星月亮" to "39", "太阳" to "40",
    "钱币" to "41", "灯泡" to "42", "茶杯" to "43", "蛋糕" to "44", "音乐" to "45",
    "haha" to "46", "胜利" to "47", "大拇指" to "48", "弱" to "49", "OK" to "50",
    "沙发" to "51", "手纸" to "52", "香蕉" to "53", "便便" to "54", "药丸" to "55",
    "红领巾" to "56", "蜡烛" to "57", "三道杠" to "58",
)

/** Absolute URL of the Tieba emoticon [name], or null when the token is not a known one. */
fun ThreadEmoticonData.tiebaEmoticonUrl(name: String): String? =
    TIEBA_EMOTICON_IDS[name]?.let {
        "https://static.tieba.baidu.com/tb/editor/images/client/image_emoticon$it.png"
    }
