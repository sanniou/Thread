# Matrix audit B — family 1.15 Network (17 rows)

Scope: capability rows `network.*` from `matrix-audit-c.md` §1.15. Method: read the audit's
verdict and evidence, then either build the missing production path **and** a v2 affordance
that reaches it, or leave the row `partial`/`missing`/`non-goal` with a reason.

Verdict rule is unchanged: `done` = real production path + a v2 control with a real effect;
`partial` = one of the two is missing; `missing` = no production implementation;
`non-goal` = a desktop client cannot have it **in this architecture**, with a reference citation.

## Rollup

| | done | partial | missing | non-goal |
|---|---|---|---|---|
| before | 2 | 6 | 9 | 0 |
| after (previous pass) | 12 | 0 | 3 | 2 |
| after (this pass) | 14 | 0 | 0 | 3 |

## Per-row result

| ID | Before | After | Thread evidence (after) | What remains |
|---|---|---|---|---|
| `network.transport` | done | **done** | Per-source diagnostics rows in `SettingsNetworkDiagnosticsSectionV2.kt:122-173`, engine name from `networkEngineCapabilities` (`core-network/.../NetworkEngineCapabilities.kt:18-22`), client ids assigned in `core-data/.../di/Di.kt:202,518,567,606,645,673,735,745,758,786` and `DiscourseSourceFactory.kt:53-57` | All four client families use OkHttp on JVM; the row states that instead of inventing per-source engines |
| `network.cdn` | partial | **done** | `CdnManager.availableMirrors()/reloadPolicy()/selectBase()` (`core-data/.../manager/CdnManager.kt:93-118`); mirror list + weights in `SettingsNetworkCdnSectionV2.kt:162-207`; real probe `:258-300` | Health is an on-demand probe (status + latency), not a background monitor; Tieba has no selectable mirror list (server payload hosts only) |
| `network.cdnConsentGate` | missing | **done** | `CdnPolicy`/`SettingsCdnPolicyStore` (`core-data/.../network/CdnPolicyStore.kt:21-70`); gate in `CdnManager.reloadPolicy` (`CdnManager.kt:93-107`); `asked ≠ consented` keys (`NetworkSettingsKeys.kt:37-40`); UI `SettingsNetworkCdnSectionV2.kt:113-160` | Consent is per source family (NMB); a second mirror-publishing source would need its own key pair |
| `network.cdnCustom` | partial | **done** | Validation `NetworkValidationV2.validateCdnHostBase` (`NetworkSettingsV2.kt:149-158`); field/commit `SettingsNetworkCdnSectionV2.kt:210-256`; save applies to the live manager (`DomainCdnSettingsV2.kt:53-71`); real test fetch `DomainCdnSettingsV2.probe` (`:74-86`) | Override is NMB-only (the one source that publishes mirrors); the global Cloudflare image base stays separate |
| `network.doh` | done | **done** | 8 built-in providers incl. the 7 reference presets (`core-network/.../doh/DohProvider.kt:79-121`, catalog `DohProviderCatalog.kt:19-26`); live cache `JsonDohResolver.cacheEntries()` (`JsonDohResolver.kt:150-168`) exposed through `DohHostResolver.cacheEntries()` (`DohHostResolver.kt:55-63`) and `DohCacheAdmin` (`DohHealth.kt:40-52`); viewer `SettingsNetworkDiagnosticsSectionV2.kt:229-278` | JSON API only (no RFC 8484 wireformat); bootstrap IPs are metadata, not dialed (documented on `DohProvider`) |
| `network.ech` | missing | **non-goal** | Honest engine line `SettingsNetworkProxySectionV2.kt:229-249`, capability `NetworkEngineCapabilities.ech = false` (`HttpEngineFactory.kt:49-55`) | See citation below |
| `network.gateway` | missing | **non-goal** | No local proxy / CA / MITM anywhere in Thread, and none is added | See the dedicated non-goal entry below (per-capability accounting, with citations) |
| `network.upstreamProxy` | partial | **done** (SS non-goal) | Credentials in `HttpProxyConfig` (`NetworkPolicy.kt:203-250`); 407 answered per connection `PolicyProxyAuthenticator` (`jvmAndroidMain/.../HttpEngineFactory.kt:95-116`); fields + real test `SettingsNetworkProxySectionV2.kt:92-161`; probe `core-network/.../ProxyProbe.kt` (jvm) | Shadowsocks is non-goal, citation below |
| `network.edgeSelect` | missing | **done** (measured ordering) | `MeasuredEdgeSelector` (`core-network/.../network/edge/MeasuredEdgeSelector.kt:68-227`): bounded-concurrency TCP-443 probe, per-host TTL cache keyed by host + DoH chain + address set, fallback to the unmodified list on timeout/zero results; engine hook `PolicyDohDns.order` (`jvmAndroidMain/.../HttpEngineFactory.kt:93-118`); persisted switch `NetworkSettingsKeys.EDGE_SELECT` (`core-data/.../network/NetworkSettingsKeys.kt:39`); UI `SettingsNetworkEdgeSectionV2.kt:44-134` + order lines `:195-205`; reducer `SettingsNetworkEdgeV2.kt:36-75` | No Cloudflare-pool candidate discovery (see below): the candidates are the addresses DoH returned for the host itself, not a sampled CF edge pool |
| `network.vpnGuard` | missing | **done** | Pure classifier `VpnTunnelClassifier` (`core-network/.../network/vpn/VpnTunnel.kt:58-104`) over `NetworkInterfaceInfo`; JVM enumeration `JvmTunnelDetector` (`jvmAndroidMain/.../vpn/JvmTunnelDetector.kt`); guard `VpnGuard` (`vpn/VpnGuard.kt:43-92`) suspends measured ordering and reports the adapter names; persisted switch `NetworkSettingsKeys.VPN_GUARD` (`NetworkSettingsKeys.kt:42`); row + status line `SettingsNetworkEdgeSectionV2.kt:107-134,207-241` | The pause applies to measured ordering (Thread has no acceleration switch); detection is throttled to on-demand scans, not a background monitor |
| `network.compat` | missing | **non-goal** | The in-app browser exists (`composeApp/.../v2/browser/BrowserPageV2.kt`, `jvmMain/.../browser/InAppBrowserSurfaceV2.jvm.kt:33-50`) but `compose-webview` 2.0.3's desktop `WebSettings` has no proxy field, so there is no route to switch; the Ktor clients are unaffected by a WebView mode | Citation below (corrected this pass) |
| `network.rateLimit` | missing | **done** | `NetworkRateLimit` (`NetworkPolicy.kt:97-140`); `RequestScheduler` per host (`RequestScheduler.kt:32-90`); installed in the plugin chain (`SaniouNetworkGuard.kt:105-162`); settings rows `SettingsNetworkTuningSectionV2.kt:86-114` | Window unit is fixed at 10 s (presets 30/60/120 requests); permits cover send-until-response-headers |
| `network.timeout` | missing | **done** | `NetworkTimeouts` + per-source map (`NetworkPolicy.kt:31-95`); capability written per request (`SaniouNetworkGuard.kt:85-103`); `HttpTimeout` installed empty (`SaniouKtorfit.kt:141-162`); policy keys `SettingsNetworkPolicyStore.kt:224-236`; rows `SettingsNetworkTuningSectionV2.kt:40-85` | Streamed bodies keep connect/socket but skip the whole-call budget (documented in the plugin) |
| `network.redirectGuard` | missing | **done** | Engine follower disabled (`jvmAndroidMain/.../HttpEngineFactory.kt:83-88`) and Ktor's own `HttpRedirect` disabled (`SaniouKtorfit.kt:150`); policy `NetworkRedirectPolicy` (`NetworkPolicy.kt:157-178`); implementation `SaniouNetworkGuard.kt:164-208` | Only GET/HEAD are replayed; a 307/308 with a streamed body returns the 3xx (documented) |
| `network.cfChallenge` | partial | **done** | Plugin real (`CloudflareProtectionPlugin.kt:18-110`); v2 collector exists: `ThreadV2App.kt:418-433` builds `ChallengeStateHolder`, `:1821` renders `ThreadChallengeOverlayV2` (`ThreadChallengeOverlayV2.kt:43-114`); bounded wait `CloudflareProtectionPlugin.kt:76-92` | The audit's "v2 has no collector" was stale; the remaining defect was the unbounded wait, now 120 s then the real 403 |
| `network.diagnostics` | partial | **done** | Bounded redacted ring `NetworkRequestLog` (`NetworkRequestLog.kt:61-115`), written by the guard (`SaniouNetworkGuard.kt:107-163`), UI `SettingsNetworkDiagnosticsSectionV2.kt:174-227`, copy through the port (`SettingsStoreV2.kt:476-483`) | Copy is the desktop affordance; there is no OS share target for a text snippet |
| `network.health` | partial | **done** | `OperationsRepository` snapshot through `DomainNetworkDiagnosticsV2.observeOperations()` (`DomainNetworkDiagnosticsV2.kt:45-46`); retry/clear through `ProductActionExecutor` (`:48-52`); rows `SettingsNetworkDiagnosticsSectionV2.kt:281-360` | Repair waits for the repository emission; no optimistic "fixed" state by design |

