package ai.saniou.thread.v2.crash

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * One crash the app actually caught.
 *
 * [detail] is the throwable's class and message — never a synthesized stack. The
 * frame numbers and thread names the reference clients attach are not invented
 * here: whatever the platform exception carries is what is shown.
 */
@Immutable
data class CrashReportV2(
    val id: Long,
    val summary: String,
    val detail: String?,
    val recovered: Boolean = false,
)

/**
 * Crash state: the last unhandled failure plus how many were caught this session.
 *
 * [fallbackVisible] is what makes the boundary testable — while true the shell is
 * replaced by the fallback, and [CrashEventV2.Retry] flips it back so the content
 * re-composes.
 */
@Immutable
data class CrashStateV2(
    val report: CrashReportV2? = null,
    val fallbackVisible: Boolean = false,
    val caughtCount: Int = 0,
) {
    val hasCrash: Boolean get() = report != null
}

sealed interface CrashEventV2 {
    data class Caught(val error: Throwable) : CrashEventV2
    data object Retry : CrashEventV2
    data object Dismiss : CrashEventV2
}

/**
 * Pure crash reducer.
 *
 * `Caught` always shows the fallback; `Retry` clears the report so the caller's
 * content is composed again from scratch, which is the only honest meaning of
 * "retry" for a render failure. `Dismiss` keeps the count but drops the report, so
 * a later crash is still visible.
 */
object CrashReducerV2 {
    fun reduce(state: CrashStateV2, event: CrashEventV2): CrashStateV2 = when (event) {
        is CrashEventV2.Caught -> state.copy(
            report = CrashReportV2(
                // Monotonic across retries: `caughtCount` never resets, so two
                // separate crashes never share an id even though `report` is cleared
                // in between.
                id = state.caughtCount + 1L,
                summary = event.error.describeCrashV2(),
                detail = event.error.message?.takeIf { it.isNotBlank() },
            ),
            fallbackVisible = true,
            caughtCount = state.caughtCount + 1,
        )

        CrashEventV2.Retry -> state.copy(report = null, fallbackVisible = false)
        CrashEventV2.Dismiss -> state.copy(report = null, fallbackVisible = false)
    }
}

/**
 * Class plus the first line of the message. A stack trace is not rendered: the
 * fallback is for the user, and a wall of frames is not actionable for them.
 */
internal fun Throwable.describeCrashV2(): String {
    val type = this::class.simpleName?.takeIf { it.isNotBlank() } ?: "错误"
    val message = message?.lineSequence()?.firstOrNull()?.trim().orEmpty()
    return if (message.isEmpty()) type else "$type: $message"
}

/**
 * The one place a render failure is recorded.
 *
 * A Compose composition error cannot be caught inside the composition that threw,
 * so the report arrives from the platform: on desktop `WindowExceptionHandler`
 * hands the throwable here (see `DesktopCrashHandlerV2`), and the boundary renders
 * the fallback on the next frame. Nothing is fabricated — a report exists only
 * because a throwable was actually handed over.
 */
class CrashStateHolderV2 {
    private val mutableState = MutableStateFlow(CrashStateV2())
    val state: StateFlow<CrashStateV2> = mutableState.asStateFlow()

    fun report(error: Throwable) {
        mutableState.update { CrashReducerV2.reduce(it, CrashEventV2.Caught(error)) }
    }

    /** Clears the report; the boundary composes its content again. */
    fun retry() {
        mutableState.update { CrashReducerV2.reduce(it, CrashEventV2.Retry) }
    }

    fun dismiss() {
        mutableState.update { CrashReducerV2.reduce(it, CrashEventV2.Dismiss) }
    }
}
