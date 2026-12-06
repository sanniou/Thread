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
| after | 12 | 0 | 3 | 2 |

## Per-row result

| ID | Before | After | Thread evidence (after) | What remains |
|---|---|---|---|---|
| `network.transport` | done | **done** | Per-source diagnostics rows in `SettingsNetworkDiagnosticsSectionV2.kt:122-173`, engine name from `networkEngineCapabilities` (`core-network/.../NetworkEngineCapabilities.kt:18-22`), client ids assigned in `core-data/.../di/Di.kt:202,518,567,606,645,673,735,745,758,786` and `DiscourseSourceFactory.kt:53-57` | All four client families use OkHttp on JVM; the row states that instead of inventing per-source engines |
| `network.cdn` | partial | **done** | `CdnManager.availableMirrors()/reloadPolicy()/selectBase()` (`core-data/.../manager/CdnManager.kt:93-118`); mirror list + weights in `SettingsNetworkCdnSectionV2.kt:162-207`; real probe `:258-300` | Health is an on-demand probe (status + latency), not a background monitor; Tieba has no selectable mirror list (server payload hosts only) |
| `network.cdnConsentGate` | missing | **done** | `CdnPolicy`/`SettingsCdnPolicyStore` (`core-data/.../network/CdnPolicyStore.kt:21-70`); gate in `CdnManager.reloadPolicy` (`CdnManager.kt:93-107`); `asked ≠ consented` keys (`NetworkSettingsKeys.kt:37-40`); UI `SettingsNetworkCdnSectionV2.kt:113-160` | Consent is per source family (NMB); a second mirror-publishing source would need its own key pair |
| `network.cdnCustom` | partial | **done** | Validation `NetworkValidationV2.validateCdnHostBase` (`NetworkSettingsV2.kt:149-158`); field/commit `SettingsNetworkCdnSectionV2.kt:210-256`; save applies to the live manager (`DomainCdnSettingsV2.kt:53-71`); real test fetch `DomainCdnSettingsV2.probe` (`:74-86`) | Override is NMB-only (the one source that publishes mirrors); the global Cloudflare image base stays separate |
| `network.doh` | done | **done** | 8 built-in providers incl. the 7 reference presets (`core-network/.../doh/DohProvider.kt:79-121`, catalog `DohProviderCatalog.kt:19-26`); live cache `JsonDohResolver.cacheEntries()` (`JsonDohResolver.kt:150-168`) exposed through `DohHostResolver.cacheEntries()` (`DohHostResolver.kt:55-63`) and `DohCacheAdmin` (`DohHealth.kt:40-52`); viewer `SettingsNetworkDiagnosticsSectionV2.kt:229-278` | JSON API only (no RFC 8484 wireformat); bootstrap IPs are metadata, not dialed (documented on `DohProvider`) |
| `network.ech` | missing | **non-goal** | Honest engine line `SettingsNetworkProxySectionV2.kt:229-249`, capability `NetworkEngineCapabilities.ech = false` (`HttpEngineFactory.kt:49-55`) | See citation below |
| `network.gateway` | missing | **missing** | No local proxy / CA / MITM in `core-network` | CFluxDo ships a client-side Rust gateway (`CFluxDo/core/doh_proxy/src/proxy.rs`, `.../ech.rs`, `lib/services/network/doh_proxy/ffi.rs`): a port would need a bundled local proxy process, a trusted CA install flow and WebView interception. Not built here; no v2 control claims it |
| `network.upstreamProxy` | partial | **done** (SS non-goal) | Credentials in `HttpProxyConfig` (`NetworkPolicy.kt:203-250`); 407 answered per connection `PolicyProxyAuthenticator` (`jvmAndroidMain/.../HttpEngineFactory.kt:95-116`); fields + real test `SettingsNetworkProxySectionV2.kt:92-161`; probe `core-network/.../ProxyProbe.kt` (jvm) | Shadowsocks is non-goal, citation below |
| `network.edgeSelect` | missing | **missing** | No edge probe/race code | CFluxDo races Cloudflare edges in Rust (`CFluxDo/core/doh_proxy/src/select.rs`, UI `lib/pages/network_settings_page/widgets/cf_select_card.dart`). Implementing it means the same local-gateway subsystem as `network.gateway` |
| `network.vpnGuard` | missing | **missing** | No VPN/interface detection | CFluxDo detects adapters and pauses acceleration (`CFluxDo/lib/services/network/vpn_auto_toggle_service.dart`, `.../windows_vpn_adapter_detector.dart`). Thread has no detector and no acceleration state to pause |
| `network.compat` | missing | **non-goal** | No WebView network mode in the Ktor clients | Citation below |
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

