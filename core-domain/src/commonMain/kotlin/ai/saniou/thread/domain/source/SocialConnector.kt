package ai.saniou.thread.domain.source

import ai.saniou.thread.domain.model.social.SocialCapabilities
import ai.saniou.thread.domain.model.social.SocialConversation
import ai.saniou.thread.domain.model.social.SocialCursor
import ai.saniou.thread.domain.model.social.SocialInteraction
import ai.saniou.thread.domain.model.social.SocialPost
import ai.saniou.thread.domain.model.social.SocialTimelinePage

interface SocialConnector : SourceConnector {
    val capabilities: SocialCapabilities

    suspend fun timeline(cursor: SocialCursor? = null): Result<SocialTimelinePage>

    suspend fun interact(postId: String, interaction: SocialInteraction, enabled: Boolean): Result<SocialPost>

    /**
     * The post's real conversation (ancestors and descendants) from the server.
     *
     * Connectors whose platform exposes no conversation endpoint keep this
     * default: an honest failure, never an empty success that would read as
     * "this post has no replies".
     */
    suspend fun conversation(postId: String): Result<SocialConversation> =
        Result.failure(
            UnsupportedOperationException("$sourceId 的社交来源不支持会话读取"),
        )

    /**
     * Publishes a real reply to [postId] and returns the server's own status.
     *
     * [contentWarning] is the platform's spoiler text; a connector whose platform
     * has none ignores it. Connectors that can only read keep this default: an
     * honest failure, never a locally invented post that would read as published.
     */
    suspend fun reply(
        postId: String,
        body: String,
        contentWarning: String? = null,
    ): Result<SocialPost> = Result.failure(
        UnsupportedOperationException("$sourceId 的社交来源不支持发布回复"),
    )
}
