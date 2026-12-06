package ai.saniou.thread.data.source.nmb.remote.dto

import kotlinx.serialization.Serializable

/**
 * 用户信息（饼干）
 */
@Serializable
data class User(
    val id: String,
    val name: String,
    val cookie: String,
    val userHash: String,
    val isActive: Boolean = true
)

/**
 * 登录请求
 */
@Serializable
data class LoginRequest(
    val email: String,
    val password: String,
    val verify: String
)

/**
 * 登录响应
 */
@Serializable
data class LoginResponse(
    val success: Boolean,
    val message: String,
    val cookie: String? = null,
    val userHash: String? = null
)

/**
 * 饼干列表响应
 */
@Serializable
data class CookieListResponse(
    val success: Boolean,
    val message: String,
    val cookies: List<Cookie> = emptyList()
)

/**
 * 站点对“你是谁”的答复。
 *
 * 这是 ThinkPHP 的 `error()`/`success()` 形状：拒绝时 `status = 0`、`url` 指向登录页、
 * `info` 是一句提示（实测无饼干与伪造饼干都返回 `status: 0` + `并没有权限访问…`）。
 * 接受时 `status = 1`；若站点改回别种成功形状，只要不带登录跳转就不算拒绝，
 * 由 [NmbLoginConnector] 决定是否采信。
 */
@Serializable
data class UserSessionResponse(
    val status: Int = 0,
    val info: String? = null,
    val url: String? = null,
    val user: UserSessionUser? = null,
)

/** `UserSessionResponse.user` 里站点真正返回的字段；缺字段时保持 null，不臆造。 */
@Serializable
data class UserSessionUser(
    val user_hash: String? = null,
    val name: String? = null,
    val email: String? = null,
    val admin: String? = null,
)

/**
 * 饼干信息
 */
@Serializable
data class Cookie(
    val id: String,
    val name: String,
    val value: String,
    val userHash: String,
    val isActive: Boolean
)
