package ai.saniou.thread.data.source.nmb

import ai.saniou.thread.data.source.requireAttachmentsWithinLimit
import ai.saniou.thread.data.source.nmb.remote.NmbXdApi
import ai.saniou.thread.data.source.nmb.remote.dto.UserSessionResponse
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.PostAttachment
import ai.saniou.thread.domain.model.forum.PostDraft
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.PostResult
import ai.saniou.thread.domain.source.CredentialCheck
import ai.saniou.thread.domain.source.LoginConnector
import ai.saniou.thread.domain.source.PostingConnector
import ai.saniou.thread.network.SaniouResult
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.content.PartData
import kotlinx.io.Buffer
import kotlinx.io.write
import kotlin.time.Clock

class NmbPostingConnector(
    private val api: NmbXdApi,
) : PostingConnector {
    override val sourceId: String = NMBSourceId

    override suspend fun createThread(channelId: String, draft: PostDraft): PostResult {
        require(draft.tags.isEmpty()) { "A岛不支持话题标签" }
        require(draft.poll == null) { "A岛不支持投票" }
        val forumId = channelId.toIntOrNull()
            ?: throw IllegalArgumentException("Invalid NMB channel id: $channelId")
        val file = draft.requireAttachmentsWithinLimit(DRAFT_LABEL, limit = 1).singleOrNull()
        val html = api.postThread(
            nmbPostBody(
                fields = listOf("fid" to forumId.toString(), "content" to draft.content),
                draft = draft,
                file = file,
            )
        )
        return verifyNmbPost(html)?.let { message ->
            PostResult(sourceId = sourceId, message = message)
        } ?: PostResult(sourceId = sourceId).withLastPost()
    }

    override suspend fun createReply(topicId: String, draft: PostDraft): PostResult {
        require(draft.tags.isEmpty()) { "A岛不支持话题标签" }
        // A岛协议只有 `resto`（整串）：没有“回复某一条回复”的字段，所以定向回复楼中楼只能
        // 明确失败，而不是静默发成顶层回复。
        require(draft.subPostId == null) {
            "A岛没有楼中楼，无法把回复挂到 ${draft.subPostId} 上"
        }
        val replyTopicId = topicId.toIntOrNull()
            ?: throw IllegalArgumentException("Invalid NMB topic id: $topicId")
        val file = draft.requireAttachmentsWithinLimit(DRAFT_LABEL, limit = 1).singleOrNull()
        val html = api.postReply(
            nmbPostBody(
                fields = listOf(
                    "resto" to replyTopicId.toString(),
                    "content" to nmbReplyContent(draft.content, draft.quotePostId),
                ),
                draft = draft,
                file = file,
            )
        )
        return verifyNmbPost(html)?.let { message ->
            PostResult(sourceId = sourceId, topicId = topicId, message = message)
        } ?: PostResult(sourceId = sourceId, topicId = topicId).withLastPost()
    }

    /**
     * 发串成功后向 `getLastPost` 补一次查询（服务端只在大约 3 秒内提供），
     * 用来把新串/新回复的 id 交给上层。查询失败绝不能让已经成功的发串变成失败。
     *
     * `resto == 0` 表示新串：`topicId` 与 `postId` 都是 `id`；否则是回复：
     * `topicId` 是所属串 `resto`，`postId` 是新回复 `id`。
     */
    private suspend fun PostResult.withLastPost(): PostResult {
        // 这个查询只在大约 3 秒内有效，超时、空数组、网络错误都是常态；
        // 它失败时串已经发出去了，不能因此把发串判成失败。
        val lastPost = runCatching { api.getLastPost() }.getOrNull()
        if (lastPost !is SaniouResult.Success) return this
        val post = lastPost.data
        return if (post.resto == 0L) {
            copy(topicId = post.id.toString(), postId = post.id.toString())
        } else {
            copy(topicId = post.resto.toString(), postId = post.id.toString())
        }
    }

    private companion object {
        /** Label used by the shared single-attachment policy error. */
        const val DRAFT_LABEL = "NMB"
    }
}

