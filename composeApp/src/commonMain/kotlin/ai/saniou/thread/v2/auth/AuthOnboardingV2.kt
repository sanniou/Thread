package ai.saniou.thread.v2.auth

import ai.saniou.coreui.v2.theme.ThreadSourceV2
import androidx.compose.runtime.Immutable

/** One source the first-run screen can offer a login for. */
@Immutable
data class AuthOnboardingSourceV2(
    val id: String,
    val name: String,
    val accent: ThreadSourceV2,
    val canLogin: Boolean,
) {
    init {
        require(id.isNotBlank()) { "Onboarding source needs an id" }
    }
}

/** Which panel the first-run overlay is showing. */
enum class AuthOnboardingStepV2 { Welcome, Sources }

/**
 * First-run state.
 *
 * [visible] is owned by [AuthOnboardingStoreV2], which only shows the overlay while the
 * persisted flag says the reader has not decided yet — the screen never reappears after a
 * choice, and never appears at all for an existing install (`isCompleted()` reads the store).
 */
@Immutable
data class AuthOnboardingStateV2(
    val visible: Boolean = false,
    val step: AuthOnboardingStepV2 = AuthOnboardingStepV2.Welcome,
    val sources: List<AuthOnboardingSourceV2> = emptyList(),
    val submitting: Boolean = false,
    val error: String? = null,
    /** Set after 登录账户 on a source; the host opens the account overlay, then clears it. */
    val pendingLoginSourceId: String? = null,
) {
    val loginSources: List<AuthOnboardingSourceV2>
        get() = sources.filter { it.canLogin }
}

/** First-run events; every transition is in [AuthOnboardingReducerV2]. */
sealed interface AuthOnboardingEventV2 {
    /** A first install: the overlay opens on the welcome panel. */
    data class Opened(val sources: List<AuthOnboardingSourceV2>) : AuthOnboardingEventV2

    /** An existing install: the choice is already stored, so the overlay stays closed. */
    data class Hidden(val sources: List<AuthOnboardingSourceV2>) : AuthOnboardingEventV2

    data object ContinueToSources : AuthOnboardingEventV2
    data object Back : AuthOnboardingEventV2
    data object ContinueAsGuest : AuthOnboardingEventV2
    data class LoginWith(val sourceId: String) : AuthOnboardingEventV2

    /** The choice is persisted; [AuthOnboardingStateV2.pendingLoginSourceId] survives it. */
    data object Persisted : AuthOnboardingEventV2

    /** The host has opened the account overlay for [AuthOnboardingStateV2.pendingLoginSourceId]. */
    data object LoginHandled : AuthOnboardingEventV2
    data class Failed(val message: String) : AuthOnboardingEventV2 {
        /** Retryable: the overlay stays open with the reason. */
        val keepOpen: Boolean get() = true
    }
}

/** Side effects the store executes (persistence only; no network). */
sealed interface AuthOnboardingEffectV2 {
    data object PersistGuest : AuthOnboardingEffectV2
    data class PersistLogin(val sourceId: String) : AuthOnboardingEffectV2
}

@Immutable
data class AuthOnboardingReductionV2(
    val state: AuthOnboardingStateV2,
    val effects: List<AuthOnboardingEffectV2> = emptyList(),
)

/**
 * Pure reducer for the first-run overlay.
 *
 * "Guest" is a real choice with a real consequence: the app is usable anonymously (every read
 * path is anonymous), so it is a button, not a skip link. A login choice records the source and
 * asks the host to open the account overlay; the overlay owns the credentials, this screen never
 * touches them.
 */
object AuthOnboardingReducerV2 {

    fun reduce(
        state: AuthOnboardingStateV2,
        event: AuthOnboardingEventV2,
    ): AuthOnboardingReductionV2 = when (event) {
        is AuthOnboardingEventV2.Opened -> state.copy(
            visible = true,
            step = AuthOnboardingStepV2.Welcome,
            sources = event.sources,
            submitting = false,
            error = null,
            pendingLoginSourceId = null,
        ).reduction()

        is AuthOnboardingEventV2.Hidden -> state.copy(
            visible = false,
            sources = event.sources,
            submitting = false,
            error = null,
            pendingLoginSourceId = null,
        ).reduction()

        AuthOnboardingEventV2.ContinueToSources -> state.copy(
            step = AuthOnboardingStepV2.Sources,
            error = if (state.loginSources.isEmpty()) {
                "还没有可登录的来源，可先随便逛逛，稍后在设置里添加。"
            } else {
                null
            },
        ).reduction()

        AuthOnboardingEventV2.Back -> state.copy(
            step = AuthOnboardingStepV2.Welcome,
            error = null,
        ).reduction()

        AuthOnboardingEventV2.ContinueAsGuest -> {
            if (state.submitting) {
                state.reduction()
            } else {
                state.copy(submitting = true, error = null)
                    .reduction(AuthOnboardingEffectV2.PersistGuest)
            }
        }

        is AuthOnboardingEventV2.LoginWith -> {
            val source = state.loginSources.firstOrNull { it.id == event.sourceId }
            when {
                source == null -> state.copy(error = "该来源暂不支持登录").reduction()
                state.submitting -> state.reduction()
                else -> state.copy(
                    submitting = true,
                    error = null,
                    pendingLoginSourceId = source.id,
                ).reduction(AuthOnboardingEffectV2.PersistLogin(source.id))
            }
        }

        AuthOnboardingEventV2.Persisted -> state.copy(
            visible = false,
            submitting = false,
            error = null,
        ).reduction()

        AuthOnboardingEventV2.LoginHandled -> state.copy(
            visible = false,
            submitting = false,
            pendingLoginSourceId = null,
        ).reduction()

        is AuthOnboardingEventV2.Failed -> state.copy(
            submitting = false,
            error = event.message,
            // A failed choice must not leave a source latched for the host to open.
            pendingLoginSourceId = null,
        ).reduction()
    }

    private fun AuthOnboardingStateV2.reduction(
        vararg effects: AuthOnboardingEffectV2,
    ): AuthOnboardingReductionV2 = AuthOnboardingReductionV2(this, effects.toList())
}
