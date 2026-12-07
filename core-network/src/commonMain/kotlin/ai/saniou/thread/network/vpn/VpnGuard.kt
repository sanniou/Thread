package ai.saniou.thread.network.vpn

import kotlin.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the last adapter scan saw, plus the two settings that decide whether it matters.
 *
 * [edgeSelectionSuspended] is the only derived state the engine needs: it is true only
 * when the user enabled both the guard and measured ordering *and* a tunnel is up.
 */
data class VpnGuardSnapshot(
    /** `false` when this target cannot enumerate adapters (Darwin/browser). */
    val supported: Boolean = true,
    val guardEnabled: Boolean = false,
    val edgeSelectionEnabled: Boolean = false,
    /** `null` until the first scan. */
    val checkedAtMillis: Long? = null,
    val tunnels: List<TunnelAdapter> = emptyList(),
) {
    val tunnelPresent: Boolean
        get() = tunnels.isNotEmpty()

    val edgeSelectionSuspended: Boolean
        get() = guardEnabled && edgeSelectionEnabled && tunnelPresent
}

/**
 * Turns adapter scans into the "pause measured ordering" signal.
 *
 * The reference pauses its acceleration when a VPN adapter appears
 * (`CFluxDo/lib/services/network/vpn_auto_toggle_service.dart`). Thread has no
 * acceleration switch, so the honest equivalent is to stop racing addresses while a
 * tunnel is up: racing inside a tunnel measures the tunnel, not the edge.
 *
 * Scans are throttled rather than timer-driven: [refreshIfStale] is called right before a
 * measurement and from the Settings diagnostics, so an idle app never enumerates
 * adapters and a test never has to advance a clock loop. [snapshot] is the flow the
 * Settings row renders.
 */
class VpnGuard(
    private val detector: TunnelDetector?,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val minIntervalMillis: Long = DEFAULT_REFRESH_INTERVAL_MILLIS,
) {
    private val mutable = MutableStateFlow(VpnGuardSnapshot(supported = detector != null))

    val snapshot: StateFlow<VpnGuardSnapshot> = mutable.asStateFlow()

    /** Scans unconditionally and returns the new snapshot. */
    fun refresh(guardEnabled: Boolean, edgeSelectionEnabled: Boolean): VpnGuardSnapshot {
        val scan = detector
        val tunnels = if (scan == null) {
            emptyList()
        } else {
            // A failing enumeration must not read as "no tunnel": keep the previous list
            // and only move the timestamp, so the guard fails closed rather than open.
            runCatching { scan.detect() }.getOrElse { mutable.value.tunnels }
        }
        val next = VpnGuardSnapshot(
            supported = detector != null,
            guardEnabled = guardEnabled,
            edgeSelectionEnabled = edgeSelectionEnabled,
            checkedAtMillis = clock(),
            tunnels = tunnels,
        )
        mutable.value = next
        return next
    }

    /** Scans only when the last scan is older than [minIntervalMillis] or the flags changed. */
    fun refreshIfStale(guardEnabled: Boolean, edgeSelectionEnabled: Boolean): VpnGuardSnapshot {
        val current = mutable.value
        val checkedAt = current.checkedAtMillis
        val fresh = checkedAt != null &&
            clock() - checkedAt < minIntervalMillis &&
            current.guardEnabled == guardEnabled &&
            current.edgeSelectionEnabled == edgeSelectionEnabled
        return if (fresh) current else refresh(guardEnabled, edgeSelectionEnabled)
    }

    /** The adapter names to report when ordering is suspended, or `null` when it is not. */
    fun suppressionReason(): String? {
        val current = mutable.value
        if (!current.edgeSelectionSuspended) return null
        return current.tunnels.joinToString(", ") { it.name }
    }

    companion object {
        /** Ten seconds: long enough to avoid per-request enumeration, short enough to notice a toggle. */
        const val DEFAULT_REFRESH_INTERVAL_MILLIS: Long = 10_000
    }
}
