package ai.saniou.thread.domain.model.connectivity

import kotlin.time.Instant

/**
 * What the last real probe concluded.
 *
 * [UNKNOWN] is the honest state before the first probe and whenever the platform cannot
 * answer (a host without a probe). It is never painted as "online": an app that has not
 * checked has not earned the claim.
 */
enum class ConnectivityStatus { UNKNOWN, ONLINE, OFFLINE }

/**
 * One settled connectivity observation.
 *
 * [lastCheckedAt] is the probe's own timestamp; null means no probe has completed yet.
 * [detail] carries the platform's own sentence (an interface name, a probe failure), not
 * a synthesized progress label.
 */
data class ConnectivityState(
    val status: ConnectivityStatus = ConnectivityStatus.UNKNOWN,
    val lastCheckedAt: Instant? = null,
    val detail: String? = null,
)

/** One probe answer. A probe that cannot decide returns [ConnectivityStatus.UNKNOWN]. */
data class ConnectivityProbeResult(
    val status: ConnectivityStatus,
    val detail: String? = null,
)

/** Real platform check; a fake replaces it in tests. */
fun interface ConnectivityProbe {
    suspend fun probe(): ConnectivityProbeResult
}

/** Listener surface for hosts that cannot collect the StateFlow (widgets, tray, tests). */
fun interface ConnectivityListener {
    fun onStateChanged(state: ConnectivityState)
}
