package ai.saniou.thread.network.edge

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * TCP reachability probe on port 443.
 *
 * It measures the TCP handshake only: no TLS, no HTTP request, no body. That is a real
 * round trip to the candidate edge, and it is exactly the step OkHttp would otherwise pay
 * in resolver order. A candidate that refuses or times out is reported as unmeasured and
 * keeps its resolver position, so a filtered port can never reorder a host into a failure.
 */
actual fun platformEdgeProber(): EdgeProber? = TcpEdgeProber()

internal class TcpEdgeProber(
    private val port: Int = DEFAULT_PORT,
) : EdgeProber {

    override suspend fun probe(host: String, address: String, timeoutMillis: Long): Long? =
        withContext(Dispatchers.IO) {
            val timeout = timeoutMillis.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
            val startedAt = System.nanoTime()
            try {
                Socket().use { socket ->
                    socket.tcpNoDelay = true
                    socket.connect(
                        InetSocketAddress(InetAddress.getByName(address), port),
                        timeout,
                    )
                }
                (System.nanoTime() - startedAt) / NANOS_PER_MILLI
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            }
        }

    companion object {
        /** Every host the engine resolves for Thread is an https origin. */
        const val DEFAULT_PORT: Int = 443
        private const val NANOS_PER_MILLI: Long = 1_000_000
    }
}
