package ai.saniou.thread.v2.consent

import ai.saniou.thread.domain.model.consent.ConsentState
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.domain.model.consent.ThreadThirdPartyServices
import ai.saniou.thread.domain.repository.ConsentRepository
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Production mount for [ConsentGateV2].
 *
 * The gate itself is a pure screen: it renders the un-asked services and reports one answer.
 * Everything stateful lives here, so the app root only has to place this composable once:
 *
 * - it reads the stored decisions from [ConsentRepository] (the same object
 *   `ConsentTransportGate` consults), so the gate appears exactly while a service has never
 *   been asked about — never on every launch, and never for a service the user declined;
 * - it records the answer for **only** the services it showed, so a re-prompt after the
 *   catalog grew cannot silently re-consent an older entry;
 * - a null repository keeps the overlay unreachable (tests, previews, a graph without
 *   consent wiring) instead of rendering a gate that cannot be answered.
 *
 * A failed read is treated as "no question to ask": showing the gate on a read error would
 * re-ask a decision that already exists on disk.
 */
@Composable
fun ConsentOverlayV2(
    repository: ConsentRepository?,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    /** Catalog to ask about; overridable so a test can add a service. */
    catalog: List<ThirdPartyService> = ThreadThirdPartyServices,
) {
    if (repository == null) return
    val scope = rememberCoroutineScope()
    var state by remember(repository) { mutableStateOf<ConsentState?>(null) }
    // A local answer hides the gate immediately; the repository write is what persists it.
    var answered by remember(repository) { mutableStateOf(false) }

    LaunchedEffect(repository) {
        repository.observe()
            .catch { /* a failed read is not a reason to re-ask an answered question */ }
            .collect { state = it }
    }

    val current = state ?: return
    val unasked = current.unasked(catalog)
    if (unasked.isEmpty() || answered) return

    // A service the user has already declined is not un-asked: `unasked` only holds ids in
    // neither set, so this is the first-run (or catalog-grew) prompt and nothing else.
    val isFollowUp = current.asked.isNotEmpty()
    ConsentGateV2(
        services = unasked,
        isFollowUp = isFollowUp,
        modifier = modifier,
        onAnswer = { consented ->
            // Both buttons answer the question; "稍后决定" is a decline, not a dismissal.
            answered = true
            scope.launch {
                val result = runCatching { repository.answer(unasked, consented) }
                if (result.isFailure) {
                    // The write failed, so nothing was recorded. Let the gate come back on
                    // the next emission instead of leaving the user with a silent success.
                    answered = false
                }
            }
        },
    )
}
