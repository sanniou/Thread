package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.domain.model.forum.PostFlagReason
import ai.saniou.thread.domain.model.forum.PostReport
import ai.saniou.thread.domain.source.PostActionConnector

/**
 * Tieba post actions: 点赞 / 取消点赞 plus the local-only delete refusal.
 *
 * Reference behaviour (`TiebaLite-4.0-dev/.../ThreadViewModel.kt:411,435` and
 * `SubPostsViewModel.kt:128`):
 * - liking the **thread** (floor 1) sends `obj_type = 3`;
 * - liking a **floor** sends `obj_type = 1`; a 楼中楼 sends `obj_type = 2`;
 * - `op_type = 0` agrees, `op_type = 1` cancels.
 *
 * Author-side deletion reuses the 吧务 endpoints with `delete_my_thread=1` /
 * `delete_my_post=1`, exactly like the reference client (`ThreadPage.kt:786,798`):
 * the server decides whether the signed-in account may delete, so this connector
 * never guesses a privilege. The endpoints still require the forum id and name,
 * which is why the delete entry point is [deleteOwnPost] and not [deletePost].
 * `recoverPost` stays a failure: Tieba has no author restore endpoint.
 * `report` is refused here as well: reporting goes through [TiebaReportService], which
 * returns the official report page.
 */
class TiebaPostActionConnector(
    private val source: TiebaSource,
    private val api: MiniTiebaApi,
    private val officialApi: OfficialTiebaApi,
    private val webApi: WebTiebaApi,
    private val parameterProvider: TiebaParameterProvider,
) : PostActionConnector {
    override val sourceId: String = source.id

    override suspend fun like(topicId: String, postId: String): Result<Unit> =
        agree(topicId, postId, agree = true)

    override suspend fun unlike(topicId: String, postId: String): Result<Unit> =
        agree(topicId, postId, agree = false)

    override suspend fun likeNested(topicId: String, postId: String): Result<Unit> =
        agree(topicId, postId, agree = true, objectType = TIEBA_OBJECT_TYPE_SUB_POST)

    override suspend fun unlikeNested(topicId: String, postId: String): Result<Unit> =
        agree(topicId, postId, agree = false, objectType = TIEBA_OBJECT_TYPE_SUB_POST)

    override suspend fun flagReasons(): Result<List<PostFlagReason>> =
        Result.failure(
            UnsupportedOperationException("贴吧举报在官方页面选择理由"),
        )

    override suspend fun report(request: PostReport): Result<Unit> =
        Result.failure(
            UnsupportedOperationException("贴吧举报请使用官方举报页面"),
        )

    override suspend fun deletePost(postId: String): Result<Unit> =
        Result.failure(
            UnsupportedOperationException("贴吧删除需要主题与版块上下文，请从帖子页删除"),
        )

    /**
     * Delete one of the reader's own posts (thread or floor) through the official endpoint.
     *
     * `delete_my_thread=1` / `delete_my_post=1` is the reference's "this is mine" flag.
     * A 吧务 deleting someone else's post would have to pass 0 and prove the role from
     * `is_bawu`; this connector only offers the own-content path, so no privilege is
     * inferred client-side and a refusal from the server is surfaced verbatim.
     */
    override suspend fun deleteOwnPost(
        topicId: String,
        postId: String,
        isOriginalPost: Boolean,
        channelId: String?,
        channelName: String?,
    ): Result<Unit> = runCatching {
        require(topicId.isNotBlank() && postId.isNotBlank()) { "删除需要主题与楼层 ID" }
        val forumId = channelId?.toLongOrNull()
            ?: throw IllegalStateException("贴吧删除缺少版块 ID")
        val forumName = channelName?.takeIf(String::isNotBlank)
            ?: throw IllegalStateException("贴吧删除缺少吧名")
        val threadId = topicId.toLongOrNull()
            ?: throw IllegalStateException("贴吧主题 ID 不是数字")
        val tbs = parameterProvider.ensureTbs(webApi)
        val response = if (isOriginalPost) {
            officialApi.delThread(
                forumId = forumId,
                forumName = forumName,
                threadId = threadId,
                tbs = tbs,
                src = 1,
                isVipDel = 0,
                deleteMyThread = 1,
                isFrsMask = 0,
            )
        } else {
            val floorId = postId.toLongOrNull()
                ?: throw IllegalStateException("贴吧楼层 ID 不是数字")
            officialApi.delPost(
                forumId = forumId,
                forumName = forumName,
                threadId = threadId,
                postId = floorId,
                // A top-level floor is not a 楼中楼: src=1, isfloor=0.
                isFloor = 0,
                src = 1,
                isVipDel = 0,
                deleteMyPost = 1,
                tbs = tbs,
            )
        }
        if (response.errorCode != 0) {
            throw IllegalStateException(
                response.errorMsg.takeIf(String::isNotBlank)
                    ?: "贴吧删除失败 (${response.errorCode})",
            )
        }
    }

    override suspend fun recoverPost(postId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("贴吧不支持恢复回复"))

    private suspend fun agree(
        topicId: String,
        postId: String,
        agree: Boolean,
        objectType: Int? = null,
    ): Result<Unit> =
        runCatching {
            require(topicId.isNotBlank() && postId.isNotBlank()) { "点赞需要主题与楼层 ID" }
            val tbs = parameterProvider.ensureTbs(webApi)
            val response = api.agree(
                postId = postId,
                threadId = topicId,
                client_user_token = parameterProvider.getUid().takeIf(String::isNotBlank),
                obj_type = objectType ?: tiebaAgreeObjectType(topicId, postId),
                op_type = if (agree) 0 else 1,
                tbs = tbs,
                stoken = parameterProvider.getSToken().takeIf(String::isNotBlank),
            )
            if (!response.errorCode.isNullOrBlank() && response.errorCode != "0") {
                throw IllegalStateException(
                    response.errorMsg?.takeIf(String::isNotBlank)
                        ?: "贴吧点赞失败 (${response.errorCode})",
                )
            }
        }
}

/**
 * Tieba's `obj_type`: 3 for the thread itself, 1 for a floor, 2 for a 楼中楼.
 *
 * Thread ids and floor post ids never collide in practice, but the floor-1 post id is
 * the thread id in some payloads, so the caller passes the ids it really has and this
 * helper only decides "topic or reply".
 */
internal fun tiebaAgreeObjectType(topicId: String, postId: String): Int =
    if (postId == topicId || postId == "op-$topicId") TIEBA_OBJECT_TYPE_TOPIC else TIEBA_OBJECT_TYPE_POST

internal const val TIEBA_OBJECT_TYPE_POST = 1
internal const val TIEBA_OBJECT_TYPE_SUB_POST = 2
internal const val TIEBA_OBJECT_TYPE_TOPIC = 3
