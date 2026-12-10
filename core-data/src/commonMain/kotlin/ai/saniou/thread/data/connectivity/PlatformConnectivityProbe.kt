package ai.saniou.thread.data.connectivity

import ai.saniou.thread.domain.model.connectivity.ConnectivityProbe

/**
 * The host's real probe. JVM/Android enumerate the machine's network interfaces; iOS has
 * no cross-Kotlin reachability API here and honestly reports UNKNOWN instead of ONLINE.
 */
internal expect fun createPlatformConnectivityProbe(): ConnectivityProbe