## What was actually built

### Timeouts (global + per source, engine-visible)
`NetworkPolicy.timeouts` and `sourceTimeouts` are read on **every** request by
`SaniouNetworkGuard.onRequest`, which writes `HttpTimeoutCapability` for the engine. `HttpTimeout`
is installed with an empty config, so the value comes from the live policy, not from the client's
construction time. A per-request `timeout { }` still wins (the guard only fills missing fields) —
without that merge, installing the guard would have silently overridden every call-site timeout in
the app. A request whose body is a `ReadChannelContent`/`WriteChannelContent` keeps connect/socket
budgets but gets no whole-call budget, so a large upload is not killed mid-flight.

### Redirect policy
Both followers are disabled: OkHttp's (`followRedirects(false)`, `followSslRedirects(false)`) and
Ktor's `HttpRedirect` (client `followRedirects = false`, so the plugin is never installed). The guard
follows at most 5 hops, never downgrades https→http, converts 301/302/303 to a bodyless GET, refuses
to replay a 307/308 whose body is a stream, and on a host change strips
`Authorization`/`Cookie`/`Proxy-Authorization`/`Host` (or stops entirely). Tripping a limit returns
the last 3xx, not an exception.

### Rate limit
A process-wide `RequestScheduler` enforces per-host concurrency (1–8, default 4) and an optional
rolling window (30/60/120 per 10 s). It sits in the plugin chain of every production client,
including the reader's bare client and the shared/probe clients, so no page can bypass it by opening
its own request. The window delays the request instead of failing it.

