package ai.saniou.coreui.v2.content

/**
 * The one emoticon dataset of the app, shared by the legacy forum composer and the v2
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
object ThreadEmoticonDataV2 {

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