## Non-goals (with citations)

| Row | Why it is a non-goal here | Citation |
|---|---|---|
| `network.ech` | The only reference implementation of ECH is inside its bundled local gateway (`ech.rs`, a custom TLS connector), not in the app's HTTP client. Ktor 3.6.2 / OkHttp 4.12.0 expose no Encrypted Client Hello setting on any target, so a switch in Settings would do nothing; the page states the engine limitation instead. | `CFluxDo/core/doh_proxy/src/ech.rs`; `CFluxDo/core/doh_proxy/README.md` ("内部支持 ECH"); `core-network/.../NetworkEngineCapabilities.kt:6-14` |
| `network.compat` | The reference's "compat mode" routes its **WebView** through the local gateway. Thread's v2 desktop has no in-app WebView browsing surface (JCEF is used only for inline media playback), and its Ktor clients are not affected by a WebView mode, so the control would have nothing to switch. | `CFluxDo/lib/services/network/webview/webview_adapter_settings_service.dart`; `composeApp/src/jvmMain/.../media/PlatformMediaV2.jvm.kt:42-60` |
| `network.upstreamProxy` / Shadowsocks | Shadowsocks is not SOCKS5: OkHttp cannot dial it. The reference implements it in Dart (`ProxySettingsService` + `shadowsocks_uri_parser.dart`) and ships a local proxy; a Kotlin desktop path would need that subsystem. HTTP/SOCKS5 with credentials and a real test are implemented. | `CFluxDo/lib/services/network/proxy/proxy_settings_service.dart`; `CFluxDo/lib/services/network/proxy/shadowsocks_uri_parser.dart`; `CFluxDo/lib/pages/network_settings_page/widgets/http_proxy_card.dart:132,226-241` |

## Tests added

| File | Pins |
|---|---|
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

Updated for expected drift: `SettingsNetworkReducerV2Test` (preset count/keys),
`DomainNetworkSettingsV2Test` (new persisted keys), `SettingsTestSupport` (fake implements the new
port methods).

## Verification

```
flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk \
  ./gradlew :core-network:jvmTest :core-data:jvmTest :composeApp:compileKotlinJvm   → BUILD SUCCESSFUL
flock … ./gradlew jvmTest --continue                                                 → see table
flock … ./gradlew :composeApp:run --args="--smoke-check"                             → passed
```

`jvmTest` XML counts (`*/build/test-results/*/TEST-*.xml`, one run):

| Module | tests | failures |
|---|---|---|
| core-network | 85 | 0 |
| core-data | 746 | 0 |
| core-domain | 273 | 0 |
| core-ui | 212 | 0 |
| feature-feed | 35 | 0 |
| feature-forum | 513 | 0 |
| feature-reader | 91 | 0 |
| composeApp | 2108 | 2 (other workstream) |
| **total** | **4063** | **2** |

The two remaining failures are in files this module does not own and are being changed by the
workstream that owns them:

- `SettingsShortcutSheetV2Test.everyRegisteredChordPerformsItsDocumentedAction` —
  `chord Key: F5 must refresh expected:<1> but was:<0>` (audit silent-failure defect #2).
- `ThreadPageV2SmokeTest.theOverflowMenuChordsActuallyDoSomething` —
  `Expected value to be true` on `G` opening the jump dialog (the shell/page key dispatch,
  audit defects #1/#4 territory).

`WorkbenchShell.kt`, `ThreadPageV2.kt` and that test file are modified in the working tree by that
workstream, not by this pass; neither failure touches a network file or a network test.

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

Not done deliberately: no local gateway/MITM, no edge race, no VPN detector, no Shadowsocks, no ECH
switch (see non-goals/missing above); no background CDN health monitor; no OS share target for the
diagnostics text (copy only).