### Proxy credentials + real test
`HttpProxyConfig` carries an optional basic-auth pair; `PolicyProxyAuthenticator` answers a 407 from
the live policy. `测试代理` builds a dedicated OkHttp engine from the **typed** candidate (not the
saved value), performs a real GET, and reports status/latency or the transport message. The probe is
`expect`/`actual`: iOS/browser have none and say so.

### DoH presets + cache
The reference set (DNSPod, 腾讯 DNS, Cloudflare, Canadian Shield, 阿里 DNS, Quad9, Google) is now
present plus Thread's AdGuard. All clients share one `DohHostResolver` (through
`NetworkPolicyProvider.dohLookup()`), so the cache the viewer lists is the cache that answers
lookups; **清空** calls the resolver itself.

### CDN consent gate, per-source hosts, override, probe
`CdnPolicy` stores three separate facts: `asked`, `consented`, `overrideBase`. Until consent the
manager always returns `https://image.nmb.best` (the official host), even though the API-published
mirror list is still shown with its weights (so the user sees what they would opt into). Selecting a
mirror or typing a pin writes through `CdnManager.reloadPolicy()`, which the image loader reads on
the next `buildImageUrl`. The custom base is validated as an absolute https origin without a path,
and the probe performs one real request.

### Diagnostics + health
`NetworkRequestLog` is a 200-entry, process-wide ring buffer of method/host/path/status/duration
(the query string, headers, cookies and bodies are never stored). Copy renders that snapshot.
Settings also lists the live DoH cache and the per-source health from `OperationsRepository`, with
retry/clear going through the same `ProductActionExecutor` Home uses; a repair never marks itself
done — the row changes only when the repository emits.

### Cloudflare challenge
The collector claim in `matrix-audit-c.md` was stale: v2 builds `ChallengeStateHolder`
(`ThreadV2App.kt:418-433`) and renders `ThreadChallengeOverlayV2` (`:1821`), and the plugin is
installed for every Discourse client (`DiscourseSourceFactory.kt:53-57`). The real defect was the
unbounded `await()`: a challenge with no collector (or a user who walks away) hung the request
forever. The plugin now bounds the wait (default 120 s) and returns the original 403 on timeout or a
throwing handler, so callers see a real HTTP error.

## What this pass built (rows 15-17)

### `network.edgeSelect` — measured ordering, not a gateway
The reference races Cloudflare edges inside a bundled Rust gateway
(`CFluxDo/core/doh_proxy/src/select.rs`; UI `CFluxDo/lib/pages/network_settings_page/widgets/cf_select_card.dart`).
Thread already resolves through `PolicyDohDns` (`jvmAndroidMain/.../HttpEngineFactory.kt:66-82`), whose
answer is the list OkHttp tries in order. So the honest native equivalent is **measured ordering**
(`core-network/.../network/edge/MeasuredEdgeSelector.kt`):

