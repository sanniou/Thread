package ai.saniou.thread.data.channels

import ai.saniou.thread.domain.channels.ChannelAutoSign
import ai.saniou.thread.domain.channels.ChannelAutoSignReport
import ai.saniou.thread.domain.channels.ChannelAutoSignSettings
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.getValue
import ai.saniou.thread.domain.repository.saveValue
import ai.saniou.thread.domain.source.ChannelSignBatchResult
import kotlin.time.Clock

/**
 * Daily automatic 一键签到.
 *
 * Gate order: the reader's toggle, then "already attempted today", then the list of
 * sources that actually registered a sign connector. The attempt day is written
 * **before** the requests: a source that keeps failing must not be hammered on every
 * background tick, and the report still carries the real failure counts.
 */
class DefaultChannelAutoSign(
    private val settings: SettingsRepository,
    /** Source ids whose registry entry really has a `ChannelSignConnector`. */
    private val signingSourceIds: suspend () -> List<String>,
    /** Runs one source's batch; the result is the server's own signed/failed split. */
    private val signAll: suspend (sourceId: String) -> Result<ChannelSignBatchResult>,
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ChannelAutoSign {

    override suspend fun runIfDue(): ChannelAutoSignReport {
        val enabled = runCatching {
            settings.getValue<Boolean>(ChannelAutoSignSettings.ENABLED_KEY)
        }.getOrNull() == true
        if (!enabled) return ChannelAutoSignReport(ran = false, reason = "自动签到未开启")

        val today = nowMs() / MILLIS_PER_DAY
        val lastDay = runCatching {
            settings.getValue<Long>(ChannelAutoSignSettings.LAST_RUN_DAY_KEY)
        }.getOrNull()
        if (lastDay == today) {
            return ChannelAutoSignReport(ran = false, reason = "今日已自动签到")
        }

        val targets = signingSourceIds()
        if (targets.isEmpty()) {
            return ChannelAutoSignReport(ran = false, reason = "没有支持签到的来源")
        }
        // Record the attempt before the network call: the gate is "once a day", not
        // "once a successful day", so a failing server cannot cause a retry storm.
        settings.saveValue(ChannelAutoSignSettings.LAST_RUN_DAY_KEY, today)

        var signed = 0
        var failed = 0
        val errors = mutableListOf<String>()
        for (sourceId in targets) {
            signAll(sourceId).fold(
                onSuccess = { result ->
                    signed += result.signed
                    failed += result.failed
                },
                onFailure = { error ->
                    failed += 1
                    errors += (error.message ?: error::class.simpleName ?: "签到失败")
                },
            )
        }
        return ChannelAutoSignReport(
            ran = true,
            signed = signed,
            failed = failed,
            reason = errors.takeIf { it.isNotEmpty() }?.joinToString("；"),
        )
    }

    private companion object {
        const val MILLIS_PER_DAY = 86_400_000L
    }
}
