package ai.saniou.thread.domain.model.forum

/**
 * 作者/用户模型
 *
 * @param id 用户唯一标识 (如 userHash)
 * @param name 显示名称
 * @param avatar 头像链接
 * @param sourceName 来源名称
 * @param intro 用户简介，**仅当来源的搜索结果真的返回了它**（如贴吧 `searchUser` 的
 *   `intro`）；普通主题作者没有这个字段，保持 null，UI 不编造
 * @param level 用户等级，**仅当来源上报**（贴吧搜索用户接口不上报，因此为 null）；
 *   等级需要额外请求时不得为了填这一行去伪造
 */
data class Author(
    val id: String,
    val name: String,
    val avatar: String? = null,
    val sourceName: String? = null,
    val intro: String? = null,
    val level: Int? = null,
)