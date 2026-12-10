package ai.saniou.thread.domain.channels

/**
 * One daily 一键签到 pass over the sources that really expose a check-in connector.
 *
 * The scheduler calls this from the background refresh loop; the implementation is
 * responsible for the "at most once a day" gate and for reporting what the server said.
 * It must never report a sign the server refused: [signed]/[failed] come straight from
 * each source's own batch result.
 */
interface ChannelAutoSign {
    suspend fun runIfDue(): ChannelAutoSignReport
}

/**
 * Outcome of one automatic pass.
 *
 * [ran] is false when the gate kept the pass from running (disabled, already ran today,
 * or no signing source); [reason] then says which gate, so the state is inspectable
 * instead of a silent no-op.
 */
data class ChannelAutoSignReport(
    val ran: Boolean,
    val signed: Int = 0,
    val failed: Int = 0,
    val reason: String? = null,
) {
    val isSuccess: Boolean get() = failed == 0
}

/**
 * Persisted keys shared by the channel settings UI and the background worker.
 *
 * They live in the domain module so both sides read the same literal; a second copy of
 * the key string is how a toggle ends up writing a value the worker never sees.
 */
object ChannelAutoSignSettings {
    const val ENABLED_KEY: String = "v2.channel.autoSign.enabled"

    /** Epoch day (millis / 86_400_000) of the last automatic attempt. */
    const val LAST_RUN_DAY_KEY: String = "v2.channel.autoSign.lastRunDay"
}