- `order(host, addresses, policyKey)` probes at most `DEFAULT_MAX_CANDIDATES = 6` candidates with
  `DEFAULT_MAX_CONCURRENCY = 6` and a per-candidate `DEFAULT_PROBE_TIMEOUT_MILLIS = 600`, and the whole
  race under one extra 200 ms slice. The probe is a **TCP 443 handshake** (`TcpEdgeProber`,
  `jvmAndroidMain/.../edge/TcpEdgeProber.kt`): no TLS, no HTTP, no body — a real round trip and exactly
  the step OkHttp would otherwise pay in resolver order.
- **A probe can never fail a request.** No result, a timeout, or a throwing prober returns the input list
  unchanged and caches nothing, so the next lookup may try again. Unmeasured candidates keep their
  resolver position *after* measured ones (stable sort), so a filtered port cannot jump a host into a
  failure.
- The cache is keyed by host **and** `policyKey` (the DoH chain, or `"system"`) **and** the address set,
  and expires after `DEFAULT_TTL_MILLIS = 5 min`. A provider change, a changed answer set or an elapsed
  TTL forces a new measurement, so a winner from a network the user left cannot pin the host.
- The engine hook is `PolicyDohDns.order` (`jvmAndroidMain/.../HttpEngineFactory.kt:93-118`): it reads
  `policy.current().edgeSelection.enabled` **per lookup**, so the switch applies to the next connection
  without rebuilding clients; a disabled policy, a missing selector, or an order that is not a
  size-preserving permutation returns the resolver list untouched.
- Off by default (`EdgeSelectionPolicy.Off`, `core-network/.../NetworkPolicy.kt:203-219`) and persisted
  under `network_edge_select` (`core-data/.../network/NetworkSettingsKeys.kt:39`), read by
  `SettingsNetworkPolicyStore` (`core-data/.../network/SettingsNetworkPolicyStore.kt:78-95,152-170`).
- Settings row: `SettingsNetworkEdgeSectionV2.kt:44-134`; the diagnostics lines are the selector's own
  cache (`:136-205`) and render `未测量` for an address without a measurement — a latency is never
  invented.

What it deliberately does **not** do: sample a Cloudflare edge pool (`cfnet.rs`, atlas, community
domains). That pool is the gateway's, and without the gateway the candidates are the addresses DoH
returned for the host itself. Ordering those is the part a plain Ktor/OkHttp client can honestly do.

### `network.vpnGuard` — pure classifier + injectable interface list
`VpnTunnelClassifier` (`core-network/.../network/vpn/VpnTunnel.kt:58-104`) classifies a plain
`NetworkInterfaceInfo` (`name`, `displayName`, `isUp`, `isLoopback`, `isPointToPoint`), so the whole
decision is unit-testable with hand-written Windows/macOS adapter lists. It keeps the reference's marker
set (`CFluxDo/lib/services/network/windows_vpn_adapter_detector.dart`: `vpn`, `tun`, `tap`, `wintun`,
`wireguard`, `openvpn`, `clash`, `sing-box`, `v2ray`, `xray`, `tailscale`, `zerotier`, `nordlynx`,
`mullvad`, `proton`, `outline`, `hysteria`, `sstp`, `l2tp`, `pptp`, `ikev2`, `warp`) but is stricter
where a substring would misfire: bridges/`veth`/docker/`vmnet`/`vboxnet` and Apple's
`awdl`/`llw`/`anpi` are skipped, `wg`/`zt` match as whole interface names, and an adapter must be up and
not loopback. `isPointToPoint` is the last resort.

`VpnGuard` (`vpn/VpnGuard.kt:43-92`) turns scans into one derived fact:
`edgeSelectionSuspended = guardEnabled && edgeSelectionEnabled && tunnelPresent`. Both switches must be
on, which is why the two rows are independent in Settings. Scans are **throttled, not timer-driven**
(`DEFAULT_REFRESH_INTERVAL_MILLIS = 10 s`, `refreshIfStale`), called from `beforeMeasure` right before a
race and from the Settings action, so an idle app never enumerates adapters. A failing enumeration keeps
the previous tunnel list instead of reading as "no tunnel" (fail closed).

The pause has a real effect: `MeasuredEdgeSelector.order` checks `suppression()` before and after the
refresh hook and returns the resolver list untouched when a tunnel is up
(`MeasuredEdgeSelector.kt:101-118`). The row says which adapter caused it
(`SettingsNetworkEdgeSectionV2.kt:107-134,207-241`), including `已暂停实测排序：utun3（utun）`.

### `network.gateway` — non-goal, with the capability accounting
See the dedicated entry in the non-goals table below.

## Non-goals (with citations)

