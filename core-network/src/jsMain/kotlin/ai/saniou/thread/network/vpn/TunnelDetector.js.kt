package ai.saniou.thread.network.vpn

/** The browser sandbox exposes no network adapter list; the row reports unsupported. */
actual fun platformTunnelDetector(): TunnelDetector? = null
