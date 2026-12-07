package ai.saniou.thread.network.edge

/**
 * Darwin's `NSURLSession` owns name resolution and connection establishment, so there is
 * no address list Thread could order here. Settings states this instead of offering a
 * switch that cannot act.
 */
actual fun platformEdgeProber(): EdgeProber? = null