/**
 * 组装发串/回复串的 multipart 请求体。
 *
 * 部件名必须与网页表单一致（`fid`/`resto`、`content`、`name`、`title`、`water`、
 * `image`）：Ktorfit 的 `@Part("")` 会把每个 `PartData` 写成一个空名字的文本字段，
 * 服务端因此看不到这些字段。这里直接构造 [PartData]，每个部件只有一条
 * `Content-Disposition`，避免 `formData {}` 先写 `name=` 再追加 `filename=` 时
 * 产生两个同名头。
 *
 * `water` 按参考实现始终以 `"1"`/`"0"` 发送（服务端按 PHP 的 bool 规则解释），
 * 不在关闭水印时省略字段。
 */
/**
 * 定向回复的正文：A岛没有“回复某条”的字段，`resto` 只表示整串。参考客户端表达“回复这一条”
 * 的办法是把 `>>No.<id>\n` 插进输入框（docs/reference/lightdao-inventory.md:769），所以连接器
 * 发出同样的前缀，而不是把用户的定向回复悄悄降级成顶层回复。
 */
internal fun nmbReplyContent(content: String, quotePostId: String?): String {
    val target = quotePostId?.takeIf(String::isNotBlank) ?: return content
    return ">>No.$target\n$content"
}

internal fun nmbPostBody(
    fields: List<Pair<String, String>>,
    draft: PostDraft,
    file: PostAttachment?,
): MultiPartFormDataContent = MultiPartFormDataContent(
    buildList {
        fields.forEach { (name, value) -> add(formItem(name, value)) }
        add(formItem("name", draft.name.orEmpty()))
        add(formItem("title", draft.title.orEmpty()))
        add(formItem("water", if (draft.water) "1" else "0"))
        file?.let { add(fileItem("image", it)) }
    }
)

private fun formItem(name: String, value: String): PartData = PartData.FormItem(
    value = value,
    dispose = {},
    partHeaders = Headers.build {
        append(HttpHeaders.ContentDisposition, "form-data; name=\"$name\"")
    },
)

private fun fileItem(name: String, file: PostAttachment): PartData = PartData.BinaryItem(
    provider = { Buffer().apply { write(file.bytes) } },
    dispose = {},
    partHeaders = Headers.build {
        append(HttpHeaders.ContentDisposition, "form-data; name=\"$name\"; filename=\"${file.fileName}\"")
        append(HttpHeaders.ContentType, file.contentType)
    },
)

/**
 * 判定发串页面的结果：成功返回 `null`，失败返回可以直接展示给用户的文案。
 *
 * 网页版只通过标记元素表达结果：`querySelector('.success')` 命中才是成功（参考实现
 * lightdao `lib/utils/xdao_api.dart:853`）。没有成功标记时必须报错，否则代理页、登录页、
 * 502 页都会被当成"发串成功"。`.error` 存在时用它的文案，两者都没有则回退到 `未知错误`。
 */
internal fun verifyNmbPost(html: String): String? {
    if (hasSuccessMarker(html)) return null
    extractNmbError(html)?.let { return it }
    return UNKNOWN_ERROR
}

/**
 * 是否存在带 `success` 类名的元素。
 *
 * 按 CSS 类选择器的语义比较：`class` 属性按空白切分后有一个 token 恰好等于 `success`。
 * 因此 `class="success"` 与 `class="alert success"` 都算命中，而 `alert-success`
 * （一个类名，不是 `success` 类）不算。
 */
private fun hasSuccessMarker(html: String): Boolean =
    CLASS_ATTRIBUTE.findAll(html).any { match ->
        match.groupValues[1].split(WHITESPACE).any { it == "success" }
    }

private fun extractNmbError(html: String): String? {
    val match = ERROR_PARAGRAPH.find(html) ?: return null
    return match.groupValues[1].trim().takeIf { it.isNotEmpty() }
}

