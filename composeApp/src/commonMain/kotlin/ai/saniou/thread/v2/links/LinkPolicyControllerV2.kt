package ai.saniou.thread.v2.links

import ai.saniou.thread.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The host-side link opener.
 *
 * Every outbound link goes through [request], which consults the persisted policy:
 * a plain link under a remembered preference opens straight away, anything that
 * needs a decision raises [LinkPolicyStateV2.pending] and the confirm sheet
 * renders it.
 *
 * "In app" does not open a URL directly — the policy cannot know about navigation.
 * It raises [inAppRequest] instead, and the shell turns that into the browser
 * route on its next frame. That keeps the reducer pure and means a link opened
 * in-app is a real, back-navigable destination.
 *
 * A host with no `SettingsRepository` still gets the confirm sheet and the risk
 * tiers — it simply cannot remember a preference across restarts, which is
 * exactly what a null store means.
 */
class LinkPolicyControllerV2(
    settings: SettingsRepository?,
    scope: CoroutineScope,
    private val openExternal: (String) -> Unit,
) {
    private val mutableInApp = MutableStateFlow<String?>(null)

    /** The URL the shell should show in its browser route; null when there is none. */
    val inAppRequest: StateFlow<String?> = mutableInApp.asStateFlow()

    private val store = LinkPolicyStoreV2(
        settings = settings,
        scope = scope,
        openInApp = { url -> mutableInApp.value = url },
        openExternal = openExternal,
    )

    val state: StateFlow<LinkPolicyStateV2> = store.state

    /** Called once the shell has navigated to [inAppRequest]'s URL. */
    fun consumeInAppRequest() {
        mutableInApp.value = null
    }

    fun start() = store.start()

    fun request(url: String) = store.request(url)

    fun cancel() = store.cancel()

    fun resolve(choice: LinkOpenChoiceV2) = store.resolve(choice)

    fun rememberAndResolve(preference: LinkOpenPreferenceV2) = store.rememberAndResolve(preference)
}
