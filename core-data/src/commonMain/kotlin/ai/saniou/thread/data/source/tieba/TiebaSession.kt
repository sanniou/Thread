package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi

/**
 * Shared credential helpers for Tieba write APIs (post, store, like-forum, sign).
 */
internal suspend fun TiebaParameterProvider.ensureTbs(webApi: WebTiebaApi): String {
    getTbs().takeIf(String::isNotBlank)?.let { return it }
    val profile = webApi.myInfo("BDUSS=${getBduss()}; STOKEN=${getSToken()}")
    require(profile.isLogin && profile.tbs.isNotBlank()) { "贴吧登录已失效，无法刷新 TBS" }
    updateCredentials(
        bduss = getBduss(),
        stoken = getSToken(),
        uid = profile.uid.toString(),
        tbs = profile.tbs,
    )
    return profile.tbs
}

/**
 * Portrait token -> loadable avatar URL. Kept as a name here because the session helpers were
 * the first caller; the implementation (and the TLS-valid host) lives in [TiebaUrls].
 */
internal fun portraitUrl(portrait: String?): String? = tiebaPortraitUrl(portrait)
