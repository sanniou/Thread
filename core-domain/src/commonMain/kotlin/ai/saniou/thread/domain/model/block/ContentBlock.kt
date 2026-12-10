package ai.saniou.thread.domain.model.block

/**
 * Where a block rule applies.
 *
 * A rule is only as wide as the reader asked for: [Global] hides everywhere, [Source] hides on
 * one site, [Channel] on one board/category of that site, [Topic] inside one thread. The scope is
 * part of the rule (not of the matcher), so one matcher answers "does this rule hit this row"
 * for every surface.
 *
 * [targetId] is the channel id for [CHANNEL], the topic id for [TOPIC] and the post id for
 * [POST]; [sourceId] is set for every non-global kind. Post ids are unique per source, so a
 * [POST] rule needs no topic id to stay exact. Nothing is inferred: a rule that names no
 * target is global.
 */
enum class ContentBlockScopeKind {
    GLOBAL,
    SOURCE,
    CHANNEL,
    TOPIC,
    POST,
}

data class ContentBlockScope(
    val kind: ContentBlockScopeKind = ContentBlockScopeKind.GLOBAL,
    val sourceId: String? = null,
    val targetId: String? = null,
) {
    init {
        require(kind == ContentBlockScopeKind.GLOBAL || !sourceId.isNullOrBlank()) {
            "非全局屏蔽规则必须指明来源"
        }
        require(
            kind != ContentBlockScopeKind.CHANNEL &&
                kind != ContentBlockScopeKind.TOPIC &&
                kind != ContentBlockScopeKind.POST || !targetId.isNullOrBlank(),
        ) { "版块/主题/楼层屏蔽规则必须指明目标" }
    }

    companion object {
        val Global: ContentBlockScope = ContentBlockScope()

        fun source(sourceId: String): ContentBlockScope =
            ContentBlockScope(ContentBlockScopeKind.SOURCE, sourceId)

        fun channel(sourceId: String, channelId: String): ContentBlockScope =
            ContentBlockScope(ContentBlockScopeKind.CHANNEL, sourceId, channelId)

        fun topic(sourceId: String, topicId: String): ContentBlockScope =
            ContentBlockScope(ContentBlockScopeKind.TOPIC, sourceId, topicId)

        /** One post inside [sourceId]; the post id is the scope target. */
        fun post(sourceId: String, postId: String): ContentBlockScope =
            ContentBlockScope(ContentBlockScopeKind.POST, sourceId, postId)
    }
}

/**
 * Local content block rule (TiebaLite BlockManager-inspired).
 * - [KEYWORD]: hide items whose text contains **all** keywords in [keywords] (AND).
 * - [USER]: hide items by [userId] and/or [userName].
 * - [POST]: hide the one post named by the rule's [ContentBlockScopeKind.POST] scope; the
 *   decision is the post identity, not its body or author.
 */
enum class ContentBlockType {
    KEYWORD,
    USER,
    POST,
}

data class ContentBlock(
    val id: Long = 0L,
    val type: ContentBlockType,
    val keywords: List<String> = emptyList(),
    val userId: String? = null,
    val userName: String? = null,
    val createdAt: Long = 0L,
    /** Where this rule applies; [ContentBlockScope.Global] by default. */
    val scope: ContentBlockScope = ContentBlockScope.Global,
)

/**
 * The row a rule is being tested against.
 *
 * One value object for every surface: a thread floor, a 楼中楼 row, a feed row, a search hit, a
 * social post or an inbox event all describe themselves with the same fields. Fields the surface
 * does not know stay `null`, which never matches — a rule must not fire on a guess.
 */
data class ContentBlockTarget(
    val text: String? = null,
    val userId: String? = null,
    val userName: String? = null,
    val sourceId: String? = null,
    val channelId: String? = null,
    val topicId: String? = null,
    /** The exact post/floor id a [ContentBlockScopeKind.POST] rule can name. */
    val postId: String? = null,
)

