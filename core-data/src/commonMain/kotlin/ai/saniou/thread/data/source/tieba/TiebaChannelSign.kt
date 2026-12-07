package ai.saniou.thread.data.source.tieba

import ai.saniou.corecommon.coroutines.ioDispatcher
import ai.saniou.thread.data.mapper.toDomain
import ai.saniou.thread.data.source.tieba.model.MSignBean
import ai.saniou.thread.data.source.tieba.model.SignResultBean
import ai.saniou.thread.data.source.tieba.remote.MiniTiebaApi
import ai.saniou.thread.data.source.tieba.remote.OfficialTiebaApi
import ai.saniou.thread.data.source.tieba.remote.WebTiebaApi
import ai.saniou.thread.db.Database
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import ai.saniou.thread.domain.source.ChannelSignConnector
import ai.saniou.thread.domain.source.ChannelSignProgress
import ai.saniou.thread.domain.source.ChannelSignResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Per-forum sign + multi-sign (mSign) for favorite Tieba channels.
 *
 * The structured [ChannelSignConnector] methods are what v2 drives; the string-returning
 * [sign] / [signFavorites] stay for the legacy forum pages, which print the same message they
 * always printed. Both paths share one implementation, so a count can never differ between them.
 */
class TiebaChannelSign(
    private val miniApi: MiniTiebaApi,
    private val officialApi: OfficialTiebaApi,
    private val webApi: WebTiebaApi,
    private val database: Database,
    private val parameterProvider: TiebaParameterProvider,
) : ChannelSignConnector {
    override val sourceId: String = TiebaMapper.SOURCE_ID

    /** One forum's check-in; the streak/bonus/rank are the server's own answer. */
    override suspend fun sign(channelId: String, channelName: String): Result<ChannelSignResult> =
        runCatching {
            val tbs = parameterProvider.ensureTbs(webApi)
            val response = miniApi.sign(forumName = channelName, tbs = tbs)
            response.ensureOk()
            val info = response.userInfo
            ChannelSignResult(
                streakDays = info?.contSignNum?.toIntOrNull(),
                bonusPoints = info?.signBonusPoint?.toIntOrNull(),
                rank = info?.userSignRank?.toIntOrNull(),
            )
        }

    /**
     * Sign every followed forum.
     *
     * The official mSign batch is tried first (one request, per-forum `signed` flags); only the
     * forums it did not cover are then signed one by one. [onProgress] receives every finished
     * forum with the server's own outcome, and [slowMode] paces the sequential requests.
     */
    override suspend fun signAll(
        slowMode: Boolean,
        onProgress: (ChannelSignProgress) -> Unit,
    ): Result<ChannelSignBatchResult> = runCatching {
        withContext(ioDispatcher) {
            val favorites = database.favoriteChannelQueries
                .getAllFavoriteChannel(sourceId)
                .executeAsList()
                .map { it.toDomain(database.channelQueries) }
            if (favorites.isEmpty()) {
                return@withContext ChannelSignBatchResult(signed = 0, failed = 0, total = 0)
            }

            val tbs = parameterProvider.ensureTbs(webApi)
            val uid = parameterProvider.getUid()
            val stoken = parameterProvider.getSToken()
            val forumIds = favorites.map(Channel::id).filter(String::isNotBlank).joinToString(",")

            var signed = 0
            var failed = 0
            var done = 0
            val covered = HashSet<String>()
            if (forumIds.isNotBlank() && stoken.isNotBlank() && uid.isNotBlank()) {
                runCatching {
                    val response = officialApi.mSign(
                        forumIds = forumIds,
                        tbs = tbs,
                        stoken = stoken,
                        userId = uid,
                    )
                    response.ensureOk()
                    response
                }.onSuccess { response ->
                    response.info.forEach { info ->
                        val ok = info.signed == "1"
                        if (ok) signed++ else failed++
                        done++
                        info.forumId.takeIf(String::isNotBlank)?.let(covered::add)
                        onProgress(
                            ChannelSignProgress(
                                done = done,
                                total = favorites.size,
                                channelName = info.forumName.ifBlank { info.forumId },
                                succeeded = ok,
                            ),
                        )
                    }
                }
            }

            var first = true
            for (channel in favorites) {
                if (channel.id in covered) continue
                if (slowMode && !first) delay(BATCH_SLOW_MODE_MS)
                first = false
                val ok = runCatching {
                    miniApi.sign(forumName = channel.name, tbs = tbs).ensureOk()
                }.isSuccess
                if (ok) signed++ else failed++
                done++
                onProgress(
                    ChannelSignProgress(
                        done = done,
                        total = favorites.size,
                        channelName = channel.displayName?.takeIf(String::isNotBlank) ?: channel.name,
                        succeeded = ok,
                    ),
                )
            }
            ChannelSignBatchResult(signed = signed, failed = failed, total = favorites.size)
        }
    }

    /** Legacy single-forum message: label + streak + experience. */
    suspend fun sign(channel: Channel): String {
        require(
            channel.sourceId == sourceId ||
                channel.sourceName.equals(TiebaMapper.SOURCE_NAME, ignoreCase = true),
        ) { "仅支持贴吧签到" }
        val result = sign(channel.id, channel.name).getOrThrow()
        val label = channel.displayName?.takeIf(String::isNotBlank) ?: channel.name
        return buildString {
            append(label)
            append(" 签到成功")
            result.streakDays?.let { append(" · 连续 $it 天") }
            result.bonusPoints?.let { append(" · +$it 经验") }
        }
    }

    /** Legacy one-tap message for every followed forum. */
    suspend fun signFavorites(): String {
        val batch = signAll(slowMode = true).getOrThrow()
        if (batch.total == 0) return "没有可签到的关注吧"
        return buildString {
            append("签到完成")
            if (batch.signed > 0) append(" · 成功 ${batch.signed}")
            if (batch.failed > 0) append(" · 失败 ${batch.failed}")
            if (batch.signed == 0 && batch.failed == 0) append(" · 无结果")
        }
    }
}

/** Spacing between sequential sign requests in slow mode. */
private const val BATCH_SLOW_MODE_MS = 1_200L

internal fun SignResultBean.ensureOk() {
    if (!errorCode.isNullOrBlank() && errorCode != "0") {
        throw IllegalStateException(errorMsg?.takeIf(String::isNotBlank) ?: "签到失败 ($errorCode)")
    }
}

internal fun MSignBean.ensureOk() {
    if (errorCode.isNotBlank() && errorCode != "0") {
        val msg = error.usermsg.takeIf(String::isNotBlank)
            ?: error.errmsg.takeIf(String::isNotBlank)
            ?: "一键签到失败 ($errorCode)"
        throw IllegalStateException(msg)
    }
}
