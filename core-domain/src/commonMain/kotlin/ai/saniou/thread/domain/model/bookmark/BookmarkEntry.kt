package ai.saniou.thread.domain.model.bookmark

import kotlin.time.Instant

/** Bookmarkable server object kinds shared by forum connectors. */
enum class BookmarkableType(val wireName: String) {
    TOPIC("Topic"),
    POST("Post"),
    CHAT_MESSAGE("ChatMessage"),
}

/** What to bookmark. Topic bookmarks survive across floors; post bookmarks anchor to a floor. */
data class BookmarkTarget(
    val type: BookmarkableType,
    val id: String,
) {
    init {
        require(id.isNotBlank()) { "Bookmark target id must not be blank" }
    }
}

/**
 * Create/update payload for a server bookmark. `null` means "leave unchanged", while an empty
 * [name] clears a previously saved name (Discourse semantics).
 */
data class BookmarkMutation(
    val name: String? = null,
    val reminderAt: Instant? = null,
    val autoDeletePreference: Int? = null,
)

/** One bookmark returned by the server bookmark list. */
data class BookmarkEntry(
    val id: String,
    val type: BookmarkableType,
    val bookmarkableId: String,
    val name: String? = null,
    val createdAt: Instant? = null,
    val updatedAt: Instant? = null,
    val reminderAt: Instant? = null,
    val autoDeletePreference: Int? = null,
    val topicId: String? = null,
    val postNumber: Int? = null,
    val title: String? = null,
    val slug: String? = null,
    val excerpt: String? = null,
)
