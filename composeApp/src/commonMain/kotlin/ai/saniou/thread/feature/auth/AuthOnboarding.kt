package ai.saniou.thread.feature.auth

import ai.saniou.coreui.components.theme.ThreadSource
import androidx.compose.runtime.Immutable

/** One source the first-run screen can offer a login for. */
@Immutable
data class AuthOnboardingSource(
    val id: String,
    val name: String,
    val accent: ThreadSource,
    val canLogin: Boolean,
) {
    init {
        require(id.isNotBlank()) { "Onboarding source needs an id" }
    }
}

/** Which panel the first-run overlay is showing. */
enum class AuthOnboardingStep { Welcome, Sources }

/**
 * First-run state.
 *
 * [visible] is owned by [AuthOnboardingStore], which only shows the overlay while the
 * persisted flag says the reader has not decided yet — the screen never reappears after a
 * choice, and never appears at all for an existing install (`isCompleted()` reads the store).
 */
@Immutable
data class AuthOnboardingState(
    val visible: Boolean = false,
    val step: AuthOnboardingStep = AuthOnboardingStep.Welcome,
    val sources: List<AuthOnboardingSource> = emptyList(),
    val submitting: Boolean = false,
    val error: String? = null,
    /** Set after 登录账户 on a source; the host opens the account overlay, then clears it. */
    val pendingLoginSourceId: String? = null,
) {
    val loginSources: List<AuthOnboardingSource>
        get() = sources.filter { it.canLogin }
}

/** First-run events; every transition is in [AuthOnboardingReducer]. */
sealed interface AuthOnboardingEvent {
    /** A first install: the overlay opens on the welcome panel. */
    data class Opened(val sources: List<AuthOnboardingSource>) : AuthOnboardingEvent

    /** An existing install: the choice is already stored, so the overlay stays closed. */
    data class Hidden(val sources: List<AuthOnboardingSource>) : AuthOnboardingEvent

    data object ContinueToSources : AuthOnboardingEvent
    data object Back : AuthOnboardingEvent
    data object ContinueAsGuest : AuthOnboardingEvent
    data class LoginWith(val sourceId: String) : AuthOnboardingEvent

    /** The choice is persisted; [AuthOnboardingState.pendingLoginSourceId] survives it. */
    data object Persisted : AuthOnboardingEvent

    /** The host has opened the account overlay for [AuthOnboardingState.pendingLoginSourceId]. */
    data object LoginHandled : AuthOnboardingEvent
    data class Failed(val message: String) : AuthOnboardingEvent {
        /** Retryable: the overlay stays open with the reason. */
        val keepOpen: Boolean get() = true
    }
}

/** Side effects the store executes (persistence only; no network). */
sealed interface AuthOnboardingEffect {
    data object PersistGuest : AuthOnboardingEffect
    data class PersistLogin(val sourceId: String) : AuthOnboardingEffect
}

@Immutable
data class AuthOnboardingReduction(
    val state: AuthOnboardingState,
    val effects: List<AuthOnboardingEffect> = emptyList(),
)

/**
 * Pure reducer for the first-run overlay.
 *
 * "Guest" is a real choice with a real consequence: the app is usable anonymously (every read
 * path is anonymous), so it is a button, not a skip link. A login choice records the source and
 * asks the host to open the account overlay; the overlay owns the credentials, this screen never
 * touches them.
 */
object AuthOnboardingReducer {

    fun reduce(
        state: AuthOnboardingState,
        event: AuthOnboardingEvent,
    ): AuthOnboardingReduction = when (event) {
        is AuthOnboardingEvent.Opened -> state.copy(
            visible = true,
            step = AuthOnboardingStep.Welcome,
            sources = event.sources,
            submitting = false,
            error = null,
            pendingLoginSourceId = null,
        ).reduction()

        is AuthOnboardingEvent.Hidden -> state.copy(
            visible = false,
            sources = event.sources,
            submitting = false,
            error = null,
            pendingLoginSourceId = null,
        ).reduction()

        AuthOnboardingEvent.ContinueToSources -> state.copy(
            step = AuthOnboardingStep.Sources,
            error = if (state.loginSources.isEmpty()) {
                "还没有可登录的来源，可先随便逛逛，稍后在设置里添加。"
            } else {
                null
            },
        ).reduction()

        AuthOnboardingEvent.Back -> state.copy(
            step = AuthOnboardingStep.Welcome,
            error = null,
        ).reduction()

        AuthOnboardingEvent.ContinueAsGuest -> {
            if (state.submitting) {
                state.reduction()
            } else {
                state.copy(submitting = true, error = null)
                    .reduction(AuthOnboardingEffect.PersistGuest)
            }
        }

        is AuthOnboardingEvent.LoginWith -> {
            val source = state.loginSources.firstOrNull { it.id == event.sourceId }
            when {
                source == null -> state.copy(error = "该来源暂不支持登录").reduction()
                state.submitting -> state.reduction()
                else -> state.copy(
                    submitting = true,
                    error = null,
                    pendingLoginSourceId = source.id,
                ).reduction(AuthOnboardingEffect.PersistLogin(source.id))
            }
        }

        AuthOnboardingEvent.Persisted -> state.copy(
            visible = false,
            submitting = false,
            error = null,
        ).reduction()

        AuthOnboardingEvent.LoginHandled -> state.copy(
            visible = false,
            submitting = false,
            pendingLoginSourceId = null,
        ).reduction()

        is AuthOnboardingEvent.Failed -> state.copy(
            submitting = false,
            error = event.message,
            // A failed choice must not leave a source latched for the host to open.
            pendingLoginSourceId = null,
        ).reduction()
    }

    private fun AuthOnboardingState.reduction(
        vararg effects: AuthOnboardingEffect,
    ): AuthOnboardingReduction = AuthOnboardingReduction(this, effects.toList())
}