/**
 * Why a row is hidden: the rule that matched plus the phrase the reader can recognise.
 *
 * [reason] is what the placeholder prints ("屏蔽用户 alice" / "关键词 spam"), never the hidden
 * content itself.
 */
data class ContentBlockMatch(
    val rule: ContentBlock,
    val reason: String,
)

/**
 * The single block matcher.
 *
 * Keyword rules use AND over their own keywords (TiebaLite semantics: every word must appear);
 * user rules match the id exactly or the name case-insensitively. A rule only applies when its
 * scope covers the target, so scoping is decided here and nowhere else.
 */
object ContentBlockMatcher {

    fun matches(rule: ContentBlock, target: ContentBlockTarget): Boolean {
        if (!scopeCovers(rule.scope, target)) return false
        return when (rule.type) {
            ContentBlockType.KEYWORD -> keywordHits(rule.keywords, target.text)
            ContentBlockType.USER -> userHits(rule, target)
            // Scope already proved the post id; a POST rule matches no other row.
            ContentBlockType.POST -> !target.postId.isNullOrBlank()
        }
    }

    /** The first rule that hides [target], or `null` when the row is visible. */
    fun firstMatch(
        target: ContentBlockTarget,
        rules: List<ContentBlock>,
    ): ContentBlockMatch? {
        if (rules.isEmpty()) return null
        val rule = rules.firstOrNull { matches(it, target) } ?: return null
        return ContentBlockMatch(rule = rule, reason = describe(rule))
    }

    fun shouldBlockContent(
        text: String?,
        userId: String? = null,
        userName: String? = null,
        rules: List<ContentBlock>,
    ): Boolean = firstMatch(
        ContentBlockTarget(text = text, userId = userId, userName = userName),
        rules,
    ) != null

    fun shouldBlockText(text: String?, rules: List<ContentBlock>): Boolean =
        firstMatch(ContentBlockTarget(text = text), rules) != null

    fun shouldBlockUser(
        userId: String?,
        userName: String?,
        rules: List<ContentBlock>,
    ): Boolean = firstMatch(
        ContentBlockTarget(userId = userId, userName = userName),
        rules,
    ) != null

    /** Reader-facing reason for [rule]; the hidden content is never part of it. */
    fun describe(rule: ContentBlock): String = when (rule.type) {
        ContentBlockType.KEYWORD -> "关键词 ${rule.keywords.joinToString(" ")}"
        ContentBlockType.USER -> "用户 ${rule.userName ?: rule.userId.orEmpty()}"
        ContentBlockType.POST -> "楼层 ${rule.scope.targetId.orEmpty()}"
    }

    private fun scopeCovers(scope: ContentBlockScope, target: ContentBlockTarget): Boolean =
        when (scope.kind) {
            ContentBlockScopeKind.GLOBAL -> true
            ContentBlockScopeKind.SOURCE -> scope.sourceId != null &&
                scope.sourceId == target.sourceId
            ContentBlockScopeKind.CHANNEL -> scope.sourceId == target.sourceId &&
                scope.targetId != null && scope.targetId == target.channelId
            ContentBlockScopeKind.TOPIC -> scope.sourceId == target.sourceId &&
                scope.targetId != null && scope.targetId == target.topicId
            ContentBlockScopeKind.POST -> scope.sourceId == target.sourceId &&
                scope.targetId != null && scope.targetId == target.postId
        }

    private fun keywordHits(keywords: List<String>, text: String?): Boolean {
        if (text.isNullOrBlank() || keywords.isEmpty()) return false
        return keywords.all { keyword -> keyword.isNotBlank() && text.contains(keyword, ignoreCase = true) }
    }

    private fun userHits(rule: ContentBlock, target: ContentBlockTarget): Boolean {
        val idHit = !rule.userId.isNullOrBlank() &&
            !target.userId.isNullOrBlank() &&
            rule.userId == target.userId
        val nameHit = !rule.userName.isNullOrBlank() &&
            !target.userName.isNullOrBlank() &&
            rule.userName.equals(target.userName, ignoreCase = true)
        return idHit || nameHit
    }
}