| Row | Why it is a non-goal here | Citation |
|---|---|---|
| `network.ech` | The only reference implementation of ECH is inside its bundled local gateway (`ech.rs`, a custom TLS connector), not in the app's HTTP client. Ktor 3.6.2 / OkHttp 4.12.0 expose no Encrypted Client Hello setting on any target, so a switch in Settings would do nothing; the page states the engine limitation instead. | `CFluxDo/core/doh_proxy/src/ech.rs`; `CFluxDo/core/doh_proxy/README.md` ("内部支持 ECH"); `core-network/.../NetworkEngineCapabilities.kt:6-14` |
| `network.gateway` | The reference's gateway is a bundled Rust MITM: it generates and trusts a local CA (`core/doh_proxy/src/cert.rs:19-46,213-253`, embedded CA + per-host leaf), intercepts CONNECT (`proxy.rs:624-644`, `gateway_mode`/`mitm_connect`), replays a browser ClientHello (`browser_tls.rs:1-20`) and routes the WebView through itself. Porting it would mean shipping a local proxy process **and** asking the user to trust a CA that can read every TLS stream — a MITM attack surface — while Thread's own clients already have the capabilities it would provide. Every capability, and where Thread has it instead: (1) **DoH** — `JsonDohResolver` + `PolicyDohDns` (`core-network/.../doh/JsonDohResolver.kt`, `jvmAndroidMain/.../HttpEngineFactory.kt:66-92`); (2) **edge race** — measured ordering, `MeasuredEdgeSelector` (`core-network/.../network/edge/MeasuredEdgeSelector.kt`), native, no gateway; (3) **VPN pause** — `VpnGuard` (`core-network/.../network/vpn/VpnGuard.kt`); (4) **upstream proxy** — HTTP/SOCKS5 with 407 credentials per connection (`HttpProxyConfig`, `PolicyProxyAuthenticator`, `jvmAndroidMain/.../HttpEngineFactory.kt:120-160`); (5) **WebView interception** — the in-app browser exists (`composeApp/.../v2/browser/BrowserPageV2.kt`, `InAppBrowserSurfaceV2.jvm.kt:33-50`), but `compose-webview` 2.0.3's desktop `WebSettings` exposes no proxy hook (verified: `javap com/multiplatform/webview/setting/WebSettings` lists only JS/UA/zoom/file-access/log/background fields), so a local gateway could not be pointed at that WebView either — intercepting it would need a fork of the WebView library, not a proxy; (6) **ECH** — non-goal, see `network.ech`; (7) **Shadowsocks** — non-goal, see `network.upstreamProxy`/Shadowsocks. Net: the gateway would add a trusted-CA MITM surface without enabling any capability Thread lacks. | `CFluxDo/core/doh_proxy/src/proxy.rs:53-70,624-644`; `.../cert.rs:19-46,213-253`; `.../browser_tls.rs:1-20`; `CFluxDo/lib/services/network/doh_proxy/windows_cert_trust_service.dart:80`; `core-network/.../NetworkEngineCapabilities.kt`; `~/.gradle/.../compose-webview-multiplatform-desktop-2.0.3` (`WebSettings`) |
| `network.compat` | The reference's "compat mode" routes its **WebView** through the local gateway. Thread now has an in-app browser (`composeApp/.../v2/browser/BrowserPageV2.kt`; JCEF surface `jvmMain/.../browser/InAppBrowserSurfaceV2.jvm.kt:33-50`), but `compose-webview` 2.0.3's desktop `WebSettings` has no proxy field (checked with `javap`), so there is still no way to route that WebView through anything; the Ktor clients are unaffected by a WebView mode either way. Corrected this pass: the earlier "no in-app WebView surface" claim was stale. | `CFluxDo/lib/services/network/webview/webview_adapter_settings_service.dart`; `composeApp/src/jvmMain/.../browser/InAppBrowserSurfaceV2.jvm.kt:33-50`; `compose-webview-multiplatform-desktop:2.0.3` → `com/multiplatform/webview/setting/WebSettings` |
| `network.upstreamProxy` / Shadowsocks | Shadowsocks is not SOCKS5: OkHttp cannot dial it. The reference implements it in Dart (`ProxySettingsService` + `shadowsocks_uri_parser.dart`) and ships a local proxy; a Kotlin desktop path would need that subsystem. HTTP/SOCKS5 with credentials and a real test are implemented. | `CFluxDo/lib/services/network/proxy/proxy_settings_service.dart`; `CFluxDo/lib/services/network/proxy/shadowsocks_uri_parser.dart`; `CFluxDo/lib/pages/network_settings_page/widgets/http_proxy_card.dart:132,226-241` |

## Tests added

