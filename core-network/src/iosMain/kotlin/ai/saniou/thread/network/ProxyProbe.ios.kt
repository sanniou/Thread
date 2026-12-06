package ai.saniou.thread.network

/** NSURLSession owns proxying; Ktor cannot point a probe at a candidate proxy. */
actual fun platformProxyProbe(): ProxyProbe? = null
