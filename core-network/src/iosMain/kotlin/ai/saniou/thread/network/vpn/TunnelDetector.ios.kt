package ai.saniou.thread.network.vpn

/** No `NetworkInterface` enumeration on Darwin from common Kotlin; the row reports unsupported. */
actual fun platformTunnelDetector(): TunnelDetector? = null