private val CLASS_ATTRIBUTE = Regex("""class\s*=\s*["']([^"']*)["']""")
private val ERROR_PARAGRAPH = Regex("""<p\s+class\s*=\s*["']error["'][^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
private val WHITESPACE = Regex("""\s+""")

private const val UNKNOWN_ERROR = "未知错误"

class NmbLoginConnector(
    private val source: NmbSource,
    private val api: NmbXdApi,
) : LoginConnector {
    override val sourceId: String = source.id
    override val strategy: LoginStrategy = source.loginStrategy

    override suspend fun login(inputs: Map<String, String>): Account {
        // The field asks for the bare hash, but people paste `userhash=<hash>`; storing the
        // prefixed form would make the account provider send `userhash=userhash=<hash>`.
        val cookie = inputs.required("cookie").trim().removePrefix("userhash=")
        // 饼干本身就是凭据，所以先拿它去问站点“这是谁”。
        // 站点唯一会校验饼干的路由是会员中心（XHR 头得到 JSON）：无效时 `status = 0`。
        // 不探测就等于把任意字符串存成登录态，登录成功提示会骗用户到下一次操作才失败。
        val session = api.probeSession(cookie)
        // ThinkPHP answers a refusal with status 0 plus a login redirect. Anything else — a
        // status of 1, or a success shape this DTO does not enumerate — is not a refusal, so it
        // must not block a valid cookie (a strict `status == 1` gate would lock users out the day
        // the site changes its success shape). The refusal branch is the one verified live.
        refusalReason(session)?.let { reason -> throw IllegalArgumentException(reason) }
        val now = Clock.System.now()
        val userHash = session.user?.user_hash?.trim()?.takeIf { it.isNotEmpty() }
        return Account(
            id = "$sourceId:${cookie.hashCode()}",
            sourceId = sourceId,
            alias = inputs["alias"].orEmpty().ifBlank { session.user?.name?.trim().orEmpty() }
                .ifBlank { "饼干" },
            value = cookie,
            uid = userHash,
            avatar = null,
            extraData = null,
            sort = 0,
            isCurrent = true,
            lastUsedAt = now,
            createdAt = now,
        )
    }

    /**
     * Re-checks the stored hash through the same member-centre probe the login uses.
     *
     * The probe is the only NMB route that answers "whose cookie is this"; every content route
     * skips cookie validation, so a stale cookie would otherwise surface as an empty feed much
     * later. A transport/parse error is thrown, not reported as [CredentialCheck.Rejected] — the
     * caller must not mark a working account expired because the network was down.
     */
    override suspend fun verify(account: Account): CredentialCheck {
        if (account.sourceId != sourceId) {
            return CredentialCheck.Rejected("该凭据不属于 $sourceId")
        }
        val session = api.probeSession(account.value)
        return refusalReason(session)?.let(CredentialCheck::Rejected) ?: CredentialCheck.Valid
    }
}

/**
 * `Member/User/Cookie/index.html` with the XHR headers, i.e. the JSON shape of the probe.
 *
 * A `SaniouResult.Error` (network, non-2xx) is rethrown as [IllegalStateException] so callers
 * can tell "the server said no" from "the request never landed".
 */
private suspend fun NmbXdApi.probeSession(cookie: String): UserSessionResponse =
    when (val probe = getSessionProbe(cookie = "userhash=$cookie")) {
        is SaniouResult.Success -> probe.data
        is SaniouResult.Error -> throw IllegalStateException(
            "无法校验饼干：${probe.ex.message ?: "站点未返回内容"}",
            probe.ex,
        )
    }

/**
 * The server's refusal of a cookie, or null when it accepted it.
 *
 * Only the refusal branch is treated as rejection (see the login comment): a status of 1 with
 * an unenumerated user shape must keep working.
 */
private fun refusalReason(session: UserSessionResponse): String? {
    val refused = session.status == 0 && session.user?.user_hash.isNullOrBlank()
    if (!refused) return null
    return session.info?.trim()?.takeIf { it.isNotEmpty() } ?: "饼干无效或已失效，请重新获取"
}

internal fun Map<String, String>.required(key: String): String =
    this[key]?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException("Missing required login field: $key")