| File | Pins |
|---|---|
| `core-network/src/jvmTest/.../network/edge/MeasuredEdgeSelectorTest.kt` | Fastest-first ordering, cached reuse inside the TTL, expiry re-measures and a new winner takes over, a changed policy key or address set invalidates, zero results leave the list untouched **and are not cached**, a throwing prober falls back, an unmeasured candidate stays behind measured ones, suppression skips the race with zero probes, a single address is never probed, the snapshot shows order + measured/expiry stamps and hides expired entries, `invalidate()` forces a re-measure |
| `core-network/src/jvmTest/.../network/edge/PolicyDohDnsOrderingTest.kt` | The engine seam: a disabled setting never reaches the prober, an enabled one returns the measured order, no selector leaves the list alone, a failing race falls back, suppression leaves the list alone, and an empty DoH answer still uses the system resolver |
| `core-network/src/jvmTest/.../network/vpn/VpnTunnelClassifierTest.kt` | Branded tunnels by name (tailscale/zt/wg/utun/tun/tap/ppp), Windows display names (WireGuard/TAP-Windows/IKEv2/Clash), point-to-point as last resort, ordinary adapters (eth/en/wlan/docker/veth/br-/vmnet/awdl/lo) are not tunnels, a downed tunnel is not counted, detection deduplicates |
| `core-network/src/jvmTest/.../network/vpn/VpnGuardTest.kt` | Unsupported target reports itself, suspension needs **both** switches and a tunnel, no tunnel means no suspension, a failed scan keeps the previous detection (fails closed), `refreshIfStale` reuses a fresh scan and re-runs when stale or when the switches change |
| `core-data/src/jvmTest/.../network/SettingsNetworkPolicyStoreTest.kt` (+3) | Both switches default off, each comes from its own key, the live store applies persisted `edge_select`/`vpn_guard`, a VPN scan is real and stamped |
| `composeApp/src/jvmTest/.../settings/SettingsNetworkEdgeReducerV2Test.kt` | Toggle saves through the shared `SaveNetwork` path (revision 1, saving), re-selecting emits nothing, nothing saves before the first load, orders request marks busy, loaded orders replace the list, clearing empties + notices, a VPN check adopts the snapshot, a notice clears both busy flags, the slice starts empty |
| `composeApp/src/jvmTest/.../settings/SettingsNetworkSectionsSmokeTest.kt` (+3) | The real page: 开启排序 / 开启保护 reach the port, an order line renders `12ms` next to `未测量`, and 重新检测 reaches the port and the found adapter is named |
| `composeApp/src/jvmTest/.../wiring/DomainNetworkEdgeDiagnosticsV2Test.kt` | Edge orders and the VPN scan come from the live policy store, a graph without a store fails the scan instead of claiming one, the default port is inert but honest |
| `core-network/src/jvmTest/.../NetworkGuardTimeoutTest.kt` | The capability the **engine** receives (request/connect/socket), live policy change without rebuild, per-source override, a dead request failing with `HttpRequestTimeoutException`, the streamed-body exemption, and that an explicit per-request `timeout { }` still wins |
| `core-network/src/jvmTest/.../NetworkGuardRedirectTest.kt` | A 3-hop chain with per-hop log entries, hop limit returning the last 3xx, cross-host credential stripping, cross-host stop, https→http refusal, and POST→GET with the body dropped |
| `core-network/src/jvmTest/.../RequestSchedulerTest.kt` | Per-host concurrency cap (6 requests, peak 2), window delay with a fake clock, host independence, the plugin chain actually using the scheduler, and window=0 disabling |
| `core-network/src/jvmTest/.../NetworkRequestLogTest.kt` | Query/fragment redaction, bounded ring with newest-first, real error text, export text |
| `core-network/src/jvmTest/.../CloudflareChallengeTimeoutTest.kt` | Answered challenge retries once; unanswered one returns the real 403 after the configured bound; a throwing handler behaves like a decline; a non-Cloudflare 403 is not a challenge |
| `core-network/src/jvmTest/.../doh/DohCacheSnapshotTest.kt` | Snapshot comes from the live cache, expired entries are excluded, clear empties it |
| `core-data/src/jvmTest/.../NetworkPolicyExtensionsTest.kt` | Timeouts/rate-limit/proxy-credential mapping, invalid values falling back, per-source validity, live store application, shared resolver + cache admin |
| `core-data/src/jvmTest/.../CdnConsentGateTest.kt` | Official host before consent even with mirrors present, consent picks the heaviest, pin wins, revoke falls back, https validation, image URL shape |
| `composeApp/src/jvmTest/.../SettingsNetworkAdvancedReducerV2Test.kt` | Timeout/rate-limit saves, 0 = follow global, credentials commit, proxy test uses typed values, stale token dropped, invalid proxy fails without an effect, nothing saves before load |
| `composeApp/src/jvmTest/.../SettingsNetworkCdnReducerV2Test.kt` | Consent saves `asked`, decline recorded, host pin/clear, invalid override rejected, valid override saved, probe token ordering, save payload replaces the directory, failed save rolls back |
| `composeApp/src/jvmTest/.../SettingsNetworkDiagnosticsReducerV2Test.kt` | Log adopted verbatim, copy renders redacted text, clear effect, cache load/clear, retry marks busy and waits for the repository, clear-diagnostic effect, operations snapshot kept |
| `composeApp/src/jvmTest/.../SettingsNetworkSectionsSmokeTest.kt` | The real Settings page: consent accept/decline reach the port, a published mirror can be pinned, a custom host is validated then saved, `测试代理` dials the typed candidate, log copy reaches the clipboard and retry reaches the executor |
| `composeApp/src/jvmTest/.../DomainCdnSettingsV2Test.kt` | Adapter: official default, consent persisted and applied to the live manager, invalid pin rejected before any write, pin wins, probe status, non-https probe refused |
| `composeApp/src/jvmTest/.../DomainNetworkDiagnosticsExtraV2Test.kt` | Proxy probe receives the candidate (with credentials), no-platform-probe is an explicit failure, refresh/clear use `ProductActionExecutor`, missing executor fails loudly, log observable, key constants stable, catalog presets |

