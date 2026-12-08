package ai.saniou.thread.data.live

import org.junit.Assume

/**
 * Opt-in live probes.
 *
 * They hit the real sites, so they never run in CI or in a normal `jvmTest`: a probe that
 * silently needs the network is a flaky test. Run them with
 * `THREAD_LIVE_PROBE=1 ./tools/live-probe.sh <source>`.
 *
 * Their job is the one no fixture can do: prove that today's payload still decodes and still
 * maps to values a reader would accept (floor == post id, real author names, no Tips rows).
 * Every mapper bug found so far came from real traffic, not from a fake.
 */
internal fun requireLiveProbe() {
    Assume.assumeTrue(
        "set THREAD_LIVE_PROBE=1 to run live probes",
        System.getenv("THREAD_LIVE_PROBE") == "1",
    )
}
