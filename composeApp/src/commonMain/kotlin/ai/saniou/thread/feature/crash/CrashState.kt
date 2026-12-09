package ai.saniou.thread.feature.crash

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
data class CrashReport(
    val id: Long,
    val summary: String,
    val detail: String?,
    val recovered: Boolean = false,
)

/**
 * Crash state: the last unhandled failure plus how many were caught this session.
 *
 * [fallbackVisible] is what makes the boundary testable — while true the shell is
 * replaced by the fallback, and [CrashEvent.Retry] flips it back so the content
 * re-composes.
 */
@Immutable
data class CrashState(
    val report: CrashReport? = null,
    val fallbackVisible: Boolean = false,
    val caughtCount: Int = 0,
) {
    val hasCrash: Boolean get() = report != null
}

sealed interface CrashEvent {
    data class Caught(val error: Throwable) : CrashEvent
    data object Retry : CrashEvent
    data object Dismiss : CrashEvent
}

/**
 * Pure crash reducer.
 *
 * `Caught` always shows the fallback; `Retry` clears the report so the caller's
 * content is composed again from scratch, which is the only honest meaning of
 * "retry" for a render failure. `Dismiss` keeps the count but drops the report, so
 * a later crash is still visible.
 */
object CrashReducer {
    fun reduce(state: CrashState, event: CrashEvent): CrashState = when (event) {
        is CrashEvent.Caught -> state.copy(
            report = CrashReport(
                // Monotonic across retries: `caughtCount` never resets, so two
                // separate crashes never share an id even though `report` is cleared
                // in between.
                id = state.caughtCount + 1L,
                summary = event.error.describeCrash(),
                detail = event.error.message?.takeIf { it.isNotBlank() },
            ),
            fallbackVisible = true,
            caughtCount = state.caughtCount + 1,
        )

        CrashEvent.Retry -> state.copy(report = null, fallbackVisible = false)
        CrashEvent.Dismiss -> state.copy(report = null, fallbackVisible = false)
    }
}

/**
 * Class plus the first line of the message. A stack trace is not rendered: the
 * fallback is for the user, and a wall of frames is not actionable for them.
 */
internal fun Throwable.describeCrash(): String {
    val type = this::class.simpleName?.takeIf { it.isNotBlank() } ?: "错误"
    val message = message?.lineSequence()?.firstOrNull()?.trim().orEmpty()
    return if (message.isEmpty()) type else "$type: $message"
}

/**
 * The one place a render failure is recorded.
 *
 * A Compose composition error cannot be caught inside the composition that threw,
 * so the report arrives from the platform: on desktop `WindowExceptionHandler`
 * hands the throwable here (see `DesktopCrashHandler`), and the boundary renders
 * the fallback on the next frame. Nothing is fabricated — a report exists only
 * because a throwable was actually handed over.
 */
class CrashStateHolder {
    private val mutableState = MutableStateFlow(CrashState())
    val state: StateFlow<CrashState> = mutableState.asStateFlow()

    fun report(error: Throwable) {
        mutableState.update { CrashReducer.reduce(it, CrashEvent.Caught(error)) }
    }

    /** Clears the report; the boundary composes its content again. */
    fun retry() {
        mutableState.update { CrashReducer.reduce(it, CrashEvent.Retry) }
    }

    fun dismiss() {
        mutableState.update { CrashReducer.reduce(it, CrashEvent.Dismiss) }
    }
}
