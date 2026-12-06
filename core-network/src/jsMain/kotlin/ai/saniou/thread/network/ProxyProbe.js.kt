package ai.saniou.thread.network

/** The browser owns proxying; `fetch` cannot be pointed at a candidate proxy. */
actual fun platformProxyProbe(): ProxyProbe? = null