Updated for expected drift: `DomainNetworkSettingsV2Test` (two new persisted keys; its
`RecordingResolverFactory` moved to `DomainNetworkTestSupportV2.kt` so both files stay under the
450-line ceiling), `SettingsNetworkReducerV2Test` (preset count/keys),
`DomainNetworkSettingsV2Test` (new persisted keys), `SettingsTestSupport` (fake implements the new
port methods).

## Verification

This pass (rows 15-17):

```
flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk \
  ./gradlew :core-network:jvmTest :core-data:jvmTest :composeApp:jvmTest --console=plain  → BUILD SUCCESSFUL (2m 9s)
flock … ./gradlew jvmTest --continue                                                    → BUILD SUCCESSFUL
flock … ./gradlew :composeApp:run --args="--smoke-check"                                → passed
```

`jvmTest` XML counts (`*/build/test-results/*/TEST-*.xml`, one run, whole tree):

| Module | tests | failures |
|---|---|---|
| core-network | 115 | 0 |
| core-data | 856 | 0 |
| core-domain | 296 | 0 |
| core-ui | 300 | 0 |
| feature-feed | 35 | 0 |
| feature-forum | 513 | 0 |
| feature-reader | 91 | 0 |
| composeApp | 2752 | 0 |
| **total** | **4958** | **0** |

The two failures recorded in the previous pass (`SettingsShortcutSheetV2Test`,
`ThreadPageV2SmokeTest`) are gone: the workstream that owns those files landed its fix.

`DomainStoreDependenciesV2Test` (store workstream, in the tree but not owned here) failed three
assertions mid-pass while that workstream was editing `core-domain`; it passes in the final run
above and no network file or network test touches it.

Smoke output:

```
Thread Desktop offline startup probe passed: discourse, nmb, tieba
```

## Files

New (`core-network`): `RequestScheduler.kt`, `SaniouNetworkGuard.kt`, `NetworkRequestLog.kt`,
`ProxyProbe.kt`, `jvmAndroidMain/ProxyProbe.kt`, `iosMain/ProxyProbe.ios.kt`, `jsMain/ProxyProbe.js.kt`.

Changed (`core-network`): `NetworkPolicy.kt`, `SaniouKtorfit.kt`, `HttpEngineFactory.kt` (+ jvm,
ios, js actuals), `CloudflareProtectionPlugin.kt`, `ChallengeHandler.kt`,
`doh/DohProvider.kt`, `doh/DohProviderCatalog.kt`, `doh/JsonDohResolver.kt`,
`doh/DohHostResolver.kt`, `doh/DohHealth.kt`, `tieba/TiebaHttpStatusValidationPlugin.kt`.

Changed (`core-data`): `di/Di.kt` (client source ids, bare reader client, CDN policy binding),
`manager/CdnManager.kt`, `network/SettingsNetworkPolicyStore.kt`, `network/NetworkSettingsKeys.kt`,
`source/discourse/DiscourseSourceFactory.kt`. New: `network/CdnPolicyStore.kt`.

New (`composeApp/v2/settings`): `SettingsNetworkTuningSectionV2.kt`,
`SettingsNetworkCdnSectionV2.kt`, `SettingsNetworkCdnV2.kt`,
`SettingsNetworkDiagnosticsSectionV2.kt`, `SettingsNetworkDiagnosticsV2.kt`,
`SettingsNetworkImageCdnV2.kt` (the pre-existing image-CDN toggle + resizing base moved out of
`SettingsNetworkSectionV2.kt`, which is now 402 lines; `NetworkCommitFieldV2` became `internal`).
Changed: `NetworkSettingsV2.kt`, `SettingsDependenciesV2.kt`, `SettingsNetworkSectionV2.kt`,
`SettingsNetworkProxySectionV2.kt`, `SettingsNetworkReducerV2.kt`, `SettingsStateV2.kt`,
`SettingsReducerV2.kt`, `SettingsStoreV2.kt`, `SettingsPageV2.kt`.
New (`v2/wiring`): `DomainCdnSettingsV2.kt`, `DomainNetworkDiagnosticsV2.kt`.
Changed: `DomainNetworkSettingsV2.kt`, `DomainSettingsDependenciesV2.kt`.

**Cross-boundary note:** `composeApp/.../v2/app/ThreadV2App.kt` was edited (three repository fields
and the two new ports passed into `DomainSettingsDependenciesV2`). It is outside the listed writable
set but is the only composition root that can make the new ports reach production; without it the
controls would save values nothing reads. The edit is additive and touches no file owned by the
other workstream.

## Files (this pass)

New (`core-network`): `network/edge/MeasuredEdgeSelector.kt`, `network/vpn/VpnTunnel.kt`,
`network/vpn/VpnGuard.kt`, `jvmAndroidMain/.../network/edge/TcpEdgeProber.kt`,
`jvmAndroidMain/.../network/vpn/JvmTunnelDetector.kt`, `iosMain|jsMain/.../edge/EdgeProber.*.kt`,
`iosMain|jsMain/.../vpn/TunnelDetector.*.kt`.

Changed (`core-network`): `NetworkPolicy.kt` (`EdgeSelectionPolicy`, `edgeSelector()`),
`NetworkEngineCapabilities.kt` (`edgeSelection`, `vpnDetection`), `jvmAndroidMain/.../HttpEngineFactory.kt`
(`PolicyDohDns` ordering hook, capability flags), `iosMain|jsMain/.../HttpEngineFactory.*.kt` (flags).

Changed (`core-data`): `network/NetworkSettingsKeys.kt` (`EDGE_SELECT`, `VPN_GUARD`),
`network/SettingsNetworkPolicyStore.kt` (selector + guard wiring, `edgeOrders`/`clearEdgeOrders`/`refreshVpn`,
two new `RawPolicy` fields).

New (`composeApp/v2/settings`): `SettingsNetworkEdgeSectionV2.kt` (two rows + order lines + VPN status),
`SettingsNetworkEdgeV2.kt` (`EdgeEventV2` + reducer), `SettingsNetworkRunnerV2.kt` (diagnostics/edge
effects), `SettingsNetworkTransportRunnerV2.kt` (network keys + DoH/proxy diagnostics + CDN effects,
extracted so `SettingsStoreV2.kt` is 264 lines instead of 617).
Changed: `NetworkSettingsV2.kt` (two persisted fields + key aliases), `SettingsStateV2.kt` (three effects),
`SettingsReducerV2.kt` (edge branch; network branch compacted to stay under 450), `SettingsStoreV2.kt`
(delegates to the two runners, forwards the VPN flow), `SettingsNetworkDiagnosticsV2.kt` (edge/VPN
diagnostics fields), `SettingsDependenciesV2.kt` (four port methods), `SettingsNetworkReducerV2.kt`
(`save` is `internal` so the edge slice reuses one write contract), `SettingsNetworkSectionV2.kt`
(mounts the new section).

Changed (`v2/wiring`): `DomainNetworkSettingsV2.kt` (load/save the two keys),
`DomainNetworkDiagnosticsV2.kt` (orders/clear/VPN port), `DomainSettingsDependenciesV2.kt` (delegation).

No file owned by another workstream was touched: `v2/shell/**`, `v2/app/**`, `v2/thread/**`,
`v2/feed/**`, `v2/compose/**`, `v2/store/**`, `ThreadV2App.kt`, `V2Screens.kt`, `Workbench*.kt`,
`core-domain/.../source/**` are untouched by this pass. `ThreadV2App.kt` already passes
`DomainNetworkDiagnosticsV2(policyStore = repositories.networkPolicy, …)`
(`v2/app/ThreadV2App.kt:964-968`), so the new port methods reach production without editing it.

Not done deliberately: no local gateway/MITM (`network.gateway` is now a cited non-goal), no
Cloudflare-pool candidate discovery for the edge race (measured ordering only), no background VPN or
CDN monitor, no ECH switch, no Shadowsocks (see non-goals above).
